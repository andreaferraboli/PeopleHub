package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.group.GroupAnswers
import com.peoplehub.core.domain.group.GroupCard
import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupImport
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupPlayer
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GroupGameRepository
import java.time.Clock
import java.util.UUID
import javax.inject.Inject

/** Checks the native deck limit and one-to-one reservations before making anything public. */
class CreateGroupGameUseCase
    @Inject
    constructor(
        private val games: GroupGameRepository,
    ) {
        suspend operator fun invoke(setup: GroupSetup, cards: List<GroupCard>): GroupSession {
            require(setup.game in GroupSetup.games)
            require(cards.all { it.game == setup.game })
            val eligible = cards.distinctBy { it.id }.count { setup.spicy || !it.spicy }
            require(setup.roundCount in 1..minOf(30, eligible))
            require(setup.guests.size <= 19 && (setup.openJoin || setup.guests.isNotEmpty()))
            val ids = setup.guests.mapNotNull { it.personId }
            require(ids.none(String::isBlank) && ids.distinct().size == ids.size)
            val guests = setup.guests.map { it.copy(name = it.name.trim()) }
            require(guests.all { it.name.codePointCount(0, it.name.length) in 1..32 && it.name.lines().size == 1 })
            return games.create(setup.copy(guests = guests))
        }
    }

/** A validated snapshot can wait in memory while Andrea is still watching the stories. */
data class GroupReview(
    val session: GroupSession,
    val final: GroupFinal,
    val cards: List<GroupCard>,
    val links: GroupLinks = final.links,
    val skippedCards: Set<String> = emptySet(),
    val liveIds: Set<String> = emptySet(),
) {
    /** Guests still needing work (live links waiting to save first, then explicit decisions). */
    val remaining: List<GroupPlayer>
        get() = GroupImport.pending(final.result, links, liveIds)
}

/**
 * Raised when an import decision targets a seat already linked to a live person whose answers
 * still need saving. Extends [IllegalArgumentException] so stale-link checks stay consistent while
 * callers can retry the save instead of surfacing a generic error.
 */
class PendingLinkedGuestException(val pid: String) :
    IllegalArgumentException("Seat $pid is already linked to a live person and needs saving")

/** Validate the entire result before saving even the first person's answers. */
class ReadGroupResultUseCase
    @Inject
    constructor(
        private val games: GroupGameRepository,
    ) {
        suspend operator fun invoke(session: GroupSession, deck: suspend (GameType) -> List<GroupCard>): GroupReview {
            val final = games.readFinal(session)
            val allCards = deck(final.game)
            if (!final.spicy) {
                val spicyIds = allCards.filter { it.spicy }.mapTo(mutableSetOf()) { it.id }
                require(final.itemIds.none { it in spicyIds })
            }
            val cards = allCards.filter { final.spicy || !it.spicy }
            val skippedCards = GroupAnswers.validate(final.result, final.game, final.itemIds, final.round, cards)
            return GroupReview(session, final, cards, skippedCards = skippedCards)
        }
    }

/** A decision is durable before processing any answers, including for a newly created person. */
sealed interface GroupDecision {
    data class Create(val name: String, val gender: Gender?) : GroupDecision

    data class Link(val person: Person) : GroupDecision

    data object Skip : GroupDecision
}

/** Imports existing links first. A retry re-reads the private ledger and skips acknowledged work. */
class ImportGroupGameUseCase
    @Inject
    constructor(
        private val games: GroupGameRepository,
        private val clock: Clock,
    ) {
        suspend operator fun invoke(review: GroupReview, liveIds: Set<String>, decision: GroupDecision? = null): GroupReview {
            val session = review.session
            val result = review.final.result
            var links = review.links
            val live = liveIds.toMutableSet()
            if (decision == null) {
                games.beginImport(session)
            } else {
                val target =
                    GroupImport.pending(result, links, liveIds).firstOrNull()
                        ?: throw IllegalArgumentException("No pending guests to decide")
                // Never replace a live reservation with a decision made against a stale directory.
                if (links.personIds[target.pid] in liveIds) {
                    throw PendingLinkedGuestException(target.pid)
                }
                val pid = target.pid
                val created = (decision as? GroupDecision.Create)?.let { newPerson(it) }
                if (created != null) live.add(created.id)
                val activeSeats = result.players.mapTo(mutableSetOf()) { it.pid }
                links =
                    when (decision) {
                        is GroupDecision.Create -> GroupImport.link(links, pid, requireNotNull(created), activeSeats)
                        is GroupDecision.Link -> {
                            require(decision.person.id in liveIds)
                            GroupImport.link(links, pid, decision.person, activeSeats)
                        }
                        GroupDecision.Skip -> GroupImport.skip(links, pid)
                    }
                games.decide(session, review.links, links, created)
            }
            for (player in GroupImport.pending(result, links, live)) {
                val personId = links.personIds[player.pid]?.takeIf { it in live } ?: continue
                val answers = GroupAnswers.build(session.id, personId, result.game, player, review.cards, review.skippedCards)
                games.save(session, player.pid, personId, answers)
                links = links.copy(saved = links.saved + player.pid)
            }
            return review.copy(links = links, liveIds = live.toSet()).also {
                if (it.remaining.isEmpty()) games.finish(session)
            }
        }

        private fun newPerson(decision: GroupDecision.Create): Person {
            require(decision.name.isNotBlank())
            return Person(
                id = UUID.randomUUID().toString(),
                firstName = decision.name.trim(),
                lastName = "",
                gender = decision.gender,
                createdAt = clock.instant(),
            )
        }
    }
