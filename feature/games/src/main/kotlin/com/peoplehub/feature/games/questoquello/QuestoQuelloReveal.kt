package com.peoplehub.feature.games.questoquello

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.StatusPill
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.engine.QuestoQuelloRules
import com.peoplehub.feature.games.play.RevealTurn
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameHaptics
import com.peoplehub.feature.games.ui.HeartsBloom
import com.peoplehub.feature.games.ui.OutcomeCelebration
import com.peoplehub.feature.games.ui.SegmentProgress
import com.peoplehub.feature.games.ui.categoryLabel
import com.peoplehub.feature.games.ui.outcomeStyle
import com.peoplehub.feature.games.ui.shake
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** When the person's marker pops in, after the pair has arrived. */
private const val PERSON_MARK_DELAY_MILLIS = 150L

/** When the "you" marker pops in, after the person's. */
private const val YOU_MARK_DELAY_MILLIS = 250L

/** When the outcome lands, after the "you" marker. */
private const val OUTCOME_DELAY_MILLIS = 200L

/** Total time until the outcome lands (the celebration waits for it). */
private const val LANDING_MILLIS = PERSON_MARK_DELAY_MILLIS + YOU_MARK_DELAY_MILLIS + OUTCOME_DELAY_MILLIS

/** Automatic advance: about 1.5 s to read the pair once the outcome has landed. */
private const val HOLD_MILLIS = LANDING_MILLIS + 1_400L

/** A full-screen celebration gets a little longer. */
private const val HOLD_BURST_MILLIS = LANDING_MILLIS + 2_200L

private const val SIDE_FILL_MILLIS = 450
private const val EMPHASIS_SHIFT = 0.08f
private val MarkerSize = 44.dp

/**
 * The rapid reveals, one pair after the other: the two halves with the person's avatar on the side
 * they chose and "Tu" on Andrea's guess, the outcome on the seam (a match bursts hearts, every few
 * matches in a row the full-screen celebration; a miss shakes), the reveals' segment bar, and an
 * automatic advance after about a second and a half; a tap anywhere advances at once. With
 * animations off there is no automatic advance, only the "Next" button.
 */
@Composable
internal fun QuestoQuelloReveal(
    turn: RevealTurn<QuestoQuelloPair>,
    timed: Boolean,
    onNext: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val reduced = PeopleHubTheme.motion.reduced
    val manualAdvance = reduced || !timed
    val pairs = QuestoQuelloSequence.playable(turn.ritual)
    val position = QuestoQuelloSequence.positionOf(pairs, turn.index)
    val celebration = QuestoQuelloSequence.celebrationOf(turn.ritual, turn.index)
    val next by rememberUpdatedState(onNext)
    var advanced by remember(turn.index) { mutableStateOf(false) }
    val advance: () -> Unit = {
        if (!advanced) {
            advanced = true
            next()
        }
    }
    LaunchedEffect(turn.index, manualAdvance) {
        if (manualAdvance) return@LaunchedEffect
        delay(if (celebration == Celebration.BURST) HOLD_BURST_MILLIS else HOLD_MILLIS)
        advance()
    }
    val nextLabel = stringResource(R.string.games_next)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .then(
                    if (manualAdvance) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = nextLabel,
                            onClick = advance,
                        )
                    },
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(start = spacing.gutter, end = spacing.gutter, bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.l),
        ) {
            SegmentProgress(total = pairs.size, current = position, accent = turn.accent.fill)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CapsLabel(text = categoryLabel(turn.card.category), modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.games_questo_quello_counter, position + 1, pairs.size),
                    style = PeopleHubTheme.type.kpiTile,
                    color = c.text,
                )
            }
            AnimatedContent(
                targetState = turn,
                contentKey = { it.index },
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        val enter =
                            fadeIn(tween(260)) +
                                slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it / 3 }
                        val exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { -it / 4 }
                        enter togetherWith exit
                    }
                },
                label = "reveal",
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { shown ->
                RevealPair(turn = shown, timed = timed)
            }
            if (manualAdvance) {
                VellutoButton(text = nextLabel, onClick = advance, modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    text = stringResource(R.string.games_questo_quello_tap_next),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.text2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        OutcomeCelebration(
            outcome = if (celebration == Celebration.BURST) GameOutcome.MATCH else null,
            key = turn.index,
            delayMillis = LANDING_MILLIS,
            accent = turn.accent.fill,
        )
    }
}

/**
 * One revealed pair: the person's side fills with the game colour, their avatar pops in, then "Tu"
 * on Andrea's guess, then the outcome on the seam with its effect (hearts or shake).
 */
@Composable
private fun RevealPair(
    turn: RevealTurn<QuestoQuelloPair>,
    timed: Boolean,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val easing = PeopleHubTheme.motion.easing
    val haptic = LocalHapticFeedback.current
    val item = turn.item
    val celebration = QuestoQuelloSequence.celebrationOf(turn.ritual, turn.index)
    val start = if (reduced) 1f else 0f
    val sideFill = remember { Animatable(start) }
    val personMark = remember { Animatable(start) }
    val youMark = remember { Animatable(start) }
    var landed by remember { mutableStateOf(reduced) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            launch { sideFill.animateTo(1f, tween(SIDE_FILL_MILLIS, easing = easing)) }
            delay(PERSON_MARK_DELAY_MILLIS)
            launch { personMark.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)) }
            delay(YOU_MARK_DELAY_MILLIS)
            launch { youMark.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)) }
            delay(OUTCOME_DELAY_MILLIS)
        }
        if (celebration == Celebration.HEARTS) GameHaptics.light(haptic)
        if (celebration == Celebration.SHAKE) shakeTrigger = 1
        landed = true
    }
    val personOnTop = item.real == QuestoQuelloRules.A
    Box(modifier = Modifier.fillMaxSize().shake(shakeTrigger)) {
        Column(modifier = Modifier.fillMaxSize()) {
            RevealHalf(
                choice = turn.card.a,
                picked = item.real == QuestoQuelloRules.A,
                guessed = item.guess == QuestoQuelloRules.A,
                person = turn.person,
                accent = turn.accent,
                fill = sideFill.value,
                personScale = personMark.value,
                youScale = youMark.value,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            Spacer(Modifier.height(PeopleHubTheme.spacing.s))
            RevealHalf(
                choice = turn.card.b,
                picked = item.real == QuestoQuelloRules.B,
                guessed = item.guess == QuestoQuelloRules.B,
                person = turn.person,
                accent = turn.accent,
                fill = sideFill.value,
                personScale = personMark.value,
                youScale = youMark.value,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
        if (landed && celebration == Celebration.HEARTS) {
            HeartsBloom(
                modifier = Modifier.align(if (personOnTop) Alignment.TopCenter else Alignment.BottomCenter).size(200.dp),
                accent = turn.accent.fill,
            )
        }
        if (landed) {
            val missingGuess =
                when {
                    item.guess != null -> null
                    timed -> R.string.games_questo_quello_timeout
                    else -> R.string.games_recap_no_guess
                }
            OutcomeBadge(
                outcome = item.outcome,
                missingGuess = missingGuess,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/**
 * One side of a revealed pair. The person's side ([picked]) fills from the neutral surface to the
 * game colour as [fill] goes to 1; the markers scale in with [personScale] and [youScale].
 */
@Composable
private fun RevealHalf(
    choice: QuestoQuelloChoice,
    picked: Boolean,
    guessed: Boolean,
    person: Person,
    accent: GameAccent,
    fill: Float,
    personScale: Float,
    youScale: Float,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val container = if (picked) lerp(c.surface2, accent.fill, fill) else c.surface2
    val content = if (picked && fill > 0.5f) accent.onFill else c.text
    val emphasis = if (picked) 0.5f + EMPHASIS_SHIFT * fill else 0.5f - EMPHASIS_SHIFT * fill
    val chosenBy = stringResource(R.string.games_questo_quello_chosen_by, person.firstName)
    val yourGuess = stringResource(R.string.games_guess_of_you)
    Box(
        modifier =
            modifier
                .clip(VellutoShapes.CardLarge)
                .background(container)
                .semantics(mergeDescendants = true) { },
        contentAlignment = Alignment.Center,
    ) {
        ChoiceFace(choice = choice, content = content, emphasis = emphasis, modifier = Modifier.padding(PeopleHubTheme.spacing.l))
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = PeopleHubTheme.spacing.m),
            horizontalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (picked) {
                Box(
                    modifier =
                        Modifier
                            .graphicsLayer {
                                scaleX = personScale
                                scaleY = personScale
                            }.clearAndSetSemantics { contentDescription = chosenBy },
                ) {
                    PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = MarkerSize, ringColor = c.text)
                }
            }
            if (guessed) {
                Box(
                    modifier =
                        Modifier
                            .graphicsLayer {
                                scaleX = youScale
                                scaleY = youScale
                            }.size(MarkerSize)
                            .background(c.bg, CircleShape)
                            .border(2.dp, accent.fill, CircleShape)
                            .clearAndSetSemantics { contentDescription = yourGuess },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = stringResource(R.string.games_you_short), style = MaterialTheme.typography.labelLarge, color = c.text)
                }
            }
        }
    }
}

/**
 * The outcome on the seam in the shared [outcomeStyle], popping in: a match, or a miss for anything
 * else (plus "Tempo scaduto" when no guess came in time).
 */
@Composable
private fun OutcomeBadge(
    outcome: GameOutcome?,
    @StringRes missingGuess: Int?,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val scale = remember { Animatable(if (reduced) 1f else 0.4f) }
    LaunchedEffect(Unit) {
        if (!reduced) scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
    }
    val match = outcome == GameOutcome.MATCH
    val tone = outcomeStyle(if (match) GameOutcome.MATCH else GameOutcome.MISS)
    val label =
        if (!match && missingGuess != null) {
            stringResource(tone.label) + " · " + stringResource(missingGuess)
        } else {
            stringResource(tone.label)
        }
    Box(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }.background(c.bg, CircleShape)
                .padding(PeopleHubTheme.spacing.xxs),
    ) {
        StatusPill(
            label = label,
            content = tone.content,
            container = tone.container,
            icon = tone.icon,
            border = c.line,
        )
    }
}
