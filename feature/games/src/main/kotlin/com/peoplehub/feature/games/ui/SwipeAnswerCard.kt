package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/** The three ways an answer card can be swiped. Downwards is never an answer: the card springs back. */
internal enum class SwipeDirection {
    RIGHT,
    LEFT,
    UP,
}

/**
 * Where a card leans and how far.
 *
 * @property strength 0..1 of the way to the threshold of [direction]; 1 means a release here answers.
 */
internal data class SwipeLean(
    val direction: SwipeDirection,
    val strength: Float,
)

/** The answer code of each swipe direction: the only part a game decides about the gesture. */
@Immutable
internal data class SwipeAnswers(
    val right: String,
    val left: String,
    val up: String,
) {
    fun codeOf(direction: SwipeDirection): String =
        when (direction) {
            SwipeDirection.RIGHT -> right
            SwipeDirection.LEFT -> left
            SwipeDirection.UP -> up
        }

    /** The direction that answers [code], or `null` for a code this card does not give. */
    fun directionOf(code: String): SwipeDirection? =
        when (code) {
            right -> SwipeDirection.RIGHT
            left -> SwipeDirection.LEFT
            up -> SwipeDirection.UP
            else -> null
        }
}

/**
 * The pure geometry of the answer swipe, shared by every swiping game. Distances are in pixels from
 * the card's resting place, velocities in px/s; [leanAt] decides by the dominant axis (a tie counts
 * as sideways).
 */
internal object SwipeGeometry {
    /** Share of the threshold the card leans when an answer is picked by touch instead of a swipe. */
    const val NUDGE: Float = 0.28f

    /** The direction the card leans at ([dx], [dy]), or `null` when it does not lean anywhere. */
    fun leanAt(
        dx: Float,
        dy: Float,
        thresholdX: Float,
        thresholdUp: Float,
    ): SwipeLean? {
        val up = -dy
        val side = abs(dx)
        return when {
            thresholdX <= 0f || thresholdUp <= 0f -> null
            side == 0f && up <= 0f -> null
            side >= up -> SwipeLean(if (dx > 0f) SwipeDirection.RIGHT else SwipeDirection.LEFT, (side / thresholdX).coerceAtMost(1f))
            else -> SwipeLean(SwipeDirection.UP, (up / thresholdUp).coerceAtMost(1f))
        }
    }

    /** The answer a release at ([dx], [dy]) gives without speed (drives the preview and the haptic tick). */
    fun armedAt(
        dx: Float,
        dy: Float,
        thresholdX: Float,
        thresholdUp: Float,
    ): SwipeDirection? = leanAt(dx, dy, thresholdX, thresholdUp)?.takeIf { it.strength >= 1f }?.direction

    /**
     * The answer of a card released at ([dx], [dy]) with velocity ([vx], [vy]), or `null` to send it
     * back: past a threshold it answers by distance, below them a fling of at least [flingVelocity]
     * counts the same way.
     */
    fun decide(
        dx: Float,
        dy: Float,
        vx: Float,
        vy: Float,
        thresholdX: Float,
        thresholdUp: Float,
        flingVelocity: Float,
    ): SwipeDirection? = armedAt(dx, dy, thresholdX, thresholdUp) ?: flingOf(vx, vy, flingVelocity)

    /** How visible the stamp of [direction] is at ([dx], [dy]): 0 unless the card leans that way. */
    fun stampAlpha(
        direction: SwipeDirection,
        dx: Float,
        dy: Float,
        thresholdX: Float,
        thresholdUp: Float,
    ): Float = leanAt(dx, dy, thresholdX, thresholdUp)?.takeIf { it.direction == direction }?.strength ?: 0f

    /** [direction] as a unit vector (x, y in screen axes). */
    fun unitOf(direction: SwipeDirection): Pair<Float, Float> =
        when (direction) {
            SwipeDirection.RIGHT -> 1f to 0f
            SwipeDirection.LEFT -> -1f to 0f
            SwipeDirection.UP -> 0f to -1f
        }

    private fun flingOf(
        vx: Float,
        vy: Float,
        flingVelocity: Float,
    ): SwipeDirection? {
        val upward = vy < 0f && -vy > abs(vx)
        return when {
            flingVelocity <= 0f -> null
            upward && -vy >= flingVelocity -> SwipeDirection.UP
            !upward && vx >= flingVelocity -> SwipeDirection.RIGHT
            !upward && vx <= -flingVelocity -> SwipeDirection.LEFT
            else -> null
        }
    }
}

/** The label and colour of the rubber stamp that fades in as the card leans one way. */
@Immutable
internal data class SwipeStamp(
    val label: String,
    val color: Color,
)

/** The stamps of the three directions: [right] is drawn top left, [left] top right, [up] at the bottom. */
@Immutable
internal data class SwipeStamps(
    val right: SwipeStamp,
    val left: SwipeStamp,
    val up: SwipeStamp,
) {
    fun of(direction: SwipeDirection): SwipeStamp =
        when (direction) {
            SwipeDirection.RIGHT -> right
            SwipeDirection.LEFT -> left
            SwipeDirection.UP -> up
        }
}

/** How far the card travels sideways before a release answers. */
private val SwipeThreshold = 104.dp

/** How far the card travels upwards before a release answers. */
private val SwipeThresholdUp = 96.dp

/** A release faster than this answers even below the thresholds (the default of [SwipeAnswerCard]). */
internal val SwipeFlingVelocity = 900.dp

/** Rotation per threshold of horizontal travel, and its cap. */
private const val TILT_DEG = 9f
private const val MAX_TILT_DEG = 22f

/** A downward drag moves the card only this much: down is not an answer. */
private const val DOWN_RESISTANCE = 0.3f

/** How far the card flies away, in card sizes, so it leaves the screen whatever its rotation. */
private const val FLY_REACH = 1.6f
private const val FLY_MILLIS = 300

/** The card turns around a point near its bottom, like a card held in the hand. */
private const val PIVOT_Y = 0.85f
private const val STAMP_TILT_DEG = 14f
private const val UP_STAMP_TILT_DEG = -4f

/**
 * The drag state of one answer card. One instance per card (see [rememberSwipeAnswerState]): a new
 * card gets a fresh one, resting in the centre. [SwipeAnswerCard] feeds it the thresholds, the
 * haptics and the answer callback; the game reads [armed], [flying] and [leanStrength], and answers
 * by touch with [answer] or leans the card with [lean].
 */
@Stable
internal class SwipeAnswerState internal constructor(
    private val scope: CoroutineScope,
) {
    /** The card's travel from its resting place. */
    val offset: Animatable<Offset, AnimationVector2D> = Animatable(Offset.Zero, Offset.VectorConverter)

    private val exit = Animatable(0f)

    /** The card has answered and is leaving: no more drags, leans or answers. */
    var flying by mutableStateOf(false)
        private set

    /** The answer a release would give right now without speed, or `null`. */
    var armed by mutableStateOf<SwipeDirection?>(null)
        private set

    /** How far the card leaned ([leanStrength]) when it took off. */
    var takeoffLean: Float = 0f
        private set

    internal var thresholdX: Float = 0f
    internal var thresholdUp: Float = 0f
    internal var flingVelocity: Float = 0f
    internal var reduced: Boolean = false
    internal var size: IntSize = IntSize.Zero
    internal var haptic: HapticFeedback? = null
    internal var onAnswer: (SwipeDirection) -> Unit = {}
    private var rest: Offset = Offset.Zero

    /**
     * Where the finger has put the card during a drag, ahead of [offset] (whose snaps run on [scope]):
     * a release decides on this, not on a position one or two events old. `null` between drags.
     */
    private var dragTarget: Offset? = null

    /** 0..1 of the way out (fades the card while it flies). */
    val exitProgress: Float get() = exit.value

    /** 0..1 of the way to the threshold of the direction the card leans to. */
    fun leanStrength(): Float = strengthAt(offset.value)

    private fun strengthAt(o: Offset): Float = SwipeGeometry.leanAt(o.x, o.y, thresholdX, thresholdUp)?.strength ?: 0f

    /** How visible the stamp of [direction] is now (read it in the draw phase). */
    fun stampAlpha(direction: SwipeDirection): Float {
        val o = offset.value
        return SwipeGeometry.stampAlpha(direction, o.x, o.y, thresholdX, thresholdUp)
    }

    /** Leans the card a little towards [direction] (an answer picked by touch), or back to the centre. */
    fun lean(direction: SwipeDirection?) {
        rest =
            if (direction == null) {
                Offset.Zero
            } else {
                val (x, y) = SwipeGeometry.unitOf(direction)
                Offset(x * thresholdX * SwipeGeometry.NUDGE, y * thresholdUp * SwipeGeometry.NUDGE)
            }
        if (!flying) scope.launch { settle(Offset.Zero) }
    }

    /** Answers [direction]: the card flies off that way, then the answer is reported. Once only. */
    fun answer(direction: SwipeDirection) {
        if (flying) return
        takeoffLean = strengthAt(dragTarget ?: offset.value)
        flying = true
        haptic?.let(GameHaptics::light)
        val report = onAnswer
        scope.launch {
            if (!reduced && size != IntSize.Zero) {
                val (ux, uy) = SwipeGeometry.unitOf(direction)
                val from = offset.value
                val reach = max(size.width, size.height) * FLY_REACH
                val target = Offset(if (ux != 0f) ux * reach else from.x, if (uy != 0f) uy * reach else from.y)
                coroutineScope {
                    launch { offset.animateTo(target, tween(FLY_MILLIS, easing = FastOutLinearInEasing)) }
                    launch { exit.animateTo(1f, tween(FLY_MILLIS, easing = FastOutLinearInEasing)) }
                }
            }
            report(direction)
        }
    }

    internal fun dragBy(delta: Offset) {
        if (flying) return
        val o = dragTarget ?: offset.value
        val dy = if (o.y + delta.y > 0f) delta.y * DOWN_RESISTANCE else delta.y
        val next = Offset(o.x + delta.x, o.y + dy)
        dragTarget = next
        val now = SwipeGeometry.armedAt(next.x, next.y, thresholdX, thresholdUp)
        if (now != armed) {
            if (now != null) haptic?.let(GameHaptics::light)
            armed = now
        }
        scope.launch { offset.snapTo(next) }
    }

    internal fun release(velocity: Offset) {
        if (flying) return
        val o = dragTarget ?: offset.value
        val direction = SwipeGeometry.decide(o.x, o.y, velocity.x, velocity.y, thresholdX, thresholdUp, flingVelocity)
        if (direction != null) {
            answer(direction)
        } else {
            armed = null
            scope.launch { settle(velocity) }
        }
        dragTarget = null
    }

    /** Drops a drag cut short without an answer (the card was disabled): the card goes back to rest. */
    internal fun cancelDrag() {
        if (flying) return
        dragTarget = null
        armed = null
        scope.launch { settle(Offset.Zero) }
    }

    private suspend fun settle(velocity: Offset) {
        if (flying) return
        if (reduced) {
            offset.snapTo(rest)
        } else {
            offset.animateTo(rest, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), initialVelocity = velocity)
        }
    }
}

/** A [SwipeAnswerState] that lives as long as [keys] do (pass the card's identity). */
@Composable
internal fun rememberSwipeAnswerState(vararg keys: Any?): SwipeAnswerState {
    val scope = rememberCoroutineScope()
    return remember(*keys) { SwipeAnswerState(scope) }
}

/**
 * An answer card that follows the finger: right, left or up (mapped to answer codes by [answers]),
 * rotating with the horizontal travel and fading in the stamp of the direction it leans to, with a
 * light haptic when it crosses the threshold. Released past the threshold, or with a fling of at
 * least [flingVelocity] (`0.dp` turns flings off), it flies off and calls [onAnswer]; otherwise it
 * springs back. The touch area moves with the card, and the three answers are also accessibility
 * actions. Instant when the system removes animations.
 *
 * Put the card's look in [content]; transforms in [modifier] (a deal-in, a stack depth) apply to
 * the touch area too.
 */
@Composable
internal fun SwipeAnswerCard(
    state: SwipeAnswerState,
    answers: SwipeAnswers,
    stamps: SwipeStamps,
    onAnswer: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    flingVelocity: Dp = SwipeFlingVelocity,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val thresholdX = with(density) { SwipeThreshold.toPx() }
    val thresholdUp = with(density) { SwipeThresholdUp.toPx() }
    val flingPx = with(density) { flingVelocity.toPx() }
    val report by rememberUpdatedState(onAnswer)
    SideEffect {
        state.thresholdX = thresholdX
        state.thresholdUp = thresholdUp
        state.flingVelocity = flingPx
        state.reduced = reduced
        state.haptic = haptic
        state.onAnswer = { direction -> report(answers.codeOf(direction)) }
    }
    // Disabled mid-drag, the gesture stops without onDragCancel: put the card back and disarm it.
    LaunchedEffect(state, enabled) {
        if (!enabled) state.cancelDrag()
    }
    Box(
        modifier =
            modifier
                .onSizeChanged { state.size = it }
                // Translation before the gesture: the touch area travels with the card.
                .graphicsLayer {
                    translationX = state.offset.value.x
                    translationY = state.offset.value.y
                }.pointerInput(state, enabled) {
                    if (!enabled) return@pointerInput
                    val tracker = VelocityTracker()
                    var travel = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            tracker.resetTracking()
                            travel = Offset.Zero
                        },
                        onDragEnd = {
                            val v = tracker.calculateVelocity()
                            state.release(Offset(v.x, v.y))
                        },
                        onDragCancel = { state.release(Offset.Zero) },
                        onDrag = { change, amount ->
                            change.consume()
                            // The card moves under the finger, so its own coordinates stand still:
                            // the velocity is tracked on the accumulated travel instead.
                            travel += amount
                            tracker.addPosition(change.uptimeMillis, travel)
                            state.dragBy(amount)
                        },
                    )
                }
                // Rotation and fade after the gesture, so they never skew the drag deltas.
                .graphicsLayer {
                    rotationZ = (state.offset.value.x / thresholdX * TILT_DEG).coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)
                    alpha = 1f - state.exitProgress
                    transformOrigin = TransformOrigin(0.5f, PIVOT_Y)
                }.semantics(mergeDescendants = true) {
                    if (enabled) {
                        customActions =
                            SwipeDirection.entries.map { direction ->
                                CustomAccessibilityAction(stamps.of(direction).label) {
                                    state.answer(direction)
                                    true
                                }
                            }
                    }
                },
    ) {
        content()
        SwipeStampView(
            stamp = stamps.right,
            tilt = -STAMP_TILT_DEG,
            visibility = { state.stampAlpha(SwipeDirection.RIGHT) },
            modifier = Modifier.align(Alignment.TopStart),
        )
        SwipeStampView(
            stamp = stamps.left,
            tilt = STAMP_TILT_DEG,
            visibility = { state.stampAlpha(SwipeDirection.LEFT) },
            modifier = Modifier.align(Alignment.TopEnd),
        )
        SwipeStampView(
            stamp = stamps.up,
            tilt = UP_STAMP_TILT_DEG,
            visibility = { state.stampAlpha(SwipeDirection.UP) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * A rubber-stamp label that fades in as the card leans its way; [visibility] is read in the draw
 * phase only. Decorative: the answers are reachable through the card's accessibility actions.
 */
@Composable
private fun SwipeStampView(
    stamp: SwipeStamp,
    tilt: Float,
    visibility: () -> Float,
    modifier: Modifier = Modifier,
) {
    val spacing = PeopleHubTheme.spacing
    Text(
        text = stamp.label.uppercase(),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
        color = stamp.color,
        maxLines = 1,
        modifier =
            modifier
                .clearAndSetSemantics { }
                .padding(spacing.xl)
                .graphicsLayer {
                    alpha = visibility()
                    rotationZ = tilt
                }.border(3.dp, stamp.color, VellutoShapes.Tile)
                .padding(horizontal = spacing.m, vertical = spacing.xxs),
    )
}
