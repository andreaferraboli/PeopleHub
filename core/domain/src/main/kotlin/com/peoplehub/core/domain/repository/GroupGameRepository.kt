package com.peoplehub.core.domain.repository

import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupRecovery
import com.peoplehub.core.domain.group.GroupSeat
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

    /** Server-confirmed seats of a game with the anonymous UID that claimed each one, read for a rematch. */
    suspend fun seats(session: GroupSession): List<GroupSeat>

    /**
     * Publishes [next] as the rematch of the ended game [previous] (`G.next`, owner only, once) and
     * records the time on the private link: cleanup of [previous] waits at least three minutes after it.
     */
    suspend fun linkNext(previous: GroupSession, next: GroupSession)

    /** Keeps [session]'s cleanup waiting in this process, e.g. while a rematch is being set up. */
    fun holdCleanup(session: GroupSession)

    /** Lets a held cleanup run (it still honours its grace periods). Unknown sessions are ignored. */
    fun releaseCleanup(session: GroupSession)
}
