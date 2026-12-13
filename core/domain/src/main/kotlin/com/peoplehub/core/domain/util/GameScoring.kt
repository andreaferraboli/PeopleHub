package com.peoplehub.core.domain.util

import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import kotlin.math.abs

/**
 * Shared verdict and fact rules for structured games, used by both one-phone play and group
 * imports so both modes score answers and project facts identically.
 */
object GameScoring {
    const val QUESTO_QUELLO_A: String = "a"
    const val QUESTO_QUELLO_B: String = "b"

    const val PIU_MENO_LESS: String = "meno"
    const val PIU_MENO_NEUTRAL: String = "indiff"
    const val PIU_MENO_MORE: String = "piu"

    /** The three Più/Meno votes in scale order (less, neutral, more). */
    val piuMenoScale: List<String> = listOf(PIU_MENO_LESS, PIU_MENO_NEUTRAL, PIU_MENO_MORE)

    const val REGALI_YES: String = "yes"
    const val REGALI_NO: String = "no"
    const val REGALI_MAYBE: String = "maybe"

    /** Protocol maximum number of options for Indizi and Priorità cards. */
    const val MAX_PORTRAIT_OPTIONS: Int = 5

    /** Computes the verdict of [real] against [guess] for any of the five structured games. */
    fun score(
        game: GameType,
        real: String,
        guess: String,
        optionCount: Int = MAX_PORTRAIT_OPTIONS,
    ): GameOutcome =
        when (game) {
            GameType.QUESTO_QUELLO -> if (real == guess) GameOutcome.MATCH else GameOutcome.MISS
            GameType.REGALI ->
                when {
                    real == guess -> GameOutcome.MATCH
                    real == REGALI_MAYBE || guess == REGALI_MAYBE -> GameOutcome.CLOSE
                    else -> GameOutcome.MISS
                }
            GameType.PIU_MENO -> scoreScale(real, guess)
            GameType.INDIZI, GameType.PRIORITA -> scorePortrait(game, real, guess, optionCount)
            GameType.TRENTASEI, GameType.ALBUM -> throw IllegalArgumentException("Unsupported structured game: $game")
        }

    /** Questo o quello fact naming the chosen side first, or `null` for an unknown code. */
    fun factQuestoQuello(
        aLabel: String,
        bLabel: String,
        real: String,
    ): GameFact? =
        when (real) {
            QUESTO_QUELLO_A -> GameFact.Prefers(chosen = aLabel, other = bLabel)
            QUESTO_QUELLO_B -> GameFact.Prefers(chosen = bLabel, other = aLabel)
            else -> null
        }

    /** Più/Meno fact, or `null` for neutral/unknown votes. */
    fun factPiuMeno(
        trait: String,
        real: String,
    ): GameFact? =
        when (real) {
            PIU_MENO_MORE -> GameFact.More(trait)
            PIU_MENO_LESS -> GameFact.Less(trait)
            else -> null
        }

    /** Swipe regali fact, or `null` for maybe/unknown votes. */
    fun factRegali(
        title: String,
        real: String,
    ): GameFact? =
        when (real) {
            REGALI_YES -> GameFact.Yes(title)
            REGALI_NO -> GameFact.No(title)
            else -> null
        }

    /**
     * Parses a canonical decimal portrait code (1 index for [GameType.INDIZI], 2 distinct indices
     * separated by `,` for [GameType.PRIORITA]) within `0 until optionCount`, or `null` if invalid.
     */
    fun portraitIndices(
        game: GameType,
        code: String,
        optionCount: Int,
    ): List<Int>? {
        val size =
            when (game) {
                GameType.INDIZI -> 1
                GameType.PRIORITA -> 2
                else -> 0
            }
        val parts = if (size > 0) code.split(',') else emptyList()
        val parsed =
            if (parts.size == size && size > 0) {
                parts.mapNotNull { part ->
                    part.toIntOrNull()?.takeIf { it in 0 until optionCount && it.toString() == part }
                }
            } else {
                emptyList()
            }
        return parsed.takeIf { it.size == size && size > 0 && it.distinct().size == size }
    }

    /** Resolves a portrait code into the selected option labels, or an empty list when invalid. */
    fun portraitOptions(
        game: GameType,
        options: List<String>,
        code: String,
    ): List<String> = portraitIndices(game, code, options.size)?.map { options[it] }.orEmpty()

    /** Indizi / Priorità fact joining selected labels with `" → "`, or `null` when invalid. */
    fun factPortrait(
        game: GameType,
        subject: String,
        options: List<String>,
        real: String,
    ): GameFact? =
        portraitOptions(game, options, real)
            .takeIf { it.isNotEmpty() }
            ?.let { GameFact.Detail(subject, it.joinToString(" → ")) }

    /** True when [code] is a syntactically valid protocol value for a group [game]. */
    fun isValidGroupCode(
        game: GameType,
        code: String,
    ): Boolean =
        when (game) {
            GameType.QUESTO_QUELLO -> code == QUESTO_QUELLO_A || code == QUESTO_QUELLO_B
            GameType.REGALI -> code == REGALI_YES || code == REGALI_NO || code == REGALI_MAYBE
            GameType.PIU_MENO -> code in piuMenoScale
            GameType.INDIZI, GameType.PRIORITA -> portraitIndices(game, code, MAX_PORTRAIT_OPTIONS) != null
            GameType.TRENTASEI, GameType.ALBUM -> false
        }

    private fun scoreScale(
        real: String,
        guess: String,
    ): GameOutcome {
        val a = piuMenoScale.indexOf(real)
        val b = piuMenoScale.indexOf(guess)
        return when {
            a < 0 || b < 0 -> GameOutcome.MISS
            a == b -> GameOutcome.MATCH
            abs(a - b) == 1 -> GameOutcome.CLOSE
            else -> GameOutcome.MISS
        }
    }

    private fun scorePortrait(
        game: GameType,
        real: String,
        guess: String,
        optionCount: Int,
    ): GameOutcome {
        val actual = portraitIndices(game, real, optionCount)
        val predicted = portraitIndices(game, guess, optionCount)
        return when {
            actual == null || predicted == null -> GameOutcome.MISS
            actual == predicted -> GameOutcome.MATCH
            game == GameType.PRIORITA && actual.first() == predicted.first() -> GameOutcome.CLOSE
            else -> GameOutcome.MISS
        }
    }
}
