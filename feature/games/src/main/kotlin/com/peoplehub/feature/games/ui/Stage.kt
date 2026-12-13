package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.peoplehub.core.ui.theme.PeopleHubTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The games always play on the dark Velluto stage, whatever the system theme: every token and every
 * stock component inside reads the dark palette, so glass, chips and text stay right on the dark
 * gradients.
 */
@Composable
fun GamesTheme(preloadRive: Boolean = false, content: @Composable () -> Unit) {
    GameAssets.Preload(includeAnimations = preloadRive)
    PeopleHubTheme(darkTheme = true, content = content)
}

/** One full loop of the background blobs: slow on purpose, they are atmosphere, not motion. */
private const val BLOB_PERIOD_MILLIS = 18_000
private const val STATIC_PHASE = 0.15f
private const val TWO_PI = (2 * PI).toFloat()

/**
 * The dark game stage: [base] plus three soft gradient blobs ([accent] twice, [secondary] once)
 * drifting slowly on Lissajous paths. Everything happens in the draw phase (no recomposition); the
 * blobs stand still when the system removes animations.
 */
@Composable
fun GameBackdrop(
    accent: Color,
    modifier: Modifier = Modifier,
    secondary: Color = PeopleHubTheme.colors.glowSoft,
    base: Color = PeopleHubTheme.colors.bg,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val phase: State<Float>? =
        if (reduced) {
            null
        } else {
            rememberInfiniteTransition(label = "blobs").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(BLOB_PERIOD_MILLIS, easing = LinearEasing)),
                label = "blobPhase",
            )
        }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(base)
                .drawBehind {
                    val t = (phase?.value ?: STATIC_PHASE) * TWO_PI
                    val w = size.width
                    val h = size.height
                    blob(accent, Offset(w * (0.2f + 0.14f * sin(t)), h * (0.18f + 0.07f * cos(t * 2))), w * 0.85f)
                    blob(secondary, Offset(w * (0.9f + 0.1f * cos(t)), h * (0.55f + 0.1f * sin(t))), w * 0.7f)
                    blob(
                        accent.copy(alpha = accent.alpha * 0.6f),
                        Offset(w * (0.35f + 0.2f * cos(t + 1f)), h * (0.95f + 0.05f * sin(t * 2))),
                        w * 0.8f,
                    )
                },
        content = content,
    )
}

private fun DrawScope.blob(
    color: Color,
    center: Offset,
    radius: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius),
        radius = radius,
        center = center,
    )
}

/**
 * The haptics of the games. Compose 1.7 offers only two feedback types: [strong] (long press) for
 * a match or the end of the slider, [light] (text handle move) for ticks such as a selector step.
 */
object GameHaptics {
    fun strong(haptic: HapticFeedback) = haptic.performHapticFeedback(HapticFeedbackType.LongPress)

    fun light(haptic: HapticFeedback) = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
}
