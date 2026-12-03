package com.peoplehub.feature.games.play

/** Save state of the finished game. */
enum class SaveStatus { IDLE, SAVING, SAVED, FAILED }

/**
 * The save bookkeeping of the games, per match (`sessionId`): at most one save in flight for a match,
 * none at all once it succeeded. It is what stops a double tap, a retry while saving, or "leave" right
 * after the end of the game from saving the same match twice (and appending the 36 questions to the
 * notes twice). Keyed by match, so a save of the previous match that ends after "Play again" never
 * marks the new one. Pure; used from the main thread only.
 */
class SaveGate {
    private val statuses = HashMap<String, SaveStatus>()

    /**
     * Claims the save of [sessionId]: `true` when the caller may save now (and the match is marked
     * [SaveStatus.SAVING]), `false` while a save is in flight or once one succeeded.
     */
    fun tryBegin(sessionId: String): Boolean {
        val current = statuses[sessionId]
        if (current == SaveStatus.SAVING || current == SaveStatus.SAVED) return false
        statuses[sessionId] = SaveStatus.SAVING
        return true
    }

    /** Records how the save of [sessionId] ended: [SaveStatus.SAVED], [SaveStatus.FAILED] or [SaveStatus.IDLE] (nothing to save). */
    fun end(
        sessionId: String,
        status: SaveStatus,
    ) {
        statuses[sessionId] = status
    }

    /** The save state of [sessionId], [SaveStatus.IDLE] when it was never saved. */
    fun statusOf(sessionId: String): SaveStatus = statuses[sessionId] ?: SaveStatus.IDLE
}
