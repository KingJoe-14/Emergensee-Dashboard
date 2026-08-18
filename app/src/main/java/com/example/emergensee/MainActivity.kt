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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
    val media_urls: List<String> = emptyList(),
    val notified_authorities: List<String> = emptyList(),
    val description_audio_url: String? = null
)

data class AuthorityOption(val key: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

val authorityOptions = listOf(
    AuthorityOption("ambulance", "Ambulance", Icons.Filled.LocalHospital),
    AuthorityOption("fire_service", "Fire Service", Icons.Filled.LocalFireDepartment),
    AuthorityOption("police", "Police", Icons.Filled.LocalPolice),
    AuthorityOption("nadmo", "Nadmo", Icons.Filled.Public)
)

// TODO: replace with the real logged-in user's ID once Auth is wired up.
const val TEMP_REPORTER_ID = "f658809a-06c5-4458-9b22-50f17e5536e6"
const val MEDIA_BUCKET = "report-media"

enum class AppScreen { HOME, REPORT, SOS, RESPONDERS, PROFILE }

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
                        var currentScreen by remember { mutableStateOf(AppScreen.HOME) }

                        Scaffold(
                            bottomBar = {
                                if (currentScreen != AppScreen.REPORT) {
                                    NavigationBar {
                                        NavigationBarItem(
                                            selected = currentScreen == AppScreen.HOME,
                                            onClick = { currentScreen = AppScreen.HOME },
                                            icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                                            label = { Text("Home") }
                                        )
                                        NavigationBarItem(
                                            selected = currentScreen == AppScreen.SOS,
                                            onClick = { currentScreen = AppScreen.SOS },
                                            icon = { Icon(Icons.Filled.Warning, contentDescription = "SOS") },
                                            label = { Text("SOS") }
                                        )
                                        NavigationBarItem(
                                            selected = currentScreen == AppScreen.RESPONDERS,
                                            onClick = { currentScreen = AppScreen.RESPONDERS },
                                            icon = { Icon(Icons.Filled.Shield, contentDescription = "Responders") },
                                            label = { Text("Responders") }
                                        )
                                        NavigationBarItem(
                                            selected = currentScreen == AppScreen.PROFILE,
                                            onClick = { currentScreen = AppScreen.PROFILE },
                                            icon = { Icon(Icons.Filled.Person, contentDescription = "Profile") },
                                            label = { Text("Profile") }
                                        )
                                    }
                                }
                            }
                        ) { bottomPadding ->
                            when (currentScreen) {
                                AppScreen.HOME -> Box(modifier = Modifier.padding(bottomPadding)) {
                                    HomeScreen(onReportClick = { currentScreen = AppScreen.REPORT })
                                }
                                AppScreen.REPORT -> Box(modifier = Modifier.fillMaxSize()) {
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
                                            modifier = Modifier,
                                            reporterId = loggedInUserId!!,
                                            onClose = { currentScreen = AppScreen.HOME }
                                        )
                                    }
                                }
                                AppScreen.SOS -> Box(modifier = Modifier.padding(bottomPadding)) {
                                    SosScreen(reporterId = loggedInUserId!!)
                                }
                                AppScreen.RESPONDERS -> Box(modifier = Modifier.padding(bottomPadding)) {
                                    RespondersScreen(reporterId = loggedInUserId!!)
                                }
                                AppScreen.PROFILE -> Box(modifier = Modifier.padding(bottomPadding)) {
                                    ProfileScreen(
                                        reporterId = loggedInUserId!!,
                                        onSignedOut = {
                                            loggedInUserId = null
                                            currentScreen = AppScreen.HOME
                                        }
                                    )
                                }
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

// Same idea as createImageUri, but for video recording. Uses the same
// declared Pictures directory (file_paths.xml grants access to the whole
// folder, regardless of file extension), so no manifest changes needed.
private fun createVideoUri(context: android.content.Context): Uri {
    val picturesDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "")
    if (!picturesDir.exists()) picturesDir.mkdirs()
    val videoFile = File(picturesDir, "report_${System.currentTimeMillis()}.mp4")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", videoFile)
}

// Returns a plain File (not a content:// Uri) for the voice-note
// recording — MediaRecorder writes directly to a file path, not a Uri.
private fun createAudioFile(context: android.content.Context): File {
    val picturesDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "")
    if (!picturesDir.exists()) picturesDir.mkdirs()
    return File(picturesDir, "report_audio_${System.currentTimeMillis()}.m4a")
}

@Composable
fun ReportFormScreen(modifier: Modifier = Modifier, reporterId: String, onClose: () -> Unit = {}) {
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

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasAudioPermission = granted }

    // --- Description mode: "text" or "voice" ---
    var descriptionMode by remember { mutableStateOf("text") }
    var descriptionText by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var recordedAudioFile by remember { mutableStateOf<File?>(null) }
    var mediaRecorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var isPlayingBack by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }

    // --- Camera capture state ---
    // "photo" or "video" — tracks which capture type was requested, so
    // that after a permission grant we launch the correct one.
    var pendingCaptureType by remember { mutableStateOf("photo") }
    var pendingImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingVideoUri by remember { mutableStateOf<Uri?>(null) }
    var capturedImageUri by remember { mutableStateOf<Uri?>(null) }
    var capturedVideoUri by remember { mutableStateOf<Uri?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            capturedImageUri = pendingImageUri
            capturedVideoUri = null // photo and video are mutually exclusive
        }
    }

    val videoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        if (success) {
            capturedVideoUri = pendingVideoUri
            capturedImageUri = null // photo and video are mutually exclusive
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            if (pendingCaptureType == "video") {
                val uri = createVideoUri(context)
                pendingVideoUri = uri
                videoLauncher.launch(uri)
            } else {
                val uri = createImageUri(context)
                pendingImageUri = uri
                cameraLauncher.launch(uri)
            }
        }
    }


    var selectedType by remember { mutableStateOf(emergencyTypeOptions[1]) } // default: Fire
    var severityValue by remember { mutableFloatStateOf(0.5f) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isSuccessMessage by remember { mutableStateOf(false) }
    var currentStep by remember { mutableStateOf(1) }
    var selectedAuthorities by remember { mutableStateOf(setOf<String>()) }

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
            .navigationBarsPadding()
    ) {
        // --- Static header: stays fixed, doesn't scroll away ---
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                }
                IconButton(onClick = onClose) {
                    Icon(imageVector = Icons.Filled.Close, contentDescription = "Close")
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }

        // --- Scrollable body: everything else scrolls independently ---
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {

            if (currentStep == 1) {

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

                // --- Two capture options: Take Photo or Record Video ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            pendingCaptureType = "photo"
                            if (hasCameraPermission) {
                                val uri = createImageUri(context)
                                pendingImageUri = uri
                                cameraLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Take Photo")
                    }
                    OutlinedButton(
                        onClick = {
                            pendingCaptureType = "video"
                            if (hasCameraPermission) {
                                val uri = createVideoUri(context)
                                pendingVideoUri = uri
                                videoLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = Icons.Filled.Videocam, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Record Video")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // --- Preview: shows whichever of photo/video was captured ---
                if (capturedImageUri != null || capturedVideoUri != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(width = 1.dp, color = Color(0xFFE0E0E0), shape = RoundedCornerShape(12.dp)),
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
                            // No thumbnail generation for video yet — showing a
                            // clear "attached" indicator instead of a fake preview.
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(imageVector = Icons.Filled.Videocam, contentDescription = null, tint = Color(0xFF2E7D32))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Video attached", color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // --- Description: text or voice note ---
                Text(
                    text = "Description",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF212121)
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    listOf("text" to "Type", "voice" to "Voice Note").forEach { (mode, label) ->
                        val selected = descriptionMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) Color(0xFF212121) else Color(0xFFF5F5F5))
                                .clickable { descriptionMode = mode }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = label, color = if (selected) Color.White else Color.DarkGray, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                if (descriptionMode == "text") {
                    OutlinedTextField(
                        value = descriptionText,
                        onValueChange = { descriptionText = it },
                        label = { Text("Describe what's happening") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                } else {
                    // --- Voice note recording ---
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(width = 1.dp, color = Color(0xFFE0E0E0), shape = RoundedCornerShape(12.dp))
                            .padding(16.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            if (recordedAudioFile == null) {
                                IconButton(
                                    onClick = {
                                        if (!hasAudioPermission) {
                                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            return@IconButton
                                        }
                                        if (!isRecording) {
                                            val file = createAudioFile(context)
                                            val recorder = if (android.os.Build.VERSION.SDK_INT >= 31) {
                                                android.media.MediaRecorder(context)
                                            } else {
                                                @Suppress("DEPRECATION")
                                                android.media.MediaRecorder()
                                            }
                                            recorder.apply {
                                                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                                                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                                                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                                                setOutputFile(file.absolutePath)
                                                prepare()
                                                start()
                                            }
                                            mediaRecorder = recorder
                                            recordedAudioFile = file
                                            isRecording = true
                                        } else {
                                            mediaRecorder?.apply {
                                                stop()
                                                release()
                                            }
                                            mediaRecorder = null
                                            isRecording = false
                                        }
                                    },
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(if (isRecording) Color(0xFFD32F2F) else Color(0xFF2E7D32))
                                ) {
                                    Icon(
                                        imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                        contentDescription = "Record",
                                        tint = Color.White
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (isRecording) "Recording... tap to stop" else "Tap to record a voice note",
                                    color = Color.Gray,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val file = recordedAudioFile ?: return@IconButton
                                            if (!isPlayingBack) {
                                                val player = android.media.MediaPlayer().apply {
                                                    setDataSource(file.absolutePath)
                                                    prepare()
                                                    start()
                                                    setOnCompletionListener { isPlayingBack = false }
                                                }
                                                mediaPlayer = player
                                                isPlayingBack = true
                                            } else {
                                                mediaPlayer?.stop()
                                                mediaPlayer?.release()
                                                mediaPlayer = null
                                                isPlayingBack = false
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingBack) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = "Play back",
                                            tint = Color(0xFF2E7D32)
                                        )
                                    }
                                    Text("Voice note recorded", fontWeight = FontWeight.SemiBold)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(onClick = {
                                        recordedAudioFile?.delete()
                                        recordedAudioFile = null
                                    }) {
                                        Icon(imageVector = Icons.Filled.Delete, contentDescription = "Delete recording", tint = Color(0xFFD32F2F))
                                    }
                                }
                            }
                        }
                    }
                }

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
                        currentStep = 2
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text("Next", color = Color.White)
                }
                Spacer(modifier = Modifier.height(32.dp))

            } else {
                // --- Step 2: Authorities selection ---
                Text(
                    text = "Authorities",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF212121)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Which government services should we call?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF616161)
                )
                Spacer(modifier = Modifier.height(20.dp))

                authorityOptions.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { option ->
                            val isSelected = option.key in selectedAuthorities
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color(0xFFD32F2F) else Color(0xFFE0E0E0),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .background(if (isSelected) Color(0xFFFFEBEE) else Color.White)
                                    .clickable {
                                        selectedAuthorities = if (isSelected) {
                                            selectedAuthorities - option.key
                                        } else {
                                            selectedAuthorities + option.key
                                        }
                                    }
                                    .padding(vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = option.icon,
                                    contentDescription = option.label,
                                    tint = if (isSelected) Color(0xFFD32F2F) else Color.DarkGray
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = option.label,
                                    color = if (isSelected) Color(0xFFD32F2F) else Color.DarkGray,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { currentStep = 1 },
                        modifier = Modifier.weight(1f).height(50.dp),
                        enabled = !isSubmitting
                    ) {
                        Text("Back")
                    }

                    Button(
                        onClick = {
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
                                    capturedVideoUri?.let { uri ->
                                        statusText = "Uploading video..."
                                        val inputStream = context.contentResolver.openInputStream(uri)
                                        val bytes = inputStream?.readBytes()
                                        inputStream?.close()

                                        if (bytes != null) {
                                            val fileName = "reports/${System.currentTimeMillis()}.mp4"
                                            SupabaseClientProvider.client.storage
                                                .from(MEDIA_BUCKET)
                                                .upload(fileName, bytes)

                                            val publicUrl = SupabaseClientProvider.client.storage
                                                .from(MEDIA_BUCKET)
                                                .publicUrl(fileName)
                                            mediaUrls.add(publicUrl)
                                        }
                                    }

                                    // --- Upload voice-note description, if recorded ---
                                    var descriptionAudioUrl: String? = null
                                    recordedAudioFile?.let { file ->
                                        statusText = "Uploading voice note..."
                                        val bytes = file.readBytes()
                                        val fileName = "reports/${System.currentTimeMillis()}_desc.m4a"
                                        SupabaseClientProvider.client.storage
                                            .from(MEDIA_BUCKET)
                                            .upload(fileName, bytes)
                                        descriptionAudioUrl = SupabaseClientProvider.client.storage
                                            .from(MEDIA_BUCKET)
                                            .publicUrl(fileName)
                                    }

                                    statusText = "Submitting report..."
                                    val payload = ReportPayload(
                                        reporter_id = reporterId,
                                        emergency_type = selectedType.key,
                                        description = descriptionText,
                                        severity = severityKey,
                                        latitude = location.latitude,
                                        longitude = location.longitude,
                                        media_urls = mediaUrls,
                                        notified_authorities = selectedAuthorities.toList(),
                                        description_audio_url = descriptionAudioUrl
                                    )
                                    SupabaseClientProvider.client.functions.invoke(
                                        function = "submit-report",
                                        body = payload
                                    )
                                    statusText = "Your emergency report has been submitted successfully."
                                    isSuccessMessage = true
                                    capturedImageUri = null
                                    capturedVideoUri = null
                                    severityValue = 0.5f
                                    selectedType = emergencyTypeOptions[1]
                                    selectedAuthorities = emptySet()
                                    currentStep = 1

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
                        modifier = Modifier.weight(1f).height(50.dp),
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                    ) {
                        Text(if (isSubmitting) "Submitting..." else "Confirm Services", color = Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}