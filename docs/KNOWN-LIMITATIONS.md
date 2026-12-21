# Known limitations

## Blocking

1. **Automatic counting is inactive.** No Instagram profile is verified on a device, so no Instagram window produces a count. The dashboard states this. See [INSTAGRAM-COMPATIBILITY.md](INSTAGRAM-COMPATIBILITY.md).
2. **Physical validation has not been done.** The app has not been run on a Redmi Note 9 or any other phone in this build. Accessibility behaviour, the overlay, MIUI restrictions, and the Room instrumentation test are unverified on hardware.

## Counting semantics

3. Rapid intermediate Reels that stay on screen for less than the settle period (300 ms plus the re-sample delay) are not counted.
4. Position ordering is required inside a viewer session. Without it, nothing counts after the first Reel of that session.
5. Returning to a genuinely different Reel after leaving counts it as a new presentation. This is a policy choice, not a verified fact about Instagram.
6. Feed reloads, sponsored Reels, interstitial ads, and entries from DMs, Explore, or Profile are not specially handled. They are unverified.
7. Midnight while the same Reel stays on screen does not recount the Reel. The new day's row is created on the next commit.
8. Exactly-once counting is not guaranteed. A process death between detection and commit can lose a presentation. Commit IDs prevent double-applying a retry of the same commit, not a re-observation after restart.

## Platform

9. The app does not run while Android has force-stopped it or the accessibility service is revoked. Time spent disconnected is never reconstructed.
10. MIUI autostart and battery restrictions can stop the service. Settings vary by MIUI version and cannot be controlled by the app.
11. Accessibility events are configured globally (to detect leaving Instagram), so the service wakes for events from every app. Battery impact has not been measured on-device.
12. Overlay touch handling: a touch that starts on the counter is consumed. Taps elsewhere reach Instagram.
13. Lint reports one `ClickableViewAccessibility` warning on the overlay touch listener. The listener calls `performClick()` on tap, so the warning is a false positive for this custom view.

## Data

14. Uninstalling, clearing app data, or changing the signing key (after uninstall) deletes all local history. There is no import or cloud copy by design.
15. The `count_commits` table grows by one row per counted Reel. No pruning is implemented. At typical volumes this is small, but it is unbounded.
16. Diagnostics exports may contain resource IDs and structural geometry. They are not for public sharing without review.

## Build

17. Gradle dependencies are not at their latest versions. Lint reports 36 `GradleDependency` and 3 `AndroidGradlePluginVersion` warnings. Upgrades are deliberately deferred to a separate change, because upgrading Compose, Room, or AGP can break builds without a device test cycle.
18. `compileSdk` is 35, the highest level the chosen AGP 8.7.3 supports without warnings. The SDK package `android-37.0` on the build machine is not used.
19. UI strings are partly hard-coded in Compose code (dashboard). Only the overlay and service strings are in `strings.xml`. Localisation is not implemented.
20. No release build, signing configuration, or Play Store setup exists. Only the debug APK is produced.
