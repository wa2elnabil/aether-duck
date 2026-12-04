# Aether Proxy UI redesign — final visual system

The visual direction is **Premium / Balanced / Dashboard-first**, applied consistently across Home, Profiles, Subscriptions, Settings, App Routing, Diagnostics, and Logs. This is a UI-only pass; it does not change the VPN data plane or persistence model.

## Final theme modes

- **AMOLED** — true-black background, near-black elevated surfaces, indigo primary actions, cyan secondary accents. Intended for OLED power savings and a high-contrast dark appearance.
- **Dark** — deep navy background and layered slate surfaces. This is the standard dark theme and is visually distinct from AMOLED.
- **Light** — cool off-white background, white cards, dark text, and coordinated indigo/cyan accents.
- **System** — follows Android's current light/dark appearance and uses the corresponding Aether palette.

The Appearance setting describes the active mode and displays a small palette preview. Selection continues to be persisted through `VpnSettings.themeMode`; no new preference key or migration is required.

## Shared design system

- A complete Material 3 typography scale, with compact but readable body and label styles.
- Shared rounded shape tokens and a restrained card treatment with low tonal elevation and subtle outlines.
- Consistent screen title/subtitle hierarchy and background treatment.
- Semantic green, amber, and red status colors for connection, latency, and diagnostic states.
- Status and navigation bar icon contrast follows the selected light/dark theme.
- Bottom navigation uses the same surface system and a restrained elevation.

## Screen coverage

- **Home:** dashboard-first connection hero, actual connection state/duration, traffic and connection summaries, Smart Connect, and subscription management.
- **Profiles:** existing grouped profile cards, protocol/status indicators, testing controls, filters, sorting, and profile actions retained.
- **Subscriptions:** consistent cards, refresh/test counts, masked URL display, edit/delete actions, and review-before-apply update preview retained.
- **Settings:** grouped VPN, routing, appearance, automation, backup, and diagnostics controls; theme picker finalized.
- **App Routing:** shared screen header, mode explanation, selected/unselected filters, search, and app rows retained.
- **Diagnostics:** consistent report/check cards and state colors retained.
- **Logs:** live filtering/search retained, with visually separated monospace log rows.

## Explicitly preserved

VPN service lifecycle, TUN/tun2socks/Xray startup and shutdown, protocol parsing, DNS and routing behavior, profile selection, latency tests, subscription fetch/preview/apply logic, cleanup safeguards, settings persistence, and backup behavior are unchanged by this visual pass.

## Verification

- Shell scripts: syntax-checked.
- ZIP integrity: checked after packaging.
- Full Android Gradle compilation: **not verified in this environment**. The Gradle wrapper attempted to download Gradle 8.11.1 but `services.gradle.org` was unreachable (`UnknownHostException`). The archive also intentionally excludes the native `libXray.aar` and hev-socks5-tunnel `.so` files; CI's existing native-fetch step supplies them before building.
