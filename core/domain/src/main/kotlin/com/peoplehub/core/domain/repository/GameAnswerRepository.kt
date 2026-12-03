package com.peoplehub.core.domain.repository

import com.peoplehub.core.domain.model.GameAnswer
import kotlinx.coroutines.flow.Flow

/** Read/write access to the answers given in the games, stored per person. */
interface GameAnswerRepository {
    /** Observes every answer [personId] gave, most recent first. */
    fun observeForPerson(personId: String): Flow<List<GameAnswer>>

    /** Stores [answers], giving a fresh UUID to any answer without an id. */
    suspend fun saveAll(answers: List<GameAnswer>)
}
