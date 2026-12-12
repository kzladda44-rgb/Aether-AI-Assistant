package com.aether.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.data.prefs.NeuralVoice
import com.aether.ai.triggers.LiveConnectionState
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.JarvisArcReactor
import com.aether.ai.ui.theme.refinedCard

/**
 * Full-screen Stark J.A.R.V.I.S. Real-Time Live Voice HUD.
 * Audio-reactive holographic Arc Reactor responding to 16kHz mic input & 24kHz Gemini Live neural speech.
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

    val targetEnergy = when (liveState.connectionState) {
        LiveConnectionState.SPEAKING -> liveState.speakerLevel.coerceAtLeast(0.25f)
        LiveConnectionState.LISTENING -> liveState.micLevel
        LiveConnectionState.THINKING_OR_TOOL -> 0.55f
        else -> 0.12f
    }
    val smoothEnergy by animateFloatAsState(targetValue = targetEnergy, animationSpec = tween(80), label = "live_energy")

    AnimatedVisibility(
        visible = liveState.isActive,
        enter = fadeIn(tween(240)),
        exit = fadeOut(tween(200))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CosmicColors.Obsidian)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "${profile.assistantName.uppercase()} // LIVE UPLINK",
                            color = CosmicColors.ArcCyan,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            letterSpacing = 1.4.sp
                        )
                        Text(
                            text = liveState.activeModel.ifBlank { profile.liveVoiceModel },
                            color = CosmicColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(CosmicColors.SurfaceCard)
                            .border(0.85.dp, CosmicColors.GlassBorder, RoundedCornerShape(50))
                            .clickable { showVoicePicker = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = CosmicColors.ArcCyan, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(liveState.voiceName, color = CosmicColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                pendingApprovals.firstOrNull()?.let { approval ->
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(cornerRadius = 14.dp, borderColor = CosmicColors.StarkGold, fillColor = CosmicColors.SurfaceElevated)
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = CosmicColors.StarkGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("CONFIRM ACTION", color = CosmicColors.StarkGold, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(approval.details, color = CosmicColors.TextPrimary, fontSize = 13.5.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { viewModel.resolveApproval(approval.id, false) }, modifier = Modifier.weight(1f)) {
                                Text("Deny", color = CosmicColors.TextSecondary)
                            }
                            Button(
                                onClick = { viewModel.resolveApproval(approval.id, true) },
                                colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.ArcCyan, contentColor = CosmicColors.Obsidian),
                                modifier = Modifier.weight(1f)
                            ) { Text("Execute", fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                // Giant Audio-Reactive Stark Arc Reactor Core
                val corePrimary = when (liveState.connectionState) {
                    LiveConnectionState.THINKING_OR_TOOL -> CosmicColors.StarkGold
                    LiveConnectionState.ERROR -> CosmicColors.AccentCoral
                    else -> CosmicColors.ArcCyan
                }
                JarvisArcReactor(
                    primaryColor = corePrimary,
                    secondaryColor = if (liveState.connectionState == LiveConnectionState.SPEAKING) Color.White else CosmicColors.StarkGold,
                    energy = smoothEnergy,
                    isActive = liveState.connectionState == LiveConnectionState.SPEAKING || liveState.connectionState == LiveConnectionState.THINKING_OR_TOOL,
                    modifier = Modifier.size(236.dp)
                )

                Spacer(Modifier.height(14.dp))

                val statusLabel = when {
                    liveState.activeToolLabel.isNotBlank() -> "EXECUTING: ${liveState.activeToolLabel.uppercase()}"
                    liveState.connectionState == LiveConnectionState.CONNECTING -> "ESTABLISHING LIVE LINK..."
                    liveState.connectionState == LiveConnectionState.SPEAKING -> "${profile.assistantName.uppercase()} SPEAKING"
                    liveState.connectionState == LiveConnectionState.THINKING_OR_TOOL -> "PROCESSING..."
                    liveState.connectionState == LiveConnectionState.ERROR -> liveState.errorMessage.ifBlank { "UPLINK ERROR" }
                    liveState.isMuted -> "MICROPHONE MUTED"
                    else -> "LISTENING — SPEAK NATURALLY"
                }

                Text(
                    text = statusLabel,
                    color = if (liveState.connectionState == LiveConnectionState.ERROR) CosmicColors.AccentCoral else CosmicColors.ArcCyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp,
                    textAlign = TextAlign.Center
                )

                if (liveState.connectionState == LiveConnectionState.ERROR) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { viewModel.startJarvisLiveCall() }, shape = RoundedCornerShape(50)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = CosmicColors.ArcCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("Reconnect", color = CosmicColors.ArcCyan)
                    }
                }

                Spacer(Modifier.height(16.dp))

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

                Spacer(Modifier.height(14.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(if (liveState.isMuted) CosmicColors.ArcCyan else CosmicColors.SurfaceElevated)
                            .border(1.dp, CosmicColors.HairlineStrong, CircleShape)
                            .clickable { viewModel.toggleLiveMute() }
                    ) {
                        Icon(
                            imageVector = if (liveState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = "Mute",
                            tint = if (liveState.isMuted) CosmicColors.Obsidian else CosmicColors.ArcCyan,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(CosmicColors.AccentCoral)
                            .clickable { viewModel.stopJarvisLiveCall() }
                    ) {
                        Icon(Icons.Rounded.CallEnd, contentDescription = "End Live Link", tint = Color.White, modifier = Modifier.size(28.dp))
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(CosmicColors.SurfaceElevated)
                            .border(1.dp, CosmicColors.HairlineStrong, CircleShape)
                            .clickable { showVoicePicker = true }
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "Voice", tint = CosmicColors.ArcCyan, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }

    if (showVoicePicker) {
        ModalBottomSheet(onDismissRequest = { showVoicePicker = false }, containerColor = CosmicColors.DeepSpace) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Select J.A.R.V.I.S. Voice", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                NeuralVoice.entries.forEach { v ->
                    val selected = profile.neuralVoiceName.equals(v.voiceName, ignoreCase = true)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(cornerRadius = 14.dp, borderColor = if (selected) CosmicColors.ArcCyan else CosmicColors.GlassBorder)
                            .clickable { showVoicePicker = false; viewModel.switchLiveVoice(v.voiceName) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.voiceName, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                            Text(v.tagline, color = CosmicColors.TextSecondary, fontSize = 12.sp)
                        }
                        if (selected) Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CosmicColors.ArcCyan))
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}
