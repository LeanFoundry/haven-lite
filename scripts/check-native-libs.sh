#!/bin/bash
set -euo pipefail

# Checks the native libraries a build produced. Building from source does not
# rule out unusable output, so this must run AFTER a build: it runs in ci.yml's
# `build` job and in build-release-abi.yml, both after the Gradle build.
#
# readelf reads foreign-architecture ELFs fine, so this needs no NDK.

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"

if ! command -v readelf > /dev/null 2>&1; then
    echo "check-native-libs: readelf not found; skipping" >&2
    exit 0
fi

# ---------------------------------------------------------------------------
# rdp-kotlin/jniLibs
#
# These are built from rdp-kotlin/rust by the buildRdpNative Gradle task. The
# task only asked cargo-ndk for arm64-v8a and x86_64 for a long time while all
# three ABIs were checked in, so a Rust change rebuilt two of the shipped
# libraries and left armv7 on whatever binary someone last produced by hand.
# The target list is fixed, which stops it recurring; these assertions catch
# the two ways a hand-copied library still goes wrong, and both are things
# that can never legitimately be true of a shipped file:
#
#   * a library placed in the wrong ABI directory — the ELF machine says what
#     it actually is, regardless of the path it sits under
#   * a library built without its JNI entry point, which loads and then fails
#     at the first call with UnsatisfiedLinkError
#
# Deliberately not checked here: whether the binary matches the current Rust
# source. The Gradle task rebuilds all three from source as part of the build,
# so a stale one cannot ship; and a source edit that changes no codegen (a
# comment) would leave nothing to re-commit, so a timestamp comparison would
# fail forever with no way to satisfy it.

RDP_DIR="$REPO_ROOT/rdp-kotlin/jniLibs"
RDP_ENTRY_POINT='Java_sh_haven_core_rdp_RdpBitmapBridge_blitRegion'

# ABI directory -> the machine name readelf prints for it.
rdp_expected_machine() {
    case "$1" in
        arm64-v8a) echo 'AArch64' ;;
        armeabi-v7a) echo 'ARM' ;;
        x86_64) echo 'Advanced Micro Devices X86-64' ;;
        x86) echo 'Intel 80386' ;;
        *) echo '' ;;
    esac
}

# Initialised out here so the "did this gate inspect anything?" assertion at the
# bottom can read it even when RDP_DIR is absent (set -u would otherwise abort).
rdp_status=0
rdp_checked=0

if [ -d "$RDP_DIR" ]; then
    for abi_dir in "$RDP_DIR"/*/; do
        [ -d "$abi_dir" ] || continue
        abi="$(basename "$abi_dir")"
        so="$abi_dir/librdp_transport.so"

        if [ ! -f "$so" ]; then
            echo "FAIL: rdp-kotlin/jniLibs/$abi has no librdp_transport.so"
            rdp_status=1
            continue
        fi
        rdp_checked=$((rdp_checked + 1))

        want="$(rdp_expected_machine "$abi")"
        got="$(readelf -h "$so" 2>/dev/null | sed -n 's/^[[:space:]]*Machine:[[:space:]]*//p')"
        if [ -n "$want" ] && [ "$got" != "$want" ]; then
            echo "FAIL: rdp-kotlin/jniLibs/$abi/librdp_transport.so is a '$got' binary, expected '$want'"
            rdp_status=1
        fi

        # Exact match on the symbol-name column. Matching the whole line with a
        # regex anchor is easy to get wrong — "\$" inside double quotes is a
        # literal dollar, not an end-of-line anchor, which silently made this
        # fail on correct libraries.
        if ! readelf --dyn-syms -W "$so" 2>/dev/null \
            | awk -v want="$RDP_ENTRY_POINT" '{ sub(/@.*/, "", $8); if ($8 == want) found = 1 } END { exit !found }'; then
            echo "FAIL: rdp-kotlin/jniLibs/$abi/librdp_transport.so does not export $RDP_ENTRY_POINT"
            rdp_status=1
        fi
    done

    if [ "$rdp_checked" -eq 0 ] && [ "$rdp_status" -eq 0 ]; then
        echo "check-native-libs: no rdp libraries found under $RDP_DIR" >&2
    elif [ "$rdp_status" -ne 0 ]; then
        cat >&2 <<'MSG'

Rebuild all three from source and commit the result:
    cd rdp-kotlin/rust && cargo ndk -o ../jniLibs \
        -t arm64-v8a -t armeabi-v7a -t x86_64 build --release
MSG
        exit 1
    else
        echo "✓ $rdp_checked rdp native libraries match their ABI and export the JNI entry point."
    fi
fi

# ---------------------------------------------------------------------------
# core/prns/src/main/jniLibs — the Prns capsule, built from the prns submodule
# by :core:prns:buildPrnsNative. Same two assertions as rdp: right ELF machine
# per ABI directory, and the contract entry point actually exported (a capsule
# built from the wrong source tree loads and then dies on the first call).

PRNS_DIR="$REPO_ROOT/core/prns/src/main/jniLibs"
PRNS_ENTRY_POINT='prns_host_attach_supplied_pipe'

prns_status=0
prns_checked=0

if [ -d "$PRNS_DIR" ]; then
    for abi_dir in "$PRNS_DIR"/*/; do
        [ -d "$abi_dir" ] || continue
        abi="$(basename "$abi_dir")"
        so="$abi_dir/libprns_host.so"

        if [ ! -f "$so" ]; then
            echo "FAIL: core/prns/src/main/jniLibs/$abi has no libprns_host.so"
            prns_status=1
            continue
        fi
        prns_checked=$((prns_checked + 1))

        want="$(rdp_expected_machine "$abi")"
        got="$(readelf -h "$so" 2>/dev/null | sed -n 's/^[[:space:]]*Machine:[[:space:]]*//p')"
        if [ -n "$want" ] && [ "$got" != "$want" ]; then
            echo "FAIL: core/prns/src/main/jniLibs/$abi/libprns_host.so is a '$got' binary, expected '$want'"
            prns_status=1
        fi

        if ! readelf --dyn-syms -W "$so" 2>/dev/null \
            | awk -v want="$PRNS_ENTRY_POINT" '{ sub(/@.*/, "", $8); if ($8 == want) found = 1 } END { exit !found }'; then
            echo "FAIL: core/prns/src/main/jniLibs/$abi/libprns_host.so does not export $PRNS_ENTRY_POINT"
            prns_status=1
        fi
    done

    if [ "$prns_status" -ne 0 ]; then
        cat >&2 <<'MSG'

Rebuild all three from source:
    cd prns/prns-host/abi/c && cargo ndk -o ../../../../core/prns/src/main/jniLibs \
        -t arm64-v8a -t armeabi-v7a -t x86_64 build --release
MSG
        exit 1
    elif [ "$prns_checked" -gt 0 ]; then
        echo "✓ $prns_checked prns native libraries match their ABI and export the contract entry point."
    fi
fi

# The point of this block: for every run after #493 untracked the binaries, this
# script printed "nothing to check" and exited 0. A gate that passes because it
# found nothing to inspect is indistinguishable, in CI, from one that inspected
# everything and approved it — and this particular gate guards a failure (#469)
# whose entire character is that the build stays green.
#
# Both call sites now run after a Gradle build, so an empty tree means the build
# did not produce what it was supposed to.
if [ "$rdp_checked" -eq 0 ]; then
    cat >&2 <<MSG

check-native-libs: FAILED — no native libraries were inspected at all.

Nothing was found under:
    $RDP_DIR

This checks BUILD OUTPUT, so it has to run after a build. By hand:
    ./gradlew :app:assembleArm64FullDebug -PtargetAbi=arm64
MSG
    exit 1
fi
