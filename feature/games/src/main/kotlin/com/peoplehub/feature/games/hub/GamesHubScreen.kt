package com.peoplehub.feature.games.hub

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.glassSurface
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameBackdrop
import com.peoplehub.feature.games.ui.GamesTheme
import com.peoplehub.feature.games.ui.gameAccent

/** Cascade step of the hub entrances. */
private const val STAGGER_MILLIS = 45L

/** Only the first rows cascade in; the rest appear with the scroll. */
private const val MAX_STAGGERED = 10

/** Pressed game cards shrink a touch. */
private const val PRESSED_SCALE = 0.96f

/** How far the game card's gradient darkens towards the stage (text stays AA on both ends). */
private const val CARD_SHADE = 0.3f

/**
 * The games hub: first who is playing (searchable list of people, cascading in with a spring), then
 * the four games as big coloured cards and "Vi conoscete al N%".
 */
@Composable
fun GamesHubScreen(
    onBack: () -> Unit,
    onPlay: (personId: String, game: GameType) -> Unit,
    viewModel: GamesHubViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    GamesTheme {
        val c = PeopleHubTheme.colors
        GameBackdrop(accent = c.glowStrong) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Row(
                        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(icon = VellutoIcons.ArrowLeft, description = stringResource(R.string.games_back), onClick = onBack)
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    UiStateContent(
                        state = state,
                        emptyContent = {
                            EmptyView(
                                title = stringResource(R.string.games_hub_no_people_title),
                                description = stringResource(R.string.games_hub_no_people_desc),
                                icon = VellutoIcons.Users,
                            )
                        },
                        errorContent = { ErrorView(message = stringResource(R.string.games_load_error)) },
                        loadingContent = { LoadingView() },
                    ) { data ->
                        val selected = data.selected
                        BackHandler(enabled = selected != null) { viewModel.clearSelection() }
                        AnimatedContent(
                            targetState = selected?.id,
                            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(200)) },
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
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DisplayTitle(text = stringResource(R.string.games_hub_title))
                Text(text = stringResource(R.string.games_hub_subtitle), style = MaterialTheme.typography.bodyMedium, color = c.text2)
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
            PersonRow(person = person, index = index, onClick = { onPick(person.id) })
        }
    }
}

/** A person to pick, springing in from below in cascade. */
@Composable
private fun PersonRow(
    person: Person,
    index: Int,
    onClick: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            kotlinx.coroutines.delay(index.coerceAtMost(MAX_STAGGERED) * STAGGER_MILLIS)
            enter.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow))
        }
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = enter.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 40f * density
                    val s = 0.92f + 0.08f * p
                    scaleX = s
                    scaleY = s
                }.clip(VellutoShapes.Card)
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
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = 64.dp, ringColor = c.accent, ringGlow = c.glowSoft)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = person.fullName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        if (knowPercent == null) {
                            stringResource(R.string.games_hub_first_game)
                        } else {
                            stringResource(R.string.games_hub_know_percent, person.firstName, knowPercent)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (knowPercent == null) c.text2 else c.accentText,
                )
            }
        }
        TextAction(label = stringResource(R.string.games_hub_change_person), onClick = onChangePerson)
        GameEntries.forEachIndexed { index, entry ->
            GameCard(entry = entry, index = index, onClick = { onPlay(entry.type) })
        }
    }
}

/** A game as shown in the hub. */
private data class GameEntry(
    val type: GameType,
    val name: Int,
    val description: Int,
    val icon: ImageVector,
)

private val GameEntries =
    listOf(
        GameEntry(GameType.PIU_MENO, R.string.games_name_piu_meno, R.string.games_desc_piu_meno, VellutoIcons.ArrowUpDown),
        GameEntry(GameType.QUESTO_QUELLO, R.string.games_name_questo_quello, R.string.games_desc_questo_quello, VellutoIcons.Sparkles),
        GameEntry(GameType.TRENTASEI, R.string.games_name_trentasei, R.string.games_desc_trentasei, VellutoIcons.Heart),
        GameEntry(GameType.REGALI, R.string.games_name_regali, R.string.games_desc_regali, VellutoIcons.Gift),
    )

/** A big game card in its own colour: gradient, icon tile, name and rules; springs in and squishes on press. */
@Composable
private fun GameCard(
    entry: GameEntry,
    index: Int,
    onClick: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val accent: GameAccent = gameAccent(entry.type)
    val reduced = PeopleHubTheme.motion.reduced
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            kotlinx.coroutines.delay(120L + index * 90L)
            enter.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessLow))
        }
    }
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
                    val p = enter.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 60f * density
                    rotationX = (1f - p) * 12f
                    cameraDistance = 12f * density
                    scaleX = press
                    scaleY = press
                }.clip(VellutoShapes.CardLarge)
                .background(Brush.linearGradient(listOf(accent.fill, lerp(accent.fill, c.heroBg, CARD_SHADE))), VellutoShapes.CardLarge)
                .border(1.dp, c.hi, VellutoShapes.CardLarge)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
                .heightIn(min = 148.dp)
                .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(accent.onFill.copy(alpha = 0.16f), VellutoShapes.Tile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(entry.icon, contentDescription = null, tint = accent.onFill, modifier = Modifier.size(24.dp))
        }
        Text(text = stringResource(entry.name), style = MaterialTheme.typography.headlineMedium, color = accent.onFill)
        Text(
            text = stringResource(entry.description),
            style = MaterialTheme.typography.bodyMedium,
            color = accent.onFill.copy(alpha = 0.82f),
        )
    }
}
