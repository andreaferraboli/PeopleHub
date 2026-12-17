package com.peoplehub.core.domain.repository

import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupRecovery
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.GroupStage
import com.peoplehub.core.domain.group.LobbyGuest
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.Person
import kotlinx.coroutines.flow.Flow

/** Owner-only operations. Writes return after acknowledgement. Reads bypass local, unconfirmed snapshots. */
interface GroupGameRepository {
    suspend fun recover(): GroupRecovery

    suspend fun create(setup: GroupSetup): GroupSession

    fun stage(session: GroupSession): Flow<GroupStage>

    fun guests(session: GroupSession): Flow<List<LobbyGuest>>

    /** False if the game is already bound to another anonymous session. */
    suspend fun bind(session: GroupSession, uid: String): Boolean

    suspend fun cancelLobby(session: GroupSession)

    suspend fun readFinal(session: GroupSession): GroupFinal

    suspend fun beginImport(session: GroupSession)

    suspend fun decide(session: GroupSession, before: GroupLinks, after: GroupLinks, newPerson: Person?)

    suspend fun save(session: GroupSession, pid: String, personId: String, answers: List<GameAnswer>)

    /** Records completion durably and schedules physical deletion outside the UI lifetime. */
    suspend fun finish(session: GroupSession)

    /**
     * Publishes [next] as the rematch of the ended game [previous] (`G.next`, owner only, once) and
     * records the time on the private link: cleanup of [previous] waits at least three minutes after it.
     */
    suspend fun linkNext(previous: GroupSession, next: GroupSession)

    /**
     * Pauses [session]'s cleanup while a rematch of it is being set up, for at most 15 minutes. The
     * pause is also written on the private link (best effort), so it survives a restart.
     */
    fun holdCleanup(session: GroupSession)

    /** Ends a pause (cleanup still honours its grace periods). Unknown sessions are ignored. */
    fun releaseCleanup(session: GroupSession)
}
