package com.peoplehub.feature.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoColors

/**
 * The colour of one game, always derived from the Velluto tokens (no literal colours): the gold
 * accent for Più/Meno, a coral for Questo o quello, a deep ember for the 36 questions, a green-gold
 * for the gifts. The games always play on the dark stage ([GamesTheme]), so these are read from the
 * dark tokens.
 *
 * @property fill the solid colour (buttons, selected halves, rings).
 * @property onFill content drawn on [fill] (AA).
 * @property soft a translucent [fill] for halos and soft containers.
 * @property glow the colour of the slow background blobs.
 */
@Immutable
data class GameAccent(
    val fill: Color,
    val onFill: Color,
    val soft: Color,
    val glow: Color,
)

/** Mix of the base token per game (0 = accent/hero, 1 = the second token). */
private const val CORAL_MIX = 0.55f
private const val EMBER_MIX = 0.6f
private const val GREEN_MIX = 0.55f
private const val SOFT_ALPHA = 0.18f
private const val GLOW_ALPHA = 0.42f
private const val CONTRAST_OFFSET = 0.05f

/** WCAG contrast ratio between two opaque colours. */
private fun contrast(
    a: Color,
    b: Color,
): Float {
    val la = a.luminance() + CONTRAST_OFFSET
    val lb = b.luminance() + CONTRAST_OFFSET
    return if (la > lb) la / lb else lb / la
}

/** The [GameAccent] of [type] in the current (dark) Velluto palette. */
@Composable
@ReadOnlyComposable
fun gameAccent(type: GameType): GameAccent = gameAccentOf(type, PeopleHubTheme.colors)

/** Pure variant of [gameAccent], for previews and tests. */
fun gameAccentOf(
    type: GameType,
    c: VellutoColors,
): GameAccent {
    val fill =
        when (type) {
            GameType.PIU_MENO -> c.accent
            GameType.QUESTO_QUELLO -> lerp(c.accent, c.err, CORAL_MIX)
            GameType.TRENTASEI -> lerp(c.heroBg, c.err, EMBER_MIX)
            GameType.REGALI -> lerp(c.accent, c.ok, GREEN_MIX)
            GameType.INDIZI -> c.ok
            GameType.ALBUM -> c.accent
            GameType.PRIORITA -> lerp(c.accent, c.err, EMBER_MIX)
        }
    val onFill = if (contrast(fill, c.onAccent) >= contrast(fill, c.onMedia)) c.onAccent else c.onMedia
    return GameAccent(
        fill = fill,
        onFill = onFill,
        soft = fill.copy(alpha = SOFT_ALPHA),
        glow = fill.copy(alpha = GLOW_ALPHA),
    )
}
