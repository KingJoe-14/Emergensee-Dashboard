package com.example.emergensee

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.emergensee.ui.theme.EmergenseeTheme
import com.google.android.gms.location.LocationServices
import io.github.jan.supabase.functions.functions
import io.ktor.client.call.body
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable

@Serializable
data class ReportPayload(
    val reporter_id: String,
    val emergency_type: String,
    val description: String,
    val severity: String,
    val latitude: Double,
    val longitude: Double,
    val media_urls: List<String> = emptyList()
)

// TODO: replace with the real logged-in user's ID once Auth is wired up.
const val TEMP_REPORTER_ID = "f658809a-06c5-4458-9b22-50f17e5536e6"

data class EmergencyTypeOption(
    val key: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

val emergencyTypeOptions = listOf(
    EmergencyTypeOption("medical", "Medical", Icons.Filled.LocalHospital),
    EmergencyTypeOption("fire", "Fire", Icons.Filled.LocalFireDepartment),
    EmergencyTypeOption("crime", "Security", Icons.Filled.Shield),
    EmergencyTypeOption("accident", "Motor Accident", Icons.Filled.DirectionsCar),
    EmergencyTypeOption("flood", "Natural Disaster", Icons.Filled.Warning),
    EmergencyTypeOption("other", "Other", Icons.Filled.Flag)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EmergenseeTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ReportFormScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
fun ReportFormScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fusedLocationClient = remember { LocationServices.getFusedLocationProviderClient(context) }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasLocationPermission = granted }

    var selectedType by remember { mutableStateOf(emergencyTypeOptions[1]) } // default: Fire
    var severityValue by remember { mutableFloatStateOf(0.5f) } // 0=minor .. 1=critical
    var statusText by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasLocationPermission) {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val severityLabel = when {
        severityValue < 0.25f -> "Minor"
        severityValue < 0.5f -> "Moderate"
        severityValue < 0.75f -> "Severe"
        else -> "Critical"
    }
    val severityKey = severityLabel.lowercase()
    val severityColor = when (severityLabel) {
        "Minor" -> Color(0xFF4CAF50)
        "Moderate" -> Color(0xFFFFC107)
        "Severe" -> Color(0xFFFF9800)
        else -> Color(0xFFF44336)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .padding(20.dp)
    ) {
        Text(text = "Report Incident", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Help your community stay safe by reporting real-time emergencies.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray
        )
        Spacer(modifier = Modifier.height(20.dp))

        Text(text = "What are you reporting?", fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(12.dp))

        // --- Icon grid, 2 columns ---
        emergencyTypeOptions.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowItems.forEach { option ->
                    val isSelected = option.key == selectedType.key
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Color(0xFFE53935) else Color(0xFFE0E0E0),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(if (isSelected) Color(0xFFFFEBEE) else Color.White)
                            .clickable { selectedType = option }
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = option.label,
                            tint = if (isSelected) Color(0xFFE53935) else Color.DarkGray
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = option.label,
                            color = if (isSelected) Color(0xFFE53935) else Color.DarkGray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "Add Photos / Videos", fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))

        // --- Photo/video capture placeholder ---
        // TODO: wire this up to a real camera intent / media picker and
        // upload to Supabase Storage, then pass the resulting URL(s) in
        // media_urls when submitting.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    width = 1.dp,
                    color = Color(0xFFE0E0E0),
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable { /* TODO: launch camera/gallery picker */ },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(imageVector = Icons.Filled.CameraAlt, contentDescription = "Capture", tint = Color.Gray)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = "Tap to capture", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Severity Level: ", fontWeight = FontWeight.SemiBold)
            Text(text = severityLabel, color = severityColor, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = severityValue,
            onValueChange = { severityValue = it },
            colors = SliderDefaults.colors(
                thumbColor = severityColor,
                activeTrackColor = severityColor
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        statusText?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall)
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (!hasLocationPermission) {
            Text(
                text = "Location permission is required to submit a report.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = {
                if (!hasLocationPermission) {
                    permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    return@Button
                }
                isSubmitting = true
                statusText = "Getting location..."
                scope.launch {
                    try {
                        @Suppress("MissingPermission")
                        val location = fusedLocationClient.lastLocation.await()
                        if (location == null) {
                            statusText = "Could not get current location. Make sure location is enabled."
                            isSubmitting = false
                            return@launch
                        }

                        statusText = "Submitting report..."
                        val payload = ReportPayload(
                            reporter_id = TEMP_REPORTER_ID,
                            emergency_type = selectedType.key,
                            description = "",
                            severity = severityKey,
                            latitude = location.latitude,
                            longitude = location.longitude
                        )
                        val response = SupabaseClientProvider.client.functions.invoke(
                            function = "submit-report",
                            body = payload
                        )
                        statusText = "Report submitted: ${response.body<String>()}"
                    } catch (e: Exception) {
                        statusText = "Error: ${e.message}"
                    } finally {
                        isSubmitting = false
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            enabled = !isSubmitting,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
        ) {
            Text(if (isSubmitting) "Submitting..." else "Submit Report", color = Color.White)
        }
    }
}