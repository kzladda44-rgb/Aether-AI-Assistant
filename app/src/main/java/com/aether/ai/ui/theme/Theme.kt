package com.aether.ai.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aether.ai.data.prefs.AvatarPreset
import com.aether.ai.domain.emotion.EmotionMood
import java.io.File

object CosmicColors {
    val Obsidian = Color(0xFF070913)
    val DeepSpace = Color(0xFF0D1124)
    val GlassSurface = Color(0xCC131932)
    val GlassElevated = Color(0xE61B2344)
    val GlassBorder = Color(0x33A8B9FF)
    val NebulaViolet = Color(0xFF7C5CFF)
    val StarlightCyan = Color(0xFF38E4FF)
    val AuroraMint = Color(0xFF00E5A3)
    val SolarAmber = Color(0xFFFFB84D)
    val AlertCoral = Color(0xFFFF5E7E)
    val TextPrimary = Color(0xFFF3F6FF)
    val TextSecondary = Color(0xFF9BA6C9)
    val TextMuted = Color(0xFF6B7699)
}

private val AetherColorScheme = darkColorScheme(
    primary = CosmicColors.NebulaViolet,
    onPrimary = Color.White,
    secondary = CosmicColors.StarlightCyan,
    onSecondary = CosmicColors.Obsidian,
    tertiary = CosmicColors.AuroraMint,
    background = CosmicColors.Obsidian,
    onBackground = CosmicColors.TextPrimary,
    surface = CosmicColors.DeepSpace,
    onSurface = CosmicColors.TextPrimary,
    surfaceVariant = CosmicColors.GlassSurface,
    onSurfaceVariant = CosmicColors.TextSecondary,
    error = CosmicColors.AlertCoral,
    outline = CosmicColors.GlassBorder
)

@Composable
fun AetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AetherColorScheme,
        content = content
    )
}

fun Modifier.cosmicGlassCard(
    cornerRadius: Dp = 18.dp,
    borderColor: Color = CosmicColors.GlassBorder,
    fillColor: Color = CosmicColors.GlassSurface
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(fillColor)
    .border(1.dp, borderColor, RoundedCornerShape(cornerRadius))

/**
 * Living Avatar with animated breathing Mood Aura reflecting Aether's live emotion
 * and customizable photo or cosmic preset.
 */
@Composable
fun LivingAvatar(
    avatarUri: String,
    preset: AvatarPreset,
    mood: EmotionMood,
    assistantName: String,
    size: Dp = 44.dp,
    isThinking: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "aura")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = if (isThinking) 1.12f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isThinking) 900 else 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val auraStart = Color(mood.auraStartHex)
    val auraEnd = Color(mood.auraEndHex)

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Outer breathing mood aura glow
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(auraStart.copy(alpha = 0.55f), auraEnd.copy(alpha = 0.55f))
                    )
                )
        )
        // Inner avatar core
        Box(
            modifier = Modifier
                .size(size - 5.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(preset.primaryHex), Color(preset.secondaryHex))
                    )
                )
                .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (avatarUri.isNotBlank() && File(avatarUri).exists()) {
                AsyncImage(
                    model = File(avatarUri),
                    contentDescription = assistantName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = assistantName.firstOrNull()?.uppercase() ?: "✦",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.4f).sp
                )
            }
        }
    }
}
