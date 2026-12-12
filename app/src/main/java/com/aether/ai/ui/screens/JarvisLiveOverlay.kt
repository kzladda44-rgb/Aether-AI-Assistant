package com.aether.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.data.prefs.NeuralVoice
import com.aether.ai.triggers.LiveConnectionState
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.refinedCard
import kotlin.math.cos
import kotlin.math.sin

/**
 * Immersive full-screen real-time Jarvis Live Voice HUD.
 * Driven by live 16kHz mic audio energy and 24kHz Gemini Live neural speech playback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisLiveOverlay(viewModel: AetherViewModel) {
    val liveState by viewModel.liveState.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    var showVoicePicker by remember { mutableStateOf(false) }

    val transcriptState = rememberLazyListState()
    LaunchedEffect(liveState.transcript.size, liveState.currentAssistantCaption, liveState.currentUserCaption) {
        if (liveState.transcript.isNotEmpty()) {
            transcriptState.animateScrollToItem(liveState.transcript.lastIndex)
        }
    }

    AnimatedVisibility(
        visible = liveState.isActive,
        enter = fadeIn(tween(260)),
        exit = fadeOut(tween(220))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060609))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                // ---------- TOP BAR ----------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "${profile.assistantName} Live",
                            color = CosmicColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = liveState.activeModel.ifBlank { profile.liveVoiceModel },
                            color = CosmicColors.TextMuted,
                            fontSize = 12.sp
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CosmicColors.SurfaceCard)
                            .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(50))
                            .clickable { showVoicePicker = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = CosmicColors.AccentSky,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(liveState.voiceName, color = CosmicColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                // Inline Phone Control Approval if Jarvis asks to touch phone during Live Call
                pendingApprovals.firstOrNull()?.let { approval ->
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(
                                cornerRadius = 16.dp,
                                borderColor = CosmicColors.AccentAmber.copy(alpha = 0.6f),
                                fillColor = CosmicColors.SurfaceElevated
                            )
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = CosmicColors.AccentAmber, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (approval.isPhoneControl) "Phone Control Approval" else "Action Approval",
                                color = CosmicColors.AccentAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(approval.details, color = CosmicColors.TextPrimary, fontSize = 13.5.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.resolveApproval(approval.id, false) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Deny", color = CosmicColors.TextSecondary) }
                            Button(
                                onClick = { viewModel.resolveApproval(approval.id, true) },
                                colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.AccentAmber, contentColor = CosmicColors.Obsidian),
                                modifier = Modifier.weight(1f)
                            ) { Text("Approve", fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                // ---------- AUDIO-REACTIVE JARVIS NEURAL CORE ----------
                JarvisNeuralCoreVisualizer(
                    connectionState = liveState.connectionState,
                    micLevel = liveState.micLevel,
                    speakerLevel = liveState.speakerLevel,
                    modifier = Modifier.size(220.dp)
                )

                Spacer(Modifier.height(14.dp))

                // Live State Label
                val statusLabel = when {
                    liveState.activeToolLabel.isNotBlank() -> "Running ${liveState.activeToolLabel}..."
                    liveState.connectionState == LiveConnectionState.CONNECTING -> "Connecting to Gemini Live..."
                    liveState.connectionState == LiveConnectionState.SPEAKING -> "${profile.assistantName} is speaking"
                    liveState.connectionState == LiveConnectionState.THINKING_OR_TOOL -> "Thinking..."
                    liveState.connectionState == LiveConnectionState.ERROR -> liveState.errorMessage.ifBlank { "Connection failed" }
                    liveState.isMuted -> "Microphone muted"
                    else -> "Listening — speak naturally, interrupt anytime"
                }

                Text(
                    text = statusLabel,
                    color = if (liveState.connectionState == LiveConnectionState.ERROR) CosmicColors.AccentCoral else CosmicColors.TextSecondary,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center
                )

                if (liveState.connectionState == LiveConnectionState.ERROR) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { viewModel.startJarvisLiveCall() },
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = CosmicColors.TextPrimary)
                        Spacer(Modifier.width(6.dp))
                        Text("Reconnect", color = CosmicColors.TextPrimary)
                    }
                }

                Spacer(Modifier.height(18.dp))

                // ---------- LIVE SUBTITLES & CONVERSATION FEED ----------
                LazyColumn(
                    state = transcriptState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(liveState.transcript, key = { it.id }) { line ->
                        Column(
                            horizontalAlignment = if (line.isUser) Alignment.End else Alignment.Start,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = line.text,
                                color = if (line.isUser) CosmicColors.TextSecondary else CosmicColors.TextPrimary,
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                textAlign = if (line.isUser) TextAlign.End else TextAlign.Start,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (line.isUser) CosmicColors.SurfaceCard else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }

                    if (liveState.currentUserCaption.isNotBlank()) {
                        item(key = "live_u") {
                            Text(
                                text = liveState.currentUserCaption,
                                color = CosmicColors.TextMuted,
                                fontSize = 14.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                            )
                        }
                    }

                    if (liveState.currentAssistantCaption.isNotBlank()) {
                        item(key = "live_a") {
                            Text(
                                text = liveState.currentAssistantCaption,
                                color = CosmicColors.TextPrimary,
                                fontSize = 15.5.sp,
                                lineHeight = 22.sp,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ---------- BOTTOM CALL CONTROLS ----------
                Row(
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    // Mute / Unmute Mic
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(if (liveState.isMuted) CosmicColors.Pearl else CosmicColors.SurfaceElevated)
                            .border(0.75.dp, CosmicColors.HairlineStrong, CircleShape)
                            .clickable { viewModel.toggleLiveMute() }
                    ) {
                        Icon(
                            imageVector = if (liveState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = "Mute",
                            tint = if (liveState.isMuted) CosmicColors.Obsidian else CosmicColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // End Call
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(CosmicColors.AccentCoral)
                            .clickable { viewModel.stopJarvisLiveCall() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = "End Live Call",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // Switch Voice
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(CosmicColors.SurfaceElevated)
                            .border(0.75.dp, CosmicColors.HairlineStrong, CircleShape)
                            .clickable { showVoicePicker = true }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = "Switch Voice",
                            tint = CosmicColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }

    if (showVoicePicker) {
        ModalBottomSheet(
            onDismissRequest = { showVoicePicker = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Select Neural Voice", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                NeuralVoice.entries.forEach { v ->
                    val selected = profile.neuralVoiceName.equals(v.voiceName, ignoreCase = true)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(
                                cornerRadius = 14.dp,
                                borderColor = if (selected) CosmicColors.Pearl.copy(alpha = 0.6f) else CosmicColors.GlassBorder
                            )
                            .clickable {
                                showVoicePicker = false
                                viewModel.switchLiveVoice(v.voiceName)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.voiceName, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                            Text(v.tagline, color = CosmicColors.TextSecondary, fontSize = 12.sp)
                        }
                        if (selected) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CosmicColors.AccentMint))
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun JarvisNeuralCoreVisualizer(
    connectionState: LiveConnectionState,
    micLevel: Float,
    speakerLevel: Float,
    modifier: Modifier = Modifier
) {
    val energyRaw = when (connectionState) {
        LiveConnectionState.SPEAKING -> speakerLevel.coerceAtLeast(0.18f)
        LiveConnectionState.LISTENING -> micLevel
        LiveConnectionState.THINKING_OR_TOOL -> 0.35f
        LiveConnectionState.CONNECTING -> 0.12f
        else -> 0f
    }
    val smoothEnergy by animateFloatAsState(
        targetValue = energyRaw,
        animationSpec = tween(90),
        label = "audio_energy"
    )

    val infinite = rememberInfiniteTransition(label = "jarvis_core")
    val orbit by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "orbit"
    )

    val primaryGlow = when (connectionState) {
        LiveConnectionState.SPEAKING -> CosmicColors.AccentSky
        LiveConnectionState.THINKING_OR_TOOL -> CosmicColors.AccentAmber
        LiveConnectionState.ERROR -> CosmicColors.AccentCoral
        else -> CosmicColors.AccentIris
    }

    Canvas(modifier = modifier) {
        val maxR = size.minDimension / 2f
        val coreR = maxR * (0.46f + smoothEnergy * 0.22f)
        val dx = cos(orbit) * coreR * 0.28f
        val dy = sin(orbit) * coreR * 0.28f

        // Outer reactive halo wave
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryGlow.copy(alpha = 0.28f + smoothEnergy * 0.25f), Color.Transparent),
                center = center,
                radius = maxR * (0.82f + smoothEnergy * 0.18f)
            ),
            radius = maxR * (0.82f + smoothEnergy * 0.18f)
        )

        // Two subtle orbital Jarvis HUD rings
        drawCircle(
            color = primaryGlow.copy(alpha = 0.24f + smoothEnergy * 0.25f),
            radius = coreR * 1.24f,
            style = Stroke(width = 1.2.dp.toPx())
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.12f),
            radius = coreR * 1.44f,
            style = Stroke(width = 0.8.dp.toPx())
        )

        // Luminous fluid inner sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.96f),
                    primaryGlow.copy(alpha = 0.85f),
                    CosmicColors.AccentIris.copy(alpha = 0.55f),
                    Color(0xFF0A0A12)
                ),
                center = Offset(center.x - coreR * 0.2f + dx * 0.5f, center.y - coreR * 0.2f + dy * 0.5f),
                radius = coreR * 1.25f
            ),
            radius = coreR
        )

        // Secondary drifting specular core
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(CosmicColors.AccentSky.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(center.x + dx, center.y + dy),
                radius = coreR * 0.78f
            ),
            radius = coreR * 0.75f
        )
    }
}
