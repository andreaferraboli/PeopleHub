package com.peoplehub.feature.games.hub

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.EmptyView
import com.peoplehub.core.ui.components.ErrorView
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.LoadingView
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.SearchField
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.glassSurface
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameArtwork
import com.peoplehub.feature.games.ui.GameBackdrop
import com.peoplehub.feature.games.ui.GameEntries
import com.peoplehub.feature.games.ui.GameEntry
import com.peoplehub.feature.games.ui.GamesTheme
import com.peoplehub.feature.games.ui.gameAccent

/** Only the first rows cascade in; the rest appear with the scroll, without replaying it. */
private const val MAX_STAGGERED = 10

/** The people list and the games chooser cross-fade into each other. */
private const val HUB_FADE_IN_MILLIS = 350

/** Pressed game cards shrink a touch. */
private const val PRESSED_SCALE = 0.96f

/** How much of the game's accent tints the cover panel. */
private const val CARD_TINT = 0.24f

/**
 * The games hub: first who is playing (searchable list of people, the first rows cascading in), then
 * the available games and the score from previous guessing rounds.
 */
@Composable
fun GamesHubScreen(
    onBack: () -> Unit,
    onGroup: () -> Unit,
    onPlay: (personId: String, game: GameType) -> Unit,
    viewModel: GamesHubViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    GamesTheme(preloadRive = true) {
        val c = PeopleHubTheme.colors
        GameBackdrop(accent = c.glowStrong) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Row(
                        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        GlassIconButton(icon = VellutoIcons.ArrowLeft, description = stringResource(R.string.games_back), onClick = onBack)
                        VellutoButton(
                            text = stringResource(R.string.group_title),
                            icon = VellutoIcons.Users,
                            style = VellutoButtonStyle.Soft,
                            onClick = onGroup,
                            modifier = Modifier.riseIn(),
                        )
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    UiStateContent(
                        state = state,
                        emptyContent = {
                            EmptyView(
                                title = stringResource(R.string.group_title),
                                description = stringResource(R.string.group_intro),
                                icon = VellutoIcons.Users,
                                action = {
                                    VellutoButton(
                                        text = stringResource(R.string.group_create),
                                        icon = VellutoIcons.Users,
                                        style = VellutoButtonStyle.Soft,
                                        onClick = onGroup,
                                    )
                                },
                            )
                        },
                        errorContent = { ErrorView(message = stringResource(R.string.games_load_error)) },
                        loadingContent = { LoadingView() },
                    ) { data ->
                        val selected = data.selected
                        BackHandler(enabled = selected != null) { viewModel.clearSelection() }
                        val quickMillis = PeopleHubTheme.motion.quickMillis
                        AnimatedContent(
                            targetState = selected?.id,
                            transitionSpec = {
                                fadeIn(tween(HUB_FADE_IN_MILLIS)) togetherWith fadeOut(tween(quickMillis))
                            },
                            label = "hub",
                        ) { id ->
                            if (id == null || selected == null) {
                                PeoplePicker(
                                    people = data.people,
                                    query = query,
                                    onQueryChange = viewModel::onQueryChange,
                                    onPick = viewModel::select,
                                )
                            } else {
                                GamesChooser(
                                    person = selected,
                                    knowPercent = data.knowPercent,
                                    onChangePerson = viewModel::clearSelection,
                                    onPlay = { game -> onPlay(selected.id, game) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeoplePicker(
    people: List<Person>,
    query: String,
    onQueryChange: (String) -> Unit,
    onPick: (String) -> Unit,
) {
    val c = PeopleHubTheme.colors
    // The rows on screen at the first frame cascade in once; rows composed later (scrolling, a new
    // search) just appear, so the entrance never replays while scrolling.
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // After the first frame, so the rows laid out in it have already decided to cascade.
        withFrameNanos { }
        entered = true
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GamesHero()
                CapsLabel(text = stringResource(R.string.games_hub_pick_person), modifier = Modifier.padding(top = 16.dp))
            }
        }
        item(key = "search") {
            SearchField(value = query, onValueChange = onQueryChange, placeholder = stringResource(R.string.games_hub_search))
        }
        if (people.isEmpty()) {
            item(key = "no-match") {
                Text(text = stringResource(R.string.games_hub_no_match), style = MaterialTheme.typography.bodyMedium, color = c.text2)
            }
        }
        itemsIndexed(people, key = { _, p -> "person-${p.id}" }) { index, person ->
            val cascade = remember { !entered && index < MAX_STAGGERED }
            PersonRow(
                person = person,
                onClick = { onPick(person.id) },
                modifier = if (cascade) Modifier.riseIn(index + 2) else Modifier,
            )
        }
    }
}

@Composable
private fun GamesHero() {
    val c = PeopleHubTheme.colors
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 176.dp)
                .clip(VellutoShapes.CardLarge)
                .background(c.surface)
                .border(1.dp, c.hi, VellutoShapes.CardLarge),
        contentAlignment = Alignment.CenterStart,
    ) {
        GameArtwork(
            artwork = R.drawable.games_hero,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(0f to Color(0xF5100A10), 0.56f to Color(0xD5100A10), 1f to Color(0x22100A10)),
            ),
        )
        Column(
            modifier = Modifier.fillMaxWidth(0.75f).padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DisplayTitle(text = stringResource(R.string.games_hub_title))
            Text(
                text = stringResource(R.string.games_hub_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = c.text,
            )
        }
    }
}

/** A person to pick. */
@Composable
private fun PersonRow(
    person: Person,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(VellutoShapes.Card)
                .glassSurface(c, VellutoShapes.Card)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.games_play_with, person.firstName), onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = 48.dp)
        Text(
            text = person.fullName,
            style = MaterialTheme.typography.titleMedium,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(VellutoIcons.ChevronRight, contentDescription = null, tint = c.text2, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun GamesChooser(
    person: Person,
    knowPercent: Int?,
    onChangePerson: () -> Unit,
    onPlay: (GameType) -> Unit,
) {
    val c = PeopleHubTheme.colors
    var suggested by rememberSaveable(person.id) { mutableStateOf<GameType?>(null) }
    val reduced = PeopleHubTheme.motion.reduced
    val current = GameEntries.find { it.type == suggested }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "person") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PersonAvatar(
                        initials = person.initials,
                        photoPath = person.photoPath,
                        size = 56.dp,
                        ringColor = c.accent,
                        ringGlow = c.glowSoft,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = person.fullName, style = MaterialTheme.typography.headlineSmall, color = c.text)
                        if (knowPercent != null) {
                            Text(
                                text = stringResource(R.string.games_hub_score, knowPercent),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.accentText,
                            )
                        }
                    }
                }
                TextAction(label = stringResource(R.string.games_hub_change_person), onClick = onChangePerson)
            }
        }
        item(key = "decks") {
            DisplayTitle(text = stringResource(R.string.games_hub_decks), style = MaterialTheme.typography.headlineLarge)
        }
        item(key = "draw") {
            VellutoButton(
                text = stringResource(if (current == null) R.string.games_draw else R.string.games_redraw),
                icon = if (current == null) VellutoIcons.Sparkles else VellutoIcons.RefreshCw,
                style = VellutoButtonStyle.Soft,
                modifier = Modifier.fillMaxWidth(),
                onClick = { suggested = GameEntries.filterNot { it.type == suggested }.random().type },
            )
        }
        if (current != null) {
            item(key = "drawn-${current.type.key}") {
                Column(modifier = if (reduced) Modifier else Modifier.riseIn()) {
                    GameCard(entry = current, onClick = { onPlay(current.type) })
                }
            }
        }
        items(GameEntries.filterNot { it == current }, key = { it.type.key }) { entry ->
            GameCard(entry = entry, onClick = { onPlay(entry.type) })
        }
    }
}

/** The whole cover is a single touch target with room for larger system fonts. */
@Composable
private fun GameCard(
    entry: GameEntry,
    onClick: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val accent: GameAccent = gameAccent(entry.type)
    val reduced = PeopleHubTheme.motion.reduced
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed && !reduced) PRESSED_SCALE else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = press
                    scaleY = press
                }.clip(VellutoShapes.CardLarge)
                .background(Brush.linearGradient(listOf(lerp(c.surface, accent.fill, CARD_TINT), c.surface)))
                .border(1.dp, c.hi, VellutoShapes.CardLarge)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        GameArtwork(entry.artwork, Modifier.fillMaxWidth().height(132.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                entry.audience?.let { CapsLabel(text = stringResource(it)) }
                Text(stringResource(entry.name), style = MaterialTheme.typography.headlineSmall, color = c.text)
                Text(stringResource(entry.description), style = MaterialTheme.typography.bodyMedium, color = c.text2)
            }
            Icon(VellutoIcons.ChevronRight, contentDescription = null, tint = c.accentText, modifier = Modifier.size(20.dp))
        }
    }
}
