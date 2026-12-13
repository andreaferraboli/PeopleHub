package com.peoplehub.core.domain.group

import com.peoplehub.core.domain.model.Person

/** Pure decisions for resuming a group import from the owner's private checkpoints. */
object GroupImport {
    /** Save linked guests first. A deleted person needs the same decision as an unlinked guest. */
    fun pending(
        result: GroupResult,
        links: GroupLinks,
        liveIds: Set<String>,
    ): List<GroupPlayer> {
        val guests = result.players.filter { it.pid.matches(guestPid) }
        validate(links, guests.map { it.pid }.toSet())
        val remaining = guests.filter { it.pid !in links.saved && it.pid !in links.skipped }
        val (linked, unlinked) = remaining.partition { links.personIds[it.pid] in liveIds }
        return linked + unlinked
    }

    // Reservations can include absent people. Only guests in the final may have completed decisions.
    private fun validate(links: GroupLinks, guests: Set<String>) {
        val ids = links.personIds.values
        require(ids.none(String::isBlank) && ids.distinct().size == ids.size)
        require(links.personIds.keys.all { it.matches(guestPid) })
        require(links.genders.keys.all { it in links.personIds })
        require(links.saved.all { it in guests && it in links.personIds })
        require(links.skipped.all { it in guests && it !in links.personIds })
    }

    /** Bind a new or existing person, discarding the previous person's gender on replacement. */
    fun link(
        links: GroupLinks,
        pid: String,
        person: Person,
    ): GroupLinks {
        requirePending(links, pid)
        require(person.id.isNotBlank())
        require(links.personIds.none { (slot, id) -> slot != pid && id == person.id })
        val genders = person.gender?.let { links.genders + (pid to it) } ?: (links.genders - pid)
        return links.copy(personIds = links.personIds + (pid to person.id), genders = genders)
    }

    /** Decline one guest, even if a stale binding to a deleted person still exists. */
    fun skip(
        links: GroupLinks,
        pid: String,
    ): GroupLinks {
        requirePending(links, pid)
        return links.copy(
            personIds = links.personIds - pid,
            genders = links.genders - pid,
            skipped = links.skipped + pid,
        )
    }

    private fun requirePending(
        links: GroupLinks,
        pid: String,
    ) {
        require(pid.matches(guestPid) && pid !in links.saved && pid !in links.skipped)
    }
}
