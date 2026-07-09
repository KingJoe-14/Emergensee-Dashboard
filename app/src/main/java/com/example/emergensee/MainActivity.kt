package com.example.emergensee

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.emergensee.ui.theme.EmergenseeTheme
import io.github.jan.supabase.functions.functions
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import androidx.compose.ui.Alignment
import io.ktor.client.call.body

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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EmergenseeTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    TestReportScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
fun TestReportScreen(modifier: Modifier = Modifier) {
    var resultText by remember { mutableStateOf("Tap the button to send a test report.") }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "Ermergensee — Test Report", style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(24.dp))
        Text(text = resultText)
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            enabled = !isLoading,
            onClick = {
                isLoading = true
                resultText = "Sending..."
                scope.launch {
                    try {
                        val payload = ReportPayload(
                            reporter_id = "f658809a-06c5-4458-9b22-50f17e5536e6",
                            emergency_type = "fire",
                            description = "Test report from Kotlin app",
                            severity = "moderate",
                            latitude = 5.6037,
                            longitude = -0.1870
                        )
                        val response = SupabaseClientProvider.client.functions.invoke(
                            function = "submit-report",
                            body = payload
                        )
                        resultText = "Success: ${response.body<String>()}"
                    } catch (e: Exception) {
                        resultText = "Error: ${e.message}"
                    } finally {
                        isLoading = false
                    }
                }
            }
        ) {
            Text(if (isLoading) "Sending..." else "Send Test Report")
        }
    }
}