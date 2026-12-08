package com.peoplehub.feature.games.trentasei

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.GoldDivider
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.modifier.radialGlow
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.play.AnswerTurn
import com.peoplehub.feature.games.ui.CountdownRing
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameHaptics
import com.peoplehub.feature.games.ui.HeartsBloom

/** Seconds of an activity whose card has no timer of its own. */
private const val DEFAULT_ACTIVITY_SECONDS = 60

/** The slow chapter entrance: each line rises and fades in over this time, one after the other. */
private const val CHAPTER_RISE_MILLIS = 1_400
private const val CHAPTER_STAGGER_MILLIS = 450
private const val CHAPTER_RISE_OFFSET_DP = 28f

/** Cross-fade from the chapter page to its first question. */
private const val CHAPTER_FADE_MILLIS = 700

private val RING_SIZE = 180.dp
private val RING_STROKE = 10.dp
private val RING_HALO = 260.dp

/**
 * A turn of the 36 questions. On the person's turn the first question of a set is preceded by its
 * chapter page; then a free-text question (the person answers, Andrea guesses) or a timed activity
 * done together.
 */
@Composable
internal fun TrentaseiAnswer(
    turn: AnswerTurn<TrentaseiQuestion>,
    onAnswer: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val motion = PeopleHubTheme.motion
    val chapter = turn.player == Player.PERSON && TrentaseiPlan.isChapterStart(turn.cards, turn.index)
    var introDone by rememberSaveable(turn.index, turn.player) { mutableStateOf(!chapter) }
    AnimatedContent(
        targetState = introDone,
        transitionSpec = {
            if (motion.reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(CHAPTER_FADE_MILLIS, delayMillis = CHAPTER_FADE_MILLIS / 2, easing = motion.easing)) togetherWith
                    fadeOut(tween(CHAPTER_FADE_MILLIS, easing = motion.easing))
            }
        },
        label = "chapter",
        modifier = Modifier.fillMaxSize(),
    ) { done ->
        when {
            !done -> ChapterIntro(set = turn.card.set, accent = turn.accent, onBegin = { introDone = true })
            turn.card.isActivity -> ActivityTurn(turn = turn, onAnswer = onAnswer, onSkip = onSkip)
            else -> QuestionTurn(turn = turn, onAnswer = onAnswer, onSkip = onSkip)
        }
    }
}

/** "Capitolo II": the chapter numeral, its title and line, rising in slowly, then "Cominciamo". */
@Composable
private fun ChapterIntro(
    set: Int,
    accent: GameAccent,
    onBegin: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val roman = TrentaseiRules.roman(set)
    val bonus = set == TrentaseiPlan.BONUS_SET
    Box(
        modifier = Modifier.fillMaxSize().radialGlow(accent.soft),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // The bottom room keeps the start button's glow inside the scroll viewport.
                    .padding(start = spacing.xxl, end = spacing.xxl, top = spacing.xl, bottom = VellutoElevation.GlowRoom),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xl),
        ) {
            SlowRise(step = 0) {
                CapsLabel(text = stringResource(R.string.games_name_trentasei), color = c.text2)
            }
            SlowRise(step = 1) {
                DisplayTitle(
                    text =
                        if (bonus) {
                            stringResource(R.string.games_trentasei_bonus)
                        } else {
                            stringResource(R.string.games_trentasei_chapter, roman)
                        },
                    accent = roman.takeUnless { bonus },
                    style = MaterialTheme.typography.displayMedium.copy(textAlign = TextAlign.Center),
                )
            }
            SlowRise(step = 2) {
                GoldDivider(diamond = true, modifier = Modifier.padding(horizontal = spacing.xxl))
            }
            SlowRise(step = 3) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.s)) {
                    if (!bonus) {
                        Text(
                            text = stringResource(chapterTitle(set)),
                            style = MaterialTheme.typography.headlineMedium,
                            color = c.text,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = stringResource(chapterDescription(set)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            SlowRise(step = 4) {
                VellutoButton(
                    text = stringResource(R.string.games_trentasei_chapter_begin),
                    onClick = onBegin,
                    breathing = true,
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.m),
                )
            }
        }
    }
}

@StringRes
private fun chapterTitle(set: Int): Int =
    when (set) {
        1 -> R.string.games_trentasei_chapter_1_title
        2 -> R.string.games_trentasei_chapter_2_title
        else -> R.string.games_trentasei_chapter_3_title
    }

@StringRes
private fun chapterDescription(set: Int): Int =
    when (set) {
        1 -> R.string.games_trentasei_chapter_1_desc
        2 -> R.string.games_trentasei_chapter_2_desc
        TrentaseiPlan.BONUS_SET -> R.string.games_trentasei_bonus_hint
        else -> R.string.games_trentasei_chapter_3_desc
    }

/** A line of the chapter page that rises and fades in slowly, [step] lines after the first. */
@Composable
private fun SlowRise(
    step: Int,
    content: @Composable () -> Unit,
) {
    val motion = PeopleHubTheme.motion
    val progress = remember { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduced) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(CHAPTER_RISE_MILLIS, delayMillis = step * CHAPTER_STAGGER_MILLIS, easing = motion.easing),
            )
        }
    }
    Box(
        modifier =
            Modifier.graphicsLayer {
                alpha = progress.value
                translationY = (1f - progress.value) * CHAPTER_RISE_OFFSET_DP * density
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * The scrolling column of a turn, kept above the soft keyboard (the frame's Scaffold already pads
 * the navigation bar, so only the part of the keyboard above it is added).
 */
@Composable
private fun TurnColumn(
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))
                .verticalScroll(rememberScrollState())
                // The bottom room keeps the primary button's glow inside the scroll viewport.
                .padding(start = spacing.xl, end = spacing.xl, top = spacing.m, bottom = VellutoElevation.GlowRoom),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(spacing.l),
        content = content,
    )
}

/**
 * A free-text question. The person writes the answer (or says it out loud) and seals it; on Andrea's
 * turn the same question asks for his guess.
 */
@Composable
private fun QuestionTurn(
    turn: AnswerTurn<TrentaseiQuestion>,
    onAnswer: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val card = turn.card
    val isPerson = turn.player == Player.PERSON
    var text by rememberSaveable(turn.index, turn.player) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val submit: (String) -> Unit = { value ->
        focus.clearFocus()
        keyboard?.hide()
        onAnswer(value)
    }
    TurnColumn {
        CapsLabel(
            text = questionLabel(card),
            modifier = Modifier.riseIn(0),
        )
        Text(
            text = TrentaseiRules.prompt(card, turn.person.gender),
            style = MaterialTheme.typography.headlineLarge,
            color = c.text,
            modifier = Modifier.riseIn(1),
        )
        Text(
            text =
                if (isPerson) {
                    stringResource(R.string.games_trentasei_answer_hint)
                } else {
                    stringResource(R.string.games_trentasei_guess_title, turn.person.firstName)
                },
            style = if (isPerson) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            color = if (isPerson) c.text2 else c.accentText,
            modifier = Modifier.riseIn(2),
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().riseIn(3),
            label = {
                Text(stringResource(if (isPerson) R.string.games_trentasei_answer_label else R.string.games_guess_of_you))
            },
            minLines = 4,
            maxLines = 10,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (isPerson) {
            TextAction(
                label = stringResource(R.string.games_trentasei_said_aloud),
                onClick = { submit(TrentaseiRules.SPOKEN) },
                leading = { Icon(VellutoIcons.Sparkle, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VellutoButton(
                text = stringResource(R.string.games_skip),
                onClick = {
                    focus.clearFocus()
                    onSkip()
                },
                style = VellutoButtonStyle.Ghost,
                modifier = Modifier.weight(1f),
            )
            VellutoButton(
                text = stringResource(R.string.games_trentasei_seal),
                onClick = { submit(text.trim()) },
                enabled = text.isNotBlank(),
                icon = VellutoIcons.Lock,
                modifier = Modifier.weight(SEAL_WEIGHT),
            )
        }
    }
}

private const val SEAL_WEIGHT = 1.6f

/**
 * An activity done together: no hand-off and no guess. A big countdown started with a tap, an
 * optional note and "Fatto" (always available, also before the time is up).
 */
@Composable
private fun ActivityTurn(
    turn: AnswerTurn<TrentaseiQuestion>,
    onAnswer: (String) -> Unit,
    onSkip: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val card = turn.card
    val haptic = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var started by rememberSaveable(turn.index) { mutableStateOf(false) }
    var timeUp by rememberSaveable(turn.index) { mutableStateOf(false) }
    var note by rememberSaveable(turn.index) { mutableStateOf("") }
    TurnColumn(horizontalAlignment = Alignment.CenterHorizontally) {
        CapsLabel(text = stringResource(R.string.games_trentasei_activity_label, card.number), modifier = Modifier.riseIn(0))
        Text(
            text = TrentaseiRules.prompt(card, turn.person.gender),
            style = MaterialTheme.typography.headlineMedium,
            color = c.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.riseIn(1),
        )
        Box(modifier = Modifier.size(RING_HALO).riseIn(2), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().radialGlow(turn.accent.soft))
            CountdownRing(
                totalSeconds = card.timerSeconds ?: DEFAULT_ACTIVITY_SECONDS,
                restartKey = turn.index,
                accent = turn.accent.fill,
                onFinished = {
                    timeUp = true
                    GameHaptics.strong(haptic)
                },
                running = started,
                size = RING_SIZE,
                stroke = RING_STROKE,
            )
            if (timeUp) {
                HeartsBloom(modifier = Modifier.matchParentSize(), accent = turn.accent.fill)
            }
        }
        when {
            !started -> {
                Text(
                    text = stringResource(R.string.games_trentasei_timer_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text2,
                    textAlign = TextAlign.Center,
                )
                VellutoButton(
                    text = stringResource(R.string.games_trentasei_start),
                    onClick = { started = true },
                    style = VellutoButtonStyle.Soft,
                    icon = VellutoIcons.Clock,
                )
            }
            timeUp ->
                Text(
                    text = stringResource(R.string.games_trentasei_time_up),
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.accentText,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            else ->
                Text(
                    text = stringResource(R.string.games_trentasei_timer_running),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text2,
                    textAlign = TextAlign.Center,
                )
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.games_trentasei_note_label)) },
            minLines = 2,
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        VellutoButton(
            text = stringResource(R.string.games_trentasei_done),
            onClick = {
                focus.clearFocus()
                keyboard?.hide()
                onAnswer(note.trim())
            },
            icon = VellutoIcons.Check,
            modifier = Modifier.fillMaxWidth(),
        )
        TextAction(
            label = stringResource(R.string.games_skip),
            onClick = {
                focus.clearFocus()
                onSkip()
            },
            color = c.text2,
        )
    }
}
