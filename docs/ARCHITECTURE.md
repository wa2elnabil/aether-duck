# Architecture

## Process model

| Process | Responsibility | Persistence |
|---|---|---|
| UI (`com.aetherproxy.app`) | Compose UI, ViewModel, repositories, subscription HTTP, MMKV | MMKV |
| `:vpn` (`com.aetherproxy.app:vpn`) | `VpnService`, foreground notification, hev JNI, libXray | none directly |

The UI binds to `ProxyVpnService` through `IVpnService` (AIDL) for state and traffic snapshots. Commands
are delivered with explicit `startService` / `startForegroundService` intents, so a UI process death does
not tear down the tunnel. `VpnController` re-registers its AIDL callback after process recreation and
immediately reads the current `VpnStatus`.

The service is declared with `android:process=":vpn"`, `android:stopWithTask="false"` and
`foregroundServiceType="specialUse"`. `AetherApp` deliberately does **not** build the UI `AppContainer` in
the `:vpn` process; that prevents the service from binding to itself.

## Connect sequence

```text
UI: VpnService.prepare() (if needed)
UI: startForegroundService(ACTION_CONNECT, profile JSON, settings JSON)
:vpn: onStartCommand() -> startForeground("Connecting…")
:vpn: connect()
  1. disconnect any previous session
  2. CoreManager picks an ephemeral loopback TCP port
  3. libXray.invoke("convertShareLinksToXrayJson", rawLink)
  4. XrayConfigBuilder wraps outbound + SOCKS inbound
  5. XrayConfigValidator checks required JSON shape and port
  6. LibXray.registerDialerController(protect)
  7. Builder.establish() -> ParcelFileDescriptor
  8. Tun2Socks.start(pfd.fd, socksPort, settings)   // bridge first
  9. libXray.invoke("testXray", config)             // core validation
 10. libXray.invoke("runXray", config)              // managed core
 11. poll 127.0.0.1:<socksPort> every 200 ms for 3 s
 12. only then state CONNECTED + 1 Hz stats loop
```

The PFD is stored in the service and closed only after the bridge has stopped. `detachFd()` is never
called, so the JVM remains the owner of the descriptor.

## Disconnect sequence

```text
state DISCONNECTING
  LibXray.stop()            // stopXray first
  Tun2Socks.stop()          // hev_socks5_tunnel_quit + join
  LibXray.resetDNS()
  pfd.close()
state DISCONNECTED
stopForeground(remove) / stopSelf()
```

On failure, the same reverse cleanup runs and the state becomes `ERROR` with the core message
(`Core failed to start: …` / `Core config failed: …`). The foreground notification is left in place so the
user can disconnect or retry.

Every stage logs under `AetherPipeline`: raw TUN fd, MTU, IPv4/IPv6, SOCKS port, protocol/core type,
tun2socks start, Xray config test/start, SOCKS readiness, protect(fd) results (first 20) and shutdown.
Use `adb logcat -s AetherPipeline`.

## Core configuration

`XrayConfigBuilder` creates:

- one `socks` inbound on `127.0.0.1:<port>`, `udp: true`, HTTP/TLS/QUIC sniffing;
- the converted protocol outbound (VLESS/REALITY, Trojan, Shadowsocks or Hysteria2);
- `direct` and `block` auxiliary outbounds;
- a `dns` section using the user's resolver.

The protocol outbound is produced by libXray itself, which keeps REALITY, XHTTP, Hysteria2 and evolving
options synchronized with the embedded Xray-core. No hand-written protocol JSON is used.

## TUN ↔ tun2socks invariants

- IPv4: `10.255.0.2/32`, route `0.0.0.0/0`.
- IPv6: `fc00::2/128`, route `::/0` always captured.
- MTU: `1500` in both `VpnService.Builder` and the generated hev YAML.
- hev SOCKS target: `127.0.0.1:<ephemeral>`, UDP relay mode `udp`.
- IPv6 setting off: the IPv6 route remains so IPv6 cannot leak, but hev is configured without an IPv6
  address, which drops those packets.

## Routing-loop prevention

Two independent mechanisms are used:

1. The app's UID is excluded from the tunnel:
   - `OFF` / `DISALLOW`: `addDisallowedApplication(packageName)`;
   - `ALLOW`: the app is simply not in the allow-list.
2. libXray receives a `DialerController` whose `protectFd(long)` calls `VpnService.protect(int)`. This is
   the correct fix when the core is in the same UID but not excluded, and is harmless when it is.

## State and errors

`VpnStatus` is serialized to JSON for AIDL. `RemoteCallbackList` avoids binder leaks when the UI dies.
`publishStatus` always updates the notification on state transitions; speed updates are suppressed when
the user disables live notification stats.

## Persistence

`AppStore` owns three MMKV documents: subscriptions, profiles and settings, plus the selected profile ID.
Profile IDs are `SHA-256(subscriptionId + "\n" + rawLink)` truncated to 96 bits, so refreshing a
subscription preserves selection, latency and ordering for unchanged nodes.

## Native libraries

- `libXray.aar` embeds Xray-core + a Go runtime as `libgojni.so`. It is fetched into
  `app/libs/libXray.aar` by `scripts/fetch-native-libs.sh` and is intentionally not committed.
- `libhev-socks5-tunnel.so` is the C tun2socks implementation. Its JNI entrypoints are registered on
  `hev.htproxy.TProxyService`, reproduced in `app/src/main/java/hev/htproxy/TProxyService.java`.
  The four ABI binaries are fetched by the same script and are intentionally not committed.
- The 64-bit variants are 16 KB page aligned (verified with `readelf -l`; `LOAD` alignment `0x4000`).
- Release binaries are attached to GitHub Releases; the source repository stays free of large,
  redistributed build artifacts.

## Latency testing

`Profiles` exposes two measurements per profile:

- **TCP** — direct `Socket.connect(host, port, 3000)` from the UI process.
- **HTTP** — libXray `pingBatch` sends an HTTP HEAD to `https://www.gstatic.com/generate_204`
  through the profile's real outbound and reports the RTT. Batches are limited to five by libXray.

TCP tests are bounded to eight concurrent sockets. Results are persisted in MMKV, shown as green
(<200 ms), yellow (200–800 ms) or red (>800 ms / timeout), and the subscription can be sorted by
latency. The temporary Xray instance used by `pingBatch` runs in the UI process, not `:vpn`; the app's
own UID is excluded from the VPN, so test sockets never enter the tunnel. Leaving Profiles cancels the
running test coroutines.
