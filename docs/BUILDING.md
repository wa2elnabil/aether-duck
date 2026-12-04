# Building

## Standard host (x86_64 Linux, Windows, macOS)

1. Install JDK 17.
2. Install Android SDK platform 35 and build-tools 35.0.0.
3. Copy `sdk.properties.example` to `local.properties` and set `sdk.dir`.
4. Fetch the pinned native artifacts (required; they are not committed):

```bash
./scripts/fetch-native-libs.sh
```

5. Build and test:

```bash
./scripts/verify.sh
```

The script checks for **all** native artifacts (the libXray AAR and each ABI's hev shared library),
fetches any missing artifacts with SHA-256 verification, runs the JVM unit tests, and builds the debug APK set
(ABI-specific APKs plus the universal APK). It detects the actual APK filenames instead of assuming that ABI
splits produce `app-debug.apk`.

Android Studio can import the root `build.gradle.kts` directly. Run the native fetch script before the
first Gradle sync, otherwise `app/libs/libXray.aar` will be missing. For a cloud build without a local
SDK, use the GitHub Actions workflow described in the root README.

Debug APKs are written to `app/build/outputs/apk/debug/`. Gradle emits a separate APK for each
configured ABI and a universal APK. The ARM64-only output is the smallest choice for modern Android
phones. Release builds are unsigned unless `AETHER_KEYSTORE_PATH`, `AETHER_KEYSTORE_PASSWORD`,
`AETHER_KEY_ALIAS`, and `AETHER_KEY_PASSWORD` are supplied. An unsigned release APK cannot be installed
normally. Use a persistent private keystore for updates; do not commit signing material.

## Native dependencies

The source repository intentionally excludes:

- `app/libs/libXray.aar` — 51 MB, MIT libXray wrapper + MPL-2.0 Xray-core
- `app/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so` — MIT

`./scripts/fetch-native-libs.sh` downloads the exact upstream releases and verifies SHA-256:

- libXray `v26.11.9` → `app/libs/libXray.aar`
- hev-socks5-tunnel `2.20.0` → four ABI directories

To rebuild from source instead:

```bash
./scripts/fetch-native-libs.sh --from-source
```

Requirements for source builds:

- Go 1.27.x and gomobile (`go install golang.org/x/mobile/cmd/gomobile@latest && gomobile init`)
- Python 3, git
- Android NDK 27+ (`ANDROID_NDK_HOME`, or an NDK installed under `ANDROID_HOME/ndk`)

The script builds hev with `APP_PLATFORM=android-21`. The default prebuilt hev artifact is compiled
against API 29; use `--from-source` if you need verified Android 5.0 runtime support.

### Why no libHysteria2?

Hysteria2 is handled by Xray-core's native `hysteria` outbound through libXray. A second Go-based
library in the same `:vpn` process would embed a second Go runtime, which is unsupported and can crash
at load time. There is also no sing-box dependency in this project. See `NOTICE`.

## arm64 Linux hosts

Google ships the Android SDK build tools (`aapt2`, `aidl`, `zipalign`) as **x86_64 ELF binaries**. On an
arm64 host they fail with `Exec format error` unless an x86_64 user-mode emulator is available. This is
an SDK/toolchain limitation, not a project issue.

The original build used:

- `qemu-user-static` + amd64 `libc6`/`libstdc++6`/`zlib1g`
- wrapper scripts for `aidl`, `aapt2`, `aapt`, `zipalign` that exec
  `qemu-x86_64-static -L /usr/x86_64-linux-gnu <tool>.real "$@"`
- `android.aapt2FromMavenOverride=/opt/android-sdk/build-tools/34.0.0/aapt2` in
  `~/.gradle/gradle.properties`, because AGP otherwise downloads its own x86_64 AAPT2 artifact.

Use a real x86_64 CI runner for reproducible release builds.

## ABI size

The APK is universal and includes all four ABIs because libXray carries a Go runtime per ABI. For
smaller distribution artifacts, enable ABI splits:

```kotlin
android {
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = false
        }
    }
}
```

The arm64-only APK is roughly 42 MB.


**GitHub Actions note:** The workflow uses `android-actions/setup-android@v4` and explicitly requests `platform-tools`; it does not request the obsolete Android SDK `tools` package.
