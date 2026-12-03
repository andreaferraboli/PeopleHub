package com.peoplehub.feature.games.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoColors
import com.peoplehub.feature.games.R

/**
 * How the outcome of a turn looks in every game, always from the Velluto status tokens: a match is
 * `ok` with a heart, a close guess `warn` with sparkles, a miss `err` with a cross. The single source
 * of the outcome label, colours and icon for the reveals.
 *
 * @property label the full label ("Preso in pieno!", "Ci sei vicino", "Mancato").
 * @property shortLabel the short label for tight spaces such as a grid tile ("Preso", "Vicino", "Mancato").
 * @property content text, icon and border colour.
 * @property container the soft fill behind [content] (pills, badges).
 * @property icon the Velluto icon of the outcome.
 */
@Immutable
data class OutcomeStyle(
    @StringRes val label: Int,
    @StringRes val shortLabel: Int,
    val content: Color,
    val container: Color,
    val icon: ImageVector,
)

/** The [OutcomeStyle] of [outcome] in the current Velluto palette. */
@Composable
@ReadOnlyComposable
fun outcomeStyle(outcome: GameOutcome): OutcomeStyle = outcomeStyleOf(outcome, PeopleHubTheme.colors)

/** Pure variant of [outcomeStyle], for previews and tests. */
fun outcomeStyleOf(
    outcome: GameOutcome,
    c: VellutoColors,
): OutcomeStyle =
    when (outcome) {
        GameOutcome.MATCH ->
            OutcomeStyle(
                label = R.string.games_outcome_match,
                shortLabel = R.string.games_outcome_match_short,
                content = c.ok,
                container = c.okSoft,
                icon = VellutoIcons.Heart,
            )
        GameOutcome.CLOSE ->
            OutcomeStyle(
                label = R.string.games_outcome_close,
                shortLabel = R.string.games_outcome_close_short,
                content = c.warn,
                container = c.warnSoft,
                icon = VellutoIcons.Sparkles,
            )
        GameOutcome.MISS ->
            OutcomeStyle(
                label = R.string.games_outcome_miss,
                shortLabel = R.string.games_outcome_miss_short,
                content = c.err,
                container = c.errSoft,
                icon = VellutoIcons.X,
            )
    }
