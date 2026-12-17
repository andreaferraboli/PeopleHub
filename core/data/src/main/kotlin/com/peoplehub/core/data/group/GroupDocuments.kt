package com.peoplehub.core.data.group

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.GroupStage
import com.peoplehub.core.domain.model.Gender

internal val seats = (1..19).map { "p" + it.toString().padStart(2, '0') }

internal fun GroupLinks.fields(): Map<String, Any> =
    mapOf(
        "personIds" to personIds,
        "genders" to genders.mapValues { it.value.name.lowercase() },
        "saved" to saved.toList(),
        "skipped" to skipped.toList(),
    )

internal fun DocumentSnapshot.groupLinks(): GroupLinks {
    fun bindings(key: String) =
        (get(key) as Map<*, *>).entries.associate { (pid, value) ->
            require(pid is String && pid in seats && value is String)
            pid to value
        }

    fun decisions(key: String) =
        (get(key) as List<*>).mapTo(mutableSetOf()) {
            require(it is String && it in seats)
            it
        }

    return GroupLinks(
        personIds = bindings("personIds"),
        genders = bindings("genders").mapValues { (_, code) -> Gender.entries.single { it.name.lowercase() == code } },
        saved = decisions("saved"),
        skipped = decisions("skipped"),
    )
}

internal fun GroupSetup.reservations(): GroupLinks {
    val linked = guests.mapIndexedNotNull { index, guest -> guest.personId?.let { seats[index] to guest } }.toMap()
    return GroupLinks(
        personIds = linked.mapValues { requireNotNull(it.value.personId) },
        genders = linked.mapNotNull { (pid, guest) -> guest.gender?.let { pid to it } }.toMap(),
    )
}

/**
 * Rematch seats taken over from the previous game: `lobby/claims.byUid` maps each carried anonymous
 * UID to the seat its guest now holds, matching `players/{pid}.uid`.
 */
internal fun GroupSetup.claims(): Map<String, String> =
    guests.mapIndexedNotNull { index, guest -> guest.uid?.let { it to seats[index] } }.toMap()

/** Explicit allow-list. The public document never receives the private reservations. */
internal fun GroupSetup.publicFields(owner: String, code: String, expiry: Timestamp): Map<String, Any?> =
    mapOf(
        "ownerUid" to owner,
        "controllerUid" to null,
        "code" to code,
        "game" to game.key,
        "roundCount" to roundCount,
        "spicy" to spicy,
        // Optional in the contract (absent = false). True only together with spicy.
        "spicyOnly" to (spicy && spicyOnly),
        "openJoin" to openJoin,
        "createdAt" to FieldValue.serverTimestamp(),
        "expireAt" to expiry,
        "phase" to "lobby",
        "phaseStartedAt" to FieldValue.serverTimestamp(),
        "round" to 0,
        "itemIds" to emptyList<String>(),
        "optionCount" to 0,
        "protagonistId" to null,
        "guessStartedAt" to null,
        "endRequested" to false,
    )

internal fun DocumentSnapshot.session(owner: String): GroupSession =
    GroupSession(owner, id, requireNotNull(getString("code")), requireNotNull(getTimestamp("expireAt")).toDate().time)

internal fun DocumentSnapshot.stageOf(session: GroupSession): GroupStage {
    check(id == session.id && getString("ownerUid") == session.ownerUid && getString("code") == session.code)
    check(getTimestamp("expireAt")?.toDate()?.time == session.expireAt)
    return when (getString("phase")) {
        "lobby" -> GroupStage.LOBBY
        "answer", "guess", "reveal", "leaderboard" -> GroupStage.PLAYING
        "ended" -> GroupStage.ENDED
        else -> error("Invalid game phase")
    }
}
