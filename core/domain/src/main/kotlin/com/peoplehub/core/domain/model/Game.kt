package com.peoplehub.core.domain.model

/**
 * The games of the Games section. [key] is what Firestore stores in `gameAnswers.game` and what the
 * MCP server filters on.
 */
enum class GameType(
    val key: String,
) {
    PIU_MENO("piu_meno"),
    QUESTO_QUELLO("questo_quello"),
    TRENTASEI("trentasei"),
    REGALI("regali"),
    INDIZI("indizi"),
    ALBUM("album"),
    PRIORITA("priorita"),
    ;

    companion object {
        /** The game stored as [key], or `null` for a missing or unknown value. */
        fun fromKey(key: String?): GameType? = entries.firstOrNull { it.key == key }
    }
}

/**
 * How close the user's guess came to the person's real answer. [key] is the stored value of
 * `gameAnswers.outcome`.
 */
enum class GameOutcome(
    val key: String,
) {
    MATCH("match"),
    CLOSE("close"),
    MISS("miss"),
    ;

    companion object {
        /** The outcome stored as [key], or `null` for a missing or unknown value. */
        fun fromKey(key: String?): GameOutcome? = entries.firstOrNull { it.key == key }
    }
}

/**
 * One card played in a game. Games are played in person on the user's phone: the person answers
 * first (hidden), then the user guesses, then both are revealed.
 *
 * @property id the `gameAnswers` document id (a UUID); empty for an answer not stored yet, which gets
 * one when it is saved.
 * @property sessionId the UUID of the match, shared by every answer of one match.
 * @property itemId the card's id in its deck, e.g. `"pm-042"`.
 * @property category the Italian category the card is projected under in the person's interests,
 * e.g. `"Cibo"` or `"Partner · Carattere"`.
 * @property prompt the text shown (already in the person's gender), kept for the history.
 * @property real the person's answer (a code such as `"a"` / `"piu"`, or free text), `null` when skipped.
 * @property guess the user's guess, `null` for the activities that have no guessing phase.
 * @property outcome how the guess matched, `null` for the activities without a guess.
 * @property fact the text projected into the person's interests (e.g. `"Sushi più di Pizza"`); `null`
 * when the answer says nothing worth keeping there (an "indifferent" vote, a free-text answer).
 * @property at when the answer was given, epoch millis.
 */
data class GameAnswer(
    val id: String = "",
    val personId: String,
    val sessionId: String,
    val game: GameType,
    val itemId: String,
    val category: String,
    val prompt: String,
    val real: String?,
    val guess: String?,
    val outcome: GameOutcome?,
    val fact: String?,
    val at: Long,
)
