package com.peoplehub.core.data.group

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.peoplehub.core.data.cloud.CloudAuth
import com.peoplehub.core.data.di.DataScope
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.GroupStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** Retains the private link and the parent until every nested write has been acknowledged. */
@Singleton
internal class GroupCleanup
    @Inject
    constructor(
        private val db: FirebaseFirestore,
        private val auth: CloudAuth,
        private val clock: Clock,
        @DataScope private val scope: CoroutineScope,
    ) {
        private val scheduled = mutableSetOf<String>()
        private val lock = Mutex()

        /** Paused games and the end of each pause, in this process. */
        private val held = MutableStateFlow<Map<String, Long>>(emptyMap())

        /** Games whose pause ended in this process: a pause still stored on their link is stale. */
        private val released = MutableStateFlow<Set<String>>(emptySet())
        private val persisting = Mutex()

        fun expired(session: GroupSession): Boolean = clock.millis() >= session.expireAt

        /**
         * Pauses [session]'s cleanup for at most [HOLD_MAX_MILLIS] while a rematch of it is set up. The
         * end of the pause is also stored on the private link (`holdUntil`), so a restart honours it.
         */
        fun hold(session: GroupSession) {
            held.update { it + (session.id to clock.millis() + HOLD_MAX_MILLIS) }
            released.update { it - session.id }
            persist(session)
        }

        fun release(session: GroupSession) {
            if (session.id !in held.value) return
            held.update { it - session.id }
            released.update { it + session.id }
            persist(session)
        }

        /** Writes the current pause (or its end) on the link. Best effort: a missing link has nothing to pause. */
        private fun persist(session: GroupSession) {
            scope.launch {
                persisting.withLock {
                    runCatching {
                        check(auth.currentUid() == session.ownerUid)
                        val until = held.value[session.id]
                        val value: Any = until?.let { Timestamp(Date(it)) } ?: FieldValue.delete()
                        val link = db.document("users/${session.ownerUid}/groupGameLinks/${session.id}")
                        // Offline the write would wait forever and block the next one.
                        withTimeoutOrNull(PERSIST_TIMEOUT_MILLIS) { link.update("holdUntil", value).await() }
                    }.onFailure { failure ->
                        if (failure is CancellationException || failure !is Exception) throw failure
                        Log.w("GroupCleanup", "Pause not stored", failure)
                    }
                }
            }
        }

        /** The delay and the writes outlive navigation. A crash leaves a durable task for the next launch. */
        fun schedule(session: GroupSession) {
            scope.launch {
                if (!lock.withLock { scheduled.add(session.id) }) return@launch
                try {
                    // Freshly ended games keep the final readable for at least a minute.
                    // Already-expired games are blocked by Firestore rules anyway.
                    if (clock.millis() < session.expireAt + GRACE_MILLIS) delay(GRACE_MILLIS)
                    // A rematch being set up still needs the old game to publish `next` on it.
                    held.value[session.id]?.let { until ->
                        withTimeoutOrNull((until - clock.millis()).coerceAtLeast(1L)) { held.first { session.id !in it } }
                    }
                    repeat(3) { attempt ->
                        val failure = runCatching { clean(session) }.exceptionOrNull() ?: return@launch
                        if (failure !is Exception || failure is CancellationException) throw failure
                        Log.w("GroupCleanup", "Cleanup deferred", failure)
                        delay(5_000L * (attempt + 1))
                    }
                } finally {
                    lock.withLock { scheduled.remove(session.id) }
                }
            }
        }

        private suspend fun clean(session: GroupSession) {
            val owner = session.ownerUid
            check(auth.currentUid() == owner)
            val link = db.document("users/$owner/groupGameLinks/${session.id}").get(Source.SERVER).await()
            if (!link.exists()) return
            check(!link.metadata.hasPendingWrites() && link.session(owner) == session && link.getString("stage") == "cleanup")
            // A pause stored before a restart, and guests still on the old game moving to the rematch.
            val wait =
                cleanupWait(
                    now = clock.millis(),
                    holdUntil = link.getTimestamp("holdUntil")?.toDate()?.time,
                    nextWrittenAt = link.getTimestamp("nextWrittenAt")?.toDate()?.time,
                    released = session.id in released.value,
                )
            if (wait > 0) delay(wait)
            val roundCount = Math.toIntExact(requireNotNull(link.getLong("roundCount")))
            if (expired(session)) {
                deleteRounds(session, roundCount, blind = true)
            } else {
                try {
                    val root = db.document("groupGames/${session.id}").get(Source.SERVER).await()
                    check(root.stageOf(session) == GroupStage.ENDED)
                    deleteRounds(session, Math.toIntExact(requireNotNull(root.getLong("round"))), blind = false)
                } catch (failure: FirebaseFirestoreException) {
                    if (failure.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw failure
                    // Phone clock lagged behind server expiry: fall back to deterministic blind cleanup.
                    deleteRounds(session, roundCount, blind = true)
                }
            }
            deleteParents(link, owner, includeFinal = true)
        }

        private suspend fun deleteRounds(session: GroupSession, count: Int, blind: Boolean) {
            require(count in 1..GroupSetup.ROUND_LIMIT)
            for (n in 1..count) {
                check(auth.currentUid() == session.ownerUid)
                val round = db.document("groupGames/${session.id}/rounds/$n")
                val batch = db.batch()
                for (kind in listOf("answers", "guesses")) {
                    val inputs = round.collection(kind)
                    if (blind) {
                        for (pid in seats + "host") batch.delete(inputs.document(pid))
                    } else {
                        check(!expired(session)) // Restart from the private roundCount if a long sweep crossed the deadline.
                        for (doc in inputs.get(Source.SERVER).await().documents) batch.delete(doc.reference)
                    }
                }
                batch.delete(round).commit().await()
            }
        }

        suspend fun deleteParents(link: DocumentSnapshot, owner: String, includeFinal: Boolean) {
            check(auth.currentUid() == owner)
            val session = link.session(owner)
            val game = db.document("groupGames/${session.id}")
            val batch = db.batch()
            for (pid in seats) batch.delete(game.collection("players").document(pid))
            batch.delete(game.collection("lobby").document("claims"))
            if (includeFinal) batch.delete(game.collection("results").document("final"))
            batch.delete(db.document("groupCodes/${session.code}"))
            batch.delete(game)
            batch.delete(link.reference)
            batch.commit().await()
        }

        private companion object {
            const val GRACE_MILLIS = 60_000L
            const val PERSIST_TIMEOUT_MILLIS = 10_000L
        }
    }
