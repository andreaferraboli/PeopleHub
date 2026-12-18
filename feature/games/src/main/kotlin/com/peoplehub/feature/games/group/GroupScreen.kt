package com.peoplehub.feature.games.group

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.usecase.GroupDecision
import com.peoplehub.core.ui.components.EmptyView
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.PeopleHubTopBar
import com.peoplehub.core.ui.components.SurfaceCard
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.ui.GameBackdrop
import com.peoplehub.feature.games.ui.GamesTheme

/** One navigation entry keeps the same owner, draft and controller across all native steps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupScreen(onBack: () -> Unit, model: GroupViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val step = (state as? UiState.Success)?.data
    var leaving by rememberSaveable { mutableStateOf(false) }
    var cancelling by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(step is GroupStep.Lobby, step is GroupStep.Host) {
        if (step !is GroupStep.Lobby) cancelling = false
        if (step !is GroupStep.Lobby && step !is GroupStep.Host) leaving = false
    }
    val back: () -> Unit = {
        when (step) {
            is GroupStep.Host -> if (step.ended) model.close(step.session) else leaving = true
            is GroupStep.Lobby -> leaving = true
            is GroupStep.Recap -> if (step.importing) model.continueImport(importing = false) else onBack()
            else -> onBack()
        }
    }
    BackHandler(enabled = step.interceptsBack(), onBack = back)
    GamesTheme {
        GameBackdrop(accent = PeopleHubTheme.colors.glowSoft) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    if (step !is GroupStep.Host) {
                        PeopleHubTopBar(
                            title = stringResource(step.title()),
                            navigationIcon = {
                                GlassIconButton(VellutoIcons.ArrowLeft, stringResource(R.string.group_back), back)
                            },
                            actions = {
                                if (step.isTest()) GroupTestBadge(Modifier.padding(end = PeopleHubTheme.spacing.m))
                            },
                        )
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    UiStateContent(
                        state = state,
                        emptyContent = { LaunchedEffect(Unit) { onBack() } },
                        errorContent = { GroupError(it, model::retry) },
                    ) { data ->
                        GroupContent(data, model, onCancel = { cancelling = true })
                    }
                }
            }
        }
        GroupDialogs(
            step = step,
            leaving = leaving,
            cancelling = cancelling,
            onDismissLeaving = { leaving = false },
            onDismissCancelling = { cancelling = false },
            onCancelLobby = model::cancelLobby,
            onCloseHost = model::close,
            onBack = onBack,
        )
    }
}

private fun GroupStep?.interceptsBack(): Boolean =
    this is GroupStep.Host || this is GroupStep.Lobby || (this is GroupStep.Recap && importing)

@Composable
private fun GroupDialogs(
    step: GroupStep?,
    leaving: Boolean,
    cancelling: Boolean,
    onDismissLeaving: () -> Unit,
    onDismissCancelling: () -> Unit,
    onCancelLobby: () -> Unit,
    onCloseHost: (GroupSession) -> Unit,
    onBack: () -> Unit,
) {
    if (cancelling && step is GroupStep.Lobby) {
        ExitDialog(cancelLobby = true, onDismiss = onDismissCancelling, onConfirm = onCancelLobby)
    } else if (leaving && (step is GroupStep.Host || step is GroupStep.Lobby)) {
        ExitDialog(cancelLobby = false, onDismiss = onDismissLeaving) {
            if (step is GroupStep.Host) onCloseHost(step.session) else onBack()
        }
    }
}

/** Whether the step belongs to a test game (bots, nothing saved). */
private fun GroupStep?.isTest(): Boolean =
    when (this) {
        is GroupStep.Setup -> draft.testBots > 0
        is GroupStep.Lobby -> session.test
        is GroupStep.Host -> session.test
        is GroupStep.Recap -> review.final.test
        null -> false
    }

private fun GroupStep?.title(): Int =
    when (this) {
        is GroupStep.Lobby -> R.string.group_lobby_title
        is GroupStep.Recap -> if (importing) R.string.group_import_title else R.string.group_recap_title
        is GroupStep.Setup -> if (rematch) R.string.group_rematch_title else R.string.group_title
        else -> R.string.group_title
    }

@Composable
private fun GroupContent(step: GroupStep, model: GroupViewModel, onCancel: () -> Unit) {
    when (step) {
        is GroupStep.Setup ->
            GroupSetup(
                setup = step.draft,
                people = step.people,
                maxRounds = step.maxRounds,
                spicyCount = step.spicyCount,
                onChange = model::edit,
                onCreate = model::create,
                rematch = step.rematch,
                onCreateTest = model::createTest,
            )
        is GroupStep.Lobby ->
            GroupLobby(
                code = step.session.code,
                url = step.session.url,
                guests = step.guests,
                onStart = model::start,
                onCancel = onCancel,
                unannounced = step.unannounced,
                testBots = step.session.testBots,
            )
        is GroupStep.Host ->
            Box(Modifier.fillMaxSize()) {
                GroupWebView(step.session, model)
                if (step.error != null) {
                    HostErrorBanner(
                        onRetry = model::retryHost,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        is GroupStep.Recap -> {
            val review = step.review
            val result = review.final.result
            if (step.importing) {
                val player = review.remaining.first()
                GroupImportScreen(
                    player = player,
                    result = result,
                    gender = review.links.genders[player.pid],
                    people = step.people,
                    onCreate = { name, gender -> model.decide(GroupDecision.Create(name, gender)) },
                    onLink = { model.decide(GroupDecision.Link(it)) },
                    onSkip = { model.decide(GroupDecision.Skip) },
                )
            } else {
                GroupRecap(
                    result = result,
                    savedCount = review.links.saved.size,
                    pendingCount = review.remaining.size,
                    skippedCardsCount = review.skippedCards.size,
                    onRematch = { model.rematch() },
                    onContinue = { model.continueImport() },
                    test = review.final.test,
                )
            }
        }
    }
}

@Composable
private fun HostErrorBanner(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val space = PeopleHubTheme.spacing
    SurfaceCard(
        modifier = modifier.fillMaxWidth().padding(space.l),
        shadow = VellutoElevation.Card,
        borderColor = c.err,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = space.l, vertical = space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(space.m),
        ) {
            Icon(VellutoIcons.CircleAlert, contentDescription = null, tint = c.err, modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.group_host_sync_error),
                style = MaterialTheme.typography.bodySmall,
                color = c.text,
                modifier = Modifier.weight(1f),
            )
            TextAction(label = stringResource(R.string.group_retry), onClick = onRetry)
        }
    }
}

@Composable
private fun GroupError(reason: String, onRetry: () -> Unit) {
    val message =
        when (reason) {
            GroupViewModel.EXPIRED -> R.string.group_expired
            GroupViewModel.HOST_LOST -> R.string.group_host_lost
            else -> R.string.group_error
        }
    EmptyView(
        title = stringResource(R.string.group_title),
        description = stringResource(message),
        icon = VellutoIcons.CircleAlert,
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        action = {
            VellutoButton(
                text = stringResource(if (reason == GroupViewModel.EXPIRED) R.string.group_new_game else R.string.group_retry),
                onClick = onRetry,
                style = VellutoButtonStyle.Soft,
            )
        },
    )
}

@Composable
private fun ExitDialog(cancelLobby: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (cancelLobby) R.string.group_cancel_title else R.string.group_exit_title)) },
        text = { Text(stringResource(if (cancelLobby) R.string.group_cancel_body else R.string.group_exit_body)) },
        confirmButton = {
            TextAction(
                label = stringResource(if (cancelLobby) R.string.group_cancel_lobby else R.string.group_exit),
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                color = PeopleHubTheme.colors.err,
            )
        },
        dismissButton = { TextAction(stringResource(R.string.group_stay), onDismiss) },
    )
}
