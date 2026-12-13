package com.peoplehub.feature.games.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.group.GroupScreen
import com.peoplehub.feature.games.hub.GamesHubScreen
import com.peoplehub.feature.games.piumeno.PiuMenoScreen
import com.peoplehub.feature.games.portrait.PortraitScreen
import com.peoplehub.feature.games.questoquello.QuestoQuelloScreen
import com.peoplehub.feature.games.regali.RegaliScreen
import com.peoplehub.feature.games.trentasei.TrentaseiScreen
import kotlinx.serialization.Serializable

/**
 * The games hub. With [personId] (from the "Gioca" button of a person) that person is already
 * chosen; without it (from the Dashboard card) the hub asks who is playing.
 */
@Serializable
data class GamesRoute(
    val personId: String? = null,
)

/** Native setup, controller and import share a single navigation entry. */
@Serializable
data object GroupGameRoute

/** One game with one person; [game] is a [GameType.key]. Read back by `RitualViewModel`. */
@Serializable
data class GamePlayRoute(
    val personId: String,
    val game: String,
)

/**
 * Registers the games: the hub ([GamesRoute]), group play ([GroupGameRoute]) and one-phone game screens ([GamePlayRoute]).
 *
 * @param onBack leaves the current games screen.
 * @param onPersonClick opens a person's profile.
 * @param onGroup opens the group play flow ([GroupGameRoute]).
 * @param onPlay starts [GameType] with a person (the app navigates to [GamePlayRoute]).
 */
fun NavGraphBuilder.gamesSection(
    onBack: () -> Unit,
    onPersonClick: (String) -> Unit,
    onGroup: () -> Unit,
    onPlay: (personId: String, game: GameType) -> Unit,
) {
    composable<GamesRoute> {
        GamesHubScreen(onBack = onBack, onGroup = onGroup, onPlay = onPlay)
    }
    composable<GroupGameRoute> {
        GroupScreen(onBack = onBack)
    }
    composable<GamePlayRoute> { entry ->
        val route = entry.toRoute<GamePlayRoute>()
        GamePlayDestination(gameKey = route.game, onExit = onBack, onOpenPerson = onPersonClick)
    }
}

@Composable
private fun GamePlayDestination(
    gameKey: String,
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
) {
    when (GameType.entries.firstOrNull { it.key == gameKey }) {
        GameType.PIU_MENO -> PiuMenoScreen(onExit = onExit, onOpenPerson = onOpenPerson)
        GameType.QUESTO_QUELLO -> QuestoQuelloScreen(onExit = onExit, onOpenPerson = onOpenPerson)
        GameType.TRENTASEI -> TrentaseiScreen(onExit = onExit, onOpenPerson = onOpenPerson)
        GameType.REGALI -> RegaliScreen(onExit = onExit, onOpenPerson = onOpenPerson)
        GameType.INDIZI, GameType.ALBUM, GameType.PRIORITA -> PortraitScreen(onExit = onExit, onOpenPerson = onOpenPerson)
        null -> LaunchedEffect(gameKey) { onExit() }
    }
}
