package com.peoplehub.core.data.mapping

import com.peoplehub.core.data.cloud.CloudDoc
import com.peoplehub.core.data.local.EventMedia
import com.peoplehub.core.domain.model.CheckIn
import com.peoplehub.core.domain.model.CheckInThreshold
import com.peoplehub.core.domain.model.CropTransform
import com.peoplehub.core.domain.model.GameAnswer
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Gender
import com.peoplehub.core.domain.model.Interest
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.domain.model.PersonEvent
import com.peoplehub.core.domain.model.Reminder
import com.peoplehub.core.domain.model.ReminderCategory
import com.peoplehub.core.domain.model.ReminderDoneEntry
import com.peoplehub.core.domain.model.validEndAfter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One entry of a reminder's completion log, with the reminder it belongs to. */
internal data class CompletionDoc(
    val reminderId: String,
    val entry: ReminderDoneEntry,
)

/**
 * Hand-written mapping between Firestore field maps and the domain, field for field as in
 * `docs/firestore-schema.md`. Plain maps instead of `toObject()` keep R8 out of the picture and make
 * the contract visible in one file.
 *
 * Reads are lenient: the MCP server may write partial documents, so a missing field falls back to a
 * neutral default, and a document missing the reference it cannot live without (a check-in's person)
 * reads as `null` and is skipped. What lives only on the phone (photos, event backgrounds, the widget
 * pin) is passed in by the caller.
 */
@Suppress("TooManyFunctions") // One pair of functions per collection.
internal object DocumentMapper {
    // --- people -----------------------------------------------------------------------------------

    fun personFromDoc(
        doc: CloudDoc,
        photoPath: String?,
        lastCheckInAt: Instant?,
    ): Person {
        val d = doc.data
        val warning = d.int("warningDays")
        val critical = d.int("criticalDays")
        return Person(
            id = doc.id,
            firstName = d.string("firstName").orEmpty(),
            lastName = d.string("lastName").orEmpty(),
            photoPath = photoPath,
            birthday = d.string("birthday")?.let(::parseDate),
            tags =
                d
                    .list("tags")
                    .filterIsInstance<String>()
                    .filter { it.isNotBlank() }
                    .distinct(),
            interests =
                d.list("interests").mapNotNull { item ->
                    val entry = item as? Map<*, *> ?: return@mapNotNull null
                    val key = entry["key"] as? String ?: return@mapNotNull null
                    Interest(key = key, value = (entry["value"] as? String).orEmpty())
                },
            notes = d.string("notes").orEmpty(),
            lastCheckInAt = lastCheckInAt ?: d.long("lastCheckInAt")?.let(Instant::ofEpochMilli),
            checkInThreshold = if (warning != null && critical != null) CheckInThreshold(warning, critical) else null,
            createdAt = Instant.ofEpochMilli(d.long("createdAt") ?: d.long("updatedAt") ?: 0L),
            notificationsEnabled = d.bool("notificationsEnabled") ?: false,
            birthdayOnly = d.bool("birthdayOnly") ?: false,
            checkInDisabled = d.bool("checkInDisabled") ?: false,
            isFamily = d.bool("isFamily") ?: false,
            gender = genderFromValue(d.string("gender")),
            spicyEnabled = d.bool("spicyEnabled") ?: false,
        )
    }

    fun personToDoc(person: Person): Map<String, Any?> =
        mapOf(
            "firstName" to person.firstName,
            "lastName" to person.lastName,
            "birthday" to person.birthday?.format(DateTimeFormatter.ISO_LOCAL_DATE),
            "notes" to person.notes,
            "tags" to person.tags.distinct(),
            "interests" to person.interests.map { mapOf("key" to it.key, "value" to it.value) },
            "warningDays" to person.checkInThreshold?.warningDays,
            "criticalDays" to person.checkInThreshold?.criticalDays,
            "notificationsEnabled" to person.notificationsEnabled,
            "birthdayOnly" to person.birthdayOnly,
            "checkInDisabled" to person.checkInDisabled,
            "isFamily" to person.isFamily,
            "gender" to person.gender?.let(::genderValue),
            "spicyEnabled" to person.spicyEnabled,
            "createdAt" to person.createdAt.toEpochMilli(),
            "lastCheckInAt" to person.lastCheckInAt?.toEpochMilli(),
            "hasPhoto" to !person.photoPath.isNullOrBlank(),
        )

    // --- check-ins --------------------------------------------------------------------------------

    /**
     * `null` when the document has no person: such a check-in belongs to nobody's history. An `endAt`
     * that is missing (documents written before outings had an end), null or not after `at` reads as
     * "no end".
     */
    fun checkInFromDoc(doc: CloudDoc): CheckIn? {
        val d = doc.data
        val personId = d.string("personId")?.takeIf { it.isNotEmpty() } ?: return null
        val timestamp = Instant.ofEpochMilli(d.long("at") ?: d.long("updatedAt") ?: 0L)
        return CheckIn(
            id = doc.id,
            personId = personId,
            timestamp = timestamp,
            note = d.string("note"),
            // A check-in without an outing is an outing of its own.
            outingId = d.string("outingId")?.takeIf { it.isNotEmpty() } ?: doc.id,
            endAt = d.long("endAt")?.let(Instant::ofEpochMilli).validEndAfter(timestamp),
        )
    }

    fun checkInToDoc(checkIn: CheckIn): Map<String, Any?> =
        mapOf(
            "personId" to checkIn.personId,
            "at" to checkIn.timestamp.toEpochMilli(),
            "note" to checkIn.note,
            "outingId" to checkIn.outingId,
            "endAt" to checkIn.endAt.validEndAfter(checkIn.timestamp)?.toEpochMilli(),
        )

    // --- events -----------------------------------------------------------------------------------

    fun eventFromDoc(
        doc: CloudDoc,
        media: EventMedia?,
        pinned: Boolean,
        zone: ZoneId,
    ): PersonEvent {
        val d = doc.data
        return PersonEvent(
            id = doc.id,
            title = d.string("title").orEmpty(),
            dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(d.long("at") ?: 0L), zone),
            description = d.string("description"),
            category = d.string("category"),
            backgroundImagePath = media?.imagePath,
            backgroundSourcePath = media?.sourcePath,
            backgroundCrop = media?.crop ?: CropTransform.Default,
            personId = d.string("personId")?.takeIf { it.isNotEmpty() },
            pinnedToWidget = pinned,
        )
    }

    fun eventToDoc(event: PersonEvent, zone: ZoneId): Map<String, Any?> =
        mapOf(
            "title" to event.title,
            "at" to
                event.dateTime
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli(),
            "description" to event.description,
            "category" to event.category,
            "personId" to event.personId,
        )

    // --- reminders --------------------------------------------------------------------------------

    /** `null` when the document has no person: reminders are always per person. */
    fun reminderFromDoc(doc: CloudDoc): Reminder? {
        val d = doc.data
        val personId = d.string("personId")?.takeIf { it.isNotEmpty() } ?: return null
        val interval = d.int("targetIntervalDays") ?: DEFAULT_INTERVAL_DAYS
        val createdAt = d.long("createdAt") ?: d.long("updatedAt") ?: 0L
        return Reminder(
            id = doc.id,
            personId = personId,
            title = d.string("title").orEmpty(),
            note = d.string("note"),
            category =
                d.string("category")?.let { name -> ReminderCategory.entries.firstOrNull { it.name == name } }
                    ?: ReminderCategory.CUSTOM,
            targetIntervalDays = interval,
            jitterPercent = d.int("jitterPercent") ?: 0,
            enabled = d.bool("enabled") ?: true,
            lastFiredAt = d.long("lastFiredAt")?.let(Instant::ofEpochMilli),
            nextFireAt = Instant.ofEpochMilli(d.long("nextFireAt") ?: (createdAt + interval * MILLIS_PER_DAY)),
            createdAt = Instant.ofEpochMilli(createdAt),
            presetKey = d.string("presetKey"),
        )
    }

    fun reminderToDoc(reminder: Reminder): Map<String, Any?> =
        mapOf(
            "personId" to reminder.personId,
            "title" to reminder.title,
            "note" to reminder.note,
            "category" to reminder.category.name,
            "targetIntervalDays" to reminder.targetIntervalDays,
            "jitterPercent" to reminder.jitterPercent,
            "enabled" to reminder.enabled,
            "lastFiredAt" to reminder.lastFiredAt?.toEpochMilli(),
            "nextFireAt" to reminder.nextFireAt.toEpochMilli(),
            "createdAt" to reminder.createdAt.toEpochMilli(),
            "presetKey" to reminder.presetKey,
        )

    // --- reminder completions ---------------------------------------------------------------------

    fun completionFromDoc(doc: CloudDoc): CompletionDoc? {
        val d = doc.data
        val reminderId = d.string("reminderId")?.takeIf { it.isNotEmpty() } ?: return null
        val at = d.long("at")
        val day = d.long("day") ?: at?.let { it / MILLIS_PER_DAY } ?: return null
        return CompletionDoc(
            reminderId,
            ReminderDoneEntry(
                day = LocalDate.ofEpochDay(day),
                at = at?.let(Instant::ofEpochMilli),
                id = doc.id,
                note = d.string("note")?.takeIf(String::isNotBlank),
            ),
        )
    }

    /**
     * The fields of a completion. `note` is written only when [withNote] (the history editor, which
     * shows it and may clear it); the "done" button leaves it out, so a merge never drops a note the
     * MCP put there.
     */
    fun completionToDoc(
        reminderId: String,
        at: Instant,
        day: LocalDate,
        note: String? = null,
        withNote: Boolean = note != null,
    ): Map<String, Any?> =
        buildMap {
            put("reminderId", reminderId)
            put("day", day.toEpochDay())
            put("at", at.toEpochMilli())
            if (withNote) put("note", note)
        }

    // --- game answers -----------------------------------------------------------------------------

    /** `null` when the document has no person or no known game: such an answer belongs to no history. */
    fun gameAnswerFromDoc(doc: CloudDoc): GameAnswer? {
        val d = doc.data
        val personId = d.string("personId")?.takeIf { it.isNotEmpty() } ?: return null
        val game = GameType.fromKey(d.string("game")) ?: return null
        return GameAnswer(
            id = doc.id,
            personId = personId,
            sessionId = d.string("sessionId").orEmpty(),
            game = game,
            itemId = d.string("itemId").orEmpty(),
            category = d.string("category").orEmpty(),
            prompt = d.string("prompt").orEmpty(),
            real = d.string("real"),
            guess = d.string("guess"),
            outcome = GameOutcome.fromKey(d.string("outcome")),
            fact = d.string("fact"),
            at = d.long("at") ?: d.long("updatedAt") ?: 0L,
            mode = d.string("mode"),
        )
    }

    fun gameAnswerToDoc(answer: GameAnswer): Map<String, Any?> =
        mapOf(
            "personId" to answer.personId,
            "sessionId" to answer.sessionId,
            "game" to answer.game.key,
            "itemId" to answer.itemId,
            "category" to answer.category,
            "prompt" to answer.prompt,
            "real" to answer.real,
            "guess" to answer.guess,
            "outcome" to answer.outcome?.key,
            "fact" to answer.fact,
            "at" to answer.at,
        ) + answer.mode?.let { mapOf("mode" to it) }.orEmpty()

    /** `"male"` / `"female"`; anything else (absent, null, unknown) reads as not set. */
    private fun genderFromValue(value: String?): Gender? =
        when (value) {
            GENDER_MALE -> Gender.MALE
            GENDER_FEMALE -> Gender.FEMALE
            else -> null
        }

    private fun genderValue(gender: Gender): String =
        when (gender) {
            Gender.MALE -> GENDER_MALE
            Gender.FEMALE -> GENDER_FEMALE
        }

    private fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()

    private const val GENDER_MALE = "male"
    private const val GENDER_FEMALE = "female"
    private const val DEFAULT_INTERVAL_DAYS = 30
    private const val MILLIS_PER_DAY = 86_400_000L
}
