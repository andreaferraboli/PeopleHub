package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender

/** A reserved place. Only [name] goes to the public lobby. */
data class GroupGuest(
    val name: String,
    val personId: String? = null,
    val gender: Gender? = null,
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
    val openJoin: Boolean = true,
    val guests: List<GroupGuest> = emptyList(),
) {
    companion object {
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
)

/** Private ledger scan, including any interrupted session and a warning for lost imports. */
data class GroupRecovery(
    val session: GroupSession?,
    val expired: Boolean,
)
