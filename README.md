# ScrollLess

A native Android app (Kotlin, Jetpack Compose) that counts Instagram Reels you view, stores the daily totals on your phone, and shows a small floating counter while the Reels viewer is open.

> **Status: infrastructure complete, Instagram detection not yet verified on a device.**
> The app builds, its unit tests pass, and the debug APK installs. Counting is **inactive** in this build because no Instagram compatibility profile has been verified on a real phone yet. The app reports this on its dashboard instead of guessing. See [Current status](#current-status) and [docs/INSTAGRAM-COMPATIBILITY.md](docs/INSTAGRAM-COMPATIBILITY.md).

---

## Contents

- [What it does](#what-it-does)
- [Current status](#current-status)
- [Privacy](#privacy)
- [How counting works](#how-counting-works)
- [Requirements](#requirements)
- [Build](#build)
- [Install on your phone](#install-on-your-phone)
- [Permissions and Xiaomi/MIUI setup](#permissions-and-xiaomimiui-setup)
- [Using the app](#using-the-app)
- [Diagnostics and finishing Instagram detection](#diagnostics-and-finishing-instagram-detection)
- [Tests](#tests)
- [Project structure](#project-structure)
- [Known limitations](#known-limitations)
- [Documentation](#documentation)
- [Contributing and repository hygiene](#contributing-and-repository-hygiene)
- [License](#license)

---

## What it does

- **Counts confirmed Reel presentations** in the Instagram Reels viewer, once per presentation, not once per accessibility event.
- **Stores daily totals** in a local Room database. Totals survive app restarts, phone reboots, and midnight. Each day is its own row. Nothing is reset destructively.
- **Shows a floating counter** ("Reels today: N") only while the Reels viewer is open. It is draggable and remembers its position.
- **Dashboard** with today's total, date-keyed history (newest first), service status, pause/resume, overlay toggle, and position reset.
- **Opt-in diagnostics** that record structural evidence and decision reasons, never screen text. Export and clear are user-initiated.

## Current status

Each feature is listed with what has actually been verified. "Physically tested" means on a real phone, which has **not** happened yet.

| Area | Implemented | Compiled | Unit-tested | Instrumentation-tested | Physically tested on Redmi Note 9 |
|---|---|---|---|---|---|
| Counting state machine (`ReelsTracker`) | Yes | Yes | Yes (13 tests, synthetic fixtures) | No | **No** |
| Midnight and DST date logic | Yes | Yes | Yes (3 tests) | No | **No** |
| Room persistence (atomic, idempotent commit) | Yes | Yes | Not run as a JVM test | Written, **not run** (needs a device or emulator) | **No** |
| Accessibility service lifecycle | Yes | Yes | n/a | n/a | **No** |
| Instagram detection (`InstagramDetector`) | Adapter and gate only; **no verified profile** | Yes | Gate behaviour only | No | **No: counting inactive** |
| Floating overlay | Yes | Yes | n/a | n/a | **No** |
| Compose dashboard | Yes | Yes | n/a | n/a | **No** |
| Diagnostics log and export | Yes | Yes | n/a | n/a | **No** |
| Debug APK | Yes | Yes (`assembleDebug`) | n/a | n/a | Installed: **not yet** |

**Not complete:** the requirement to count Reels automatically is **blocked** until Instagram's viewer is captured on your phone and a profile is verified. The architecture is ready for that step.

## Privacy

- No internet permission. No account, backend, analytics, advertising SDK, or cloud service.
- Data stays in app-private storage (`scrollless.db`, `diagnostics.log`, DataStore settings).
- Backup to cloud and device-to-device transfer are disabled (`android:allowBackup="false"` plus `data_extraction_rules.xml`).
- The accessibility service reads the active window's **structure** to classify the screen. Its event configuration is narrow, and it does not store text, captions, messages, or usernames.
- Diagnostics are off by default. When enabled, they record reason codes, resource IDs, class names, and geometry, and are capped at 512 KB.

## How counting works

The counting rules are in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). In short:

1. Nothing counts outside a verified Reels viewer session.
2. A presentation must stay the same for 300 ms of monotonic time (the *settle* period) before it is confirmed. This is a technical stability check, **not** a viewing-duration requirement.
3. The first confirmed presentation of a viewer session counts, unless it is the same presentation that was last counted (resumption after leaving and returning).
4. Within a session, a presentation counts only when its position is **strictly later** than the previous one. Reverse navigation does not count. Missing ordering evidence produces no count.
5. Each counted presentation is committed with a unique commit ID in one Room transaction that also increments the day's row.

A "watched" Reel here means a *confirmed presentation*, not proof of attention or completion.

## Requirements

- **Build machine:** Windows 10/11 (tested on Windows 11), JDK 17 (tested with Microsoft Build of OpenJDK 17.0.21), Android SDK Platform 35, Build-Tools 34 (installed automatically by Gradle), and Git.
- **Phone:** Android 8.0 (API 26) or newer. Verified target: Xiaomi Redmi Note 9 (not yet verified on device; see the status table).
- **Instagram:** `com.instagram.android`, installed on the phone.

## Build

From the project root in PowerShell:

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-17.0.21.103-hotspot"   # adjust to your JDK 17
.\gradlew.bat :app:testDebugUnitTest      # JVM unit tests
.\gradlew.bat :app:assembleDebug          # debug APK
.\gradlew.bat :app:lintDebug              # lint report
.\gradlew.bat :app:connectedDebugAndroidTest   # Room tests, needs a connected device or emulator
```

The debug APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

`local.properties` is created by Android Studio or you. It contains `sdk.dir=...` for your machine and is **not** committed.

## Install on your phone

Full steps are in [docs/INSTALLATION.md](docs/INSTALLATION.md). Summary:

1. Enable **Developer options** and **USB debugging** on the phone, then accept the computer's ADB prompt.
2. Check the connection: `adb devices -l`. The phone must show `device`, not `unauthorized`.
3. Install: `adb install -r app\build\outputs\apk\debug\app-debug.apk`.
4. Open ScrollLess, read the disclosure, and enable the accessibility service.

> Installing a rebuilt APK over an earlier one fails if the signing key differs. Uninstalling to fix that **deletes all local history**. Keep using the same debug keystore on the build machine.

## Permissions and Xiaomi/MIUI setup

- **Accessibility service** (required): enable "ScrollLess" under Settings > Accessibility > Installed apps (MIUI may show it under *Downloaded apps* or *Installed services*). Android's **Restricted settings** may block this for sideloaded apps; allow it under App info > ⋮ > Allow restricted settings.
- **Autostart** (MIUI, recommended): Settings > Apps > Manage apps > ScrollLess > Autostart on.
- **Battery** (recommended): Settings > Apps > Manage apps > ScrollLess > Battery saver > No restrictions.
- **Notifications**: not required; ScrollLess does not use a foreground service.
- The floating counter uses the accessibility overlay window type, so **no "Display over other apps" permission** is needed.

Force-stopping ScrollLess, or revoking the accessibility service, stops observation. Counts for that time are never reconstructed.

## Using the app

- **Dashboard:** today's total, date-keyed history, service status, and controls.
- **Tracking switch:** pauses observation without removing history.
- **Floating counter switch:** hides the overlay.
- **Reset counter position:** returns the overlay to the default corner.
- **Diagnostics:** see below.

## Diagnostics and finishing Instagram detection

Because no Instagram profile is verified yet, the next step is evidence capture:

1. Enable **Diagnostics log** on the dashboard.
2. Open Instagram and go to the Reels viewer, so Instagram is in the foreground.
3. Tap **Capture Instagram window structure**, then go back to the Reels viewer. The next Instagram window is recorded as a structural snapshot.
4. Tap **Export diagnostics log** and save the file. Review it before sharing; it contains structure only, but treat it as personal.

The snapshot includes resource IDs, class names, bounds, selected state, visibility, and collection row indices. It does **not** include text or content descriptions.

Send the exported log, the Instagram version, and a short description of the screen sequence. Those are the inputs needed to write and verify an `InstagramCompatibilityProfile` (see [docs/INSTAGRAM-COMPATIBILITY.md](docs/INSTAGRAM-COMPATIBILITY.md)).

## Tests

- `ReelsTrackerTest` (13) and `MidnightTest` (3) run on the JVM. Fixtures are **synthetic**, not captured from Instagram.
- `UsageDaoTest` (androidTest) covers idempotent commits, day creation, and retention. It uses an in-memory database and has been **compiled but not run** on a device.
- Results from the last run are recorded in [docs/TEST-RESULTS.md](docs/TEST-RESULTS.md).

## Project structure

```
app/src/main/java/com/scrollless/app/
  ScrollLessApp.kt                 Application and manual DI container
  core/tracking/                   Pure-Kotlin state machine (no Android imports)
  core/time/                       Injectable clock, local-midnight scheduling
  data/database/                   Room entities, DAO (atomic commit), database
  data/repository/                 Daily usage repository
  data/preferences/               DataStore settings
  detectors/instagram/             Instagram adapter and compatibility profiles (empty)
  service/                         AccessibilityService, sampling and processing pipeline
  overlay/                         Floating counter (accessibility overlay window)
  diagnostics/                     Bounded opt-in log and structural snapshot
  ui/                              Compose dashboard, ViewModel, MainActivity
app/src/test/                      JVM unit tests
app/src/androidTest/               Room instrumentation test
app/schemas/                       Exported Room schema (version 1)
docs/                              Architecture, compatibility, install, limitations, test results
```

## Known limitations

See [docs/KNOWN-LIMITATIONS.md](docs/KNOWN-LIMITATIONS.md). The most important:

- **Counting is inactive until an Instagram profile is verified on a device.** Nothing is counted by guesswork.
- Rapid intermediate Reels that do not stay on screen for the settle period are not counted.
- Process death between detection and commit can lose a presentation. Replay protection covers commit retries, not lost observations.
- Uninstalling the app or clearing its data deletes all local history.
- Instagram can change its layout at any time, including through server-side experiments that do not change the app version.

## Documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): components, counting semantics, date policy, persistence guarantees.
- [docs/INSTAGRAM-COMPATIBILITY.md](docs/INSTAGRAM-COMPATIBILITY.md): detection status, evidence needed, how profiles work.
- [docs/INSTALLATION.md](docs/INSTALLATION.md): toolchain, ADB, install, signing, MIUI setup.
- [docs/TEST-RESULTS.md](docs/TEST-RESULTS.md): exact commands and results from the last build.
- [docs/KNOWN-LIMITATIONS.md](docs/KNOWN-LIMITATIONS.md): open issues and unresolved cases.

## Contributing and repository hygiene

Do not commit `local.properties`, keystores, diagnostic exports, or build outputs. The `.gitignore` already excludes them.

## License

No license has been chosen yet. Until one is added, all rights are reserved by the author.
