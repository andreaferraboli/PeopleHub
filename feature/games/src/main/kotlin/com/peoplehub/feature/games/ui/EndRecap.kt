package com.peoplehub.feature.games.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.StatusPill
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.AnswerWord
import com.peoplehub.feature.games.engine.GameRecap
import com.peoplehub.feature.games.engine.RecapAnswer
import com.peoplehub.feature.games.engine.RecapCard
import com.peoplehub.feature.games.engine.RecapPrompt

/** A group longer than this starts folded, so twenty cards do not bury the buttons. */
private const val FOLD_OVER = 6
private const val PROMPT_MAX_LINES = 3

/** The groups in reading order: what went right first, then what almost did, then the misses. */
private val GroupOrder = listOf(GameOutcome.MATCH, GameOutcome.CLOSE, GameOutcome.MISS)

/**
 * The cards of the game by outcome: "Azzeccate", "Quasi", "Sbagliate", each a foldable panel with
 * its count and its cards (the card, the person's answer and, when they differ, Andrea's guess). Empty
 * groups are hidden; skipped cards are only counted on a line below. The panels rise in cascade when
 * they first appear (instantly with animations removed).
 *
 * @param name the person's first name, as the label of their answers.
 */
@Composable
fun EndRecap(
    recap: GameRecap,
    name: String,
    accent: GameAccent,
    modifier: Modifier = Modifier,
) {
    if (recap.isEmpty && recap.skipped == 0) return
    val c = PeopleHubTheme.colors
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.m)) {
        if (!recap.isEmpty) {
            CapsLabel(text = stringResource(R.string.games_recap_eyebrow), color = accent.fill, modifier = Modifier.riseIn(0))
        }
        var index = 1
        GroupOrder.forEach { outcome ->
            val cards = recap.cardsOf(outcome)
            if (cards.isNotEmpty()) {
                RecapGroup(outcome = outcome, cards = cards, name = name, modifier = Modifier.riseIn(index++))
            }
        }
        if (recap.skipped > 0) {
            Text(
                text = pluralStringResource(R.plurals.games_recap_skipped, recap.skipped, recap.skipped),
                style = MaterialTheme.typography.bodySmall,
                color = c.text2,
                modifier = Modifier.fillMaxWidth().riseIn(index),
            )
        }
    }
}

/** The title of the group of [outcome]. */
@Composable
private fun groupTitle(outcome: GameOutcome): String =
    stringResource(
        when (outcome) {
            GameOutcome.MATCH -> R.string.games_recap_matched
            GameOutcome.CLOSE -> R.string.games_recap_close
            GameOutcome.MISS -> R.string.games_recap_missed
        },
    )

/** One group: a header with the outcome's icon, title and count that folds and unfolds the cards. */
@Composable
private fun RecapGroup(
    outcome: GameOutcome,
    cards: List<RecapCard>,
    name: String,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val style = outcomeStyle(outcome)
    var expanded by rememberSaveable(outcome) { mutableStateOf(cards.size <= FOLD_OVER) }
    val title = groupTitle(outcome)
    val groupDescription = pluralStringResource(R.plurals.games_recap_group_a11y, cards.size, title, cards.size)
    val stateText = stringResource(if (expanded) R.string.games_recap_state_open else R.string.games_recap_state_closed)
    val toggleLabel = stringResource(if (expanded) R.string.games_recap_collapse else R.string.games_recap_expand)
    GlassPanel(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = spacing.ml, vertical = spacing.s)) {
            // One TalkBack stop: clickable merges the header into a node that keeps its click action
            // (announced with toggleLabel), the description says title, count and open/closed state,
            // and the visible title and count are cleared so they are not read twice.
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = spacing.touchTarget)
                        .clickable(onClickLabel = toggleLabel) { expanded = !expanded }
                        .semantics {
                            contentDescription = groupDescription
                            stateDescription = stateText
                        },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.m),
            ) {
                Box(
                    modifier = Modifier.size(32.dp).background(style.container, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(style.icon, contentDescription = null, tint = style.content, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = c.text,
                    modifier = Modifier.weight(1f).clearAndSetSemantics {},
                )
                StatusPill(
                    label = cards.size.toString(),
                    content = style.content,
                    container = style.container,
                    dot = false,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                Icon(
                    imageVector = if (expanded) VellutoIcons.ChevronUp else VellutoIcons.ChevronDown,
                    contentDescription = null,
                    tint = c.text2,
                    modifier = Modifier.size(20.dp),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    cards.forEach { card ->
                        HorizontalDivider(color = c.line)
                        RecapRow(card = card, outcome = outcome, name = name, accentColor = style.content)
                    }
                }
            }
        }
    }
}

/**
 * One card: its text, then the person's answer and Andrea's guess. When both said the same thing (a
 * match on a choice) a single "Both" line is enough; a guess that never came reads "time ran out".
 */
@Composable
private fun RecapRow(
    card: RecapCard,
    outcome: GameOutcome,
    name: String,
    accentColor: Color,
) {
    val c = PeopleHubTheme.colors
    val you = stringResource(R.string.games_you_short)
    val real = answerText(card.real)
    val guess = card.guess?.let { answerText(it) } ?: stringResource(R.string.games_recap_no_guess)
    val same = outcome == GameOutcome.MATCH && card.guess == card.real
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = PeopleHubTheme.spacing.sm).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.xxs),
    ) {
        Text(
            text = promptText(card.prompt),
            style = MaterialTheme.typography.bodyMedium,
            color = c.text,
            maxLines = PROMPT_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        if (same) {
            AnswerLine(label = stringResource(R.string.games_recap_both), value = real, valueColor = accentColor)
        } else {
            AnswerLine(label = name, value = real, valueColor = c.text)
            AnswerLine(label = you, value = guess, valueColor = accentColor)
        }
    }
}

/** [prompt] as text: the card's text as it was played, or the two sides joined in the user's language. */
@Composable
private fun promptText(prompt: RecapPrompt): String =
    when (prompt) {
        is RecapPrompt.Text -> prompt.text
        is RecapPrompt.Choice -> stringResource(R.string.games_recap_choice, prompt.a, prompt.b)
    }

/** [answer] as text: a fixed answer in the user's language, deck or free text as it is. */
@Composable
private fun answerText(answer: RecapAnswer): String =
    when (answer) {
        is RecapAnswer.Text -> answer.text
        is RecapAnswer.Word ->
            stringResource(
                when (answer.word) {
                    AnswerWord.MORE -> R.string.games_piu_meno_more
                    AnswerWord.NEUTRAL -> R.string.games_piu_meno_neutral
                    AnswerWord.LESS -> R.string.games_piu_meno_less
                    AnswerWord.YES -> R.string.games_regali_yes
                    AnswerWord.NO -> R.string.games_regali_no
                    AnswerWord.MAYBE -> R.string.games_regali_maybe
                    AnswerWord.SPOKEN -> R.string.games_trentasei_spoken
                },
            )
    }

/** "Giulia: Pizza", the label muted and the value in [valueColor]. */
@Composable
private fun AnswerLine(
    label: String,
    value: String,
    valueColor: Color,
) {
    val c = PeopleHubTheme.colors
    Text(
        text =
            buildAnnotatedString {
                withStyle(SpanStyle(color = c.text2)) {
                    append(label)
                    append(": ")
                }
                withStyle(SpanStyle(color = valueColor)) { append(value) }
            },
        style = MaterialTheme.typography.bodySmall,
    )
}
