package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * The 3D flip of a card: [front] while [flipped] is false, [back] once it turns (rotationY with a
 * spring, the face swapped at 90°). Instant when animations are off.
 */
@Composable
fun FlipCard(
    flipped: Boolean,
    modifier: Modifier = Modifier,
    front: @Composable BoxScope.() -> Unit,
    back: @Composable BoxScope.() -> Unit,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessVeryLow),
        label = "flip",
    )
    Box(
        modifier =
            modifier.graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            },
        contentAlignment = Alignment.Center,
    ) {
        if (rotation <= 90f) {
            front()
        } else {
            Box(
                modifier = Modifier.matchParentSize().graphicsLayer { rotationY = 180f },
                contentAlignment = Alignment.Center,
                content = back,
            )
        }
    }
}

/**
 * Shakes the element horizontally each time [trigger] changes to a new value greater than zero
 * (e.g. a miss counter). No-op when animations are off.
 */
fun Modifier.shake(trigger: Int): Modifier =
    composed {
        val reduced = PeopleHubTheme.motion.reduced
        val offset = remember { Animatable(0f) }
        LaunchedEffect(trigger) {
            if (trigger <= 0 || reduced) return@LaunchedEffect
            for (dx in SHAKE_STEPS) {
                offset.animateTo(dx, tween(SHAKE_STEP_MILLIS, easing = LinearEasing))
            }
            offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
        graphicsLayer { translationX = offset.value * density }
    }

private val SHAKE_STEPS = listOf(-14f, 12f, -10f, 8f, -5f, 3f)
private const val SHAKE_STEP_MILLIS = 55

/**
 * The celebration of a reveal, drawn over the whole screen without catching touches:
 * - MATCH: full-screen confetti, hearts bursting from the centre and a strong haptic;
 * - CLOSE: a small sparkle (drawn in Compose) and a light haptic;
 * - MISS: the sad face Lottie (the card itself should [shake]).
 * Plays once per [key] (the card index), after [delayMillis] (let the flip land first).
 */
@Composable
fun OutcomeCelebration(
    outcome: GameOutcome?,
    key: Any,
    modifier: Modifier = Modifier,
    delayMillis: Long = 450L,
    accent: Color = PeopleHubTheme.colors.accent,
) {
    val haptic = LocalHapticFeedback.current
    var showing by remember(key, outcome) { mutableStateOf<GameOutcome?>(null) }
    LaunchedEffect(key, outcome) {
        if (outcome == null) return@LaunchedEffect
        delay(delayMillis)
        showing = outcome
        when (outcome) {
            GameOutcome.MATCH -> GameHaptics.strong(haptic)
            GameOutcome.CLOSE -> GameHaptics.light(haptic)
            GameOutcome.MISS -> Unit
        }
    }
    Box(modifier = modifier.fillMaxSize().clearAndSetSemantics { }) {
        when (showing) {
            GameOutcome.MATCH -> {
                GameLottie(
                    res = R.raw.lottie_confetti,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    restingProgress = 0f,
                )
                GameLottie(
                    res = R.raw.lottie_hearts,
                    modifier = Modifier.align(Alignment.Center).size(320.dp),
                    restingProgress = 0f,
                )
            }
            GameOutcome.CLOSE -> Sparkle(accent = accent, modifier = Modifier.align(Alignment.Center).size(260.dp))
            GameOutcome.MISS ->
                GameLottie(
                    res = R.raw.lottie_miss,
                    modifier = Modifier.align(Alignment.TopCenter).size(140.dp),
                    restingProgress = 1f,
                )
            null -> Unit
        }
    }
}

/** Eight small rays bursting and fading once: the "close" twinkle. */
@Composable
private fun Sparkle(
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) progress.animateTo(1f, tween(SPARKLE_MILLIS))
    }
    Canvas(modifier = modifier) {
        val p = progress.value
        val alpha = if (reduced) 0f else 1f - p
        val r0 = size.minDimension * (0.12f + 0.25f * p)
        val r1 = r0 + size.minDimension * 0.08f
        for (i in 0 until SPARKLE_RAYS) {
            val a = (i * 2 * Math.PI / SPARKLE_RAYS).toFloat()
            drawLine(
                color = accent.copy(alpha = alpha),
                start = center + Offset(cos(a) * r0, sin(a) * r0),
                end = center + Offset(cos(a) * r1, sin(a) * r1),
                strokeWidth = 6f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private const val SPARKLE_RAYS = 8
private const val SPARKLE_MILLIS = 900

/**
 * A circular countdown ring of [totalSeconds] that fills down while [running] and calls [onFinished]
 * once at zero, with the seconds left in the middle. When animations are off the ring still counts
 * (it is information, not decoration) but jumps second by second.
 *
 * @param restartKey change it to restart the countdown (e.g. the card index).
 */
@Composable
fun CountdownRing(
    totalSeconds: Int,
    restartKey: Any,
    accent: Color,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    running: Boolean = true,
    size: Dp = 72.dp,
    stroke: Dp = 6.dp,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val remaining = remember(restartKey) { Animatable(totalSeconds.toFloat()) }
    var done by remember(restartKey) { mutableStateOf(false) }
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(restartKey, running) {
        if (!running || done) return@LaunchedEffect
        if (reduced) {
            while (remaining.value > 0f) {
                delay(MILLIS_PER_SECOND)
                remaining.snapTo((remaining.value - 1f).coerceAtLeast(0f))
            }
        } else {
            val left = (remaining.value * MILLIS_PER_SECOND).toInt()
            remaining.animateTo(0f, tween(left, easing = LinearEasing))
        }
        done = true
        finished()
    }
    val secondsLeft = kotlin.math.ceil(remaining.value).toInt()
    val description = stringResource(R.string.games_seconds_left, secondsLeft)
    Box(
        modifier = modifier.size(size).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2f
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
            drawArc(c.track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
            val fraction = if (totalSeconds > 0) remaining.value / totalSeconds else 0f
            drawArc(accent, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
        }
        Text(
            text = formatSeconds(secondsLeft),
            style = if (size >= 120.dp) PeopleHubTheme.type.kpiMedium else MaterialTheme.typography.titleMedium,
            color = c.text,
        )
    }
}

private const val MILLIS_PER_SECOND = 1_000L

/** "5" under a minute, "3:40" above. */
fun formatSeconds(seconds: Int): String =
    if (seconds < 60) seconds.toString() else "%d:%02d".format(seconds / 60, seconds % 60)

/**
 * A progress bar made of [total] segments: the done ones filled with [accent], the [current] one
 * growing in, the rest as track.
 */
@Composable
fun SegmentProgress(
    total: Int,
    current: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val description = stringResource(R.string.games_progress, (current + 1).coerceAtMost(total), total)
    Row(
        modifier = modifier.fillMaxWidth().height(6.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(if (total > MANY_SEGMENTS) 2.dp else 4.dp),
    ) {
        repeat(total) { i ->
            val fill by animateFloatAsState(
                targetValue = if (i < current) 1f else if (i == current) 0.5f else 0f,
                animationSpec = spring(stiffness = Spring.StiffnessLow),
                label = "segment",
            )
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .background(c.track, CircleShape),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fill)
                        .height(6.dp)
                        .background(accent, CircleShape),
                )
            }
        }
    }
}

private const val MANY_SEGMENTS = 20
