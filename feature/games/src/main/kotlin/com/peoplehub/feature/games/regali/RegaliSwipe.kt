package com.peoplehub.feature.games.regali

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.peoplehub.feature.games.ui.SwipeAnswerCard
import com.peoplehub.feature.games.ui.SwipeStamp
import com.peoplehub.feature.games.ui.SwipeStamps
import com.peoplehub.feature.games.ui.categoryLabel
import com.peoplehub.feature.games.ui.rememberSwipeAnswerState

/** Cards visible in the stack: the one on top and the two behind it. */
private const val STACK_DEPTH = 3

/** Scale lost by each card behind the top one (0.95, 0.9). */
private const val DEPTH_SCALE = 0.05f

/** Vertical step of each card behind the top one. */
private val DEPTH_OFFSET = 14.dp

/** Share of a stack step the cards behind move up while the top card is dragged to its threshold. */
private const val LEAN_SHARE = 0.35f

/** Width / height of a gift card. */
private const val CARD_RATIO = 0.72f

/**
 * The swipe turn of "Swipe regali", for the person and then for Andrea: a Tinder-like stack of gift
 * cards. The top card is the shared [SwipeAnswerCard]: "yes" right, "no" left, "maybe" up, flying
 * off past the threshold or with a fling, springing back otherwise. The two cards behind move up as
 * it leans and leaves. Three round buttons under the stack give the same answers by touch.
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

    val items = turn.ritual.items
    val upcoming = RegaliLogic.upcoming(items, turn.player, turn.index, STACK_DEPTH)
    val top = upcoming.firstOrNull() ?: turn.index
    val sequence = if (turn.player == Player.PERSON) items.indices.toList() else RegaliLogic.playable(items)
    val position = (sequence.indexOf(top) + 1).coerceAtLeast(1)

    // One drag state per card on top: the next card starts at rest in the centre.
    val swipe = rememberSwipeAnswerState(top)
    val stamps =
        SwipeStamps(
            right = SwipeStamp(stringResource(R.string.games_regali_yes), c.ok),
            left = SwipeStamp(stringResource(R.string.games_regali_no), c.err),
            up = SwipeStamp(stringResource(R.string.games_regali_maybe), c.accentText),
        )

    // New cards entering at the back fade in from one step further away, but not on the first frame.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { settled = true }

    fun tap(code: String) {
        RegaliLogic.answers.directionOf(code)?.let(swipe::answer)
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = spacing.gutter, vertical = spacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.l),
    ) {
        SwipeHeader(turn = turn, position = position, total = sequence.size)

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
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
                                val carried = swipe.takeoffLean * LEAN_SHARE
                                depthAnim.snapTo((depthAnim.value - carried).coerceAtLeast(target.toFloat()))
                            }
                            depthAnim.animateTo(target.toFloat(), spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                    val card = turn.cards[cardIndex]
                    val stacked =
                        Modifier
                            .padding(bottom = DEPTH_OFFSET * (STACK_DEPTH - 1))
                            .aspectRatio(CARD_RATIO, matchHeightConstraintsFirst = true)
                            .graphicsLayer {
                                val lean = if (isTop || swipe.flying) 0f else swipe.leanStrength() * LEAN_SHARE
                                val d = (depthAnim.value - lean).coerceAtLeast(0f)
                                val scale = 1f - DEPTH_SCALE * d
                                scaleX = scale
                                scaleY = scale
                                translationY = d * stepPx
                                alpha = (STACK_DEPTH - d).coerceIn(0f, 1f)
                            }
                    if (isTop) {
                        SwipeAnswerCard(
                            state = swipe,
                            answers = RegaliLogic.answers,
                            stamps = stamps,
                            onAnswer = onAnswer,
                            modifier = stacked,
                        ) {
                            GiftCardFace(
                                card = card,
                                accent = turn.accent,
                                description = stringResource(R.string.games_regali_card_a11y, position, sequence.size, card.title),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        GiftCardFace(card = card, accent = turn.accent, description = null, modifier = stacked)
                    }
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

/** A gift card: big emoji on a soft halo, the gift, its category. */
@Composable
private fun GiftCardFace(
    card: GiftCard,
    accent: GameAccent,
    description: String?,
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
            CategoryChip(label = categoryLabel(card.category))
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
