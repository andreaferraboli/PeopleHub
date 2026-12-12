package com.peoplehub.feature.games.questoquello

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.SegmentedPill
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.play.GameScreen
import com.peoplehub.feature.games.ui.blockHandOffLine

/** Seconds for each player, with zero used for a round without a timer. */
private val Paces = listOf(5, 12, 0)

/**
 * "Questo o quello": the person picks a side of every pair at the chosen pace,
 * then the phone goes to Andrea, who guesses the same pairs, then the reveals run in sequence.
 */
@Composable
fun QuestoQuelloScreen(
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: QuestoQuelloViewModel = hiltViewModel(),
) {
    var paceIndex by rememberSaveable { mutableIntStateOf(0) }
    val seconds = Paces[paceIndex]
    val pace = paceLabel(seconds)
    GameScreen(
        viewModel = viewModel,
        type = GameType.QUESTO_QUELLO,
        title = stringResource(R.string.games_name_questo_quello),
        description = stringResource(R.string.games_desc_questo_quello),
        onExit = onExit,
        onOpenPerson = onOpenPerson,
        requireGender = false,
        setupExtra = {
            Column(verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.s)) {
                CapsLabel(text = stringResource(R.string.games_questo_quello_pace))
                SegmentedPill(
                    options = Paces.map { paceLabel(it) },
                    selectedIndex = paceIndex,
                    onSelect = { paceIndex = it },
                )
            }
        },
        answerContent = { turn ->
            val phase = RitualPhase.Answer(turn.player, turn.index)
            QuestoQuelloTurn(
                turn = turn,
                seconds = seconds,
                onPick = { viewModel.onAnswerTurn(phase, it) },
                onSkip = { viewModel.onAnswerTurn(phase, null) },
            )
        },
        revealContent = { turn -> QuestoQuelloReveal(turn = turn, timed = seconds > 0, onNext = viewModel::onNext) },
        handOffSubtitle = { player, ritual ->
            val cards =
                blockHandOffLine(
                    player = player,
                    personCount = ritual.items.size,
                    andreaCount = QuestoQuelloSequence.playable(ritual).size,
                    personLine = R.plurals.games_questo_quello_handoff_person,
                    andreaLine = R.plurals.games_questo_quello_handoff_andrea,
                )
            stringResource(R.string.games_questo_quello_handoff_pace, cards, pace)
        },
    )
}

@Composable
private fun paceLabel(seconds: Int): String =
    if (seconds == 0) {
        stringResource(R.string.games_questo_quello_untimed)
    } else {
        stringResource(R.string.games_questo_quello_seconds, seconds)
    }

/**
 * The big emoji and the label of one side of a pair, centred in its half.
 *
 * @param emphasis 0..1: how much of the screen the half takes (scales the emoji and fades the face
 * while the half collapses).
 */
@Composable
internal fun ChoiceFace(
    choice: QuestoQuelloChoice,
    content: Color,
    modifier: Modifier = Modifier,
    emphasis: Float = 0.5f,
) {
    Column(
        modifier =
            modifier.graphicsLayer {
                val scale = EMOJI_SCALE_BASE + EMOJI_SCALE_RANGE * emphasis
                scaleX = scale
                scaleY = scale
                alpha = (emphasis * 2f).coerceIn(0f, 1f)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (choice.emoji.isNotBlank()) {
            val emojiSize = with(LocalDensity.current) { 56.dp.toSp() }
            Text(
                text = choice.emoji,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = emojiSize, lineHeight = emojiSize),
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Text(
            text = choice.label,
            style = MaterialTheme.typography.headlineMedium,
            color = content,
            textAlign = TextAlign.Center,
        )
    }
}

private const val EMOJI_SCALE_BASE = 0.7f
private const val EMOJI_SCALE_RANGE = 0.6f
