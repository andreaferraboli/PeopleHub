package com.peoplehub.core.data.group

/**
 * How long cleanup must still wait at [now]: until the pause of a rematch being set up ([holdUntil],
 * ignored once [released] in this process) and until three minutes after `next` was published
 * ([nextWrittenAt]). Every wait is capped at 15 minutes, whatever the stored times say.
 */
internal fun cleanupWait(now: Long, holdUntil: Long?, nextWrittenAt: Long?, released: Boolean): Long {
    val hold = holdUntil?.takeUnless { released }?.let { it - now } ?: 0L
    val next = nextWrittenAt?.let { NEXT_GRACE_MILLIS - (now - it) } ?: 0L
    return maxOf(hold, next).coerceIn(0L, HOLD_MAX_MILLIS)
}

/** Guests still on an ended game get this long to see `next` and move to the rematch. */
internal const val NEXT_GRACE_MILLIS = 180_000L

/** The longest a rematch being set up may pause the old game's cleanup. */
internal const val HOLD_MAX_MILLIS = 900_000L
