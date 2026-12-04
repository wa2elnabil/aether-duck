# Aether Proxy source audit fixes

This source snapshot includes targeted fixes for defects identified during static review.

## Changes made

1. **Signing material removed**: deleted the committed `signing/aether-sideload.p12` and removed hardcoded signing credentials. Debug builds use Android's standard debug signing. Release builds are signed only when `AETHER_KEYSTORE_PATH`, `AETHER_KEYSTORE_PASSWORD`, `AETHER_KEY_ALIAS`, and `AETHER_KEY_PASSWORD` are supplied.
2. **Subscription response size enforcement**: the 5 MiB cap is now enforced during streaming, including responses with unknown/chunked content length.
3. **Profile identity**: fingerprints now include Hysteria2 obfuscation credentials, bandwidth limits, TLS/transport settings, plugin and user overrides. A SHA-256 digest of length-prefixed fields avoids delimiter collisions.
4. **Duplicate cleanup**: duplicate detection now uses the same complete identity function as subscription deduplication, avoiding deletion of distinct configurations.
5. **Hysteria2 testing**: TCP probing is no longer treated as a valid test for Hysteria2. Smart Connect and post-update health checks use protocol-level HTTP proxy tests across candidates; automatic removal of dead profiles is based on proxy-level HTTP results.
6. **Failover state**: after a successful connection, including failover, the service updates and persists the active profile/settings.
7. **Coroutine cancellation**: core preparation/startup now clean up and rethrow `CancellationException` rather than converting cancellation into an ordinary startup failure.
8. **Native DNS error visibility**: failures from native DNS initialization are logged and surfaced instead of silently ignored.
9. **Hysteria2 UI latency state**: a missing TCP result is no longer displayed as a TCP timeout for Hysteria2.

## Important signing note

The repository's previous private signing key was included in the source archive with its password. Treat that key as compromised. This version intentionally does not include it. A new release signing key must be created and kept outside source control. APKs signed with a new key generally cannot update installations signed with the old key; those installations may need an uninstall/reinstall unless the original signing identity is deliberately retained in a secure release process.

## Validation status

The Gradle wrapper requests Gradle 8.11.1, but this environment could not reach `services.gradle.org` (`UnknownHostException`). Therefore unit tests and Android compilation could not be run here. These changes have not been runtime-validated on a device. Review and run the Gradle test/build tasks in an environment with the required Gradle distribution, Android SDK, and bundled native dependencies before publishing.

## Scope limitation

This is a targeted correction pass for the issues identified in the initial review, not a proof that every possible defect in the application has been eliminated. VPN packet routing, IPv6 leak behavior, native Xray/tun2socks lifecycle, DNS behavior under network changes, and failover under real network transitions still require device-level tests.
