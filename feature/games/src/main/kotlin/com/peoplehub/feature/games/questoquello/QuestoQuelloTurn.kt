package com.peoplehub.feature.games.questoquello

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.QuestoQuelloRules
import com.peoplehub.feature.games.play.AnswerTurn
import com.peoplehub.feature.games.ui.CountdownRing
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameArtwork
import com.peoplehub.feature.games.ui.GameHaptics
import com.peoplehub.feature.games.ui.categoryLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Smallest weight of a collapsed half (a layout weight must stay above zero). */
private const val MIN_WEIGHT = 0.0001f

/** Pause on the expanded choice before the next pair comes in. */
private const val PICK_HOLD_MILLIS = 140L

/** With animations off the choice is shown expanded for a moment, then the next pair. */
private const val PICK_HOLD_REDUCED_MILLIS = 350L

private val RingSize = 72.dp
private val RingPlate = 84.dp

/**
 * One player's rapid-fire turn: the pair split into two coloured halves (top `a`, bottom `b`) with
 * the optional timer on the seam. A tap expands the chosen half to the whole area with a spring
 * and a light haptic, then [onPick] records it; at zero the pair is skipped with [onSkip]. The
 * content stays composed across pairs (block order), so the hand-over to the next pair is animated
 * here, keyed on the pair index.
 */
@Composable
internal fun QuestoQuelloTurn(
    turn: AnswerTurn<QuestoQuelloPair>,
    seconds: Int,
    onPick: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    val reduced = PeopleHubTheme.motion.reduced
    val quickMillis = PeopleHubTheme.motion.quickMillis
    val (position, total) =
        when (turn.player) {
            Player.PERSON -> turn.index to turn.total
            Player.ANDREA -> {
                val pairs = QuestoQuelloSequence.playable(turn.ritual)
                QuestoQuelloSequence.positionOf(pairs, turn.index) to pairs.size
            }
        }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(start = spacing.gutter, end = spacing.gutter, bottom = spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.l),
    ) {
        TurnHeader(turn = turn, position = position, total = total)
        AnimatedContent(
            targetState = turn,
            contentKey = { it.index },
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    val enter =
                        fadeIn(tween(220, delayMillis = 60)) +
                            scaleIn(
                                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                                initialScale = 0.82f,
                            )
                    val exit = fadeOut(tween(quickMillis)) + scaleOut(animationSpec = tween(220), targetScale = 1.08f)
                    enter togetherWith exit
                }
            },
            label = "pair",
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) { shown ->
            PairSplit(
                pair = shown.card,
                accent = turn.accent,
                index = shown.index,
                active = shown.index == turn.index,
                seconds = seconds,
                onPick = onPick,
                onSkip = onSkip,
            )
        }
    }
}

/** "3 / 10", who is answering and the pair's category. */
@Composable
private fun TurnHeader(
    turn: AnswerTurn<QuestoQuelloPair>,
    position: Int,
    total: Int,
) {
    val c = PeopleHubTheme.colors
    val who =
        when (turn.player) {
            Player.PERSON -> stringResource(R.string.games_questo_quello_person_picks, turn.person.firstName)
            Player.ANDREA -> stringResource(R.string.games_questo_quello_guess_pick, turn.person.firstName)
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.m),
    ) {
        PersonAvatar(
            initials = turn.person.initials,
            photoPath = turn.person.photoPath,
            size = 40.dp,
            ringColor = if (turn.player == Player.PERSON) turn.accent.fill else null,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CapsLabel(text = categoryLabel(turn.card.category))
            Text(
                text = who,
                style = MaterialTheme.typography.titleMedium,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.games_questo_quello_counter, position + 1, total),
            style = PeopleHubTheme.type.kpiTile,
            color = c.text,
        )
    }
}

/**
 * The two halves of a pair and the ring on their seam. Each composition is one pair: the outgoing
 * one (while it animates away) is no longer [active] and ignores taps and its ring.
 */
@Composable
private fun PairSplit(
    pair: QuestoQuelloPair,
    accent: GameAccent,
    index: Int,
    active: Boolean,
    seconds: Int,
    onPick: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pick by rememberUpdatedState(onPick)
    val isCurrent by rememberUpdatedState(active)
    var chosen by remember { mutableStateOf<String?>(null) }
    // Share of the area taken by the top half (a): 0.5 at rest, 1 or 0 once a side is chosen.
    val split = remember { Animatable(0.5f) }
    var heightPx by remember { mutableIntStateOf(0) }
    val seamSize = if (seconds > 0) RingPlate else 44.dp
    val seamSizePx = with(LocalDensity.current) { seamSize.roundToPx() }
    val seamAlpha by animateFloatAsState(
        targetValue = if (chosen == null) 1f else 0f,
        animationSpec = tween(if (reduced) 0 else PeopleHubTheme.motion.quickMillis),
        label = "seamAlpha",
    )

    val choose: (String) -> Unit = { side ->
        if (chosen == null && isCurrent) {
            chosen = side
            GameHaptics.light(haptic)
            scope.launch {
                val target = if (side == QuestoQuelloRules.A) 1f else 0f
                if (reduced) {
                    split.snapTo(target)
                    delay(PICK_HOLD_REDUCED_MILLIS)
                } else {
                    split.animateTo(target, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
                    delay(PICK_HOLD_MILLIS)
                }
                if (isCurrent) pick(side)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f).onSizeChanged { heightPx = it.height }) {
            val share = split.value
            Column(modifier = Modifier.fillMaxSize()) {
                Half(
                    choice = pair.a,
                    container = accent.fill,
                    overlay = Color.Transparent,
                    content = accent.onFill,
                    emphasis = share,
                    enabled = chosen == null && active,
                    onClick = { choose(QuestoQuelloRules.A) },
                    modifier = Modifier.fillMaxWidth().weight(share.coerceAtLeast(MIN_WEIGHT)),
                )
                Spacer(Modifier.height(PeopleHubTheme.spacing.s))
                Half(
                    choice = pair.b,
                    container = c.surface2,
                    overlay = accent.soft,
                    content = c.text,
                    emphasis = 1f - share,
                    enabled = chosen == null && active,
                    onClick = { choose(QuestoQuelloRules.B) },
                    modifier = Modifier.fillMaxWidth().weight((1f - share).coerceAtLeast(MIN_WEIGHT)),
                )
            }
            if (heightPx > 0) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(0, (heightPx * split.value).roundToInt() - seamSizePx / 2) }
                            .graphicsLayer { alpha = seamAlpha }
                            .size(seamSize)
                            .background(c.bg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (seconds > 0) {
                        CountdownRing(
                            totalSeconds = seconds,
                            restartKey = index,
                            accent = accent.fill,
                            onFinished = { if (chosen == null && isCurrent) onSkip() },
                            running = chosen == null && active,
                            size = RingSize,
                        )
                    } else {
                        GameArtwork(R.drawable.games_fork, Modifier.matchParentSize().padding(3.dp).clip(CircleShape))
                    }
                }
            }
        }
        if (seconds == 0) {
            TextButton(
                enabled = chosen == null && active,
                onClick = { if (chosen == null && isCurrent) onSkip() },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(stringResource(R.string.games_skip))
            }
        }
    }
}

/** One coloured half of the pair, a 48dp+ tap target with its own label for TalkBack. */
@Composable
private fun Half(
    choice: QuestoQuelloChoice,
    container: Color,
    overlay: Color,
    content: Color,
    emphasis: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .clip(VellutoShapes.CardLarge)
                .background(container)
                .background(overlay)
                .clickable(
                    enabled = enabled,
                    onClickLabel = stringResource(R.string.games_questo_quello_pick, choice.label),
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        ChoiceFace(choice = choice, content = content, emphasis = emphasis, modifier = Modifier.padding(PeopleHubTheme.spacing.l))
    }
}
