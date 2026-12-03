package com.peoplehub.feature.games.piumeno

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.modifier.lightEdge
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.play.RevealTurn
import com.peoplehub.feature.games.ui.CardBack
import com.peoplehub.feature.games.ui.FlipCard
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.OutcomeCelebration
import com.peoplehub.feature.games.ui.shake
import kotlinx.coroutines.delay

/** Pause on the covered card before it turns by itself. */
private const val FLIP_DELAY_MILLIS = 650L

/** Time the flip spring needs to settle before the outcome plays. */
private const val FLIP_LAND_MILLIS = 900L
private const val MATCH_POP_SCALE = 1.06f

/** The answers on the back of the card, top to bottom. */
private val BackOrder = listOf(PiuMenoRules.MORE, PiuMenoRules.NEUTRAL, PiuMenoRules.LESS)

/**
 * The reveal of a Più/Meno card: the covered card turns by itself shortly after it appears (a tap
 * turns it at once), the back shows the person's answer and Andrea's side by side with the chosen
 * option lit, then the outcome lands: MATCH confetti, hearts and a pop of the card, CLOSE a
 * sparkle, MISS the sad face and a shake. "Avanti" moves on.
 */
@Composable
internal fun PiuMenoReveal(
    turn: RevealTurn<PiuMenoCard>,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = PeopleHubTheme.spacing
    val reduced = PeopleHubTheme.motion.reduced
    val outcome = turn.item.outcome
    var flipped by remember(turn.index) { mutableStateOf(reduced) }
    var landed by remember(turn.index) { mutableStateOf(reduced) }
    val pop = remember(turn.index) { Animatable(1f) }

    LaunchedEffect(turn.index) {
        if (!flipped) {
            delay(FLIP_DELAY_MILLIS)
            flipped = true
        }
    }
    LaunchedEffect(flipped) {
        if (flipped && !landed) {
            delay(FLIP_LAND_MILLIS)
            landed = true
        }
    }
    LaunchedEffect(landed) {
        if (landed && outcome == GameOutcome.MATCH && !reduced) {
            pop.animateTo(MATCH_POP_SCALE, spring(stiffness = Spring.StiffnessMedium))
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow))
        }
    }
    val showOutcome = landed && outcome != null
    val missTrigger = if (landed && outcome == GameOutcome.MISS) 1 else 0
    val flipLabel = stringResource(R.string.games_piu_meno_flip)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = s.gutter, vertical = s.m),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = showOutcome,
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        val bounce = spring<Float>(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)
                        (fadeIn(tween(250)) + scaleIn(bounce, initialScale = 0.5f)) togetherWith fadeOut(tween(150))
                    }
                },
                contentAlignment = Alignment.Center,
                label = "outcome",
                modifier = Modifier.fillMaxWidth().height(64.dp),
            ) { showing ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (showing && outcome != null) {
                        Text(
                            text = stringResource(outcomeLabel(outcome)),
                            style = MaterialTheme.typography.displaySmall,
                            color = outcomeColor(outcome),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    } else {
                        CapsLabel(text = turn.card.category, color = turn.accent.fill)
                    }
                }
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val emoji = turn.card.emoji
                FlipCard(
                    flipped = flipped,
                    modifier =
                        Modifier
                            .padding(vertical = s.l)
                            .aspectRatio(CARD_RATIO, matchHeightConstraintsFirst = true)
                            .shake(missTrigger)
                            .graphicsLayer {
                                scaleX = pop.value
                                scaleY = pop.value
                            }.clickable(enabled = !flipped, onClickLabel = flipLabel) { flipped = true },
                    front = {
                        CardBack(accent = turn.accent, modifier = Modifier.matchParentSize())
                        if (emoji.isNotBlank()) {
                            Text(text = emoji, style = emojiStyle(COVER_EMOJI_SIZE), modifier = Modifier.clearAndSetSemantics { })
                        }
                    },
                    back = {
                        RevealFace(turn = turn, revealed = flipped, modifier = Modifier.matchParentSize())
                    },
                )
            }
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                contentAlignment = Alignment.Center,
            ) {
                RevealNextButton(visible = landed, reduced = reduced, onNext = onNext)
            }
        }
        OutcomeCelebration(
            outcome = if (landed) outcome else null,
            key = turn.index,
            delayMillis = 0L,
            accent = turn.accent.fill,
        )
    }
}

/** The back of the card: the statement, then the person's answer and Andrea's side by side. */
@Composable
private fun RevealFace(
    turn: RevealTurn<PiuMenoCard>,
    revealed: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Column(
        modifier =
            modifier
                .clip(VellutoShapes.Hero)
                .background(Brush.verticalGradient(listOf(c.surfaceHi, c.surface)))
                .lightEdge(VellutoShapes.Hero, highlight = c.hi, border = c.line)
                .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (turn.card.emoji.isNotBlank()) {
            Text(text = turn.card.emoji, style = emojiStyle(BACK_EMOJI_SIZE), modifier = Modifier.clearAndSetSemantics { })
        }
        Text(
            text = PiuMenoRules.prompt(turn.card, turn.person.gender),
            style = MaterialTheme.typography.titleMedium,
            color = c.text,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnswerColumn(
                title = turn.person.firstName,
                chosen = turn.item.real,
                accent = turn.accent,
                revealed = revealed,
                modifier = Modifier.weight(1f),
            )
            AnswerColumn(
                title = stringResource(R.string.games_you_short),
                chosen = turn.item.guess,
                accent = turn.accent,
                revealed = revealed,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** One side of the reveal: a caps title and the three options, the [chosen] one lit and popping in. */
@Composable
private fun AnswerColumn(
    title: String,
    chosen: String?,
    accent: GameAccent,
    revealed: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val pop by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.6f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow),
        label = "chosenPop",
    )
    val chosenLabel = chosen?.let { stringResource(labelOf(it)) } ?: stringResource(R.string.games_piu_meno_no_answer)
    val description = stringResource(R.string.games_piu_meno_answer_a11y, title, chosenLabel)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CapsLabel(text = title, color = accent.fill)
        BackOrder.forEach { code ->
            val isChosen = code == chosen
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .graphicsLayer {
                            val scale = if (isChosen) pop else 1f
                            scaleX = scale
                            scaleY = scale
                        }.background(if (isChosen) accent.fill else c.glass, VellutoShapes.Pill)
                        .border(1.dp, if (isChosen) Color.Transparent else c.line, VellutoShapes.Pill),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(labelOf(code)),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isChosen) accent.onFill else c.text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The label of an outcome ("Preso in pieno!", "Ci sei vicino", "Mancato"). */
@StringRes
private fun outcomeLabel(outcome: GameOutcome): Int =
    when (outcome) {
        GameOutcome.MATCH -> R.string.games_outcome_match
        GameOutcome.CLOSE -> R.string.games_outcome_close
        GameOutcome.MISS -> R.string.games_outcome_miss
    }

@Composable
private fun outcomeColor(outcome: GameOutcome): Color {
    val c = PeopleHubTheme.colors
    return when (outcome) {
        GameOutcome.MATCH -> c.ok
        GameOutcome.CLOSE -> c.accentText
        GameOutcome.MISS -> c.err
    }
}

private const val COVER_EMOJI_SIZE = 28
private const val BACK_EMOJI_SIZE = 36

/**
 * The "next" button that rises in once the card has landed. Kept outside the column so
 * [AnimatedVisibility] resolves to the plain overload, not the `ColumnScope` one.
 */
@Composable
private fun RevealNextButton(visible: Boolean, reduced: Boolean, onNext: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) EnterTransition.None else fadeIn(tween(300)) + slideInVertically(tween(400)) { it / 2 },
    ) {
        VellutoButton(
            text = stringResource(R.string.games_next),
            onClick = onNext,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
