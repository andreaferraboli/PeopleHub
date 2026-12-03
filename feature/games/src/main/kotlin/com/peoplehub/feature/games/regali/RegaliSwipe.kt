package com.peoplehub.feature.games.regali

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.components.SurfaceCard
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RegaliRules
import com.peoplehub.feature.games.play.AnswerTurn
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameHaptics
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/** Cards visible in the stack: the one on top and the two behind it. */
private const val STACK_DEPTH = 3

/** Scale lost by each card behind the top one (0.95, 0.9). */
private const val DEPTH_SCALE = 0.05f

/** Vertical step of each card behind the top one. */
private val DEPTH_OFFSET = 14.dp

/** Share of the stack width a card must travel sideways to answer when released. */
private const val THRESHOLD_X = 0.28f

/** Share of the stack height a card must travel upwards to answer "maybe" when released. */
private const val THRESHOLD_UP = 0.18f

/** A release faster than this answers even below the thresholds. */
private val FLING_VELOCITY = 900.dp

/** Rotation of the card at a full stack width of horizontal travel. */
private const val MAX_ROTATION_DEG = 18f

/** How far the card flies, in stack sizes, so it leaves the screen whatever its rotation. */
private const val FLY_DISTANCE = 1.5f
private const val FLY_MILLIS = 300

/** Share of a stack step the cards behind move up while the top card is dragged to its threshold. */
private const val LEAN_SHARE = 0.35f

/** Width / height of a gift card. */
private const val CARD_RATIO = 0.72f

/** Tilt of the yes / no stamps. */
private const val STAMP_TILT_DEG = 14f

/**
 * The drag state of the card on top of the stack. One instance per card: a new card on top gets a
 * fresh one, resting in the centre.
 */
@Stable
private class SwipeCardState {
    val offset: Animatable<Offset, AnimationVector2D> = Animatable(Offset.Zero, Offset.VectorConverter)

    /** The card is leaving the screen: no more drags or taps on it. */
    var flying by mutableStateOf(false)

    /** The answer a release would give now (for the haptic tick when it changes). */
    var armed: String? = null

    /** How far (in stack steps) the cards behind had already moved up when this card took off. */
    var carry: Float = 0f
}

/**
 * The swipe turn of "Swipe regali", for the person and then for Andrea: a Tinder-like stack of gift
 * cards. The top card follows the finger (rotating with the horizontal travel) and shows the "yes"
 * (right), "no" (left) or "maybe" (up) stamp as it leans; past the threshold, or with a fast fling,
 * it flies off and answers, otherwise it springs back. The two cards behind move up as it leaves.
 * Three round buttons under the stack give the same answers by touch.
 *
 * The content stays composed across the cards of a turn ([AnswerTurn.index] changes), which is what
 * lets the stack animate from one card to the next.
 */
@Composable
internal fun RegaliSwipeTurn(
    turn: AnswerTurn<GiftCard>,
    onAnswer: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val answer by rememberUpdatedState(onAnswer)

    val items = turn.ritual.items
    val upcoming = RegaliLogic.upcoming(items, turn.player, turn.index, STACK_DEPTH)
    val top = upcoming.firstOrNull() ?: turn.index
    val sequence = if (turn.player == Player.PERSON) items.indices.toList() else RegaliLogic.playable(items)
    val position = (sequence.indexOf(top) + 1).coerceAtLeast(1)

    val swipe = remember(top) { SwipeCardState() }
    var stackSize by remember { mutableStateOf(IntSize.Zero) }
    val thresholdX = stackSize.width * THRESHOLD_X
    val thresholdUp = stackSize.height * THRESHOLD_UP
    val flingPx = with(LocalDensity.current) { FLING_VELOCITY.toPx() }

    // New cards entering at the back fade in from one step further away, but not on the first frame.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { settled = true }

    // How far the cards behind move up while the top card is dragged (0 at rest, LEAN_SHARE at the threshold).
    fun leanOf(o: Offset): Float =
        if (thresholdX <= 0f || thresholdUp <= 0f) {
            0f
        } else {
            max(abs(o.x) / thresholdX, -o.y / thresholdUp).coerceIn(0f, 1f) * LEAN_SHARE
        }

    fun flyOut(
        state: SwipeCardState,
        code: String,
        velocity: Offset,
    ) {
        if (state.flying || stackSize == IntSize.Zero) return
        state.carry = leanOf(state.offset.value)
        state.flying = true
        scope.launch {
            val from = state.offset.value
            val w = stackSize.width * FLY_DISTANCE
            val h = stackSize.height * FLY_DISTANCE
            val target =
                when (code) {
                    RegaliRules.YES -> Offset(w, from.y + velocity.y * 0.1f)
                    RegaliRules.NO -> Offset(-w, from.y + velocity.y * 0.1f)
                    else -> Offset(from.x + velocity.x * 0.1f, -h)
                }
            if (reduced) {
                state.offset.snapTo(target)
            } else {
                state.offset.animateTo(target, tween(FLY_MILLIS, easing = FastOutLinearInEasing))
            }
            answer(code)
        }
    }

    fun release(
        state: SwipeCardState,
        velocity: Offset,
    ) {
        scope.launch {
            if (state.flying) return@launch
            val o = state.offset.value
            val code = RegaliLogic.decide(o.x, o.y, velocity.x, velocity.y, thresholdX, thresholdUp, flingPx)
            if (code != null) {
                flyOut(state, code, velocity)
            } else {
                state.armed = null
                if (reduced) {
                    state.offset.snapTo(Offset.Zero)
                } else {
                    state.offset.animateTo(
                        Offset.Zero,
                        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
                        initialVelocity = velocity,
                    )
                }
            }
        }
    }

    fun tap(code: String) {
        if (swipe.flying) return
        GameHaptics.light(haptic)
        flyOut(swipe, code, Offset.Zero)
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = spacing.gutter, vertical = spacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.l),
    ) {
        SwipeHeader(turn = turn, position = position, total = sequence.size)

        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { stackSize = it },
            contentAlignment = Alignment.TopCenter,
        ) {
            val stepPx = with(LocalDensity.current) { DEPTH_OFFSET.toPx() }
            // Drawn from the back: the top card last, so it sits above the others.
            upcoming.withIndex().reversed().forEach { (depth, cardIndex) ->
                key(cardIndex) {
                    val isTop = depth == 0
                    // The cards behind start moving up as soon as the top card takes off, and keep the
                    // same target when it is gone (their depth drops by one as the turn moves on).
                    val target = if (!isTop && swipe.flying) depth - 1 else depth
                    val depthAnim = remember { Animatable(if (settled) depth + 1f else depth.toFloat()) }
                    LaunchedEffect(target, reduced) {
                        if (reduced) {
                            depthAnim.snapTo(target.toFloat())
                        } else {
                            if (!isTop && swipe.flying) {
                                // Take over where the drag had already leaned them, without a jump back.
                                depthAnim.snapTo((depthAnim.value - swipe.carry).coerceAtLeast(target.toFloat()))
                            }
                            depthAnim.animateTo(target.toFloat(), spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                    val dragModifier =
                        if (isTop) {
                            Modifier.pointerInput(top, stackSize) {
                                val tracker = VelocityTracker()
                                detectDragGestures(
                                    onDragStart = { tracker.resetTracking() },
                                    onDragEnd = {
                                        val v = tracker.calculateVelocity()
                                        release(swipe, Offset(v.x, v.y))
                                    },
                                    onDragCancel = { release(swipe, Offset.Zero) },
                                    onDrag = { change, amount ->
                                        if (!swipe.flying) {
                                            change.consume()
                                            tracker.addPosition(change.uptimeMillis, change.position)
                                            scope.launch {
                                                val next = swipe.offset.value + amount
                                                swipe.offset.snapTo(next)
                                                val armed = RegaliLogic.byDistance(next.x, next.y, thresholdX, thresholdUp)
                                                if (armed != swipe.armed) {
                                                    if (armed != null) GameHaptics.light(haptic)
                                                    swipe.armed = armed
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        } else {
                            Modifier
                        }
                    GiftCardFace(
                        card = turn.cards[cardIndex],
                        accent = turn.accent,
                        description =
                            if (isTop) {
                                stringResource(R.string.games_regali_card_a11y, position, sequence.size, turn.cards[cardIndex].title)
                            } else {
                                null
                            },
                        stampAlpha =
                            if (isTop) {
                                { code -> RegaliLogic.stampAlpha(code, swipe.offset.value.x, swipe.offset.value.y, thresholdX, thresholdUp) }
                            } else {
                                null
                            },
                        modifier =
                            Modifier
                                .padding(bottom = DEPTH_OFFSET * (STACK_DEPTH - 1))
                                .aspectRatio(CARD_RATIO, matchHeightConstraintsFirst = true)
                                .then(dragModifier)
                                .graphicsLayer {
                                    val o = if (isTop) swipe.offset.value else Offset.Zero
                                    val lean = if (isTop || swipe.flying) 0f else leanOf(swipe.offset.value)
                                    val d = (depthAnim.value - lean).coerceAtLeast(0f)
                                    val scale = 1f - DEPTH_SCALE * d
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = o.x
                                    translationY = o.y + d * stepPx
                                    alpha = (STACK_DEPTH - d).coerceIn(0f, 1f)
                                    rotationZ = if (stackSize.width > 0) o.x / stackSize.width * MAX_ROTATION_DEG else 0f
                                    transformOrigin = TransformOrigin(0.5f, 0.85f)
                                },
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = spacing.s),
        ) {
            val enabled = !swipe.flying
            SwipeActionButton(
                icon = VellutoIcons.X,
                description = stringResource(R.string.games_regali_action_no),
                tint = c.err,
                size = 64.dp,
                enabled = enabled,
                onClick = { tap(RegaliRules.NO) },
            )
            SwipeActionButton(
                icon = VellutoIcons.CircleHelp,
                description = stringResource(R.string.games_regali_action_maybe),
                tint = c.accentText,
                size = 52.dp,
                enabled = enabled,
                onClick = { tap(RegaliRules.MAYBE) },
            )
            SwipeActionButton(
                icon = VellutoIcons.Heart,
                description = stringResource(R.string.games_regali_action_yes),
                tint = c.ok,
                size = 64.dp,
                enabled = enabled,
                onClick = { tap(RegaliRules.YES) },
            )
        }
    }
}

/** Who is swiping, the hint of the gestures and the card count. */
@Composable
private fun SwipeHeader(
    turn: AnswerTurn<GiftCard>,
    position: Int,
    total: Int,
) {
    val c = PeopleHubTheme.colors
    val name = turn.person.firstName
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.xxs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text =
                    if (turn.player == Player.PERSON) {
                        stringResource(R.string.games_regali_person_turn, name)
                    } else {
                        stringResource(R.string.games_regali_andrea_turn, name)
                    },
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.games_regali_count, position, total),
                style = MaterialTheme.typography.labelLarge,
                color = c.text2,
            )
        }
        Text(
            text = stringResource(R.string.games_regali_hint),
            style = MaterialTheme.typography.bodySmall,
            color = c.text2,
        )
    }
}

/**
 * A gift card: big emoji on a soft halo, the gift, its category. On the top card [stampAlpha] gives
 * the visibility of each stamp (read in the draw phase, so dragging never recomposes the card).
 */
@Composable
private fun GiftCardFace(
    card: GiftCard,
    accent: GameAccent,
    description: String?,
    stampAlpha: ((String) -> Float)?,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    SurfaceCard(
        modifier =
            modifier.clearAndSetSemantics {
                if (description != null) contentDescription = description
            },
        shape = VellutoShapes.Hero,
        shadow = VellutoElevation.Raised,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.l, Alignment.CenterVertically),
            ) {
                GiftEmoji(card = card, accent = accent, size = 150.dp, emojiSize = 76)
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                CategoryChip(label = card.category)
            }
            if (stampAlpha != null) {
                Stamp(
                    label = stringResource(R.string.games_regali_yes).uppercase(),
                    color = c.ok,
                    tilt = -STAMP_TILT_DEG,
                    visibility = { stampAlpha(RegaliRules.YES) },
                    modifier = Modifier.align(Alignment.TopStart),
                )
                Stamp(
                    label = stringResource(R.string.games_regali_no).uppercase(),
                    color = c.err,
                    tilt = STAMP_TILT_DEG,
                    visibility = { stampAlpha(RegaliRules.NO) },
                    modifier = Modifier.align(Alignment.TopEnd),
                )
                Stamp(
                    label = stringResource(R.string.games_regali_maybe).uppercase(),
                    color = c.accentText,
                    tilt = 0f,
                    visibility = { stampAlpha(RegaliRules.MAYBE) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/** The emoji of [card] on a soft halo of the game colour (the gift icon when the card has none). */
@Composable
internal fun GiftEmoji(
    card: GiftCard,
    accent: GameAccent,
    size: Dp,
    emojiSize: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(size)
                .background(Brush.radialGradient(listOf(accent.soft, Color.Transparent)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (card.emoji.isNotBlank()) {
            Text(text = card.emoji, fontSize = emojiSize.sp, textAlign = TextAlign.Center)
        } else {
            Icon(VellutoIcons.Gift, contentDescription = null, tint = accent.fill, modifier = Modifier.size(size / 2))
        }
    }
}

/** A rubber-stamp label ("SÌ", "NO", "FORSE") that fades in as the card leans its way. */
@Composable
private fun Stamp(
    label: String,
    color: Color,
    tilt: Float,
    visibility: () -> Float,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = color,
        modifier =
            modifier
                .padding(PeopleHubTheme.spacing.xl)
                .graphicsLayer {
                    alpha = visibility()
                    rotationZ = tilt
                }.border(3.dp, color, VellutoShapes.Tile)
                .padding(horizontal = PeopleHubTheme.spacing.m, vertical = PeopleHubTheme.spacing.xxs),
    )
}

/** A round answer button under the stack, ringed with the colour of its answer. */
@Composable
private fun SwipeActionButton(
    icon: ImageVector,
    description: String,
    tint: Color,
    size: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    Box(
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(c.surface)
                .border(2.dp, if (enabled) tint else c.line, CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(size * 0.42f))
    }
}
