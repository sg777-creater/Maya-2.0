package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatBubble
import com.example.data.model.MayaAiMode
import com.example.data.model.MayaVoices
import com.example.data.model.ScreenSnapshot
import com.example.data.model.WakeState
import com.example.domain.MayaPersonaEngine
import com.example.ui.MayaUiState
import com.example.ui.components.MayaVoiceOrb

@Composable
fun HomeScreen(
    state: MayaUiState,
    onTapOrb: () -> Unit,
    onToggleLiveTalk: () -> Unit,
    onOpenVoicePicker: () -> Unit,
    onSelectAiMode: (MayaAiMode) -> Unit,
    onPickImage: () -> Unit,
    onClearAttachedImage: () -> Unit,
    onClearChat: () -> Unit,
    onCommandInputChange: (String) -> Unit,
    onSubmitCommand: () -> Unit,
    onToggleAutonomous: (Boolean) -> Unit,
    onRunScenario: (label: String, command: String, snapshot: ScreenSnapshot?) -> Unit,
    onOpenRulesTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeVoice = MayaVoices.byId(state.selectedVoiceId)
    val greeting = MayaPersonaEngine.greeting(
        profile = state.profile.copy(voiceId = activeVoice.id),
        wakeActive = state.profile.wakeWordEnabled,
        muted = state.isMuted,
        killed = state.killSwitchActive,
    )

    val listState = rememberLazyListState()
    LaunchedEffect(state.chat.size, state.streamingText != null, state.streamingText?.length ?: 0) {
        val lastIndex = listState.layoutInfo.totalItemsCount - 1
        if (lastIndex >= 0) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    val canSend = state.commandInput.isNotBlank() || state.attachedImage != null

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
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MayaVoiceOrb(
                        wakeState = when {
                            state.streamingText != null -> WakeState.THINKING
                            state.liveTalk.isActive && state.liveTalk.isSpeaking -> WakeState.SPEAKING
                            state.liveTalk.isActive -> WakeState.CAPTURING_COMMAND
                            else -> state.wakeState
                        },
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
                    Spacer(modifier = Modifier.height(10.dp))

                    // Primary Live Talk & 7-Voice Switcher row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onToggleLiveTalk,
                            shape = RoundedCornerShape(999.dp),
                            color = if (state.liveTalk.isActive) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("live_talk_toggle_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (state.liveTalk.isActive) Icons.Filled.Stop else Icons.Filled.GraphicEq,
                                    contentDescription = if (state.liveTalk.isActive) "Stop Live Talk" else "Start Live Talk",
                                    tint = if (state.liveTalk.isActive) MaterialTheme.colorScheme.onSecondary
                                    else MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (state.liveTalk.isActive) "Live ON · Stop" else "Live Talk",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (state.liveTalk.isActive) MaterialTheme.colorScheme.onSecondary
                                    else MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenVoicePicker,
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(999.dp))
                                .testTag("open_voice_picker_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Filled.RecordVoiceOver,
                                    contentDescription = "Choose from 7 Hindi female voices",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${activeVoice.name} · 7 Voices",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    if (state.liveTalk.isActive) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.liveTalk.partialTranscript.ifBlank { state.liveTalk.statusHint },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // 4-Mode Gemini AI Brain Selector
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MayaAiMode.entries.forEach { mode ->
                            val selected = mode == state.selectedAiMode
                            val modeIcon = when (mode) {
                                MayaAiMode.SMART_AI -> Icons.Filled.AutoAwesome
                                MayaAiMode.FRIEND_CHAT -> Icons.Filled.Favorite
                                MayaAiMode.STUDY_TUTOR -> Icons.Filled.School
                                MayaAiMode.PRO_ASSISTANT -> Icons.Filled.Bolt
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectAiMode(mode) },
                                label = { Text(mode.label, maxLines = 1) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = modeIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                                ),
                                modifier = Modifier.testTag("ai_mode_${mode.id}"),
                            )
                        }
                    }
                    Text(
                        text = "Gemini · ${state.selectedAiMode.subtitle}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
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
                                    "Acts like her own phone; Stop always pauses instantly."
                                } else {
                                    "Asks you before sending messages."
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

            // Compact Status & AI Power Actions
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(
                        onClick = onPickImage,
                        label = { Text("फ़ोटो पूछो") },
                        leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip_ask_photo"),
                    )
                    AssistChip(
                        onClick = { onCommandInputChange("इसे अंग्रेज़ी में अनुवाद करो: ") },
                        label = { Text("Translate") },
                        leadingIcon = { Icon(Icons.Filled.Translate, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip_translate"),
                    )
                    AssistChip(
                        onClick = {
                            onRunScenario(
                                "Summarize",
                                "जो स्क्रीन पर है या मेरी पिछली बातचीत है, उसका छोटा और सटीक सारांश (summary) हिंदी में दो।",
                                null,
                            )
                        },
                        label = { Text("Summarize") },
                        leadingIcon = { Icon(Icons.Filled.Summarize, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip_summarize"),
                    )
                    AssistChip(
                        onClick = { onCommandInputChange("मेरे लिए एक साफ़ और प्रोफ़ेशनल मैसेज लिखो: ") },
                        label = { Text("Write/Draft") },
                        leadingIcon = { Icon(Icons.Filled.EditNote, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip_write_draft"),
                    )
                    AssistChip(
                        onClick = { onCommandInputChange("आसान भाषा में उदाहरण के साथ समझाओ: ") },
                        label = { Text("Explain/Code") },
                        leadingIcon = { Icon(Icons.Filled.Code, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip_explain_code"),
                    )
                    AssistChip(
                        onClick = onClearChat,
                        label = { Text("New Chat") },
                        leadingIcon = { Icon(Icons.Filled.AddComment, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("chip_new_chat"),
                    )
                    AssistChip(
                        onClick = { onRunScenario("Phone", "बैटरी कितनी है और समय क्या हुआ?", null) },
                        label = { Text("Battery & Time") },
                        modifier = Modifier.testTag("chip_battery_time"),
                    )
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
                        label = { Text("Reply Arjun") },
                        modifier = Modifier.testTag("demo_whatsapp_arjun"),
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
                        modifier = Modifier.testTag("demo_pause_youtube"),
                    )
                }
            }

            items(state.chat, key = { it.id }) { bubble ->
                ChatBubbleItem(bubble)
            }

            // Live Gemini streaming bubble
            state.streamingText?.let { liveText ->
                item(key = "gemini_streaming_bubble") {
                    StreamingBubbleItem(
                        modeLabel = state.selectedAiMode.label,
                        text = liveText,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(6.dp)) }
        }

        // Attached photo preview strip (when user picked an image for Vision Q&A)
        state.attachedImage?.let { bmp ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Selected photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "फ़ोटो जुड़ी है (Gemini Vision)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "सवाल लिखो या सीधा Send दबाओ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    IconButton(
                        onClick = onClearAttachedImage,
                        modifier = Modifier.testTag("remove_attached_image_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Remove attached photo",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        // Voice / Photo / Text Composer
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(
                    onClick = onToggleLiveTalk,
                    modifier = Modifier.testTag("composer_mic_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.liveTalk.isActive) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.primaryContainer,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (state.liveTalk.isActive) Icons.Filled.Stop else Icons.Filled.Mic,
                            contentDescription = if (state.liveTalk.isActive) "Stop Live Talk" else "Start Live Talk",
                            tint = if (state.liveTalk.isActive) MaterialTheme.colorScheme.onSecondary
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onPickImage,
                    modifier = Modifier.testTag("composer_photo_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = "Attach photo for Gemini Vision Q&A",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = state.commandInput,
                    onValueChange = onCommandInputChange,
                    placeholder = {
                        Text(
                            text = when {
                                state.attachedImage != null -> "इस फ़ोटो के बारे में पूछो…"
                                state.liveTalk.isActive -> "सुन रही हूँ… बोलो!"
                                else -> "कुछ भी पूछो (Gemini AI)…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSubmitCommand() }),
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
                    enabled = canSend,
                    modifier = Modifier.testTag("command_send_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = if (canSend) MaterialTheme.colorScheme.onPrimary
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
        modifier = Modifier.clickable(onClick = onClick),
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
private fun StreamingBubbleItem(modeLabel: String, text: String) {
    val pulse by rememberInfiniteTransition(label = "stream_pulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gemini_streaming_bubble"),
        horizontalArrangement = Arrangement.Start,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp),
            modifier = Modifier
                .widthIn(max = 330.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                    RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp),
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(pulse)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        text = "GEMINI · $modeLabel",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = text.ifBlank { "सोच रही हूँ…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(bubble: ChatBubble) {
    val isMaya = bubble.fromMaya
    val containerColor = when {
        bubble.isError -> MaterialTheme.colorScheme.errorContainer
        isMaya -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val textColor = when {
        bubble.isError -> MaterialTheme.colorScheme.onErrorContainer
        isMaya -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val tagColor = when {
        bubble.isError -> MaterialTheme.colorScheme.error
        isMaya -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMaya) Arrangement.Start else Arrangement.End,
    ) {
        Surface(
            color = containerColor,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMaya) 4.dp else 18.dp,
                bottomEnd = if (isMaya) 18.dp else 4.dp,
            ),
            modifier = Modifier.widthIn(max = 330.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!bubble.tag.isNullOrBlank() || bubble.hasAttachment || bubble.isError) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (bubble.isError) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = "AI Error",
                                tint = tagColor,
                                modifier = Modifier.size(14.dp),
                            )
                        } else if (bubble.hasAttachment) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = "Photo attached",
                                tint = tagColor,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (!bubble.tag.isNullOrBlank()) {
                            Text(
                                text = bubble.tag.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = tagColor,
                            )
                        }
                    }
                }
                Text(
                    text = bubble.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor,
                )
                Text(
                    text = bubble.timestampLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bubble.isError) MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.72f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
