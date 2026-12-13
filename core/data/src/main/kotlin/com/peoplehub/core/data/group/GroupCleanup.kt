package com.peoplehub.core.data.group

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.peoplehub.core.data.cloud.CloudAuth
import com.peoplehub.core.data.di.DataScope
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.time.Clock
import javax.inject.Inject

/** Retains the private link and the parent until every nested write has been acknowledged. */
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

        fun expired(session: GroupSession): Boolean = clock.millis() >= session.expireAt

        /** The delay and the writes outlive navigation. A crash leaves a durable task for the next launch. */
        fun schedule(session: GroupSession) {
            scope.launch {
                if (!lock.withLock { scheduled.add(session.id) }) return@launch
                try {
                    // Any final already existed when cleanup was acknowledged. Give it a full minute
                    // even after a restart, independent of the phone's clock and any change to it.
                    delay(60_000L)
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
            if (expired(session)) {
                deleteRounds(session, Math.toIntExact(requireNotNull(link.getLong("roundCount"))), blind = true)
            } else {
                val root = db.document("groupGames/${session.id}").get(Source.SERVER).await()
                check(root.stageOf(session) == GroupStage.ENDED)
                deleteRounds(session, Math.toIntExact(requireNotNull(root.getLong("round"))), blind = false)
            }
            deleteParents(link, owner, includeFinal = true)
        }

        private suspend fun deleteRounds(session: GroupSession, count: Int, blind: Boolean) {
            require(count in 1..30)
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
    }
