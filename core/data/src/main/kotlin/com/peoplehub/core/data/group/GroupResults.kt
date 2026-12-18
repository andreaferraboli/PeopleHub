package com.peoplehub.core.data.group

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.peoplehub.core.data.cloud.Cloud
import com.peoplehub.core.data.cloud.CloudAuth
import com.peoplehub.core.data.cloud.CloudDoc
import com.peoplehub.core.data.local.DeviceStore
import com.peoplehub.core.data.mapping.DocumentMapper
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupResult
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.util.GameProjection
import kotlinx.coroutines.tasks.await
import java.time.Clock
import javax.inject.Inject

/**
 * Owner-only import. The private checkpoints need server acknowledgement and atomic writes with
 * personal documents, so these transactions cannot use CloudStore's offline queue.
 */
internal class GroupResults
    @Inject
    constructor(
        private val firestore: FirebaseFirestore,
        private val auth: CloudAuth,
        private val device: DeviceStore,
        private val clock: Clock,
    ) {
        suspend fun read(root: DocumentSnapshot): GroupResult {
            val owner = checkNotNull(auth.currentUid())
            check(root.getString("ownerUid") == owner && root.getString("phase") == "ended")
            val final =
                root.reference
                    .collection("results")
                    .document("final")
                    .get(Source.SERVER)
                    .await()
            val roster = roster(root.reference)
            check(auth.currentUid() == owner)
            val game = checkNotNull(GameType.fromKey(root.getString("game")))
            require(game in GroupSetup.games)
            return GroupResultMapper.read(
                data = checkNotNull(final.data),
                game = game,
                roster = roster,
                createdAt = checkNotNull(root.getTimestamp("createdAt")),
                endedAt = checkNotNull(root.getTimestamp("phaseStartedAt")),
            )
        }

        // Verify the identity of each slot independently of the controller's results.
        private suspend fun roster(root: DocumentReference): Map<String, String> {
            val claims =
                root
                    .collection("lobby")
                    .document("claims")
                    .get(Source.SERVER)
                    .await()
                    .get("byUid") as Map<*, *>
            val players =
                root
                    .collection("players")
                    .get(Source.SERVER)
                    .await()
                    .documents
                    .associateBy { it.id }
            val names = mutableMapOf("host" to "Andrea")
            for ((uid, pid) in claims) {
                val player = players.getValue(pid as String)
                check(uid is String && player.getString("uid") == uid && pid !in names)
                names[pid] = checkNotNull(player.getString("name"))
            }
            return names
        }

        /** Compare the checkpoint inside the transaction so a retried decision cannot create a second person. */
        suspend fun decide(link: DocumentReference, before: GroupLinks, after: GroupLinks, newPerson: Person?) {
            val user = ownerOf(link)
            val sync = syncFields()
            firestore
                .runTransaction { tx ->
                    check(tx.importing(link) == before)
                    if (newPerson != null) {
                        check(newPerson.id in after.personIds.values && newPerson.id !in before.personIds.values)
                        val ref = user.collection(Cloud.PEOPLE).document(newPerson.id)
                        check(!tx.get(ref).exists())
                        tx.set(ref, DocumentMapper.personToDoc(newPerson) + sync)
                    }
                    tx.update(link, after.fields())
                    Unit
                }.await()
        }

        /** Commit a player's answers, projection and saved marker together, or none of them. */
        suspend fun save(link: DocumentReference, pid: String, personId: String, answers: List<GameAnswer>) {
            val user = ownerOf(link)
            require(pid != "host" && answers.all { it.personId == personId && it.sessionId == link.id && it.mode == "group" })
            val person = user.collection(Cloud.PEOPLE).document(personId)
            val collection = user.collection(Cloud.GAME_ANSWERS)
            val sync = syncFields()
            val history = if (answers.isEmpty()) emptyList() else history(user, personId, answers)
            firestore
                .runTransaction { tx ->
                    val links = tx.importing(link)
                    check(links.personIds[pid] == personId && pid !in links.skipped)
                    if (pid in links.saved) return@runTransaction Unit
                    val snapshot = tx.get(person)
                    check(snapshot.getBoolean(Cloud.DELETED) == false)
                    if (answers.isNotEmpty()) {
                        for (answer in answers) {
                            tx.set(collection.document(answer.id), DocumentMapper.gameAnswerToDoc(answer) + sync, SetOptions.merge())
                        }
                        val current = DocumentMapper.personFromDoc(snapshot.cloudDoc(), photoPath = null, lastCheckInAt = null)
                        val interests = GameProjection.project(current.interests, history)
                        if (current.interests != interests) {
                            val entries = interests.map { mapOf("key" to it.key, "value" to it.value) }
                            tx.update(person, sync + ("interests" to entries))
                        }
                    }
                    tx.update(link, "saved", FieldValue.arrayUnion(pid))
                    Unit
                }.await()
        }

        private suspend fun history(user: DocumentReference, personId: String, answers: List<GameAnswer>): List<GameAnswer> {
            val ids = answers.mapTo(mutableSetOf()) { it.id }
            val snapshot =
                user
                    .collection(Cloud.GAME_ANSWERS)
                    .whereEqualTo("personId", personId)
                    .get(Source.SERVER)
                    .await()
            check(!snapshot.metadata.hasPendingWrites())
            return snapshot.documents
                .filter { it.id !in ids && it.getBoolean(Cloud.DELETED) == false }
                .mapNotNull { DocumentMapper.gameAnswerFromDoc(it.cloudDoc()) } + answers
        }

        private fun DocumentSnapshot.cloudDoc() = CloudDoc(id, checkNotNull(data))

        private fun ownerOf(link: DocumentReference): DocumentReference =
            checkNotNull(link.parent.parent).also { check(it.id == auth.currentUid()) }

        private fun Transaction.importing(link: DocumentReference): GroupLinks {
            val owner = ownerOf(link)
            val root = get(firestore.collection("groupGames").document(link.id))
            check(root.getString("ownerUid") == owner.id && root.getString("phase") == "ended")
            val snapshot = get(link)
            check(snapshot.getString("stage") == "importing")
            // Hard stop: nothing from a test game ever reaches gameAnswers, people or interests.
            check(snapshot.getBoolean("test") != true && root.get("testBots") == null)
            return snapshot.groupLinks()
        }

        private suspend fun syncFields(): Map<String, Any> =
            mapOf(
                Cloud.UPDATED_AT to clock.millis(),
                Cloud.SERVER_UPDATED_AT to FieldValue.serverTimestamp(),
                Cloud.UPDATED_BY to Cloud.androidTag(device.installId()),
                Cloud.DELETED to false,
            )
    }
