# Android releases and updates

The reference is liz-money-note dev at 7e07b73. The app uses the single display name `call blocker` in every locale. The package ID `dev.callguard`, signing identity and JNI names remain stable across upgrades. Its update check is independent from number lookups. Screening never starts the updater.

The main branch and pull requests run validation. A v-prefixed version tag builds and publishes a signed release with the tag version and Actions run number. Only explicitly enabled release builds check for stable updates. An immediate check and hourly rechecks maintain a session badge. The first successful automatic check may offer installation once. Later dismisses the prompt without losing the pending update. Manual checks report their result. The system installer requires user consent.

Use the public ailtariel/call-blocker repository. Fetch release metadata and assets anonymously. Remove legacy GitHub credentials on update check and keep PhoneBlock credentials independent. Reuse a complete verified APK by version. A release page is an alternative when the release has no APK. The default release workflow produces a SHA-256 sidecar. Validate the application identity, current signer and increasing version code before offering the file to Android.

Acceptance covers disabled local builds, tagged build identity, no prompts on screening or errors, numeric comparison, draft and prerelease exclusion, dismissal and repeat checks, manual feedback, cached downloads, installation permissions and public assets.
