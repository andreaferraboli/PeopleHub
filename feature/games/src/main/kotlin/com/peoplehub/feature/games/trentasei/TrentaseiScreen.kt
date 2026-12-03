package com.peoplehub.feature.games.trentasei

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.SegmentedPill
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.play.GameScreen
import com.peoplehub.feature.games.ui.GamesTheme
import com.peoplehub.feature.games.ui.gameAccent

/** How much of the ember accent warms the stage colour: darker and more intimate than the other games. */
private const val STAGE_WARMTH = 0.07f

/** The three sets of the 36 questions. */
private val SETS = listOf(1, 2, 3)

/**
 * "36 domande": the shared game frame with a warmer, darker stage, no categories, rounds or spicy
 * switch, and the choice of the set to start (or resume) from. The turns and the reveal are in
 * [TrentaseiAnswer] and [TrentaseiReveal].
 */
@Composable
fun TrentaseiScreen(
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: TrentaseiViewModel = hiltViewModel(),
) {
    // The stage colour is derived from the dark tokens, which only exist inside the games theme.
    GamesTheme {
        val c = PeopleHubTheme.colors
        val stage = lerp(c.bg, gameAccent(GameType.TRENTASEI).fill, STAGE_WARMTH)
        GameScreen(
            viewModel = viewModel,
            type = GameType.TRENTASEI,
            title = stringResource(R.string.games_name_trentasei),
            description = stringResource(R.string.games_desc_trentasei),
            onExit = onExit,
            onOpenPerson = onOpenPerson,
            answerContent = { turn -> TrentaseiAnswer(turn = turn, onAnswer = viewModel::onAnswer, onSkip = viewModel::onSkip) },
            revealContent = { turn -> TrentaseiReveal(turn = turn, onJudge = viewModel::onJudge, onNext = viewModel::onNext) },
            showCategories = false,
            showRounds = false,
            showSpicy = false,
            backdropBase = stage,
            setupExtra = { data ->
                StartSetPicker(
                    startSet = data.setup.startSet,
                    available = data.setup.available,
                    onSelect = viewModel::setStartSet,
                    modifier = Modifier.riseIn(4),
                )
            },
        )
    }
}

/** "Riparti da": Set I / II / III, with a line on resuming and how many questions the game has. */
@Composable
private fun StartSetPicker(
    startSet: Int,
    available: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.sm)) {
        CapsLabel(text = stringResource(R.string.games_trentasei_start_from))
        SegmentedPill(
            options = SETS.map { stringResource(R.string.games_trentasei_set_option, TrentaseiRules.roman(it)) },
            selectedIndex = SETS.indexOf(startSet).coerceAtLeast(0),
            onSelect = { onSelect(SETS[it]) },
        )
        Text(
            text = stringResource(R.string.games_trentasei_resume_hint),
            style = MaterialTheme.typography.bodySmall,
            color = c.text2,
        )
        if (available > 0) {
            Text(
                text = stringResource(R.string.games_trentasei_count, available),
                style = MaterialTheme.typography.labelMedium,
                color = c.accentText,
            )
        }
    }
}
