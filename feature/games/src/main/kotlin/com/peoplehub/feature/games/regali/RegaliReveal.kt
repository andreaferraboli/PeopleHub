package com.peoplehub.feature.games.regali

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.StatusPill
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoColors
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.engine.RegaliRules
import com.peoplehub.feature.games.engine.RitualItem
import com.peoplehub.feature.games.play.RevealTurn
import com.peoplehub.feature.games.ui.CardBack
import com.peoplehub.feature.games.ui.FlipCard
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameHaptics
import com.peoplehub.feature.games.ui.GameLottie
import com.peoplehub.feature.games.ui.OutcomeCelebration
import com.peoplehub.feature.games.ui.shake
import kotlinx.coroutines.delay

/** Pause before the first tile turns, so the grid lands first. */
private const val GRID_ENTRANCE_MILLIS = 600L

/** Rhythm of the reveal: one tile every this many milliseconds. */
private const val STEP_MILLIS = 700L

/** Pause after the last tile before the gift opens. */
private const val GIFT_DELAY_MILLIS = 1_200L

/** Width / height of a tile of the reveal grid. */
private const val TILE_RATIO = 0.58f

/** Smallest tile width: three columns on a phone. */
private val TILE_MIN_WIDTH = 100.dp

/**
 * The reveal of "Swipe regali". The engine emits one reveal per card that was not skipped; this
 * content stays composed across them and shows every card in a grid, turning the tiles one after the
 * other ([FlipCard]) with both answers and the outcome, and calls [onNext] by itself every
 * [STEP_MILLIS] until the last card. Then the gift opens (Lottie) over the "safe gifts" (both said
 * yes), and "Continue" ends the game. With animations off every tile is turned at once and a
 * button opens the gift.
 *
 * @param cards every card of the game, aligned with the ritual items.
 */
@Composable
internal fun RegaliReveal(
    turn: RevealTurn<GiftCard>,
    cards: List<GiftCard>,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val next by rememberUpdatedState(onNext)
    val items = turn.ritual.items
    val playable = RegaliLogic.playable(items).filter { it < cards.size }
    val position = playable.indexOf(turn.index).coerceAtLeast(0)
    val isLast = position >= playable.lastIndex
    val revealedCount = position + 1

    var flipped by rememberSaveable { mutableIntStateOf(if (reduced) playable.size else 0) }
    var giftOpen by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(revealedCount, reduced) {
        if (reduced) {
            flipped = playable.size
            return@LaunchedEffect
        }
        if (flipped == 0) delay(GRID_ENTRANCE_MILLIS)
        if (revealedCount > flipped) {
            gridState.animateScrollToItem(revealedCount - 1)
            flipped = revealedCount
            if (items[turn.index].outcome == GameOutcome.MATCH) GameHaptics.light(haptic)
        }
        if (!isLast) {
            delay(STEP_MILLIS)
            next()
        }
    }

    // Once every tile is up (one by one, or all at once with "turn them all") the gift opens by itself;
    // with animations off it waits for the button.
    val allFlipped = flipped >= playable.size
    LaunchedEffect(allFlipped, reduced) {
        if (!reduced && allFlipped && !giftOpen) {
            delay(GIFT_DELAY_MILLIS)
            giftOpen = true
        }
    }

    // "Continue" walks the engine through the reveals still pending (all of them when the tiles were
    // turned at once or skipped): every call past the last one ends the game and is then a no-op.
    val finish = { repeat(playable.size + 1) { next() } }

    AnimatedContent(
        targetState = giftOpen,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(420)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow), initialScale = 0.9f)) togetherWith
                    fadeOut(tween(220))
            }
        },
        label = "regaliReveal",
        modifier = modifier.fillMaxSize(),
    ) { open ->
        if (open) {
            GiftStage(
                turn = turn,
                cards = cards,
                playable = playable,
                onContinue = finish,
            )
        } else {
            RevealGrid(
                turn = turn,
                cards = cards,
                playable = playable,
                flipped = flipped,
                gridState = gridState,
                reduced = reduced,
                onRevealAll = {
                    if (reduced) {
                        giftOpen = true
                    } else {
                        flipped = playable.size
                    }
                },
            )
        }
    }
}

/** The grid of tiles, turned up to [flipped], with the "turn them all" shortcut. */
@Composable
private fun RevealGrid(
    turn: RevealTurn<GiftCard>,
    cards: List<GiftCard>,
    playable: List<Int>,
    flipped: Int,
    gridState: LazyGridState,
    reduced: Boolean,
    onRevealAll: () -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs), modifier = Modifier.padding(top = spacing.m)) {
            CapsLabel(text = stringResource(R.string.games_regali_reveal_eyebrow), color = c.accentText)
            Text(
                text = stringResource(R.string.games_regali_reveal_title, turn.person.firstName),
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(TILE_MIN_WIDTH),
            state = gridState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = spacing.s),
            horizontalArrangement = Arrangement.spacedBy(spacing.s),
            verticalArrangement = Arrangement.spacedBy(spacing.s),
        ) {
            itemsIndexed(playable, key = { _, i -> i }) { n, i ->
                RevealTile(
                    card = cards[i],
                    item = turn.ritual.items[i],
                    flipped = n < flipped,
                    accent = turn.accent,
                    personName = turn.person.firstName,
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().padding(bottom = spacing.m),
            contentAlignment = Alignment.Center,
        ) {
            if (reduced) {
                VellutoButton(
                    text = stringResource(R.string.games_regali_open_gift),
                    onClick = onRevealAll,
                    icon = VellutoIcons.Gift,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (flipped < playable.size) {
                TextAction(label = stringResource(R.string.games_regali_reveal_all), onClick = onRevealAll)
            }
        }
    }
}

/**
 * One tile of the grid: the card back until [flipped], then the gift with the person's answer, your
 * guess and the outcome (coloured border and label). A miss shakes, a match pops, once, when the tile
 * turns (not again when it scrolls back into view).
 */
@Composable
private fun RevealTile(
    card: GiftCard,
    item: RitualItem,
    flipped: Boolean,
    accent: GameAccent,
    personName: String,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val outcome = item.outcome
    val turnedOnScreen = remember { !flipped }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(flipped) {
        if (flipped && turnedOnScreen && outcome == GameOutcome.MATCH && !reduced) {
            delay(TILE_POP_DELAY_MILLIS)
            pop.animateTo(TILE_POP_SCALE, spring(stiffness = Spring.StiffnessMedium))
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val shakeTrigger = if (flipped && turnedOnScreen && outcome == GameOutcome.MISS) 1 else 0
    val description =
        if (flipped) {
            stringResource(
                R.string.games_regali_tile_a11y,
                card.title,
                personName,
                answerWord(item.real),
                answerWord(item.guess),
                outcomeLabel(outcome),
            )
        } else {
            stringResource(R.string.games_regali_tile_hidden)
        }
    FlipCard(
        flipped = flipped,
        modifier =
            Modifier
                .aspectRatio(TILE_RATIO)
                .shake(shakeTrigger)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }.clearAndSetSemantics { contentDescription = description },
        front = { CardBack(accent = accent, modifier = Modifier.matchParentSize()) },
        back = {
            val tone = outcomeTone(outcome, c)
            Column(
                modifier =
                    Modifier
                        .matchParentSize()
                        .background(c.surface, VellutoShapes.CardSmall)
                        .border(2.dp, tone.first, VellutoShapes.CardSmall)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GiftEmoji(card = card, accent = accent, size = 34.dp, emojiSize = 24)
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                AnswerLine(name = personName, code = item.real)
                AnswerLine(name = stringResource(R.string.games_you_short), code = item.guess)
                StatusPill(label = outcomeLabel(outcome), content = tone.first, container = tone.second)
            }
        },
    )
}

private const val TILE_POP_DELAY_MILLIS = 350L
private const val TILE_POP_SCALE = 1.08f

/** "Name ... Yes" on a tile, the answer in its colour. */
@Composable
private fun AnswerLine(
    name: String,
    code: String?,
) {
    val c = PeopleHubTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = c.text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = answerWord(code),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = answerColor(code, c),
            maxLines = 1,
        )
    }
}

/**
 * The end of the reveal: the gift Lottie opening over the safe gifts (both said yes), with how many
 * cards you guessed, the match celebration once, and "Continue".
 */
@Composable
private fun GiftStage(
    turn: RevealTurn<GiftCard>,
    cards: List<GiftCard>,
    playable: List<Int>,
    onContinue: () -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    val items = turn.ritual.items
    val safe = RegaliLogic.safe(items).filter { it < cards.size }
    val matches = playable.count { items[it].outcome == GameOutcome.MATCH }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.gutter, vertical = spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.m),
        ) {
            GameLottie(res = R.raw.lottie_gift, modifier = Modifier.size(190.dp), restingProgress = 1f)
            CapsLabel(
                text = stringResource(R.string.games_regali_matches, matches, playable.size),
                color = c.accentText,
            )
            Text(
                text = stringResource(R.string.games_regali_safe_title),
                style = MaterialTheme.typography.displaySmall,
                color = c.text,
                textAlign = TextAlign.Center,
            )
            Text(
                text =
                    if (safe.isEmpty()) {
                        stringResource(R.string.games_regali_safe_none, turn.person.firstName)
                    } else {
                        stringResource(R.string.games_regali_safe_subtitle, turn.person.firstName)
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = c.text2,
                textAlign = TextAlign.Center,
            )
            safe.forEachIndexed { n, i ->
                SafeGiftRow(card = cards[i], accent = turn.accent, modifier = Modifier.riseIn(n + 2))
            }
            Spacer(Modifier.size(spacing.s))
            VellutoButton(
                text = stringResource(R.string.games_regali_continue),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (matches > 0) {
            OutcomeCelebration(outcome = GameOutcome.MATCH, key = "regali-gift", delayMillis = 300L, accent = turn.accent.fill)
        }
    }
}

/** One safe gift: emoji, title, category and a heart. */
@Composable
private fun SafeGiftRow(
    card: GiftCard,
    accent: GameAccent,
    modifier: Modifier = Modifier,
) {
    val spacing = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    GlassPanel(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(spacing.ml),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.m),
        ) {
            GiftEmoji(card = card, accent = accent, size = 52.dp, emojiSize = 28)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(text = card.title, style = MaterialTheme.typography.titleMedium, color = c.text)
                CategoryChip(label = card.category)
            }
            Icon(VellutoIcons.Heart, contentDescription = null, tint = c.ok, modifier = Modifier.size(22.dp))
        }
    }
}

/** The short word of an answer code ("Yes", "No", "Maybe"); a dash when missing. */
@Composable
private fun answerWord(code: String?): String =
    when (code) {
        RegaliRules.YES -> stringResource(R.string.games_regali_yes)
        RegaliRules.NO -> stringResource(R.string.games_regali_no)
        RegaliRules.MAYBE -> stringResource(R.string.games_regali_maybe)
        else -> stringResource(R.string.games_regali_none)
    }

private fun answerColor(
    code: String?,
    c: VellutoColors,
): Color =
    when (code) {
        RegaliRules.YES -> c.ok
        RegaliRules.NO -> c.err
        RegaliRules.MAYBE -> c.accentText
        else -> c.text2
    }

/** The short label of an outcome on a tile. */
@Composable
private fun outcomeLabel(outcome: GameOutcome?): String =
    when (outcome) {
        GameOutcome.MATCH -> stringResource(R.string.games_regali_outcome_match)
        GameOutcome.CLOSE -> stringResource(R.string.games_regali_outcome_close)
        GameOutcome.MISS, null -> stringResource(R.string.games_regali_outcome_miss)
    }

/** Border / label colour and pill fill of an outcome. */
private fun outcomeTone(
    outcome: GameOutcome?,
    c: VellutoColors,
): Pair<Color, Color> =
    when (outcome) {
        GameOutcome.MATCH -> c.ok to c.okSoft
        GameOutcome.CLOSE -> c.warn to c.warnSoft
        GameOutcome.MISS, null -> c.err to c.errSoft
    }
