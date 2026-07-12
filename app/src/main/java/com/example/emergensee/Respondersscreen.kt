package com.example.emergensee

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
private data class ProfileRoleRow(val role: String)

@Serializable
private data class RoleUpdate(val role: String)

@Serializable
data class ResponderAlert(
    val notification_id: String,
    val sos_id: String,
    val title: String,
    val body: String,
    val created_at: String,
    val sos_status: String,
    val emergency_type: String? = null,
    val latitude: Double,
    val longitude: Double
)

@Serializable
private data class ResponderIdParam(val p_responder_id: String)

private fun timeAgoShort(isoTimestamp: String): String {
    return try {
        val instant = java.time.Instant.parse(isoTimestamp)
        val minutes = java.time.Duration.between(instant, java.time.Instant.now()).toMinutes()
        when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}min ago"
            else -> "${minutes / 60}h ago"
        }
    } catch (e: Exception) {
        ""
    }
}

private enum class ResponderStage { LOADING, APPLY, RESPONDER_HOME }

@Composable
fun RespondersScreen(reporterId: String) {
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(ResponderStage.LOADING) }
    var alerts by remember { mutableStateOf<List<ResponderAlert>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isApplying by remember { mutableStateOf(false) }

    suspend fun loadAlerts() {
        try {
            val params = Json.encodeToJsonElement(ResponderIdParam(reporterId)) as JsonObject
            alerts = SupabaseClientProvider.client.postgrest.rpc(
                "get_responder_sos_alerts",
                params
            ).decodeList<ResponderAlert>()
        } catch (e: Exception) {
            errorText = "Failed to load alerts: ${e.message}"
        }
    }

    LaunchedEffect(Unit) {
        try {
            val profile = SupabaseClientProvider.client.postgrest["profiles"]
                .select { filter { eq("id", reporterId) } }
                .decodeSingle<ProfileRoleRow>()
            if (profile.role == "trusted_responder") {
                loadAlerts()
                stage = ResponderStage.RESPONDER_HOME
            } else {
                stage = ResponderStage.APPLY
            }
        } catch (e: Exception) {
            stage = ResponderStage.APPLY
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(20.dp)) {
        Text(
            text = "Responders",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))

        when (stage) {
            ResponderStage.LOADING -> {
                Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            ResponderStage.APPLY -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(72.dp).clip(CircleShape).background(Color(0xFFE8F5E9)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(imageVector = Icons.Filled.Shield, contentDescription = null, tint = Color(0xFF2E7D32))
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Become a Trusted Responder",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Trusted Responders are notified when someone nearby activates SOS, so they can offer help before official services arrive.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Gray,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))

                    errorText?.let {
                        Text(text = it, color = Color(0xFFD32F2F), style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Button(
                        onClick = {
                            isApplying = true
                            scope.launch {
                                try {
                                    SupabaseClientProvider.client.postgrest["profiles"].update(
                                        RoleUpdate(role = "trusted_responder")
                                    ) { filter { eq("id", reporterId) } }
                                    loadAlerts()
                                    stage = ResponderStage.RESPONDER_HOME
                                } catch (e: Exception) {
                                    errorText = "Failed to apply: ${e.message}"
                                } finally {
                                    isApplying = false
                                }
                            }
                        },
                        enabled = !isApplying,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                    ) {
                        Text(if (isApplying) "Applying..." else "Apply Now", color = Color.White)
                    }
                }
            }

            ResponderStage.RESPONDER_HOME -> {
                Text(
                    text = "You're a Trusted Responder",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF2E7D32),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(16.dp))

                errorText?.let {
                    Text(text = it, color = Color(0xFFD32F2F), style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (alerts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                        Text("No active SOS alerts near you right now.", color = Color.Gray)
                    }
                } else {
                    LazyColumn {
                        items(alerts) { alert ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFFFEBEE))
                                    .padding(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "SOS Alert",
                                        color = Color(0xFFD32F2F),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = timeAgoShort(alert.created_at),
                                        color = Color.Gray,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text = alert.body, style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Location: ${"%.4f".format(alert.latitude)}, ${"%.4f".format(alert.longitude)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}