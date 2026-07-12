package com.example.emergensee

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class ProfileDetails(
    val id: String,
    val full_name: String? = null,
    val role: String,
    val trust_score: Double = 0.5
)

private enum class ProfileView { MAIN, SETTINGS, HELP_CENTER }

@Composable
fun ProfileScreen(reporterId: String, onSignedOut: () -> Unit) {
    var view by remember { mutableStateOf(ProfileView.MAIN) }
    var profile by remember { mutableStateOf<ProfileDetails?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isSigningOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            profile = SupabaseClientProvider.client.postgrest["profiles"]
                .select { filter { eq("id", reporterId) } }
                .decodeSingle<ProfileDetails>()
        } catch (e: Exception) {
            errorText = "Failed to load profile: ${e.message}"
        } finally {
            isLoading = false
        }
    }

    when (view) {
        ProfileView.SETTINGS -> {
            Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
                ProfileSubHeader(title = "Settings") { view = ProfileView.MAIN }
                EmergencyContactsScreen(reporterId = reporterId)
            }
        }

        ProfileView.HELP_CENTER -> {
            Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
                ProfileSubHeader(title = "Help Center") { view = ProfileView.MAIN }
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Need help using Ermergensee?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "For support, questions, or to report an issue with the app, " +
                                "reach out to us and we'll get back to you as soon as possible.",
                        color = Color.Gray
                    )
                }
            }
        }

        ProfileView.MAIN -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .padding(20.dp)
            ) {
                Text(
                    text = "Profile",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    errorText?.let {
                        Text(text = it, color = Color(0xFFD32F2F), style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // --- Centered avatar + name ---
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFE0E0E0)),
                            contentAlignment = Alignment.Center
                        ) {
                            // TODO: replace with a real uploaded profile photo
                            // once photo upload is wired in for user profiles.
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = null,
                                tint = Color.DarkGray,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = profile?.full_name?.ifBlank { "Unnamed User" } ?: "Unnamed User",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(32.dp))
                    HorizontalDivider()

                    ProfileMenuItem(
                        icon = Icons.Filled.Settings,
                        label = "Settings",
                        onClick = { view = ProfileView.SETTINGS }
                    )
                    HorizontalDivider()
                    ProfileMenuItem(
                        icon = Icons.Filled.HelpOutline,
                        label = "Help Center",
                        onClick = { view = ProfileView.HELP_CENTER }
                    )
                    HorizontalDivider()

                    Spacer(modifier = Modifier.height(40.dp))

                    Button(
                        onClick = {
                            isSigningOut = true
                            scope.launch {
                                try {
                                    SupabaseClientProvider.client.auth.signOut()
                                    onSignedOut()
                                } catch (e: Exception) {
                                    errorText = "Sign out failed: ${e.message}"
                                } finally {
                                    isSigningOut = false
                                }
                            }
                        },
                        enabled = !isSigningOut,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                    ) {
                        Icon(imageVector = Icons.Filled.Logout, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isSigningOut) "Logging out..." else "Logout", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSubHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(imageVector = Icons.Filled.ArrowBack, contentDescription = "Back")
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ProfileMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.DarkGray)
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = label, modifier = Modifier.weight(1f))
        Icon(imageVector = Icons.Filled.ChevronRight, contentDescription = null, tint = Color.Gray)
    }
}