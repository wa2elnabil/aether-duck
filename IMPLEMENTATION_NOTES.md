# Aether Proxy — profile testing and subscription safety update

## Implemented

### Testing semantics
- DNS lookup time is measured separately from TCP socket-connect time.
- The proxy-latency test remains a real HTTPS request through the configured Xray outbound and is the primary usability metric.
- TCP and proxy measurements have independent timestamps. Running only one test no longer marks the other as timed out.
- Hysteria2 is excluded from TCP screening because it uses QUIC/UDP.
- Bulk profile testing can be cancelled from the Profiles header.
- Test history is retained when a subscription refresh returns the same stable profile IDs.

### Cleanup safeguards
- Automatic cleanup requires at least two failed proxy-test rounds, separated by at least 30 minutes.
- A successful proxy test resets the failure streak.
- Cleanup is skipped if no profile in the subscription is reachable.
- The active profile is protected in foreground and background update flows.

### Subscription safety and presentation
- Empty subscription responses are rejected.
- If a subscription previously had at least six nodes, a response with fewer than half that count is rejected and the previous profiles are retained.
- Refresh results report added, removed, and retained profile counts.
- Subscription cards show how many nodes have been tested and how many are currently working.
- Token-bearing URL paths are hidden in the card; the copy action still copies the full original URL.
- Provider-advertised update intervals are used per subscription. The global auto-update setting still controls whether automatic updates are enabled and is the fallback interval.

## Validation status

- ZIP integrity checked after packaging.
- Kotlin parser scan found no syntax diagnostics in the source tree.
- Gradle unit tests and APK compilation were **not run successfully** in this environment: the Gradle wrapper could not download Gradle 8.11.1 because `services.gradle.org` DNS/network access was unavailable. This is not a passing build claim.
- Run `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug` in an environment with Gradle distribution access and the Android SDK configured.

# UI redesign pass 3 — Profiles and diagnostics

## Implemented
- Added a persistent search field to Profiles. It matches profile name, server hostname/IP, endpoint, and protocol, and combines with the existing country/protocol filters.
- Empty-state recovery now clears both the text query and structured filters.
- Added a diagnostic summary card that distinguishes in-progress, failed, warning, and completed-success states.
- The summary gives targeted next checks for common failure classes (network, system DNS, server TCP reachability, TLS, proxy path, and exit-IP probe).
- The DNS guidance explicitly avoids treating the configured DNS path as proof of a leak.

## Validation
- ZIP integrity checked after packaging.
- Gradle unit tests attempted but could not start: wrapper download failed with `UnknownHostException: services.gradle.org` while fetching Gradle 8.11.1.
- APK compilation therefore remains unverified.

## UI redesign pass 4

- Logs screen now supports free-text search across the currently selected log source, in addition to source and severity filters.
- Added visible error and warning counts for the filtered result set.
- Improved app-log severity heuristics so common retry, timeout, fallback, and degraded-state messages are surfaced as warnings rather than ordinary info.
- Kept the existing log source, sharing, clearing, and Xray log-level controls intact.
- No VPN service, tunnel lifecycle, proxy protocol, subscription parsing, or persistence behavior was changed in this pass.

Verification: ZIP integrity and source-level checks only. Full Gradle tests/APK build remain blocked because pinned native artifacts cannot be downloaded in this environment (DNS resolution for github.com fails).
