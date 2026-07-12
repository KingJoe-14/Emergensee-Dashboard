package com.example.emergensee

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.call.body
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable

@Serializable
private data class SosPinRow(val sos_pin_hash: String? = null)

@Serializable
private data class SosPinUpdate(val sos_pin_hash: String)

@Serializable
private data class CreateSosPayload(
    val user_id: String,
    val latitude: Double,
    val longitude: Double,
    val emergency_type: String? = null
)

@Serializable
private data class CreateSosResult(
    val sos_id: String,
    val responders_notified: Int = 0,
    val contacts_notified: Int = 0
)

@Serializable
private data class ResolveSosPayload(val sos_id: String, val user_id: String, val pin: String)

@Serializable
private data class SosLocationInsert(val sos_id: String, val location: String)

private data class NotifyTarget(
    val label: String,
    val subLabel: String,
    val status: String
)

private suspend fun sha256(input: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}

private enum class SosStage { LOADING, SET_PIN, NOTIFY_CONTACTS, ACTIVE }

@Composable
fun SosScreen(reporterId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fusedLocationClient = remember { LocationServices.getFusedLocationProviderClient(context) }

    var stage by remember { mutableStateOf(SosStage.LOADING) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    var allContacts by remember { mutableStateOf<List<EmergencyContact>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedContactIds by remember { mutableStateOf(setOf<String>()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isSending by remember { mutableStateOf(false) }

    var activeSosId by remember { mutableStateOf<String?>(null) }
    var notifyTargets by remember { mutableStateOf<List<NotifyTarget>>(emptyList()) }
    var resolvePin by remember { mutableStateOf("") }
    var resolveError by remember { mutableStateOf<String?>(null) }
    var isResolving by remember { mutableStateOf(false) }

    val hasLocationPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    // Check PIN status and load contacts once on entry.
    LaunchedEffect(Unit) {
        try {
            val profile = SupabaseClientProvider.client.postgrest["profiles"]
                .select { filter { eq("id", reporterId) } }
                .decodeSingleOrNull<SosPinRow>()
            val contacts = SupabaseClientProvider.client.postgrest["emergency_contacts"]
                .select { filter { eq("user_id", reporterId) } }
                .decodeList<EmergencyContact>()
            allContacts = contacts
            stage = if (profile?.sos_pin_hash.isNullOrBlank()) SosStage.SET_PIN else SosStage.NOTIFY_CONTACTS
        } catch (e: Exception) {
            stage = SosStage.SET_PIN
        }
    }

    // While SOS is active, ping location every 15 seconds.
    LaunchedEffect(activeSosId) {
        val sosId = activeSosId ?: return@LaunchedEffect
        while (true) {
            delay(15_000)
            try {
                if (hasLocationPermission) {
                    @Suppress("MissingPermission")
                    val location = fusedLocationClient.lastLocation.await()
                    if (location != null) {
                        SupabaseClientProvider.client.postgrest["sos_location_updates"].insert(
                            SosLocationInsert(
                                sos_id = sosId,
                                location = "POINT(${location.longitude} ${location.latitude})"
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                // Best-effort background ping; ignore transient failures.
            }
        }
    }

    // Simulated status progression for the Active screen — real SMS/telecom
    // dispatch isn't wired in yet (see create-sos Edge Function TODOs), so
    // this animates targets from "Connecting.../SMS Sent" to their final
    // state after a short delay, purely as a UI representation for now.
    LaunchedEffect(stage) {
        if (stage == SosStage.ACTIVE) {
            delay(2500)
            notifyTargets = notifyTargets.map { target ->
                if (target.label == "National Ambulance") target.copy(status = "Alerted")
                else target.copy(status = "Received")
            }
        }
    }

    when (stage) {
        SosStage.LOADING -> {
            Box(modifier = Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        SosStage.SET_PIN -> {
            Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
                Text(text = "SOS", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(24.dp))
                Text(text = "Set an SOS PIN", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "You'll use this PIN to safely deactivate an SOS once you're okay.",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(20.dp))

                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6) pin = it.filter { c -> c.isDigit() } },
                    label = { Text("4-6 digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 6) confirmPin = it.filter { c -> c.isDigit() } },
                    label = { Text("Confirm PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                pinError?.let {
                    Text(text = it, color = Color(0xFFD32F2F), style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Button(
                    onClick = {
                        if (pin.length < 4) { pinError = "PIN must be at least 4 digits."; return@Button }
                        if (pin != confirmPin) { pinError = "PINs do not match."; return@Button }
                        pinError = null
                        scope.launch {
                            val hash = sha256(pin)
                            SupabaseClientProvider.client.postgrest["profiles"].update(
                                SosPinUpdate(sos_pin_hash = hash)
                            ) { filter { eq("id", reporterId) } }
                            stage = SosStage.NOTIFY_CONTACTS
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text("Save PIN", color = Color.White)
                }
            }
        }

        SosStage.NOTIFY_CONTACTS -> {
            Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(20.dp)) {
                Text(text = "SOS", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(20.dp))
                Text(text = "Notify Contacts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "We'll send your location to your chosen emergency contacts.",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFF5F5F5))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = "Search", tint = Color.Gray)
                    Spacer(modifier = Modifier.width(8.dp))
                    androidx.compose.foundation.text.BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                val filteredContacts = allContacts.filter {
                    it.name.contains(searchQuery, ignoreCase = true)
                }

                if (allContacts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No emergency contacts yet. Add some from your Profile tab first.",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(filteredContacts) { contact ->
                            val isSelected = contact.id in selectedContactIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedContactIds = if (isSelected) {
                                            selectedContactIds - contact.id
                                        } else {
                                            selectedContactIds + contact.id
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) Color(0xFFD32F2F) else Color(0xFFE0E0E0)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = contact.name.take(1).uppercase(),
                                        color = if (isSelected) Color.White else Color.DarkGray,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = contact.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${contact.relationship ?: "Contact"} • ${contact.phone}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.Gray
                                    )
                                }
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = {
                                        selectedContactIds = if (isSelected) {
                                            selectedContactIds - contact.id
                                        } else {
                                            selectedContactIds + contact.id
                                        }
                                    }
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }

                statusText?.let {
                    Text(text = it, color = Color(0xFFD32F2F), style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (!hasLocationPermission) {
                    Text(
                        text = "Location permission is required to send an SOS.",
                        color = Color(0xFFD32F2F),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        isSending = true
                        statusText = null
                        scope.launch {
                            try {
                                @Suppress("MissingPermission")
                                val location = fusedLocationClient.lastLocation.await()
                                if (location == null) {
                                    statusText = "Could not get current location."
                                    isSending = false
                                    return@launch
                                }
                                val response = SupabaseClientProvider.client.functions.invoke(
                                    function = "create-sos",
                                    body = CreateSosPayload(
                                        user_id = reporterId,
                                        latitude = location.latitude,
                                        longitude = location.longitude
                                    )
                                )
                                val result = response.body<CreateSosResult>()
                                activeSosId = result.sos_id

                                val selectedContacts = allContacts.filter { it.id in selectedContactIds }
                                notifyTargets = listOf(
                                    NotifyTarget("National Ambulance", "Connecting...", "Connecting...")
                                ) + selectedContacts.map {
                                    NotifyTarget(it.name, "SMS Sent", "SMS Sent")
                                }

                                stage = SosStage.ACTIVE
                            } catch (e: Exception) {
                                statusText = "Error: ${e.message}"
                            } finally {
                                isSending = false
                            }
                        }
                    },
                    enabled = !isSending && hasLocationPermission,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text(if (isSending) "Activating..." else "Activate SOS", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        SosStage.ACTIVE -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFD32F2F))
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "SOS",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "SOS Active",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Sharing real-time location...",
                    color = Color(0xFFFFCDD2),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(32.dp))

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(140.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "SOS", color = Color(0xFFD32F2F), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
                Text(text = "Notifying:", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Demo mode — official dispatch not yet connected",
                    color = Color(0xFFFFCDD2),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                    items(notifyTargets) { target ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFFE0E0E0)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = target.label.take(1), fontWeight = FontWeight.Bold, color = Color.DarkGray)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = target.label, fontWeight = FontWeight.SemiBold)
                                Text(text = target.subLabel, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                            }
                            val isFinalStatus = target.status == "Alerted" || target.status == "Received"
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isFinalStatus) Color(0xFF2E7D32) else Color(0xFFBDBDBD))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = target.status.uppercase(),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(text = "Enter your PIN to deactivate", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = resolvePin,
                    onValueChange = { if (it.length <= 6) resolvePin = it.filter { c -> c.isDigit() } },
                    label = { Text("PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                resolveError?.let {
                    Text(text = it, color = Color.White, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Button(
                    onClick = {
                        val sosId = activeSosId ?: return@Button
                        isResolving = true
                        resolveError = null
                        scope.launch {
                            try {
                                SupabaseClientProvider.client.functions.invoke(
                                    function = "resolve-sos",
                                    body = ResolveSosPayload(sos_id = sosId, user_id = reporterId, pin = resolvePin)
                                )
                                stage = SosStage.NOTIFY_CONTACTS
                                activeSosId = null
                                resolvePin = ""
                                selectedContactIds = emptySet()
                                notifyTargets = emptyList()
                            } catch (e: Exception) {
                                resolveError = "Incorrect PIN or network error. Try again."
                            } finally {
                                isResolving = false
                            }
                        }
                    },
                    enabled = !isResolving && resolvePin.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White)
                ) {
                    Text(if (isResolving) "Verifying..." else "Deactivate SOS", color = Color(0xFFD32F2F), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}