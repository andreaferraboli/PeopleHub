package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.repository.GameAnswerRepository
import com.peoplehub.core.domain.repository.PeopleRepository
import com.peoplehub.core.domain.util.GameProjection
import com.peoplehub.core.domain.util.TrentaseiNotes
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.util.UUID
import javax.inject.Inject

/**
 * Stores the answers confirmed at the end of a match and turns them into data of the person: the
 * `🎲 <category>` entries of their interests are recomputed from their whole game history
 * ([GameProjection]) and, for the 36 questions (when [invoke] gets the deck's `questionNumbers`), the
 * game's section of their notes is rebuilt from that same history ([TrentaseiNotes]). Either way the
 * latest answer to a card wins, so playing a card again replaces what it said before.
 *
 * Safe to retry: answers with the same id overwrite themselves, and both rebuilds are idempotent. The
 * person is written only when something changed. Throws when an answer belongs to another person, when
 * the history cannot be read (offline, see [GameAnswerRepository.getForPerson]) or when a write fails;
 * the caller wraps it in a `Result`.
 */
class SaveGameSessionUseCase
    @Inject
    constructor(
        private val gameAnswers: GameAnswerRepository,
        private val people: PeopleRepository,
        private val clock: Clock,
    ) {
        /**
         * Saves the answers and recomputes the person's `🎲` interests; with [questionNumbers] (the 36
         * questions' card id -> question number) it also rebuilds the 36 questions section of their notes.
         */
        suspend operator fun invoke(
            personId: String,
            answers: List<GameAnswer>,
            questionNumbers: Map<String, Int>? = null,
        ) {
            require(answers.all { it.personId == personId }) { "Every answer must belong to $personId" }
            // Callers give stable ids (a retry rewrites the same documents); a missing one is drawn here,
            // so the history read below can be merged with what is being saved.
            val stamped = answers.map { it.copy(id = it.id.ifEmpty { UUID.randomUUID().toString() }) }
            // Written first: even if the history read below fails offline, the answers are queued.
            if (stamped.isNotEmpty()) gameAnswers.saveAll(stamped)
            val savedIds = stamped.map { it.id }.toSet()
            val history = gameAnswers.getForPerson(personId).filterNot { it.id in savedIds } + stamped

            val person = people.getPerson(personId) ?: return
            val notes =
                if (questionNumbers == null) {
                    person.notes
                } else {
                    TrentaseiNotes.rebuild(person.notes, history, questionNumbers, clock.zone)
                }
            val updated = person.copy(interests = GameProjection.project(person.interests, history), notes = notes)
            if (updated != person) people.upsertPerson(updated)
        }
    }

/**
 * Observes every answer a person gave in the games, most recent first: what a new match uses to leave
 * out the cards already registered (see `GameHistory`).
 */
class ObserveGameAnswersUseCase
    @Inject
    constructor(
        private val gameAnswers: GameAnswerRepository,
    ) {
        operator fun invoke(personId: String): Flow<List<GameAnswer>> = gameAnswers.observeForPerson(personId)
    }
