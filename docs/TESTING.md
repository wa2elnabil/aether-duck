# Testing and verification

## Local automated checks

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
```

The unit suite is intentionally JVM-only: parsers, Base64, subscription metadata and config assembly do
not depend on Android classes. `app/build/reports/tests/testDebugUnitTest/index.html` contains the report.

Current coverage:

| Area | Cases |
|---|---|
| Shadowsocks | SIP002, legacy Base64, URL-safe userinfo, obfs plugin parsing |
| Trojan | TLS/WS, percent-encoded password, allowInsecure |
| VLESS | REALITY, SNI/fingerprint/public key/short ID/flow, IPv6 authority |
| Hysteria2 | auth / empty auth, salamander, insecure, up/down bandwidth, default port |
| Subscriptions | plain text, Base64, comments, unsupported schemes, dedupe, stable IDs |
| Base64 | standard/URL-safe, missing padding, whitespace, malformed |
| Xray config | SOCKS inbound, auxiliary outbounds, reserved tag collision |

The generated configuration shape was also validated against the bundled Xray-core binary:

```bash
# Linux x86_64/arm64 libXray release contains ./xray
./xray run -set-dns=false -config generated.json
# a valid config keeps running; invalid JSON/outbound exits immediately
```

## On-device integration checklist

These require a real device/emulator and a working server. They are not runnable in a headless build
container.

### 0. Pipeline diagnostics

Before/while testing, run:

```bash
adb logcat -c
adb logcat -s AetherPipeline
```

A successful connect must show, in order:

```text
prepared core=Xray protocol=<Proto> socks=127.0.0.1:<port> ...
TUN created fd=<fd> mtu=1500 ...
tun2socks JNI start fd=<fd> socks=127.0.0.1:<port> mtu=1500 ...
core config test type=Xray ...
core start type=Xray socks=127.0.0.1:<port>
SOCKS listener ready 127.0.0.1:<port>
pipeline connected protocol=<Proto> socks=127.0.0.1:<port>
```

A failed probe must instead publish `Core failed to start: SOCKS 127.0.0.1:<port> did not open within
3000 ms`; the UI must not show `Connected`. Disconnect must log `stop core` before `stop tun2socks`.

### 1. Install and connect

```bash
adb install -r app/build/outputs/apk/debug/app-universal-debug.apk
adb shell am start -n com.aetherproxy.app.debug/com.aetherproxy.app.MainActivity
```

- Add a subscription or paste a VLESS/Trojan/SS/Hysteria2 link.
- Select it, tap **Connect**, grant the VPN prompt.
- Verify the notification shows the profile and changing upload/download speeds.

### 2. Traffic actually exits through the tunnel

From a browser in the emulator/device open `https://ifconfig.me` (or `curl ifconfig.me` in a terminal
app). The returned address must be the remote proxy's address, not the carrier/Wi-Fi address.

Repeat with `https://ipinfo.io` and a DNS leak test. DNS queries should resolve through the configured
resolver inside the tunnel, not the local network.

### 3. UDP and Hysteria2

- Use a Hysteria2 profile with a QUIC-capable server. Since Hysteria2 is carried by Xray's `hysteria`
  outbound through the same SOCKS5 inbound, both TCP and UDP must work.
- Test a UDP-dependent app (QUIC browser traffic or a DNS query directly to `1.1.1.1`).

### 4. UI death must not kill the tunnel

```bash
adb shell am kill com.aetherproxy.app.debug      # kills the cached UI process, not the FGS
adb shell dumpsys activity processes | grep aether
```

The `:vpn` process and the foreground service must remain. Reopen the app; the home screen must restore
the connected state through `IVpnService.getStatus()`.

### 5. Clean resource release

```bash
adb shell am force-stop com.aetherproxy.app.debug  # last resort
adb shell ps -A | grep aether
adb shell dumpsys activity services com.aetherproxy.app.debug | grep -i vpn
```

After **Disconnect**, the service must be gone, the TUN must be released, and `ps` should not show a
lingering `:vpn` process. If it does, capture `adb logcat` around `TProxyStopService` / `stopXray`.

### 6. Leak checks

- DNS: `dnsleaktest.com` extended test while connected.
- WebRTC: `browserleaks.com/webrtc` — no local/public address outside the proxy.
- IPv6: connect with IPv6 capture enabled and verify IPv6 traffic uses the tunnel; with it disabled, verify
  IPv6 is blackholed rather than leaking.
- Kill-switch: with the proxy stopped, the TUN must be closed; Android restores normal routing.

### 7. Latency tests

- Open **Profiles**. Each row shows a **TCP** chip and an **HTTP** chip.
- Tap a row's overflow → **Test latency**. TCP should complete in ≤3 s or show `TCP timeout`; HTTP runs
  through the profile's own protocol and shows a value or `HTTP timeout`.
- Use the **Speed** icon in a subscription header to test that subscription, or the top-bar icon to test
  all. TCP concurrency is capped at 8; HTTP runs in libXray batches of 5.
- Colors: green `<200 ms`, yellow `200–800 ms`, red `>800 ms` or timeout. After the bulk test the
  subscription is sorted by HTTP/TCP latency.
- Leave the Profiles screen while testing; the test jobs must cancel and no results should appear later.
- Confirm test traffic bypasses the tunnel: the Aether UID is excluded by the VPN builder. A test while
  connected should still measure the server directly, not `10.255.0.2`.

### 8. Per-app routing

- Set **Only selected** with one browser app, connect, and verify only that app uses the remote IP.
- Set **All except** with the browser and verify it keeps the local IP while another app is proxied.
- Confirm Aether itself is never shown as proxied (it is excluded automatically).

## Manual protocol matrix

| Protocol | Link requirements | Expected |
|---|---|---|
| VLESS + TLS | UUID, SNI, optional WS/gRPC/XHTTP | Connects; `ifconfig.me` returns server IP |
| VLESS + REALITY | UUID, valid `pbk`, `sid`, `fp`, `sni` | Connects; TLS handshake completes |
| Trojan | password, TLS/SNI | Connects |
| Shadowsocks | method/password, host/port | Connects (SIP003 plugins unsupported) |
| Hysteria2 | auth, TLS SNI, optional salamander | Connects over QUIC/SOCKS UDP |

If a profile fails, the error shown in the app comes from libXray/Xray-core. A Hysteria2 link containing
`insecure=1` or `pinSHA256` is intentionally rejected by the current core.


## Profile test semantics (updated)

- **DNS** resolution time and **TCP** socket-connect time are measured separately. TCP is a direct socket-connect check; it does not validate proxy authentication, TLS/REALITY, or routing. Hysteria2 is not applicable because it uses QUIC/UDP.
- **Proxy latency** is measured by a real HTTPS request through the profile's Xray outbound. This is the primary usability metric.
- TCP and proxy test timestamps are stored independently. Running one test no longer makes the other test appear to have timed out.
- A profile is only eligible for automatic cleanup after two failed proxy-test rounds separated by at least 30 minutes. The active profile is protected.
- Subscription refreshes that return an empty list, or less than half the previous node count when at least six existed, are rejected and preserve the previous list.
- Provider-advertised update intervals are honored per subscription; the global setting remains the master enable/disable and fallback interval.
