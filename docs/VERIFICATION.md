# Verification record

Date: 2026-11-29

This record documents the build used to produce the 1.0.1 release APK. The APK is attached to the GitHub
Release, not committed to the source repository. `scripts/fetch-native-libs.sh` reproduces the native
dependency inputs from pinned upstream artifacts.

Artifact SHA-256: `146e46038ad42f2e717ffa0988c99dadbefbaa6438e59dbac77cc4e18be43e28`

## Build

```text
./gradlew :app:testDebugUnitTest :app:assembleRelease   BUILD SUCCESSFUL
./gradlew :app:lintDebug                                BUILD SUCCESSFUL (0 errors, 10 warnings)
apksigner verify --min-sdk-version 21 dist/aether-proxy-1.0.1-release.apk
  Verifies: v1, v2, v3
```

The release APK was then signed with the Android debug keystore for sideloading. `aapt2 dump badging`:

```text
package: name='com.aetherproxy.app' versionCode='2' versionName='1.0.1'
sdkVersion:'21'
targetSdkVersion:'35'
native-code: 'arm64-v8a' 'armeabi-v7a' 'x86' 'x86_64'
```

Merged manifest:

```text
allowBackup=false
extractNativeLibs=true
service process=":vpn"
service foregroundServiceType=specialUse
```

## Unit tests

26 tests, 0 failures, 0 errors, 0 skipped.

| Suite | Tests |
|---|---:|
| `ShareLinkParserTest` | 10 |
| `SubscriptionParserTest` | 6 |
| `Base64CodecTest` | 5 |
| `XrayConfigBuilderTest` | 2 |
| `XrayConfigValidatorTest` | 3 |

## Native libraries

`readelf -l` on all APK `LOAD` segments:

- arm64-v8a and x86_64: `0x4000` (16 KB) for libandroidx.graphics.path, libgojni,
  libhev-socks5-tunnel and libmmkv.
- 32-bit artifacts are `0x1000` for MMKV; 16 KB devices are 64-bit only, so this does not affect
  Android 15 16 KB compatibility.

## Xray integration (host-side)

Using the official libXray v26.11.9 Linux ARM64 artifact:

```text
xrayVersion -> 26.11.9
convertShareLinksToXrayJson:
  Shadowsocks             success
  Shadowsocks + obfs      success (plugin ignored by core)
  Trojan + TLS/WS         success
  VLESS + TLS/WS          success
  VLESS + REALITY         success with a valid 32-byte pbk
  Hysteria2               success (auth, salamander, auth:pass)
```

A representative full config (same SOCKS inbound, same converted outbound, direct/block outbounds) was
started with `xray run -set-dns=false`; it stayed alive until the 3-second timeout, which confirms the
configuration was accepted by Xray-core 26.11.9. The Kotlin builder's exact structure is covered by
`XrayConfigBuilderTest`.

## Not verified here

The build host has no Android runtime package manager and no adb access, so the following remain
device-side checks (see [TESTING.md](TESTING.md)):

- actual TUN creation and VPN permission flow;
- end-to-end TCP/UDP traffic through hev → libXray;
- notification/FGS behavior on Android 13–16;
- UI process death and `:vpn` survival;
- DNS/WebRTC leak behavior.

The hev-socks5-tunnel prebuilt is compiled against API 29; the manifest is API 21. Validate on an API 21
device or rebuild hev with `APP_PLATFORM=android-21` before claiming verified Android 5 support.


## Subsequent source-audit note (2026-12-03)

The build/test record above applies to the earlier 1.0.1 source snapshot only. A later source audit removed the previously committed sideload signing key and made release signing environment-configurable. The modified source in this archive has not been rebuilt in this environment because Gradle 8.11.1 could not be downloaded. See `AUDIT_FIXES.md` for the changes and validation limitations.


## CI delivery workflow update (2026-12-04)

The source workflow now runs unit tests and APK packaging in independent jobs. This prevents a test failure from skipping APK assembly. The APK job verifies all five expected debug APKs, uploads them as a workflow artifact with a SHA-256 manifest, and publishes individual APK release assets. This is a workflow/source change; it is not evidence that the current revision has already completed a fresh GitHub Actions build.
