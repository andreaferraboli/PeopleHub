package com.peoplehub.feature.games.group

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.peoplehub.core.domain.group.GroupRecovery
import com.peoplehub.core.domain.repository.GroupGameRepository
import com.peoplehub.core.domain.usecase.ObserveAccountUseCase
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.feature.games.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Check private links at sign-in even if the owner never reopens Games. */
@HiltViewModel
internal class GroupRecoveryViewModel
    @Inject
    constructor(
        observeAccount: ObserveAccountUseCase,
        games: GroupGameRepository,
    ) : ViewModel() {
        private val current = MutableStateFlow<UiState<GroupRecovery>>(UiState.Loading)
        val state: StateFlow<UiState<GroupRecovery>> = current.asStateFlow()

        init {
            viewModelScope.launch {
                observeAccount().map { it?.uid }.distinctUntilChanged().collectLatest { uid ->
                    dismiss()
                    if (uid != null) {
                        val recovery =
                            // Opening Group play retries the scan and surfaces any error.
                            runCatching { withTimeoutOrNull(30_000L) { games.recover() } }
                                .onFailure { if (it is CancellationException || it !is Exception) throw it }
                                .getOrNull()
                        if (recovery != null && (recovery.expired || recovery.session?.ownerUid == uid)) {
                            current.value = UiState.Success(recovery)
                        }
                    }
                }
            }
        }

        fun dismiss() {
            current.value = UiState.Empty
        }
    }

/** Offer recovery without navigating away from the screen the owner opened. */
@Composable
fun GroupRecoveryPrompt(inGroup: Boolean, onResume: () -> Unit) {
    val model: GroupRecoveryViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    UiStateContent(state = state, loadingContent = {}, emptyContent = {}, errorContent = {}) { result ->
        if (inGroup && !result.expired) {
            LaunchedEffect(result) { model.dismiss() }
        } else {
            val canResume = !inGroup && result.session != null
            AlertDialog(
                onDismissRequest = model::dismiss,
                title = { Text(stringResource(R.string.group_title)) },
                text = { Text(stringResource(if (result.expired) R.string.group_expired else R.string.group_interrupted)) },
                confirmButton = {
                    if (canResume) {
                        TextAction(stringResource(R.string.group_resume), onClick = {
                            model.dismiss()
                            onResume()
                        })
                    } else {
                        TextAction(stringResource(R.string.group_close), model::dismiss)
                    }
                },
                dismissButton = {
                    if (canResume) {
                        TextAction(
                            stringResource(if (result.expired) R.string.group_close else R.string.group_later),
                            model::dismiss,
                        )
                    }
                },
            )
        }
    }
}
