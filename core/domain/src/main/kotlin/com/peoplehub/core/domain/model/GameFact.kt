package com.peoplehub.core.domain.model

/**
 * A fact about the person learnt from one answer, kept structured so the end screen can word it in
 * the language of play, from the card as it was played. [saved] is the Italian text that goes into
 * the answer's `fact` (and from there into the interests): built from the Italian card, it is what
 * both one-phone play and group imports persist.
 */
sealed interface GameFact {
    /** The fact as it is saved, in Italian: "Più: …", "Sì: …", "X più di Y". */
    val saved: String

    /** Più/Meno: the person wants more of [trait]. */
    data class More(
        val trait: String,
    ) : GameFact {
        override val saved: String get() = "Più: $trait"
    }

    /** Più/Meno: the person wants less of [trait]. */
    data class Less(
        val trait: String,
    ) : GameFact {
        override val saved: String get() = "Meno: $trait"
    }

    /** Swipe regali: the person would like [gift]. */
    data class Yes(
        val gift: String,
    ) : GameFact {
        override val saved: String get() = "Sì: $gift"
    }

    /** Swipe regali: the person would not like [gift]. */
    data class No(
        val gift: String,
    ) : GameFact {
        override val saved: String get() = "No: $gift"
    }

    /** Questo o quello: the person picked [chosen] over [other]. */
    data class Prefers(
        val chosen: String,
        val other: String,
    ) : GameFact {
        override val saved: String get() = "$chosen più di $other"
    }

    /** A personal detail with enough context to be understood on the profile. */
    data class Detail(
        val subject: String,
        val answer: String,
    ) : GameFact {
        override val saved: String get() = "$subject: $answer"
    }
}
