package com.peoplehub.feature.games.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.peoplehub.core.domain.group.GroupPlayer
import com.peoplehub.core.domain.group.GroupResult
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.GoldDivider
import com.peoplehub.core.ui.components.TagChip
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R

/** Show the confirmed standings and private progress separately from the web stories. */
@Composable
internal fun GroupRecap(
    result: GroupResult,
    savedCount: Int,
    pendingCount: Int,
    skippedCardsCount: Int = 0,
    onRematch: (() -> Unit)? = null,
    onContinue: () -> Unit,
    test: Boolean = false,
) {
    val c = PeopleHubTheme.colors
    val space = PeopleHubTheme.spacing
    GroupPage {
        Column(Modifier.riseIn(), verticalArrangement = Arrangement.spacedBy(space.s)) {
            CapsLabel(stringResource(groupGames.getValue(result.game)))
            DisplayTitle(stringResource(R.string.group_ranking), style = MaterialTheme.typography.displayMedium)
            if (test) {
                // A test game is never imported: only the results, nothing to save or review.
                Text(stringResource(R.string.group_test_recap), style = MaterialTheme.typography.bodyMedium, color = c.text2)
            } else {
                Text(stringResource(R.string.group_saved, savedCount), style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
            if (!test && pendingCount > 0) {
                Text(stringResource(R.string.group_pending, pendingCount), style = MaterialTheme.typography.bodyMedium, color = c.text2)
            }
            if (skippedCardsCount > 0) {
                Text(
                    text = stringResource(R.string.group_skipped_cards, skippedCardsCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.warn,
                )
            }
        }
        VellutoButton(
            text =
                stringResource(
                    when {
                        test -> R.string.group_close
                        pendingCount > 0 -> R.string.group_review
                        else -> R.string.games_end_done
                    },
                ),
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth(),
        )
        if (onRematch != null) {
            VellutoButton(
                text = stringResource(R.string.group_rematch),
                onClick = onRematch,
                icon = VellutoIcons.Users,
                style = VellutoButtonStyle.Soft,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        GoldDivider(diamond = true)
        result.players.sortedBy { it.rank }.forEach { player ->
            GlassPanel(Modifier.fillMaxWidth().riseIn(player.rank.coerceAtMost(5))) {
                Row(
                    modifier = Modifier.padding(space.l),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space.m),
                ) {
                    Text(
                        text = player.rank.toString(),
                        style = PeopleHubTheme.type.kpiSmall,
                        color = if (player.rank == 1) c.accentText else c.text2,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(seatName(player.pid, player.name), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.group_answers, player.answers.size),
                            color = c.text2,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(stringResource(R.string.group_points, player.points), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/** Each decision applies to a single seat. A namesake in the next seat starts with a fresh form. */
@Composable
internal fun GroupImportScreen(
    player: GroupPlayer,
    result: GroupResult,
    gender: Gender?,
    people: List<Person>,
    onCreate: (String, Gender?) -> Unit,
    onLink: (Person) -> Unit,
    onSkip: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    key(result.endedAt, player.pid) {
        var creating by rememberSaveable { mutableStateOf(false) }
        var linking by rememberSaveable { mutableStateOf(false) }
        var skipping by rememberSaveable { mutableStateOf(false) }
        val name = seatName(player.pid, player.name)
        GroupPage {
            CapsLabel(stringResource(groupGames.getValue(result.game)), modifier = Modifier.riseIn())
            DisplayTitle(name, accent = player.name, style = MaterialTheme.typography.displayMedium, modifier = Modifier.riseIn(1))
            Text(stringResource(R.string.group_answers, player.answers.size), style = MaterialTheme.typography.titleMedium, color = c.text)
            Text(stringResource(R.string.group_import_help), style = MaterialTheme.typography.bodyMedium, color = c.text2)
            VellutoButton(
                text = stringResource(R.string.group_new_person),
                onClick = { creating = true },
                icon = VellutoIcons.UserPlus,
                modifier = Modifier.fillMaxWidth(),
            )
            VellutoButton(
                text = stringResource(R.string.group_link),
                onClick = { linking = true },
                enabled = people.isNotEmpty(),
                style = VellutoButtonStyle.Soft,
                modifier = Modifier.fillMaxWidth(),
            )
            TextAction(
                stringResource(R.string.games_skip),
                onClick = { skipping = true },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        if (creating) {
            ImportPersonDialog(player.name, gender, onDismiss = { creating = false }) { firstName, selected ->
                creating = false
                onCreate(firstName, selected)
            }
        }
        if (linking) {
            GroupPeoplePicker(people, 1, onDismiss = { linking = false }) {
                linking = false
                onLink(it.single())
            }
        }
        if (skipping) {
            AlertDialog(
                onDismissRequest = { skipping = false },
                title = { Text(stringResource(R.string.group_skip_title, name)) },
                text = { Text(stringResource(R.string.group_skip_body)) },
                confirmButton = {
                    TextAction(stringResource(R.string.games_skip), onClick = {
                        skipping = false
                        onSkip()
                    })
                },
                dismissButton = { TextAction(stringResource(R.string.group_back), onClick = { skipping = false }) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportPersonDialog(
    alias: String,
    gender: Gender?,
    onDismiss: () -> Unit,
    onCreate: (String, Gender?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(alias) }
    var selected by rememberSaveable { mutableStateOf(gender) }
    val space = PeopleHubTheme.spacing
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_new_person)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(space.m)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace('\n', ' ').replace('\r', ' ') },
                    label = { Text(stringResource(R.string.group_profile_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.group_gender))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(space.s), verticalArrangement = Arrangement.spacedBy(space.s)) {
                    TagChip(stringResource(R.string.group_unknown), selected == null, { selected = null })
                    TagChip(stringResource(R.string.games_gender_male), selected == Gender.MALE, { selected = Gender.MALE })
                    TagChip(stringResource(R.string.games_gender_female), selected == Gender.FEMALE, { selected = Gender.FEMALE })
                }
            }
        },
        confirmButton = {
            VellutoButton(
                text = stringResource(R.string.group_confirm),
                onClick = { onCreate(name.trim(), selected) },
                style = VellutoButtonStyle.Soft,
                enabled = name.isNotBlank(),
            )
        },
        dismissButton = { TextAction(stringResource(R.string.group_back), onDismiss) },
    )
}
