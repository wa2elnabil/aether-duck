# Native AARs are fetched, not vendored

`libXray.aar` is intentionally not committed. It is a large Gomobile build
artifact that embeds Xray-core and a Go runtime.

From the repository root:

```bash
./scripts/fetch-native-libs.sh
```

This downloads the pinned official libXray v26.11.9 artifact and verifies its
SHA-256. Use `./scripts/fetch-native-libs.sh --from-source` to build libXray
from the upstream source instead.

The release APK on GitHub Releases contains the compiled AAR; the source
repository does not.
