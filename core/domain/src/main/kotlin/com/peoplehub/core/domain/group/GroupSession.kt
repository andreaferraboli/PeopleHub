package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender

/**
 * A reserved place. Only [name] goes to the public lobby. [pid] pins the seat (`p01`..`p19`) and is set
 * only on a rematch, so every guest keeps the seat they held in the previous game; without it the guest
 * takes the first seat no pinned guest holds.
 */
data class GroupGuest(
    val name: String,
    val personId: String? = null,
    val gender: Gender? = null,
    val pid: String? = null,
)

/** The lobby shows occupied seats without exposing even their technical UIDs to the UI. */
data class LobbyGuest(
    val pid: String,
    val name: String,
    val joined: Boolean,
)

/**
 * Options and reserved places before the host shares the code. [testBots] > 0 makes a test game: the
 * first [testBots] seats are bots played by the web controller, and nothing is ever imported.
 */
data class GroupSetup(
    val game: GameType = GameType.QUESTO_QUELLO,
    val roundCount: Int = 10,
    val spicy: Boolean = false,
    val spicyOnly: Boolean = false,
    val openJoin: Boolean = true,
    val guests: List<GroupGuest> = emptyList(),
    val testBots: Int = 0,
) {
    /** Whether [card] may be dealt with these spicy options. */
    fun admits(card: GroupCard): Boolean = admitsCard(spicy, spicyOnly, card.spicy)

    /**
     * The seat of each guest, in order: its pinned [GroupGuest.pid], otherwise the first seat that no
     * pinned guest and no earlier guest holds.
     */
    fun seatIds(): List<String> {
        val taken = guests.mapNotNullTo(mutableSetOf()) { it.pid }
        val free = SEATS.filter { it !in taken }.iterator()
        return guests.map { it.pid ?: free.next() }
    }

    companion object {
        /** Seats p01..p19 besides the host. */
        const val GUEST_LIMIT = 19

        /** Most rounds a game can have (and most cards it deals). */
        const val ROUND_LIMIT = 30

        /** The guest seats, `p01`..`p19`. */
        val SEATS: List<String> = (1..GUEST_LIMIT).map { "p" + it.toString().padStart(2, '0') }

        val games = listOf(GameType.QUESTO_QUELLO, GameType.INDIZI, GameType.REGALI, GameType.PRIORITA, GameType.PIU_MENO)

        /** Names of the bot seats of a test game, in seat order (`p01` is the first). */
        val BOT_NAMES = listOf("Bot Ada", "Bot Bruno", "Bot Carla", "Bot Dario", "Bot Elena", "Bot Fabio", "Bot Gaia", "Bot Ugo")

        /** Most bots a test game can have (one seat always stays free for a real tester). */
        val BOT_LIMIT = minOf(BOT_NAMES.size, GUEST_LIMIT - 1)

        /** Bots a new test game starts with. */
        const val DEFAULT_BOTS = 3

        /** The bot guests of a test game with [count] bots, pinned to `p01`..: never linked to a person. */
        fun bots(count: Int): List<GroupGuest> =
            BOT_NAMES.take(count).mapIndexed { index, name -> GroupGuest(name, pid = SEATS[index]) }
    }
}

/**
 * The owner and game stay pinned across reloads, even if a code is reused. [testBots] > 0: a test game
 * whose bots hold seats `p01`..`p{testBots}`.
 */
data class GroupSession(
    val ownerUid: String,
    val id: String,
    val code: String,
    val expireAt: Long,
    val testBots: Int = 0,
) {
    init {
        require(code.matches(Regex("[A-HJ-NP-Z2-9]{6}")))
        require(testBots in 0..GroupSetup.BOT_LIMIT)
    }

    /** A test game: its answers are never imported. */
    val test: Boolean get() = testBots > 0

    val url: String get() = "https://peoplehub-af26.web.app/g/$code"
}

/** Android needs only the two boundary phases. All intervening phases belong to the controller. */
enum class GroupStage { LOBBY, PLAYING, ENDED }

/** Server-confirmed input to the native import. */
data class GroupFinal(
    val game: GameType,
    val spicy: Boolean,
    val itemIds: List<String>,
    val round: Int,
    val result: GroupResult,
    val links: GroupLinks,
    val spicyOnly: Boolean = false,
    val testBots: Int = 0,
) {
    /** A test game: its answers are never imported. */
    val test: Boolean get() = testBots > 0

    /** Whether [card] may have been dealt in this game. */
    fun admits(card: GroupCard): Boolean = admitsCard(spicy, spicyOnly, card.spicy)
}

/**
 * The cards a group game may deal: only spicy ones with `spicyOnly` (which implies `spicy`), all of
 * them with `spicy`, otherwise only the non-spicy ones. `spicyOnly` without `spicy` reads as no spicy.
 */
fun admitsCard(spicy: Boolean, spicyOnly: Boolean, cardSpicy: Boolean): Boolean =
    when {
        spicy && spicyOnly -> cardSpicy
        spicy -> true
        else -> !cardSpicy
    }

/** Private ledger scan, including any interrupted session and a warning for lost imports. */
data class GroupRecovery(
    val session: GroupSession?,
    val expired: Boolean,
)
