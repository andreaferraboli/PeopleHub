package com.peoplehub.core.data.group

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject

/** Each stage is committed together with the data it describes. Recovery always starts at the private link. */
internal class GroupCreation
    @Inject
    constructor(
        private val db: FirebaseFirestore,
    ) {
        private val random = SecureRandom()

        suspend fun create(owner: String, setup: GroupSetup): GroupSession {
            val id = UUID.randomUUID().toString()
            val link = db.document("users/$owner/groupGameLinks/$id")
            val root = db.document("groupGames/$id")
            val session = reserve(owner, link, root, setup)
            val batch = db.batch()
            batch.set(root.collection("lobby").document("claims"), mapOf("byUid" to emptyMap<String, String>()))
            // A rematch keeps each guest on their previous seat (pinned pid), always unclaimed.
            setup.guests.zip(setup.seatIds()).forEach { (guest, pid) ->
                batch.set(root.collection("players").document(pid), mapOf("name" to guest.name, "uid" to null))
            }
            batch.update(link, "stage", "active")
            batch.commit().await()
            return session
        }

        private suspend fun reserve(
            owner: String,
            link: DocumentReference,
            root: DocumentReference,
            setup: GroupSetup,
        ): GroupSession {
            repeat(5) {
                val code = (1..6).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
                val anchor = prepare(link, code, setup)
                val expiry = Timestamp(anchor.seconds + 86_400L, anchor.nanoseconds)
                val batch = db.batch()
                batch.set(root, setup.publicFields(owner, code, expiry))
                batch.set(db.document("groupCodes/$code"), mapOf("gameId" to root.id, "expireAt" to expiry))
                batch.update(link, mapOf("stage" to "setup", "code" to code, "expireAt" to expiry))
                try {
                    batch.commit().await()
                    return GroupSession(owner, root.id, code, expiry.toDate().time, test = setup.testBots > 0)
                } catch (failure: FirebaseFirestoreException) {
                    val confirmed = link.get(Source.SERVER).await()
                    check(!confirmed.metadata.hasPendingWrites())
                    if (confirmed.getString("stage") == "setup") return confirmed.session(owner)
                    if (confirmed.getString("stage") != "preparing" || failure.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        throw failure
                    }
                    // Collision or stale anchor. Renew both without creating a second game.
                }
            }
            error("Could not reserve a lobby code")
        }

        private suspend fun prepare(link: DocumentReference, code: String, setup: GroupSetup): Timestamp {
            val fields =
                mapOf(
                    "stage" to "preparing",
                    "roundCount" to setup.roundCount,
                    "code" to code,
                    "anchorAt" to FieldValue.serverTimestamp(),
                    "expireAt" to null,
                )
            link.set(fields + setup.reservations().fields() + setup.privateTestFields()).await()
            return requireNotNull(link.get(Source.SERVER).await().getTimestamp("anchorAt"))
        }

        private companion object {
            const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        }
    }
