# Aether Proxy — UI Redesign Pass 5

## Scope

This pass focuses on usability details in per-app routing and live logs. It intentionally avoids VPN engine, tunnel lifecycle, Xray configuration, subscription parsing, and persistence changes.

## Per-app routing

- Added `All`, `Selected`, and `Not selected` filters.
- Search combines with the selected-state filter.
- The summary distinguishes installed selected apps from selected package names that are no longer installed.
- The existing routing mode remains authoritative: `OFF`, `ALLOW`, and `DISALLOW` behavior is unchanged.

## Logs

- Live log polling still refreshes once per second.
- Auto-follow now occurs only when the reader was already near the bottom before the refresh.
- Scrolling upward to inspect earlier entries no longer causes the list to jump to the newest entry on every poll.

## Verification

- Source archive was unpacked and the modified files inspected.
- Gradle unit tests could not start: the wrapper attempted to fetch Gradle 8.11.1 and failed with `java.net.UnknownHostException: services.gradle.org`.
- No APK build or runtime test is claimed.
