# Architecture

## Components

| Component | Responsibility | Android-dependent? |
|---|---|---|
| `ScrollLessAccessibilityService` | Accessibility lifecycle, samples the active window, owns the processing coroutine, drives the overlay | Yes |
| `InstagramDetector` | Converts an Instagram window into an `Observation`; gates on verified profiles | Yes (accessibility node) |
| `ReelsTracker` | State machine: observations → decisions | **No** |
| `DailyUsageRepository` | Commits presentations; exposes today's count and history as Flows | Room |
| `ScrollLessDatabase` / `UsageDao` | Atomic, idempotent commit in one transaction | Room |
| `SettingsRepository` | DataStore settings (consent, tracking, overlay, diagnostics, position) | DataStore |
| `FloatingCounterController` | Accessibility overlay window; drag; displays the repository value | Yes |
| `DiagnosticRecorder` | Bounded opt-in log, structural snapshot | Yes (snapshot) |
| `DashboardViewModel` / `DashboardScreen` | Compose UI; reads state, sends user actions | Yes |
| `AppContainer` | Manual dependency injection | Yes |

The overlay never decides what counts. The ViewModel never owns the authoritative count. The database is the source of truth.

## Data flow

```
AccessibilityEvent ─┐
                    ├─> sampleActiveWindow() (main thread, reads root, recycles it)
Settle re-sample ───┘          │
                               ▼  InstagramDetector.classify → Observation
                     Channel<Observation>(64)   bounded; full → diagnostic, never blocks
                               │
                               ▼  one coroutine, serialized
                     ReelsTracker.onObservation → List<Decision>
                               │
            ┌──────────────────┼───────────────────────┐
            ▼                  ▼                       ▼
   ViewerEntered/Left    CountPresentation       Ignored/Unsupported
   (overlay show/hide)   (Room transaction)      (diagnostic reason only)
                               │
                               ▼
                     Flow → overlay + dashboard update
```

Events never increment anything directly. The tracker is the only place that decides a count.

## Counting semantics

| Situation | Behaviour | Reason code |
|---|---|---|
| Same presentation, repeated events | No count | `duplicate_presentation` |
| Presentation changes, not yet settled | No count | `candidate_settling` |
| First confirmed presentation of a viewer session, new key | **Count** | `first_presentation_in_viewer_session` |
| First confirmed presentation, same key as last counted (resumption) | No count | `resumed_existing_presentation` |
| Forward within session (position increases) | **Count** | `forward_transition` |
| Reverse or equal position | No count | `non_forward_transition` |
| Position missing inside a session | No count | `direction_unknown` (Unsupported) |
| Null presentation key | No count; does not reset state | `missing_presentation_evidence` |
| Outside target app or non-Reels screen | Ends session; no count | `outside_target_app`, `NON_REELS` |
| Unsupported or no verified profile | No count; does not end session | `no_verified_profile_for_version_*` |
| Stale (out-of-order) observation | Dropped | `stale_observation` |

### Policy decisions (documented, not hidden)

- **Returning to a genuinely different Reel after leaving.** Counts as the first presentation of the new session, because its key differs from the last counted key. This is a deliberate policy; the spec lists it as unresolved.
- **Forward revisit.** Once you have moved on and later move forward onto a previously counted Reel, that is a new forward transition and counts. This is consistent with "not a lifetime unique-content counter".
- **Rapid skipping.** A Reel that is on screen for less than the settle period is not counted. This is a known miss (see `ReelsTrackerTest.rapid_intermediate_presentation_is_not_counted_documented_limitation`).
- **Feed reloads, ads, interstitials, DM/Explore/profile entry.** Not addressed by the tracker. They depend on detector evidence, which is not yet verified.

## Separation of guarantees

1. **Transient event deduplication.** Duplicate events for one presentation collapse into one decision because the tracker compares against the presented key.
2. **Presentation identity and resumption.** Governed by `presentedKey` (within the session) and `lastCountedKey` (across sessions). Lost in memory on process death.
3. **Durable commit idempotency.** Each count has a `commitId` (random UUID) in `count_commits`. The insert and the count increment share one transaction, so a count is never applied without its commit record.

Limits: a random UUID per decision prevents double-applying a retry of the **same** commit. It does **not** prevent a new observation from being counted again after a process restart, because the tracker's memory is gone. Losing an observation before the commit loses that count. Exactly-once counting is not guaranteed.

## Date handling

- Calendar allocation uses the local date at **commit time** (`DailyUsageRepository.commitPresentation`). An observation queued before midnight but committed after belongs to the new day.
- The dashboard and overlay observe `observeLocalDate`, which sleeps until the next local midnight (capped at 1 hour) and re-reads the date. Date/timezone changes are picked up within that cap, and at each resume.
- `LocalMidnight` uses real elapsed time between instants, so DST days are handled.
- No exact alarms, no permanent polling, no daily reset. History rows are never deleted.

## Persistence

- Room database `scrollless.db`, version 1, schema exported to `app/schemas/`.
- No destructive migration is configured. Any schema change needs an explicit `Migration`.
- `daily_usage(dayKey PK, count)`; `count_commits(commitId PK, dayKey, committedAtEpochMs)`.
- Uninstalling or clearing app data deletes all of this.

## Threading

- Tracker state is touched only in one coroutine on `Dispatchers.Main.immediate`.
- The database uses Room's executor for suspend DAO calls.
- Diagnostics are written by one `Dispatchers.IO` coroutine through a bounded channel.

## Extensibility

A new app (for example YouTube Shorts) needs:
1. Its own package constant and detector class producing `Observation`s.
2. Its own profile registry.
3. A routing change in the service so that `packageName` selects the detector.

The tracker, repository, overlay, and dashboard are already app-neutral. No YouTube code exists in V1.
