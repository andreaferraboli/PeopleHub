package com.peoplehub.feature.games.deck

import com.peoplehub.core.domain.model.Gender
import kotlinx.serialization.Serializable

/**
 * The card decks of the four games, read from `assets/games/<name>.json` (Italian only). The field
 * names mirror the JSON files one to one: see the games contract for the format.
 */
@Serializable
data class PiuMenoDeck(
    val version: Int = 1,
    val cards: List<PiuMenoCard> = emptyList(),
)

/**
 * A "Più/Meno" statement. [forMale] / [forFemale] is the text shown when the person answering is a
 * man / a woman; [trait] is the short form stored in the person's interests ("Più: <trait>").
 */
@Serializable
data class PiuMenoCard(
    val id: String,
    val category: String,
    val emoji: String = "",
    val forMale: String,
    val forFemale: String,
    val trait: String,
    val spicy: Boolean = false,
)

/** The "Questo o quello" deck. */
@Serializable
data class QuestoQuelloDeck(
    val version: Int = 1,
    val pairs: List<QuestoQuelloPair> = emptyList(),
)

/** One side of a "Questo o quello" pair. */
@Serializable
data class QuestoQuelloChoice(
    val label: String,
    val emoji: String = "",
)

/** A "Questo o quello" pair: the answer is `"a"` or `"b"`. */
@Serializable
data class QuestoQuelloPair(
    val id: String,
    val category: String,
    val a: QuestoQuelloChoice,
    val b: QuestoQuelloChoice,
    val spicy: Boolean = false,
)

/** The 36 questions (Aron et al.), in three sets. */
@Serializable
data class TrentaseiDeck(
    val version: Int = 1,
    val questions: List<TrentaseiQuestion> = emptyList(),
)

/**
 * One of the 36 questions. [kind] is `"guess"` (the person answers, Andrea guesses) or `"activity"`
 * (done together, with a timer of [timerSeconds] and an optional note, no guess).
 */
@Serializable
data class TrentaseiQuestion(
    val id: String,
    val number: Int,
    val set: Int,
    val kind: String = KIND_GUESS,
    val timerSeconds: Int? = null,
    val forMale: String,
    val forFemale: String,
) {
    /** Whether this is a timed activity without the guessing phase. */
    val isActivity: Boolean get() = kind == KIND_ACTIVITY

    companion object {
        const val KIND_GUESS: String = "guess"
        const val KIND_ACTIVITY: String = "activity"
    }
}

/** The "Swipe regali" deck. */
@Serializable
data class RegaliDeck(
    val version: Int = 1,
    val gifts: List<GiftCard> = emptyList(),
)

/** A gift idea: the answer is `"yes"`, `"no"` or `"maybe"`. */
@Serializable
data class GiftCard(
    val id: String,
    val category: String,
    val emoji: String = "",
    val title: String,
    val spicy: Boolean = false,
)

/**
 * The text of a gendered card for the person answering: [forFemale] for a woman, [forMale]
 * otherwise (the game asks for the gender before starting, so `null` is only a fallback).
 */
fun gendered(
    gender: Gender?,
    forMale: String,
    forFemale: String,
): String = if (gender == Gender.FEMALE) forFemale else forMale
