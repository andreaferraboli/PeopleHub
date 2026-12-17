package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender

/**
 * A reserved place. Only [name] goes to the public lobby. [uid] is set only on a rematch: the anonymous
 * UID of the guest who held this seat in the previous game, so the new seat starts already claimed.
 */
data class GroupGuest(
    val name: String,
    val personId: String? = null,
    val gender: Gender? = null,
    val uid: String? = null,
)

/** The lobby shows occupied seats without exposing even their technical UIDs to the UI. */
data class LobbyGuest(
    val pid: String,
    val name: String,
    val joined: Boolean,
)

/** Options and reserved places before the host shares the code. */
data class GroupSetup(
    val game: GameType = GameType.QUESTO_QUELLO,
    val roundCount: Int = 10,
    val spicy: Boolean = false,
    val spicyOnly: Boolean = false,
    val openJoin: Boolean = true,
    val guests: List<GroupGuest> = emptyList(),
) {
    /** Whether [card] may be dealt with these spicy options. */
    fun admits(card: GroupCard): Boolean = admitsCard(spicy, spicyOnly, card.spicy)

    companion object {
        /** Seats p01..p19 besides the host. */
        const val GUEST_LIMIT = 19

        val games = listOf(GameType.QUESTO_QUELLO, GameType.INDIZI, GameType.REGALI, GameType.PRIORITA, GameType.PIU_MENO)
    }
}

/** The owner and game stay pinned across reloads, even if a code is reused. */
data class GroupSession(
    val ownerUid: String,
    val id: String,
    val code: String,
    val expireAt: Long,
) {
    init {
        require(code.matches(Regex("[A-HJ-NP-Z2-9]{6}")))
    }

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
) {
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

/** A seat of a finished game as the rematch carries it over: [uid] is null when nobody claimed it. */
data class GroupSeat(
    val pid: String,
    val name: String,
    val uid: String?,
)

/** Private ledger scan, including any interrupted session and a warning for lost imports. */
data class GroupRecovery(
    val session: GroupSession?,
    val expired: Boolean,
)
