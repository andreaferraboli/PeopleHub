package com.peoplehub.feature.games.trentasei

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.using
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.cardSurface
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.play.RevealTurn
import com.peoplehub.feature.games.ui.CardBack
import com.peoplehub.feature.games.ui.FlipCard
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.OutcomeCelebration
import com.peoplehub.feature.games.ui.outcomeStyle
import com.peoplehub.feature.games.ui.shake
import kotlinx.coroutines.delay

/** Answers up to this length sit side by side; longer ones are stacked. */
private const val SIDE_BY_SIDE_MAX = 60

/** The sealed card waits this long before turning, so the reveal is a moment of its own. */
private const val FLIP_DELAY_MILLIS = 650L

private const val VERDICT_FADE_MILLIS = 380

private val CARD_HEIGHT_SIDE_BY_SIDE = 240.dp
private val CARD_HEIGHT_STACKED = 380.dp

/** Space under the "Next" button for its accent glow (offset 14dp, blur 34dp). */
private val GLOW_ROOM = 40.dp

/**
 * The reveal of a question: the sealed card turns to show the person's answer and Andrea's guess,
 * then the person judges how close it was (Presa / Vicina / Per niente). The verdict plays the
 * shared celebration (a miss shakes the card) and "Avanti" moves on.
 */
@Composable
internal fun TrentaseiReveal(
    turn: RevealTurn<TrentaseiQuestion>,
    onJudge: (GameOutcome) -> Unit,
    onNext: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val reduced = PeopleHubTheme.motion.reduced
    val card = turn.card
    val item = turn.item
    val real = item.real.orEmpty()
    val guess = item.guess
    var flipped by remember(turn.index) { mutableStateOf(reduced) }
    LaunchedEffect(turn.index) {
        if (!flipped) {
            delay(FLIP_DELAY_MILLIS)
            flipped = true
        }
    }
    val sideBySide = real.length <= SIDE_BY_SIDE_MAX && (guess?.length ?: 0) <= SIDE_BY_SIDE_MAX
    val missTrigger = if (item.outcome == GameOutcome.MISS) 1 else 0

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    // The bottom room keeps the "Next" button's glow inside the scroll viewport.
                    .padding(start = spacing.xl, end = spacing.xl, top = spacing.m, bottom = GLOW_ROOM),
            verticalArrangement = Arrangement.spacedBy(spacing.l),
        ) {
            CapsLabel(text = stringResource(R.string.games_trentasei_question_number, card.number, TrentaseiRules.roman(card.set)))
            Text(
                text = TrentaseiRules.prompt(card, turn.person.gender),
                style = MaterialTheme.typography.titleLarge,
                color = c.text2,
            )
            FlipCard(
                flipped = flipped,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(if (sideBySide) CARD_HEIGHT_SIDE_BY_SIDE else CARD_HEIGHT_STACKED)
                        .shake(missTrigger),
                front = { SealedFace(accent = turn.accent) },
                back = {
                    AnswersFace(
                        personName = turn.person.firstName,
                        real = real,
                        guess = guess,
                        sideBySide = sideBySide,
                    )
                },
            )
            AnimatedContent(
                targetState = item.outcome,
                transitionSpec = {
                    val swap =
                        if (reduced) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (fadeIn(tween(VERDICT_FADE_MILLIS)) + scaleIn(tween(VERDICT_FADE_MILLIS), initialScale = 0.92f)) togetherWith
                                fadeOut(tween(VERDICT_FADE_MILLIS / 2))
                        }
                    // No clip: AnimatedContent clips to its bounds by default, which cut the "Next"
                    // button's glow to a hard rectangle.
                    swap using SizeTransform(clip = false)
                },
                label = "verdict",
            ) { outcome ->
                if (outcome == null) {
                    JudgePanel(personName = turn.person.firstName, enabled = flipped, onJudge = onJudge)
                } else {
                    VerdictPanel(outcome = outcome, onNext = onNext)
                }
            }
        }
        OutcomeCelebration(outcome = item.outcome, key = turn.index, accent = turn.accent.fill)
    }
}

/** The front of the reveal card: the game's card back with a lock in its seal. */
@Composable
private fun SealedFace(accent: GameAccent) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CardBack(accent = accent, modifier = Modifier.fillMaxSize())
        Icon(
            imageVector = VellutoIcons.Lock,
            contentDescription = null,
            tint = accent.onFill,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = stringResource(R.string.games_trentasei_sealed),
            style = MaterialTheme.typography.labelLarge,
            color = accent.onFill,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = PeopleHubTheme.spacing.xl),
        )
    }
}

/** The back of the reveal card: the person's answer and Andrea's guess, side by side or stacked. */
@Composable
private fun AnswersFace(
    personName: String,
    real: String,
    guess: String?,
    sideBySide: Boolean,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val realLabel = stringResource(R.string.games_answer_of, personName)
    val guessLabel = stringResource(R.string.games_guess_of_you)
    val realText = if (real == TrentaseiRules.SPOKEN) null else real
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .cardSurface(c, VellutoShapes.Card)
                .verticalScroll(rememberScrollState())
                .padding(spacing.xl),
    ) {
        if (sideBySide) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(spacing.l),
            ) {
                AnswerBlock(
                    label = realLabel,
                    text = realText,
                    placeholder = R.string.games_trentasei_spoken,
                    large = true,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(c.line),
                )
                AnswerBlock(
                    label = guessLabel,
                    text = guess,
                    placeholder = R.string.games_trentasei_no_guess,
                    large = true,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.l)) {
                AnswerBlock(label = realLabel, text = realText, placeholder = R.string.games_trentasei_spoken, large = false)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(c.line),
                )
                AnswerBlock(label = guessLabel, text = guess, placeholder = R.string.games_trentasei_no_guess, large = false)
            }
        }
    }
}

/** One answer with its caps label; [placeholder] in italics when there is no written [text]. */
@Composable
private fun AnswerBlock(
    label: String,
    text: String?,
    @StringRes placeholder: Int,
    large: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.s)) {
        CapsLabel(text = label)
        val style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge
        if (text.isNullOrBlank()) {
            Text(
                text = stringResource(placeholder),
                style = style.copy(fontStyle = FontStyle.Italic),
                color = c.text2,
            )
        } else {
            Text(text = text, style = style, color = c.text)
        }
    }
}

/** "Giulia, quanto ci ha preso?" and the three verdicts (48dp each), enabled once the card has turned. */
@Composable
private fun JudgePanel(
    personName: String,
    enabled: Boolean,
    onJudge: (GameOutcome) -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        Text(
            text = stringResource(R.string.games_trentasei_judge_title, personName),
            style = MaterialTheme.typography.headlineSmall,
            color = PeopleHubTheme.colors.text,
        )
        // Stacked, full width: "Per niente" would not fit a third of the row on a narrow phone.
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            VellutoButton(
                text = stringResource(R.string.games_trentasei_judge_match),
                onClick = { onJudge(GameOutcome.MATCH) },
                icon = VellutoIcons.Heart,
                style = VellutoButtonStyle.Soft,
                enabled = enabled,
                height = PeopleHubTheme.spacing.touchTarget,
                modifier = Modifier.fillMaxWidth(),
            )
            VellutoButton(
                text = stringResource(R.string.games_trentasei_judge_close),
                onClick = { onJudge(GameOutcome.CLOSE) },
                icon = VellutoIcons.Sparkles,
                style = VellutoButtonStyle.Neutral,
                enabled = enabled,
                height = PeopleHubTheme.spacing.touchTarget,
                modifier = Modifier.fillMaxWidth(),
            )
            VellutoButton(
                text = stringResource(R.string.games_trentasei_judge_miss),
                onClick = { onJudge(GameOutcome.MISS) },
                icon = VellutoIcons.X,
                style = VellutoButtonStyle.Ghost,
                enabled = enabled,
                height = PeopleHubTheme.spacing.touchTarget,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The verdict in serif, in its shared [outcomeStyle] colour, and "Avanti". */
@Composable
private fun VerdictPanel(
    outcome: GameOutcome,
    onNext: () -> Unit,
) {
    val tone = outcomeStyle(outcome)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.l),
    ) {
        Text(
            text = stringResource(tone.label),
            style = MaterialTheme.typography.displaySmall,
            color = tone.content,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        VellutoButton(
            text = stringResource(R.string.games_next),
            onClick = onNext,
            icon = VellutoIcons.ChevronRight,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
