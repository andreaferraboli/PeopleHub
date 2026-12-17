package com.peoplehub.core.data.group

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.peoplehub.core.data.cloud.CloudAuth
import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupRecovery
import com.peoplehub.core.domain.group.GroupSeat
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.GroupStage
import com.peoplehub.core.domain.group.LobbyGuest
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GroupGameRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

/** Owner side of docs/group-games.md. Temporary documents never pass through CloudStore's sync layer. */
internal class GroupGameRepositoryImpl
    @Inject
    constructor(
        private val db: FirebaseFirestore,
        private val auth: CloudAuth,
        private val creation: GroupCreation,
        private val results: GroupResults,
        private val cleanup: GroupCleanup,
    ) : GroupGameRepository {
        private val lifecycle = Mutex()

        private fun owner() = checkNotNull(auth.currentUid())

        private fun root(session: GroupSession) = db.document("groupGames/${session.id}")

        private fun link(session: GroupSession) =
            db.document("users/${session.ownerUid}/groupGameLinks/${session.id}").also { check(owner() == session.ownerUid) }

        override suspend fun create(setup: GroupSetup): GroupSession =
            lifecycle.withLock {
                // A previous attempt may have completed after its screen was closed.
                val uid = owner()
                scan(uid).session ?: creation.create(uid, setup)
            }

        override suspend fun recover(): GroupRecovery = lifecycle.withLock { scan(owner()) }

        private suspend fun scan(uid: String): GroupRecovery {
            db.waitForPendingWrites().await()
            val records = db.collection("users/$uid/groupGameLinks").get(Source.SERVER).await()
            check(!records.metadata.hasPendingWrites() && owner() == uid)
            var expired = false
            var pending: GroupSession? = null
            for (record in records.documents) {
                val stage = record.getString("stage")
                when (stage) {
                    "preparing" -> record.reference.delete().await()
                    "setup", "active", "importing", "cleanup" -> {
                        val session = record.session(uid)
                        when {
                            stage == "cleanup" -> cleanup.schedule(session)
                            stage == "setup" -> cleanup.deleteParents(record, uid, includeFinal = false)
                            cleanup.expired(session) -> {
                                // A retry can open a fresh lobby while the blind deletes are still in flight.
                                expired = true
                                finish(session)
                            }
                            pending == null || session.expireAt < pending.expireAt -> pending = session
                        }
                    }
                    else -> error("Invalid private game stage")
                }
            }
            check(owner() == uid)
            return GroupRecovery(pending, expired)
        }

        override fun stage(session: GroupSession): Flow<GroupStage> =
            callbackFlow<DocumentSnapshot> {
                val registration =
                    root(session).addSnapshotListener(MetadataChanges.INCLUDE) { doc, failure ->
                        if (failure != null) {
                            close(failure)
                            return@addSnapshotListener
                        }
                        if (doc != null && !doc.metadata.isFromCache && !doc.metadata.hasPendingWrites()) trySend(doc)
                    }
                awaitClose { registration.remove() }
            }.map {
                check(owner() == session.ownerUid)
                it.stageOf(session)
            }.distinctUntilChanged()

        override fun guests(session: GroupSession): Flow<List<LobbyGuest>> =
            callbackFlow<List<DocumentSnapshot>> {
                val registration =
                    root(session).collection("players").addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
                        if (failure != null) {
                            close(failure)
                            return@addSnapshotListener
                        }
                        if (snapshot != null && !snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites()) {
                            trySend(snapshot.documents)
                        }
                    }
                awaitClose { registration.remove() }
            }.map { players ->
                check(owner() == session.ownerUid)
                players.map {
                    require(it.id in seats)
                    LobbyGuest(it.id, requireNotNull(it.getString("name")), it.getString("uid") != null)
                }
            }.distinctUntilChanged()

        override suspend fun bind(session: GroupSession, uid: String): Boolean {
            require(uid.matches(Regex("[A-Za-z0-9_-]{1,128}")) && uid != session.ownerUid)
            return db
                .runTransaction { tx ->
                    check(owner() == session.ownerUid)
                    val game = tx.get(root(session))
                    game.stageOf(session)
                    val controller = game.getString("controllerUid")
                    if (controller == null) tx.update(game.reference, "controllerUid", uid)
                    controller == null || controller == uid
                }.await()
        }

        override suspend fun cancelLobby(session: GroupSession) {
            lifecycle.withLock {
                val record = link(session).get(Source.SERVER).await()
                check(!record.metadata.hasPendingWrites() && record.session(session.ownerUid) == session)
                check(root(session).get(Source.SERVER).await().stageOf(session) == GroupStage.LOBBY)
                cleanup.deleteParents(record, session.ownerUid, includeFinal = false)
            }
        }

        override suspend fun readFinal(session: GroupSession): GroupFinal {
            val record = link(session).get(Source.SERVER).await()
            check(!record.metadata.hasPendingWrites() && record.session(session.ownerUid) == session)
            check(record.getString("stage") in setOf("active", "importing"))
            val game = root(session).get(Source.SERVER).await()
            check(game.stageOf(session) == GroupStage.ENDED)
            val ids = (game.get("itemIds") as List<*>).map { it as String }
            check(ids.size.toLong() == game.getLong("roundCount"))
            check(game.getLong("roundCount") == record.getLong("roundCount"))
            val gameType = requireNotNull(GameType.fromKey(game.getString("game")))
            require(gameType in GroupSetup.games)
            return GroupFinal(
                game = gameType,
                spicy = requireNotNull(game.getBoolean("spicy")),
                // Optional: games created by older apps have no spicyOnly.
                spicyOnly = game.getBoolean("spicyOnly") ?: false,
                itemIds = ids,
                round = Math.toIntExact(requireNotNull(game.getLong("round"))),
                result = results.read(game),
                links = record.groupLinks(),
            )
        }

        override suspend fun beginImport(session: GroupSession) {
            val ref = link(session)
            db
                .runTransaction<Unit> { tx ->
                    check(tx.get(root(session)).stageOf(session) == GroupStage.ENDED)
                    val stage = tx.get(ref).getString("stage")
                    check(stage == "active" || stage == "importing")
                    if (stage == "active") tx.update(ref, "stage", "importing")
                }.await()
        }

        override suspend fun decide(session: GroupSession, before: GroupLinks, after: GroupLinks, newPerson: Person?) =
            results.decide(link(session), before, after, newPerson)

        override suspend fun save(session: GroupSession, pid: String, personId: String, answers: List<GameAnswer>) =
            results.save(link(session), pid, personId, answers)

        override suspend fun finish(session: GroupSession) {
            link(session).update("stage", "cleanup").await()
            cleanup.schedule(session)
        }

        override suspend fun seats(session: GroupSession): List<GroupSeat> {
            val game = root(session)
            check(owner() == session.ownerUid)
            val claims =
                game
                    .collection("lobby")
                    .document("claims")
                    .get(Source.SERVER)
                    .await()
            val byUid = (claims.get("byUid") as? Map<*, *>).orEmpty()
            val players = game.collection("players").get(Source.SERVER).await()
            check(!claims.metadata.hasPendingWrites() && !players.metadata.hasPendingWrites())
            return players.documents.filter { it.id in seats }.map { doc ->
                // Only a claim confirmed on both sides carries over.
                val uid = doc.getString("uid")?.takeIf { byUid[it] == doc.id }
                GroupSeat(doc.id, requireNotNull(doc.getString("name")), uid)
            }
        }

        override suspend fun linkNext(previous: GroupSession, next: GroupSession) {
            require(previous.ownerUid == next.ownerUid && previous.id != next.id)
            val ref = link(previous)
            val target = mapOf("gameId" to next.id, "code" to next.code)
            db
                .runTransaction<Unit> { tx ->
                    val game = tx.get(root(previous))
                    val record = tx.get(ref)
                    check(game.stageOf(previous) == GroupStage.ENDED)
                    check(record.getString("stage") in setOf("active", "importing", "cleanup"))
                    when (game.get("next")) {
                        null -> tx.update(game.reference, "next", target)
                        target -> Unit // A retry after an unacknowledged commit.
                        else -> error("The game already has a rematch")
                    }
                    if (record.get("nextWrittenAt") == null) tx.update(ref, "nextWrittenAt", FieldValue.serverTimestamp())
                }.await()
        }

        override fun holdCleanup(session: GroupSession) = cleanup.hold(session)

        override fun releaseCleanup(session: GroupSession) = cleanup.release(session)
    }
