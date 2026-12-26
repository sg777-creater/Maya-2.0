package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AutomationRule
import com.example.ui.MayaUiState

@Composable
fun RulesScreen(
    state: MayaUiState,
    onToggleRule: (AutomationRule, Boolean) -> Unit,
    onAddRule: (appPackage: String, trigger: String, prompt: String, autoReply: Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onRequestWakePermission: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onStopMediaProjection: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddRuleDialog by remember { mutableStateOf(false) }
    var disclosureType by remember { mutableStateOf<BridgeDisclosure?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Rules & Bridges", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Play-policy safe opt-ins and automation triggers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = { showAddRuleDialog = true },
                    modifier = Modifier.testTag("add_rule_button"),
                ) {
                    Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        item {
            Text(
                text = "ANDROID CAPABILITIES (USER OPT-IN)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            CapabilityCard(
                icon = Icons.Filled.Mic,
                title = "Hands-Free Wake Service",
                subtitle = "On-device \"Maya\" detector inside microphone Foreground Service with Mute & Stop notification actions.",
                statusLabel = if (state.profile.wakeWordEnabled && !state.killSwitchActive) "Enabled" else "Off",
                isActive = state.profile.wakeWordEnabled && !state.killSwitchActive,
                actionLabel = "Grant / Start",
                testTag = "bridge_wake_button",
                onAction = onRequestWakePermission,
            )
        }

        item {
            CapabilityCard(
                icon = Icons.Filled.ScreenshotMonitor,
                title = "Screen Context (MediaProjection)",
                subtitle = "Captures screen context only when you explicitly approve Android's screen-sharing dialog.",
                statusLabel = if (state.mediaProjectionActive) "Sharing" else "Off",
                isActive = state.mediaProjectionActive,
                actionLabel = if (state.mediaProjectionActive) "Stop Sharing" else "Enable",
                testTag = "bridge_screen_button",
                onAction = {
                    if (state.mediaProjectionActive) onStopMediaProjection()
                    else disclosureType = BridgeDisclosure.MEDIA_PROJECTION
                },
            )
        }

        item {
            CapabilityCard(
                icon = Icons.Filled.NotificationsActive,
                title = "Notification Listener Bridge",
                subtitle = "Reads incoming WhatsApp notifications strictly in memory to prepare draft replies for your approval.",
                statusLabel = if (state.notificationBridgeConnected) "Connected" else "Setup Needed",
                isActive = state.notificationBridgeConnected,
                actionLabel = "Open Settings",
                testTag = "bridge_notif_button",
                onAction = { disclosureType = BridgeDisclosure.NOTIFICATION },
            )
        }

        item {
            CapabilityCard(
                icon = Icons.Filled.AccessibilityNew,
                title = "Accessibility Bridge (Optional)",
                subtitle = "Scoped strictly to WhatsApp & YouTube. Skips password fields. Never sends messages silently.",
                statusLabel = if (state.accessibilityBridgeConnected) "Connected" else "Optional",
                isActive = state.accessibilityBridgeConnected,
                actionLabel = "Configure",
                testTag = "bridge_accessibility_button",
                onAction = { disclosureType = BridgeDisclosure.ACCESSIBILITY },
            )
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Filled.BatteryAlert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("Background Wake & OEM Constraints", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = "• Android 12–16 keeps a persistent notification whenever the mic Foreground Service runs.\n" +
                            "• Third-party Play apps cannot hold privileged DSP hotword permissions (CAPTURE_AUDIO_HOTWORD), so screen-off wake depends on WakeLock + unrestricted battery mode.\n" +
                            "• On Xiaomi/MIUI, OnePlus, Samsung & Vivo, disable aggressive app sleep / autostart limits for reliable background wake.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier.testTag("open_battery_settings_button"),
                    ) {
                        Text("Open Battery Optimization Settings")
                    }
                }
            }
        }

        item {
            Text(
                text = "AUTOMATION RULES (${state.rules.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        items(state.rules, key = { it.id }) { rule ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = rule.appPackage.substringAfterLast('.').replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = rule.autoReplyEnabled,
                                onCheckedChange = { onToggleRule(rule, it) },
                            )
                            IconButton(onClick = { onDeleteRule(rule.id) }) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete rule",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "Keywords: ${rule.triggerKeyword}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = rule.systemPrompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showAddRuleDialog) {
        AddRuleDialog(
            onDismiss = { showAddRuleDialog = false },
            onSave = { pkg, kw, prompt, auto ->
                onAddRule(pkg, kw, prompt, auto)
                showAddRuleDialog = false
            },
        )
    }

    disclosureType?.let { disclosure ->
        AlertDialog(
            onDismissRequest = { disclosureType = null },
            title = { Text(disclosure.title) },
            text = { Text(disclosure.body) },
            confirmButton = {
                Button(
                    onClick = {
                        disclosureType = null
                        when (disclosure) {
                            BridgeDisclosure.MEDIA_PROJECTION -> onRequestMediaProjection()
                            BridgeDisclosure.NOTIFICATION -> onOpenNotificationSettings()
                            BridgeDisclosure.ACCESSIBILITY -> onOpenAccessibilitySettings()
                        }
                    },
                ) {
                    Text("I Understand, Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { disclosureType = null }) { Text("Cancel") }
            },
        )
    }
}

private enum class BridgeDisclosure(val title: String, val body: String) {
    MEDIA_PROJECTION(
        "Enable Screen Context?",
        "Maya will start Android's official screen-capture consent dialog. Screen frames are only summarized when you ask, and you can tap Stop in the persistent notification anytime.",
    ),
    NOTIFICATION(
        "Notification Listener Disclosure",
        "Maya uses NotificationListenerService only for WhatsApp and WhatsApp Business message previews so she can draft warm replies. Nothing is sent without your approval unless Autonomous Mode is switched on.",
    ),
    ACCESSIBILITY(
        "Accessibility Service Disclosure",
        "This optional bridge is strictly scoped to WhatsApp, WhatsApp Business, and YouTube. Maya skips all password fields, keeps visible text in memory only, and never silently sends external messages.",
    ),
}

@Composable
private fun CapabilityCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusLabel: String,
    isActive: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (isActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                Surface(
                    color = if (isActive) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier.testTag(testTag),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun AddRuleDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, Boolean) -> Unit,
) {
    var appPackage by remember { mutableStateOf("com.whatsapp") }
    var keyword by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("Warm Hinglish reply under 2 lines.") }
    var autoReply by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Automation Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = appPackage,
                    onValueChange = { appPackage = it },
                    label = { Text("App package") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    label = { Text("Trigger keywords (e.g. meeting|lunch)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Maya tone / instruction") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Enable trigger", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoReply, onCheckedChange = { autoReply = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(appPackage, keyword, prompt, autoReply) },
                enabled = appPackage.isNotBlank() && keyword.isNotBlank(),
            ) {
                Text("Save Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
