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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Stark Industries J.A.R.V.I.S. Holographic HUD Palette.
 * Deep midnight aerospace carbon (#030712), luminous Arc Reactor Cyan (#00E5FF),
 * Stark Mark Gold (#F59E0B), and razor-crisp holographic glass borders.
 */
object CosmicColors {
    val Obsidian = Color(0xFF030712)
    val DeepSpace = Color(0xFF070F1F)
    val SurfaceCard = Color(0xFF0B1426)
    val SurfaceElevated = Color(0xFF101D35)
    val SurfaceInteractive = Color(0xFF172847)

    val GlassSurface = SurfaceCard
    val GlassElevated = SurfaceElevated
    val GlassBorder = Color(0x2B00E5FF)     // Subtle holographic cyan hairline
    val HairlineStrong = Color(0x5200E5FF)

    val ArcCyan = Color(0xFF00E5FF)
    val StarkGold = Color(0xFFF59E0B)
    val Pearl = Color(0xFFE6FAFF)

    val AccentIris = ArcCyan
    val AccentSky = Color(0xFF38BDF8)
    val AccentMint = Color(0xFF10B981)
    val AccentAmber = StarkGold
    val AccentCoral = Color(0xFFEF4444)

    val NebulaViolet = ArcCyan
    val StarlightCyan = ArcCyan
    val AuroraMint = AccentMint
    val SolarAmber = StarkGold
    val AlertCoral = AccentCoral

    val TextPrimary = Color(0xFFF0FAFF)
    val TextSecondary = Color(0xFF8FAAC9)
    val TextMuted = Color(0xFF567091)
}

private val JarvisTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.6.sp,
        color = CosmicColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.2.sp,
        color = CosmicColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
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
        letterSpacing = 0.4.sp,
        color = CosmicColors.TextSecondary
    )
)

private val JarvisColorScheme = darkColorScheme(
    primary = CosmicColors.ArcCyan,
    onPrimary = CosmicColors.Obsidian,
    secondary = CosmicColors.StarkGold,
    onSecondary = CosmicColors.Obsidian,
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
        colorScheme = JarvisColorScheme,
        typography = JarvisTypography,
        content = content
    )
}

fun Modifier.refinedCard(
    cornerRadius: Dp = 16.dp,
    borderColor: Color = CosmicColors.GlassBorder,
    fillColor: Color = CosmicColors.SurfaceCard
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(fillColor)
    .border(0.85.dp, borderColor, RoundedCornerShape(cornerRadius))

fun Modifier.cosmicGlassCard(
    cornerRadius: Dp = 16.dp,
    borderColor: Color = CosmicColors.GlassBorder,
    fillColor: Color = CosmicColors.SurfaceCard
): Modifier = refinedCard(cornerRadius, borderColor, fillColor)

/**
 * Multi-layered Rotating Stark J.A.R.V.I.S. Holographic Arc Reactor HUD Core.
 * Responds dynamically to live voice energy, thinking/action state, and custom preset palette.
 */
@Composable
fun JarvisArcReactor(
    primaryColor: Color = CosmicColors.ArcCyan,
    secondaryColor: Color = CosmicColors.StarkGold,
    energy: Float = 0.15f,
    isActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "jarvis_arc")
    val outerAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (isActive) 5500 else 14000, easing = LinearEasing), RepeatMode.Restart),
        label = "outer_rot"
    )
    val innerAngle by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(if (isActive) 3400 else 9500, easing = LinearEasing), RepeatMode.Restart),
        label = "inner_rot"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(if (isActive) 750 else 2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "core_pulse"
    )

    val clampedEnergy = energy.coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val maxR = size.minDimension / 2f
        val cx = center.x
        val cy = center.y

        // 1. Ambient holographic projection glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.24f + clampedEnergy * 0.28f),
                    primaryColor.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = center,
                radius = maxR
            ),
            radius = maxR
        )

        // 2. Outer calibrated telemetry tick ring (36 ticks)
        val tickOuter = maxR * 0.94f
        val tickInner = maxR * 0.87f
        for (i in 0 until 36) {
            val deg = (i * 10f) + (outerAngle * 0.2f)
            val rad = (deg * PI / 180.0)
            val isMajor = i % 3 == 0
            val rIn = if (isMajor) maxR * 0.84f else tickInner
            drawLine(
                color = if (isMajor) primaryColor.copy(alpha = 0.65f) else primaryColor.copy(alpha = 0.24f),
                start = Offset(cx + cos(rad).toFloat() * rIn, cy + sin(rad).toFloat() * rIn),
                end = Offset(cx + cos(rad).toFloat() * tickOuter, cy + sin(rad).toFloat() * tickOuter),
                strokeWidth = if (isMajor) 1.6.dp.toPx() else 0.9.dp.toPx()
            )
        }

        // 3. Rotating segmented Arc Reactor HUD arcs
        val arcR1 = maxR * 0.77f
        val rect1 = Size(arcR1 * 2f, arcR1 * 2f)
        val topLeft1 = Offset(cx - arcR1, cy - arcR1)
        for (seg in 0 until 4) {
            drawArc(
                color = primaryColor.copy(alpha = 0.85f),
                startAngle = outerAngle + seg * 90f,
                sweepAngle = 56f,
                useCenter = false,
                topLeft = topLeft1,
                size = rect1,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // 4. Counter-rotating Stark Gold tactical accent arcs
        val arcR2 = maxR * 0.62f
        val rect2 = Size(arcR2 * 2f, arcR2 * 2f)
        val topLeft2 = Offset(cx - arcR2, cy - arcR2)
        for (seg in 0 until 3) {
            drawArc(
                color = secondaryColor.copy(alpha = 0.82f),
                startAngle = innerAngle + seg * 120f,
                sweepAngle = 42f,
                useCenter = false,
                topLeft = topLeft2,
                size = rect2,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // 5. Fine containment ring
        drawCircle(
            color = primaryColor.copy(alpha = 0.35f),
            radius = maxR * 0.50f,
            style = Stroke(width = 1.dp.toPx())
        )

        // 6. Luminous Arc Reactor Core
        val coreR = maxR * (0.34f + clampedEnergy * 0.14f) * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White,
                    Color(0xFFB3F8FF),
                    primaryColor.copy(alpha = 0.88f),
                    Color(0xFF005580).copy(alpha = 0.5f),
                    Color.Transparent
                ),
                center = center,
                radius = coreR * 1.35f
            ),
            radius = coreR * 1.25f
        )

        // Crisp inner bright nucleus
        drawCircle(
            color = Color.White.copy(alpha = 0.92f),
            radius = coreR * 0.36f
        )
    }
}

/**
 * Compact J.A.R.V.I.S. Avatar — displays custom photo inside a holographic Arc ring,
 * or renders a crisp mini spinning Stark Arc Reactor.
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
    val primary = Color(preset.primaryHex)
    val hasPhoto = avatarUri.isNotBlank() && File(avatarUri).exists()

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (hasPhoto) {
            AsyncImage(
                model = File(avatarUri),
                contentDescription = assistantName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(1.4.dp, primary.copy(alpha = 0.8f), CircleShape)
            )
        } else {
            JarvisArcReactor(
                primaryColor = primary,
                secondaryColor = Color(preset.secondaryHex),
                energy = if (isThinking) 0.65f else 0.2f,
                isActive = isThinking,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
