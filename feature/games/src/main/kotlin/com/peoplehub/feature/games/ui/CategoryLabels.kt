package com.peoplehub.feature.games.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.peoplehub.feature.games.R

/**
 * The name of a deck category in the app's language. Every deck, translations included, keeps the
 * Italian `category` (a translation changes only the text of its cards), which is also what an answer
 * saves (and what the interests show as `🎲 <category>`), so the data keeps the Italian name and only
 * the label shown on screen is translated. A category without a
 * translation (a new deck entry, "Set 2" of the 36 questions) is shown as it is.
 */
@Composable
@ReadOnlyComposable
fun categoryLabel(category: String): String = CategoryLabels.labelRes(category)?.let { stringResource(it) } ?: category

/** The Italian deck category -> its display string. */
internal object CategoryLabels {
    private val labels: Map<String, Int> =
        mapOf(
            "Abitudini" to R.string.games_category_abitudini,
            "Amore" to R.string.games_category_amore,
            "Aspetto" to R.string.games_category_aspetto,
            "Benessere" to R.string.games_category_benessere,
            "Carattere" to R.string.games_category_carattere,
            "Casa" to R.string.games_category_casa,
            "Cibo" to R.string.games_category_cibo,
            "Cibo e vino" to R.string.games_category_cibo_vino,
            "Comunicazione" to R.string.games_category_comunicazione,
            "Esperienze" to R.string.games_category_esperienze,
            "Fatto a mano" to R.string.games_category_fatto_a_mano,
            "Film e serie" to R.string.games_category_film_serie,
            "Libri e cultura" to R.string.games_category_libri_cultura,
            "Musica" to R.string.games_category_musica,
            "Oggetti" to R.string.games_category_oggetti,
            "Piccante" to R.string.games_category_piccante,
            "Romanticismo" to R.string.games_category_romanticismo,
            "Tecnologia" to R.string.games_category_tecnologia,
            "Tempo libero" to R.string.games_category_tempo_libero,
            "Viaggi" to R.string.games_category_viaggi,
            "Vita insieme" to R.string.games_category_vita_insieme,
            "Weekend" to R.string.games_category_weekend,
            "Indizi · Rituali" to R.string.games_cat_clue_ritual,
            "Indizi · Curiosità" to R.string.games_cat_clue_curiosity,
            "Indizi · Scelte" to R.string.games_cat_clue_choice,
            "Album · Oggetti" to R.string.games_cat_album_objects,
            "Album · Luoghi" to R.string.games_cat_album_places,
            "Album · Tradizioni" to R.string.games_cat_album_traditions,
            "Coppia · Cura" to R.string.games_cat_duet_care,
            "Coppia · Quotidiano" to R.string.games_cat_duet_daily,
            "Coppia · Progetti" to R.string.games_cat_duet_plans,
            "Indizi · Piccante" to R.string.games_cat_clue_spicy,
            "Coppia · Piccante" to R.string.games_cat_duet_spicy,
        )

    /** The string resource that names [category], or `null` when it has none. */
    @StringRes
    fun labelRes(category: String): Int? = labels[category]
}
