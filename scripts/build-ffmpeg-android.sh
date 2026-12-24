#!/usr/bin/env bash
#
# Builds the small static FFmpeg that MadMax's FFmpeg demuxer links against
# (engine/src/main/jni/ffmpeg_demux/). Only the demuxers and decoders for formats that
# Media3 cannot open are enabled: Monkey's Audio, WMA, TAK, WavPack, Musepack, TTA, DSF and
# DSDIFF. No GPL parts and no network code are built, so the result is LGPL-2.1+.
#
# Run on Linux or macOS, or on Windows in Git Bash / MSYS2 / WSL, with the Android NDK installed.
# On Windows (Git Bash or MSYS2) the NDK's own make.exe and clang.exe are used, so no
# extra tools are needed:
#
#   ANDROID_NDK_HOME=/path/to/ndk/28.2.13676358 ./scripts/build-ffmpeg-android.sh
#
# Output: engine/src/main/jni/ffmpeg_demux/prebuilt/<abi>/{include,lib}
# When that folder exists, the engine's CMake build adds libmadmax_ffmpeg.so; when it
# does not, the app builds and runs as before and these formats are simply not offered.
#
# Options (environment variables):
#   FFMPEG_VERSION  git tag to build            (default n7.1.1)
#   ABIS            space-separated ABI list    (default "arm64-v8a x86_64", matching music/build.gradle)
#   API             minimum Android API level   (default 29, matching common.gradle minSdk)
#   JOBS            parallel make jobs          (default: number of CPUs)

set -euo pipefail

FFMPEG_VERSION="${FFMPEG_VERSION:-n7.1.1}"
ABIS="${ABIS:-arm64-v8a x86_64}"
API="${API:-29}"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)}"

NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "$NDK" || ! -d "$NDK" ]]; then
    echo "Set ANDROID_NDK_HOME (or ANDROID_NDK_ROOT) to the NDK folder, e.g. .../ndk/28.2.13676358" >&2
    exit 1
fi

case "$(uname -s)" in
    Linux*)  HOST_TAG="linux-x86_64" ;;
    Darwin*) HOST_TAG="darwin-x86_64" ;;
    MINGW*|MSYS*|CYGWIN*) HOST_TAG="windows-x86_64" ;;
    *) echo "Unsupported build host $(uname -s); use Linux, macOS or WSL." >&2; exit 1 ;;
esac
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/$HOST_TAG"
if [[ ! -d "$TOOLCHAIN" ]]; then
    echo "NDK toolchain not found at $TOOLCHAIN" >&2
    exit 1
fi

# On Windows the NDK's per-API clang wrappers are .cmd files, which configure cannot run,
# so call clang.exe directly with --target. Use the NDK's make.exe when make is missing.
EXE=""
MAKE="make"
if [[ "$HOST_TAG" == "windows-x86_64" ]]; then
    EXE=".exe"
    if ! command -v make >/dev/null 2>&1; then
        MAKE="$NDK/prebuilt/windows-x86_64/bin/make.exe"
    fi
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/engine/src/main/jni/ffmpeg_demux/prebuilt"
WORK="${WORK:-$ROOT/build/ffmpeg-android}"
SRC="$WORK/FFmpeg-$FFMPEG_VERSION"

mkdir -p "$WORK"
if [[ -n "$EXE" ]]; then
    # configure cannot use a Windows-style TMP path (backslashes), so give it a POSIX one.
    export TMPDIR="$WORK/tmp"
    mkdir -p "$TMPDIR"
fi
if [[ ! -d "$SRC" ]]; then
    git clone --depth 1 --branch "$FFMPEG_VERSION" https://github.com/FFmpeg/FFmpeg.git "$SRC"
fi

if [[ -n "$EXE" ]] && command -v cygpath >/dev/null 2>&1; then
    # The NDK's make.exe is a native Windows program: it cannot read /d/... paths that
    # configure writes into the Makefiles, so hand configure D:/... style paths instead.
    SRC="$(cygpath -m "$SRC")"
    OUT="$(cygpath -m "$OUT")"
fi

DEMUXERS="ape,asf,tak,wv,mpc,mpc8,tta,dsf,iff"
DECODERS="ape,wmav1,wmav2,wmapro,wmalossless,tak,wavpack,mpc7,mpc8,tta,dsd_lsbf,dsd_msbf,dsd_lsbf_planar,dsd_msbf_planar"
PARSERS="tak"

for ABI in $ABIS; do
    EXTRA=()
    case "$ABI" in
        arm64-v8a)   ARCH=aarch64; CPU=armv8-a; TRIPLE=aarch64-linux-android ;;
        armeabi-v7a) ARCH=arm;     CPU=armv7-a; TRIPLE=armv7a-linux-androideabi; EXTRA+=(--enable-neon) ;;
        x86_64)      ARCH=x86_64;  CPU=x86-64;  TRIPLE=x86_64-linux-android;     EXTRA+=(--disable-x86asm) ;;
        x86)         ARCH=x86;     CPU=i686;    TRIPLE=i686-linux-android;       EXTRA+=(--disable-x86asm) ;;
        *) echo "Unknown ABI $ABI" >&2; exit 1 ;;
    esac

    echo "=== FFmpeg $FFMPEG_VERSION for $ABI (API $API) ==="
    BUILD="$WORK/build-$ABI"
    rm -rf "$BUILD" "$OUT/$ABI"
    mkdir -p "$BUILD"
    pushd "$BUILD" >/dev/null

    if [[ -n "$EXE" ]]; then
        CC_ARGS=(--cc="$TOOLCHAIN/bin/clang$EXE" --cxx="$TOOLCHAIN/bin/clang++$EXE"
                 --extra-ldflags="--target=${TRIPLE}${API}"
                 # configure insists on a host C compiler even though this configuration
                 # builds no host tools (no hardcoded tables, no shaders), and Windows
                 # usually has no gcc. The NDK clang passes its compile-only checks; if a
                 # host tool were ever needed, make would fail rather than build wrongly.
                 --host-cc="$TOOLCHAIN/bin/clang$EXE"
                 --host-cflags="--target=x86_64-linux-android${API} --sysroot=$TOOLCHAIN/sysroot"
                 --host-ldflags="--target=x86_64-linux-android${API} --sysroot=$TOOLCHAIN/sysroot")
        TARGET_CFLAG="--target=${TRIPLE}${API} "
    else
        CC_ARGS=(--cc="$TOOLCHAIN/bin/${TRIPLE}${API}-clang" --cxx="$TOOLCHAIN/bin/${TRIPLE}${API}-clang++")
        TARGET_CFLAG=""
    fi

    "$SRC/configure" \
        --prefix="$OUT/$ABI" \
        --target-os=android \
        --arch="$ARCH" \
        --cpu="$CPU" \
        --enable-cross-compile \
        --sysroot="$TOOLCHAIN/sysroot" \
        "${CC_ARGS[@]}" \
        --ar="$TOOLCHAIN/bin/llvm-ar$EXE" \
        --ranlib="$TOOLCHAIN/bin/llvm-ranlib$EXE" \
        --nm="$TOOLCHAIN/bin/llvm-nm$EXE" \
        --strip="$TOOLCHAIN/bin/llvm-strip$EXE" \
        --extra-cflags="${TARGET_CFLAG}-O2 -fPIC -ffile-prefix-map=$SRC=." \
        --enable-pic \
        --enable-static \
        --disable-shared \
        --disable-programs \
        --disable-doc \
        --disable-debug \
        --disable-autodetect \
        --disable-network \
        --disable-everything \
        --disable-avdevice \
        --disable-avfilter \
        --disable-swscale \
        --enable-swresample \
        --enable-avformat \
        --enable-avcodec \
        --enable-demuxer="$DEMUXERS" \
        --enable-decoder="$DECODERS" \
        --enable-parser="$PARSERS" \
        "${EXTRA[@]}"

    if [[ -n "$EXE" ]]; then
        # configure records its own folder and the tools as /d/... (from pwd); the native
        # make.exe needs D:/... Rewrite a leading /<drive>/ in the two generated makefiles.
        sed -i -E 's#(^|[^A-Za-z0-9_./~-])/([A-Za-z])/#\1\2:/#g' Makefile ffbuild/config.mak
        # make.exe also cuts off long command lines, which truncated the header install
        # for libavutil (~90 headers by full path). The build folder sits next to the
        # source, so point at it with a short relative path instead.
        REL_SRC="../FFmpeg-$FFMPEG_VERSION"
        sed -i -E "s#^include .*/Makefile\$#include $REL_SRC/Makefile#" Makefile
        sed -i -E "s#^(SRC_PATH|SRC_LINK)=.*#\1=$REL_SRC#" ffbuild/config.mak
    fi

    "$MAKE" -j"$JOBS"
    "$MAKE" install
    popd >/dev/null

    for h in libavutil/avutil.h libavutil/samplefmt.h libavcodec/avcodec.h libavformat/avformat.h libswresample/swresample.h; do
        if [[ ! -f "$OUT/$ABI/include/$h" ]]; then
            echo "Install incomplete: $OUT/$ABI/include/$h is missing" >&2
            exit 1
        fi
    done

    # Keep only what the CMake build uses.
    rm -rf "$OUT/$ABI/share" "$OUT/$ABI/lib/pkgconfig"
    echo "Installed to $OUT/$ABI"
done

echo
echo "Done. Rebuild the app; CMake picks up engine/src/main/jni/ffmpeg_demux/prebuilt automatically."
