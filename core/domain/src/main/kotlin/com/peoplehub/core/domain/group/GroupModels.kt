package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender

/** A player's own answer and, only when Andrea guessed it, his prediction and verdict. */
data class GroupAnswer(
    val round: Int,
    val itemId: String,
    val real: String,
    val at: Long,
    val guess: String?,
    val outcome: GameOutcome?,
)

/** One occupied seat in the final standings, identified by its slot even for namesakes. */
data class GroupPlayer(
    val pid: String,
    val name: String,
    val points: Int,
    val rank: Int,
    val answers: List<GroupAnswer>,
)

/** The fields used for the owner's recap and import from the confirmed final snapshot. */
data class GroupResult(
    val game: GameType,
    val endedAt: Long,
    val players: List<GroupPlayer>,
)

/** Private bindings and import checkpoints, never shared with guests or the web controller. */
data class GroupLinks(
    val personIds: Map<String, String> = emptyMap(),
    val genders: Map<String, Gender> = emptyMap(),
    val saved: Set<String> = emptySet(),
    val skipped: Set<String> = emptySet(),
)

internal val guestPid = Regex("p(0[1-9]|1[0-9])")

/** Italian deck data for group play. Text and option order always come from local assets. */
sealed interface GroupCard {
    val game: GameType
    val id: String
    val spicy: Boolean
    val category: String
    val prompt: String

    /** This or that, in canonical order. */
    data class Pair(
        override val id: String,
        override val category: String,
        val a: String,
        val b: String,
        override val spicy: Boolean = false,
    ) : GroupCard {
        override val game = GameType.QUESTO_QUELLO
        override val prompt = "$a o $b?"
    }

    /** Hidden Clues and Priorities share the same ordered options. */
    data class Portrait(
        override val game: GameType,
        override val id: String,
        override val category: String,
        override val prompt: String,
        val subject: String,
        val options: List<String>,
        override val spicy: Boolean = false,
    ) : GroupCard {
        init {
            require(game == GameType.INDIZI || game == GameType.PRIORITA)
            require(options.size in 3..5)
        }
    }

    /** Gift facts share one interest category across all deck categories. */
    data class Gift(
        override val id: String,
        override val prompt: String,
        override val spicy: Boolean = false,
    ) : GroupCard {
        override val game = GameType.REGALI
        override val category = "Regali"
    }

    /** Neutral card text and trait for Più/Meno, independent of any linked person's gender. */
    data class Trait(
        override val id: String,
        val deckCategory: String,
        override val prompt: String,
        val trait: String,
        override val spicy: Boolean = false,
    ) : GroupCard {
        override val game = GameType.PIU_MENO
        override val category =
            if (spicy || deckCategory == "Romanticismo") "Partner · $deckCategory" else "Più o meno · $deckCategory"
    }
}
