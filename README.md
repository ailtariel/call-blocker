# call blocker

Android 10+ (API 29), ARM64. Kotlin and Compose own Android integration, call timing, storage and UI. Blood 0.0.28 owns anchored wildcard matching and decision priority, via a small C JNI bridge.

## Getting started

1. Install the signed APK from [GitHub Releases](https://github.com/ailtariel/call-blocker/releases/latest). In 防护, select **call blocker** as the system caller ID and spam application. This replaces any previous holder of the screening role. It keeps your dialer.
2. Open 规则库. Edit the existing personal lists or create shared lists. Use one pattern per line. Examples include `+97150123????`, `+8617[0-2]*`, `*8888` and exact international numbers. The first two examples illustrate syntax only.
3. Under 防护, select enabled libraries and reject, silence or record-only. Use the profile name to switch profiles. Creating a profile starts with no enabled libraries. Copying a profile shares its libraries. A local white rule wins over a black one. A contact exemption wins over both.
4. 黑名单模式 applies selected block rules and optional reputation checks. 白名单模式 filters all delivered calls except allowed callers. Without contact permission, Android skips saved contacts. Turn off the contact exemption to request permission for strict screening.
5. Under 识别, import UTF-8 text or CSV with one international number per line in column one, optional header `phone`. A successful import replaces only the shared manual reputation feed. Enable automatic recognition in each desired profile. Regional counts are shown for +971 and +86. An empty feed has no detection capability.
6. 记录 shows the last 100 local screening decisions, with full caller numbers where available. Older entries contain only the suffix. Grant optional call log access from this screen to view all retained incoming Android calls, including those before installation. Access depends on Android and installer policy. Outgoing calls are excluded. Clearing app decisions leaves the system log intact.
7. Tap 黑名单 or 白名单 beside a number to add it. Tap again to remove it. These buttons reflect exact entries in the active libraries. A switch removes the opposite exact entry. The first enabled library of that type receives additions, or a new library is created for the profile. Removal applies to all enabled copies. The app asks before changing a library used by other profiles. Wildcard matches are shown separately.

## System modes

Android owns ringing and Do Not Disturb (DND). In priority-only mode the app defers every call, including blacklisted numbers, to Android. Early rejection can prevent Android from recognizing a second caller as a repeat. The app also defers when the system mode is unreadable or a screening deadline expires. Under alarms-only or total silence, rules still run and the app never enables sound. Sleep or driving modes that do not expose a system interruption filter are not independently detected.

Android may withhold hidden or unavailable numbers. The app leaves short codes and malformed numbers alone. For a mainland Chinese and UAE SIM together, select 防护 → 本地号码归属 → 中阿双区. Both SIMs use the active profile. Android does not guarantee a SIM identifier during screening. Explicit + or 00 numbers keep their country code. Dual mode uses Android E.164 validation for both countries and defers ambiguous or invalid calls without an online lookup. The rule editor offers a region for national patterns. Existing single-region settings are preserved.

## Data sources and privacy

The app ships with no third-party number data. Network lookups are disabled by default. A manual PhoneBlock download is separate from enabling live queries. Use an authorized token for the corresponding environment. Debug builds target the test system and release builds target production. Do not use production credentials for development.

PhoneBlock requires app registration for third-party integration. No registration or token is bundled. See [integration instructions](https://github.com/haumacher/phoneblock/blob/master/INTEGRATIONS.md). Sync is user-initiated, full first then incremental, at most daily. It does not mirror personal PhoneBlock lists. Use local exceptions for numbers you want to protect. A local hit is final. The default threshold is 10 votes. The app ignores unknown rating categories and archived community entries.

Only unresolved callers in blacklist mode can trigger live queries. A request sends the first four hex characters of the required SHA-1 identifier over HTTPS, along with the account token, never the raw caller number. The provider can still observe IP, timing, token and prefix. Candidate matches are compared exactly on device. The app sends no reports or contacts. Tokens are encrypted with Android Keystore. Network errors result in no extra blocking. Do not rely on this app for emergency handling.

## Build

Use JDK 21, the included Gradle 8.14.3 wrapper, Android SDK platform 36 and build-tools 35.0.0, Android NDK r29 and Blood 0.0.28. Set `sdk.dir` in local.properties or use ANDROID_HOME. Set ANDROID_NDK_HOME to the unpacked NDK if outside the SDK's ndk/android-ndk-r29 directory. Set BLOOD_BIN to the Blood executable when installed outside the default Windows location. Windows host tests need MSVC tools and Clang with LLD. Set BLOOD_LLVM_BIN if outside the default Blood-LLVM-23.1.7/bin directory.

```powershell
./gradlew.bat assembleDebug testDebugUnitTest lintDebug
Set-Location engine
blood check
blood test
```

The APK is in `app/build/outputs/apk/debug/app-debug.apk`. The local Gradle tasks build both ARM64 shared libraries from source. Host tests exercise the same native entry points. Use a separate release signing key for distribution. Windows is the verified build host.

[Design](docs/screening/%5Bdesign%5Dscreening.md) · [History and dual regions](docs/screening/%5Bdesign%5Dhistory.md) · [Verification](docs/screening/2026-12-31-implementation.md) · [Source research](docs/screening/sources.md)

## CI and release signing

[Android APK Release](.github/workflows/android-apk-release.yml) runs Blood checks and native tests, Kotlin/JNI tests, Android lint and a debug build on main and pull requests. Manual runs build without publishing. The unsigned release staging artifact is for the signing job only.

Before pushing a release tag, configure these [repository Actions secrets](https://github.com/ailtariel/call-blocker/settings/secrets/actions). Keep the original signing key and passwords backed up outside Git. Use the same signing identity for every update.

| Secret | Value |
| --- | --- |
| ANDROID_KEYSTORE_BASE64 | Base64 of the binary release keystore |
| ANDROID_KEYSTORE_PASSWORD | Store password |
| ANDROID_KEY_ALIAS | Signing alias |
| ANDROID_KEY_PASSWORD | Private key password |

Use a version tag such as `v0.1.2` on a verified main commit. The workflow sets versionName from the tag without v, versionCode from the workflow run number, and enables the updater. Keep both versions increasing. The signing job validates the signature and 16 KiB alignment before publishing `call-blocker-v0.1.2.apk` and the corresponding `.sha256` to GitHub Releases. Missing secrets fail the job. No signing keys or repository credentials belong in the project or the compiled app.

## App updates

Use the signed APK from [Releases](https://github.com/ailtariel/call-blocker/releases) for the initial installation. Debug APKs and locally built releases have updates disabled by default. Android cannot upgrade a debug-signed installation to a different release key in place. Removing the debug app clears its local data.

Enabled releases check [the latest stable release](https://api.github.com/repos/ailtariel/call-blocker/releases/latest) at startup and hourly while the UI is active. The first successful automatic check can display a dismissible prompt. The About tab retains a badge and allows manual checks or installation. Public releases and assets are fetched anonymously. The first update check removes any previously saved GitHub credential from app storage. PhoneBlock credentials stay separate. The update service never includes caller data. APK installation needs user consent and Android may request permission to install from this source.

[Update design](docs/release/%5Bdesign%5Dupdates.md) · [Port and verification notes](docs/release/2026-12-31-port.md)
