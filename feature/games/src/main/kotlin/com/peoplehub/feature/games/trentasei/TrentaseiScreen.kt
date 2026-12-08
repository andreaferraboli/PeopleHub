package com.peoplehub.feature.games.trentasei

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.SegmentedPill
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.engine.TrentaseiRules
import com.peoplehub.feature.games.play.GameScreen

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
    // The frame applies the games theme and warms its stage colour with the ember accent.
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
        stageWarmth = STAGE_WARMTH,
        setupScope = { setup ->
            if (setup.startSet == TrentaseiPlan.BONUS_SET) {
                stringResource(R.string.games_trentasei_bonus)
            } else {
                stringResource(R.string.games_trentasei_scope, TrentaseiRules.roman(setup.startSet))
            }
        },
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

/** "Riparti da": Set I / II / III, with a line on resuming and how many questions the game has. */
@Composable
private fun StartSetPicker(
    startSet: Int,
    available: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val bonus = startSet == TrentaseiPlan.BONUS_SET
    val classicSet = if (bonus) SETS.first() else startSet
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.sm)) {
        CapsLabel(text = stringResource(R.string.games_trentasei_deck))
        SegmentedPill(
            options = listOf(stringResource(R.string.games_trentasei_classic), stringResource(R.string.games_trentasei_bonus)),
            selectedIndex = if (bonus) 1 else 0,
            onSelect = { onSelect(if (it == 1) TrentaseiPlan.BONUS_SET else classicSet) },
        )
        if (!bonus) {
            CapsLabel(text = stringResource(R.string.games_trentasei_start_from))
            SegmentedPill(
                options = SETS.map { stringResource(R.string.games_trentasei_set_option, TrentaseiRules.roman(it)) },
                selectedIndex = SETS.indexOf(startSet).coerceAtLeast(0),
                onSelect = { onSelect(SETS[it]) },
            )
        }
        Text(
            text = stringResource(if (bonus) R.string.games_trentasei_bonus_hint else R.string.games_trentasei_resume_hint),
            style = MaterialTheme.typography.bodySmall,
            color = c.text2,
        )
        if (available > 0) {
            Text(
                text = pluralStringResource(R.plurals.games_trentasei_count, available, available),
                style = MaterialTheme.typography.labelMedium,
                color = c.accentText,
            )
        }
    }
}

@Composable
internal fun questionLabel(card: TrentaseiQuestion): String =
    if (card.set == TrentaseiPlan.BONUS_SET) {
        stringResource(R.string.games_trentasei_bonus_number, card.number - TrentaseiPlan.CLASSIC_QUESTION_COUNT)
    } else {
        stringResource(R.string.games_trentasei_question_number, card.number, TrentaseiRules.roman(card.set))
    }
