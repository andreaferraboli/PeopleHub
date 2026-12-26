package com.peoplehub.feature.games.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
    val rotation =
        animateFloatAsState(
            targetValue = if (flipped) 180f else 0f,
            animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessVeryLow),
            label = "flip",
        )
    val frontVisible by remember(rotation) { derivedStateOf { rotation.value <= 90f } }
    Box(
        modifier =
            modifier.graphicsLayer {
                rotationY = rotation.value
                cameraDistance = 14f * density
            },
        contentAlignment = Alignment.Center,
    ) {
        if (frontVisible) {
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
 * - MATCH: full-screen confetti from the side cannons ([ConfettiBurst]), hearts blooming from the
 *   centre ([HeartsBloom]) and a strong haptic;
 * - CLOSE: a small sparkle (drawn in Compose) and a light haptic;
 * - MISS: a reaction medallion (the card itself should [shake]).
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
                ConfettiBurst(modifier = Modifier.fillMaxSize(), launch = ConfettiLaunch.Cannons, accent = accent)
                HeartsBloom(modifier = Modifier.align(Alignment.Center).size(320.dp), accent = accent)
            }
            GameOutcome.CLOSE -> Sparkle(accent = accent, modifier = Modifier.align(Alignment.Center).size(260.dp))
            GameOutcome.MISS ->
                GameRive(
                    illustration = GameIllustration.Miss,
                    modifier = Modifier.align(Alignment.TopCenter).size(140.dp),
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
 * A circular countdown ring of [totalSeconds] that empties while [running] and calls [onFinished]
 * once at zero, with the seconds left in the middle. When animations are off the ring still counts
 * (it is information, not decoration) but jumps second by second.
 *
 * The time is measured on [SystemClock.elapsedRealtime], not with an animation: a tween is stretched
 * by the system animator duration scale (at 0.5x or 2x a 4 minute activity would last 2 or 8) and
 * restarts with the composition. Elapsed realtime is monotonic, keeps counting in deep sleep and is
 * the same clock for every Activity of the same boot, so the start instant saved with
 * [rememberSaveable] still holds after a rotation or a restored process. Pausing ([running] false)
 * banks the time already counted and resuming starts a new run on top of it; both are saved too. The
 * end is saved as well, so coming back after zero (e.g. a rotation once the time is up) never calls
 * [onFinished] a second time. The ring is drawn reading the time only in the draw phase, and the
 * number recomposes only when the whole second changes.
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
    val totalMillis = totalSeconds.coerceAtLeast(0) * MILLIS_PER_SECOND
    var bankedMillis by rememberSaveable(restartKey) { mutableLongStateOf(0L) }
    var runStartedAt by rememberSaveable(restartKey) { mutableLongStateOf(NOT_RUNNING) }
    var done by rememberSaveable(restartKey) { mutableStateOf(false) }
    var elapsedMillis by remember(restartKey) { mutableLongStateOf(countedMillis(bankedMillis, runStartedAt)) }
    val secondsLeft by remember(restartKey, totalMillis) {
        derivedStateOf { ((totalMillis - elapsedMillis).coerceAtLeast(0L) + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND }
    }
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(restartKey, running, reduced, totalMillis) {
        if (done) return@LaunchedEffect
        if (!running) {
            bankedMillis = countedMillis(bankedMillis, runStartedAt)
            runStartedAt = NOT_RUNNING
            elapsedMillis = bankedMillis
            return@LaunchedEffect
        }
        if (runStartedAt == NOT_RUNNING) runStartedAt = SystemClock.elapsedRealtime()
        while (true) {
            val counted = countedMillis(bankedMillis, runStartedAt)
            elapsedMillis = counted.coerceAtMost(totalMillis)
            if (counted >= totalMillis) break
            if (reduced) {
                val toNextSecond = (totalMillis - counted) % MILLIS_PER_SECOND
                delay(if (toNextSecond == 0L) MILLIS_PER_SECOND else toNextSecond)
            } else {
                withFrameNanos { }
            }
        }
        bankedMillis = totalMillis
        runStartedAt = NOT_RUNNING
        done = true
        finished()
    }
    val description = stringResource(R.string.games_seconds_left, secondsLeft.toInt())
    Box(
        modifier =
            modifier
                .size(size)
                .semantics { contentDescription = description }
                .drawWithCache {
                    val w = stroke.toPx()
                    val topLeft = Offset(w / 2f, w / 2f)
                    val arcSize = Size(this.size.width - w, this.size.height - w)
                    val trackStroke = Stroke(w)
                    val arcStroke = Stroke(w, cap = StrokeCap.Round)
                    onDrawBehind {
                        drawArc(c.track, 0f, FULL_TURN, false, topLeft, arcSize, style = trackStroke)
                        val left = if (reduced) secondsLeft * MILLIS_PER_SECOND else totalMillis - elapsedMillis
                        val fraction = if (totalMillis > 0L) (left.toFloat() / totalMillis).coerceIn(0f, 1f) else 0f
                        drawArc(accent, RING_START, FULL_TURN * fraction, false, topLeft, arcSize, style = arcStroke)
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = formatSeconds(secondsLeft.toInt()),
            style = if (size >= 120.dp) PeopleHubTheme.type.kpiMedium else MaterialTheme.typography.titleMedium,
            color = c.text,
        )
    }
}

/** The time counted so far: the banked runs plus the current one, if any. */
private fun countedMillis(
    bankedMillis: Long,
    runStartedAt: Long,
): Long =
    if (runStartedAt == NOT_RUNNING) {
        bankedMillis
    } else {
        bankedMillis + (SystemClock.elapsedRealtime() - runStartedAt).coerceAtLeast(0L)
    }

private const val MILLIS_PER_SECOND = 1_000L

/** [CountdownRing]'s saved start instant while it is paused or not started yet. */
private const val NOT_RUNNING = -1L
private const val FULL_TURN = 360f

/** 12 o'clock. */
private const val RING_START = -90f

/** "5" under a minute, "3:40" above. */
fun formatSeconds(seconds: Int): String =
    if (seconds < 60) seconds.toString() else "%d:%02d".format(seconds / 60, seconds % 60)

/**
 * One animated position fills the segments and carries a spark to the active card. Both use the
 * same draw-phase value, so a quick series of swipes can change direction without a second trail.
 */
@Composable
fun SegmentProgress(
    total: Int,
    current: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    if (total <= 0) return
    val c = PeopleHubTheme.colors
    val motion = PeopleHubTheme.motion
    val spark = remember { starPath(4, 1f, 0.3f) }
    val description = stringResource(R.string.games_progress, (current + 1).coerceIn(1, total), total)
    val position by animateFloatAsState(
        targetValue = (current + 0.5f).coerceIn(0f, total.toFloat()),
        animationSpec = tween(if (motion.reduced) 0 else motion.quickMillis, easing = motion.easing),
        label = "cardPosition",
    )
    Canvas(modifier.fillMaxWidth().height(6.dp).semantics { contentDescription = description }) {
        val nominalGap = if (total > MANY_SEGMENTS) 2.dp.toPx() else 4.dp.toPx()
        val gap = minOf(nominalGap, size.width / (2f * total))
        val step = (size.width + gap) / total
        val width = step - gap
        val corner = CornerRadius(minOf(size.height, width) / 2f)
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            repeat(total) { i ->
                val origin = Offset(i * step, 0f)
                drawRoundRect(c.track, origin, Size(width, size.height), corner)
                val filled = width * (position - i).coerceIn(0f, 1f)
                if (filled > 0) drawRoundRect(accent, origin, Size(filled, size.height), corner)
            }
            if (current in 0 until total) {
                translate(position * step - gap / 2f, center.y) {
                    drawCircle(c.heroBg, 6.dp.toPx(), Offset.Zero)
                    val glow = Brush.radialGradient(listOf(c.glowStrong, Color.Transparent), Offset.Zero, 10.dp.toPx())
                    drawCircle(glow, 10.dp.toPx(), Offset.Zero)
                    scale(7.dp.toPx(), Offset.Zero) { drawPath(spark, c.g1) }
                }
            }
        }
    }
}

private const val MANY_SEGMENTS = 20
