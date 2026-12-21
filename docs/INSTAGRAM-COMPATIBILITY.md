# Instagram compatibility

## Status: blocked on device evidence

No Instagram compatibility profile is shipped. `InstagramProfiles.verified` is empty, so every Instagram window is classified as `UNSUPPORTED` (reason `no_verified_profile_for_version_<name>`) and **nothing is counted**. This is deliberate.

Reasons:

- Instagram exposes no public Android API for "the user watched the next Reel".
- Resource IDs, layout structure, and pager behaviour were not captured from a real device in this build. Writing them from memory would produce silent false counts.
- Instagram can change its layout between builds, and server-side experiments can change it without a version change.

No detector in this repository has been validated against a real phone.

## Evidence needed to write a profile

For the Redmi Note 9 with Instagram installed:

1. Instagram version name (`adb shell dumpsys package com.instagram.android | grep versionName`).
2. Android version and MIUI version (`adb shell getprop ro.build.version.release`, `ro.miui.ui.version.name`).
3. Structural captures for each of these screens, using the app's **Capture Instagram window structure** button:
   - Home feed with a video playing
   - Reels viewer, first Reel
   - Reels viewer after one forward swipe
   - Reels viewer after an aborted swipe
   - Reels viewer with a comment sheet open
   - Stories, DMs, Profile, Search (non-Reels negative screens)
4. A short description of each step, with timestamps if possible.

From these captures, the following must be established before a profile is written:

| Question | Why it matters |
|---|---|
| Which resource ID or class identifies the Reels viewer, distinct from Home feed videos? | `ViewerKind.REELS_VIEWER` vs `NON_REELS` |
| Is there a stable identity for the presented Reel (not just a row index)? | `presentationKey` |
| Is there an ordering value that increases with forward navigation? | `position`. Without it, counting is refused |
| Does a window-state or scroll event fire on each transition, and how long does the new state take to stabilise? | Settle time and resample behaviour |
| Do loops, captions, likes, and comments change the same identity? | False-positive risk |

## Profile contract

```kotlin
InstagramCompatibilityProfile(
    id = "ig-<version>-<device>",
    verifiedVersionNames = setOf("<exact versionName>"),
    reader = ViewerReader { root -> ViewerReading(viewer, presentationKey, position, reason) },
)
```

- Add it to `InstagramProfiles.verified`. Keep the `reader` free of text extraction.
- A profile applies only to the exact version names it lists. Any other version is `UNSUPPORTED`.
- Keep the reader small and side-effect-free. It must recycle any node it obtains.

## Acceptance criteria before the feature is called working

1. JVM tests using sanitized real captures (labelled as such) pass.
2. At least 100 deliberate forward transitions and 100 natural/rapid transitions are tallied by hand and compared with the app's counts. Double counts, false positives, and misses are reported separately.
3. Negative-screen sessions (Stories, DMs, Profile, Search, comments, ads) produce no counts.
4. Repeated runs on the same version are stable. Any Instagram update re-runs the gate.

Until these are met, the dashboard shows counting as inactive.

## Failure behaviour

- Missing root window: `UNSUPPORTED`, no count, no session change.
- Missing presentation key: no count, candidate cleared.
- Missing position inside a session: `direction_unknown`, no count.
- Unknown version: `UNSUPPORTED`, no count. The app never falls back to swipe counting.
