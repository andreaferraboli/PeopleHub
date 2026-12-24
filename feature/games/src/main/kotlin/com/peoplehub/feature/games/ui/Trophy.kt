package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.components.illustrationBitmap
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoColors
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.TrophyTier
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The direction of the cup's entrance, in beats:
// 1. the halo opens while the cup falls from above the screen, stretched and tilted (gravity easing);
// 2. it lands: squash, a small hop, then a bouncy spring back that overshoots into a stretch;
//    the shock ring and the sparks burst from its foot, and the haptic hits ([onLanded]);
// 3. then the loops: rays turning behind it, a breathing halo, a light sweep crossing the cup.
// The consolation cup lands crooked and keeps wobbling to a slightly tilted rest.

private const val STAGE_HEIGHT_DP = 250
private const val CUP_WIDTH_DP = 150
private const val CUP_HEIGHT_DP = 172
private const val CONSOLATION_SCALE = 0.84f
private const val DROP_HEIGHT_DP = 420
private const val HOP_HEIGHT_DP = 20

/** Where the plinth meets the ground, below the stage centre: the shadow and the landing burst sit there. */
private const val SHADOW_OFFSET_DP = 80
private const val BURST_OFFSET_DP = 92

/** The halo and the rays are centred on the bowl, at this share of the stage height. */
private const val HALO_CENTER_Y = 0.37f

private const val HALO_IN_MILLIS = 420
private const val FALL_MILLIS = 560
private const val SQUASH_MILLIS = 80
private const val HOP_UP_MILLIS = 170
private const val SHOCK_MILLIS = 700
private const val RAYS_TURN_MILLIS = 18_000
private const val SHEEN_PERIOD_MILLIS = 3_400

/** The fall accelerates like a dropped object (ease-in); the hop decelerates like a throw (ease-out). */
private val GravityEasing = CubicBezierEasing(0.5f, 0f, 0.9f, 0.55f)
private val HopEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** How strong the squash and stretch are: scaleX = 1 + s * this, scaleY = 1 - s * this. */
private const val SQUASH_AMOUNT = 0.22f
private const val FALL_STRETCH = -0.45f
private const val FALL_TILT_DEG = -12f
private const val CONSOLATION_TILT_DEG = 7f
private const val SETTLE_DAMPING = 0.3f
private const val SETTLE_STIFFNESS = 320f
private const val WOBBLE_DAMPING = 0.18f
private const val WOBBLE_STIFFNESS = 140f
private const val HOP_DAMPING = 0.45f
private const val HOP_STIFFNESS = 420f

/** Part of the sheen period during which the band crosses the cup; the rest is a pause. */
private const val SHEEN_SWEEP_SHARE = 0.32f
private const val HALO_BREATH_LOW = 0.94f
private const val HALO_BREATH_HIGH = 1.06f
private const val STATIC_RAYS_ANGLE = 8f
private const val STATIC_SHEEN = 0.9f

/**
 * How a tier looks: the ramp of the cup (from the lightest highlight to the deepest shade), how many
 * rays turn behind it and how bright they are, how many sparks burst at the landing.
 */
@Immutable
private data class TierLook(
    val light: Color,
    val mid: Color,
    val base: Color,
    val deep: Color,
    val deepest: Color,
    val rays: Int,
    val rayAlpha: Float,
    val sparks: Int,
)

/** The look of [tier], from the Velluto tokens only: the gold ramp, the neutral text tones, a warm mix for bronze. */
private fun tierLook(
    tier: TrophyTier,
    c: VellutoColors,
): TierLook =
    when (tier) {
        TrophyTier.GOLD -> TierLook(c.g1, c.g2, c.g3, c.g4, c.g5, rays = 14, rayAlpha = 0.34f, sparks = 12)
        TrophyTier.SILVER ->
            TierLook(
                light = c.text,
                mid = lerp(c.text, c.text2, 0.35f),
                base = c.text2,
                deep = lerp(c.text2, c.bg, 0.4f),
                deepest = lerp(c.text2, c.bg, 0.65f),
                rays = 10,
                rayAlpha = 0.22f,
                sparks = 9,
            )
        TrophyTier.BRONZE -> warmLook(lerp(c.g4, c.err, 0.35f), c, rays = 8, rayAlpha = 0.16f, sparks = 6)
        TrophyTier.CONSOLATION -> warmLook(lerp(lerp(c.g4, c.err, 0.35f), c.text2, 0.5f), c, rays = 0, rayAlpha = 0f, sparks = 0)
    }

private fun warmLook(
    base: Color,
    c: VellutoColors,
    rays: Int,
    rayAlpha: Float,
    sparks: Int,
): TierLook =
    TierLook(
        light = lerp(base, c.text, 0.55f),
        mid = lerp(base, c.text, 0.25f),
        base = base,
        deep = lerp(base, c.bg, 0.35f),
        deepest = lerp(base, c.bg, 0.6f),
        rays = rays,
        rayAlpha = rayAlpha,
        sparks = sparks,
    )

/** The spoken name of the cup of [tier]. */
@Composable
fun trophyLabel(tier: TrophyTier): String =
    stringResource(
        when (tier) {
            TrophyTier.GOLD -> R.string.games_trophy_gold
            TrophyTier.SILVER -> R.string.games_trophy_silver
            TrophyTier.BRONZE -> R.string.games_trophy_bronze
            TrophyTier.CONSOLATION -> R.string.games_trophy_consolation
        },
    )

/**
 * The animated values of the cup, in one place: the halo opening, the fall (1 = above the screen,
 * 0 = standing), the squash (+1) and stretch (-1), the hop after the impact, the tilt in degrees and
 * the landing burst. Starts at rest when [instant], else ready to fall.
 */
@Stable
private class CupMotion(
    instant: Boolean,
    private val restTilt: Float,
) {
    val halo = Animatable(if (instant) 1f else 0f)
    val drop = Animatable(if (instant) 0f else 1f)
    val squash = Animatable(if (instant) 0f else FALL_STRETCH)
    val hop = Animatable(0f)
    val tilt = Animatable(if (instant) restTilt else FALL_TILT_DEG)
    val shock = Animatable(if (instant) 1f else 0f)

    /** Everything at its final value. */
    suspend fun rest() {
        halo.snapTo(1f)
        drop.snapTo(0f)
        squash.snapTo(0f)
        hop.snapTo(0f)
        tilt.snapTo(restTilt)
        shock.snapTo(1f)
    }

    /** The halo opens while the cup falls, accelerating, still stretched and tilted. */
    suspend fun fall() {
        coroutineScope {
            launch { halo.animateTo(1f, tween(HALO_IN_MILLIS)) }
            launch { tilt.animateTo(FALL_TILT_DEG / 2f, tween(FALL_MILLIS, easing = GravityEasing)) }
            drop.animateTo(0f, tween(FALL_MILLIS, easing = GravityEasing))
        }
    }

    /** The impact: burst, squash then a bouncy release, a hop, and the tilt settling ([wobbly]: a long wobble). */
    suspend fun land(wobbly: Boolean) {
        coroutineScope {
            launch { shock.animateTo(1f, tween(SHOCK_MILLIS, easing = LinearEasing)) }
            launch {
                squash.animateTo(1f, tween(SQUASH_MILLIS))
                squash.animateTo(0f, spring(dampingRatio = SETTLE_DAMPING, stiffness = SETTLE_STIFFNESS))
            }
            launch {
                hop.animateTo(1f, tween(HOP_UP_MILLIS, easing = HopEasing))
                hop.animateTo(0f, spring(dampingRatio = HOP_DAMPING, stiffness = HOP_STIFFNESS))
            }
            val damping = if (wobbly) WOBBLE_DAMPING else SETTLE_DAMPING
            val stiffness = if (wobbly) WOBBLE_STIFFNESS else SETTLE_STIFFNESS
            tilt.animateTo(restTilt, spring(dampingRatio = damping, stiffness = stiffness))
        }
    }
}

/**
 * The cup of the end screen, drawn in Compose in the colours of its [tier] with the game's [accent]
 * light behind it. Unless [instant], it falls in from above the screen and lands with squash and
 * stretch, a shock ring and sparks, calling [onLanded] at the impact; then the rays turn, the halo
 * breathes and a light sweep crosses the cup, in loop. [instant] (animations removed, the intro
 * skipped or already seen) shows the cup at rest at once; with animations removed the loops stand
 * still too. While the intro runs, TalkBack offers [onSkip].
 */
@Composable
fun TrophyStage(
    tier: TrophyTier,
    accent: GameAccent,
    instant: Boolean,
    onLanded: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val look = remember(tier, c) { tierLook(tier, c) }
    val haptic = LocalHapticFeedback.current
    val landed by rememberUpdatedState(onLanded)
    val consolation = tier == TrophyTier.CONSOLATION
    val motion = remember { CupMotion(instant, restTilt = if (consolation) CONSOLATION_TILT_DEG else 0f) }
    var running by remember { mutableStateOf(!instant) }
    var hasLanded by remember { mutableStateOf(instant) }

    LaunchedEffect(instant) {
        if (instant) {
            motion.rest()
        } else {
            motion.fall()
            hasLanded = true
            landed()
            if (tier == TrophyTier.GOLD || tier == TrophyTier.SILVER) GameHaptics.strong(haptic) else GameHaptics.light(haptic)
            motion.land(wobbly = consolation)
        }
        hasLanded = true
        running = false
    }

    val label = trophyLabel(tier)
    val skipLabel = stringResource(R.string.games_end_skip_intro)
    val skippable = running
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(STAGE_HEIGHT_DP.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    if (skippable) {
                        onClick(label = skipLabel) {
                            onSkip()
                            true
                        }
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        TrophyLight(look = look, accent = accent, motion = motion)
        CupGround(look = look, accent = accent, motion = motion)
        Cup(tier = tier, look = look, motion = motion, scale = if (consolation) CONSOLATION_SCALE else 1f)
        if (consolation && hasLanded) {
            // The gentle tease of a low score: the "bummer" face pops beside the crooked cup, once.
            GameRive(
                illustration = GameIllustration.Miss,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 36.dp).size(76.dp),
            )
        }
    }
}

/** The halo and the rays behind the cup, centred on the bowl: they open with the intro, then breathe and turn. */
@Composable
private fun TrophyLight(
    look: TierLook,
    accent: GameAccent,
    motion: CupMotion,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val rays = loop(reduced, RAYS_TURN_MILLIS, RepeatMode.Restart, "rays")
    val breath = loop(reduced, PeopleHubTheme.motion.breathMillis, RepeatMode.Reverse, "halo")
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height * HALO_CENTER_Y)
        val open = motion.halo.value
        val breathe = breath?.let { HALO_BREATH_LOW + (HALO_BREATH_HIGH - HALO_BREATH_LOW) * it.value } ?: 1f
        val radius = size.height * 0.62f * open * breathe
        if (radius > 0f) {
            drawCircle(
                brush = Brush.radialGradient(listOf(accent.glow, Color.Transparent), center = center, radius = radius),
                radius = radius,
                center = center,
            )
        }
        val angle = rays?.let { it.value * FULL_CIRCLE_DEG } ?: STATIC_RAYS_ANGLE
        drawRays(look, accent.fill, center, size.height * 0.75f * open, angle)
    }
}

/** The ground under the cup: its shadow (small while the cup is high) and the landing burst. */
@Composable
private fun CupGround(
    look: TierLook,
    accent: GameAccent,
    motion: CupMotion,
) {
    val shadow = PeopleHubTheme.colors.dropShadow
    Canvas(
        modifier =
            Modifier
                .size(width = CUP_WIDTH_DP.dp, height = 18.dp)
                .offset(y = SHADOW_OFFSET_DP.dp),
    ) {
        val k = 1f - motion.drop.value
        val w = size.width * (0.3f + 0.6f * k)
        drawOval(
            color = shadow.copy(alpha = shadow.alpha * k),
            topLeft = Offset((size.width - w) / 2f, 0f),
            size = Size(w, size.height),
        )
    }
    Canvas(
        modifier =
            Modifier
                .size(width = (CUP_WIDTH_DP * 2).dp, height = 80.dp)
                .offset(y = BURST_OFFSET_DP.dp),
    ) {
        drawLandingBurst(motion.shock.value, look, accent.fill)
    }
}

/** The cup itself, moved by [motion] from its foot, with the light sweep crossing it in loop. */
@Composable
private fun Cup(
    tier: TrophyTier,
    look: TierLook,
    motion: CupMotion,
    scale: Float,
) {
    val sheenLight = PeopleHubTheme.colors.onMedia
    val styled = illustrationBitmap("trophy_" + tier.name.lowercase())
    val sheen = loop(PeopleHubTheme.motion.reduced, SHEEN_PERIOD_MILLIS, RepeatMode.Restart, "sheen")
    Canvas(
        modifier =
            Modifier
                .size(width = CUP_WIDTH_DP.dp, height = CUP_HEIGHT_DP.dp)
                .graphicsLayer {
                    // Offscreen, so the light sweep is clipped to the cup's own pixels (SrcAtop).
                    compositingStrategy = CompositingStrategy.Offscreen
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    translationY = -(motion.drop.value * DROP_HEIGHT_DP + motion.hop.value * HOP_HEIGHT_DP) * density
                    val s = motion.squash.value * SQUASH_AMOUNT
                    scaleX = scale * (1f + s)
                    scaleY = scale * (1f - s)
                    rotationZ = motion.tilt.value
                },
    ) {
        if (styled == null) {
            drawCup(look)
        } else {
            drawImage(styled, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        }
        val p = sheen?.value ?: STATIC_SHEEN
        if (p < SHEEN_SWEEP_SHARE) drawSheen(p / SHEEN_SWEEP_SHARE, sheenLight)
    }
}

/** A 0..1 loop over [millis], or `null` when animations are removed (the caller draws its still frame). */
@Composable
private fun loop(
    reduced: Boolean,
    millis: Int,
    mode: RepeatMode,
    label: String,
): State<Float>? =
    if (reduced) {
        null
    } else {
        rememberInfiniteTransition(label = label).animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(millis, easing = LinearEasing), mode),
            label = label,
        )
    }

private const val FULL_CIRCLE_DEG = 360f
private const val TWO_PI_F = (2 * PI).toFloat()

/** Soft wedges turning around [center], fading out towards [length]. */
private fun DrawScope.drawRays(
    look: TierLook,
    color: Color,
    center: Offset,
    length: Float,
    angleDeg: Float,
) {
    if (look.rays == 0 || length <= 0f) return
    val half = FULL_CIRCLE_DEG / look.rays / 4f
    val brush = Brush.radialGradient(listOf(color.copy(alpha = look.rayAlpha), Color.Transparent), center = center, radius = length)
    rotate(angleDeg, pivot = center) {
        for (i in 0 until look.rays) {
            val a = (i * FULL_CIRCLE_DEG / look.rays) * TWO_PI_F / FULL_CIRCLE_DEG
            val d = half * TWO_PI_F / FULL_CIRCLE_DEG
            val wedge =
                Path().apply {
                    moveTo(center.x, center.y)
                    lineTo(center.x + cos(a - d) * length, center.y + sin(a - d) * length)
                    lineTo(center.x + cos(a + d) * length, center.y + sin(a + d) * length)
                    close()
                }
            drawPath(wedge, brush)
        }
    }
}

/** The shock ring widening from the cup's foot and the sparks flying out, both fading with [p]. */
private fun DrawScope.drawLandingBurst(
    p: Float,
    look: TierLook,
    color: Color,
) {
    if (p <= 0f || p >= 1f) return
    val center = Offset(size.width / 2f, size.height * 0.35f)
    val fade = 1f - p
    drawOval(
        color = color.copy(alpha = 0.7f * fade),
        topLeft = Offset(center.x - size.width * 0.5f * p, center.y - size.height * 0.3f * p),
        size = Size(size.width * p, size.height * 0.6f * p),
        style = Stroke(width = 3.dp.toPx() * fade + 1f),
    )
    for (i in 0 until look.sparks) {
        // Sparks fan out upward, in a half circle above the ground.
        val a = PI.toFloat() + (i + 0.5f) * PI.toFloat() / look.sparks
        val r = size.width * (0.18f + 0.42f * p)
        val pos = Offset(center.x + cos(a) * r, center.y + sin(a) * r * 1.6f)
        val len = 7.dp.toPx() * fade
        drawLine(look.light.copy(alpha = fade), pos - Offset(len, 0f), pos + Offset(len, 0f), strokeWidth = 2.5f, cap = StrokeCap.Round)
        drawLine(look.light.copy(alpha = fade), pos - Offset(0f, len), pos + Offset(0f, len), strokeWidth = 2.5f, cap = StrokeCap.Round)
    }
}

/** The cup: bowl with rim, handles, stem with knot, base, plinth, a star and a highlight. */
private fun DrawScope.drawCup(look: TierLook) {
    val w = size.width
    val h = size.height
    val sideLight = Brush.horizontalGradient(listOf(look.light, look.mid, look.base, look.deep), startX = 0.2f * w, endX = 0.8f * w)
    val handleStroke = Stroke(width = 0.055f * w, cap = StrokeCap.Round)
    // Handles first, so the bowl covers their ends.
    drawPath(
        Path().apply {
            moveTo(0.22f * w, 0.17f * h)
            cubicTo(0.03f * w, 0.14f * h, 0.03f * w, 0.4f * h, 0.31f * w, 0.45f * h)
        },
        look.mid,
        style = handleStroke,
    )
    drawPath(
        Path().apply {
            moveTo(0.78f * w, 0.17f * h)
            cubicTo(0.97f * w, 0.14f * h, 0.97f * w, 0.4f * h, 0.69f * w, 0.45f * h)
        },
        look.deep,
        style = handleStroke,
    )
    // Stem, knot and base.
    drawPath(
        Path().apply {
            moveTo(0.455f * w, 0.54f * h)
            lineTo(0.545f * w, 0.54f * h)
            lineTo(0.53f * w, 0.71f * h)
            lineTo(0.47f * w, 0.71f * h)
            close()
        },
        sideLight,
    )
    drawOval(look.base, topLeft = Offset(0.41f * w, 0.6f * h), size = Size(0.18f * w, 0.055f * h))
    drawPath(
        Path().apply {
            moveTo(0.36f * w, 0.7f * h)
            lineTo(0.64f * w, 0.7f * h)
            lineTo(0.71f * w, 0.82f * h)
            lineTo(0.29f * w, 0.82f * h)
            close()
        },
        sideLight,
    )
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(look.mid, look.deepest), startY = 0.82f * h, endY = 0.96f * h),
        topLeft = Offset(0.23f * w, 0.82f * h),
        size = Size(0.54f * w, 0.14f * h),
        cornerRadius = CornerRadius(0.025f * w),
    )
    drawRoundRect(
        color = look.light.copy(alpha = 0.55f),
        topLeft = Offset(0.4f * w, 0.858f * h),
        size = Size(0.2f * w, 0.06f * h),
        cornerRadius = CornerRadius(0.01f * w),
    )
    // Bowl and rim.
    drawPath(
        Path().apply {
            moveTo(0.2f * w, 0.1f * h)
            lineTo(0.8f * w, 0.1f * h)
            cubicTo(0.8f * w, 0.38f * h, 0.68f * w, 0.54f * h, 0.5f * w, 0.56f * h)
            cubicTo(0.32f * w, 0.54f * h, 0.2f * w, 0.38f * h, 0.2f * w, 0.1f * h)
            close()
        },
        sideLight,
    )
    drawOval(
        brush = Brush.verticalGradient(listOf(look.deepest, look.deep), startY = 0.06f * h, endY = 0.14f * h),
        topLeft = Offset(0.2f * w, 0.06f * h),
        size = Size(0.6f * w, 0.08f * h),
    )
    drawOval(
        color = look.light,
        topLeft = Offset(0.2f * w, 0.06f * h),
        size = Size(0.6f * w, 0.08f * h),
        style = Stroke(width = 0.014f * w),
    )
    drawOval(look.light.copy(alpha = 0.6f), topLeft = Offset(0.27f * w, 0.17f * h), size = Size(0.05f * w, 0.22f * h))
    drawStar(Offset(0.5f * w, 0.29f * h), 0.085f * w, look.light, look.deep)
}

/** A five-pointed star of outer radius [r]. */
private fun DrawScope.drawStar(
    center: Offset,
    r: Float,
    fill: Color,
    edge: Color,
) {
    val inner = r * 0.45f
    val star =
        Path().apply {
            for (i in 0 until STAR_POINTS * 2) {
                val radius = if (i % 2 == 0) r else inner
                val a = -PI.toFloat() / 2f + i * PI.toFloat() / STAR_POINTS
                val p = Offset(center.x + cos(a) * radius, center.y + sin(a) * radius)
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
    drawPath(star, fill)
    drawPath(star, edge, style = Stroke(width = r * 0.12f))
}

private const val STAR_POINTS = 5

/** The diagonal light band at [p] (0..1) of its sweep, kept on the cup's pixels by [BlendMode.SrcAtop]. */
private fun DrawScope.drawSheen(
    p: Float,
    light: Color,
) {
    val band = size.width * 0.28f
    val x = -band + (size.width + 2f * band) * p
    drawRect(
        brush =
            Brush.linearGradient(
                colors = listOf(Color.Transparent, light.copy(alpha = 0.75f), Color.Transparent),
                start = Offset(x - band, 0f),
                end = Offset(x + band, size.height * 0.5f),
            ),
        topLeft = Offset.Zero,
        size = size,
        blendMode = BlendMode.SrcAtop,
    )
}
