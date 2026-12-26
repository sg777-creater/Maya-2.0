package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatBubble
import com.example.data.model.MayaMode
import com.example.data.model.ScreenSnapshot
import com.example.domain.MayaPersonaEngine
import com.example.ui.MayaUiState
import com.example.ui.components.MayaVoiceOrb

@Composable
fun HomeScreen(
    state: MayaUiState,
    onTapOrb: () -> Unit,
    onCommandInputChange: (String) -> Unit,
    onSubmitCommand: () -> Unit,
    onStartVoiceDictation: () -> Unit,
    onToggleAutonomous: (Boolean) -> Unit,
    onRunScenario: (label: String, command: String, snapshot: ScreenSnapshot?) -> Unit,
    onOpenRulesTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val greeting = MayaPersonaEngine.greeting(
        profile = state.profile,
        wakeActive = state.profile.wakeWordEnabled,
        muted = state.isMuted,
        killed = state.killSwitchActive,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface,
                    ),
                ),
            ),
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MayaVoiceOrb(
                        wakeState = state.wakeState,
                        audioLevel = state.audioLevel,
                        isMuted = state.isMuted,
                        killSwitchActive = state.killSwitchActive,
                        onTapOrb = onTapOrb,
                    )
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tap orb to simulate \"Maya\" wake · ${MayaMode.fromApi(state.profile.activeMode).label} mode",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = if (state.autonomousMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (state.autonomousMode) "Autonomous Mode" else "Confirm Every Action",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            Text(
                                text = if (state.autonomousMode) {
                                    "Acts faster on rules; Stop button always cuts power."
                                } else {
                                    "Shows human-in-the-loop sheet before sending."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.autonomousMode,
                            onCheckedChange = onToggleAutonomous,
                            modifier = Modifier.testTag("autonomous_mode_switch"),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusMiniChip(
                        icon = Icons.Filled.Hearing,
                        label = "Wake",
                        active = state.profile.wakeWordEnabled && !state.isMuted && !state.killSwitchActive,
                        onClick = onTapOrb,
                    )
                    StatusMiniChip(
                        icon = Icons.Filled.ScreenshotMonitor,
                        label = "Screen",
                        active = state.mediaProjectionActive,
                        onClick = onOpenRulesTab,
                    )
                    StatusMiniChip(
                        icon = Icons.Filled.NotificationsActive,
                        label = "Notif",
                        active = state.notificationBridgeConnected,
                        onClick = onOpenRulesTab,
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Try a Hinglish demo flow",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssistChip(
                            onClick = {
                                onRunScenario(
                                    "WhatsApp · Arjun",
                                    "Maya, reply to Arjun on WhatsApp saying I'm 10 min late",
                                    ScreenSnapshot(
                                        appPackage = "com.whatsapp",
                                        appLabel = "WhatsApp",
                                        senderName = "Arjun",
                                        visibleText = "Bro kahan tak pahuncha? Turf slot start hone wala hai!",
                                        capturedVia = "Demo Context",
                                    ),
                                )
                            },
                            label = { Text("Reply Arjun (late)") },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("demo_whatsapp_arjun"),
                        )
                        AssistChip(
                            onClick = {
                                onRunScenario(
                                    "WhatsApp · Mom",
                                    "Maya, Mom ko WhatsApp reply draft karo about chai",
                                    ScreenSnapshot(
                                        appPackage = "com.whatsapp",
                                        appLabel = "WhatsApp",
                                        senderName = "Mom",
                                        visibleText = "Beta kab tak ghar aa raha hai? Chai banaoon?",
                                        capturedVia = "Demo Context",
                                    ),
                                )
                            },
                            label = { Text("Mom chai reply") },
                            modifier = Modifier.testTag("demo_whatsapp_mom"),
                        )
                        AssistChip(
                            onClick = {
                                onRunScenario(
                                    "YouTube",
                                    "Maya, pause YouTube video",
                                    ScreenSnapshot(
                                        appPackage = "com.google.android.youtube",
                                        appLabel = "YouTube",
                                        senderName = null,
                                        visibleText = "Playing: Late Night Lo-Fi Coding Mix",
                                        capturedVia = "AccessibilityBridge",
                                    ),
                                )
                            },
                            label = { Text("Pause YouTube") },
                            leadingIcon = { Icon(Icons.Filled.PauseCircle, null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("demo_youtube_pause"),
                        )
                        AssistChip(
                            onClick = {
                                onRunScenario(
                                    "Memory",
                                    "Maya remember I prefer adrak chai over coffee after 5pm",
                                    null,
                                )
                            },
                            label = { Text("Save chai note") },
                            modifier = Modifier.testTag("demo_save_memory"),
                        )
                    }
                }
            }

            items(state.chat, key = { it.id }) { bubble ->
                ChatBubbleItem(bubble)
            }

            item { Spacer(modifier = Modifier.height(6.dp)) }
        }

        // Voice / Text Composer
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onStartVoiceDictation,
                    modifier = Modifier.testTag("composer_mic_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Speak command to Maya",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = state.commandInput,
                    onValueChange = onCommandInputChange,
                    placeholder = {
                        Text(
                            "Bol ya type kar… e.g. \"Reply Arjun\"",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSubmitCommand() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_text_input"),
                )

                IconButton(
                    onClick = onSubmitCommand,
                    enabled = state.commandInput.isNotBlank(),
                    modifier = Modifier.testTag("command_send_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.commandInput.isNotBlank()) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send command",
                            tint = if (state.commandInput.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMiniChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = "$label · ${if (active) "On" else "Off"}",
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChatBubbleItem(bubble: ChatBubble) {
    val isMaya = bubble.fromMaya
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMaya) Arrangement.Start else Arrangement.End,
    ) {
        Surface(
            color = if (isMaya) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMaya) 4.dp else 18.dp,
                bottomEnd = if (isMaya) 18.dp else 4.dp,
            ),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!bubble.tag.isNullOrBlank()) {
                    Text(
                        text = bubble.tag.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMaya) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                }
                Text(
                    text = bubble.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isMaya) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = bubble.timestampLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
