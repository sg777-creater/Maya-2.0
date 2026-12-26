package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.MayaMode
import com.example.data.model.MayaTone
import com.example.data.model.MayaVoices
import com.example.data.model.UserProfile
import com.example.data.supabase.SupabaseConfig
import com.example.ui.MayaUiState

@Composable
fun SetupScreen(
    state: MayaUiState,
    onSaveProfile: (UserProfile) -> Unit,
    onToggleVoiceReplies: (Boolean) -> Unit,
    onOpenVoicePicker: () -> Unit,
    onTestSupabase: () -> Unit,
    onSyncSupabaseNow: () -> Unit,
    onSignInSupabase: (String, String) -> Unit,
    onSignUpSupabase: (String, String) -> Unit,
    onSignOutSupabase: () -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var displayName by remember { mutableStateOf(state.profile.displayName) }
    var selectedTone by remember { mutableStateOf(MayaTone.fromApi(state.profile.preferredTone)) }
    var selectedMode by remember { mutableStateOf(MayaMode.fromApi(state.profile.activeMode)) }
    var wakeEnabled by remember { mutableStateOf(state.profile.wakeWordEnabled) }
    var authEmail by remember { mutableStateOf("") }
    var authPassword by remember { mutableStateOf("") }
    var showDeployGuide by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val activeVoice = MayaVoices.byId(state.selectedVoiceId)

    LaunchedEffect(state.profile) {
        displayName = state.profile.displayName
        selectedTone = MayaTone.fromApi(state.profile.preferredTone)
        selectedMode = MayaMode.fromApi(state.profile.activeMode)
        wakeEnabled = state.profile.wakeWordEnabled
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Persona & Supabase", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Customize Maya's voice vibe and live cloud sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    onClick = onToggleTheme,
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.testTag("toggle_theme_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (state.darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = "Toggle theme",
                            modifier = Modifier.size(16.dp),
                        )
                        Text(if (state.darkTheme) "Light" else "Dark", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // User profile & Persona
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text("Maya Persona (user_profiles)", style = MaterialTheme.typography.titleMedium)
                    }

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("What should Maya call you?") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_name_input"),
                    )

                    OutlinedButton(
                        onClick = onOpenVoicePicker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("setup_voice_picker_button"),
                    ) {
                        Text("Voice: ${activeVoice.name} (${activeVoice.roleLabel}) · Change (7)")
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Preferred Tone", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MayaTone.entries.forEach { tone ->
                                FilterChip(
                                    selected = selectedTone == tone,
                                    onClick = { selectedTone = tone },
                                    label = { Text(tone.label) },
                                )
                            }
                        }
                        Text(
                            text = selectedTone.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Active Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MayaMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedMode == mode,
                                    onClick = { selectedMode = mode },
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Hands-free \"Maya\" wake word", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = wakeEnabled, onCheckedChange = { wakeEnabled = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("बोलकर जवाब दें (Hindi TTS)", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = state.voiceRepliesEnabled,
                            onCheckedChange = onToggleVoiceReplies,
                            modifier = Modifier.testTag("voice_replies_switch"),
                        )
                    }

                    Button(
                        onClick = {
                            onSaveProfile(
                                state.profile.copy(
                                    displayName = displayName.trim().ifBlank { "Dost" },
                                    preferredTone = selectedTone.apiValue,
                                    activeMode = selectedMode.apiValue,
                                    wakeWordEnabled = wakeEnabled,
                                ),
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_profile_button"),
                    ) {
                        Text("Save Persona Preferences")
                    }
                }
            }
        }

        // Supabase Auth (Owner-isolated RLS session)
        item {
            val session = state.authSession
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (session.isSignedIn) Icons.Filled.VerifiedUser else Icons.Filled.Lock,
                            contentDescription = null,
                            tint = if (session.isSignedIn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("Supabase Account (RLS Auth)", style = MaterialTheme.typography.titleMedium)
                    }

                    if (session.isSignedIn) {
                        Text(
                            text = "Signed in as ${session.email ?: "user"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "Owner JWT kept in memory only — never written to plaintext storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onSignOutSupabase,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("supabase_signout_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    } else {
                        OutlinedTextField(
                            value = authEmail,
                            onValueChange = { authEmail = it },
                            label = { Text("Email") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("supabase_email_input"),
                        )
                        OutlinedTextField(
                            value = authPassword,
                            onValueChange = { authPassword = it },
                            label = { Text("Password (6+ chars)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("supabase_password_input"),
                        )
                        if (!session.errorMessage.isNullOrBlank()) {
                            Text(
                                text = session.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSignUpSupabase(authEmail, authPassword)
                                    authPassword = ""
                                },
                                enabled = !session.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("supabase_signup_button"),
                            ) {
                                Text("Sign Up")
                            }
                            Button(
                                onClick = {
                                    onSignInSupabase(authEmail, authPassword)
                                    authPassword = ""
                                },
                                enabled = !session.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("supabase_signin_button"),
                            ) {
                                if (session.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    Text("Sign In")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Supabase Status card (strictly BuildConfig — no secret inputs in UI)
        item {
            val status = state.supabaseStatus
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (status.urlConfigured && status.keyConfigured) Icons.Filled.CloudDone else Icons.Filled.CloudQueue,
                                contentDescription = null,
                                tint = if (status.urlConfigured && status.keyConfigured) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("Supabase Backend", style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                status.modeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    InfoRow("SUPABASE_URL", SupabaseConfig.sanitizedUrlHint())
                    InfoRow("PUBLISHABLE_KEY", SupabaseConfig.maskedKeyHint())
                    InfoRow("SERVICE_ROLE", "Server-side only (never in APK)")

                    Text(
                        text = status.lastSyncMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onTestSupabase,
                            enabled = !status.isChecking,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_supabase_button"),
                        ) {
                            Text("Test Health")
                        }
                        Button(
                            onClick = onSyncSupabaseNow,
                            enabled = !status.isChecking,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sync_supabase_button"),
                        ) {
                            if (status.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(Icons.Filled.Sync, null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync Now")
                        }
                    }
                }
            }
        }

        // Bundled SQL & Edge Function Architecture card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Code, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                        Text("Included Backend Blueprint", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Migration:\n" +
                            "supabase/migrations/20261225000000_maya_schema.sql\n" +
                            "• user_profiles · automation_rules · action_logs · memory_notes\n\n" +
                            "Edge Functions (JWT-verified):\n" +
                            "• /functions/v1/understand-screen\n" +
                            "• /functions/v1/route-intent\n" +
                            "• /functions/v1/draft-reply",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { showDeployGuide = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("view_deploy_guide_button"),
                    ) {
                        Text("View Deploy Commands")
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showDeployGuide) {
        val commands = """
supabase link --project-ref YOUR_PROJECT_REF
supabase db push
supabase functions deploy understand-screen
supabase functions deploy route-intent
supabase functions deploy draft-reply
supabase functions deploy chat-maya
        """.trimIndent()
        AlertDialog(
            onDismissRequest = { showDeployGuide = false },
            title = { Text("Deploy Supabase Backend") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "1. Add SUPABASE_URL & SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.\n" +
                            "2. Run these commands from the project root:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = commands,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(commands))
                        showDeployGuide = false
                    },
                ) {
                    Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Commands")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeployGuide = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
