#!/usr/bin/env bash
#
# Fetches or builds the two native dependencies used by Aether Proxy:
#
#   app/libs/libXray.aar
#   app/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so
#
# Default mode downloads pinned, checksum-verified upstream release artifacts.
# Use --from-source to build libXray with gomobile and hev-socks5-tunnel with
# the Android NDK instead.
#
# Hysteria2 is provided by Xray-core's `hysteria` outbound; this project does
# not use a separate libHysteria2 AAR, and adding one would create a second Go
# runtime in the :vpn process.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP_DIR=""
cleanup() { if [[ -n "${TMP_DIR:-}" ]]; then rm -rf "$TMP_DIR"; fi; }
trap cleanup EXIT
APP_LIBS="$ROOT/app/libs"
JNI_ROOT="$ROOT/app/src/main/jniLibs"
ABIS=(arm64-v8a armeabi-v7a x86 x86_64)

LIBXRAY_VERSION="26.11.9"
LIBXRAY_TAG="v${LIBXRAY_VERSION}"
LIBXRAY_URL="https://github.com/XTLS/libXray/releases/download/${LIBXRAY_TAG}/libxray-android.zip"
LIBXRAY_ZIP_SHA="1b1aa12124a7112af983a6cea74c77f27aadc6b650acf3c5a57019619ba9fa48"
LIBXRAY_AAR_SHA="4ddb0608ffee6e642ab9cda056c37df0b420a6b1e2be7292de33a1a3f3ca7a9a"

HEV_VERSION="2.20.0"
HEV_TAG="${HEV_VERSION}"
HEV_URL="https://github.com/heiher/hev-socks5-tunnel/releases/download/${HEV_TAG}/hev-socks5-tunnel.aar"
HEV_AAR_SHA="ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9"

usage() {
    cat <<'USAGE'
Usage: scripts/fetch-native-libs.sh [--from-source|--help]

  (no argument)   Download pinned libXray v26.11.9 and hev-socks5-tunnel 2.20.0
                  artifacts, verify SHA-256, and install them into the project.
  --from-source   Build libXray from source (Go + gomobile + Android NDK) and
                  hev-socks5-tunnel from source with the NDK at API 21.
  --help          Show this message.

Outputs:
  app/libs/libXray.aar
  app/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so

These output paths are ignored by git; the release APK on GitHub Releases is
the redistributed binary form.
USAGE
}

require_cmd() {
    command -v "$1" >/dev/null 2>&1 || {
        echo "error: required command not found: $1" >&2
        exit 1
    }
}

verify_sha() {
    local expected="$1" file="$2"
    echo "${expected}  ${file}" | sha256sum -c - >/dev/null
}

download() {
    local url="$1" dest="$2" sha="$3"
    if [[ -f "$dest" ]] && verify_sha "$sha" "$dest" 2>/dev/null; then
        echo "  using cached $(basename "$dest")"
        return
    fi
    echo "  downloading $url"
    curl -fL --retry 3 --connect-timeout 20 -o "$dest" "$url"
    verify_sha "$sha" "$dest"
}

find_ndk_build() {
    if command -v ndk-build >/dev/null 2>&1; then
        command -v ndk-build
        return
    fi
    if [[ -n "${ANDROID_NDK_HOME:-}" && -x "$ANDROID_NDK_HOME/ndk-build" ]]; then
        echo "$ANDROID_NDK_HOME/ndk-build"
        return
    fi
    if [[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME/ndk" ]]; then
        local candidate
        candidate="$(find "$ANDROID_HOME/ndk" -maxdepth 2 -type f -name ndk-build | sort -V | tail -1)"
        if [[ -n "$candidate" ]]; then
            echo "$candidate"
            return
        fi
    fi
    echo "error: ndk-build not found. Set ANDROID_NDK_HOME or install an NDK." >&2
    exit 1
}

fetch_artifacts() {
    require_cmd curl
    require_cmd unzip
    require_cmd sha256sum

    local tmp
    tmp="$(mktemp -d)"
    TMP_DIR="$tmp"
    mkdir -p "$APP_LIBS" "$JNI_ROOT"

    echo "[1/2] libXray ${LIBXRAY_VERSION}"
    download "$LIBXRAY_URL" "$tmp/libxray-android.zip" "$LIBXRAY_ZIP_SHA"
    unzip -p "$tmp/libxray-android.zip" 'libxray-android/libXray.aar' > "$APP_LIBS/libXray.aar"
    verify_sha "$LIBXRAY_AAR_SHA" "$APP_LIBS/libXray.aar"
    echo "  -> app/libs/libXray.aar"

    echo "[2/2] hev-socks5-tunnel ${HEV_VERSION}"
    download "$HEV_URL" "$tmp/hev-socks5-tunnel.aar" "$HEV_AAR_SHA"
    for abi in "${ABIS[@]}"; do
        mkdir -p "$JNI_ROOT/$abi"
        unzip -p "$tmp/hev-socks5-tunnel.aar" "jni/$abi/libhev-socks5-tunnel.so" \
            > "$JNI_ROOT/$abi/libhev-socks5-tunnel.so"
        echo "  -> app/src/main/jniLibs/$abi/libhev-socks5-tunnel.so"
    done

    rm -rf "$tmp"
    TMP_DIR=""
}

build_from_source() {
    require_cmd git
    require_cmd python3
    require_cmd go
    require_cmd sha256sum

    local ndk_build tmp
    ndk_build="$(find_ndk_build)"
    tmp="$(mktemp -d)"
    TMP_DIR="$tmp"

    export PATH="$HOME/go/bin:$PATH"
    if ! command -v gomobile >/dev/null 2>&1; then
        echo "error: gomobile is not installed. Install it with:" >&2
        echo "  go install golang.org/x/mobile/cmd/gomobile@latest && gomobile init" >&2
        exit 1
    fi
    gomobile init

    echo "[1/2] Building libXray ${LIBXRAY_TAG} from source"
    git clone --depth 1 --branch "$LIBXRAY_TAG" https://github.com/XTLS/libXray.git "$tmp/libXray"
    (
        cd "$tmp/libXray"
        python3 build/main.py android
    )
    if [[ ! -f "$tmp/libXray/libXray.aar" ]]; then
        echo "error: libXray.aar was not produced by the upstream build" >&2
        exit 1
    fi
    mkdir -p "$APP_LIBS"
    cp "$tmp/libXray/libXray.aar" "$APP_LIBS/libXray.aar"
    echo "  -> app/libs/libXray.aar"

    echo "[2/2] Building hev-socks5-tunnel ${HEV_TAG} from source (API 21)"
    git clone --recursive --depth 1 --branch "$HEV_TAG" \
        https://github.com/heiher/hev-socks5-tunnel.git "$tmp/hev"
    (
        cd "$tmp/hev"
        "$ndk_build" \
            NDK_PROJECT_PATH=. \
            APP_BUILD_SCRIPT=Android.mk \
            NDK_APPLICATION_MK=Application.mk \
            APP_PLATFORM=android-21 \
            APP_ABI="arm64-v8a armeabi-v7a x86 x86_64" \
            -j"$(nproc 2>/dev/null || echo 4)"
    )
    for abi in "${ABIS[@]}"; do
        mkdir -p "$JNI_ROOT/$abi"
        cp "$tmp/hev/libs/$abi/libhev-socks5-tunnel.so" "$JNI_ROOT/$abi/"
        echo "  -> app/src/main/jniLibs/$abi/libhev-socks5-tunnel.so"
    done

    rm -rf "$tmp"
    TMP_DIR=""
}

MODE="fetch"
case "${1:-}" in
    ""|--fetch)
        MODE="fetch"
        ;;
    --from-source)
        MODE="source"
        ;;
    -h|--help)
        usage
        exit 0
        ;;
    *)
        usage >&2
        exit 2
        ;;
esac

echo "Aether Proxy native dependencies"
echo "  project: $ROOT"
echo "  mode:    $MODE"
if [[ "$MODE" == "source" ]]; then
    build_from_source
else
    fetch_artifacts
fi

echo
echo "Done. Native artifacts are ignored by git."
echo "Hysteria2 support comes from Xray-core; no libHysteria2 AAR is used."
