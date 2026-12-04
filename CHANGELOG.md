
## Pass 18b — pre-publish debug pass

- **Disconnect** now cancels in-flight Smart Connect *and* background ranking (`findJob`), and clears both progress streams so the Home hero cannot stay stuck on “Testing…”.
- **Home connect button** treats `findingProgress` the same as Smart Connect progress: tap cancels testing instead of starting a second connect.
- **Subscriptions** error text no longer force-unwraps `lastError` (uses `orEmpty()` after a null/blank guard).

## Pass 18 — Premium UI polish + Smart Connect progress

### UI
- **Home connection hero** surfaces both Smart Connect and finding progress in the main status text, with a pulsing Connect orb while servers are measured or the tunnel is establishing.
- **Profiles** shows a live testing banner (`Testing N servers…` + Cancel) while bulk tests run; indicators clear progressively as batches finish.
- **Logs export** redacts share links, UUIDs, passwords, tokens, and basic-auth credentials before sharing.
- Preserved Material 3 premium system: Light / Dark / AMOLED / System, dashboard-first Home, shared cards, and semantic status colors.

### Testing pipeline
- **Smart Connect progress** no longer stays at `0/N` for the entire run. Proxy latency tests now run in batches of 5 (matching libXray `pingBatch` limit) and the progress string advances after each batch.
- **Bulk Test Servers** clears per-profile testing indicators as TCP finishes (when HTTP is not requested) and as each HTTP batch completes, so the UI is not frozen until the whole set is done.
- TCP connectivity remains independent of proxy latency; Hysteria2 continues to skip meaningless TCP probes.

## UI refresh — Premium dashboard

- Refined the dark palette around deeper navy surfaces, indigo primary actions, and clearer surface separation.
- Updated shared cards and traffic tiles with consistent 18 dp corners, subtle outlines, and calmer elevation.
- Rebuilt the Home connection area as a centered dashboard hero with a larger connection control, explicit state messaging, and a clear connection-duration label.
- Increased screen gutters and vertical rhythm for a less crowded layout while preserving existing navigation and callbacks.
- Masked the LAN SOCKS password in the Settings summary so the secret is not displayed in plain text.
- Retained the existing System, Dark, Light, and AMOLED theme modes.

## Unreleased (review fixes)

- **Smart connect** waits for the result of the node it just started (it used to read the previous state and race through every candidate, ending on the slowest one); it now tries at most 8 reachable nodes.
- A node chosen on **Profiles** is now what Home connects to (with "Use the fastest instead"); background auto-select no longer overrides it.
- **DNS:** Xray has no DNS-over-TLS, so DoT is removed (old settings become DoH). DoH now actually applies to app queries (port-53 traffic is handed to the core's DNS module); the TUN DNS address is derived from the configured server.
- **Kill switch** now really blocks traffic: the TUN stays up with no reader when the core fails or is being replaced, instead of closing and leaking.
- **LAN share** requires a password (user `aether`) and cannot reach the phone's own LAN.
- Notification **Recheck/Connect** button now works; health monitor needs 3 failed probes before failing over; failover candidates follow the node you picked.
- **Diagnose** reports the exit IP measured through the tunnel (it used to show the direct IP while connected, and the report dropped it), checks TLS with the node's SNI, and runs a real protocol test when disconnected.
- Node de-duplication no longer merges nodes that differ in SNI, host, path, flow or REALITY id.
- Intent mode chips now apply their tuning.

## Unreleased

- **Home** only selects a country; the app tests that country’s nodes and picks the fastest. Specific nodes are chosen on the Profiles tab.
- Country filter lists stay **alphabetical** (selected/connected country is never pinned to the top).
- **DNS modes:** Plain, DNS-over-HTTPS (DoH) and DNS-over-TLS (DoT), configurable in Settings.
- **Diagnose** screen (Settings → Diagnose): one-tap network, DNS, server, TLS, proxy, exit IP and leak-signal report with share.
- **AppViewModel** split: smart connect, country detection and post-update helpers under `ui/vm/`.
- Unit tests restored/extended (`ProfileFilter`, `Countries`, DNS config) and run in CI before the APK build.

## 1.1.0

- Per-architecture APKs (arm64-v8a, armeabi-v7a, x86, x86_64) plus a universal one; arm64 is about a quarter of the old size.
- Release builds are minified and resource-shrunk; every build is signed with the same key so updates install over each other.
- Certificate pinning (with a "Fetch from server" button) replaces the removed "allow insecure" option.

# Changelog

## 1.0.1 — connection pipeline and latency testing

### Connection pipeline

- **Correct startup order:** the service now builds/validates the Xray config, creates the TUN
  (`ParcelFileDescriptor`), starts hev-socks5-tunnel with the raw TUN fd and the allocated loopback
  SOCKS port, then starts Xray. The UI is set to `CONNECTED` only after the SOCKS listener answers.
- **Correct shutdown order:** stop Xray first, then tun2socks, then close the TUN fd. The PFD is never
  detached.
- **Hard readiness check:** poll `127.0.0.1:<socks_port>` with a TCP connect every 200 ms for 3 s.
  Failure returns a visible `Core failed to start: …` state instead of a false `CONNECTED`.
- **Config validation:** `XrayConfigValidator` checks the generated JSON structure (one loopback SOCKS
  inbound, expected port, supported proxy outbound, direct/blackhole outbounds, unique tags, DNS
  servers). Immediately before starting, libXray's real `testXray` constructor validates the config.
- **Socket protect:** libXray's dialer/listener controller is registered before Xray starts, and every
  `protect(fd)` result is logged. The app is also excluded from the VPN, so core sockets cannot loop.
- **Diagnostics:** `adb logcat -s AetherPipeline` shows the raw TUN fd, MTU, IPv4/IPv6, local SOCKS
  port, protocol/core type, tun2socks start, Xray config test/start, SOCKS readiness, protect results
  and shutdown order.
- **Bounded core test:** config construction is validated before installing a bad tunnel; a failed
  bridge or core tears down in reverse order and publishes an error.

### Latency testing UI

- **TCP test:** direct 3 s `Socket.connect()` to each profile's host/port.
- **HTTP test:** protocol-level HTTP HEAD via libXray `pingBatch` to
  `https://www.gstatic.com/generate_204`, giving a real end-to-end RTT through VLESS/Trojan/SS/Hysteria2.
- **Bulk testing:** per-subscription test button plus test-all, with TCP concurrency capped at 8;
  libXray HTTP batches are capped at 5 and run sequentially.
- **In-place results:** TCP and HTTP values update as they arrive and are persisted in MMKV.
- **Color thresholds:** green `<200 ms`, yellow `200–800 ms`, red `>800 ms` or timeout. Untested
  profiles show a neutral dash.
- **Sorting:** after a bulk test the subscription is reordered by HTTP latency, then TCP latency.
- **Cancellation:** leaving Profiles cancels all test coroutines; starting another subscription test
  cancels the previous one.
- **No tunnel test traffic:** the UI app's UID is excluded from the VPN in every routing mode, so test
  sockets go direct; the HTTP tester uses a temporary Xray instance in the UI process, separate from
  the `:vpn` core.

## 1.0.0 — initial import

Initial Android client with Compose UI, subscription parser, MMKV persistence, per-app routing,
hev-socks5-tunnel, libXray and VLESS/Trojan/Shadowsocks/Hysteria2 support.

## Profile testing and subscription safety

- Split DNS resolution, TCP connect, and end-to-end proxy latency into distinct measurements.
- Store TCP and proxy test timestamps independently so a one-metric test cannot make the other metric look like a timeout.
- Label the end-to-end HTTP probe as proxy latency in the Profiles UI; Hysteria2 is explicitly marked as not applicable for TCP screening.
- Added a cancel control to the bulk profile test action.
- Preserve test history across subscription refreshes for stable profile IDs.
- Automatic unavailable-node cleanup now requires two proxy failures at least 30 minutes apart, skips cleanup when all nodes fail, and protects the active profile (including background updates).
- Subscription cards show tested/working node counts and hide token-bearing URL paths; the copy action still copies the original URL.
- Reject empty or suspiciously truncated subscription responses (less than half the previous node count when at least six nodes existed), preserving the old profile list and surfacing an error.
- Show added/removed/retained node counts after refresh.
- Honor provider-advertised update intervals per subscription, with the global update setting remaining the master enable/disable and fallback interval.

## Unreleased — subscription review workflow

- Added a non-destructive subscription refresh preview with added/removed/retained counts.
- Added stale-preview protection and visible subscription refresh errors.
- Replaced silent multi-subscription refresh with an explicit review-first flow.

## UI Redesign Pass 5

- Added app-routing list filters for all, selected, and unselected installed apps.
- Clarified installed selections and surfaced selected package names that are no longer installed.
- Preserved the existing routing mode and package-selection persistence behavior.
- Changed live log auto-follow so new entries do not pull the reader away from older log lines when they have scrolled upward.
- Kept VPN service, tunnel configuration, protocol parsing, and persistence schemas unchanged.

## UI Redesign Pass 13 — finalized visual system

- Finalized the four theme modes: AMOLED black, deep navy Dark, clean Light, and automatic System.
- Rebuilt the Material 3 color palettes with coordinated primary/secondary/tertiary roles, readable surface hierarchy, and semantic connection/error colors.
- Completed the typography scale and shared shape tokens so headings, body copy, labels, dialogs, and cards use one consistent visual language.
- Refined shared screen headers, section cards, and bottom navigation elevation.
- Updated the Appearance section with live theme description and color preview; theme changes still persist through the existing settings model.
- Standardized the App Routing header and improved log-line separation and readability.
- Preserved VPN behavior, Xray configuration, profile/subscription data, settings persistence, and navigation routes.


## Build pipeline Pass 15

- Separated JVM unit tests from APK packaging so test failures no longer prevent debug APK generation.
- Added an Actions artifact containing all five ABI-specific/universal APKs and a SHA-256 manifest.
- Retained individual GitHub Release APK assets and added exact filename/non-empty-file checks before publishing.
- Updated build documentation to match the actual debug-only verification script and new artifact delivery paths.
