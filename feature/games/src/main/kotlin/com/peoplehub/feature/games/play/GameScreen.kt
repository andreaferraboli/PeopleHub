package com.peoplehub.feature.games.play

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.EmptyView
import com.peoplehub.core.ui.components.ErrorView
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.LoadingView
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.RitualItem
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.engine.RitualState
import com.peoplehub.feature.games.engine.TurnOrder
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameBackdrop
import com.peoplehub.feature.games.ui.GameEndScreen
import com.peoplehub.feature.games.ui.GameEntries
import com.peoplehub.feature.games.ui.GameSetupContent
import com.peoplehub.feature.games.ui.GamesTheme
import com.peoplehub.feature.games.ui.HandOffScreen
import com.peoplehub.feature.games.ui.SegmentProgress
import com.peoplehub.feature.games.ui.ShuffleScreen
import com.peoplehub.feature.games.ui.gameAccent

/**
 * A player's turn on a card, handed to the game's answer content.
 *
 * @property cards every card of the game (aligned with `ritual.items`), e.g. for a card stack that
 * shows the next ones.
 */
data class AnswerTurn<C>(
    val player: Player,
    val index: Int,
    val card: C,
    val item: RitualItem,
    val person: Person,
    val total: Int,
    val accent: GameAccent,
    val cards: List<C>,
    val ritual: RitualState,
)

/**
 * A reveal, handed to the game's reveal content.
 *
 * @property cards every card of the game (aligned with `ritual.items`), e.g. for a reveal that shows
 * them all at once.
 */
data class RevealTurn<C>(
    val index: Int,
    val card: C,
    val item: RitualItem,
    val person: Person,
    val total: Int,
    val accent: GameAccent,
    val cards: List<C>,
    val ritual: RitualState,
)

/**
 * The shared frame of every game: dark stage with drifting blobs, close button, the setup, the
 * shuffle, the covered hand-offs, the end screen and the "leave the game?" dialog. The game
 * supplies only its own turn ([answerContent]) and reveal ([revealContent]) and calls the
 * [RitualViewModel] from them.
 *
 * The phase transitions animate per card in [TurnOrder.PER_CARD] games; in [TurnOrder.BLOCK] games
 * the answer and the reveal contents stay composed across cards (their `index` changes), so the
 * game can animate the hand-over between cards itself (card stack, split screen).
 *
 * Back and the close button follow [RitualViewModel.backAction], which does not depend on the loading
 * state: with a game in progress (or a failed save) they always ask first, even over an error.
 *
 * @param showSpicy whether the setup offers the spicy choice; it is hidden anyway for a deck without
 * spicy cards.
 * @param stageWarmth how much of the game's accent warms the stage colour (the 36 questions pass a
 * little for a warmer, darker stage); 0 = the plain stage.
 * @param handOffSubtitle the line under the hand-off title for [Player] at the given state of the
 * game; `null` = default.
 * @param setupScope what the setup's current choice covers, for "you already played every card of …";
 * `null` = the selected categories or the game's title.
 */
@Composable
fun <C> GameScreen(
    viewModel: RitualViewModel<C>,
    type: GameType,
    title: String,
    description: String,
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    answerContent: @Composable (AnswerTurn<C>) -> Unit,
    revealContent: @Composable (RevealTurn<C>) -> Unit,
    modifier: Modifier = Modifier,
    showCategories: Boolean = true,
    showRounds: Boolean = true,
    showSpicy: Boolean = true,
    requireGender: Boolean = true,
    stageWarmth: Float = 0f,
    handOffSubtitle: @Composable (Player, RitualState) -> String? = { _, _ -> null },
    setupExtra: @Composable ColumnScope.(GameScreenData<C>) -> Unit = {},
    setupScope: @Composable (GameSetup) -> String? = { null },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val backAction by viewModel.backAction.collectAsStateWithLifecycle()
    val exitStatus by viewModel.exitStatus.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    LaunchedEffect(closed) { if (closed) onExit() }

    GamesTheme(preloadRive = true) {
        val accent = gameAccent(type)
        val artwork = GameEntries.first { it.type == type }.artwork
        val c = PeopleHubTheme.colors
        var confirmExit by rememberSaveable { mutableStateOf(false) }
        val snackbars = remember { SnackbarHostState() }
        val personNotSaved = stringResource(R.string.games_person_not_saved)
        LaunchedEffect(notice) {
            if (notice != null) {
                snackbars.showSnackbar(personNotSaved)
                viewModel.onNoticeShown()
            }
        }
        val data =
            when (val s = state) {
                is UiState.Success -> s.data
                else -> null
            }
        val playing = data != null && data.stage == GameStage.PLAYING
        // Close, back and "Done" all go the same way: out, through the dialog, or nowhere while saving.
        val leave: () -> Unit = {
            when (backAction) {
                BackAction.EXIT -> onExit()
                BackAction.CONFIRM -> confirmExit = true
                BackAction.WAIT -> Unit
            }
        }
        BackHandler(enabled = backAction != BackAction.EXIT) { leave() }
        val base = if (stageWarmth > 0f) lerp(c.bg, accent.fill, stageWarmth) else c.bg

        GameBackdrop(accent = accent.glow, base = base, modifier = modifier) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbars) },
                topBar = {
                    GameTopBar(
                        title = title,
                        ritual = if (playing) data?.ritual else null,
                        accent = accent,
                        onClose = leave,
                    )
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    UiStateContent(
                        state = state,
                        emptyContent = {
                            EmptyView(
                                title = stringResource(R.string.games_deck_empty_title),
                                description = stringResource(R.string.games_deck_empty_desc),
                            )
                        },
                        errorContent = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ErrorView(message = stringResource(R.string.games_load_error))
                                TextAction(label = stringResource(R.string.games_retry), onClick = viewModel::retry)
                            }
                        },
                    ) { d ->
                        when {
                            exitStatus == ExitStatus.LEAVING -> LoadingView()
                            d.stage == GameStage.SETUP ->
                                GameSetupContent(
                                    person = d.person,
                                    setup = d.setup,
                                    accent = accent,
                                    title = title,
                                    description = description,
                                    onSetGender = viewModel::setGender,
                                    onSetSpicy = viewModel::setSpicy,
                                    onToggleCategory = viewModel::toggleCategory,
                                    onAllCategories = viewModel::selectAllCategories,
                                    onSetRounds = viewModel::setRounds,
                                    onSetReplay = viewModel::setReplayPlayed,
                                    onStart = viewModel::start,
                                    showCategories = showCategories,
                                    showRounds = showRounds,
                                    showSpicy = showSpicy && d.setup.spicyTotal > 0,
                                    requireGender = requireGender,
                                    artwork = artwork,
                                    scope = setupScope(d.setup),
                                    extra = { setupExtra(d) },
                                )
                            d.stage == GameStage.FINISHED && d.result != null ->
                                GameEndScreen(
                                    person = d.person,
                                    result = d.result,
                                    accent = accent,
                                    onDone = leave,
                                    onPlayAgain = viewModel::playAgain,
                                    onRetrySave = viewModel::retrySave,
                                    onOpenPerson = { onOpenPerson(d.person.id) },
                                    showScore = type != GameType.ALBUM,
                                )
                            d.ritual != null ->
                                RitualPhases(
                                    data = d,
                                    ritual = d.ritual,
                                    accent = accent,
                                    viewModel = viewModel,
                                    answerContent = answerContent,
                                    revealContent = revealContent,
                                    handOffSubtitle = handOffSubtitle,
                                    artwork = artwork,
                                )
                            else -> LoadingView()
                        }
                    }
                }
            }
        }

        if (confirmExit) {
            AlertDialog(
                onDismissRequest = { confirmExit = false },
                title = { Text(stringResource(R.string.games_exit_title)) },
                text = { Text(stringResource(R.string.games_exit_text)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmExit = false
                        viewModel.exitAndSave()
                    }) { Text(stringResource(R.string.games_exit_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmExit = false }) { Text(stringResource(R.string.games_exit_keep_playing)) }
                },
            )
        }

        if (exitStatus == ExitStatus.FAILED) {
            AlertDialog(
                onDismissRequest = viewModel::dismissExitError,
                title = { Text(stringResource(R.string.games_exit_failed_title)) },
                text = { Text(stringResource(R.string.games_exit_failed_text)) },
                confirmButton = {
                    TextButton(onClick = viewModel::exitAndSave) { Text(stringResource(R.string.games_retry)) }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::exitWithoutSaving) { Text(stringResource(R.string.games_exit_discard)) }
                },
            )
        }
    }
}

/** The key that decides when the phase content is replaced (see [GameScreen]). */
private fun phaseKey(
    phase: RitualPhase,
    order: TurnOrder,
): String =
    when (phase) {
        RitualPhase.Shuffle -> "shuffle"
        is RitualPhase.HandOff -> "handoff-${phase.to}-${phase.index}"
        is RitualPhase.Answer -> if (order == TurnOrder.BLOCK) "answer-${phase.player}" else "answer-${phase.player}-${phase.index}"
        is RitualPhase.Reveal -> if (order == TurnOrder.BLOCK) "reveal" else "reveal-${phase.index}"
        RitualPhase.Finished -> "finished"
    }

@Composable
private fun <C> RitualPhases(
    data: GameScreenData<C>,
    ritual: RitualState,
    accent: GameAccent,
    viewModel: RitualViewModel<C>,
    answerContent: @Composable (AnswerTurn<C>) -> Unit,
    revealContent: @Composable (RevealTurn<C>) -> Unit,
    handOffSubtitle: @Composable (Player, RitualState) -> String?,
    @DrawableRes artwork: Int,
) {
    val reduced = PeopleHubTheme.motion.reduced
    AnimatedContent(
        targetState = ritual.phase,
        contentKey = { phaseKey(it, ritual.order) },
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(380)) + slideInHorizontally(tween(420)) { it / 6 }) togetherWith fadeOut(tween(200))
            }
        },
        label = "phase",
        modifier = Modifier.fillMaxSize(),
    ) { phase ->
        when (phase) {
            RitualPhase.Shuffle -> ShuffleScreen(accent = accent, artwork = artwork, onDone = viewModel::onShuffleDone)
            is RitualPhase.HandOff ->
                HandOffScreen(
                    person = data.person,
                    to = phase.to,
                    accent = accent,
                    onUnlocked = viewModel::onUnlock,
                    sealed = phase.to == Player.ANDREA,
                    subtitle = handOffSubtitle(phase.to, ritual),
                )
            is RitualPhase.Answer -> {
                val card = data.cards.getOrNull(phase.index)
                if (card != null) {
                    answerContent(
                        AnswerTurn(
                            player = phase.player,
                            index = phase.index,
                            card = card,
                            item = ritual.items[phase.index],
                            person = data.person,
                            total = data.cards.size,
                            accent = accent,
                            cards = data.cards,
                            ritual = ritual,
                        ),
                    )
                }
            }
            is RitualPhase.Reveal -> {
                val card = data.cards.getOrNull(phase.index)
                if (card != null) {
                    revealContent(
                        RevealTurn(
                            index = phase.index,
                            card = card,
                            item = ritual.items[phase.index],
                            person = data.person,
                            total = data.cards.size,
                            accent = accent,
                            cards = data.cards,
                            ritual = ritual,
                        ),
                    )
                }
            }
            RitualPhase.Finished -> LoadingView()
        }
    }
}

/** Close button, game title and the card progress while playing. */
@Composable
private fun GameTopBar(
    title: String,
    ritual: RitualState?,
    accent: GameAccent,
    onClose: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassIconButton(icon = VellutoIcons.X, description = stringResource(R.string.games_close), onClick = onClose)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val index = ritual?.currentIndex
        if (ritual != null && index != null) {
            SegmentProgress(
                total = ritual.items.size,
                current = index,
                accent = accent.fill,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
