package com.example.emergensee

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.UUID

// Shared accent color for the auth screen (and logo) — red instead of purple/green.
private val AccentRed = Color(0xFFD32F2F)

@Serializable
data class NewProfile(
    val id: String,
    val full_name: String,
    val role: String = "community",
    val trust_score: Double = 0.5
)

@Composable
fun AuthScreen(onAuthSuccess: (userId: String) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var isSignUpMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    // Minimal shape used only to check whether a profile row exists.
    @Serializable
    data class ProfileIdOnly(val id: String)

    // Ensures a profile row exists for a user, regardless of how they signed in.
    // Safe to call every time — does nothing if the profile already exists.
    suspend fun ensureProfileExists(userId: String, name: String) {
        val existing = try {
            SupabaseClientProvider.client.postgrest["profiles"]
                .select { filter { eq("id", userId) } }
                .decodeSingleOrNull<ProfileIdOnly>()
        } catch (e: Exception) {
            statusText = "Profile check failed: ${e.message}"
            null
        }

        if (existing == null) {
            try {
                SupabaseClientProvider.client.postgrest["profiles"].insert(
                    NewProfile(id = userId, full_name = name.ifBlank { "New User" })
                )
            } catch (e: Exception) {
                statusText = "Profile creation failed: ${e.message}"
            }
        }
    }

    fun signInWithGoogle() {
        isLoading = true
        statusText = null
        scope.launch {
            try {
                val credentialManager = CredentialManager.create(context)

                // Google requires a SHA-256 hashed nonce in the request,
                // but Supabase needs the original raw nonce to verify the
                // ID token against. Generate one raw nonce, hash it for
                // Google, and pass the raw one to Supabase afterward.
                val rawNonce = UUID.randomUUID().toString()
                val hashedNonce = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(rawNonce.toByteArray())
                    .joinToString("") { "%02x".format(it) }

                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(context.getString(R.string.google_web_client_id))
                    .setAutoSelectEnabled(false)
                    .setNonce(hashedNonce)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val result = credentialManager.getCredential(
                    request = request,
                    context = context as Activity
                )

                val googleIdTokenCredential = GoogleIdTokenCredential
                    .createFrom(result.credential.data)
                val idToken = googleIdTokenCredential.idToken

                SupabaseClientProvider.client.auth.signInWith(IDToken) {
                    this.idToken = idToken
                    provider = Google
                    nonce = rawNonce
                }

                val userId = SupabaseClientProvider.client.auth.currentUserOrNull()?.id
                if (userId == null) {
                    statusText = "Google sign-in failed. Please try again."
                    isLoading = false
                    return@launch
                }

                ensureProfileExists(userId, googleIdTokenCredential.displayName ?: "New User")
                onAuthSuccess(userId)
            } catch (e: GetCredentialException) {
                statusText = "Google sign-in cancelled or unavailable: ${e.message}"
            } catch (e: Exception) {
                statusText = "Error: ${e.message}"
            } finally {
                isLoading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // --- Emergency logo mark ---
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(AccentRed),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Emergency logo",
                tint = Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Ermergensee",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = AccentRed
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isSignUpMode) "Create an account" else "Sign in to continue",
            color = Color(0xFF616161)
        )
        Spacer(modifier = Modifier.height(32.dp))

        if (isSignUpMode) {
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text("Full Name") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentRed,
                    focusedLabelColor = AccentRed,
                    cursorColor = AccentRed
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim() },
            label = { Text("Email") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentRed,
                focusedLabelColor = AccentRed,
                cursorColor = AccentRed
            ),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Email,
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None,
                autoCorrectEnabled = false
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentRed,
                focusedLabelColor = AccentRed,
                cursorColor = AccentRed
            ),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(20.dp))

        statusText?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = AccentRed)
            Spacer(modifier = Modifier.height(12.dp))
        }

        Button(
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
            onClick = {
                if (email.isBlank() || password.isBlank() || (isSignUpMode && fullName.isBlank())) {
                    statusText = "Please fill in all fields."
                    return@Button
                }
                isLoading = true
                statusText = null
                scope.launch {
                    try {
                        if (isSignUpMode) {
                            // 1. Create the auth user
                            SupabaseClientProvider.client.auth.signUpWith(Email) {
                                this.email = email
                                this.password = password
                            }
                            // 2. Get the newly created user's ID
                            val userId = SupabaseClientProvider.client.auth.currentUserOrNull()?.id
                            if (userId == null) {
                                statusText = "Sign up succeeded but no session found. Try signing in."
                                isLoading = false
                                return@launch
                            }
                            // 3. Create the matching profile row
                            SupabaseClientProvider.client.postgrest["profiles"].insert(
                                NewProfile(id = userId, full_name = fullName)
                            )
                            onAuthSuccess(userId)
                        } else {
                            SupabaseClientProvider.client.auth.signInWith(Email) {
                                this.email = email
                                this.password = password
                            }
                            val userId = SupabaseClientProvider.client.auth.currentUserOrNull()?.id
                            if (userId == null) {
                                statusText = "Sign in failed. Please try again."
                                isLoading = false
                                return@launch
                            }
                            onAuthSuccess(userId)
                        }
                    } catch (e: Exception) {
                        statusText = "Error: ${e.message}"
                    } finally {
                        isLoading = false
                    }
                }
            }
        ) {
            Text(
                if (isLoading) "Please wait..." else if (isSignUpMode) "Sign Up" else "Sign In",
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(modifier = Modifier.weight(1f))
            Text(text = "  or  ", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            HorizontalDivider(modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            enabled = !isLoading,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF3C4043)),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFDADCE0)),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            onClick = { signInWithGoogle() }
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_google_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text("Sign in with Google")
        }

        Spacer(modifier = Modifier.height(16.dp))

        TextButton(
            colors = ButtonDefaults.textButtonColors(contentColor = AccentRed),
            onClick = { isSignUpMode = !isSignUpMode; statusText = null }
        ) {
            Text(
                if (isSignUpMode) "Already have an account? Sign In"
                else "Don't have an account? Sign Up"
            )
        }
    }
}