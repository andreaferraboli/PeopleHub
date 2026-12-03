package com.peoplehub.feature.games.questoquello

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.QuestoQuelloChoice
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.play.GameScreen

/** Seconds each player has for one pair. */
internal const val SECONDS_PER_PAIR: Int = 5

/**
 * "Questo o quello" a raffica: the person picks a side of every pair in a row (five seconds each),
 * then the phone goes to Andrea, who guesses the same pairs, then the reveals run in sequence.
 */
@Composable
fun QuestoQuelloScreen(
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: QuestoQuelloViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ritual =
        when (val s = state) {
            is UiState.Success -> s.data.ritual
            else -> null
        }
    GameScreen(
        viewModel = viewModel,
        type = GameType.QUESTO_QUELLO,
        title = stringResource(R.string.games_name_questo_quello),
        description = stringResource(R.string.games_desc_questo_quello),
        onExit = onExit,
        onOpenPerson = onOpenPerson,
        answerContent = { turn ->
            QuestoQuelloTurn(turn = turn, onPick = viewModel::onAnswer, onTimeout = viewModel::onSkip)
        },
        revealContent = { turn -> QuestoQuelloReveal(turn = turn, onNext = viewModel::onNext) },
        handOffSubtitle = { player -> handOffLine(player, ritual) },
    )
}

/** "10 coppie, 5 secondi ciascuna" for the person, "8 coppie da indovinare" for Andrea. */
@Composable
private fun handOffLine(
    player: Player,
    ritual: RitualState?,
): String? {
    if (ritual == null) return null
    return when (player) {
        Player.PERSON -> {
            val n = ritual.items.size
            if (n == 1) {
                stringResource(R.string.games_questo_quello_handoff_person_one)
            } else {
                stringResource(R.string.games_questo_quello_handoff_person_many, n)
            }
        }
        Player.ANDREA -> {
            val n = QuestoQuelloSequence.playable(ritual).size
            if (n == 1) {
                stringResource(R.string.games_questo_quello_handoff_andrea_one)
            } else {
                stringResource(R.string.games_questo_quello_handoff_andrea_many, n)
            }
        }
    }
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
            Text(
                text = choice.emoji,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = EMOJI_SIZE_SP.sp, lineHeight = EMOJI_SIZE_SP.sp),
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Text(
            text = choice.label,
            style = MaterialTheme.typography.headlineMedium,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val EMOJI_SIZE_SP = 72
private const val EMOJI_SCALE_BASE = 0.7f
private const val EMOJI_SCALE_RANGE = 0.6f
