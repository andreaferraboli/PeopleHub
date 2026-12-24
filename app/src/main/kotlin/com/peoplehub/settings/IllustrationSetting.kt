package com.peoplehub.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.peoplehub.R
import com.peoplehub.core.ui.components.IllustrationStyle
import com.peoplehub.core.ui.components.LocalIllustrationStyle
import com.peoplehub.core.ui.components.LocalSelectIllustration
import com.peoplehub.core.ui.components.SettingsRow
import com.peoplehub.core.ui.components.illustrationPainter
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.feature.games.R as GamesR

@Composable
internal fun IllustrationSetting() {
    val title = stringResource(R.string.illustration_style)
    val original = stringResource(R.string.illustration_original)
    val selected = LocalIllustrationStyle.current
    val choose = LocalSelectIllustration.current
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        label = title,
        onClick = { open = true },
        icon = VellutoIcons.Image,
        value = if (selected == IllustrationStyle.Original) original else selected.label,
        trailingIcon = VellutoIcons.ChevronRight,
    )
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                for (style in IllustrationStyle.entries) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth().heightIn(min = 60.dp).selectable(
                                selected = selected == style,
                                role = Role.RadioButton,
                                onClick = {
                                    choose(style)
                                    open = false
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            painter = illustrationPainter(GamesR.drawable.games_gift, style, preview = true),
                            contentDescription = null,
                            modifier = Modifier.size(72.dp, 41.dp).clip(androidx.compose.material3.MaterialTheme.shapes.small),
                        )
                        Text(if (style == IllustrationStyle.Original) original else style.label, Modifier.weight(1f))
                        RadioButton(selected = selected == style, onClick = null)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
