package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.glassSurface
import com.peoplehub.core.ui.theme.PeopleHubTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val TrackHeight = 64.dp
private val KnobSize = 56.dp
private const val UNLOCK_THRESHOLD = 0.85f
private const val SHIMMER_MILLIS = 2_200

/**
 * The "slide to unlock" of the hand-off screens: a glass track with a [label] that shimmers, and an
 * accent knob dragged to the end. Released early it springs back; at the end it gives a strong
 * haptic and calls [onUnlocked] once. For accessibility the whole track is also a button.
 *
 * @param accent the knob colour; [onAccent] the arrow on it.
 */
@Composable
fun SlideToUnlock(
    label: String,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = PeopleHubTheme.colors.accent,
    onAccent: Color = PeopleHubTheme.colors.onAccent,
) {
    val c = PeopleHubTheme.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val offset = remember { Animatable(0f) }
    var unlocked by remember { mutableStateOf(false) }
    val reduced = PeopleHubTheme.motion.reduced
    val shimmer =
        if (reduced) {
            null
        } else {
            rememberInfiniteTransition(label = "shimmer").animateFloat(
                initialValue = -1f,
                targetValue = 2f,
                animationSpec = infiniteRepeatable(tween(SHIMMER_MILLIS, easing = LinearEasing)),
                label = "shimmerX",
            )
        }

    fun unlock() {
        if (unlocked) return
        unlocked = true
        GameHaptics.strong(haptic)
        onUnlocked()
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(TrackHeight)
                .glassSurface(c, CircleShape)
                .semantics {
                    role = Role.Button
                    contentDescription = label
                    onClick {
                        unlock()
                        true
                    }
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        val knobPx = with(density) { KnobSize.toPx() }
        val padPx = with(density) { 4.dp.toPx() }
        val maxPx = (constraints.maxWidth - knobPx - padPx * 2).coerceAtLeast(1f)
        val progress = (offset.value / maxPx).coerceIn(0f, 1f)

        // Accent trail behind the knob.
        Box(
            Modifier
                .fillMaxHeight()
                .padding(4.dp)
                .fillMaxWidth(((offset.value + knobPx) / (maxPx + knobPx)).coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.22f)),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = c.text2,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = KnobSize + 8.dp, end = 16.dp)
                    .graphicsLayer { alpha = 1f - progress }
                    .shimmer(shimmer, c.text),
        )
        Box(
            modifier =
                Modifier
                    .padding(4.dp)
                    .offset { IntOffset(offset.value.roundToInt(), 0) }
                    .size(KnobSize)
                    .clip(CircleShape)
                    .background(accent)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        enabled = !unlocked,
                        state =
                            rememberDraggableState { delta ->
                                scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, maxPx)) }
                            },
                        onDragStopped = {
                            if (offset.value >= maxPx * UNLOCK_THRESHOLD) {
                                offset.animateTo(maxPx, spring(stiffness = Spring.StiffnessMedium))
                                unlock()
                            } else {
                                offset.animateTo(
                                    0f,
                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                                )
                            }
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = VellutoIcons.ChevronRight,
                contentDescription = null,
                tint = onAccent,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/**
 * A light band of [highlight] sweeping across the text; [x] runs -1..2 and is read in the draw phase
 * only (null = no shimmer).
 */
private fun Modifier.shimmer(
    x: State<Float>?,
    highlight: Color,
): Modifier =
    if (x == null) {
        this
    } else {
        graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val w = size.width
                val p = x.value
                val brush =
                    Brush.linearGradient(
                        colors = listOf(Color.Transparent, highlight, Color.Transparent),
                        start = Offset(w * (p - SHIMMER_BAND), 0f),
                        end = Offset(w * (p + SHIMMER_BAND), size.height),
                    )
                drawRect(brush = brush, blendMode = BlendMode.SrcAtop)
            }
    }

private const val SHIMMER_BAND = 0.3f
