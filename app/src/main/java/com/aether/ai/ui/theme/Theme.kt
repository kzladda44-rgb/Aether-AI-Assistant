package com.aether.ai.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aether.ai.data.prefs.AvatarPreset
import com.aether.ai.domain.emotion.EmotionMood
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * Refined "Obsidian Velvet" palette inspired by flagship AI apps (Dot, Grok, Claude, Arc).
 * Calm carbon surfaces, whisper-thin hairlines, crisp editorial contrast, zero cheap neon clutter.
 */
object CosmicColors {
    val Obsidian = Color(0xFF09090B)
    val DeepSpace = Color(0xFF0E0E12)
    val SurfaceCard = Color(0xFF131318)
    val SurfaceElevated = Color(0xFF1A1A22)
    val SurfaceInteractive = Color(0xFF22222C)

    // Back-compat aliases cleanly remapped to refined surfaces
    val GlassSurface = SurfaceCard
    val GlassElevated = SurfaceElevated
    val GlassBorder = Color(0x14FFFFFF) // 8% hairline white
    val HairlineStrong = Color(0x24FFFFFF)

    val Pearl = Color(0xFFF5F5F7)
    val AccentIris = Color(0xFF8E7CFF)
    val AccentSky = Color(0xFF6BCBFF)
    val AccentMint = Color(0xFF34D399)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentCoral = Color(0xFFF87171)

    // Clean semantic aliases
    val NebulaViolet = AccentIris
    val StarlightCyan = AccentSky
    val AuroraMint = AccentMint
    val SolarAmber = AccentAmber
    val AlertCoral = AccentCoral

    val TextPrimary = Color(0xFFF4F4F6)
    val TextSecondary = Color(0xFF9A9AA8)
    val TextMuted = Color(0xFF636370)
}

private val AetherTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
        color = CosmicColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
        color = CosmicColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
        color = CosmicColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = CosmicColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        color = CosmicColors.TextSecondary
    )
)

private val AetherColorScheme = darkColorScheme(
    primary = CosmicColors.Pearl,
    onPrimary = CosmicColors.Obsidian,
    secondary = CosmicColors.AccentIris,
    onSecondary = Color.White,
    tertiary = CosmicColors.AccentMint,
    background = CosmicColors.Obsidian,
    onBackground = CosmicColors.TextPrimary,
    surface = CosmicColors.SurfaceCard,
    onSurface = CosmicColors.TextPrimary,
    surfaceVariant = CosmicColors.SurfaceElevated,
    onSurfaceVariant = CosmicColors.TextSecondary,
    error = CosmicColors.AccentCoral,
    outline = CosmicColors.GlassBorder
)

@Composable
fun AetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AetherColorScheme,
        typography = AetherTypography,
        content = content
    )
}

fun Modifier.refinedCard(
    cornerRadius: Dp = 18.dp,
    borderColor: Color = CosmicColors.GlassBorder,
    fillColor: Color = CosmicColors.SurfaceCard
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(fillColor)
    .border(0.75.dp, borderColor, RoundedCornerShape(cornerRadius))

fun Modifier.cosmicGlassCard(
    cornerRadius: Dp = 18.dp,
    borderColor: Color = CosmicColors.GlassBorder,
    fillColor: Color = CosmicColors.SurfaceCard
): Modifier = refinedCard(cornerRadius, borderColor, fillColor)

/**
 * Custom-drawn Ethereal Living Orb Avatar using organic drifting radial shaders.
 * Displays the user's custom photo cleanly inside a soft breathing halo when set,
 * or renders a sculptural luminous sphere that subtly responds to Aether's mood & thinking state.
 */
@Composable
fun LivingAvatar(
    avatarUri: String,
    preset: AvatarPreset,
    mood: EmotionMood,
    assistantName: String,
    size: Dp = 40.dp,
    isThinking: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "living_orb")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(if (isThinking) 2200 else 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_phase"
    )
    val breath by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = if (isThinking) 1.06f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isThinking) 900 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )

    val c1 = Color(mood.auraStartHex)
    val c2 = Color(mood.auraEndHex)
    val p1 = Color(preset.primaryHex)
    val p2 = Color(preset.secondaryHex)

    val hasPhoto = avatarUri.isNotBlank() && File(avatarUri).exists()

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (hasPhoto) {
            // Subtle breathing halo behind user's custom avatar photo
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = (this.size.minDimension / 2f) * breath
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c1.copy(alpha = 0.45f), c2.copy(alpha = 0.12f), Color.Transparent),
                        center = center,
                        radius = r
                    ),
                    radius = r
                )
            }
            AsyncImage(
                model = File(avatarUri),
                contentDescription = assistantName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size - 4.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            )
        } else {
            // Sculptural luminous sphere (Dot / Siri / Muse quality)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = (this.size.minDimension / 2f) * 0.88f * breath
                val driftX = cos(phase) * radius * 0.26f
                val driftY = sin(phase) * radius * 0.26f

                // Ambient outer glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c1.copy(alpha = 0.28f), Color.Transparent),
                        center = center,
                        radius = this.size.minDimension / 2f
                    ),
                    radius = this.size.minDimension / 2f
                )

                // Main velvety sphere body
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            p1.copy(alpha = 0.85f),
                            p2.copy(alpha = 0.65f),
                            CosmicColors.Obsidian
                        ),
                        center = Offset(center.x - radius * 0.24f + driftX * 0.4f, center.y - radius * 0.24f + driftY * 0.4f),
                        radius = radius * 1.25f
                    ),
                    radius = radius
                )

                // Drifting specular mood highlight
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c2.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(center.x + driftX, center.y + driftY),
                        radius = radius * 0.75f
                    ),
                    radius = radius * 0.72f
                )

                // Whisper-thin glass rim
                drawCircle(
                    color = Color.White.copy(alpha = 0.26f),
                    radius = radius,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                )
            }
        }
    }
}
