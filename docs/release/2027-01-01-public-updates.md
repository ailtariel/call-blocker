# Public updates and app name

The launcher, system role dialog, dashboard and About page use the shared non-translatable label `call blocker`. Release automation names packages `call-blocker-v<version>.apk`. The application ID, JNI bindings and signing key remain unchanged.

GitHub update requests no longer read or transmit a repository token. Checking for updates deletes the obsolete encrypted GitHub preference file. The separate PhoneBlock credential and lookup settings are unchanged.

## Verification

- Verified public repository metadata and fetched the latest stable release and its SHA-256 sidecar without authentication. The published digest matched the checksum.
- All 12 JVM tests passed. Debug lint reported zero errors and six advisory warnings. Actionlint passed.
- Built both variants. Verified version 0.1.2, code 3, ARM64, package name, application label, signature and 16 KiB alignment.
- On an API 37 emulator, installed the signed 0.1.1 build and upgraded to the signed 0.1.2 APK. The first installation timestamp was preserved. Verified the name in the dashboard, About and Android role dialog. Manual checking against the public repository returned “Already up to date” with no GitHub token.
