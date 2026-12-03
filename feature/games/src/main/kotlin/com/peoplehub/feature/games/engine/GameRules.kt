package com.peoplehub.feature.games.engine

import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.feature.games.deck.GiftCard
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.deck.QuestoQuelloPair
import com.peoplehub.feature.games.deck.TrentaseiQuestion
import com.peoplehub.feature.games.deck.gendered

/**
 * The rules of one game over its card type [C]: how a card is identified, shown, scored and turned
 * into a fact about the person. Pure, so every rule is unit-tested.
 */
interface GameRules<C> {
    val type: GameType
    val order: TurnOrder

    fun itemId(card: C): String

    /** Category written on the answer (Italian, as the interests projection shows it). */
    fun category(card: C): String

    /** The text shown for [card] to a person of [gender]. */
    fun prompt(
        card: C,
        gender: Gender?,
    ): String

    /** The text of [card] in a list such as the end-of-game recap; the whole [prompt] by default. */
    fun shortPrompt(
        card: C,
        gender: Gender?,
    ): String = prompt(card, gender)

    /**
     * The readable form of [answer] (an answer code or free text) on [card], as the end-of-game recap
     * shows it: the chosen side, "Più", "Sì"... Free text and unknown codes are returned as they are.
     */
    fun answerLabel(
        card: C,
        answer: String,
    ): String = answer

    /** Whether Andrea guesses this card (false for the 36 questions' activities). */
    fun needsGuess(card: C): Boolean = true

    /** The outcome of [real] against [guess]; `null` = judged by the person at the reveal. */
    fun score(
        card: C,
        real: String,
        guess: String,
    ): GameOutcome?

    /** The fact to project into the person's interests, or `null` to keep it out. */
    fun fact(
        card: C,
        real: String,
    ): String?
}

/** Più/Meno: "piu" | "indiff" | "meno", adjacent answers are close, opposite ones a miss. */
object PiuMenoRules : GameRules<PiuMenoCard> {
    const val MORE: String = "piu"
    const val NEUTRAL: String = "indiff"
    const val LESS: String = "meno"

    /** The three votes in scale order (less, neutral, more). */
    val scale: List<String> = listOf(LESS, NEUTRAL, MORE)

    override val type: GameType = GameType.PIU_MENO
    override val order: TurnOrder = TurnOrder.PER_CARD

    override fun itemId(card: PiuMenoCard): String = card.id

    override fun category(card: PiuMenoCard): String = "Partner · ${card.category}"

    override fun prompt(
        card: PiuMenoCard,
        gender: Gender?,
    ): String = gendered(gender, card.forMale, card.forFemale)

    override fun score(
        card: PiuMenoCard,
        real: String,
        guess: String,
    ): GameOutcome {
        val a = scale.indexOf(real)
        val b = scale.indexOf(guess)
        return when {
            a < 0 || b < 0 -> GameOutcome.MISS
            a == b -> GameOutcome.MATCH
            kotlin.math.abs(a - b) == 1 -> GameOutcome.CLOSE
            else -> GameOutcome.MISS
        }
    }

    override fun answerLabel(
        card: PiuMenoCard,
        answer: String,
    ): String =
        when (answer) {
            MORE -> "Più"
            NEUTRAL -> "Indifferente"
            LESS -> "Meno"
            else -> answer
        }

    override fun fact(
        card: PiuMenoCard,
        real: String,
    ): String? =
        when (real) {
            MORE -> "Più: ${card.trait}"
            LESS -> "Meno: ${card.trait}"
            else -> null
        }
}

/** Questo o quello: "a" | "b", same pick is a match, otherwise a miss. */
object QuestoQuelloRules : GameRules<QuestoQuelloPair> {
    const val A: String = "a"
    const val B: String = "b"

    override val type: GameType = GameType.QUESTO_QUELLO
    override val order: TurnOrder = TurnOrder.BLOCK

    override fun itemId(card: QuestoQuelloPair): String = card.id

    override fun category(card: QuestoQuelloPair): String = card.category

    override fun prompt(
        card: QuestoQuelloPair,
        gender: Gender?,
    ): String = "${card.a.label} o ${card.b.label}?"

    override fun score(
        card: QuestoQuelloPair,
        real: String,
        guess: String,
    ): GameOutcome = if (real == guess) GameOutcome.MATCH else GameOutcome.MISS

    override fun answerLabel(
        card: QuestoQuelloPair,
        answer: String,
    ): String =
        when (answer) {
            A -> card.a.label
            B -> card.b.label
            else -> answer
        }

    override fun fact(
        card: QuestoQuelloPair,
        real: String,
    ): String? =
        when (real) {
            A -> "${card.a.label} più di ${card.b.label}"
            B -> "${card.b.label} più di ${card.a.label}"
            else -> null
        }
}

/** The 36 questions: free text judged by the person; activities have no guess and no fact. */
object TrentaseiRules : GameRules<TrentaseiQuestion> {
    /** Stored as the answer when the person said it out loud instead of writing it. */
    const val SPOKEN: String = "(detta a voce)"

    /** Longest question text kept in the notes block before it is cut with an ellipsis. */
    const val SHORT_QUESTION_MAX: Int = 60

    override val type: GameType = GameType.TRENTASEI
    override val order: TurnOrder = TurnOrder.PER_CARD

    override fun itemId(card: TrentaseiQuestion): String = card.id

    override fun category(card: TrentaseiQuestion): String = "36 domande · Set ${roman(card.set)}"

    override fun prompt(
        card: TrentaseiQuestion,
        gender: Gender?,
    ): String = gendered(gender, card.forMale, card.forFemale)

    override fun shortPrompt(
        card: TrentaseiQuestion,
        gender: Gender?,
    ): String = shortQuestion(prompt(card, gender))

    override fun needsGuess(card: TrentaseiQuestion): Boolean = !card.isActivity

    override fun score(
        card: TrentaseiQuestion,
        real: String,
        guess: String,
    ): GameOutcome? = null

    override fun fact(
        card: TrentaseiQuestion,
        real: String,
    ): String? = null

    /** "I", "II", "III" for the three sets. */
    fun roman(set: Int): String =
        when (set) {
            1 -> "I"
            2 -> "II"
            3 -> "III"
            else -> set.toString()
        }

    /** The question cut to [SHORT_QUESTION_MAX] characters, on a word boundary when possible. */
    fun shortQuestion(text: String): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= SHORT_QUESTION_MAX) return clean
        val cut = clean.take(SHORT_QUESTION_MAX)
        val space = cut.lastIndexOf(' ')
        val head = if (space > SHORT_QUESTION_MAX / 2) cut.take(space) else cut
        return head.trimEnd(',', ';', ':', '.', ' ') + "…"
    }

    /** One answered question of the notes block, with the question as it was shown. */
    data class NoteEntry(
        val number: Int,
        val question: String,
        val answer: String,
    )

    /**
     * The block appended to the person's notes: `"36 domande, <date>:\n<n>. <short question>: <answer>"`,
     * one line per answered question in play order. `null` when nothing was answered.
     *
     * @param date already formatted (e.g. "3 dicembre 2026").
     * @param entries the answered questions; blank answers are left out.
     */
    fun notesBlock(
        date: String,
        entries: List<NoteEntry>,
    ): String? {
        val lines =
            entries
                .filter { it.answer.isNotBlank() }
                .map { "${it.number}. ${shortQuestion(it.question)}: ${it.answer.trim()}" }
        if (lines.isEmpty()) return null
        return "36 domande, $date:\n" + lines.joinToString("\n")
    }
}

/** Swipe regali: "yes" | "no" | "maybe"; maybe against yes/no is close, yes against no a miss. */
object RegaliRules : GameRules<GiftCard> {
    const val YES: String = "yes"
    const val NO: String = "no"
    const val MAYBE: String = "maybe"

    override val type: GameType = GameType.REGALI
    override val order: TurnOrder = TurnOrder.BLOCK

    override fun itemId(card: GiftCard): String = card.id

    override fun category(card: GiftCard): String = "Regali"

    override fun prompt(
        card: GiftCard,
        gender: Gender?,
    ): String = card.title

    override fun score(
        card: GiftCard,
        real: String,
        guess: String,
    ): GameOutcome =
        when {
            real == guess -> GameOutcome.MATCH
            real == MAYBE || guess == MAYBE -> GameOutcome.CLOSE
            else -> GameOutcome.MISS
        }

    override fun answerLabel(
        card: GiftCard,
        answer: String,
    ): String =
        when (answer) {
            YES -> "Sì"
            NO -> "No"
            MAYBE -> "Forse"
            else -> answer
        }

    override fun fact(
        card: GiftCard,
        real: String,
    ): String? =
        when (real) {
            YES -> "Sì: ${card.title}"
            NO -> "No: ${card.title}"
            else -> null
        }
}
