#!/usr/bin/env bash
# Build rclone Go bridge for Android via gomobile.
# Produces jniLibs/{arm64-v8a,x86_64}/libgojni.so
#
# Prerequisites:
#   - Go 1.26+ (on PATH, or /usr/local/go/bin)
#   - gomobile  (go install golang.org/x/mobile/cmd/gomobile@latest)
#   - gobind    (go install golang.org/x/mobile/cmd/gobind@latest)
#   - Android NDK (ANDROID_NDK_HOME env var, or auto-detected from ANDROID_HOME)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
GO_DIR="$PROJECT_DIR/go"
JNI_DIR="$PROJECT_DIR/jniLibs"
AAR_DIR="$PROJECT_DIR/build"

# Ensure Go is on PATH (supports /usr/local/go and GOPATH/bin)
export PATH="/usr/local/go/bin:${GOPATH:-$HOME/go}/bin:${PATH}"

# gobind needs -mod=mod to resolve golang.org/x/mobile/bind from the module cache
# -buildvcs=false: this module sits inside the Haven git repo, and gomobile
# builds it from a temp dir, so Go's VCS stamping shells out to git and fails
# with "error obtaining VCS status: exit status 128" — the whole bind aborts on
# a checkout that is otherwise fine. The stamp is of no use to us and embedding
# git state in a shipped binary works against reproducible builds anyway (#493).
export GOFLAGS="${GOFLAGS:+$GOFLAGS }-mod=mod -buildvcs=false"

# Detect Android SDK/NDK from environment
ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$ANDROID_HOME" ]; then
    echo "ERROR: ANDROID_HOME or ANDROID_SDK_ROOT must be set" >&2
    exit 1
fi
export ANDROID_HOME

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    # Pick the newest NDK version available under ANDROID_HOME/ndk
    NDK_DIR="$ANDROID_HOME/ndk"
    if [ -d "$NDK_DIR" ]; then
        ANDROID_NDK_HOME="$(ls -d "$NDK_DIR"/*/ 2>/dev/null | sort -V | tail -1)"
        ANDROID_NDK_HOME="${ANDROID_NDK_HOME%/}"
    fi
fi
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    echo "ERROR: ANDROID_NDK_HOME must be set or an NDK must exist under \$ANDROID_HOME/ndk/" >&2
    exit 1
fi
export ANDROID_NDK_HOME

echo "=== rclone-android build ==="
echo "Go:           $(go version)"
echo "ANDROID_HOME: $ANDROID_HOME"
echo "NDK:          $ANDROID_NDK_HOME"
echo "Source:       $GO_DIR"
echo "Output:       $JNI_DIR"
echo ""

# Retry Go/gomobile commands that touch proxy.golang.org or sum.golang.org.
# Shared CI/F-Droid runners intermittently hit HTTP/2 stream resets from
# sum.golang.org ("reading https://sum.golang.org/tile/...: stream error: ...
# INTERNAL_ERROR; received from peer") during gomobile's synthetic `go mod tidy`.
# Retrying with GODEBUG=http2client=0 falls back to HTTP/1.1 for the host tool's
# module fetches without changing compiler flags or the resulting libgojni.so.
run_go_with_retry() {
    local max_attempts=3
    local attempt=1
    local rc=0
    while true; do
        if [ "$attempt" -eq 1 ]; then
            if "$@"; then
                return 0
            else
                rc=$?
            fi
        else
            if GODEBUG="${GODEBUG:+$GODEBUG,}http2client=0" "$@"; then
                return 0
            else
                rc=$?
            fi
        fi
        if [ "$attempt" -ge "$max_attempts" ]; then
            echo "ERROR: command failed after ${attempt} attempts (exit ${rc}): $*" >&2
            return "$rc"
        fi
        local delay=$(( attempt * ${HAVEN_GO_RETRY_BASE_SLEEP:-3} ))
        echo "WARNING: command failed (attempt ${attempt}/${max_attempts}, exit ${rc}); retrying in ${delay}s with HTTP/1.1 (GODEBUG=http2client=0)..." >&2
        sleep "$delay"
        attempt=$((attempt + 1))
    done
}

# Initialize gomobile (downloads NDK toolchain bindings)
echo ">>> gomobile init"
run_go_with_retry gomobile init

# Build AAR via gomobile bind. Gradle sets HAVEN_GOMOBILE_TARGETS from
# -PtargetAbi; standalone callers (F-Droid) get every ABI.
GOMOBILE_TARGETS="${HAVEN_GOMOBILE_TARGETS:-android/arm64,android/amd64,android/arm}"
echo ">>> gomobile bind ($GOMOBILE_TARGETS)"
mkdir -p "$AAR_DIR"
cd "$GO_DIR"

echo ">>> Pre-warming Go module & sumdb cache"
run_go_with_retry go mod download

run_go_with_retry gomobile bind \
    -target="$GOMOBILE_TARGETS" \
    -javapkg=sh.haven.rclone.binding \
    -androidapi=26 \
    -o "$AAR_DIR/rcbridge.aar" \
    .

echo ">>> Extracting native libraries from AAR"
mkdir -p "$JNI_DIR"

# AAR is a zip; extract jni/ subdirectories
cd "$AAR_DIR"
# A previous bind's extraction may hold other ABIs; start from this bind only.
rm -rf extracted/jni
unzip -o rcbridge.aar "jni/*" -d extracted

# Copy every ABI the bind produced.
for abi_dir in extracted/jni/*/; do
    abi="$(basename "$abi_dir")"
    mkdir -p "$JNI_DIR/$abi"
    cp "$abi_dir/libgojni.so" "$JNI_DIR/$abi/"
done

# Also extract the Java/Kotlin bindings JAR from the AAR
unzip -o rcbridge.aar "classes.jar" -d extracted
cp extracted/classes.jar "$AAR_DIR/rcbridge-bindings.jar"

# Strip DWARF debug info and the symbol table from the packaged Go library
# (#762). gomobile has no strip option and AGP's strip pass only covers
# libraries it builds itself. --strip-unneeded keeps dynsym (the JNI entry
# points) and the Go runtime's .gopclntab, which panic traces resolve names from.
LLVM_STRIP="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
if [ -x "$LLVM_STRIP" ]; then
    for lib in "$JNI_DIR"/*/libgojni.so; do
        [ -f "$lib" ] || continue
        before=$(stat -c %s "$lib")
        "$LLVM_STRIP" --strip-unneeded "$lib"
        echo "stripped $(basename "$(dirname "$lib")")/libgojni.so: $before -> $(stat -c %s "$lib") bytes"
    done
else
    echo "WARNING: llvm-strip not found at $LLVM_STRIP — packaging unstripped Go libraries" >&2
fi

# Clean up
rm -rf extracted

echo ""
echo "=== Build complete ==="
# Whatever ABIs this bind produced (HAVEN_GOMOBILE_TARGETS may name only one).
ls -lh "$JNI_DIR"/*/libgojni.so "$AAR_DIR/rcbridge-bindings.jar"
