package com.peoplehub.core.domain.repository

import com.peoplehub.core.domain.model.GameAnswer
import kotlinx.coroutines.flow.Flow

/** Read/write access to the answers given in the games, stored per person. */
interface GameAnswerRepository {
    /** Observes every answer [personId] gave, most recent first. */
    fun observeForPerson(personId: String): Flow<List<GameAnswer>>

    /**
     * One-shot read of every answer [personId] gave, most recent first, as the server has them. Never
     * waits forever: throws when the server does not answer in time (offline), so the caller can
     * report the failure and retry instead of hanging.
     */
    suspend fun getForPerson(personId: String): List<GameAnswer>

    /** Stores [answers], giving a fresh UUID to any answer without an id. Saving the same id twice overwrites it. */
    suspend fun saveAll(answers: List<GameAnswer>)
}
