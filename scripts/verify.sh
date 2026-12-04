#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

ABIS=(arm64-v8a armeabi-v7a x86 x86_64)
NATIVE_MISSING=0
[[ -s app/libs/libXray.aar ]] || NATIVE_MISSING=1
for abi in "${ABIS[@]}"; do
    [[ -s "app/src/main/jniLibs/$abi/libhev-socks5-tunnel.so" ]] || NATIVE_MISSING=1
done

if [[ "$NATIVE_MISSING" -eq 1 ]]; then
    echo "One or more pinned native dependencies are missing; fetching and checksum-verifying them..."
    bash scripts/fetch-native-libs.sh
fi

bash ./gradlew --no-daemon --stacktrace :app:testDebugUnitTest :app:assembleDebug

echo "Build and unit tests completed successfully. APKs:"
for variant in debug; do
    APK_DIR="app/build/outputs/apk/$variant"
    if [[ ! -d "$APK_DIR" ]]; then
        echo "error: missing $variant APK output directory: $APK_DIR" >&2
        exit 1
    fi
    mapfile -t APKS < <(find "$APK_DIR" -maxdepth 1 -type f -name '*.apk' -print | sort)
    if [[ "${#APKS[@]}" -eq 0 ]]; then
        echo "error: no $variant APKs were produced in $APK_DIR" >&2
        exit 1
    fi
    for apk in "${APKS[@]}"; do
        printf '  %s (%s)\n' "$apk" "$(du -h "$apk" | cut -f1)"
    done
done
