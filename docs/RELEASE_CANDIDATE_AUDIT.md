# Aether Proxy — Release-candidate audit (Pass 6)

## Scope

Static source review of the Pass 5 archive, with narrowly scoped lifecycle fixes. The VPN service, Xray configuration generation, profile formats, subscription parser, and persisted settings were not redesigned.

## Fixes applied

- When Android reports that the currently selected underlying network is lost, the service now clears that network and calls `setUnderlyingNetworks` through the existing helper. Previously, `currentNetwork` was cleared but the VPN service was not informed, leaving stale underlying-network metadata until a replacement network arrived.
- The periodic health-monitor coroutine is now explicitly cancelled and cleared during a normal disconnect. Its loop already checked connection state, but explicit cancellation avoids leaving a sleeping monitor alive until its next interval.

## Findings and release risks

### Must verify on a real Android device

1. **Kill switch behavior:** test a working connection, abruptly stop the remote server, switch Wi-Fi/mobile data, and confirm no application traffic escapes outside the VPN while kill switch is enabled. Then verify explicit Disconnect releases the TUN.
2. **Network handover:** test Wi-Fi to mobile data and back, including a network loss with no immediate replacement. Confirm reconnection follows the user's `reconnectOnNetworkChange` and `qualityRecheckOnNetworkChange` settings.
3. **Always-on VPN:** test Android's Always-on and “Block connections without VPN” settings across app process death, service restart, reboot, and manual disconnect.
4. **Failover:** test multiple saved candidates where the first candidate is unreachable and where all candidates fail. Confirm the status and active profile always match the node actually running.
5. **Android 13–15 foreground service behavior:** test notification permission denied/granted, background start restrictions, and persistent notification actions.
6. **Per-app routing:** test ALLOW, DISALLOW, and OFF with an uninstalled package in the saved list, and verify IPv4 and IPv6 traffic.

### Security and privacy notes

- `android:usesCleartextTraffic="true"` is currently required by the implementation's support for `http://` subscription URLs and HTTP connectivity probes. This permits cleartext traffic for the app generally, not just subscription downloads. Prefer HTTPS subscriptions; a future hardening change should isolate any unavoidable HTTP exception rather than silently breaking existing HTTP subscriptions.
- `QUERY_ALL_PACKAGES` is used for the installed-app picker in per-app routing. It is a broad Android package-visibility permission and should be justified in the store listing and distribution policy.
- `android:allowBackup="false"` is set, and no signing credentials are committed in the Gradle configuration.
- The VPN service is exported for the Android VPN framework but protected by `BIND_VPN_SERVICE`; verify install-time binding and external binding behavior on target devices.

## Automated verification status

- Source archive extraction: passed.
- Manifest XML parsing: passed.
- Kotlin source structural scan: passed (not a substitute for Kotlin compilation).
- Gradle unit tests and APK build: **not run successfully**. The wrapper could not download Gradle 8.11.1 because DNS resolution for `services.gradle.org` failed with `UnknownHostException`.
- Native `libXray.aar` is not included in the source archive; `scripts/fetch-native-libs.sh` must complete before the app can be built.

## Release decision

**Not yet release-ready.** The source has received a static audit and two narrow lifecycle fixes, but VPN safety claims require device-level testing and the project still needs a successful Gradle test run and APK build with the pinned native dependency.
