package com.peoplehub.feature.games.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.illustrationBitmap
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R

internal data class GameEntry(
    val type: GameType,
    @StringRes val name: Int,
    @StringRes val description: Int,
    @DrawableRes val artwork: Int,
    @StringRes val audience: Int? = null,
)

internal val GameEntries =
    listOf(
        GameEntry(
            GameType.INDIZI,
            R.string.games_name_indizi,
            R.string.games_desc_indizi,
            R.drawable.games_clues,
            R.string.games_audience_friends,
        ),
        GameEntry(
            GameType.ALBUM,
            R.string.games_name_album,
            R.string.games_desc_album,
            R.drawable.games_archive,
            R.string.games_audience_friends,
        ),
        GameEntry(
            GameType.PRIORITA,
            R.string.games_name_priorita,
            R.string.games_desc_priorita,
            R.drawable.games_duet,
            R.string.games_audience_couple,
        ),
        GameEntry(GameType.PIU_MENO, R.string.games_name_piu_meno, R.string.games_desc_piu_meno, R.drawable.games_scale),
        GameEntry(GameType.QUESTO_QUELLO, R.string.games_name_questo_quello, R.string.games_desc_questo_quello, R.drawable.games_fork),
        GameEntry(GameType.TRENTASEI, R.string.games_name_trentasei, R.string.games_desc_trentasei, R.drawable.games_letters),
        GameEntry(GameType.REGALI, R.string.games_name_regali, R.string.games_desc_regali, R.drawable.games_gift),
    )

@Composable
internal fun GameArtwork(
    @DrawableRes artwork: Int,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
) {
    val name = LocalContext.current.resources.getResourceEntryName(artwork)
    val bitmap = illustrationBitmap(name) ?: GameAssets.rememberArtwork(artwork)
    if (bitmap == null) {
        // The cover can still be decoding after a cold start or a memory trim.
        val colors = PeopleHubTheme.colors
        val velvet = remember(colors) { Brush.radialGradient(listOf(colors.g5, colors.surface)) }
        val spark = remember { starPath(4, 1f, 0.24f) }
        Canvas(modifier) {
            drawRect(velvet)
            translate(center.x, center.y) {
                scale(size.minDimension * 0.16f, Offset.Zero) { drawPath(spark, colors.g1) }
            }
        }
        return
    }
    Image(
        bitmap = bitmap,
        alignment = alignment,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}
