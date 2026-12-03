package com.peoplehub.feature.games.deck

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Loads the game decks. An interface so ViewModels stay free of Android types and tests can fake it. */
interface DeckSource {
    suspend fun piuMeno(): Result<PiuMenoDeck>

    suspend fun questoQuello(): Result<QuestoQuelloDeck>

    suspend fun trentasei(): Result<TrentaseiDeck>

    suspend fun regali(): Result<RegaliDeck>
}

/** Reads the decks from `assets/games/` once per process and keeps the parsed result in memory. */
@Singleton
internal class AssetDeckSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : DeckSource {
        private val mutex = Mutex()
        private val cache = mutableMapOf<String, Any>()

        override suspend fun piuMeno(): Result<PiuMenoDeck> = load("piu_meno", DeckParser::parsePiuMeno)

        override suspend fun questoQuello(): Result<QuestoQuelloDeck> = load("questo_quello", DeckParser::parseQuestoQuello)

        override suspend fun trentasei(): Result<TrentaseiDeck> = load("trentasei", DeckParser::parseTrentasei)

        override suspend fun regali(): Result<RegaliDeck> = load("regali", DeckParser::parseRegali)

        private suspend fun <T : Any> load(
            name: String,
            parse: (String) -> Result<T>,
        ): Result<T> =
            mutex.withLock {
                @Suppress("UNCHECKED_CAST")
                val cached = cache[name] as T?
                if (cached != null) return@withLock Result.success(cached)
                val parsed =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.assets.open("games/$name.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                        }.mapCatching { parse(it).getOrThrow() }
                    }
                parsed.onSuccess { cache[name] = it }
            }
    }

/** Binds the asset-backed [DeckSource]. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class DeckSourceModule {
    @Binds
    abstract fun bindDeckSource(impl: AssetDeckSource): DeckSource
}
