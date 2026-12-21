# Installation

## 1. Toolchain (Windows)

| Tool | Version used | Notes |
|---|---|---|
| JDK | Microsoft Build of OpenJDK 17.0.21 | `winget install Microsoft.OpenJDK.17`. Set `JAVA_HOME` if it is not on PATH |
| Android SDK | Platform 35, Build-Tools 34 | Gradle installs missing packages. The SDK is at `%LOCALAPPDATA%\Android\Sdk` |
| Gradle | 8.11.1 (wrapper) | `gradlew.bat` downloads it on first run |
| Android Gradle Plugin | 8.7.3 | Set in `gradle/libs.versions.toml` |
| Kotlin | 2.0.21 | Compose compiler plugin is the same version |

Android Studio also works. Open the project folder and let it sync. Use the JDK 17 bundled with Android Studio if you prefer.

## 2. Create `local.properties`

Android Studio creates this automatically. Otherwise, create `local.properties` in the project root:

```
sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

It is git-ignored.

## 3. Build

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-17.0.21.103-hotspot"
.\gradlew.bat :app:assembleDebug
```

Output: `app\build\outputs\apk\debug\app-debug.apk`.

## 4. Phone setup (Redmi Note 9, MIUI)

1. Settings > About phone > tap **MIUI version** seven times to enable developer options.
2. Settings > Additional settings > Developer options > enable **USB debugging** (and **Install via USB** if offered).
3. Connect by USB, choose **File transfer** mode if asked, and accept the RSA fingerprint prompt on the phone.
4. Check: `adb devices -l` must show your device with `device` status. `unauthorized` means you must accept the prompt. Nothing listed means the USB cable or driver is the problem.

Note: Windows ADB sees the phone only through Windows. WSL does not see it unless you attach the USB device to WSL explicitly.

## 5. Install

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Or run the app from Android Studio with the phone selected.

If MIUI blocks the install, allow USB installs under developer options and approve the prompt on the phone.

## 6. Enable the accessibility service

1. Open ScrollLess and read the disclosure.
2. Settings > Accessibility > Installed apps (or *Downloaded apps*) > **ScrollLess** > turn on.
3. If the toggle is greyed out with a "restricted setting" notice: Settings > Apps > Manage apps > ScrollLess > ⋮ > **Allow restricted settings**, then return to accessibility.

## 7. MIUI background limits

- Settings > Apps > Manage apps > ScrollLess > **Autostart**: on.
- Settings > Apps > Manage apps > ScrollLess > **Battery saver**: **No restrictions**.
- Lock ScrollLess in recent apps if your launcher supports it.

These are settings in the MIUI interface and may move between MIUI versions. ScrollLess cannot change them.

## 8. Signing and reinstalls

Debug builds are signed with the local debug keystore at `%USERPROFILE%\.android\debug.keystore`. Android creates it on the first build.

- A build on a different machine uses a different key. Installing over an existing copy then fails with a signature mismatch.
- The only fix that uses the same app identity is to uninstall first. **Uninstalling deletes all history.** Back up the diagnostics export first if you need it, but note that the database itself is not exportable from V1.
- Verify the signature of the built APK:

  ```powershell
  & "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0\apksigner.bat" verify --verbose app\build\outputs\apk\debug\app-debug.apk
  ```

  A successful signature check proves the file is signed. It does not prove the app works on your phone.

## 9. Uninstall

```powershell
adb uninstall com.scrollless.app
```

This deletes the Room database, DataStore settings, and diagnostics log.
