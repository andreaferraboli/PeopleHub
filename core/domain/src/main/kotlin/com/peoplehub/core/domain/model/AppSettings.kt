package com.peoplehub.core.domain.model

import java.time.ZoneId

/**
 * User-configurable application settings, persisted via DataStore.
 *
 * @property defaultCheckInThreshold global fallback thresholds for people without an override.
 * @property birthdayReminderOffsets globally enabled birthday reminder offsets.
 * @property useExactAlarms whether to request exact alarms for imminent reminders (falls back to
 * inexact scheduling when the permission is denied).
 * @property timeZone calendar zone from settings/main, falling back to Rome for older profiles.
 * @property dailyReminderHour hour of day (0–23) every daily reminder sweep runs: birthdays,
 * check-ins and relationship reminders all fire at this one hour.
 */
data class AppSettings(
    val defaultCheckInThreshold: CheckInThreshold = CheckInThreshold.Default,
    val birthdayReminderOffsets: Set<ReminderOffset> =
        setOf(ReminderOffset.SAME_DAY, ReminderOffset.ONE_DAY, ReminderOffset.ONE_WEEK),
    val useExactAlarms: Boolean = true,
    val dailyReminderHour: Int = DEFAULT_REMINDER_HOUR,
    val timeZone: ZoneId = ZoneId.of("Europe/Rome"),
) {
    companion object {
        /** 05:00 — early enough that the reminder is already waiting when the day starts. */
        const val DEFAULT_REMINDER_HOUR: Int = 5
    }
}
