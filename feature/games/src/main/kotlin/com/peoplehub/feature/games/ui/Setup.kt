package com.peoplehub.feature.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.SegmentedPill
import com.peoplehub.core.ui.components.TagChip
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoSwitch
import com.peoplehub.core.ui.modifier.glassSurface
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.play.GameSetup

/**
 * The preparation of a game: who plays (avatar), the game's title and rules, the spicy switch, the
 * categories, how many cards, plus [extra] options of the game, and the start button. When the
 * person has no gender yet it shows only [GenderStep].
 */
@Composable
fun GameSetupContent(
    person: Person,
    setup: GameSetup,
    accent: GameAccent,
    title: String,
    description: String,
    onSetGender: (Gender) -> Unit,
    onSetSpicy: (Boolean) -> Unit,
    onToggleCategory: (String) -> Unit,
    onAllCategories: () -> Unit,
    onSetRounds: (Int) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    showCategories: Boolean = true,
    showRounds: Boolean = true,
    showSpicy: Boolean = true,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    if (person.gender == null) {
        GenderStep(person = person, accent = accent, onSetGender = onSetGender, modifier = modifier)
        return
    }
    val c = PeopleHubTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.riseIn(0),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = 52.dp, ringColor = accent.fill)
            CapsLabel(text = stringResource(R.string.games_with_person, person.firstName))
        }
        Column(modifier = Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DisplayTitle(text = title, style = MaterialTheme.typography.displayMedium)
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = c.text2)
        }
        if (showSpicy) {
            SpicyToggle(enabled = setup.spicy, onToggle = onSetSpicy, modifier = Modifier.riseIn(2))
        }
        if (showCategories && setup.categories.size > 1) {
            CategoryPicker(
                categories = setup.categories,
                selected = setup.selectedCategories,
                onToggle = onToggleCategory,
                onAll = onAllCategories,
                modifier = Modifier.riseIn(3),
            )
        }
        if (showRounds && setup.roundOptions.size > 1) {
            Column(modifier = Modifier.riseIn(4), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CapsLabel(text = stringResource(R.string.games_rounds))
                SegmentedPill(
                    options = setup.roundOptions.map { it.toString() },
                    selectedIndex = setup.roundOptions.indexOf(setup.rounds).coerceAtLeast(0),
                    onSelect = { onSetRounds(setup.roundOptions[it]) },
                )
            }
        }
        extra()
        if (!setup.canStart) {
            Text(
                text = stringResource(R.string.games_no_cards),
                style = MaterialTheme.typography.bodySmall,
                color = c.warn,
            )
        }
        VellutoButton(
            text = stringResource(R.string.games_shuffle_cta),
            onClick = onStart,
            enabled = setup.canStart,
            breathing = true,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).riseIn(5),
        )
    }
}

/** "È lui o lei?": two big choices, one tap saves the person's gender. */
@Composable
fun GenderStep(
    person: Person,
    accent: GameAccent,
    onSetGender: (Gender) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = 96.dp, ringColor = accent.fill)
        Text(
            text = stringResource(R.string.games_gender_title, person.firstName),
            style = MaterialTheme.typography.displaySmall,
            color = c.text,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.games_gender_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = c.text2,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            GenderChoice(
                label = stringResource(R.string.games_gender_male),
                onClick = { onSetGender(Gender.MALE) },
                modifier = Modifier.weight(1f),
            )
            GenderChoice(
                label = stringResource(R.string.games_gender_female),
                onClick = { onSetGender(Gender.FEMALE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun GenderChoice(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Box(
        modifier =
            modifier
                .heightIn(min = 96.dp)
                .clip(VellutoShapes.CardSmall)
                .glassSurface(c, VellutoShapes.CardSmall)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, style = MaterialTheme.typography.headlineSmall, color = c.text)
    }
}

/** The spicy switch: a flame Lottie that burns while on, still and dim while off. */
@Composable
fun SpicyToggle(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    GlassPanel(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Switch) { onToggle(!enabled) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .background(if (enabled) c.errSoft else c.surface2, VellutoShapes.Pill),
                contentAlignment = Alignment.Center,
            ) {
                GameLottie(
                    res = R.raw.lottie_flame,
                    loop = true,
                    playing = enabled,
                    restingProgress = 0.3f,
                    modifier = Modifier.size(34.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.games_spicy), style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(
                    text = stringResource(if (enabled) R.string.games_spicy_on else R.string.games_spicy_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.text2,
                )
            }
            VellutoSwitch(checked = enabled, onCheckedChange = null)
        }
    }
}

/** Category filter: "Tutte" plus one chip per category (an empty selection means all). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryPicker(
    categories: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CapsLabel(text = stringResource(R.string.games_categories))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TagChip(label = stringResource(R.string.games_all_categories), selected = selected.isEmpty(), onClick = onAll)
            categories.forEach { category ->
                TagChip(label = category, selected = category in selected, onClick = { onToggle(category) })
            }
        }
    }
}
