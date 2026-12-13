package com.peoplehub.feature.games.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.SearchField
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.modifier.safeDialogPadding
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import java.text.Normalizer

/** Keep selection order across searches. With a single seat the user can change their choice before confirming. */
@Composable
internal fun GroupPeoplePicker(
    people: List<Person>,
    capacity: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<Person>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val byId = remember(people) { people.associateBy { it.id } }
    val chosen = selected.mapNotNull(byId::get)
    val ids = chosen.map { it.id }
    val found =
        remember(people, query) {
            val words = searchKey(query).trim().split(Regex("\\s+")).filter(String::isNotEmpty)
            people.filter { person ->
                val key = searchKey(person.fullName)
                words.all { it in key }
            }
        }
    val c = PeopleHubTheme.colors
    val space = PeopleHubTheme.spacing
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = c.bg) {
            Column(
                modifier = Modifier.safeDialogPadding().padding(horizontal = space.gutter).riseIn(),
                verticalArrangement = Arrangement.spacedBy(space.s),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.m)) {
                    GlassIconButton(VellutoIcons.X, stringResource(R.string.group_close), onDismiss)
                    Text(
                        text =
                            if (capacity == 1 && chosen.isNotEmpty()) {
                                chosen.single().fullName
                            } else {
                                stringResource(R.string.group_selection, chosen.size, capacity)
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        color = c.text,
                        modifier = Modifier.weight(1f),
                    )
                    if (chosen.isNotEmpty()) {
                        TextAction(
                            label =
                                if (capacity == 1) {
                                    stringResource(R.string.group_confirm)
                                } else {
                                    stringResource(R.string.group_add_selected, chosen.size)
                                },
                            onClick = { onConfirm(chosen) },
                        )
                    }
                }
                SearchField(value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.games_hub_search))
                LazyColumn(modifier = Modifier.weight(1f)) {
                    if (found.isEmpty()) {
                        item(key = "empty") {
                            Text(stringResource(R.string.games_hub_no_match), color = c.text2)
                        }
                    }
                    items(found, key = { it.id }) { person ->
                        val checked = person.id in ids
                        val enabled = checked || ids.size < capacity || capacity == 1
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = space.touchTarget)
                                    .toggleable(checked, enabled = enabled, role = Role.Checkbox) {
                                        selected =
                                            when {
                                                checked -> ids - person.id
                                                capacity == 1 -> listOf(person.id)
                                                else -> ids + person.id
                                            }
                                    }.padding(vertical = space.s),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(space.m),
                        ) {
                            PersonAvatar(person.initials, person.photoPath, size = space.touchTarget)
                            Text(
                                text = person.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (enabled) c.text else c.text2,
                                modifier = Modifier.weight(1f),
                            )
                            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                        }
                    }
                }
            }
        }
    }
}

private fun searchKey(name: String): String =
    Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).filterNot { it.category == CharCategory.NON_SPACING_MARK }
