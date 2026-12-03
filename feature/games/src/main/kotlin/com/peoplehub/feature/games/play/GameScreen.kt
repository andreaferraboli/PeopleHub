package com.peoplehub.feature.games.play

import androidx.activity.compose.BackHandler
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

/** A reveal, handed to the game's reveal content. */
data class RevealTurn<C>(
    val index: Int,
    val card: C,
    val item: RitualItem,
    val person: Person,
    val total: Int,
    val accent: GameAccent,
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
 * @param backdropBase the stage colour (the 36 questions pass a warmer, darker one).
 * @param handOffSubtitle the line under the hand-off title for [Player]; `null` = default.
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
    backdropBase: Color? = null,
    handOffSubtitle: @Composable (Player) -> String? = { null },
    setupExtra: @Composable ColumnScope.(GameScreenData<C>) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    LaunchedEffect(closed) { if (closed) onExit() }

    GamesTheme {
        val accent = gameAccent(type)
        val c = PeopleHubTheme.colors
        var confirmExit by rememberSaveable { mutableStateOf(false) }
        var leaving by remember { mutableStateOf(false) }
        val data =
            when (val s = state) {
                is UiState.Success -> s.data
                else -> null
            }
        val playing = data != null && data.stage == GameStage.PLAYING
        val inGame = playing && data?.ritual?.phase != RitualPhase.Finished
        BackHandler(enabled = inGame) { confirmExit = true }

        GameBackdrop(accent = accent.glow, base = backdropBase ?: c.bg, modifier = modifier) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    GameTopBar(
                        title = title,
                        ritual = if (playing) data?.ritual else null,
                        accent = accent,
                        onClose = { if (inGame) confirmExit = true else onExit() },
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
                        errorContent = { ErrorView(message = stringResource(R.string.games_load_error)) },
                    ) { d ->
                        when {
                            leaving -> LoadingView()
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
                                    onStart = viewModel::start,
                                    showCategories = showCategories,
                                    showRounds = showRounds,
                                    showSpicy = showSpicy,
                                    extra = { setupExtra(d) },
                                )
                            d.stage == GameStage.FINISHED && d.result != null ->
                                GameEndScreen(
                                    person = d.person,
                                    result = d.result,
                                    accent = accent,
                                    onDone = onExit,
                                    onPlayAgain = viewModel::playAgain,
                                    onRetrySave = viewModel::retrySave,
                                    onOpenPerson = { onOpenPerson(d.person.id) },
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
                        leaving = true
                        viewModel.exitAndSave()
                    }) { Text(stringResource(R.string.games_exit_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmExit = false }) { Text(stringResource(R.string.games_exit_keep_playing)) }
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
    handOffSubtitle: @Composable (Player) -> String?,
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
            RitualPhase.Shuffle -> ShuffleScreen(accent = accent, onDone = viewModel::onShuffleDone)
            is RitualPhase.HandOff ->
                HandOffScreen(
                    person = data.person,
                    to = phase.to,
                    accent = accent,
                    onUnlocked = viewModel::onUnlock,
                    sealed = phase.to == Player.ANDREA,
                    subtitle = handOffSubtitle(phase.to),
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
            SegmentProgress(total = ritual.items.size, current = index, accent = accent.fill, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}
