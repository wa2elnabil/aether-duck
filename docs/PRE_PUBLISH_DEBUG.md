# Pre-publish debug report (Pass 18b)

Date: 2026-12-04

## Bugs fixed in this pass

1. **Stuck ranking progress after disconnect**
   - `AppViewModel.disconnect()` only cancelled `smartJob` and cleared `_smartProgress`.
   - Background `findJob` / `_findingProgress` could keep the Home hero on “Testing servers…”.
   - **Fix:** cancel `findJob`, clear `_findingProgress`, and call `smartHelper.clearProgress()` on disconnect.

2. **Home connect button ignored ranking-only progress**
   - Cancel path used `smartProgress != null` only.
   - Country ranking (`findingProgress`) left the orb in “connect” mode instead of cancel.
   - **Fix:** treat `smartProgress ?: findingProgress` as busy; tap cancels via `onDisconnect()`.

3. **Subscriptions force unwrap**
   - `subscription.lastError!!` after null/blank guard (safe in practice, still fragile).
   - **Fix:** `subscription.lastError.orEmpty()`.

## Earlier Pass 18 items (still in tree)

- Smart Connect / bulk HTTP tests batched (progress advances; no frozen 0/N).
- Progressive `_testingIds` clearing.
- Home pulsing Connect orb + unified progress text.
- Profiles testing banner.
- Log share secret redaction.

## Static review notes (not changed)

| Area | Notes |
|------|--------|
| VPN pipeline | TUN → hev → Xray → SOCKS probe → CONNECTED order looks correct; CancellationException rethrown in CoreManager. |
| Hysteria2 | TCP probe skipped; ranking uses HTTP/proxy latency. |
| Subscription fetch | 5 MiB streaming cap; HTTP(S) only. |
| AppStore latency updates | `@Synchronized`; full-list rewrite to MMKV (OK for typical list sizes). |
| ProxyTester in UI process | Uses libXray `pingBatch` in the UI process; VPN data plane stays in `:vpn`. Documented architecture comment is slightly outdated but behavior is intentional for offline tests. |
| ProGuard | Keeps libXray, hev, MMKV, service/tile/work, kotlinx.serialization. |
| Manifest | `usesCleartextTraffic=true` (some subscription hosts); VPN FGS specialUse; separate `:vpn` process. |

## Build / test status in this environment

- JDK 17 + Android SDK bootstrap was started; environment instability prevented a completed `:app:testDebugUnitTest` / `assembleDebug` run in the final session.
- **Required before publish:** run on a stable host or rely on GitHub Actions:
  ```bash
  ./scripts/fetch-native-libs.sh
  ./gradlew --no-daemon :app:testDebugUnitTest
  ./gradlew --no-daemon :app:lintDebug
  ./gradlew --no-daemon :app:assembleDebug
  ```
- Confirm the five APKs and `SHA256SUMS.txt` from the workflow artifact.

## Publish checklist

- [ ] Unit tests green
- [ ] Lint acceptable
- [ ] Five debug APKs built and non-empty
- [ ] Device: Smart Connect progress advances and is cancellable from the orb
- [ ] Device: CONNECTED only after SOCKS readiness
- [ ] Device: Hysteria2 node connects
- [ ] Device: Logs share shows redacted credentials
