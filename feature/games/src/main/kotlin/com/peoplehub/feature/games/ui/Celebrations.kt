package com.peoplehub.feature.games.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoColors
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The celebrations of the games, drawn in Compose: one Canvas per effect, driven by the frame
// clock, with the physics in Particles.kt (fixed pools, no allocation per frame). With animations
// removed nothing moves: no particles, at most a still heart.

/** The shapes are drawn on a 100 x 100 grid centred on the origin, then scaled to the piece. */
private const val PATH_UNIT = 100f
private const val HALF_UNIT = PATH_UNIT / 2f

private const val NANOS_PER_SECOND = 1_000_000_000.0

/** A frame longer than this (a hitch, the app coming back) is counted as this long: nothing teleports. */
private const val MAX_FRAME_SECONDS = 0.05f

/**
 * Where the confetti of a [ConfettiBurst] comes from: two cannons firing up and inwards from the
 * lower corners, a burst from one point ([burst], as fractions of the canvas: e.g. the cup that just
 * landed), or both.
 */
@Immutable
data class ConfettiLaunch(
    val cannons: Boolean = true,
    val burst: Offset = Offset.Unspecified,
) {
    companion object {
        /** The two side cannons alone. */
        val Cannons = ConfettiLaunch()
    }
}

private const val MAX_CONFETTI = 150
private const val FIRST_WAVE = 110
private const val CANNON_WITH_BURST = 38
private const val BURST_WITH_CANNONS = 34
private const val SECOND_WAVE = 36
private const val SECOND_WAVE_SECONDS = 0.55f
private const val MAX_CONFETTI_SECONDS = 9f
private const val PIECE_SIZE_DP = 9
private const val CONFETTI_COLORS = 7

/** The cannons lean this far inwards from the vertical, give or take [CANNON_SPREAD]. */
private const val CANNON_TILT = 22f
private const val CANNON_SPREAD = 14f
private const val CANNON_Y = 0.94f
private const val CANNON_X_INSET = 0.02f

/** Launch speeds, in canvas heights per second. */
private const val CANNON_SPEED_MIN = 2.2f
private const val CANNON_SPEED_MAX = 3.5f
private const val BURST_SPEED_MIN = 0.8f
private const val BURST_SPEED_MAX = 1.8f
private const val BURST_SPREAD = 100f
private const val SHOWER_SPEED_MIN = 0.05f
private const val SHOWER_SPEED_MAX = 0.2f
private const val SHOWER_SPREAD = 25f
private const val SHOWER_DEPTH = 0.35f

/** The pieces lie on the floor this many piece sizes above the bottom edge, so they show while they fade. */
private const val FLOOR_INSET = 0.4f

/** The thinnest a flipping piece gets: never a degenerate zero-width transform. */
private const val MIN_TURN = 0.06f
private const val BACK_SHADE = 0.38f
private const val STAR_GLINT_BASE = 0.7f
private const val STAR_GLINT = 0.3f
private const val STAR_GLINT_RATE = 9f
private val RectTopLeft = Offset(-50f, -30f)
private val RectSize = Size(100f, 60f)
private const val CIRCLE_RADIUS = 38f

/**
 * A confetti party over its whole area (it does not catch touches): the [launch] fires the first
 * wave (cannons from both lower corners and/or a burst from a point), a lighter second wave drifts
 * down from above the top edge a moment later, and every piece flies with drag and gravity, spins,
 * flips in 3D (its back face in a darker shade), flutters while it falls and fades out on the floor.
 * Rectangles, curled ribbons, dots and glinting stars in the colours of [accent] plus gold. Plays once
 * when it enters the composition, then calls [onFinished]; with animations removed it draws nothing
 * and calls [onFinished] at once.
 */
@Composable
fun ConfettiBurst(
    modifier: Modifier = Modifier,
    launch: ConfettiLaunch = ConfettiLaunch.Cannons,
    accent: Color = PeopleHubTheme.colors.accent,
    onFinished: (() -> Unit)? = null,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val pieceSize = with(LocalDensity.current) { PIECE_SIZE_DP.dp.toPx() }
    val look = remember(accent, c) { confettiLook(accent, c) }
    val shapes = remember { PieceShapes() }
    val field = remember(pieceSize) { ConfettiField(MAX_CONFETTI, CONFETTI_COLORS, pieceSize) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var clock by remember { mutableFloatStateOf(0f) }
    val currentLaunch by rememberUpdatedState(launch)
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(field, reduced) {
        if (!reduced) {
            val size = snapshotFlow { area }.first { it.width > 0 && it.height > 0 }
            playConfetti(field, currentLaunch, size.width.toFloat(), size.height.toFloat()) { clock = it }
        }
        finished?.invoke()
    }
    if (reduced) return
    Spacer(
        modifier = modifier.onSizeChanged { area = it }.drawBehind { drawConfetti(field, look, shapes, clock) },
    )
}

/** Runs one confetti party in [field] until the last piece has faded, reporting its clock to [onFrame]. */
private suspend fun playConfetti(
    field: ConfettiField,
    launch: ConfettiLaunch,
    width: Float,
    height: Float,
    onFrame: (Float) -> Unit,
) {
    field.reset(ConfettiAir.forHeight(height).copy(floor = height - field.pieceSize * FLOOR_INSET))
    confettiWave(launch, width, height).forEach { field.spray(it, Random) }
    var showered = false
    runFrames { dt ->
        field.step(dt)
        if (!showered && field.elapsed >= SECOND_WAVE_SECONDS) {
            showered = true
            field.spray(confettiShower(width, height), Random)
        }
        onFrame(field.elapsed)
        !(showered && field.aliveCount == 0) && field.elapsed < MAX_CONFETTI_SECONDS
    }
}

/** Calls [onFrame] on every frame with the seconds since the previous one, until it returns false. */
private suspend fun runFrames(onFrame: (Float) -> Boolean) {
    var last = withFrameNanos { it }
    var running = true
    while (running) {
        val now = withFrameNanos { it }
        val dt = ((now - last) / NANOS_PER_SECOND).toFloat().coerceIn(0f, MAX_FRAME_SECONDS)
        last = now
        running = onFrame(dt)
    }
}

/** The first wave of [launch] on a [width] x [height] canvas. */
internal fun confettiWave(
    launch: ConfettiLaunch,
    width: Float,
    height: Float,
): List<ConfettiSpray> {
    val both = launch.cannons && launch.burst.isSpecified
    val perCannon = if (both) CANNON_WITH_BURST else FIRST_WAVE / 2
    val sprays = ArrayList<ConfettiSpray>(3)
    if (launch.cannons) {
        sprays += cannon(x = -width * CANNON_X_INSET, height = height, angle = -90f + CANNON_TILT, count = perCannon)
        sprays += cannon(x = width * (1f + CANNON_X_INSET), height = height, angle = -90f - CANNON_TILT, count = perCannon)
    }
    if (launch.burst.isSpecified) {
        sprays +=
            ConfettiSpray(
                x = launch.burst.x * width,
                y = launch.burst.y * height,
                angle = -90f,
                spread = BURST_SPREAD,
                speedMin = height * BURST_SPEED_MIN,
                speedMax = height * BURST_SPEED_MAX,
                count = if (both) BURST_WITH_CANNONS else FIRST_WAVE,
            )
    }
    return sprays
}

private fun cannon(
    x: Float,
    height: Float,
    angle: Float,
    count: Int,
): ConfettiSpray =
    ConfettiSpray(
        x = x,
        y = height * CANNON_Y,
        angle = angle,
        spread = CANNON_SPREAD,
        speedMin = height * CANNON_SPEED_MIN,
        speedMax = height * CANNON_SPEED_MAX,
        count = count,
    )

/** The lighter second wave: a slow shower entering from above the top edge, across the whole width. */
internal fun confettiShower(
    width: Float,
    height: Float,
): ConfettiSpray =
    ConfettiSpray(
        x = 0f,
        y = 0f,
        angle = 90f,
        spread = SHOWER_SPREAD,
        speedMin = height * SHOWER_SPEED_MIN,
        speedMax = height * SHOWER_SPEED_MAX,
        count = SECOND_WAVE,
        width = width,
        depth = height * SHOWER_DEPTH,
    )

/** The colours of the pieces (front faces) and their darker back faces. */
@Immutable
private class ConfettiLook(
    val fronts: List<Color>,
    val backs: List<Color>,
)

/** The accent, a lighter accent, three golds, an accent-coral and the light text tone: [CONFETTI_COLORS] colours. */
private fun confettiLook(
    accent: Color,
    c: VellutoColors,
): ConfettiLook {
    val fronts = listOf(accent, lerp(accent, c.text, 0.45f), c.g1, c.g2, c.g3, lerp(accent, c.err, 0.5f), c.text)
    return ConfettiLook(fronts = fronts, backs = fronts.map { lerp(it, c.bg, BACK_SHADE) })
}

/** The paths of the pieces, on the [PATH_UNIT] grid. */
private class PieceShapes {
    val ribbon =
        Path().apply {
            moveTo(-70f, 0f)
            cubicTo(-50f, -38f, -25f, 38f, 0f, 0f)
            cubicTo(25f, -38f, 50f, 38f, 70f, 0f)
        }
    val ribbonStroke = Stroke(width = 18f, cap = StrokeCap.Round)
    val star = starPath(points = 5, outer = 50f, inner = 22f)
    val sparkle = starPath(points = 4, outer = 50f, inner = 11f)
    val heart = heartPath()
}

internal fun starPath(
    points: Int,
    outer: Float,
    inner: Float,
): Path =
    Path().apply {
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) outer else inner
            val a = -PI.toFloat() / 2f + i * PI.toFloat() / points
            if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r)
        }
        close()
    }

/** A plump heart, 100 wide and about 90 tall, centred on the origin. */
private fun heartPath(): Path =
    Path().apply {
        moveTo(0f, 45f)
        cubicTo(-17.5f, 31f, -50f, 9f, -50f, -15f)
        cubicTo(-50f, -35f, -37f, -46f, -25f, -46f)
        cubicTo(-10f, -46f, 0f, -36f, 0f, -25f)
        cubicTo(0f, -36f, 10f, -46f, 25f, -46f)
        cubicTo(37f, -46f, 50f, -35f, 50f, -15f)
        cubicTo(50f, 9f, 17.5f, 31f, 0f, 45f)
        close()
    }

private fun DrawScope.drawConfetti(
    field: ConfettiField,
    look: ConfettiLook,
    shapes: PieceShapes,
    time: Float,
) {
    for (i in 0 until field.capacity) {
        if (!field.alive[i]) continue
        val turn = field.turn(i)
        val unit = field.size[i] / PATH_UNIT
        val sx = unit * if (turn < 0f) min(turn, -MIN_TURN) else max(turn, MIN_TURN)
        val sy = unit * field.tilt(i)
        val shape = field.shape[i]
        val base = if (turn < 0f) look.backs[field.color[i]] else look.fronts[field.color[i]]
        val glint = if (shape == ConfettiShape.STAR) STAR_GLINT_BASE + STAR_GLINT * sin(time * STAR_GLINT_RATE + i) else 1f
        val color = base.copy(alpha = (field.alpha(i) * glint).coerceIn(0f, 1f))
        withTransform({
            translate(field.x[i], field.y[i])
            rotate(field.angle[i], pivot = Offset.Zero)
            scale(sx, sy, pivot = Offset.Zero)
        }) {
            when (shape) {
                ConfettiShape.RECT -> drawRect(color, topLeft = RectTopLeft, size = RectSize)
                ConfettiShape.RIBBON -> drawPath(shapes.ribbon, color, style = shapes.ribbonStroke)
                ConfettiShape.CIRCLE -> drawCircle(color, radius = CIRCLE_RADIUS, center = Offset.Zero)
                else -> drawPath(shapes.star, color)
            }
        }
    }
}

private const val MAX_HEARTS = 48
private const val BLOOM_HEARTS = 18
private const val HEART_COLORS = 4
private const val DEPTH_LEVELS = 3
private const val MAX_HEARTS_SECONDS = 8f

/** Sizes as shares of the shorter side of the area: the big heart's and a near small heart's half width. */
private const val CENTRAL_SHARE = 0.2f
private const val HEART_SHARE = 0.07f

/** A near heart rises this many shorter sides per second. */
private const val RISE_SHARE = 0.6f
private const val HEART_RED_MIX = 0.7f
private const val FAR_FOG = 0.45f

/** Hearts closer than this are drawn in front of the big heart, the others behind it, out of focus. */
private const val NEAR_DEPTH = 0.5f
private const val FAR_DEPTH = 0.35f
private const val DEFOCUS_SCALE_1 = 1.18f
private const val DEFOCUS_SCALE_2 = 1.36f
private const val DEFOCUS_ALPHA_1 = 0.2f
private const val DEFOCUS_ALPHA_2 = 0.1f
private const val SQUASH_X = 0.8f
private const val HIGHLIGHT_ALPHA = 0.55f
private val HighlightTopLeft = Offset(-37f, -36f)
private val HighlightSize = Size(20f, 13f)

private const val CENTRAL_GROW = 0.18f
private const val GLOW_SHARE = 0.42f
private const val GLOW_ALPHA = 0.9f

/** The glow rests at this share and swells with each beat. */
private const val GLOW_BASE = 0.6f
private const val GLOW_BEAT = 2.5f
private const val RING_FROM = 0.16f
private const val RING_TO = 0.62f
private const val RING_ALPHA = 0.85f
private const val RING_STEPS = 8
private const val RING_WIDTH_FROM_DP = 6f
private const val RING_WIDTH_TO_DP = 1f

/**
 * Hearts blooming from the centre of the area (drawn without catching touches): a big heart springs
 * in with squash and stretch and beats twice (lub-dub), each beat sending out a shock ring; small
 * hearts bloom around it and rise swaying, at different depths (the far ones smaller, slower, fainter
 * and out of focus behind the big one, the near ones in front), with gold sparkles twinkling around.
 * The hearts can leave the area while they rise. [loop] keeps the heart beating and the small hearts
 * coming (an ambient loop); otherwise it plays once and calls [onFinished]. With animations removed
 * nothing moves: [restingHeart] then shows the big heart still, otherwise nothing is drawn.
 */
@Composable
fun HeartsBloom(
    modifier: Modifier = Modifier,
    accent: Color = PeopleHubTheme.colors.accent,
    loop: Boolean = false,
    restingHeart: Boolean = false,
    onFinished: (() -> Unit)? = null,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val look = remember(accent, c) { heartsLook(accent, c) }
    val shapes = remember { PieceShapes() }
    val field = remember { HeartsField(MAX_HEARTS, HEART_COLORS) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var clock by remember { mutableFloatStateOf(0f) }
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(loop, reduced) {
        if (!reduced) {
            val size = snapshotFlow { area }.first { it.width > 0 && it.height > 0 }
            field.reset(heartsConfig(size.width.toFloat(), size.height.toFloat(), loop))
            clock = 0f
            runFrames { dt ->
                field.step(dt, Random)
                clock = field.elapsed
                !field.finished && (loop || field.elapsed < MAX_HEARTS_SECONDS)
            }
        }
        finished?.invoke()
    }
    if (reduced && !restingHeart) return
    Spacer(
        modifier =
            modifier
                .onSizeChanged { area = it }
                .drawWithCache {
                    val glow =
                        Brush.radialGradient(
                            colors = listOf(look.glow, Color.Transparent),
                            center = size.center,
                            radius = size.minDimension * GLOW_SHARE,
                        )
                    val rings =
                        Array(RING_STEPS) { step ->
                            Stroke(width = lerpF(RING_WIDTH_FROM_DP, RING_WIDTH_TO_DP, step / (RING_STEPS - 1f)).dp.toPx())
                        }
                    onDrawBehind {
                        if (reduced) {
                            val s = size.minDimension * CENTRAL_SHARE / HALF_UNIT
                            drawHeart(center, s, s, look.main, look.highlight, 1f, shapes)
                        } else {
                            val t = clock
                            drawHearts(field, look, shapes, near = false)
                            drawCentralHeart(t, loop, look, shapes, glow, rings)
                            drawHearts(field, look, shapes, near = true)
                        }
                    }
                },
    )
}

/** The hearts of an area of [width] x [height]: they bloom around its centre. */
private fun heartsConfig(
    width: Float,
    height: Float,
    loop: Boolean,
): HeartsConfig {
    val m = min(width, height)
    return HeartsConfig(
        centerX = width / 2f,
        centerY = height / 2f,
        radius = m / 2f,
        heartSize = m * HEART_SHARE,
        rise = m * RISE_SHARE,
        hearts = BLOOM_HEARTS,
        loop = loop,
    )
}

/**
 * The colours of the hearts: [main] for the big one, [HEART_COLORS] tones for the small ones, each in
 * [DEPTH_LEVELS] depths (the far ones sunk towards the background), the gold [sparkles].
 */
@Immutable
private class HeartsLook(
    val main: Color,
    val highlight: Color,
    val glow: Color,
    val ring: Color,
    val hearts: List<Color>,
    val sparkles: List<Color>,
)

private fun heartsLook(
    accent: Color,
    c: VellutoColors,
): HeartsLook {
    val main = lerp(accent, c.err, HEART_RED_MIX)
    val tones = listOf(main, lerp(main, c.text, 0.3f), lerp(accent, c.err, 0.4f), lerp(c.err, c.text, 0.2f))
    val hearts =
        tones.flatMap { tone ->
            List(DEPTH_LEVELS) { level -> lerp(tone, c.bg, FAR_FOG * (1f - level / (DEPTH_LEVELS - 1f))) }
        }
    return HeartsLook(
        main = main,
        highlight = lerp(main, c.text, 0.6f),
        glow = main.copy(alpha = 0.45f),
        ring = lerp(main, c.g1, 0.4f),
        hearts = hearts,
        sparkles = listOf(c.g1, c.g2, c.text, lerp(main, c.text, 0.5f)),
    )
}

/** The small hearts and the sparkles: the far ones ([near] false) or the near ones and the sparkles. */
private fun DrawScope.drawHearts(
    field: HeartsField,
    look: HeartsLook,
    shapes: PieceShapes,
    near: Boolean,
) {
    for (i in 0 until field.capacity) {
        if (field.alive[i] && (field.depth[i] >= NEAR_DEPTH) == near) drawHeartParticle(field, i, look, shapes)
    }
}

/** Particle [i] of [field]: a sparkle, or a heart (out of focus when far). */
private fun DrawScope.drawHeartParticle(
    field: HeartsField,
    i: Int,
    look: HeartsLook,
    shapes: PieceShapes,
) {
    val alpha = field.alpha(i)
    val unit = field.size[i] / HALF_UNIT * field.scale(i)
    if (alpha <= 0f || unit <= 0f) return
    val x = field.x(i)
    val y = field.y(i)
    if (field.kind[i] == HeartKind.SPARKLE) {
        withTransform({
            translate(x, y)
            rotate(field.tilt(i), pivot = Offset.Zero)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            drawPath(shapes.sparkle, look.sparkles[field.color[i]].copy(alpha = alpha))
        }
    } else {
        val depth = field.depth[i]
        val level = (depth * (DEPTH_LEVELS - 1) + 0.5f).toInt()
        val color = look.hearts[field.color[i] * DEPTH_LEVELS + level]
        val st = field.stretch(i)
        withTransform({
            translate(x, y)
            rotate(field.tilt(i), pivot = Offset.Zero)
            scale(unit * (1f - st * SQUASH_X), unit * (1f + st), pivot = Offset.Zero)
        }) {
            if (depth < FAR_DEPTH) {
                // Out of focus: two wider, fainter copies behind it read as a soft blur.
                scale(DEFOCUS_SCALE_2, DEFOCUS_SCALE_2, pivot = Offset.Zero) {
                    drawPath(shapes.heart, color.copy(alpha = alpha * DEFOCUS_ALPHA_2))
                }
                scale(DEFOCUS_SCALE_1, DEFOCUS_SCALE_1, pivot = Offset.Zero) {
                    drawPath(shapes.heart, color.copy(alpha = alpha * DEFOCUS_ALPHA_1))
                }
                drawPath(shapes.heart, color.copy(alpha = alpha))
            } else {
                drawPath(shapes.heart, color.copy(alpha = alpha))
                drawOval(look.highlight.copy(alpha = alpha * HIGHLIGHT_ALPHA), topLeft = HighlightTopLeft, size = HighlightSize)
            }
        }
    }
}

/** The big heart at [t] seconds: spring bloom with squash and stretch, the lub-dub, the shock ring, the glow. */
private fun DrawScope.drawCentralHeart(
    t: Float,
    loop: Boolean,
    look: HeartsLook,
    shapes: PieceShapes,
    glow: Brush,
    rings: Array<Stroke>,
) {
    val fade = HeartMotion.centralFade(t, loop)
    if (fade >= 1f) return
    val alpha = 1f - fade
    val bloom = HeartMotion.bloom(t, HeartMotion.CENTRAL_DAMPING, HeartMotion.CENTRAL_OMEGA)
    val pulse = HeartMotion.pulse(t, loop)
    val shock = HeartMotion.shock(t, loop)
    if (shock >= 0f) {
        val left = 1f - shock
        val spread = 1f - left * left * left
        drawCircle(
            color = look.ring.copy(alpha = alpha * RING_ALPHA * left * left),
            radius = size.minDimension * lerpF(RING_FROM, RING_TO, spread),
            center = center,
            style = rings[(shock * (rings.size - 1)).roundToInt()],
        )
    }
    drawCircle(
        brush = glow,
        radius = size.minDimension * GLOW_SHARE,
        center = center,
        alpha = (alpha * GLOW_ALPHA * bloom * (GLOW_BASE + (pulse - 1f) * GLOW_BEAT)).coerceIn(0f, 1f),
    )
    val st = HeartMotion.stretch(t, HeartMotion.CENTRAL_DAMPING, HeartMotion.CENTRAL_OMEGA)
    val s = size.minDimension * CENTRAL_SHARE / HALF_UNIT * bloom * pulse * (1f + CENTRAL_GROW * fade)
    drawHeart(center, s * (1f - st * SQUASH_X), s * (1f + st), look.main, look.highlight, alpha, shapes)
}

private fun DrawScope.drawHeart(
    center: Offset,
    scaleX: Float,
    scaleY: Float,
    color: Color,
    highlight: Color,
    alpha: Float,
    shapes: PieceShapes,
) {
    if (scaleX <= 0f || scaleY <= 0f) return
    withTransform({
        translate(center.x, center.y)
        scale(scaleX, scaleY, pivot = Offset.Zero)
    }) {
        drawPath(shapes.heart, color.copy(alpha = alpha))
        drawOval(highlight.copy(alpha = alpha * HIGHLIGHT_ALPHA), topLeft = HighlightTopLeft, size = HighlightSize)
    }
}
