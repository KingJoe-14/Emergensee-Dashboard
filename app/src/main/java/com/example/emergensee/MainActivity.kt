package com.example.emergensee

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.emergensee.ui.theme.EmergenseeTheme
import com.google.android.gms.location.LocationServices
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.storage.storage
import io.ktor.client.call.body
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import java.io.File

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
const val MEDIA_BUCKET = "report-media"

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
        // osmdroid requires a configured user agent, or the tile server
        // will block requests. Must be set before any MapView is created.
        org.osmdroid.config.Configuration.getInstance().userAgentValue = packageName
        enableEdgeToEdge()
        setContent {
            EmergenseeTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    var loggedInUserId by remember {
                        mutableStateOf(SupabaseClientProvider.client.auth.currentUserOrNull()?.id)
                    }

                    if (loggedInUserId == null) {
                        AuthScreen(
                            onAuthSuccess = { userId -> loggedInUserId = userId }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            MapBackground(modifier = Modifier.fillMaxSize())

                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .fillMaxHeight(0.72f)
                                    .clip(
                                        androidx.compose.foundation.shape.RoundedCornerShape(
                                            topStart = 24.dp,
                                            topEnd = 24.dp
                                        )
                                    )
                            ) {
                                ReportFormScreen(
                                    modifier = Modifier.padding(innerPadding),
                                    reporterId = loggedInUserId!!
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Creates a fresh, unique file in the app's external Pictures dir,
// and returns a content:// Uri for it via FileProvider (matches the
// authority + path config from AndroidManifest.xml / file_paths.xml).
private fun createImageUri(context: android.content.Context): Uri {
    val picturesDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "")
    if (!picturesDir.exists()) picturesDir.mkdirs()
    val imageFile = File(picturesDir, "report_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", imageFile)
}

@Composable
fun ReportFormScreen(modifier: Modifier = Modifier, reporterId: String) {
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
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasLocationPermission = granted }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    // --- Camera capture state ---
    var pendingImageUri by remember { mutableStateOf<Uri?>(null) }
    var capturedImageUri by remember { mutableStateOf<Uri?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            capturedImageUri = pendingImageUri
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            val uri = createImageUri(context)
            pendingImageUri = uri
            cameraLauncher.launch(uri)
        }
    }

    var selectedType by remember { mutableStateOf(emergencyTypeOptions[1]) } // default: Fire
    var severityValue by remember { mutableFloatStateOf(0.5f) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isSuccessMessage by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasLocationPermission) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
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
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text(
            text = "Report Incident",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF212121)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Help your community stay safe by reporting real-time emergencies.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF616161)
        )
        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "What are you reporting?",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFF212121)
        )
        Spacer(modifier = Modifier.height(16.dp))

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
        Text(
            text = "Add Photos / Videos",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFF212121)
        )
        Spacer(modifier = Modifier.height(8.dp))

        // --- Photo capture box: real camera capture + thumbnail preview ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(width = 1.dp, color = Color(0xFFE0E0E0), shape = RoundedCornerShape(12.dp))
                .clickable {
                    if (hasCameraPermission) {
                        val uri = createImageUri(context)
                        pendingImageUri = uri
                        cameraLauncher.launch(uri)
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (capturedImageUri != null) {
                AsyncImage(
                    model = capturedImageUri,
                    contentDescription = "Captured photo",
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(imageVector = Icons.Filled.CameraAlt, contentDescription = "Capture", tint = Color.Gray)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Tap to capture", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Severity Level",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF212121)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = severityLabel,
                color = severityColor,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = severityValue,
            onValueChange = { severityValue = it },
            colors = SliderDefaults.colors(thumbColor = severityColor, activeTrackColor = severityColor)
        )

        Spacer(modifier = Modifier.height(8.dp))

        statusText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (isSuccessMessage) Color(0xFF2E7D32) else Color.Unspecified,
                fontWeight = if (isSuccessMessage) FontWeight.SemiBold else FontWeight.Normal
            )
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
                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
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

                        // --- Upload captured photo to Supabase Storage, if any ---
                        val mediaUrls = mutableListOf<String>()
                        capturedImageUri?.let { uri ->
                            statusText = "Uploading photo..."
                            val inputStream = context.contentResolver.openInputStream(uri)
                            val bytes = inputStream?.readBytes()
                            inputStream?.close()

                            if (bytes != null) {
                                val fileName = "reports/${System.currentTimeMillis()}.jpg"
                                SupabaseClientProvider.client.storage
                                    .from(MEDIA_BUCKET)
                                    .upload(fileName, bytes)

                                val publicUrl = SupabaseClientProvider.client.storage
                                    .from(MEDIA_BUCKET)
                                    .publicUrl(fileName)
                                mediaUrls.add(publicUrl)
                            }
                        }

                        statusText = "Submitting report..."
                        val payload = ReportPayload(
                            reporter_id = reporterId,
                            emergency_type = selectedType.key,
                            description = "",
                            severity = severityKey,
                            latitude = location.latitude,
                            longitude = location.longitude,
                            media_urls = mediaUrls
                        )
                        val response = SupabaseClientProvider.client.functions.invoke(
                            function = "submit-report",
                            body = payload
                        )
                        statusText = "Your emergency report has been submitted successfully."
                        isSuccessMessage = true
                        capturedImageUri = null
                        severityValue = 0.5f
                        selectedType = emergencyTypeOptions[1]

                        scope.launch {
                            kotlinx.coroutines.delay(10_000)
                            statusText = null
                            isSuccessMessage = false
                        }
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
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF2E7D32),
                disabledContainerColor = Color(0xFF2E7D32),
                contentColor = Color.White,
                disabledContentColor = Color.White
            )
        ) {
            Text(if (isSubmitting) "Submitting..." else "Submit Report", color = Color.White)
        }
    }
}