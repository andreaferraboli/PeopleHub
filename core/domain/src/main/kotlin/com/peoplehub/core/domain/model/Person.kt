package com.peoplehub.core.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * A person tracked inside the relationship hub.
 *
 * This is the central aggregate of the domain: it carries identity, optional biographical data
 * (birthday, photo), free-form personalisation ([tags], [interests], [notes]) and the denormalised
 * [lastCheckInAt] used to drive the "seen X days ago" frequency tracker.
 *
 * @property id the person's Firestore document id (a UUID); empty for a not-yet-persisted person.
 * @property checkInThreshold per-person override of the global check-in thresholds, or `null` to
 * fall back to [AppSettings.defaultCheckInThreshold].
 * @property photoPath the local file of the profile photo. Photos never leave the phone: only
 * `hasPhoto` is stored in the cloud, and the path comes from the phone's own photo map.
 * @property notificationsEnabled whether this person may trigger check-in and birthday
 * notifications. Defaults to `false`, so a new (or migrated) profile is silent until the user opts
 * in explicitly.
 * @property birthdayOnly whether this entry is a bare birthday rather than a tracked relationship.
 * Birthday-only entries are hidden from the directory ("The Circle") and the urgent check-ins, but
 * still appear in the Milestones / birthday calendar.
 * @property checkInDisabled when `true` the person is excluded from check-in tracking entirely: they
 * never surface in the urgent check-ins, the widget, or the reminder worker, regardless of how long
 * it has been since the last interaction. Set in bulk via the directory's "never" action.
 * @property isFamily when `true` the person is a family member: the "seen X days ago" frequency
 * tracker and its reminders do not apply to them (you see them all the time), so they never surface
 * in the urgent check-ins, the widget, or the reminder worker. Instead of a check-in badge the UI
 * simply shows a "Family" label.
 * @property gender whether the games address this person as "him" or "her", or `null` when not set
 * (the first game asks and saves it). Used only to pick the gendered wording of the game cards.
 * @property spicyEnabled whether the games may show this person the spicy cards (`spicy: true` in the
 * decks). Off by default, switched on per person.
 */
data class Person(
    val id: String = "",
    val firstName: String,
    val lastName: String,
    val photoPath: String? = null,
    val birthday: LocalDate? = null,
    val tags: List<String> = emptyList(),
    val interests: List<Interest> = emptyList(),
    val notes: String = "",
    val lastCheckInAt: Instant? = null,
    val checkInThreshold: CheckInThreshold? = null,
    val createdAt: Instant = Instant.EPOCH,
    val notificationsEnabled: Boolean = false,
    val birthdayOnly: Boolean = false,
    val checkInDisabled: Boolean = false,
    val isFamily: Boolean = false,
    val gender: Gender? = null,
    val spicyEnabled: Boolean = false,
) {
    /** Display name combining first and last name, trimmed of stray whitespace. */
    val fullName: String
        get() = "$firstName $lastName".trim()

    /** Up to two uppercase initials used by the avatar fallback when no [photoPath] is set. */
    val initials: String
        get() =
            buildString {
                firstName.trim().firstOrNull()?.let(::append)
                lastName.trim().firstOrNull()?.let(::append)
            }.uppercase().ifEmpty { "?" }
}

/**
 * A free-form "interests & tastes" entry, modelled as an editable key/value pair
 * (e.g. `"Favourite food" -> "Sushi"`).
 */
data class Interest(
    val key: String,
    val value: String,
)

/** How the games address a person: Firestore stores it as `"male"` / `"female"`, absent when unknown. */
enum class Gender {
    MALE,
    FEMALE,
}
