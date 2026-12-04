# Current build workflow (Pass 15)

- A push to `main` or a manual `workflow_dispatch` starts the pipeline.
- JVM unit tests and APK packaging run in separate jobs. A failing test suite remains visible but does not block the APK job.
- The APK job fetches checksum-pinned native dependencies, builds Debug variants, and verifies the five expected files by exact name and nonzero size.
- The five APKs and a SHA-256 manifest are uploaded as a downloadable GitHub Actions artifact.
- The same five APKs are published as individual GitHub Pre-release assets, so users can download only the ABI they need.
- For a OnePlus 13, download `app-arm64-v8a-debug.apk` from the linked release. Do not choose the universal APK unless you specifically need a single package for multiple CPU architectures.
- The source archive intentionally omits the native `libXray.aar` and hev-socks5-tunnel `.so` files; CI fetches and verifies them before building.

A green APK job means the APK build and publication steps succeeded. It does not establish that the VPN works on a physical device; see `docs/TESTING.md` for device-level checks.

---

# Build-readiness pass 7

This pass addresses reproducible build and test setup, plus a concrete verification-script defect.

## Fixes

1. `scripts/verify.sh` previously assumed that the output file was exactly
   `app/build/outputs/apk/debug/app-debug.apk`. With ABI splits and a universal fallback enabled,
   Android Gradle Plugin can name the outputs `app-arm64-v8a-debug.apk` and
   `app-universal-debug.apk`. The script now discovers and reports all produced debug APKs.
2. The verification script previously fetched native dependencies only when the libXray AAR was
   absent. A partial cache (AAR present but one or more ABI `.so` files missing) could pass that
   check and then fail later. It now validates the AAR and all four ABI libraries before deciding
   whether to fetch.
3. GitHub Actions now defaults to a debug build, installs explicit Android SDK components, runs JVM
   unit tests before packaging, uploads APKs only after a successful build, and uploads test reports
   even when tests fail. Release can be selected manually, but no release signing key is included.
4. Build documentation now describes the actual split APK outputs and the cloud build path.

## Validation performed in this environment

- `bash -n` on the verification and native-fetch scripts: passed.
- GitHub Actions workflow YAML parse: passed.
- Android manifest XML parse: passed.
- Kotlin parser pass via the installed Kotlin compiler: no syntax/parser diagnostics. Full type-check
  was not possible because Android/Compose/Gradle dependencies are unavailable locally.
- Source archive integrity: checked after packaging.

## Not verified

This environment has no Android SDK and cannot resolve `services.gradle.org` (`UnknownHostException`).
The pinned native AAR and `.so` artifacts are intentionally not included in source control; the build
script downloads and SHA-256 verifies them. Therefore no claim is made that the current source compiles,
that unit tests pass, or that a working APK has been produced here.

## How to build and test

- Local: run `./scripts/verify.sh` on an x86_64 Linux/macOS host or use the equivalent Gradle tasks
  after installing JDK 17, Android SDK platform 35, and build-tools 35.0.0.
- Cloud: push this source to the GitHub repository, then open **Actions → Build and test Android app →
  Run workflow** and choose `debug`. Download the `aether-proxy-debug-apk` artifact after the job
  succeeds. The artifact includes ABI-specific APKs and the universal fallback.

A successful compile and unit-test run is the next required gate. Device testing remains necessary for
VPN permissions, tunnel traffic, network handover, IPv6/DNS leaks, failover, and Android foreground
service behavior.


## Pass 8 — GitHub Actions Android SDK setup fix

The first GitHub Actions run stopped before Gradle because `android-actions/setup-android@v3` requested Google's removed SDK package `tools`. The workflow now uses `android-actions/setup-android@v4` and explicitly installs only `platform-tools` through the action, followed by the required Android 35 platform and Build Tools 35.0.0 packages. This addresses the reported SDK setup failure; it does not establish that Gradle compilation or device-level VPN tests pass.


## Pass 9 — Gradle wrapper permission resilience

GitHub Actions reported `./gradlew: Permission denied` (exit 126). The workflow now explicitly runs `chmod +x gradlew` and invokes the wrapper through `bash ./gradlew` for tests and APK builds. The local verification script also invokes the wrapper through Bash, so ZIP extraction or Git file-mode handling cannot block execution.

## Pass 10 — Kotlin compile errors from GitHub Actions

The first real Gradle run exposed a source-level issue in `AppStore.kt`: the class
contained two companion objects. Kotlin permits only one companion object per class.
The storage constants (`STORE_ID`, `KEY_SUBSCRIPTIONS`, `KEY_PROFILES`,
`KEY_SELECTED`, `KEY_SETTINGS`) and the public `MANUAL_SUBSCRIPTION_ID` constant
were in the second companion object, so they were not available to the class and
`SubscriptionRepository` as expected. Pass 10 merges all constants into the single
companion object, resolving the reported unresolved references and duplicate
companion declaration.

Validation limitation: this environment cannot download Gradle because DNS access
to `services.gradle.org` is unavailable. The fix is based on the exact compiler
diagnostics supplied from the GitHub Actions run; a fresh CI run is still required
to confirm compilation and expose any subsequent errors.


## Pass 12 — Publish individual debug APK files (historical)

Pass 12 introduced five individual Debug APK release assets. At that point the workflow was manual-only. Pass 13 adds automatic builds on pushes to `main`; see the current workflow summary at the top of this file. The APK assets remain individual files, not an Actions artifact ZIP.


## Pass 13 — finalized UI and automatic debug builds

The visual system is finalized across the main and secondary screens with four coordinated theme modes (AMOLED, Dark, Light, System), a complete Material 3 typography scale, shared shape tokens, consistent cards and headers, and theme-aware system-bar icon contrast. The Appearance section now explains the selected mode and shows a live palette preview. App Routing and Logs receive the shared screen treatment.

The debug workflow now runs on every push to `main` and remains manually runnable with `workflow_dispatch`. It continues to publish each of the five APK variants as individual GitHub Release assets.

Local Gradle compilation could not be completed because this environment cannot resolve `services.gradle.org`; see `docs/UI_REDESIGN.md` for the exact verification boundary.


## Pass 15 — APK delivery independent of unit tests

The previous workflow placed JVM unit tests and APK assembly in one job. GitHub Actions stops subsequent steps after a failed test step, which could leave only the always-uploaded test report and no APK. Pass 15 splits tests and packaging into independent jobs. The APK job now verifies all five expected split/universal APK filenames, uploads the APKs plus a SHA-256 manifest as a workflow artifact, and then publishes the APKs as individual GitHub Release assets. This also preserves the Actions artifact if GitHub Release publication itself fails.
