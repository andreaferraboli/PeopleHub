package com.peoplehub.feature.games.entry

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.ui.GameBackdrop
import com.peoplehub.feature.games.ui.GameLottie
import com.peoplehub.feature.games.ui.GamesTheme
import com.peoplehub.feature.games.ui.gameAccent

/**
 * The "Giochi" card of the Dashboard: a small dark stage with the games' colours drifting behind,
 * hearts beating in a loop (still when animations are off), title, line and a "Gioca" pill. The
 * whole card opens the games hub.
 */
@Composable
fun GamesEntryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GamesTheme {
        val c = PeopleHubTheme.colors
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .clip(VellutoShapes.Hero)
                    .border(1.dp, c.hi, VellutoShapes.Hero)
                    .clickable(role = Role.Button, onClick = onClick),
        ) {
            GameBackdrop(
                accent = gameAccent(GameType.QUESTO_QUELLO).glow,
                secondary = gameAccent(GameType.PIU_MENO).glow,
                base = c.heroBg,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.games_entry_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = c.text,
                        )
                        Text(
                            text = stringResource(R.string.games_entry_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.text2,
                        )
                        CategoryChip(
                            label = stringResource(R.string.games_entry_cta),
                            tint = c.accentText,
                            dot = c.accent,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    GameLottie(
                        res = R.raw.lottie_hearts,
                        loop = true,
                        restingProgress = 0.45f,
                        modifier = Modifier.size(104.dp),
                    )
                }
            }
        }
    }
}
