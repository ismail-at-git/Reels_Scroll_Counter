# Test results

Environment: Windows 11 Pro, PowerShell 5.1, Microsoft OpenJDK 17.0.21, Gradle 8.11.1 wrapper, AGP 8.7.3, Kotlin 2.0.21, Android SDK Platform 35, Build-Tools 34.0.0. No Android device was connected during these runs.

## Commands and results

| Command | Result |
|---|---|
| `.\gradlew.bat :app:testDebugUnitTest` | **Passed.** 16 tests, 0 failures, 0 errors (`ReelsTrackerTest` 13, `MidnightTest` 3) |
| `.\gradlew.bat :app:assembleDebug` | **Passed.** `app-debug.apk`, 9.6 MB, package `com.scrollless.app`, minSdk 26, targetSdk 35 |
| `apksigner verify --verbose app-debug.apk` | **Signed** (v2 scheme verified, debug key). Signature check only; not runtime validation |
| `.\gradlew.bat :app:compileDebugAndroidTestKotlin` | **Passed** (instrumentation test compiles; it was **not run**) |
| `.\gradlew.bat :app:lintDebug` | **Completed with 0 errors.** 40 warnings: 36 `GradleDependency`, 3 `AndroidGradlePluginVersion`, 1 `ClickableViewAccessibility` (see KNOWN-LIMITATIONS #13) |
| `.\gradlew.bat :app:connectedDebugAndroidTest` | **Not run.** No device connected |

Build warnings seen during the first full run were fixed: a missing `fillMaxSize` import, an `ExperimentalCoroutinesApi` opt-in, hard-coded overlay strings, and a touch listener missing `performClick`.

## Unit test coverage (synthetic fixtures)

- First confirmed presentation counts once; repeated observations do not.
- Forward transition counts once after settling.
- Aborted swipe returning to the same Reel does not count.
- Leaving and returning to the same Reel does not recount; advancing afterward counts once.
- Reverse navigation does not count; a later forward revisit does.
- Missing presentation evidence neither counts nor leaves the viewer.
- Unsupported evidence never counts.
- Stale observations are ignored.
- Missing direction evidence inside a session is refused, not guessed.
- Rapid intermediate presentation is not counted (documented limitation).
- Leaving clears a pending candidate.
- Midnight: ordinary day, DST start day (23-hour day), and timezone-dependent date.

These fixtures do **not** represent captured Instagram behaviour. They test the rules only.

## Not yet tested

- Room instrumentation tests on a device or emulator.
- Accessibility service behaviour on a phone.
- Any Instagram screen, transition, or negative screen on a real device.
- Overlay drag, rotation, insets, and touch interference.
- Battery, CPU, and memory overhead.
- MIUI restrictions, force-stop, reboot, and service reconnection.
- Human-tallied sessions (100 forward, 100 rapid, negative-screen sessions).
