package com.peoplehub.feature.games.piumeno

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.play.GameScreen

/**
 * The "Più/Meno" game, by block like "Questo o quello": the person votes every card ([PiuMenoAnswer]:
 * a swipeable card plus a three-way selector), the phone goes to Andrea, who guesses the same cards
 * (the skipped ones are left out by the engine), then the reveals run one card after the other
 * ([PiuMenoReveal]: the two markers on the Meno - Indifferente - Più scale, then the outcome).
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
        handOffSubtitle = { player, ritual -> handOffLine(player, ritual) },
    )
}

/** "10 carte: più, indifferente o meno?" for the person, "8 carte da indovinare" for Andrea. */
@Composable
private fun handOffLine(
    player: Player,
    ritual: RitualState,
): String =
    when (player) {
        Player.PERSON -> {
            val n = ritual.items.size
            if (n == 1) {
                stringResource(R.string.games_piumeno_handoff_person_one)
            } else {
                stringResource(R.string.games_piumeno_handoff_person_many, n)
            }
        }
        Player.ANDREA -> {
            val n = ritual.answeredIndices.size
            if (n == 1) {
                stringResource(R.string.games_piumeno_handoff_andrea_one)
            } else {
                stringResource(R.string.games_piumeno_handoff_andrea_many, n)
            }
        }
    }
