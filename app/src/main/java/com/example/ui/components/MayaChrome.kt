package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ProposedAction
import com.example.data.model.WakeState

@Composable
fun MayaTopBar(
    wakeState: WakeState,
    isMuted: Boolean,
    killSwitchActive: Boolean,
    supabaseModeLabel: String,
    onToggleMute: () -> Unit,
    onToggleKillSwitch: () -> Unit,
) {
    val statusColor = when {
        killSwitchActive -> MaterialTheme.colorScheme.error
        isMuted -> MaterialTheme.colorScheme.outline
        wakeState == WakeState.WAKE_TRIGGERED || wakeState == WakeState.CAPTURING_COMMAND -> MaterialTheme.colorScheme.primary
        wakeState == WakeState.LISTENING_FOR_WAKE -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Maya",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = wakeState.badgeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }
            Text(
                text = supabaseModeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(
                onClick = onToggleMute,
                modifier = Modifier.testTag("top_mute_button"),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isMuted) MaterialTheme.colorScheme.surfaceContainerHigh
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = if (isMuted) "Unmute microphone" else "Mute microphone",
                        tint = if (isMuted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Surface(
                onClick = onToggleKillSwitch,
                shape = RoundedCornerShape(999.dp),
                color = if (killSwitchActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("top_kill_switch_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (killSwitchActive) Icons.Filled.PlayArrow else Icons.Filled.StopCircle,
                        contentDescription = if (killSwitchActive) "Resume Maya" else "Stop Maya immediately",
                        tint = if (killSwitchActive) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (killSwitchActive) "Resume" else "Stop",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (killSwitchActive) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onError,
                    )
                }
            }
        }
    }
}

@Composable
fun MayaVoiceOrb(
    wakeState: WakeState,
    audioLevel: Float,
    isMuted: Boolean,
    killSwitchActive: Boolean,
    onTapOrb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "orb_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse",
    )

    val ringColor = when {
        killSwitchActive -> MaterialTheme.colorScheme.error
        isMuted -> MaterialTheme.colorScheme.outline
        wakeState == WakeState.WAKE_TRIGGERED || wakeState == WakeState.CAPTURING_COMMAND -> MaterialTheme.colorScheme.primary
        wakeState == WakeState.THINKING -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }

    val activeAnimation = !killSwitchActive && !isMuted
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_maya_orb_hero) else null

    Box(
        modifier = modifier
            .size(196.dp)
            .clickable(onClick = onTapOrb)
            .testTag("maya_voice_orb"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(196.dp)) {
            val baseR = size.minDimension * 0.34f
            if (activeAnimation) {
                val r1 = baseR + (pulse * size.minDimension * 0.16f) + (audioLevel * 14f)
                drawCircle(
                    color = ringColor.copy(alpha = (1f - pulse) * 0.45f),
                    radius = r1,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
                val p2 = (pulse + 0.5f) % 1f
                val r2 = baseR + (p2 * size.minDimension * 0.16f)
                drawCircle(
                    color = ringColor.copy(alpha = (1f - p2) * 0.32f),
                    radius = r2,
                    style = Stroke(width = 1.8.dp.toPx()),
                )
            } else {
                drawCircle(
                    color = ringColor.copy(alpha = 0.25f),
                    radius = baseR + 12.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        Box(
            modifier = Modifier
                .size(134.dp)
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    brush = Brush.sweepGradient(
                        listOf(
                            ringColor.copy(alpha = 0.7f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f),
                            ringColor.copy(alpha = 0.7f),
                        ),
                    ),
                    shape = CircleShape,
                )
                .alpha(if (killSwitchActive) 0.42f else if (isMuted) 0.6f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = R.drawable.img_maya_orb_hero,
                contentDescription = "Maya voice assistant orb. Tap to wake Maya.",
                placeholder = previewPainter,
                error = previewPainter,
                modifier = Modifier.size(134.dp),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActionConfirmationSheet(
    action: ProposedAction,
    draftText: String,
    onDraftChange: (String) -> Unit,
    onApprove: () -> Unit,
    onDismiss: () -> Unit,
    onEmergencyStop: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.testTag("action_confirmation_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "Safety confirmation required",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Approve before Maya acts",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close confirmation sheet")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "SCREEN CONTEXT · ${(action.confidence * 100).toInt()}% CONFIDENCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = action.screenSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Text(
                text = action.mayaCommentary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = draftText,
                onValueChange = onDraftChange,
                label = {
                    Text(
                        if (action.targetRecipient != null) "Draft for ${action.targetRecipient}"
                        else "Action payload",
                    )
                },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("confirm_draft_input"),
                shape = RoundedCornerShape(14.dp),
            )

            if (action.matchedMemories.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    action.matchedMemories.forEach { hint ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "Memory: ${hint.take(36)}${if (hint.length > 36) "…" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_dismiss_button"),
                ) {
                    Text("Dismiss")
                }
                Button(
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("confirm_approve_button"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Approve & Send", fontWeight = FontWeight.SemiBold)
                }
            }

            Button(
                onClick = onEmergencyStop,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("confirm_kill_button"),
            ) {
                Icon(Icons.Filled.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stop Maya Immediately")
            }
        }
    }
}
