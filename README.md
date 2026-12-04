# Aether Proxy

A native Android VPN/proxy client for **VLESS / REALITY, Trojan, Shadowsocks and Hysteria2**.
Kotlin + Jetpack Compose (Material 3) UI, a dedicated `:vpn` process for the data plane, Xray-core for
the protocols, and hev-socks5-tunnel as the TUN → SOCKS5 bridge.

> **Legal:** Aether Proxy is provided for personal, lawful use only. Users are responsible for complying
> with the laws and network policies that apply to them. The maintainers do not operate, endorse or
> provide proxy servers.

## Screenshots

The images below are **placeholders**; replace them with real device captures before publishing the
repository or a release.

| Home | Profiles |
|---|---|
| ![Home screen placeholder](docs/screenshots/home.svg) | ![Profiles screen placeholder](docs/screenshots/profiles.svg) |
| **Subscriptions** | **Settings** |
| ![Subscriptions screen placeholder](docs/screenshots/subscriptions.svg) | ![Settings screen placeholder](docs/screenshots/settings.svg) |

## Supported protocols

| Protocol | Share link | Transport notes |
|---|---|---|
| VLESS | `vless://` | TLS, REALITY, WS, gRPC, XHTTP, TCP; UUID + flow |
| Trojan | `trojan://` | TLS/SNI, WS, gRPC, TCP |
| Shadowsocks | `ss://` | SIP002 and legacy links; AEAD methods |
| Hysteria2 | `hysteria2://`, `hy2://` | QUIC/TLS, salamander obfuscation, port hopping |

Hysteria2 is handled by **Xray-core's native `hysteria` outbound** through libXray. There is no separate
`libHysteria2` dependency, and no sing-box dependency, in this project. See [NOTICE](NOTICE) for the
license implications and [Native dependency policy](#native-dependency-policy).

## Features

- Subscription URL import (Base64 or plain-text list) with `Subscription-Userinfo` quota/expiry metadata.
- Manual `ss://`, `trojan://`, `vless://`, `hysteria2://` link import.
- Profiles grouped by subscription: select, reorder, delete.
- **TCP connect latency** (3 s timeout) and **real HTTP HEAD latency** through each profile's own
  protocol (Xray `pingBatch` to `https://www.gstatic.com/generate_204`).
- Per-profile green/yellow/red latency chips, bulk testing per subscription with bounded concurrency,
  and sort-by-latency after a test.
- One-tap connect/disconnect with live upload/download speed and session duration.
- Per-app routing: all apps, allow-list, or disallow-list. Aether excludes itself from the tunnel.
- Configurable DNS, MTU, IPv6 capture and AMOLED/dark/light/system themes.
- Foreground VPN notification with disconnect action; state survives the UI process being killed.
- MMKV persistence in multi-process mode.
- 16 KB page-size aligned native libraries for 64-bit devices.

## Architecture

```text
┌──────────────────────────── UI process ────────────────────────────┐
│ Compose UI ── AppViewModel ── Repositories ── MMKV                  │
│                         │ AIDL state / startService intents         │
└─────────────────────────┼───────────────────────────────────────────┘
                          ▼
┌──────────────────────── :vpn process ───────────────────────────────┐
│ ProxyVpnService (VpnService, foreground)                            │
│   │ ParcelFileDescriptor (fd kept open; detachFd() is never used)   │
│   ▼                                                                 │
│ hev-socks5-tunnel (JNI) ── 127.0.0.1:<ephemeral SOCKS5> ── libXray   │
│                                                        │            │
│                                                        ▼            │
│                                  VLESS / Trojan / SS / Hysteria2    │
└─────────────────────────────────────────────────────────────────────┘
```

Key invariants:

1. Xray/Hysteria do not read packets from the TUN fd; **hev-socks5-tunnel is mandatory**.
2. TUN IPv4 `10.255.0.2/32`, IPv6 `fc00::2/128`, MTU `1500` and the hev YAML must match.
3. The app is excluded from the tunnel, and libXray receives a `VpnService.protect(fd)` controller.
4. Startup order is TUN → hev → Xray → SOCKS-ready → `CONNECTED`; shutdown is Xray → hev → close PFD.
5. A failed SOCKS probe or config test produces `Core failed to start: …` / `Core config failed: …`,
   never a false `CONNECTED`.

More detail: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Build

### Prerequisites

- JDK 17
- Android SDK platform 35 and build-tools 35.0.0
- `curl`, `unzip`, and `sha256sum`
- Optional, for `--from-source`: Go 1.27.x, Python 3, git, and Android NDK 27+

```bash
cp sdk.properties.example local.properties   # set sdk.dir
./scripts/verify.sh                            # fetch native libs, run tests, build debug + release APKs
```

The app enables ABI splits and a universal fallback, so Gradle may produce several APKs. The universal
APK is normally named `app-universal-debug.apk`; use the `arm64-v8a` APK for a modern Android phone if
you want a smaller install. The verification script lists every APK actually produced rather than
assuming a fixed filename.

**Build without a local Android SDK:** every push to `main` automatically starts **Build and publish Android debug APKs**. You can also start it manually from **Actions → Build and publish Android debug APKs → Run workflow**. The workflow runs JVM unit tests and builds all five debug APKs: `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`, and universal. Unit tests and APK packaging run in separate jobs, so a test failure does not block APK generation. After a successful package build, the five APKs are uploaded both as a downloadable Actions artifact and as five individual GitHub Release assets. Open the release linked in the workflow summary for individual `.apk` downloads, or download the `aether-proxy-debug-apks-*` artifact. For a OnePlus 13 or another ARM64 Android phone, use **`app-arm64-v8a-debug.apk`**; you do not need the larger universal APK.

The release assets are debug builds and are automatically debug-signed by Android Gradle Plugin, making them suitable for installation/testing. This workflow intentionally does not build release variants.
### Rebuild native dependencies from source

```bash
./scripts/fetch-native-libs.sh --from-source
```

This clones the pinned upstream tags, builds `libXray.aar` with gomobile/NDK, builds
`libhev-socks5-tunnel.so` for all four ABIs with `APP_PLATFORM=android-21`, and places the outputs in
the ignored paths. Building libXray is heavy (Go runtime + NDK); the default fetch mode is recommended
for normal development.

### Native dependency policy

The source repository intentionally **does not commit** these redistributed build artifacts:

- `app/libs/libXray.aar` (51 MB, MIT wrapper + MPL-2.0 Xray-core)
- `app/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so` (MIT)

`scripts/fetch-native-libs.sh` downloads the exact pinned upstream releases and verifies SHA-256, or
rebuilds them from source. The release APK attached to GitHub Releases contains the compiled artifacts.

`libHysteria2` is **not** a dependency of this project; Hysteria2 support comes from Xray-core. Do not add
a second Go runtime to the `:vpn` process: libXray and libHysteria2 would each embed a Go runtime and can
crash the process. If you add a new native component, update [NOTICE](NOTICE) and the fetch script.

## Project layout

```text
app/src/main/java/com/aetherproxy/app/
  core/              libXray JSON bridge, Xray config builder, CoreManager, tun2socks
  data/model/        ProxyProfile, Subscription, VpnSettings, VpnStatus
  data/net/          OkHttp subscription fetcher, latency tester
  data/parser/       Share-link and subscription parsers
  data/repo/         Subscription/Profile repositories
  data/store/        MMKV-backed AppStore
  service/           ProxyVpnService, VpnController, AIDL contract
  ui/                Compose screens (home, profiles, subscriptions, settings)
  util/              Base64, formatting, ports, TUN address helpers
app/src/main/aidl/    IVpnService + IVpnStateListener
scripts/              Native dependency fetch/build script
docs/                 Architecture, testing, verification, screenshot placeholders
```

## Testing

```bash
./gradlew :app:testDebugUnitTest
```

26 JVM tests cover the parsers, Base64, subscription metadata, Xray config assembly and structural
config validation. On-device integration/leak/lifecycle steps are in [docs/TESTING.md](docs/TESTING.md).
The build/verification record for the last checked build is in [docs/VERIFICATION.md](docs/VERIFICATION.md).

### Pipeline diagnostics

```bash
adb logcat -s AetherPipeline
```

The log contains the raw TUN fd, MTU, IPv4/IPv6, local SOCKS port, protocol/core type, tun2socks start,
Xray config test/start, SOCKS readiness, the first 20 `protect(fd)` results and shutdown order.

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for the 1.0.1 connection-pipeline and latency-testing changes.

## Known limitations

- **Hysteria2 TLS options:** current Xray-core rejects `insecure=1`, `pinSHA256` and `obfs=gecko` links.
  Salamander obfuscation and port hopping are supported. A provider that requires insecure TLS needs a
  separate Hysteria core process.
- **Shadowsocks SIP003 plugins:** plugin strings are parsed for display, but Xray-core does not execute
  SIP003 plugins. A plugin-dependent SS server will not work.
- **hev prebuilt:** the fetched 2.20.0 binary is compiled against API 29. The manifest is `minSdk 21`;
  use `--from-source` (which builds with `APP_PLATFORM=android-21`) if you need verified Android 5 support.
- **On-device validation:** the headless build environment used for this import could build and unit-test
  the project, but could not run `adb`/a real VPN session. Follow [docs/TESTING.md](docs/TESTING.md) before
  publishing a release.
- TCP latency testing measures a TCP handshake; the separate HTTP column is the end-to-end protocol
  measurement. Both are direct from the UI process, not through the active tunnel.
- The real HTTP latency test starts a temporary Xray instance in the UI process. This is separate from
  the `:vpn` process's Go runtime; avoid adding another Go library to the UI process.

## Security

- `android:allowBackup="false"`; subscription credentials are not backed up.
- No secrets, keystores or `local.properties` are tracked.
- Credentials are never logged.
- The app excludes itself from the VPN, so Aether's own subscription refresh/latency traffic bypasses the
  tunnel by design.
- `QUERY_ALL_PACKAGES` is used only by the per-app routing picker. If you publish on Google Play, provide
  the required policy justification or remove the picker.

## License

Project code: **Apache License 2.0** (see [LICENSE](LICENSE)).
Third-party components: see [NOTICE](NOTICE).

## Publishing

Suggested flow:

```bash
git status
./gradlew :app:testDebugUnitTest :app:assembleRelease
git tag -a v1.0.1 -m "Aether Proxy 1.0.1"
git push origin main --tags
gh release create v1.0.1 aether-proxy-1.0.1-release.apk \
  --title "Aether Proxy 1.0.1" \
  --notes "Fix VPN pipeline ordering and add TCP/HTTP latency testing."
```

Google Play policies restrict apps whose primary purpose is bypassing network restrictions in some
jurisdictions. Prefer GitHub Releases/F-Droid and include the legal disclaimer above.
