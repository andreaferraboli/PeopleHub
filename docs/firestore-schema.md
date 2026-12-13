# Firestore schema (app + MCP contract)

Project: `peoplehub-af26`. Persistent personal data lives under `users/{uid}/`, where `uid` is the Firebase Auth
uid of the Google account signed in on the phone. This is the **only** copy of the data: the Android
app reads and writes these documents directly (snapshot listeners, memory-only cache, no local
database, nothing to sync), and the MCP server reads and writes the same documents. This file is the
contract between them: change it here first.

The separate [group games contract](group-games.md) defines temporary top-level
`groupGames` and `groupCodes`, plus private `users/{uid}/groupGameLinks/{gameId}`.
Their IDs, timestamps and physical cleanup follow that contract. The sync fields and
tombstones below apply to the saved answers, outside that temporary protocol.

## Ids

- The document id is a UUID string, lowercase, and it is also the id the app uses everywhere
  (navigation, notifications, widgets).
- References between documents use those ids (`personId`, `reminderId`, `outingId`, `sessionId`).

## Sync fields (on every document)

| Field | Type | Meaning |
|---|---|---|
| `updatedAt` | number (epoch millis, writer clock) | last-write-wins comparison |
| `serverUpdatedAt` | timestamp (server time) | pull cursor: clients fetch `serverUpdatedAt > cursor` |
| `deleted` | boolean, always present | tombstone; deleted documents are kept, never removed |
| `updatedBy` | string | `android:<installId>` or `mcp` |

Both writers keep stamping all four fields. With no sync engine left, `updatedAt` and
`serverUpdatedAt` are informational (the app no longer pulls by cursor), but they stay part of the
contract. Writes merge into the document (`set` with merge), so a writer never wipes fields it does
not know about; the last write of a field wins.

**Deletions are tombstones**: `deleted: true` on a document that is kept. Every read filters
`deleted == false` (the app with a query, the MCP in memory). Tombstones stay because the MCP server
and any other reader rely on them, and because a deleted id is never reused.

## Collections

### `people/{id}`
| Field | Type | Meaning |
|---|---|---|
| `firstName` | string | |
| `lastName` | string | |
| `birthday` | string or null | ISO date `YYYY-MM-DD` |
| `notes` | string | |
| `tags` | string[] | |
| `interests` | `{key, value}[]` | |
| `warningDays` | number or null | per-person threshold (both or neither) |
| `criticalDays` | number or null | |
| `notificationsEnabled` | boolean | check-in reminders for this person |
| `birthdayOnly` | boolean | bare birthday, not a tracked relationship |
| `checkInDisabled` | boolean | excluded from check-in tracking |
| `isFamily` | boolean | |
| `gender` | `"male"`, `"female"` or null, optional | how the games address the person (picks the gendered wording of the cards); missing or any other value = not set, and the first game asks |
| `spicyEnabled` | boolean, optional | the games may show this person the spicy cards; missing = `false` |
| `createdAt` | number (epoch millis) | |
| `lastCheckInAt` | number or null | written by both clients after every check-in change; the app shows the value computed from the live check-ins and uses this one only for a person without any |
| `hasPhoto` | boolean | whether the phone that saved the person had a photo; photos are never uploaded |

### `checkIns/{id}`
| Field | Type | Meaning |
|---|---|---|
| `personId` | string | the person seen |
| `at` | number (epoch millis) | |
| `note` | string or null | |
| `outingId` | string (UUID) | check-ins of the same outing share it; a check-in without it is an outing of its own |
| `endAt` | number (epoch millis) or null | when the outing ended; same value on every check-in of the outing, like `at`. Must be after `at` and may fall on the next day (18:00 -> 07:30). Missing (documents written before it existed), null, or not after `at` = no end. Both writers keep the duration when they move `at` without a new end |

#### Outings over several days

Both writers record an outing over a date range `startDate..endDate` (inclusive, local dates in the
user's time zone) as **one outing per day**: each day draws its own `outingId`, shared by the attendees of
that day, and every attendee gets one check-in per day. Midnight is each day's real start of day in the
time zone (23 or 25 hours around a DST change), never a fixed 24 hours.

- **No time range**: every day at local noon, no `endAt`.
- **Single date** with a start and end time: `at` is the start time on that date, `endAt` the end time on
  the same date, or on the next one when the end is at or before the start (18:00 -> 07:30).
- **Several dates** with a start and end time: the start time is on `startDate` and the end time on
  `endDate`, and each day stores its own slice of that span: the first day from the start time to the
  next midnight (`endAt` = 00:00 of the following day), the days in between from midnight to midnight,
  the last day from midnight to the end time. When the end time is exactly 00:00 the last day's slice is
  empty and is not written. The span must end strictly after it starts (an `endDate` before `startDate`
  is refused). Example in Europe/Rome: 28 Nov 13:30 -> 1 Dec 01:30 = four outings, 28 Nov 13:30-24:00,
  29 Nov 00:00-24:00, 30 Nov 00:00-24:00, 1 Dec 00:00-01:30.

Local times are resolved like Java's `LocalDateTime.atZone`: a time that does not exist (the
spring-forward gap) moves forward by the length of the gap, and an ambiguous one (the autumn overlap)
takes the earlier offset.

The app shows an `endAt` at the next midnight as "24:00" and a midnight-to-midnight outing as a whole
day. In the app the rule is `OutingTimes.daySlices` (`core/domain`).

**In the MCP** (`people_check_in`), so the TypeScript copy cannot drift from the app:

- `endDate` (YYYY-MM-DD) marks the last day of the range. With `date` (start time `time`, default 00:00)
  and an `endDate` after `date` (end time `endTime`, default the end of `endDate`, i.e. the following
  midnight) it slices the span exactly as above: `date` + `time` is the start, `endDate` + `endTime` the
  end. Without `time` the first day is a whole day; without `endTime` so is the last.
- `endDate` equal to `date` is the single-date rule above (`time`/`endTime`, past midnight when the end is
  at or before the start). An `endDate` before `date` is refused.
- `endDate` cannot be combined with `dates`, `at` or `endAt`: the call is refused.
- `dates` (a list of days, possibly not contiguous) keeps its own behaviour: the same `time`-`endTime`
  range repeated on each listed day, one outing per day, with no slicing.

### `events/{id}`
| Field | Type | Meaning |
|---|---|---|
| `title` | string | |
| `at` | number (epoch millis) | |
| `description` | string or null | |
| `category` | string or null | |
| `personId` | string or null | linked person; set to null when that person is deleted |

The background image, its crop and the widget pin stay on the phone, keyed by the event id.

### `reminders/{id}`
| Field | Type | Meaning |
|---|---|---|
| `personId` | string | |
| `title` | string | |
| `note` | string or null | |
| `category` | string | `LOVE`, `FRIENDSHIP`, `FAMILY` or `CUSTOM` |
| `targetIntervalDays` | number | |
| `jitterPercent` | number | |
| `enabled` | boolean | |
| `lastFiredAt` | number or null | written by the phone when it notifies |
| `nextFireAt` | number | |
| `createdAt` | number | |
| `presetKey` | string or null | |

### `reminderCompletions/{id}`
| Field | Type | Meaning |
|---|---|---|
| `reminderId` | string | |
| `day` | number (epoch day) | the local day of the tap |
| `at` | number or null | the exact instant (null for old taps that kept only the day) |
| `note` | string or null, optional | free-text note on this time; written by the MCP and by the app's history editor |

`note` may be missing. The app's "done" button never writes it (so a merge keeps whatever is there);
the history editor shows it and writes it back on every edit (`null` when the user cleared it).

The history is editable from the app and the MCP: an entry can be added at any past moment, moved
(`at` and `day` rewritten together, `day` = the local day of `at` in the settings time zone) or
deleted (tombstone). Both writers recompute the reminder the same way:

- A date-only entry (`at` null) counts as **local noon** of `day`.
- `nextFireAt` is redrawn **only if the latest completion changed**: the latest remaining completion
  + a freshly jittered interval. It may lie in the past, which simply makes the reminder due.
- If the history becomes **empty**, `lastFiredAt` is cleared (`null`) and `nextFireAt` = now + a
  freshly jittered interval.
- Otherwise `lastFiredAt` is not touched by history edits. A completion in the future is refused.

A third copy of these rules runs in the Finance Hub connector: `finance-hub/mcp/src/people` is a
verbatim copy of `mcp/src` (tools prefixed `people_`, same documents, same sync fields). After
changing the rules here, in `ReminderScheduling.kt` and in `mcp/src/domain/reminders.ts`, refresh it
with `bash finance-hub/mcp/scripts/sync-people.sh` and redeploy Finance Hub's MCP server.

On `reminders`, the app lets the user set `nextFireAt` by hand (start of the chosen local day); a date
set that way wins over the cadence recompute on that save.

### `gameAnswers/{id}`
One document per person and card played. The app writes them at the end of a match and the MCP
reads them (`list_game_answers`). The name-based UUID uses `sessionId/itemId` for one-phone games
and `sessionId/personId/itemId` for group games (UTF-8, Java `UUID.nameUUIDFromBytes`).
Retries rewrite the same documents and each participant keeps a separate answer.

| Field | Type | Meaning |
|---|---|---|
| `personId` | string | the person who answered |
| `sessionId` | string (UUID) | the match; every answer of one match shares it |
| `mode` | optional string | `"group"` for [group games](group-games.md), absent for one-phone games. Group answers carry Andrea's guess and outcome only when he submitted a guess about this person as protagonist |
| `game` | string | `piu_meno`, `questo_quello`, `trentasei`, `regali`, `indizi`, `album` or `priorita` |
| `itemId` | string | the card's id in its deck, e.g. `pm-042`: the same in every language, the key of the merge |
| `category` | string | Italian category the answer is projected under, e.g. `Cibo`, `Partner · Carattere` |
| `prompt` | string | the card's Italian text, already in the person's gender (also when it was played in English) |
| `real` | string or null | the person's answer: a code (`a`/`b`, `piu`/`indiff`/`meno`, `yes`/`no`/`maybe`), a zero-based choice (`indizi`, e.g. `0`), two ordered zero-based choices (`priorita`, e.g. `2,0`), or free text (`album` and `trentasei`) |
| `guess` | string or null | the user's guess; null for the activities without a guessing phase and for cards left unguessed when the match was ended early |
| `outcome` | `"match"`, `"close"`, `"miss"` or null | how the guess matched; null for the activities and for cards not guessed or judged yet |
| `fact` | string or null | the Italian text projected into the person's `interests`; null = nothing to project |
| `at` | number (epoch millis) | when the answer was given |

Deleting a person tombstones their game answers, like their check-ins; a backup "replace" does not (they are not in the backup).

**Languages.** The games are played in the app's language: the Italian decks in `assets/games/` are
canonical and `assets/games/en/` holds their English translation (same ids and non-text fields, only the
text translated; a card missing there is played in Italian). Whatever the language of play, `category`,
`prompt` and `fact` are always written from the **Italian** card with the same `itemId`, so `interests`
and `notes` use the Italian card's wording. Free-text answers in the 36 questions and Family Album
keep the text the player provides. Since the id does not depend on the language, the same card played once in Italian and
once in English is one card everywhere below (one fact, one notes line, the latest answer), never two
copies in two languages. The app's reveals and end-of-game recap show the cards in the language played.

**Projection into `interests`.** At the end of a match the app rewrites the game entries of the
person's `interests` from their **whole** game history (`GameProjection` in `core:domain`):

- A card answered more than once, i.e. the same (`game`, `itemId`), counts once, with its latest
  answer (highest `at`); if that answer has `fact: null` the card contributes nothing.
- Each `category` gets one entry with key `"🎲 " + category` (the dice, then a space): its value is the
  category's facts sorted by `at` descending and joined with `" · "`. Older games show up to 12
  facts per category. Hidden Clues, Family Album and Couples’ Compass show all distinct facts.
- Only the `🎲 ` entries of the categories present in the history are rewritten, in place; a category
  left without facts loses its entry. Entries typed by hand and other game categories stay untouched
  and in the same order; new categories are appended at the end, the most recently played first.
- The free answers of the 36 questions are not projected (`fact: null`): they go into the person's
  `notes` (below).

**Playing again.** The same game can be played again with the same person; the history keeps every
answer and the **latest one wins** everywhere (interests above, notes below).

- A group card (`mode == "group"`) is *registered* for a person as soon as a live answer for the
  same (`game`, `itemId`) has a non-null `real`, even with null `guess` and `outcome`.
- In one-phone games a card is *registered* for a person when `gameAnswers` holds a complete answer to the same (`game`,
  `itemId`): a non-null `real` and, for a card Andrea guesses, a non-null `outcome`. A match left half
  way still writes the person's answers (with `guess`/`outcome` null), but those cards are not registered
  and come back; in the games played in turns by block (Questo o quello, Swipe regali) that is every card
  answered before leaving. Cards skipped in a match are never written, so they come back too. For the 36
  questions a question counts as done once judged, an activity (no guess) once "Done" was tapped, also
  with an empty note (its `real` is the note, possibly `""`). `GameHistory` in `core:domain`.
- The setup counts only new cards. When none is left for the current choice it says so and offers
  "play the ones already done again", which deals the registered cards too: the person can then change
  an answer. The shuffled games deal them after the new ones; the 36 questions keep question order, so
  a registered question comes back in its place. Without it a match with fewer new cards than rounds is
  just shorter.

**The 36 questions section of `notes`.** At the end of a 36 questions match the app rebuilds **one**
section of the person's `notes` from their whole history (`TrentaseiNotes` in `core:domain`):

```
🎲 36 domande
1. <question, cut to 60 characters> (<d MMMM yyyy, Italian>): <answer>
```

- The section is the line `🎲 36 domande` and the lines right after it written in that dated format
  (`"<number>. <text> (<d MMMM yyyy>)"`, optionally followed by `": <answer>"`); the first other line,
  also a `"<number>. …"` line without the date, ends it and is text written by hand, left as it is (and
  still right below the section). One line per question in question order, with its latest non-blank
  answer (highest `at`, line breaks turned into spaces) and that answer's local day. Everything else in
  `notes` is text written by hand and is left as it is.
- The section is managed by the game: a dated line corrected by hand is rewritten from the latest
  answer in `gameAnswers` whenever the history has that question; a line whose question is not in the
  history is kept.
- Older app versions appended one block per match, `36 domande, <d MMMM yyyy>:` followed by
  `"<number>. <question>: <answer>"` lines. Those blocks (with a date that parses) are absorbed into the
  section (which takes the place of the first one). A line of a block whose question has no answer in
  the history is kept in the section, so no text is lost: split into question and answer when it holds
  exactly one `": "`, otherwise (the question or the answer contained one too) with its whole text as
  written followed by the block's date, `"<number>. <text> (<date>)"`.
- The other games never touch `notes`.

### `settings/main`
| Field | Type | Meaning |
|---|---|---|
| `warningDays` | number | global check-in thresholds |
| `criticalDays` | number | |
| `birthdayOffsets` | number[] | days before a birthday to notify |
| `dailyReminderHour` | number | hour of every daily sweep (0-23) |
| `timeZone` | string | written by the phone with every settings change (IANA id, default `Europe/Rome`); the MCP uses it for day maths |

The app reads these four values from here (defaults when the document is missing). Device-only
settings (exact alarms, sweep dates, language, widget pin) stay on the phone.

## Security rules

Under `users/`, `firestore.rules` restricts each signed-in user to `users/{their uid}/**`. The MCP
server uses a service account and enforces the same scoping in code. The separate
[group games rules](group-games.md) govern the two temporary public collections.

## Notes on the Android client

- It reads only through snapshot listeners on `deleted == false` (one per collection, shared), with
  a memory-only cache: nothing is persisted on the phone. Its first answer waits for the server, so a
  cold start offline shows "loading" rather than an empty list. Writes made offline stay queued in
  memory and are sent when the connection returns, as long as the app process lives.
- Ids it creates are lowercase UUIDs, 8-4-4-4-12 (`UUID.randomUUID()`). It accepts any string id.
- Deletions cascade like the MCP's `delete_person`: deleting a person tombstones their check-ins,
  their game answers, their reminders and those reminders' completions, and sets `personId: null` on
  their events;
  deleting a reminder tombstones its completions. Writes go out in batches of at most 400.
- Merging a field into a document also writes `deleted: false`, so the app only merges partial
  updates (flags, `lastCheckInAt`, `nextFireAt`) into documents it still sees as live.
- `birthdayOffsets` values the app understands are 0, 1, 3, 7 and 30; others are ignored.
- **One active phone per account** is assumed: reminders fire and are rescheduled on the phone, and
  two phones on the same account would each notify and move `nextFireAt` independently.
- Photos and event backgrounds are not uploaded; `hasPhoto` only says the phone that saved the person
  had one. The phone keeps a map document id -> local file.
