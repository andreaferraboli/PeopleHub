# PeopleHub — Engineering Guide

PeopleHub is an Android app that acts as a personal relationship hub: it tracks the
people in your life, their birthdays, when you last saw them ("check-ins", grouped into "outings"),
their interests, and significant personal events with elapsed/remaining day counters.

**All data lives only in Cloud Firestore** (project `peoplehub-af26`, under the signed-in Google
account): the app reads and writes it directly, keeps no local database and has nothing to sync, so a
new install signs in and finds everything. The phone keeps photos (with a small id -> file map)
and device preferences. Without a signed-in account the app shows the sign-in screen and nothing else.
Group play adds temporary shared rooms and a Firebase Hosting WebView with its own persistent
anonymous session. The updater checks GitHub Releases. No analytics. See "Games" and "Cloud data" below.

## Stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.1, coroutines, Flow |
| UI | Jetpack Compose + Material 3 (+ optional Dynamic Color) |
| Architecture | Clean Architecture (Presentation / Domain / Data) |
| Data | Cloud Firestore (snapshot listeners, memory-only cache) + DataStore for device preferences |
| DI | Hilt |
| Navigation | Navigation Compose, type-safe (Kotlin Serialization routes) |
| Background | WorkManager (CoroutineWorker) + AlarmManager (exact birthday alarm) |
| Notifications | NotificationCompat with separate channels |
| Widgets | Glance |
| I/O | kotlinx.serialization JSON + hand-written CSV parsing |
| Images | Coil 3 (local files in internal storage) |
| Sign-in | Firebase Auth with Google via Credential Manager; Firebase only in `:core:data` |
| Tests | JUnit5 + MockK + Turbine; Compose UI on the JVM with Robolectric (JUnit4 via the vintage engine) |
| Quality | Ktlint + Detekt, `allWarningsAsErrors = true` |

`minSdk 26`, `targetSdk/compileSdk 35`.

## Module map

```
:app                  Hilt app, MainActivity (sign-in gate), type-safe NavHost, bottom nav, Dashboard +
                      Settings, sign-in screen, WorkManager workers, AlarmManager scheduler,
                      BroadcastReceivers, app DI (Clock)
:core:domain   (JVM)  Models, repository interfaces, use cases, date math, deep links, group results and import decisions
:core:data            Firestore repositories (CloudStore + snapshot listeners), document mapping,
                      in-memory search and outing grouping, Firebase Auth, device DataStores (photo
                      map, preferences, sweep bookkeeping), one-off cleanup of the old Room database;
                      group lobby, imports and cleanup, the only module with Android Firebase dependencies
:core:ui              Compose theme (Velluto, see DESIGN.md), design-system components, icons, scenes, UiState
:core:notifications   Notification channels + PeopleHubNotifier + action constants
:core:dataio   (JVM)  JSON (kotlinx.serialization) + CSV import/export, DTOs, mappers
:feature:people       People directory (search/filter/sort), tabbed detail, add/edit, JSON import,
                      record/edit an outing, outings calendar
:feature:birthdays    Year/Month/List calendar views, CSV/JSON import + export
:feature:events       Events list with filters, detail, add/edit, pin-to-widget
:feature:reminders    Per-person relationship reminders: list (filter, pause, done, delete), add/edit
                      (every field, next occurrence by hand, editable done history), the "why
                      irregular cadence" science screen
:feature:games        Games hub, one-phone rite (pure state machine `engine/Ritual`, per-game `GameRules`),
                      group setup, QR lobby, host WebView, recap and guest import,
                      decks in assets/games/*.json (Italian, canonical: what is saved) and assets/games/en/
                      (English, played when the app is not in Italian), Rive illustrations authored
                      in `feature/games/rive`, always on the dark Velluto stage (`GamesTheme`)
:feature:widget       Three Glance widgets (birthdays, urgent check-ins, event) + config activity + updater
```

Dependency direction: `feature:* -> core:domain, core:ui (+ dataio where needed)`;
`core:data & core:notifications -> core:domain`; `app -> everything`. Domain is pure JVM and
has **no Android dependencies**.

## Architecture rules

- **Presentation**: each ViewModel exposes a `StateFlow<UiState<T>>`. `UiState` is the sealed
  interface in `:core:ui` with `Loading / Success(data) / Error(message) / Empty`; every screen
  renders all four cases (via `UiStateContent`). ViewModels use only `viewModelScope`. ViewModels
  import no `android.*` types (only `androidx.lifecycle`, `java.time.Clock`, and the domain).
- **Domain**: one use case per significant action (`operator fun invoke`), repository interfaces,
  models. No framework dependencies. "Now" is injected as `java.time.Clock` for testability.
- **Data**: repository implementations map Firestore documents <-> domain models on top of the
  `CloudStore` interface (`Flow<T>` for reads, `suspend fun` for writes); Firestore types never cross
  the repository boundary. Ids are the documents' UUID strings everywhere (routes, notifications,
  widgets).
- Errors are surfaced via `kotlin.Result` / sealed `UiState.Error`, never uncaught exceptions.
- No hardcoded user-facing strings — everything lives in a module `strings.xml`.

## Check-ins and outings

Storage stays **per person**: seeing four friends on one evening writes four `checkIns` documents, so
each of them keeps the meeting in their own history and their own cadence tracker. Their shared
`outingId` (a UUID drawn by `CheckInRepository.newOutingId()`) groups the documents written for one
occasion, and the domain `Outing` is the *view* over them — the card the user sees on
the home screen and in the outings calendar, and the unit they edit. A quick one-person check-in is
just an outing with a single attendee; a multi-day meetup is one outing per day.

Two edit paths, deliberately distinct:

- `UpdateOutingUseCase` rewrites the whole outing — day, description and attendee list — applying the
  change to every attendee's row (removed people lose theirs, added people gain one) and re-deriving
  the denormalised last-seen of everyone touched on either side. The outing keeps its time of day
  (noon when recorded in the app, the exact moment when written by the MCP) when it moves to another
  day.
- `UpdateCheckInUseCase` edits **one person's** row from their own history and, if that row was part
  of a shared outing, **detaches** it into an outing of its own, so a personal edit never silently
  rewrites what everyone else sees.

An outing may have an **end** (`CheckIn.endAt` / `Outing.endAt`, `endAt` in Firestore, the same on every
row, always after the start, possibly the next morning). The forms set it through `OutingTimeFields`
(`core:ui`): a "start and end time" pill with two 24h pickers, where an end at or before the start means
the next day (`OutingTimes`). Over several days the start time is on the first date and the end time on
the last, and each day's outing gets its own slice of that span (`OutingTimes.daySlices`: start to
midnight, whole days, midnight to end; the rule is written in `docs/firestore-schema.md`, "Outings over
several days"). Without a range the app keeps its implicit noon and writes no end. Moving
an outing to another day keeps the end's duration; the editor passes an untouched range on as "keep"
and clears the end when the range is turned off. Cards and the person's history show "09:00 - 11:30"
("(+1)" past midnight, "24:00" for an end at the next midnight, "All day" from midnight to midnight)
only when there is an end.

Imported backups carrying no outing id (or `0`, files from before outings existed) are regrouped by
(local day, description) — `BackupRepositoryImpl` and `ImportPersonUseCase` apply the same rule. **Every** import path allocates fresh outing ids: the ids in
a file were handed out by whichever install exported it (numbers, in older files), so reusing them
could fuse the import into an unrelated outing, or — for `0` — collapse a whole history into one bogus
outing spanning every date in it.

The outing editor reuses the "record an outing" screen, seeded from the stored outing. Its people
picker excludes birthday-only entries (bare birthdays, not tracked relationships) but keeps any that
are *already attending the edited outing*: a quick check-in on such a person is reachable from their
own screen, and hiding them would leave that outing with nothing ticked — unremovable, and impossible
to save at all, since an outing needs at least one attendee.

## Games

One-phone matches run in `engine/Ritual`. `SessionAnswers` saves the person's answers with
Italian text, including partial turns. `GameHistory` checks the verdict for guessed cards.
For `mode = "group"` any non-null `real` registers the card, even without Andrea's guess.

Group play follows [the Android/web contract](docs/group-games.md). `GroupGameRoute` owns one
`GroupViewModel` through setup, lobby, play, recap and import. The five decks are Questo o quello,
Indizi, Regali, Priorità and Più/Meno. Group Più/Meno shows the neutral card text directly. Keep names editable,
generate the QR locally with ZXing Core and share the same Hosting URL as the WebView.
The web controller runs the rounds. The native bridge pins the game ID, owner and exact URL.
An anonymous controller UID can bind once. Keep its browser session across reloads.
`onEnded` preloads the server result while the stories play. `close` leaves the WebView.

`GroupGameRepositoryImpl` uses direct server reads, listeners and acknowledged transactions in
`:core:data`. Temporary documents have no sync fields. Only the owner's private
`users/{uid}/groupGameLinks/{gameId}` maps guest slots to profiles and genders. Validate
`results/final` against the roster and canonical cards before import. Save linked guests first,
then offer create, link or skip for each remaining guest. Never save the host. `GroupAnswers`
derives stable IDs per game, person and card. Rebuild interests with `GameProjection` on the full
history. The saved checkpoint commits with the answers and projection. The signed-in app checks
unfinished links on launch. Cleanup runs outside the screen, allows at least a minute for the
finale and uses deterministic paths without public reads after expiry.

## Cloud data

Firestore under `users/{uid}/` holds the permanent personal data. The contract — collections, field names
and types, sync fields, tombstones — is **`docs/firestore-schema.md`**, shared with the MCP server in
`mcp/` (which reads and writes the same documents): change it there first and keep the MCP in step.

- **Reads** (`core/data/.../cloud/FirestoreCloudStore.kt`): one snapshot listener per collection on
  `deleted == false`, shared by every reader (`shareIn`, stopped 5 s after the last one leaves). The
  client runs with `MemoryCacheSettings`: nothing is persisted on the phone. A listener's first
  emission **waits for the server** (cache-only snapshots are skipped until then), so a cold start
  offline shows Loading instead of an empty list that would read as "no data"; afterwards every
  change is emitted, including the phone's own writes before the server acknowledges them.
- **Writes**: merged `set`s stamped with `updatedAt`, `serverUpdatedAt` (server timestamp),
  `deleted` (always present) and `updatedBy = android:<installId>`, in batches of at most 400. A
  batch waits up to 10 s for the server: a rejection is an error, an unacknowledged write (offline)
  stays queued in memory and goes out when the network returns, as long as the process lives.
  Deletions are tombstones (`deleted: true`). Because a merge also writes `deleted: false`, partial
  updates (bulk flags, `lastCheckInAt`, `nextFireAt`, `enabled`) are only merged into documents the
  app still sees as live, so they never revive something deleted elsewhere.
- **Cascades** live in the repositories, as in the MCP's `delete_person`: deleting a person (or
  everyone) tombstones their check-ins, their game answers, their reminders and those reminders' completions and unlinks
  their events (`personId: null`); deleting a reminder tombstones its completions; a backup "replace"
  tombstones everything before writing the file with fresh ids, except the game answers, which are not in the backup.
- **Derived data**: `Person.lastCheckInAt` is computed from the live check-ins (the stored copy is
  used only for a person without any), and still written to the person document after every
  check-in change because the MCP reads it. Search is in memory (`PeopleQuery`: every word of the
  query must appear in name, notes, tags or interests, case and accent insensitive, inside words).
- **Phone-only**: photos and event backgrounds are files in internal storage; the `peoplehub_device`
  DataStore maps document id -> photo path, event id -> background/original/crop, plus the widget's
  pinned event and the install id. Only `hasPhoto` goes to the cloud.
- **Settings**: `warningDays`, `criticalDays`, `birthdayOffsets`, `dailyReminderHour` are read from
  and written to `settings/main` (with the phone's `timeZone`); exact alarms, sweep dates, language
  and the widget pin stay in DataStore. `PeopleHubApplication` re-schedules the sweeps whenever the
  hour (or the exact-alarm preference) changes, including when it changes in the cloud.
- **Sign-in**: `MainActivity` shows `SignInScreen` until a Google account is signed in, then the app
  keyed on the uid. The Vault's account card shows the account and "Sign out". Google sign-in works
  only for builds whose signing SHA-1 is registered in Firebase (release key and this machine's debug
  key; a debug build from another PC needs its own key added with `firebase apps:android:sha:create`).
- **Old local database**: versions up to 1.7.x kept everything in Room (`peoplehub.db`) and synced it.
  After sign-in, `LegacyDataCleanup` runs once while that file exists: if the cloud has people it
  copies the photo and event-background paths from the old tables (raw SQLite, matched by document
  id, else by name/birthday or title/date) into the photo map, then deletes the database and the
  old `peoplehub_sync` DataStore; if the cloud is empty but the old database has people it deletes
  and uploads nothing and logs it. The scheduler also cancels the old sync jobs.
- **Limits**: one active phone per account is assumed (reminders are fired and rescheduled by the
  phone). Firestore's free tier counts every listener start as reads of the whole collection, fine at
  personal scale.
- Versions: Firebase BoM 34.12.0 and googleid 1.1.1 on purpose — newer ones ship Kotlin 2.3/2.4
  metadata that Kotlin 2.1 cannot read. Upgrade them together with Kotlin.

## Design system — "Velluto"

**Read `DESIGN.md` before touching any UI.** It holds the tokens, the component catalogue, the motion
and accessibility rules and what may not change. In short: velvet-dark / warm-paper backgrounds, one
accent `VellutoAccent` (`#FFC83D`, every other accent token is computed from it), Instrument Serif +
Geist bundled in `core:ui/res/font` (OFL, licences in `core:ui/assets/licenses`), Lucide stroke icons
as `VellutoIcons` (no Material Icons), floating glass navigation pill (Haze blur on Android 12+),
floating 3D gold objects as generated VectorDrawables (`tools/scenes/build_scenes.py`), cascading
entrances and slow ambient loops that all stop when the system removes animations. Read the Velluto
tokens with `PeopleHubTheme.colors / type / spacing / radii / motion`; `MaterialTheme.colorScheme`
is mapped so stock Material components stay on brand (`primary` = the accent *as text*, AA).
Dynamic Color is supported on Android 12+ but **off by default**.

Reusable components live in `core:ui/components` (catalogue in DESIGN.md): `VellutoBackground`,
`ScreenHero`, `GlassPanel`, `SurfaceCard`, `NotchedCard`, `SectionHeader`, `VellutoButton`,
`GlassIconButton`, `AccentFab`, `TagChip`, `StatusPill`, `SegmentedPill`, `SearchField`,
`PersonAvatar`, `AvatarStack`, `DateTile`, `KpiBlock`, `SegmentBar`, `EventCover`, `OutingCard`,
`SettingsCard`, `StepperRow`, `PeopleHubTopBar`, `VellutoNavBar`, and the
`LoadingView/EmptyView/ErrorView` state views.

### Window insets (edge to edge)

The app calls `enableEdgeToEdge()`, so **nothing** is inset for you and every screen has to say where the
system bars go. The contract is:

- The root shell in `PeopleHubApp` applies no insets of its own. On the five top-level screens the
  content runs **under** the floating glass navigation bar: the shell consumes the system navigation
  inset for the nav host and provides `LocalNavBarClearance` (system inset + bar + its margin). A
  top-level screen adds that clearance (+60dp for the FAB and fade) below its scrolling content and
  lifts its FAB by it; elsewhere the clearance is `0.dp`. See DESIGN.md, "The app shell and insets".
- Each screen's own `Scaffold` pads its content from the default `contentWindowInsets`, which covers the
  status bar and — on screens where no tab bar is drawn — the phone's navigation buttons. `TopAppBar`
  insets itself, so `PeopleHubTopBar` needs nothing.
- A screen that puts its own action bar in the `bottomBar` slot **must** add
  `Modifier.safeBottomBarPadding()` (`core:ui/modifier`). `Scaffold` does not inset that slot: it hands
  the bar the full width at the very bottom of the window, so without it a save button sits underneath
  the navigation buttons and cannot be tapped. The helper also lifts the bar above the soft keyboard.
- Full-width dialogs (`usePlatformDefaultWidth = false`) use `Modifier.safeDialogPadding()`, which is
  laid out against the raw window and would otherwise run under both bars.

## Background work

Every daily sweep runs at the single user-configurable `AppSettings.dailyReminderHour` (**default
05:00**, Settings → Reminder timing, stored in the cloud). `PeopleHubWorkScheduler` owns all of it
and is `suspend` because it reads that hour from the settings; it records the hour it scheduled for, so changing it
re-enqueues with `CANCEL_AND_REENQUEUE` instead of being swallowed by `KEEP`.

- **Check-in reminders**: a daily `PeriodicWorkRequest` (`CheckInReminderWorker`,
  `setRequiresBatteryNotLow(false)`, initial delay computed to the target hour) notifies about
  people past their critical threshold. Gated on the person's `notificationsEnabled` opt-in.
- **Birthday reminders**: `BirthdayReminderWorker` notifies **every** person with a matching
  birthday — deliberately *not* gated on `notificationsEnabled` (that opt-in defaults to off, so
  gating birthdays on it silently muted every imported profile). Three redundant triggers enqueue
  it, because a lone alarm is fragile — since Android 14 `SCHEDULE_EXACT_ALARM` is denied by default
  at `targetSdk 35`, and each alarm firing re-arms only the next one, so one drop breaks the chain
  for good:
  1. the daily alarm (`BirthdayAlarmScheduler`, `setExactAndAllowWhileIdle`, inexact fallback when
     the permission is denied or the user turned exact alarms off) → `BirthdayAlarmReceiver`,
  2. a daily `PeriodicWorkRequest` backstop, which survives reboots and process death,
  3. an app-launch catch-up when the hour has passed and the day's sweep never ran.

  `ReminderStateRepository.lastBirthdaySweepDate` makes that idempotent: the first trigger each day
  claims the date and the rest no-op. The sweep is also enqueued as *unique* work so concurrent
  triggers collapse. Settings → Notification health forces a run (`INPUT_FORCE`) for verification.
- **Relationship reminders**: `RelationshipReminderWorker` fires the per-person reminders that have
  come due, then reschedules each from now with fresh jitter (so a device that was off for days fires
  each overdue reminder once, with no catch-up burst). It runs on the **same three redundant
  triggers** as the birthday sweep, with its own claim date
  (`ReminderStateRepository.lastRelationshipSweepDate`) and its own unique work name, because a lone
  periodic job is silently dropped by Doze and OEM battery managers. Also **not** gated on
  `notificationsEnabled`: the user created the reminder explicitly, and that off-by-default opt-in
  meant it never notified at all. Settings → Notification health shows both sweeps' last run and its
  "check now" forces both.

  "Due" is resolved to **the end of the current day**, not the current instant (`GetDueRemindersUseCase`).
  The cadence is whole days but a fire time carries the time of day it was drawn at, so comparing
  against "now" made the early-morning sweep skip every reminder due later that day and deliver it a
  full day late. A double fire is impossible: the next occurrence is at least a day away, so it cannot
  also land inside today's window.
- **Doing a reminder**: the reminder cards carry a "done" button (`MarkReminderDoneUseCase`, shared with
  the notification's "Done" action) that appends the moment to `reminder_completion` and restarts the cadence
  from now with a **freshly drawn** interval. The log is what makes the gesture durable — a reminder row
  only carries its *next* occurrence, so rescheduling alone would erase that anything happened — and it
  is what keeps "done" distinct from "notified": `lastFiredAt` moves when the sweep posts a
  notification, the log only when the user says they did the thing. Since v10 the log is append-only
  with **one row per tap** (`done_epoch_day` + `done_epoch_millis`): ticking twice in a day keeps both
  taps, each redrawing the next occurrence, and the card's summary unfolds into the full list. "Last
  done" is still the latest `done_epoch_day`. Rows from v9 only knew the day; the migration recovers
  their time from `last_fired_epoch_millis` when it falls on that same day, else it stays `null`.
- **Editing the done history** (since 1.8.0, in the reminder editor): a past time can be added
  (`AddReminderCompletionUseCase`), moved (`UpdateReminderCompletionUseCase`) or deleted
  (`DeleteReminderCompletionUseCase`), each applied at once. Only the **latest** completion drives the
  schedule, so `ReminderScheduling.nextFireAfterHistoryChange` redraws `nextFireAt` only when the latest
  one changed, counting from the new latest (a date-only entry counts as local noon); the result may be
  in the past, which just makes the reminder due. When the history becomes empty `lastFiredAt` is
  cleared and the next one is drawn from now. These are the MCP's rules too (see
  `docs/firestore-schema.md`). Times in the future are refused. Each time can carry a `note`, which the
  editor always writes back and the "done" button never touches. The editor also sets
  `enabled` and lets the user pick the next occurrence by hand (`nextFireOverride` on Add/Update
  `ReminderUseCase`), which wins over the cadence recompute.
- **Diagnostics**: notifications, exact alarms and battery optimisation all fail silently, so
  Settings surfaces each with a one-tap route to the system screen that fixes it
  (`NotificationDiagnostics`).
- `BootReceiver` re-schedules everything after a reboot; it and `BirthdayAlarmReceiver` use
  `goAsync()` since scheduling now suspends.
- **Widgets**: `WidgetUpdateWorker` refreshes all Glance widgets every 6 hours; `updateWidgetsNow()`
  triggers an immediate refresh after a check-in. Feature modules request that refresh through the
  `WidgetRefresher` fun-interface in `core:domain` (bound in the app's `CoreModule`), because
  `:feature:events` cannot depend on `:feature:widget`.
- **Event widget**: each placed instance stores its own `event_id` in Glance state, chosen in
  `EventWidgetConfigActivity` (declared `android:configure` + `reconfigurable`), so several event
  widgets can coexist (key `event_doc_id`, the document id). Instances placed before per-instance
  selection existed, or configured while ids were numbers (old key `event_id`), fall back to the
  app's pinned event until configured again. The widget renders the event's background photo — the scrim
  gradient is baked into the bitmap because Glance has no gradient brush.

Every sweep reads the cloud: signed out it does nothing, and if the server does not answer within
45 s (offline) it returns `Result.retry()` **without claiming the day**, so a later trigger notifies.
The notification actions ("Mark as seen", "Done") write to the cloud from their receiver within its
~10 s window; offline they leave the notification in place. Widgets give up after 20 s and render
empty.

WorkManager uses the Hilt worker factory (the default initializer is disabled in the manifest and
`PeopleHubApplication` implements `Configuration.Provider`).

## Build & run

The project targets **JDK 17–21**. The machine default JDK is too new for the bundled Gradle, so set
`JAVA_HOME` to the Android Studio runtime for command-line builds:

```bash
export JAVA_HOME='/c/Program Files/Android/Android Studio/jbr'   # Git Bash on Windows
./gradlew :app:assembleDebug          # build the debug APK
./gradlew test                        # JVM unit tests (JUnit5 + MockK + Turbine)
./gradlew :core:domain:test           # domain tests only
./gradlew ktlintCheck detekt          # static analysis / formatting gates
./gradlew :core:data:testDebugUnitTest            # repositories, mapping, search, cascades (fake store)
./gradlew lint                        # Android lint
```

## Auto-update (GitHub Releases)

The app self-updates from **GitHub Releases** (unrelated to the cloud data). The Release is the single
source of truth.

- **Version scheme**: `versionCode = major*10000 + minor*100 + patch`, derived from the version name.
  The release CI owns the version: it auto-increments the patch from the latest GitHub release and
  injects it via the `APP_VERSION_NAME` env var, so you never edit a number to ship. The literal
  `appVersionName` in `app/build.gradle.kts` is only the fallback for local/offline builds.
  `UPDATE_OWNER`/`UPDATE_REPO` are exposed as `BuildConfig` fields.
- **In-app updater** (`app/.../update/`): on launch `UpdatePrompt` silently GETs
  `api.github.com/repos/<owner>/<repo>/releases/latest`, parses the tag + the `.apk` asset, and if
  its derived versionCode exceeds the installed one shows a dialog. `ApkInstaller` downloads to the
  private cache and launches the system installer via a `FileProvider` (`REQUEST_INSTALL_PACKAGES`).
  The Vault also has a manual "Check for updates".
- **Publishing** — two options (use one):
  - Local (Windows): `pwsh ./publish-update.ps1 -Version 1.1.1` — bumps the version, builds the
    signed APK, tags, pushes, and `gh release create`s with the APK attached.
  - Local (Linux/macOS, e.g. a Debian deploy agent): `./publish-update.sh --version 1.1.1`
    (add `--auto-confirm` for headless runs) — the POSIX/Bash counterpart with identical behaviour.
    Needs `gh` authenticated (or `GH_TOKEN`) and a JDK 17–21 (`JAVA_HOME` or `java` on `PATH`).
    **Signing on a Debian agent**: the signing key is a secret and is **never** committed (the repo is
    public). The agent stores the keystore as a base64 secret and exports
    `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; the script decodes it to a
    git-ignored `.jks` at build time and deletes it afterwards. Generate the base64 once with
    `base64 -w0 keystore/peoplehub-release.jks`. Without a key the script refuses to publish an
    unsigned APK (override with `--allow-unsigned` only for throwaway test builds).
  - CI (recommended, push-only): `.github/workflows/release.yml` runs **automatically on every push
    to `master`** (except pushes that only touch `mcp/`, see `paths-ignore`) and does everything — no version edit, no local build. It auto-computes the next
    version (latest published release's patch + 1), injects it via `APP_VERSION_NAME`, then builds +
    signs + publishes `v<version>` with the APK. Because the version drives the build, the APK genuinely
    *is* that version, and a post-build step asserts the APK's `versionName` equals the tag — so a
    release can never claim a version the APK isn't (the bug that made the in-app updater prompt
    forever). Put `[skip ci]` in a commit message to skip releasing that push. For a minor/major jump
    (e.g. 1.6.x → 1.7.0), run the workflow manually from the Actions tab with the `version` input (it
    is injected too, so it stays drift-free). Needs repo secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
    `KEY_ALIAS`, `KEY_PASSWORD` (Settings → Secrets and variables → Actions; safe even on a public
    repo). Pinned actions: `checkout@v7`, `setup-java@v5`, `action-gh-release@v3`. The local
    publish-update scripts above still work for offline builds.
- **One-time setup**: create the repo and push, e.g.
  `gh repo create andreaferraboli/PeopleHub --public --source . --push`. If the repo name/owner
  differs, update `updateOwner`/`updateRepo` in `app/build.gradle.kts`. The repo must be **public**
  so the app can read releases and download the APK without auth.

## Conventions

- Naming: PascalCase types, `camelCase` members, use-case classes end in `UseCase` and expose
  `operator fun invoke`; repository implementations end in `Impl` and are `internal`.
- `LazyColumn`/`LazyRow` always pass a `key`. No `lateinit` in composables — use `remember`/`by`.
- Attach a `TopAppBarScrollBehavior`'s `nestedScrollConnection` only while its top app bar is actually
  laid out. Without the bar its offset limit stays at `-Float.MAX_VALUE` and the connection swallows
  every upward drag, so the list cannot scroll (the 1.7.0 Circle bug, covered by `PeopleListScrollTest`).
- KDoc on public classes and non-trivial public functions. No `TODO`/`FIXME` in committed code.
- Routes are `@Serializable` types; each feature exposes a `NavGraphBuilder.<name>Section(...)`
  extension that takes navigation callbacks, keeping features decoupled. The app wires them in
  `PeopleHubNavHost`.

## Known simplifications

- Profile photos are picked with the permission-less Photo Picker and copied into internal storage;
  camera capture (which would need a `FileProvider`) is not wired up. Person photos can't be
  re-cropped after the fact (event backgrounds can — they keep their original alongside the crop).
- Birthday reminder offsets, and the hour every sweep fires at, are configured globally (Settings);
  per-person overrides are not persisted (the schema models a single global set). Birthday
  notifications themselves are always on for everyone; the per-person `notificationsEnabled` toggle
  only governs check-in reminders.
