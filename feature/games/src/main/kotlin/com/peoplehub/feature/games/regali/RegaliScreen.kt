package com.peoplehub.feature.games.regali

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.play.GameScreen

/**
 * "Swipe regali": the person swipes every gift idea (right yes, left no, up maybe), passes the
 * phone, Andrea swipes the same deck as he thinks they did, then the reveal turns the cards one by
 * one and opens the gift over the "safe gifts" (both said yes).
 */
@Composable
fun RegaliScreen(
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: RegaliViewModel = hiltViewModel(),
) {
    GameScreen(
        viewModel = viewModel,
        type = GameType.REGALI,
        title = stringResource(R.string.games_name_regali),
        description = stringResource(R.string.games_desc_regali),
        onExit = onExit,
        onOpenPerson = onOpenPerson,
        requireGender = false,
        answerContent = { turn -> RegaliSwipeTurn(turn = turn, onAnswer = viewModel::onAnswer) },
        revealContent = { turn -> RegaliReveal(turn = turn, cards = turn.cards, onNext = viewModel::onNext) },
    )
}
