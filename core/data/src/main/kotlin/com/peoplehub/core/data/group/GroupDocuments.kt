package com.peoplehub.core.data.group

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.GroupStage
import com.peoplehub.core.domain.model.Gender

internal val seats = GroupSetup.SEATS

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
    val linked = guests.zip(seatIds()).mapNotNull { (guest, pid) -> guest.personId?.let { pid to guest } }.toMap()
    return GroupLinks(
        personIds = linked.mapValues { requireNotNull(it.value.personId) },
        genders = linked.mapNotNull { (pid, guest) -> guest.gender?.let { pid to it } }.toMap(),
    )
}

/** Explicit allow-list. The public document never receives the private reservations. */
internal fun GroupSetup.publicFields(owner: String, code: String, expiry: Timestamp): Map<String, Any?> =
    mapOf(
        "ownerUid" to owner,
        "controllerUid" to null,
        "code" to code,
        "game" to game.key,
        "roundCount" to roundCount,
        "spicy" to spicy,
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
    ) +
        // Optional in the contract (absent = false) and written only when true, so a game without it
        // stays valid under rules that predate the field.
        (if (spicy && spicyOnly) mapOf<String, Any?>("spicyOnly" to true) else emptyMap()) +
        // Optional too (absent = 0): only a test game carries its bot count.
        (if (testBots > 0) mapOf<String, Any?>("testBots" to testBots) else emptyMap())

/**
 * Private link marker of a test game and its bot count, written only for tests (absent = not a test), so
 * a recovered session knows which seats are bots.
 */
internal fun GroupSetup.privateTestFields(): Map<String, Any> =
    if (testBots > 0) mapOf("test" to true, "testBots" to testBots) else emptyMap()

/** Read from the owner's private link. */
internal fun DocumentSnapshot.session(owner: String): GroupSession {
    val testBots = Math.toIntExact(getLong("testBots") ?: 0L)
    // The marker and the count travel together: a test link without its count is not trusted.
    check((getBoolean("test") == true) == (testBots > 0))
    return GroupSession(
        owner,
        id,
        requireNotNull(getString("code")),
        requireNotNull(getTimestamp("expireAt")).toDate().time,
        testBots = testBots,
    )
}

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
