# Android implementation

1. Create the Android project, Blood package, host tests and JNI bridge. Check ABIs and Android ARM64 shared objects.
2. Wire Kotlin storage, numbering, offline import, opt-in queries and system service. Check rule priority, timeout and privacy paths.
3. Implement Compose management, validate debug APK and document data sources and device checks.

No commits requested. Physical-device testing is deferred.

Blood 0.0.28 passed check and both host test groups. Cross-compiled libengine.so with NDK r29, checked SONAME, imports and 16 KiB ELF alignment. Integrated ABI tests in Gradle.

Both ARM64 and Windows JNI bridges built successfully. Five JVM tests passed against the actual Blood DLL, covering regional parsing, syntax, native decisions, offline behavior and prefix matching. SQLite uses atomic replacement, indexed exact lookups and WAL. Contacts and priority checks run off the main thread.

## Integration results

Used an isolated headless API 37 Android 17 emulator with 16 KiB pages and ARM64 translation. Installed the debug build and selected the screening role through the Android role prompt. No physical phone was accessed.

- Entered a local 0501234* block and a single overlapping allow rule in the UI. Verified Android call log type 6 (screening rejection) and type 3 (allowed, then disconnected by the simulator).
- Imported a two-row CSV with +971 and +86 test numbers. Both region counts were 1. Observed a +86 rejection and a +971 record-only result. Imported a file with a malformed third line and verified both earlier rows remained in SQLite.
- Copied the profile, enabled allow-only mode and observed rejection of an unlisted number. Switched back to the original profile and exercised silent and record-only actions. Audible output was not measured.
- Reproduced a priority-mode conflict with READ_CONTACTS granted and Android repeat callers enabled. Early rejection prevented the second call bypass. With priority mode delegated to Android, Telecom showed DND suppressed then DND not suppressed on two calls from a new number. Restored normal mode and checked rejection resumed.
- Installed the final debug artifact. Terminated the test app process, verified no PID, then simulated a matching incoming call. Android launched a new PID and recorded a screening rejection with a single filtering_completed observation of 599 ms. This is neither a benchmark nor a phone measurement.
- Gradle assembleDebug, testDebugUnitTest and lintDebug passed. Five lint warnings concern Gradle currency and optional Kotlin extensions. APK v2 signature and 16 KiB zip alignment verified. SHA-256 D52C57D1A73C36EC0FCC6D3837AB3EC99C1A0804F886D5F1C252E3725384CD20.

No PhoneBlock account was registered or token used. Live API requests, remote sync, network failure timing, regional detection quality, real Sony modes, dual SIMs, direct boot and real ringing remain unverified. The debug build targets the PhoneBlock test service.
