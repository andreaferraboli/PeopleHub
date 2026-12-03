package com.peoplehub.core.data.repository

import com.peoplehub.core.data.cloud.Cloud
import com.peoplehub.core.data.cloud.CloudStore
import com.peoplehub.core.data.cloud.CloudWrite
import com.peoplehub.core.data.mapping.DocumentMapper
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.repository.GameAnswerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Firestore-backed [GameAnswerRepository] over the `gameAnswers` collection. Answers are written once
 * and never edited by the app; deleting their person tombstones them ([personCascade]).
 */
internal class GameAnswerRepositoryImpl
    @Inject
    constructor(
        private val store: CloudStore,
    ) : GameAnswerRepository {
        override fun observeForPerson(personId: String): Flow<List<GameAnswer>> =
            store
                .observe(Cloud.GAME_ANSWERS)
                .map { docs ->
                    docs
                        .mapNotNull(DocumentMapper::gameAnswerFromDoc)
                        .filter { it.personId == personId }
                        .sortedByDescending { it.at }
                }.distinctUntilChanged()

        /**
         * The first emission of the shared listener: immediate while it is running, otherwise it waits
         * for the server (never a partial cache-only list), bounded by [READ_TIMEOUT_MILLIS].
         */
        override suspend fun getForPerson(personId: String): List<GameAnswer> =
            withTimeoutOrNull(READ_TIMEOUT_MILLIS) { observeForPerson(personId).first() }
                ?: error("Game answers of $personId not read within $READ_TIMEOUT_MILLIS ms")

        override suspend fun saveAll(answers: List<GameAnswer>) =
            store.commit(
                answers.map { answer ->
                    val stored = answer.copy(id = answer.id.ifEmpty { newDocumentId() })
                    CloudWrite.Put(Cloud.GAME_ANSWERS, stored.id, DocumentMapper.gameAnswerToDoc(stored))
                },
            )

        private companion object {
            const val READ_TIMEOUT_MILLIS = 20_000L
        }
    }
