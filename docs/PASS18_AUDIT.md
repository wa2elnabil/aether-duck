# Pass 18 technical audit (2026-12-04)

## Scope

Static review of the Pass-17 source archive against the project objectives, with targeted implementation of the highest-impact remaining defect: server-testing progress remaining at zero.

## Findings and actions

### 1. Smart Connect / Home testing progress (fixed)

**Symptom:** Progress text on Home stayed at `Testing servers… 0/N` for the full duration of a Smart Connect or “Connect to Fastest” run.

**Root cause:** `SmartConnectHelper.findBest` called `profileRepository.testHttp(stale)` as a single blocking call over the entire stale set. Progress was only updated in a post-loop that ran after every profile had already been measured.

**Fix:** Test in `chunked(5)` batches (libXray `pingBatch` hard limit). Update the progress `StateFlow` and persist each profile’s proxy latency immediately after each batch. Cancellation still propagates correctly.

### 2. Bulk “Test Servers” progress (improved)

**Symptom:** All profile cards showed a testing spinner until the entire TCP + HTTP suite finished.

**Fix:**  
- When only TCP is requested, clear each profile’s id from `_testingIds` as soon as its TCP measurement finishes.  
- When HTTP is requested, process profiles in batches of 5 and remove the finished batch from `_testingIds` after each batch.

### 3. Other areas reviewed (no code change in this pass)

| Area | Status |
|------|--------|
| VPN lifecycle (TUN → hev → Xray → SOCKS probe → CONNECTED) | Order and readiness checks look correct; “never CONNECTED before tunnel operational” is enforced. |
| Hysteria2 | TCP probe correctly skipped; ranking and Smart Connect use HTTP/proxy latency. |
| Profile identity / dedup | Fingerprint includes Hysteria2, transport, SNI, etc. (from prior pass). |
| Certificate pinning | No “allow insecure” path; pinning supported. |
| Kill switch / network change | Prior fixes present; not re-validated on device. |
| GitHub Actions | Produces the five named debug APKs, SHA256SUMS, artifact ZIP and individual Release assets. |
| Unit tests | Existing suites for parsers, fingerprints, config builder/validator, filters. |

### 4. Environment limitations

This environment has JDK 21 but no Android SDK / Gradle distribution cache that can complete a full `:app:assembleDebug`. Therefore:

- Unit tests and lint were **not** re-executed here.
- No APK was produced or signed in this pass.
- No device screenshots could be captured.

Source changes cover the testing pipeline and targeted premium UI polish. They are expected to be validated by the existing GitHub Actions workflow on push to `main`.

## Premium UI polish (same pass)

- Home hero: unified progress text (`smartProgress` / `findingProgress`), pulsing Connect orb during test/connect.
- Profiles: sticky testing banner with live count + Cancel while bulk tests run.
- Logs: secret redaction on share/export (share links, UUIDs, password/auth/token fields, basic auth).
- Theme system, navigation, Settings, Diagnostics, Per-app routing, and Subscriptions section left structurally intact; visual system already Material 3 premium.

## Files touched

- `app/src/main/java/com/aetherproxy/app/ui/vm/SmartConnectHelper.kt`
- `app/src/main/java/com/aetherproxy/app/ui/AppViewModel.kt`
- `app/src/main/java/com/aetherproxy/app/ui/home/HomeScreen.kt`
- `app/src/main/java/com/aetherproxy/app/ui/profiles/ProfilesScreen.kt`
- `app/src/main/java/com/aetherproxy/app/ui/logs/LogScreen.kt`
- `CHANGELOG.md`
- `docs/PASS18_AUDIT.md` (this file)

## Recommended next steps (device / CI)

1. Push to `main` (or run workflow_dispatch) and confirm the five APKs + SHA256SUMS appear.
2. On a physical device (preferably arm64-v8a):  
   - Trigger “Connect to Fastest” / Smart Connect with ≥ 10 servers and confirm progress advances in the hero.  
   - Run bulk Test Servers and confirm the Profiles banner + progressive spinner clear.  
   - Verify CONNECTED is never shown before SOCKS readiness.  
   - Exercise Hysteria2 nodes (UDP/QUIC).  
3. Capture real screenshots for Home (idle / testing / connected), Profiles, Subscriptions, Settings, Diagnostics under Light / Dark / AMOLED.
