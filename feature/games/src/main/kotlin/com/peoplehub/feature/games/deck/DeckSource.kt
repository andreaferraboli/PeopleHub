package com.peoplehub.feature.games.deck

import android.content.Context
import android.util.Log
import com.peoplehub.core.domain.model.GameType
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads the game decks, each in the app's language ([LocalizedDeck.play]) together with the Italian
 * deck it was translated from ([LocalizedDeck.canonical], what gets saved). An interface so ViewModels
 * stay free of Android types and tests can fake it.
 */
interface DeckSource {
    suspend fun piuMeno(): Result<LocalizedDeck<PiuMenoDeck>>

    suspend fun questoQuello(): Result<LocalizedDeck<QuestoQuelloDeck>>

    suspend fun trentasei(): Result<LocalizedDeck<TrentaseiDeck>>

    suspend fun regali(): Result<LocalizedDeck<RegaliDeck>>

    suspend fun portrait(game: GameType): Result<LocalizedDeck<PortraitDeck>>
}

/**
 * Reads the decks from `assets/games/` (Italian, always) and, when the app is not in Italian, the
 * translation in `assets/games/en/` ([DeckLocalization]); the parsed result stays in memory, per
 * language. The language is the current default locale, which the app sets to the language chosen in
 * the settings (or the device's). A missing or unreadable translation plays the Italian deck (and is
 * logged); a missing or unreadable Italian deck is a failure.
 */
@Singleton
internal class AssetDeckSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : DeckSource {
        private val mutex = Mutex()
        private val cache = mutableMapOf<String, Any>()

        override suspend fun piuMeno(): Result<LocalizedDeck<PiuMenoDeck>> =
            load("piu_meno", DeckParser::parsePiuMeno, DeckLocalization::piuMeno)

        override suspend fun questoQuello(): Result<LocalizedDeck<QuestoQuelloDeck>> =
            load("questo_quello", DeckParser::parseQuestoQuello, DeckLocalization::questoQuello)

        override suspend fun trentasei(): Result<LocalizedDeck<TrentaseiDeck>> =
            load("trentasei", DeckParser::parseTrentasei, DeckLocalization::trentasei)

        override suspend fun regali(): Result<LocalizedDeck<RegaliDeck>> =
            load("regali", DeckParser::parseRegali, DeckLocalization::regali)

        override suspend fun portrait(game: GameType): Result<LocalizedDeck<PortraitDeck>> =
            load(game.key, { text -> DeckParser.parsePortrait(text, game != GameType.ALBUM) }, DeckLocalization::portrait)

        private suspend fun <T : Any> load(
            name: String,
            parse: (String) -> Result<T>,
            localize: (T, T?) -> T,
        ): Result<LocalizedDeck<T>> =
            mutex.withLock {
                val folder = DeckLocalization.translationFolder(Locale.getDefault().language)
                val key = "${folder.orEmpty()}/$name"

                @Suppress("UNCHECKED_CAST")
                val cached = cache[key] as LocalizedDeck<T>?
                if (cached != null) return@withLock Result.success(cached)
                val loaded =
                    withContext(Dispatchers.IO) {
                        read("games/$name.json", parse).map { canonical ->
                            val translated = folder?.let { readTranslation("games/$it/$name.json", parse) }
                            LocalizedDeck(play = localize(canonical, translated), canonical = canonical)
                        }
                    }
                loaded.onSuccess { cache[key] = it }
            }

        /** The translated deck at [path], or `null` (logged) when it is missing or unreadable. */
        private fun <T : Any> readTranslation(
            path: String,
            parse: (String) -> Result<T>,
        ): T? =
            read(path, parse)
                .onFailure { Log.w(TAG, "Translation $path not readable, playing the Italian deck", it) }
                .getOrNull()

        private fun <T : Any> read(
            path: String,
            parse: (String) -> Result<T>,
        ): Result<T> =
            runCatching {
                val text =
                    context.assets
                        .open(path)
                        .use { it.readBytes() }
                        .toString(Charsets.UTF_8)
                parse(text).getOrThrow()
            }

        private companion object {
            const val TAG = "DeckSource"
        }
    }

/** Binds the asset-backed [DeckSource]. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class DeckSourceModule {
    @Binds
    abstract fun bindDeckSource(impl: AssetDeckSource): DeckSource
}
