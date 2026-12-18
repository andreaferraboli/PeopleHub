package com.peoplehub.feature.games.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.group.GroupGuest
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.GoldDivider
import com.peoplehub.core.ui.components.SectionHeader
import com.peoplehub.core.ui.components.StepperRow
import com.peoplehub.core.ui.components.SwitchRow
import com.peoplehub.core.ui.components.TagChip
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.ui.GameArtwork
import com.peoplehub.feature.games.ui.GameEntries
import com.peoplehub.feature.games.ui.SpicyMode
import com.peoplehub.feature.games.ui.SpicyToggle
import com.peoplehub.core.domain.group.GroupSetup as GroupSetupState

private const val NAME_LIMIT = 32

internal val groupGames =
    mapOf(
        GameType.QUESTO_QUELLO to R.string.games_name_questo_quello,
        GameType.INDIZI to R.string.group_clues,
        GameType.REGALI to R.string.group_gifts,
        GameType.PRIORITA to R.string.group_priorities,
        GameType.PIU_MENO to R.string.group_scale,
    )

/** Shared insets for the native steps inside the games stage. */
@Composable
internal fun GroupPage(content: @Composable ColumnScope.() -> Unit) {
    val space = PeopleHubTheme.spacing
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = space.heroInset, end = space.heroInset, top = space.m, bottom = VellutoElevation.GlowRoom),
        verticalArrangement = Arrangement.spacedBy(space.l),
        content = content,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupSetup(
    setup: GroupSetupState,
    people: List<Person>,
    maxRounds: Int,
    spicyCount: Int,
    onChange: (GroupSetupState) -> Unit,
    onCreate: () -> Unit,
    rematch: Boolean = false,
    onCreateTest: (Int) -> Unit = {},
) {
    val c = PeopleHubTheme.colors
    val space = PeopleHubTheme.spacing
    // A test rematch: the bots and the testers keep their seats, nothing to edit in the roster.
    val test = setup.testBots > 0
    GroupPage {
        Column(Modifier.riseIn(), verticalArrangement = Arrangement.spacedBy(space.s)) {
            GameArtwork(
                artwork = GameEntries.first { it.type == setup.game }.artwork,
                modifier = Modifier.fillMaxWidth().height(116.dp).clip(VellutoShapes.CardLarge),
            )
            DisplayTitle(stringResource(R.string.games_hub_decks), style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.group_rules), color = c.text2, style = MaterialTheme.typography.bodyMedium)
            if (rematch) {
                Text(stringResource(R.string.group_rematch_hint), color = c.accentText, style = MaterialTheme.typography.bodyMedium)
            }
            if (test) {
                GroupTestBadge()
                Text(
                    text = stringResource(R.string.group_test_rematch, setup.testBots),
                    color = c.text2,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        FlowRow(
            modifier = Modifier.riseIn(1),
            horizontalArrangement = Arrangement.spacedBy(space.s),
            verticalArrangement = Arrangement.spacedBy(space.s),
        ) {
            GroupSetupState.games.forEach { game ->
                val title = groupGames.getValue(game)
                TagChip(label = stringResource(title), selected = game == setup.game, onClick = { onChange(setup.copy(game = game)) })
            }
        }
        StepperRow(
            label = stringResource(R.string.group_rounds),
            value = setup.roundCount.toString(),
            onDecrement = { onChange(setup.copy(roundCount = setup.roundCount - 1)) },
            onIncrement = { onChange(setup.copy(roundCount = setup.roundCount + 1)) },
            decrementLabel = stringResource(R.string.group_round_less),
            incrementLabel = stringResource(R.string.group_round_more),
            minusIcon = VellutoIcons.Minus,
            plusIcon = VellutoIcons.Plus,
            canDecrement = setup.roundCount > 1,
            canIncrement = setup.roundCount < maxRounds,
            modifier = Modifier.riseIn(2),
        )
        val spicyMode = SpicyMode.of(setup.spicy, setup.spicyOnly)
        SpicyToggle(
            mode = spicyMode,
            onSelect = { onChange(setup.copy(spicy = it.spicy, spicyOnly = it.only)) },
            modifier = Modifier.riseIn(2),
            onlyAvailable = spicyCount > 0,
            note =
                if (spicyMode.only && spicyCount < GroupSetupState.ROUND_LIMIT) {
                    pluralStringResource(R.plurals.games_spicy_only_available, spicyCount, spicyCount)
                } else {
                    null
                },
        )
        if (!test) {
            GlassPanel(Modifier.riseIn(3)) {
                SwitchRow(
                    label = stringResource(R.string.group_open_join),
                    supporting = stringResource(R.string.group_open_join_hint),
                    checked = setup.openJoin,
                    onCheckedChange = { onChange(setup.copy(openJoin = it)) },
                    modifier = Modifier.padding(horizontal = space.ml, vertical = space.s),
                )
            }
            GuestList(setup.guests, people) { onChange(setup.copy(guests = it)) }
        }
        val hasEntry = setup.openJoin || setup.guests.isNotEmpty()
        if (!hasEntry) Text(stringResource(R.string.group_need_guest), color = c.warn)
        if (maxRounds == 0) Text(stringResource(R.string.games_no_cards), color = c.warn)
        Text(stringResource(R.string.group_privacy), color = c.text2, style = MaterialTheme.typography.bodySmall)
        VellutoButton(
            text = stringResource(R.string.group_create),
            onClick = onCreate,
            enabled = hasEntry && setup.roundCount in 1..maxRounds,
            breathing = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!rematch) TestGameStarter(enabled = setup.roundCount in 1..maxRounds, onCreateTest = onCreateTest)
    }
}

/** A test game with bots: same game, rounds and spicy options as above, only the number of bots to pick. */
@Composable
private fun TestGameStarter(
    enabled: Boolean,
    onCreateTest: (Int) -> Unit,
) {
    var bots by rememberSaveable { mutableStateOf(GroupSetupState.DEFAULT_BOTS) }
    val space = PeopleHubTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(space.s)) {
        GoldDivider()
        Text(stringResource(R.string.group_test_hint), color = PeopleHubTheme.colors.text2, style = MaterialTheme.typography.bodySmall)
        StepperRow(
            label = stringResource(R.string.group_test_bots),
            value = bots.toString(),
            onDecrement = { bots = (bots - 1).coerceAtLeast(1) },
            onIncrement = { bots = (bots + 1).coerceAtMost(GroupSetupState.BOT_LIMIT) },
            decrementLabel = stringResource(R.string.group_test_bot_less),
            incrementLabel = stringResource(R.string.group_test_bot_more),
            minusIcon = VellutoIcons.Minus,
            plusIcon = VellutoIcons.Plus,
            canDecrement = bots > 1,
            canIncrement = bots < GroupSetupState.BOT_LIMIT,
        )
        VellutoButton(
            text = stringResource(R.string.group_test_create),
            onClick = { onCreateTest(bots) },
            enabled = enabled,
            style = VellutoButtonStyle.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GuestList(
    guests: List<GroupGuest>,
    people: List<Person>,
    onChange: (List<GroupGuest>) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val space = PeopleHubTheme.spacing
    val linked = guests.mapNotNull { it.personId }.toSet()
    val available = people.filterNot { it.id in linked }
    Column(Modifier.riseIn(4), verticalArrangement = Arrangement.spacedBy(space.s)) {
        SectionHeader(
            title = stringResource(R.string.group_players),
            count = stringResource(R.string.group_capacity, guests.size + 1),
        )
        Text(stringResource(R.string.group_host), style = MaterialTheme.typography.titleMedium, color = PeopleHubTheme.colors.accentText)
        guests.forEachIndexed { index, guest ->
            val seat = stringResource(R.string.group_seat, guest.name, index + 1)
            val linkedName = people.find { it.id == guest.personId }?.fullName
            GlassPanel {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(space.m),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space.s),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(seat, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = linkedName?.let { stringResource(R.string.group_linked, it) } ?: stringResource(R.string.group_unlinked),
                            color = PeopleHubTheme.colors.text2,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    GlassIconButton(VellutoIcons.Pencil, stringResource(R.string.group_edit_name, seat), { editing = index })
                    GlassIconButton(VellutoIcons.X, stringResource(R.string.group_remove, seat), {
                        onChange(guests.filterIndexed { i, _ -> i != index })
                    })
                }
            }
        }
        if (guests.size < GroupSetupState.GUEST_LIMIT) {
            VellutoButton(
                text = stringResource(R.string.group_add_people),
                icon = VellutoIcons.Users,
                onClick = { picking = true },
                enabled = available.isNotEmpty(),
                style = VellutoButtonStyle.Soft,
                modifier = Modifier.fillMaxWidth(),
            )
            VellutoButton(
                text = stringResource(R.string.group_add_name),
                icon = VellutoIcons.Plus,
                onClick = { editing = guests.size },
                style = VellutoButtonStyle.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (picking) {
        GroupPeoplePicker(available, GroupSetupState.GUEST_LIMIT - guests.size, onDismiss = { picking = false }) { chosen ->
            picking = false
            onChange(guests + chosen.map { GroupGuest(it.defaultAlias(), it.id, it.gender) })
        }
    }
    editing?.let { index ->
        val original = guests.getOrNull(index)
        GuestEditor(
            guest = original,
            people = people.filter { it.id !in linked || it.id == original?.personId },
            onDismiss = { editing = null },
            onSave = { updated ->
                editing = null
                onChange(if (original == null) guests + updated else guests.mapIndexed { i, old -> if (i == index) updated else old })
            },
        )
    }
}

// PeopleHub stores nicknames in firstName. Keep the surname private unless firstName is blank.
private fun Person.defaultAlias(): String = sanitizeAlias(firstName.ifBlank { fullName }).trim()

private fun sanitizeAlias(raw: String): String {
    val singleLine = raw.replace('\n', ' ').replace('\r', ' ')
    val count = singleLine.codePointCount(0, singleLine.length)
    return if (count <= NAME_LIMIT) singleLine else singleLine.take(singleLine.offsetByCodePoints(0, NAME_LIMIT))
}

@Composable
private fun GuestEditor(
    guest: GroupGuest?,
    people: List<Person>,
    onDismiss: () -> Unit,
    onSave: (GroupGuest) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(guest?.name.orEmpty()) }
    var selected by rememberSaveable { mutableStateOf(guest?.personId) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val person = people.find { it.id == selected }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_name)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.s),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = sanitizeAlias(it) },
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.group_name_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (person != null) {
                    Text(stringResource(R.string.group_linked, person.fullName))
                    TextAction(stringResource(R.string.group_unlink), onClick = { selected = null })
                } else {
                    VellutoButton(
                        text = stringResource(R.string.group_link),
                        onClick = { picking = true },
                        style = VellutoButtonStyle.Soft,
                        enabled = people.isNotEmpty(),
                    )
                }
            }
        },
        confirmButton = {
            VellutoButton(
                text = stringResource(R.string.group_confirm),
                // A rematch guest keeps their seat when only the name or the link changes.
                onClick = { onSave(GroupGuest(name.trim(), person?.id, person?.gender, guest?.pid)) },
                style = VellutoButtonStyle.Soft,
                enabled = name.isNotBlank(),
            )
        },
        dismissButton = { TextAction(stringResource(R.string.group_back), onDismiss) },
    )
    if (picking) {
        GroupPeoplePicker(people, 1, onDismiss = { picking = false }) { chosen ->
            picking = false
            selected = chosen.single().id
            if (name.isBlank()) name = chosen.single().defaultAlias()
        }
    }
}
