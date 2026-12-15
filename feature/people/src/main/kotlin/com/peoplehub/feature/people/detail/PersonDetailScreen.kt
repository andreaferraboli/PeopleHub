package com.peoplehub.feature.people.detail

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.CheckInStatus
import com.peoplehub.core.domain.model.CheckInThreshold
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.model.OutingTimes
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.UpcomingBirthday
import com.peoplehub.core.domain.person.PersonMatch
import com.peoplehub.core.domain.person.PersonSection
import com.peoplehub.core.domain.util.DateCalculations
import com.peoplehub.core.ui.components.AmbientGlow
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.components.CheckInStatusBadge
import com.peoplehub.core.ui.components.DateTile
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.EmptyView
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.Hairline
import com.peoplehub.core.ui.components.OutingTimeFields
import com.peoplehub.core.ui.components.PeopleHubTopBar
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.SegmentedPill
import com.peoplehub.core.ui.components.SettingsCard
import com.peoplehub.core.ui.components.StatusPill
import com.peoplehub.core.ui.components.SurfaceCard
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.ToggleChip
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.components.VellutoBackground
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.components.outingTimeRangeLabel
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.core.ui.theme.statusColorsFor
import com.peoplehub.core.ui.util.RelativeTime
import com.peoplehub.feature.people.R
import com.peoplehub.feature.people.outingSaveErrorMessage
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val BirthdayFormatter = DateTimeFormatter.ofPattern("MMMM d")
private val MonthFormatter = DateTimeFormatter.ofPattern("MMM")
private val HistoryCaptionFormatter = DateTimeFormatter.ofPattern("EEEE • yyyy • HH:mm")
private val HistoryDayFormatter = DateTimeFormatter.ofPattern("EEEE • yyyy")

/** Names up to this length get the big display serif; longer ones drop to the cover size. */
private const val DISPLAY_NAME_MAX_LENGTH = 14

/** Entrance cascade indices are capped here so deep list rows do not replay a long delay. */
private const val MAX_RISE_INDEX = 6

/** Cascade slot of the "play" pill: it arrives right after "I saw them today" (slot 1). */
private const val PLAY_RISE_INDEX = 2

/** Scale the "play" pill pops in from, as the accent FAB does. */
private const val PLAY_POP_FROM = 0.8f

private fun LocalDate.monthLabel(): String = format(MonthFormatter).trimEnd('.')

private fun LocalDateTime.monthLabel(): String = format(MonthFormatter).trimEnd('.')

/** Builds a safe, lowercase JSON filename from a person's name (e.g. "Eleanor Vance" → "eleanor-vance.json"). */
private fun suggestedExportName(fullName: String): String {
    val slug =
        fullName
            .trim()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "person" }
    return "$slug.json"
}

/** Tabbed detail screen for a single person (Info / Check-in / Related). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onEventClick: (String) -> Unit,
    onAddReminder: (String) -> Unit,
    onEditReminder: (String) -> Unit,
    onPlayGames: (String) -> Unit,
    onWrapped: (String) -> Unit,
    viewModel: PersonDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query = viewModel.searchQuery.collectAsStateWithLifecycle().value
    BackHandler(enabled = query != null) { viewModel.onSearchQuery(null) }
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val importMessage by viewModel.importMessage.collectAsStateWithLifecycle()
    val checkInError by viewModel.checkInError.collectAsStateWithLifecycle()
    val checkInErrorText = checkInError?.let { outingSaveErrorMessage(it) }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PeopleHubTheme.colors

    LaunchedEffect(closed) {
        if (closed) onBack()
    }
    LaunchedEffect(importMessage) {
        val message = importMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.onImportMessageShown()
        }
    }
    LaunchedEffect(checkInError) {
        if (checkInErrorText != null) {
            snackbarHostState.showSnackbar(checkInErrorText)
            viewModel.onCheckInErrorShown()
        }
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }

    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val json =
                    runCatching {
                        context.contentResolver
                            .openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                    }.getOrNull()
                if (json != null) pendingImportJson = json
            }
        }

    val exportData = (state as? UiState.Success)?.data
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val data = exportData
            if (uri != null && data != null) {
                val written =
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            output.write(viewModel.exportJson(data.person, data.history).toByteArray())
                        }
                    }.isSuccess
                viewModel.onExported(written, data.person.fullName)
            }
        }

    VellutoBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                if (query != null && exportData != null) {
                    ProfileSearchBar(query, viewModel::onSearchQuery)
                } else {
                    ProfileTopBar(
                        person = exportData?.person,
                        onBack = onBack,
                        onSearch = { viewModel.onSearchQuery("") },
                        onWrapped = onWrapped,
                        onEdit = onEdit,
                        onImport = { importLauncher.launch(arrayOf("application/json")) },
                        onExport = { exportLauncher.launch(suggestedExportName(it.fullName)) },
                        onDelete = { showDeleteDialog = true },
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            UiStateContent(state = state) { data ->
                PersonDetailContent(
                    data = data,
                    searchState = if (query != null) viewModel.searchResults.collectAsStateWithLifecycle().value else null,
                    onCloseSearch = { viewModel.onSearchQuery(null) },
                    modifier = Modifier.padding(innerPadding),
                    onCheckIn = viewModel::onCheckIn,
                    isCheckInValid = viewModel::isCheckInValid,
                    onEditCheckIn = viewModel::onEditCheckIn,
                    onDeleteCheckIns = viewModel::onDeleteCheckIns,
                    onAppendNote = viewModel::onAppendNote,
                    onEventClick = onEventClick,
                    onAddReminder = onAddReminder,
                    onEditReminder = onEditReminder,
                    onPlayGames = onPlayGames,
                )
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.detail_delete_title)) },
            text = { Text(stringResource(R.string.detail_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.onDelete()
                }) { Text(stringResource(R.string.detail_delete), color = c.err) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val pendingJson = pendingImportJson
    if (pendingJson != null) {
        val personName =
            (state as? UiState.Success)
                ?.data
                ?.person
                ?.fullName
                .orEmpty()
        AlertDialog(
            onDismissRequest = { pendingImportJson = null },
            title = { Text(stringResource(R.string.detail_import_json_title)) },
            text = { Text(stringResource(R.string.detail_import_json_message, personName)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImportJson = null
                    viewModel.onImportJson(pendingJson)
                }) { Text(stringResource(R.string.detail_import_json_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportJson = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileTopBar(
    person: Person?,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onWrapped: (String) -> Unit,
    onEdit: (String) -> Unit,
    onImport: () -> Unit,
    onExport: (Person) -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    var expanded by remember { mutableStateOf(false) }
    PeopleHubTopBar(
        title = "",
        navigationIcon = {
            GlassIconButton(
                icon = VellutoIcons.ArrowLeft,
                description = stringResource(R.string.action_back),
                onClick = onBack,
                modifier = Modifier.padding(start = spacing.s),
            )
        },
        actions = {
            if (person != null) {
                Row(Modifier.padding(end = spacing.s), horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                    GlassIconButton(VellutoIcons.Search, stringResource(R.string.detail_search), onSearch)
                    GlassIconButton(VellutoIcons.ChartNoAxesColumn, stringResource(R.string.detail_stats), { onWrapped(person.id) })
                    GlassIconButton(VellutoIcons.Pencil, stringResource(R.string.detail_edit), { onEdit(person.id) })
                    Box {
                        GlassIconButton(VellutoIcons.MoreVertical, stringResource(R.string.detail_more), { expanded = true })
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.detail_import_json)) },
                                leadingIcon = { Icon(VellutoIcons.Download, null) },
                                onClick = {
                                    expanded = false
                                    onImport()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.detail_export_json)) },
                                leadingIcon = { Icon(VellutoIcons.Upload, null) },
                                onClick = {
                                    expanded = false
                                    onExport(person)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.detail_delete), color = PeopleHubTheme.colors.err) },
                                leadingIcon = { Icon(VellutoIcons.Trash2, null, tint = PeopleHubTheme.colors.err) },
                                onClick = {
                                    expanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}

/**
 * The stateless body of the person detail screen: the portrait hero, the "I saw them today" and
 * "play" actions, the segmented tab switch and the selected tab. Only local UI state (tab, open dialogs) lives here.
 */
@Composable
internal fun PersonDetailContent(
    data: PersonDetailData,
    onCheckIn: (String?, LocalDate, LocalDate, OutingTimes?) -> Unit,
    isCheckInValid: (LocalDate, LocalDate, OutingTimes?) -> Boolean,
    onEditCheckIn: (CheckIn, String?, LocalDate, OutingTimes?) -> Unit,
    onDeleteCheckIns: (List<String>) -> Unit,
    onAppendNote: (String) -> Unit,
    onEventClick: (String) -> Unit,
    onAddReminder: (String) -> Unit,
    onEditReminder: (String) -> Unit,
    onPlayGames: (String) -> Unit,
    modifier: Modifier = Modifier,
    searchState: UiState<List<PersonMatch>>? = null,
    onCloseSearch: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    var targetKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showCheckInDialog by remember { mutableStateOf(false) }
    var showAppendNoteDialog by remember { mutableStateOf(false) }
    val history = remember { CheckInHistoryState() }
    history.prune(data.history.map { it.id }.toSet())
    val spacing = PeopleHubTheme.spacing

    if (searchState != null) {
        ProfileSearchResults(searchState, modifier) { match ->
            onCloseSearch()
            history.clearSelection()
            when (match.section) {
                PersonSection.EVENTS -> onEventClick(match.id)
                PersonSection.REMINDERS -> onEditReminder(match.id)
                else -> {
                    selectedTab = if (match.section == PersonSection.OUTINGS) 1 else 0
                    targetKey = match.rowKey()
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Pinned above the page while picking check-ins, so the count and the delete action stay
        // reachable however far down the history the user has scrolled.
        if (history.selectionMode) {
            SelectionBar(
                count = history.selectedIds.size,
                onDelete = { if (history.selectedIds.isNotEmpty()) history.pendingDelete = history.selectedIds.toList() },
                onCancel = history::clearSelection,
            )
        }
        // One list for the whole page: the hero, the action and the tab switch scroll away with the
        // tab's content, instead of the content scrolling inside the space left under them.
        DetailList(
            state = listState,
            targetKey = targetKey,
            onTargetHandled = { targetKey = null },
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            item(key = HERO_KEY) { DetailHero(data = data, modifier = Modifier.riseIn(0)) }
            item(key = "seen-today") {
                // Both pills share the row's height, so the soft "play" one lines up with the taller
                // primary "I saw them today" even when its label wraps.
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .padding(horizontal = spacing.gutter, vertical = spacing.m),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VellutoButton(
                        text = stringResource(R.string.detail_seen_today_button, data.person.firstName),
                        onClick = { showCheckInDialog = true },
                        icon = VellutoIcons.Check,
                        breathing = data.status == CheckInStatus.OVERDUE,
                        modifier = Modifier.weight(1f).riseIn(1),
                    )
                    PlayGamesButton(
                        onClick = { onPlayGames(data.person.id) },
                        modifier = Modifier.fillMaxHeight().riseIn(PLAY_RISE_INDEX),
                    )
                }
            }
            item(key = "tabs") {
                SegmentedPill(
                    options = detailTabs().map { stringResource(it) },
                    selectedIndex = selectedTab,
                    onSelect = {
                        selectedTab = it
                        history.clearSelection()
                    },
                    modifier =
                        Modifier
                            .padding(horizontal = spacing.gutter)
                            .padding(bottom = spacing.xs)
                            .riseIn(2),
                )
            }
            when (selectedTab) {
                0 -> infoTabItems(data, onAddNote = { showAppendNoteDialog = true })
                1 -> checkInTabItems(data, history)
                2 -> relatedTabItems(data, onEventClick)
                else ->
                    remindersTabItems(
                        data = data,
                        onAddReminder = { onAddReminder(data.person.id) },
                        onEditReminder = onEditReminder,
                    )
            }
        }
    }

    if (showCheckInDialog) {
        CheckInDialog(
            personName = data.person.firstName,
            onConfirm = { note, start, end, times ->
                showCheckInDialog = false
                onCheckIn(note, start, end, times)
            },
            isValid = isCheckInValid,
            onDismiss = { showCheckInDialog = false },
        )
    }

    if (showAppendNoteDialog) {
        AppendNoteDialog(
            onConfirm = { phrase ->
                showAppendNoteDialog = false
                onAppendNote(phrase)
            },
            onDismiss = { showAppendNoteDialog = false },
        )
    }

    history.editing?.let { checkIn ->
        CheckInEditDialog(
            checkIn = checkIn,
            zone = data.zone,
            onSave = { note, date, times ->
                history.editing = null
                onEditCheckIn(checkIn, note, date, times)
            },
            onDelete = {
                history.editing = null
                history.pendingDelete = listOf(checkIn.id)
            },
            onDismiss = { history.editing = null },
        )
    }

    history.pendingDelete?.let { ids ->
        AlertDialog(
            onDismissRequest = { history.pendingDelete = null },
            title = { Text(stringResource(R.string.checkin_delete_title)) },
            text = { Text(stringResource(R.string.checkin_delete_message, ids.size)) },
            confirmButton = {
                TextButton(onClick = {
                    history.pendingDelete = null
                    history.clearSelection()
                    onDeleteCheckIns(ids)
                }) { Text(stringResource(R.string.checkin_delete_confirm), color = PeopleHubTheme.colors.err) }
            },
            dismissButton = {
                TextButton(onClick = { history.pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/**
 * The "play" pill beside "I saw them today": a soft accent button (the primary gold stays with the
 * check-in) that arrives next in the hero cascade and pops in like the accent FAB. With animations
 * removed it renders directly at full size.
 */
@Composable
private fun PlayGamesButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = PeopleHubTheme.motion
    val pop = remember { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduced) {
            pop.animateTo(
                targetValue = 1f,
                animationSpec =
                    tween(
                        durationMillis = motion.popMillis,
                        delayMillis = PLAY_RISE_INDEX * motion.staggerMillis,
                        easing = motion.easing,
                    ),
            )
        }
    }
    VellutoButton(
        text = stringResource(R.string.detail_play_games),
        onClick = onClick,
        style = VellutoButtonStyle.Soft,
        icon = VellutoIcons.Sparkle,
        modifier =
            modifier.graphicsLayer {
                val scale = PLAY_POP_FROM + (1f - PLAY_POP_FROM) * pop.value
                scaleX = scale
                scaleY = scale
            },
    )
}

/**
 * The check-in tab's local UI state: the multi-select (ids, so it survives a reload of the history),
 * the row being edited and the ids awaiting the delete confirmation. It lives with the page, not with
 * the tab, because the tab is now a run of items in the page's list and its dialogs sit beside it.
 */
@Stable
private class CheckInHistoryState {
    var selectionMode by mutableStateOf(false)
    var selectedIds by mutableStateOf(emptySet<String>())
    var editing by mutableStateOf<CheckIn?>(null)
    var pendingDelete by mutableStateOf<List<String>?>(null)

    fun clearSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    fun toggle(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    /** Drops ids that no longer exist (e.g. after a deletion) and leaves selection mode once empty. */
    fun prune(existing: Set<String>) {
        if (selectedIds.any { it !in existing }) {
            selectedIds = selectedIds intersect existing
        }
        if (selectionMode && selectedIds.isEmpty()) {
            selectionMode = false
        }
    }
}

/**
 * Spacing of one item of a tab inside the page's list: gutter at the sides and a gap above it, wide
 * for the first item under the tab switch and for the Info tab's cards ([wide]), tight between rows.
 */
@Composable
private fun Modifier.tabItem(
    first: Boolean = false,
    wide: Boolean = false,
): Modifier {
    val spacing = PeopleHubTheme.spacing
    return padding(horizontal = spacing.gutter).padding(top = if (first || wide) spacing.ml else spacing.sm)
}

/**
 * The portrait hero: a large avatar ringed in the check-in status colour (gold for family) on a soft
 * accent glow, the name as a two-tone serif title (surname in italic accent), tags and the status pill.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHero(
    data: PersonDetailData,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val person = data.person
    val status = statusColorsFor(data.status)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.heroInset, vertical = spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            AmbientGlow(size = 220.dp, strong = false, modifier = Modifier.matchParentSize())
            PersonAvatar(
                initials = person.initials,
                photoPath = person.photoPath,
                size = 112.dp,
                ringColor = if (person.isFamily) c.accent else status.ring,
                ringGlow = if (person.isFamily) c.glowSoft else Color.Transparent,
            )
        }
        val nameStyle =
            if (person.fullName.length <= DISPLAY_NAME_MAX_LENGTH) {
                MaterialTheme.typography.displayMedium
            } else {
                MaterialTheme.typography.headlineLarge
            }
        // An empty accent leaves the title plain: a lone first name is not split in two.
        DisplayTitle(
            text = person.fullName,
            accent = person.lastName.trim(),
            style = nameStyle.copy(textAlign = TextAlign.Center),
            modifier = Modifier.padding(top = spacing.l),
        )
        if (person.tags.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                person.tags.take(MAX_VISIBLE_TAGS).forEach { tag -> CategoryChip(label = tag) }
                val extra = person.tags.size - MAX_VISIBLE_TAGS
                if (extra > 0) CategoryChip(label = stringResource(R.string.detail_more_tags, extra))
            }
        }
        if (person.isFamily) {
            StatusPill(
                label = stringResource(R.string.label_family),
                content = c.accentOnSoft,
                container = c.accentSoft,
                icon = VellutoIcons.Heart,
                border = c.accentEdge,
                modifier = Modifier.padding(top = spacing.m),
            )
        } else {
            CheckInStatusBadge(
                label = RelativeTime.seenLabel(data.daysSince),
                status = data.status,
                modifier = Modifier.padding(top = spacing.m),
            )
        }
    }
}

private const val MAX_VISIBLE_TAGS = 3
private const val HERO_KEY = "hero"
private const val NOTES_KEY = "notes"
private const val INTERESTS_KEY = "interests"

private fun checkInKey(id: String): String = "check-in-$id"

private fun PersonMatch.rowKey(): String =
    when (section) {
        PersonSection.OUTINGS -> checkInKey(id)
        PersonSection.NOTES -> NOTES_KEY
        PersonSection.INTERESTS -> INTERESTS_KEY
        else -> HERO_KEY
    }

// The LazyColumn and search navigation use the same ordered rows, including off-screen items.
private class DetailRow(val key: String, val content: @Composable () -> Unit)

@Composable
private fun DetailList(
    state: LazyListState,
    targetKey: String?,
    onTargetHandled: () -> Unit,
    modifier: Modifier,
    content: MutableList<DetailRow>.() -> Unit,
) {
    val rows = buildList(content)
    LaunchedEffect(targetKey) {
        if (targetKey != null) {
            val index = rows.indexOfFirst { it.key == targetKey }
            if (index >= 0) state.scrollToItem(index)
            onTargetHandled()
        }
    }
    LazyColumn(
        state = state,
        modifier = modifier,
        contentPadding = PaddingValues(bottom = PeopleHubTheme.spacing.section),
    ) {
        items(rows, key = { it.key }) { row -> row.content() }
    }
}

private fun MutableList<DetailRow>.item(key: String, content: @Composable () -> Unit) {
    add(DetailRow(key, content))
}

private fun <T> MutableList<DetailRow>.itemsIndexed(items: List<T>, key: (Int, T) -> String, content: @Composable (Int, T) -> Unit) {
    items.forEachIndexed { index, value -> item(key(index, value)) { content(index, value) } }
}

/** The Info tab: next birthday, interests and notes, as items of the page's list. */
private fun MutableList<DetailRow>.infoTabItems(
    data: PersonDetailData,
    onAddNote: () -> Unit,
) {
    data.nextBirthday?.let { birthday ->
        item(key = "birthday") {
            val c = PeopleHubTheme.colors
            val spacing = PeopleHubTheme.spacing
            SettingsCard(
                title = stringResource(R.string.detail_birthday),
                icon = VellutoIcons.Cake,
                modifier = Modifier.tabItem(wide = true).riseIn(3),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.ml),
                ) {
                    DateTile(
                        month = birthday.birthday.monthLabel(),
                        day = birthday.birthday.dayOfMonth.toString(),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                        Text(
                            text = birthday.birthday.format(BirthdayFormatter),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.text,
                        )
                        birthday.turningAge?.let { age ->
                            Text(
                                text = stringResource(R.string.detail_turns, age),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.text2,
                            )
                        }
                    }
                }
            }
        }
    }
    if (data.person.interests.isNotEmpty()) {
        item(key = INTERESTS_KEY) {
            SettingsCard(
                title = stringResource(R.string.detail_interests),
                icon = VellutoIcons.Sparkles,
                modifier = Modifier.tabItem(wide = true).riseIn(4),
            ) {
                Column {
                    data.person.interests.forEachIndexed { index, interest ->
                        if (index > 0) Hairline()
                        InterestRow(interest)
                    }
                }
            }
        }
    }
    item(key = NOTES_KEY) {
        val c = PeopleHubTheme.colors
        SettingsCard(
            title = stringResource(R.string.detail_notes),
            icon = VellutoIcons.Pencil,
            modifier = Modifier.tabItem(wide = true).riseIn(5),
        ) {
            if (data.person.notes.isNotBlank()) {
                Text(data.person.notes, style = MaterialTheme.typography.bodyLarge, color = c.text)
            } else {
                Text(
                    text = stringResource(R.string.detail_notes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text2,
                )
            }
            VellutoButton(
                text = stringResource(R.string.detail_add_note),
                onClick = onAddNote,
                style = VellutoButtonStyle.Soft,
                icon = VellutoIcons.Plus,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun InterestRow(interest: Interest) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.m),
    ) {
        Text(
            text = interest.key,
            style = MaterialTheme.typography.bodyMedium,
            color = c.text2,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = interest.value,
            style = MaterialTheme.typography.bodyLarge,
            color = c.text,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The Check-in tab: the cadence panel, then the history, one row per check-in (tap to edit, long press to select). */
private fun MutableList<DetailRow>.checkInTabItems(
    data: PersonDetailData,
    history: CheckInHistoryState,
) {
    item(key = "cadence") { CadencePanel(data, Modifier.tabItem(first = true).riseIn(3)) }
    if (data.history.isEmpty()) {
        item(key = "history-empty") {
            EmptyView(
                title = stringResource(R.string.detail_history_empty_title),
                description = stringResource(R.string.detail_history_empty_desc),
                icon = VellutoIcons.CalendarX,
                modifier = Modifier.tabItem(),
            )
        }
    } else {
        itemsIndexed(data.history, key = { _, checkIn -> checkInKey(checkIn.id) }) { index, checkIn ->
            CheckInRow(
                checkIn = checkIn,
                zone = data.zone,
                gap = data.gaps[checkIn.id],
                selectionMode = history.selectionMode,
                selected = checkIn.id in history.selectedIds,
                onClick = {
                    if (history.selectionMode) {
                        history.toggle(checkIn.id)
                    } else {
                        history.editing = checkIn
                    }
                },
                onLongClick = {
                    history.selectionMode = true
                    history.selectedIds = history.selectedIds + checkIn.id
                },
                modifier = Modifier.tabItem().riseIn((index + 4).coerceAtMost(MAX_RISE_INDEX + 2)),
            )
        }
    }
}

/** The multi-select toolbar: a glass pill with the count, a cancel link and the delete action. */
@Composable
private fun SelectionBar(
    count: Int,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    GlassPanel(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.gutter, vertical = spacing.s),
        shape = VellutoShapes.Pill,
        shadow = null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = spacing.xl, end = spacing.xs, top = spacing.xxs, bottom = spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                text = stringResource(R.string.checkin_selected_count, count),
                style = MaterialTheme.typography.labelLarge,
                color = c.text,
                modifier = Modifier.weight(1f),
            )
            TextAction(label = stringResource(R.string.action_cancel), onClick = onCancel)
            GlassIconButton(
                icon = VellutoIcons.Trash2,
                description = stringResource(R.string.checkin_delete_selected),
                onClick = onDelete,
                tint = c.err,
            )
        }
    }
}

@Composable
private fun CadencePanel(
    data: PersonDetailData,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    SettingsCard(
        title = stringResource(R.string.detail_cadence),
        icon = VellutoIcons.Clock,
        modifier = modifier.padding(bottom = spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.detail_cadence_value, data.threshold.warningDays, data.threshold.criticalDays),
                style = MaterialTheme.typography.bodyMedium,
                color = c.text,
                modifier = Modifier.weight(1f),
            )
            if (data.isCustomThreshold) {
                StatusPill(
                    label = stringResource(R.string.detail_cadence_custom),
                    content = c.accentOnSoft,
                    container = c.accentSoft,
                    border = c.accentEdge,
                    dot = false,
                )
            } else {
                CategoryChip(label = stringResource(R.string.detail_cadence_default))
            }
        }
    }
}

/** One meetup of the person's own history: date tile, weekday/year/time caption and the note. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CheckInRow(
    checkIn: CheckIn,
    zone: ZoneId,
    gap: Long?,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val local = checkIn.timestamp.atZone(zone)
    val day = local.toLocalDate()
    SurfaceCard(
        modifier = modifier.fillMaxWidth(),
        shape = VellutoShapes.CardSmall,
        borderColor = if (selected) c.accentEdge else c.line,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .heightIn(min = spacing.touchTarget)
                    .padding(spacing.ml),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.ml),
        ) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            }
            DateTile(month = day.monthLabel(), day = day.dayOfMonth.toString())
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                val end = checkIn.endAt
                CapsLabel(
                    text =
                        if (end == null) {
                            local.format(HistoryCaptionFormatter)
                        } else {
                            "${local.format(HistoryDayFormatter)} • ${outingTimeRangeLabel(checkIn.timestamp, end, zone)}"
                        },
                )
                if (gap != null) {
                    Text(
                        text =
                            if (gap == 0L) {
                                stringResource(R.string.detail_same_day)
                            } else {
                                pluralStringResource(R.plurals.detail_after_days, gap.toInt(), gap)
                            },
                        style = MaterialTheme.typography.labelLarge,
                        color = c.accentTextSurface,
                    )
                }
                val note = checkIn.note
                if (!note.isNullOrBlank()) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The Related tab: the events linked to this person, or an empty state. */
private fun MutableList<DetailRow>.relatedTabItems(
    data: PersonDetailData,
    onEventClick: (String) -> Unit,
) {
    if (data.relatedEvents.isEmpty()) {
        item(key = "related-empty") {
            EmptyView(
                title = stringResource(R.string.detail_related_empty_title),
                description = stringResource(R.string.detail_related_empty_desc),
                icon = VellutoIcons.CalendarDays,
                modifier = Modifier.tabItem(first = true),
            )
        }
        return
    }
    itemsIndexed(data.relatedEvents, key = { _, event -> event.id }) { index, event ->
        RelatedEventRow(
            event,
            onEventClick,
            Modifier.tabItem(first = index == 0).riseIn((index + 3).coerceAtMost(MAX_RISE_INDEX + 2)),
        )
    }
}

@Composable
private fun RelatedEventRow(
    event: PersonEvent,
    onEventClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    GlassPanel(modifier = modifier.fillMaxWidth(), shape = VellutoShapes.Card) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onEventClick(event.id) }
                    .padding(spacing.ml),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.ml),
        ) {
            DateTile(month = event.dateTime.monthLabel(), day = event.dateTime.dayOfMonth.toString())
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                event.category?.let { CapsLabel(text = it) }
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(VellutoIcons.ChevronRight, contentDescription = null, tint = c.text2, modifier = Modifier.size(18.dp))
        }
    }
}

/** The Reminders tab: the "add" action, then this person's reminders or a short empty line. */
private fun MutableList<DetailRow>.remindersTabItems(
    data: PersonDetailData,
    onAddReminder: () -> Unit,
    onEditReminder: (String) -> Unit,
) {
    item(key = "add-reminder") {
        VellutoButton(
            text = stringResource(R.string.detail_reminders_add),
            onClick = onAddReminder,
            style = VellutoButtonStyle.Soft,
            icon = VellutoIcons.Plus,
            modifier =
                Modifier
                    .tabItem(first = true)
                    .fillMaxWidth()
                    .padding(bottom = PeopleHubTheme.spacing.xs)
                    .riseIn(3),
        )
    }
    if (data.reminders.isEmpty()) {
        item(key = "reminders-empty") {
            val spacing = PeopleHubTheme.spacing
            Text(
                text = stringResource(R.string.detail_reminders_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = PeopleHubTheme.colors.text2,
                textAlign = TextAlign.Center,
                modifier = Modifier.tabItem().fillMaxWidth().padding(horizontal = spacing.xl, vertical = spacing.s),
            )
        }
    } else {
        itemsIndexed(data.reminders, key = { _, reminder -> reminder.id }) { index, reminder ->
            ReminderRow(reminder, onEditReminder, Modifier.tabItem().riseIn((index + 4).coerceAtMost(MAX_RISE_INDEX + 2)))
        }
    }
}

@Composable
private fun ReminderRow(
    reminder: Reminder,
    onEditReminder: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val nextDate = reminder.nextFireAt.atZone(ZoneId.systemDefault()).toLocalDate()
    val days = DateCalculations.signedDaysFromToday(nextDate, LocalDate.now())
    GlassPanel(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onEditReminder(reminder.id) }
                    .padding(horizontal = spacing.xl, vertical = spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                text = reminder.title,
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
            )
            reminder.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(text = note, style = MaterialTheme.typography.bodyMedium, color = c.text2)
            }
            when {
                !reminder.enabled ->
                    StatusPill(
                        label = stringResource(R.string.detail_reminder_paused),
                        content = c.text2,
                        container = c.surface2,
                        icon = VellutoIcons.BellOff,
                        border = c.line,
                        modifier = Modifier.padding(top = spacing.xxs),
                    )
                days <= 0L ->
                    StatusPill(
                        label = stringResource(R.string.detail_reminder_due),
                        content = c.accentOnSoft,
                        container = c.accentSoft,
                        icon = VellutoIcons.BellRing,
                        border = c.accentEdge,
                        modifier = Modifier.padding(top = spacing.xxs),
                    )
                else ->
                    StatusPill(
                        label = stringResource(R.string.detail_reminder_in_days, days.toInt()),
                        content = c.text2,
                        container = c.surface2,
                        icon = VellutoIcons.Clock,
                        border = c.line,
                        modifier = Modifier.padding(top = spacing.xxs),
                    )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckInDialog(
    personName: String,
    onConfirm: (String?, LocalDate, LocalDate, OutingTimes?) -> Unit,
    isValid: (LocalDate, LocalDate, OutingTimes?) -> Boolean,
    onDismiss: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    var note by remember { mutableStateOf("") }
    var times by remember { mutableStateOf<OutingTimes?>(null) }
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today) }
    var multiDay by remember { mutableStateOf(false) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    val spacing = PeopleHubTheme.spacing

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checkin_dialog_title, personName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.checkin_note_hint)) },
                )
                ToggleChip(
                    label = stringResource(R.string.checkin_multiday_toggle),
                    checked = multiDay,
                    onCheckedChange = {
                        multiDay = it
                        if (!it) endDate = startDate
                    },
                    checkIcon = VellutoIcons.Check,
                )
                VellutoButton(
                    text =
                        when {
                            multiDay ->
                                stringResource(R.string.checkin_date_from, startDate.format(CHECK_IN_DATE_FORMAT))
                            startDate == today -> stringResource(R.string.checkin_date_today)
                            else ->
                                stringResource(R.string.checkin_date_on, startDate.format(CHECK_IN_DATE_FORMAT))
                        },
                    onClick = { showStartPicker = true },
                    style = VellutoButtonStyle.Neutral,
                    icon = VellutoIcons.Calendar,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (multiDay) {
                    VellutoButton(
                        text = stringResource(R.string.checkin_date_to, endDate.format(CHECK_IN_DATE_FORMAT)),
                        onClick = { showEndPicker = true },
                        style = VellutoButtonStyle.Neutral,
                        icon = VellutoIcons.Calendar,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutingTimeFields(
                    times = times,
                    onTimesChange = { times = it },
                    defaultStart = LocalTime.NOON,
                    modifier = Modifier.fillMaxWidth(),
                    startDate = startDate.takeIf { multiDay },
                    endDate = endDate.takeIf { multiDay },
                )
            }
        },
        confirmButton = {
            val end = if (multiDay) endDate else startDate
            // A span that does not end after it starts is refused, as in the outing form.
            TextButton(
                onClick = { onConfirm(note.ifBlank { null }, startDate, end, times) },
                enabled = isValid(startDate, end, times),
            ) {
                Text(stringResource(R.string.checkin_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )

    if (showStartPicker) {
        MeetupDatePickerDialog(
            initialDate = startDate,
            minDate = null,
            onPicked = { picked ->
                startDate = picked
                if (endDate.isBefore(picked)) endDate = picked
            },
            onDismiss = { showStartPicker = false },
        )
    }
    if (showEndPicker) {
        MeetupDatePickerDialog(
            initialDate = endDate,
            minDate = startDate,
            onPicked = { endDate = it },
            onDismiss = { showEndPicker = false },
        )
    }
}

/**
 * A [DatePickerDialog] for a meetup day, optionally floored at [minDate] so an end date can't
 * precede its start. Future days are selectable so a planned outing can be recorded ahead of time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MeetupDatePickerDialog(
    initialDate: LocalDate,
    minDate: LocalDate?,
    onPicked: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val minUtcMillis = minDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val datePickerState =
        rememberDatePickerState(
            initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                        minUtcMillis == null || utcTimeMillis >= minUtcMillis
                },
        )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                datePickerState.selectedDateMillis?.let { millis ->
                    onPicked(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                }
                onDismiss()
            }) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    ) {
        DatePicker(state = datePickerState)
    }
}

private val CHECK_IN_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

/** Edits an existing check-in's note, day and time range, or deletes it outright. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckInEditDialog(
    checkIn: CheckIn,
    zone: ZoneId,
    onSave: (String?, LocalDate, OutingTimes?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val today = remember(zone) { LocalDate.now(zone) }
    val initialDate = remember(checkIn.id, zone) { checkIn.timestamp.atZone(zone).toLocalDate() }
    var note by remember(checkIn.id) { mutableStateOf(checkIn.note.orEmpty()) }
    var times by remember(checkIn.id, zone) { mutableStateOf(OutingTimes.of(checkIn.timestamp, checkIn.endAt, zone)) }
    var selectedDate by remember(checkIn.id, zone) { mutableStateOf(initialDate) }
    var showDatePicker by remember { mutableStateOf(false) }
    val spacing = PeopleHubTheme.spacing

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checkin_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.checkin_note_hint)) },
                )
                VellutoButton(
                    text =
                        if (selectedDate == today) {
                            stringResource(R.string.checkin_date_today)
                        } else {
                            stringResource(R.string.checkin_date_on, selectedDate.format(CHECK_IN_DATE_FORMAT))
                        },
                    onClick = { showDatePicker = true },
                    style = VellutoButtonStyle.Neutral,
                    icon = VellutoIcons.Calendar,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutingTimeFields(
                    times = times,
                    onTimesChange = { times = it },
                    defaultStart =
                        checkIn.timestamp
                            .atZone(zone)
                            .toLocalTime()
                            .truncatedTo(ChronoUnit.MINUTES),
                    modifier = Modifier.fillMaxWidth(),
                )
                VellutoButton(
                    text = stringResource(R.string.checkin_delete_action),
                    onClick = onDelete,
                    style = VellutoButtonStyle.Danger,
                    icon = VellutoIcons.Trash2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(note.ifBlank { null }, selectedDate, times) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )

    if (showDatePicker) {
        val datePickerState =
            rememberDatePickerState(
                initialSelectedDateMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        selectedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun AppendNoteDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var phrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_add_note_title)) },
        text = {
            OutlinedTextField(
                value = phrase,
                onValueChange = { phrase = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 12,
                placeholder = { Text(stringResource(R.string.detail_add_note_hint)) },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(phrase) },
                enabled = phrase.isNotBlank(),
            ) { Text(stringResource(R.string.detail_add_note_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private fun detailTabs(): List<Int> = listOf(R.string.tab_info, R.string.tab_checkin, R.string.tab_related, R.string.tab_reminders)

// region Previews (sample data lives only here)

private fun previewDetailData(): PersonDetailData {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.of(2026, 10, 24)
    val birthday = LocalDate.of(1994, 11, 3)
    val person =
        Person(
            id = "7",
            firstName = "Francesca",
            lastName = "Lombardi",
            birthday = birthday,
            tags = listOf("Amici", "Università"),
            interests = listOf(Interest("Libro preferito", "Le città invisibili"), Interest("Caffè", "Macchiato, poca schiuma")),
            notes = "Si è trasferita a Torino a settembre. Chiedere del nuovo lavoro.",
            lastCheckInAt = today.minusDays(42).atStartOfDay(zone).toInstant(),
        )
    return PersonDetailData(
        person = person,
        status = CheckInStatus.OVERDUE,
        daysSince = 42L,
        threshold = CheckInThreshold.Default,
        isCustomThreshold = false,
        nextBirthday =
            UpcomingBirthday(
                personId = person.id,
                fullName = person.fullName,
                photoPath = null,
                birthday = birthday,
                nextOccurrence = LocalDate.of(2026, 11, 3),
                daysUntil = 10,
                turningAge = 32,
            ),
        history =
            listOf(
                CheckIn(
                    id = "1",
                    personId = "7",
                    timestamp =
                        today
                            .minusDays(42)
                            .atTime(20, 30)
                            .atZone(zone)
                            .toInstant(),
                    note = "Cena da Sciamadda",
                ),
                CheckIn(
                    id = "2",
                    personId = "7",
                    timestamp =
                        today
                            .minusDays(80)
                            .atTime(18, 0)
                            .atZone(zone)
                            .toInstant(),
                ),
            ),
        relatedEvents = emptyList(),
        reminders = emptyList(),
        zone = zone,
    )
}

@Composable
private fun PersonDetailPreview(dark: Boolean) {
    PeopleHubTheme(darkTheme = dark) {
        VellutoBackground {
            PersonDetailContent(
                data = previewDetailData(),
                onCheckIn = { _, _, _, _ -> },
                isCheckInValid = { _, _, _ -> true },
                onEditCheckIn = { _, _, _, _ -> },
                onDeleteCheckIns = {},
                onAppendNote = {},
                onEventClick = {},
                onAddReminder = {},
                onEditReminder = {},
                onPlayGames = {},
                modifier = Modifier.statusBarsPadding().padding(top = 64.dp),
            )
        }
    }
}

@Preview(name = "Person detail, light", widthDp = 390, heightDp = 844)
@Composable
private fun PersonDetailLightPreview() {
    PersonDetailPreview(dark = false)
}

@Preview(name = "Person detail, dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PersonDetailDarkPreview() {
    PersonDetailPreview(dark = true)
}

// endregion
