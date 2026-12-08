package com.peoplehub.feature.games.portrait

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.PortraitCard
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.engine.PortraitRules
import com.peoplehub.feature.games.engine.RitualPhase
import com.peoplehub.feature.games.play.AnswerTurn
import com.peoplehub.feature.games.play.GameScreen
import com.peoplehub.feature.games.play.RevealTurn
import com.peoplehub.feature.games.ui.GameEntries
import com.peoplehub.feature.games.ui.categoryLabel
import com.peoplehub.feature.games.ui.outcomeStyle

@Composable
internal fun PortraitScreen(
    onExit: () -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: PortraitViewModel = hiltViewModel(),
) {
    val game = viewModel.game
    val entry = GameEntries.first { it.type == game }
    val title = stringResource(entry.name)
    GameScreen(
        viewModel = viewModel,
        type = game,
        title = title,
        description = stringResource(entry.description),
        onExit = onExit,
        onOpenPerson = onOpenPerson,
        showSpicy = false,
        requireGender = false,
        setupExtra = { data ->
            Text(
                stringResource(R.string.games_portrait_profile, data.person.firstName),
                style = MaterialTheme.typography.bodyMedium,
                color = PeopleHubTheme.colors.text2,
            )
        },
        answerContent = { turn ->
            PortraitAnswer(
                turn = turn,
                game = game,
                onSubmit = { value -> viewModel.onAnswerTurn(RitualPhase.Answer(turn.player, turn.index), value) },
            )
        },
        revealContent = { turn -> PortraitReveal(turn, game, viewModel::onNext) },
    )
}

@Composable
private fun PortraitAnswer(
    turn: AnswerTurn<PortraitCard>,
    game: GameType,
    onSubmit: (String?) -> Unit,
) {
    val guessing = turn.player == Player.ANDREA
    val instructions =
        when (game) {
            GameType.ALBUM -> stringResource(R.string.games_album_instruction, turn.person.firstName)
            GameType.PRIORITA ->
                if (guessing) {
                    stringResource(R.string.games_rank_guess, turn.person.firstName)
                } else {
                    stringResource(R.string.games_rank_instruction)
                }
            else ->
                if (guessing) {
                    stringResource(R.string.games_clue_guess, turn.person.firstName)
                } else {
                    stringResource(R.string.games_clue_instruction)
                }
        }
    PortraitPage {
        PromptCard(turn.card)
        Text(instructions, style = MaterialTheme.typography.bodyLarge, color = PeopleHubTheme.colors.text2)
        if (game == GameType.ALBUM) {
            MemoryAnswer(turn, onSubmit)
        } else {
            PickAnswer(turn, rankTwo = game == GameType.PRIORITA, onSubmit = onSubmit)
        }
    }
}

@Composable
private fun MemoryAnswer(
    turn: AnswerTurn<PortraitCard>,
    onSubmit: (String?) -> Unit,
) {
    var text by rememberSaveable(turn.card.id) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(MAX_MEMORY_LENGTH) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.games_album_answer)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        minLines = 3,
        maxLines = 6,
    )
    VellutoButton(
        text = stringResource(R.string.games_album_keep),
        onClick = {
            focus.clearFocus()
            onSubmit(text.trim())
        },
        enabled = text.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    )
    SkipButton {
        focus.clearFocus()
        onSubmit(null)
    }
}

@Composable
private fun PickAnswer(
    turn: AnswerTurn<PortraitCard>,
    rankTwo: Boolean,
    onSubmit: (String?) -> Unit,
) {
    var first by rememberSaveable(turn.card.id, turn.player) { mutableIntStateOf(-1) }
    var second by rememberSaveable(turn.card.id, turn.player) { mutableIntStateOf(-1) }
    turn.card.options.forEachIndexed { index, option ->
        val rank =
            when (index) {
                first -> 1
                second -> 2
                else -> 0
            }
        ChoiceOption(
            option = option,
            rank = rank,
            showRank = rankTwo,
            onClick = {
                when {
                    !rankTwo -> first = index
                    index == first -> {
                        first = second
                        second = -1
                    }
                    index == second -> second = -1
                    first == -1 -> first = index
                    else -> second = index
                }
            },
        )
    }
    VellutoButton(
        text = stringResource(R.string.games_portrait_lock),
        onClick = { onSubmit(if (rankTwo) "$first,$second" else first.toString()) },
        icon = VellutoIcons.Lock,
        enabled = first >= 0 && (!rankTwo || second >= 0),
        modifier = Modifier.fillMaxWidth(),
    )
    SkipButton { onSubmit(null) }
}

@Composable
private fun ChoiceOption(
    option: String,
    rank: Int,
    showRank: Boolean,
    onClick: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val selected = rank > 0
    val state = if (showRank && selected) stringResource(R.string.games_choice_position, rank) else null
    Surface(
        shape = VellutoShapes.Card,
        color = if (selected) c.accentSoft else c.surface2,
        contentColor = if (selected) c.accentOnSoft else c.text,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier =
                Modifier
                    .selectable(selected, role = Role.Button, onClick = onClick)
                    .semantics { if (state != null) stateDescription = state }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = if (state != null) stringResource(R.string.games_choice_ranked, rank, option) else option,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun SkipButton(onSkip: () -> Unit) {
    VellutoButton(
        text = stringResource(R.string.games_skip),
        onClick = onSkip,
        style = VellutoButtonStyle.Ghost,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PortraitReveal(
    turn: RevealTurn<PortraitCard>,
    game: GameType,
    onNext: () -> Unit,
) {
    val rules = PortraitRules(game)
    PortraitPage {
        PromptCard(turn.card)
        RevealAnswer(
            stringResource(R.string.games_answer_of, turn.person.firstName),
            rules.readableAnswer(turn.card, turn.item.real.orEmpty()),
        )
        RevealAnswer(
            stringResource(R.string.games_guess_of_you),
            turn.item.guess?.let { rules.readableAnswer(turn.card, it) } ?: stringResource(R.string.games_portrait_no_guess),
        )
        turn.item.outcome?.let { outcome ->
            val style = outcomeStyle(outcome)
            Text(stringResource(style.label), color = style.content, style = MaterialTheme.typography.headlineSmall)
        }
        VellutoButton(text = stringResource(R.string.games_next), onClick = onNext, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun RevealAnswer(
    label: String,
    answer: String,
) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CapsLabel(text = label)
            Text(answer, style = MaterialTheme.typography.bodyLarge, color = PeopleHubTheme.colors.text)
        }
    }
}

@Composable
private fun PromptCard(card: PortraitCard) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CapsLabel(text = categoryLabel(card.category))
            Text(card.prompt, style = MaterialTheme.typography.headlineMedium, color = PeopleHubTheme.colors.text)
        }
    }
}

@Composable
private fun PortraitPage(content: @Composable () -> Unit) {
    Column(
        modifier =
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = VellutoElevation.GlowRoom,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

private const val MAX_MEMORY_LENGTH = 240
