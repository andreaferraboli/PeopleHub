package com.peoplehub.feature.people.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.peoplehub.core.domain.person.PersonMatch
import com.peoplehub.core.domain.person.PersonSection
import com.peoplehub.core.ui.components.EmptyView
import com.peoplehub.core.ui.components.ErrorView
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.SearchField
import com.peoplehub.core.ui.components.SectionHeader
import com.peoplehub.core.ui.components.SurfaceCard
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.people.R
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun ProfileSearchBar(query: String, onChange: (String?) -> Unit) {
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val spacing = PeopleHubTheme.spacing
    SearchField(
        value = query,
        onValueChange = onChange,
        placeholder = stringResource(R.string.detail_search),
        modifier =
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = spacing.gutter, vertical = spacing.s)
                .focusRequester(focus),
        trailing = {
            GlassIconButton(VellutoIcons.X, stringResource(R.string.detail_close), onClick = { onChange(null) })
        },
        onSearch = { manager.clearFocus() },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
internal fun ProfileSearchResults(
    state: UiState<List<PersonMatch>>,
    modifier: Modifier,
    onSelect: (PersonMatch) -> Unit,
) {
    val spacing = PeopleHubTheme.spacing
    Column(modifier.fillMaxSize().imePadding()) {
        UiStateContent(
            state = state,
            emptyContent = {
                EmptyView(
                    title = stringResource(R.string.detail_search),
                    description = stringResource(R.string.detail_search_hint),
                    icon = VellutoIcons.Search,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                )
            },
            errorContent = { ErrorView(stringResource(R.string.detail_load_error)) },
        ) { matches ->
            if (matches.isEmpty()) {
                EmptyView(
                    title = stringResource(R.string.detail_no_matches),
                    description = stringResource(R.string.detail_try_again),
                    icon = VellutoIcons.Search,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                )
            } else {
                val groups = remember(matches) { matches.groupBy { it.section } }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = spacing.gutter, vertical = spacing.m),
                    verticalArrangement = Arrangement.spacedBy(spacing.s),
                ) {
                    groups.forEach { (section, results) ->
                        item(key = section.name) {
                            SectionHeader(title = stringResource(section.label()), count = results.size.toString())
                        }
                        itemsIndexed(results, key = { index, hit -> "${section.name}:${hit.id}:$index" }) { _, hit ->
                            SearchHit(hit, onSelect)
                        }
                    }
                }
            }
        }
    }
}

private fun PersonSection.label(): Int =
    when (this) {
        PersonSection.PROFILE -> R.string.tab_info
        PersonSection.NOTES -> R.string.detail_notes
        PersonSection.INTERESTS -> R.string.detail_interests
        PersonSection.OUTINGS -> R.string.tab_checkin
        PersonSection.EVENTS -> R.string.tab_related
        PersonSection.REMINDERS -> R.string.tab_reminders
    }

@Composable
private fun SearchHit(hit: PersonMatch, onSelect: (PersonMatch) -> Unit) {
    val c = PeopleHubTheme.colors
    val spacing = PeopleHubTheme.spacing
    val caption = listOfNotNull(hit.title, hit.day?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))).joinToString(" · ")
    SurfaceCard {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onSelect(hit) }
                    .heightIn(min = spacing.touchTarget)
                    .padding(spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            if (caption.isNotBlank()) Text(caption, style = MaterialTheme.typography.labelLarge, color = c.text2)
            Text(
                text =
                    buildAnnotatedString {
                        append(hit.excerpt)
                        val style =
                            SpanStyle(
                                color = c.accentTextSurface,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.SemiBold,
                            )
                        hit.highlights.forEach { addStyle(style, it.first, it.last + 1) }
                    },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
