package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.repository.GameAnswerRepository
import com.peoplehub.core.domain.repository.PeopleRepository
import com.peoplehub.core.domain.util.GameProjection
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject

/**
 * Stores the answers confirmed at the end of a match and turns them into data of the person: the
 * `🎲 <category>` entries of their interests are recomputed from their whole game history
 * ([GameProjection]) and, when [invoke] gets a `notesBlock` (the free answers of the 36 questions,
 * already dated by the caller), it is appended to their notes.
 *
 * The person is written only when something changed. Throws when an answer belongs to another person
 * or when a write fails; the caller wraps it in a `Result`.
 */
class SaveGameSessionUseCase
    @Inject
    constructor(
        private val gameAnswers: GameAnswerRepository,
        private val people: PeopleRepository,
    ) {
        /** Saves the answers, recomputes the person's `🎲` interests and appends [notesBlock] to their notes. */
        suspend operator fun invoke(
            personId: String,
            answers: List<GameAnswer>,
            notesBlock: String?,
        ) {
            require(answers.all { it.personId == personId }) { "Every answer must belong to $personId" }
            // Ids drawn here, so the history read below can be merged with what is being saved without
            // depending on when the listener sees the new documents.
            val stamped = answers.map { it.copy(id = it.id.ifEmpty { UUID.randomUUID().toString() }) }
            val savedIds = stamped.map { it.id }.toSet()
            val history = gameAnswers.observeForPerson(personId).first().filterNot { it.id in savedIds } + stamped
            if (stamped.isNotEmpty()) gameAnswers.saveAll(stamped)

            val person = people.getPerson(personId) ?: return
            val updated =
                person.copy(
                    interests = GameProjection.project(person.interests, history),
                    notes = appendNotes(person.notes, notesBlock),
                )
            if (updated != person) people.upsertPerson(updated)
        }

        private fun appendNotes(notes: String, block: String?): String {
            val addition = block?.trim().orEmpty()
            return when {
                addition.isEmpty() -> notes
                notes.isBlank() -> addition
                else -> notes.trimEnd() + "\n\n" + addition
            }
        }
    }
