package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import kotlin.math.PI
import kotlin.math.sin

private const val HINT_FADE_MILLIS = 320
private const val CASCADE_MILLIS = 1_500
private const val CHEVRONS = 3

/** Each chevron lights up this long after the one above it (share of the cycle)... */
private const val CHEVRON_STAGGER = 0.17f

/** ...and stays lit for this share of the cycle; the rest of the cycle is a pause. */
private const val CHEVRON_LIGHT_SHARE = 0.45f
private const val CHEVRON_DIM = 0.22f
private const val CHEVRON_DROP_DP = 3f

/** With animations removed the chevrons stand still, brighter towards the bottom. */
private val StaticChevrons = floatArrayOf(0.4f, 0.65f, 1f)

/**
 * How lit chevron [index] (0 = top) is at [cycle] (0..1) of the cascade: a smooth rise and fall,
 * each chevron a little after the one above, then a pause before the cascade starts again.
 */
internal fun chevronLight(
    cycle: Float,
    index: Int,
): Float {
    val local = (cycle - index * CHEVRON_STAGGER) / CHEVRON_LIGHT_SHARE
    return if (local in 0f..1f) sin(PI.toFloat() * local) else 0f
}

/**
 * The "swipe to continue" sign at the bottom of a screen that goes on below: three chevrons pointing
 * down that light up in cascade, in loop, over the line "Swipe to continue", on a scrim that fades the
 * content into the background. It fades out when [visible] turns false (e.g. as soon as [scrollState]
 * moves). A tap calls [onClick] (scroll to what is below); a drag starting on it scrolls [scrollState],
 * so swiping on the sign itself works too. With animations removed the chevrons stand still.
 */
@Composable
fun SwipeHint(
    visible: Boolean,
    scrollState: ScrollState,
    onClick: () -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val shown by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(HINT_FADE_MILLIS),
        label = "swipeHint",
    )
    if (shown <= 0f) return
    val scrim = remember(c.bg) { Brush.verticalGradient(listOf(Color.Transparent, c.bg)) }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = shown }
                .background(scrim)
                .padding(top = 32.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(PeopleHubTheme.radii.inner))
                    .scrollable(
                        state = scrollState,
                        orientation = Orientation.Vertical,
                        reverseDirection = true,
                        enabled = visible,
                    )
                    .clickable(enabled = visible, role = Role.Button, onClick = onClick)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CascadeChevrons(color = accent, reduced = reduced)
            Text(
                text = stringResource(R.string.games_swipe_to_continue),
                style = MaterialTheme.typography.labelLarge,
                color = c.text2,
            )
        }
    }
}

/** Three stacked chevrons lighting up top to bottom, in loop; still and graded when [reduced]. */
@Composable
private fun CascadeChevrons(
    color: Color,
    reduced: Boolean,
) {
    val cycle: State<Float>? =
        if (reduced) {
            null
        } else {
            rememberInfiniteTransition(label = "chevrons").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(CASCADE_MILLIS, easing = LinearEasing)),
                label = "cascade",
            )
        }
    Canvas(modifier = Modifier.size(width = 26.dp, height = 34.dp)) {
        val stroke = 2.5.dp.toPx()
        val halfWidth = 9.dp.toPx()
        val depth = 6.dp.toPx()
        val gap = 9.dp.toPx()
        val top = (size.height - (gap * (CHEVRONS - 1) + depth)) / 2f
        val t = cycle?.value
        for (i in 0 until CHEVRONS) {
            val light = if (t == null) StaticChevrons[i] else chevronLight(t, i)
            val alpha = if (t == null) light else CHEVRON_DIM + (1f - CHEVRON_DIM) * light
            val y = top + i * gap + if (t == null) 0f else light * CHEVRON_DROP_DP.dp.toPx()
            val tip = Offset(center.x, y + depth)
            val tint = color.copy(alpha = alpha)
            drawLine(tint, Offset(center.x - halfWidth, y), tip, strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(tint, Offset(center.x + halfWidth, y), tip, strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}
