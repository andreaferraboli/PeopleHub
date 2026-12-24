package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import com.peoplehub.core.ui.components.illustrationBitmap
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoColors
import com.peoplehub.core.ui.theme.VellutoEasing
import kotlin.math.PI
import kotlin.math.sin

private val Center = Offset(80f, 80f)

/** Read the clock only in the draw phase. Static poses leave timing to HandOff and Shuffle. */
@Composable
internal fun GameMotion(
    illustration: GameIllustration,
    modifier: Modifier,
    animate: Boolean,
    onFinished: (() -> Unit)? = null,
) {
    val finished by rememberUpdatedState(onFinished)
    val progress: State<Float>? =
        when {
            !animate -> null
            illustration == GameIllustration.Flame ->
                rememberInfiniteTransition(label = "flame").animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(illustration.durationMillis, easing = LinearEasing)),
                    label = "ember",
                )
            else -> {
                val clock = remember(illustration) { Animatable(0f) }
                LaunchedEffect(clock) {
                    clock.animateTo(1f, tween(illustration.durationMillis, easing = LinearEasing))
                    finished?.invoke()
                }
                clock.asState()
            }
        }
    val colors = PeopleHubTheme.colors
    val styled =
        if (illustration == GameIllustration.Countdown) null else illustrationBitmap("motion_" + illustration.name.lowercase())
    val art = remember(colors, styled) { GameArt(colors, styled) }
    Canvas(modifier) {
        val unit = size.minDimension / 160f
        val t = progress?.value ?: 1f
        translate(center.x - 80f * unit, center.y - 80f * unit) {
            scale(unit, Offset.Zero) { with(art) { draw(illustration, t) } }
        }
    }
}

private fun Float.between(start: Float, end: Float): Float = ((this - start) / (end - start)).coerceIn(0f, 1f)

private fun Float.ease(start: Float, end: Float): Float = VellutoEasing.transform(between(start, end))

private fun wave(turns: Float): Float = sin(turns * (2 * PI).toFloat())

/** Paths and brushes use the same local coordinates at every density, including the small card icons. */
private class GameArt(private val c: VellutoColors, private val styled: ImageBitmap?) {
    private fun DrawScope.drawStyled() {
        styled?.let { drawImage(it, dstSize = IntSize(160, 160)) }
    }

    private val light = Brush.radialGradient(listOf(c.g3.copy(alpha = 0.38f), Color.Transparent), Center, 80f)
    private val foil = Brush.linearGradient(listOf(c.g3, c.g1, c.g2, c.g3, c.g5), Offset(41f, 36f), Offset(115f, 130f))
    private val velvet = Brush.linearGradient(listOf(c.surfaceHi, c.bg), Offset(50f, 20f), Offset(90f, 136f))
    private val bevel = Stroke(1.5f)
    private val bold = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val spark = starPath(4, 9f, 2.2f)

    fun DrawScope.draw(scene: GameIllustration, t: Float) {
        drawCircle(light, 80f, Center)
        when (scene) {
            GameIllustration.Countdown -> countdown(t)
            GameIllustration.Lock -> lock(t)
            GameIllustration.Flame -> flame(t)
            GameIllustration.Gift -> gift(t)
            GameIllustration.Miss -> miss(t)
        }
    }

    private fun DrawScope.glint(x: Float, y: Float, strength: Float) {
        translate(x, y) {
            rotate(40f * (strength - 1f), Offset.Zero) {
                scale(strength, Offset.Zero) { drawPath(spark, c.g1) }
            }
        }
    }

    private fun DrawScope.countdown(t: Float) {
        drawCircle(velvet, 64f, Center)
        drawCircle(foil, 64f, Center, style = bevel)
        repeat(12) {
            rotate(it * 30f, Center) {
                drawLine(c.g2, Offset(80f, 25f), Offset(80f, if (it % 3 == 0) 33f else 28f), 2f)
            }
        }
        rotate(t * 360f, Center) {
            drawArc(foil, -204f, 114f, false, Offset(12f, 12f), Size(136f, 136f), style = bold)
            glint(80f, 12f, 1f)
        }
        val step = (t * 3f).toInt().coerceAtMost(2)
        val tick = t * 3f - step
        val bounce = 0.7f + 0.4f * tick.ease(0f, 0.28f) - 0.1f * tick.ease(0.28f, 0.64f)
        scale(bounce, Center) { drawPath(digits[step], c.g1, style = bold) }
    }

    private fun DrawScope.lock(t: Float) {
        val close = t.ease(0.14f, 0.44f)
        val latch = t.ease(0.4f, 0.53f)
        val flash = latch - t.ease(0.54f, 1f)
        scale(0.89f + 0.11f * latch, Center) {
            drawCircle(c.g2, 64f, Center, alpha = 0.36f + flash * 0.46f, style = bevel)
        }
        translate(top = -11f + 14f * close - 3f * latch) {
            rotate(-24f * (1f - close), Offset(57f, 74f)) {
                drawPath(shackle, foil, style = bold)
            }
        }
        if (styled != null) {
            drawStyled()
        } else {
            drawRoundRect(foil, Offset(42f, 70f), Size(76f, 56f), CornerRadius(12f))
            drawRoundRect(c.g5, Offset(47f, 75f), Size(66f, 46f), CornerRadius(8f), style = bevel)
        }
        drawCircle(c.surface, 7f, Offset(80f, 93f))
        drawLine(c.surface, Offset(80f, 94f), Offset(80f, 107f), 6f, StrokeCap.Round)
        glint(122f, 60f, 0.35f + 0.5f * latch + 0.46f * flash)
    }

    private fun DrawScope.flame(t: Float) {
        val flicker = wave(t) + 0.32f * wave(t * 3f)
        val base = Offset(80f, 140f)
        rotate(flicker * 5f, base) {
            scale(1f - flicker * 0.05f, 1f + flicker * 0.09f, base) {
                if (styled != null) drawStyled() else drawPath(fire, foil)
                scale(1f, 1f + wave(t * 2f) * 0.16f, base) { drawPath(core, c.g1) }
            }
        }
        drawCircle(c.g2, 5f, Offset(124f + 5f * wave(t), 59f - t * 42f), alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f))
        glint(32f, 47f, 0.9f - 0.3f * flicker)
    }

    private fun DrawScope.gift(t: Float) {
        val lift = t.ease(0.11f, 0.46f)
        val settle = t.ease(0.46f, 0.78f)
        val glow = lift - 0.26f * t.ease(0.52f, 1f)
        drawCircle(light, 80f, Center, alpha = glow)
        if (styled != null) {
            drawStyled()
        } else {
            drawRoundRect(c.g5, Offset(42f, 81f), Size(76f, 50f), CornerRadius(8f))
            drawRoundRect(foil, Offset(42f, 81f), Size(76f, 50f), CornerRadius(8f), alpha = 0.46f)
            drawRect(foil, Offset(72f, 81f), Size(16f, 50f))
        }
        translate(top = 3f * t.ease(0f, 0.11f) - 40f * lift + 8f * settle) {
            rotate(-14f * lift + 5f * settle, Center) {
                drawPath(bow, foil, style = bold)
                drawRoundRect(foil, Offset(36f, 68f), Size(88f, 19f), CornerRadius(5f))
                drawRect(c.g1, Offset(72f, 68f), Size(16f, 19f))
            }
        }
        glint(62f, 92f - 27f * lift, glow)
        glint(105f, 97f - 34f * t.ease(0.24f, 0.8f), glow * 0.7f)
        glint(132f, 83f - 38f * t.ease(0.3f, 1f), glow)
    }

    private fun DrawScope.miss(t: Float) {
        val fall = t.ease(0f, 0.33f)
        val settle = t.ease(0.33f, 0.76f)
        val blink = t.between(0.47f, 0.54f) - t.between(0.54f, 0.64f)
        translate(top = -12f + 16f * fall - 4f * settle) {
            rotate(-9f + 14f * fall - 5f * settle, Center) {
                if (styled != null) {
                    drawStyled()
                } else {
                    drawCircle(velvet, 54f, Center)
                    drawCircle(foil, 54f, Center, style = bevel)
                    drawCircle(c.g4, 49f, Center, alpha = 0.54f, style = bevel)
                }
                scale(1f, 1f - 0.83f * blink, Offset(80f, 71f)) {
                    drawCircle(c.g2, 5f, Offset(61f, 71f))
                    drawCircle(c.g2, 5f, Offset(99f, 71f))
                }
                drawArc(foil, 209f, 122f, false, Offset(59f, 94f), Size(42f, 36f), style = bold)
                glint(118f, 42f, 1f - 0.45f * t.ease(0.68f, 1f))
            }
        }
    }
}

// Immutable after construction. Share the geometry across the lobby, cards and results.
private val shackle =
    Path().apply {
        moveTo(57f, 77f)
        lineTo(57f, 57f)
        cubicTo(57f, 26f, 103f, 26f, 103f, 57f)
        lineTo(103f, 77f)
    }

private val bow =
    Path().apply {
        moveTo(80f, 68f)
        cubicTo(26f, 67f, 62f, 23f, 80f, 68f)
        cubicTo(98f, 23f, 134f, 67f, 80f, 68f)
    }

private val fire =
    Path().apply {
        moveTo(80f, 143f)
        cubicTo(29f, 143f, 13f, 88f, 45f, 53f)
        cubicTo(45f, 64f, 48f, 70f, 55f, 77f)
        cubicTo(72f, 54f, 73f, 31f, 62f, 9f)
        cubicTo(96f, 29f, 98f, 50f, 105f, 69f)
        cubicTo(112f, 62f, 115f, 53f, 117f, 46f)
        cubicTo(152f, 95f, 126f, 143f, 80f, 143f)
        close()
    }

private val core =
    Path().apply {
        moveTo(80f, 141f)
        cubicTo(53f, 141f, 48f, 115f, 65f, 99f)
        lineTo(71f, 110f)
        cubicTo(79f, 101f, 86f, 88f, 84f, 73f)
        cubicTo(124f, 120f, 101f, 141f, 80f, 141f)
        close()
    }

private val digits =
    listOf(
        Path().apply {
            moveTo(64f, 62f)
            cubicTo(77f, 44f, 110f, 62f, 80f, 79f)
            cubicTo(113f, 82f, 87f, 120f, 63f, 99f)
        },
        Path().apply {
            moveTo(63f, 67f)
            cubicTo(66f, 47f, 102f, 48f, 96f, 70f)
            cubicTo(93f, 80f, 73f, 94f, 63f, 105f)
            lineTo(98f, 105f)
        },
        Path().apply {
            moveTo(66f, 68f)
            lineTo(81f, 55f)
            lineTo(81f, 105f)
            moveTo(67f, 105f)
            lineTo(95f, 105f)
        },
    )
