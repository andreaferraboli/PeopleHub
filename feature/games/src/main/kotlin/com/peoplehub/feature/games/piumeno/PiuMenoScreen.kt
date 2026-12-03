package com.peoplehub.feature.games.piumeno

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.play.GameScreen

/**
 * The "Più/Meno" game: the shared frame ([GameScreen]) with this game's turn ([PiuMenoAnswer]: a
 * swipeable card plus a three-way selector) and reveal ([PiuMenoReveal]: the card flips on both
 * answers, then the outcome).
 *
 * @param onExit closes the game.
 * @param onOpenPerson opens the person's profile from the end screen.
 */
@Composable
fun PiuMenoScreen(
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: PiuMenoViewModel = hiltViewModel(),
) {
    GameScreen(
        viewModel = viewModel,
        type = GameType.PIU_MENO,
        title = stringResource(R.string.games_name_piu_meno),
        description = stringResource(R.string.games_desc_piu_meno),
        onExit = onExit,
        onOpenPerson = onOpenPerson,
        answerContent = { turn ->
            PiuMenoAnswer(turn = turn, onAnswer = viewModel::onAnswer, onSkip = viewModel::onSkip)
        },
        revealContent = { turn ->
            PiuMenoReveal(turn = turn, onNext = viewModel::onNext)
        },
    )
}
