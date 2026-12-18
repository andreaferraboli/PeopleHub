package com.peoplehub.core.domain.usecase

import com.peoplehub.core.domain.group.GroupAnswers
import com.peoplehub.core.domain.group.GroupCard
import com.peoplehub.core.domain.group.GroupFinal
import com.peoplehub.core.domain.group.GroupGuest
import com.peoplehub.core.domain.group.GroupImport
import com.peoplehub.core.domain.group.GroupLinks
import com.peoplehub.core.domain.group.GroupPlayer
import com.peoplehub.core.domain.group.GroupSession
import com.peoplehub.core.domain.group.GroupSetup
import com.peoplehub.core.domain.group.guestPid
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.repository.GroupGameRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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
            require(!setup.spicyOnly || setup.spicy)
            val eligible = cards.distinctBy { it.id }.count(setup::admits)
            require(setup.roundCount in 1..minOf(GroupSetup.ROUND_LIMIT, eligible))
            require(setup.guests.size <= GroupSetup.GUEST_LIMIT && (setup.openJoin || setup.guests.isNotEmpty()))
            val ids = setup.guests.mapNotNull { it.personId }
            require(ids.none(String::isBlank) && ids.distinct().size == ids.size)
            val pids = setup.guests.mapNotNull { it.pid }
            require(pids.all { it in GroupSetup.SEATS } && pids.distinct().size == pids.size)
            if (setup.testBots != 0) {
                // A test game: bots on the first seats, an open lobby for the tester, never a real person.
                require(setup.testBots in 1..GroupSetup.BOT_LIMIT && setup.openJoin)
                require(setup.guests.all { it.personId == null })
                require(setup.seatIds().containsAll(GroupSetup.SEATS.take(setup.testBots)))
            }
            val guests = setup.guests.map { it.copy(name = it.name.trim()) }
            require(guests.all { it.name.codePointCount(0, it.name.length) in 1..32 && it.name.lines().size == 1 })
            return games.create(setup.copy(guests = guests))
        }
    }

/**
 * Prefills a rematch setup with the finished game's options and final roster: same names on the same
 * seats (so a guest following `next` takes their old seat back) and the private links still pointing
 * to live people. The seats start unclaimed like in any new game.
 */
class PrepareGroupRematchUseCase
    @Inject
    constructor() {
        operator fun invoke(review: GroupReview, liveIds: Set<String>): GroupSetup {
            val final = review.final
            if (final.test) return test(final)
            val linked = mutableSetOf<String>()
            val guests =
                final.result.players
                    .filter { it.pid.matches(guestPid) }
                    .sortedBy { it.pid }
                    .take(GroupSetup.GUEST_LIMIT)
                    .map { player ->
                        val personId = review.links.personIds[player.pid]?.takeIf { it in liveIds && linked.add(it) }
                        GroupGuest(
                            name = player.name,
                            personId = personId,
                            gender = personId?.let { review.links.genders[player.pid] },
                            pid = player.pid,
                        )
                    }
            return GroupSetup(
                game = final.game,
                roundCount = final.itemIds.size.coerceAtLeast(1),
                spicy = final.spicy,
                spicyOnly = final.spicy && final.spicyOnly,
                guests = guests,
            )
        }

        /** A test rematch: the same bots back on their seats, the testers on theirs, no links. */
        private fun test(final: GroupFinal): GroupSetup {
            val count = final.testBots.coerceAtMost(GroupSetup.BOT_LIMIT)
            val bots = GroupSetup.bots(count)
            val botSeats = bots.mapTo(mutableSetOf()) { it.pid }
            val testers =
                final.result.players
                    .filter { it.pid.matches(guestPid) && it.pid !in botSeats }
                    .sortedBy { it.pid }
                    .map { GroupGuest(name = it.name, pid = it.pid) }
            return GroupSetup(
                game = final.game,
                roundCount = final.itemIds.size.coerceAtLeast(1),
                spicy = final.spicy,
                spicyOnly = final.spicy && final.spicyOnly,
                openJoin = true,
                guests = (bots + testers).take(GroupSetup.GUEST_LIMIT),
                testBots = count,
            )
        }
    }

/** The new game of a rematch and whether the guests of the old one were told to move over. */
data class GroupRematch(
    val session: GroupSession,
    val announced: Boolean,
)

/**
 * Creates the rematch with the same checks as a new game, then publishes it on the ended game so
 * the guests still watching it move over, retrying a failed announcement with a growing pause. A
 * failed announcement (old game expired or already gone) does not undo the new game: the host reads
 * its code to the guests. The old game's cleanup is released only once the outcome is known.
 */
class CreateGroupRematchUseCase
    @Inject
    constructor(
        private val createGame: CreateGroupGameUseCase,
        private val games: GroupGameRepository,
    ) {
        suspend operator fun invoke(previous: GroupSession, setup: GroupSetup, cards: List<GroupCard>): GroupRematch {
            val next = createGame(setup, cards)
            val announced =
                try {
                    announce(previous, next)
                } finally {
                    games.releaseCleanup(previous)
                }
            return GroupRematch(next, announced)
        }

        private suspend fun announce(previous: GroupSession, next: GroupSession): Boolean {
            repeat(LINK_ATTEMPTS) { attempt ->
                try {
                    games.linkNext(previous, next)
                    return true
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    if (attempt < LINK_ATTEMPTS - 1) delay(LINK_BACKOFF_MILLIS * (attempt + 1))
                }
            }
            return false
        }

        private companion object {
            const val LINK_ATTEMPTS = 3
            const val LINK_BACKOFF_MILLIS = 1_000L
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
    /** Guests still needing work (live links waiting to save first, then explicit decisions). None in a test. */
    val remaining: List<GroupPlayer>
        get() = if (final.test) emptyList() else GroupImport.pending(final.result, links, liveIds)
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
            // A known card the options did not admit (spicy without consent, or a non-spicy one in a
            // spicy-only game) invalidates the whole result.
            val rejected = allCards.filterNot(final::admits).mapTo(mutableSetOf()) { it.id }
            require(final.itemIds.none { it in rejected })
            val cards = allCards.filter(final::admits)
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
            if (review.final.test) {
                // A test game is never imported: no decision, no answers, no people. Only the cleanup.
                require(decision == null)
                games.beginImport(session)
                games.finish(session)
                return review
            }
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
