package com.peoplehub.feature.games.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.feature.games.R

internal data class GameEntry(
    val type: GameType,
    @StringRes val name: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
    @DrawableRes val artwork: Int? = null,
    @StringRes val audience: Int? = null,
)

internal val GameEntries =
    listOf(
        GameEntry(
            GameType.INDIZI,
            R.string.games_name_indizi,
            R.string.games_desc_indizi,
            VellutoIcons.Lock,
            R.drawable.games_clues,
            R.string.games_audience_friends,
        ),
        GameEntry(
            GameType.ALBUM,
            R.string.games_name_album,
            R.string.games_desc_album,
            VellutoIcons.Users,
            R.drawable.games_archive,
            R.string.games_audience_family,
        ),
        GameEntry(
            GameType.PRIORITA,
            R.string.games_name_priorita,
            R.string.games_desc_priorita,
            VellutoIcons.Heart,
            R.drawable.games_duet,
            R.string.games_audience_couple,
        ),
        GameEntry(GameType.PIU_MENO, R.string.games_name_piu_meno, R.string.games_desc_piu_meno, VellutoIcons.ArrowUpDown),
        GameEntry(GameType.QUESTO_QUELLO, R.string.games_name_questo_quello, R.string.games_desc_questo_quello, VellutoIcons.Sparkles),
        GameEntry(GameType.TRENTASEI, R.string.games_name_trentasei, R.string.games_desc_trentasei, VellutoIcons.Heart),
        GameEntry(GameType.REGALI, R.string.games_name_regali, R.string.games_desc_regali, VellutoIcons.Gift),
    )
