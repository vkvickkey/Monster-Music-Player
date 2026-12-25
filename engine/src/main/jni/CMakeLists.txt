cmake_minimum_required(VERSION 3.22.1)
project("madmax_audio_engine")

# ---------------------------------------------------------------------------
# REPRODUCIBILITY BLOCK
# ---------------------------------------------------------------------------

# Strip paths for both YOUR source AND FetchContent's downloaded source
set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -ffile-prefix-map=${CMAKE_SOURCE_DIR}=. -ffile-prefix-map=${CMAKE_BINARY_DIR}=./build")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -ffile-prefix-map=${CMAKE_SOURCE_DIR}=. -ffile-prefix-map=${CMAKE_BINARY_DIR}=./build")

# Strip Android NDK paths
set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -ffile-prefix-map=${ANDROID_NDK}=./ndk")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -ffile-prefix-map=${ANDROID_NDK}=./ndk")

# Block timestamps — applied only to our own sources, not to FetchContent dependencies.
# We use target_compile_options on madmax_audio_engine below instead of a global flag
# so that Oboe's own sources (which we don't own) are not affected.
# set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -Werror=date-time")
# set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -Werror=date-time")

# Force deterministic static archives (.a files) for TagLib
# The 'D' flag tells ar to use zero for UIDs, GIDs, and timestamps.
set(CMAKE_CXX_ARCHIVE_CREATE "<CMAKE_AR> qcDT <TARGET> <LINK_FLAGS> <OBJECTS>")
set(CMAKE_C_ARCHIVE_CREATE "<CMAKE_AR> qcDT <TARGET> <LINK_FLAGS> <OBJECTS>")
set(CMAKE_CXX_ARCHIVE_APPEND "<CMAKE_AR> qDT <TARGET> <LINK_FLAGS> <OBJECTS>")
set(CMAKE_C_ARCHIVE_APPEND "<CMAKE_AR> qDT <TARGET> <LINK_FLAGS> <OBJECTS>")

# Include the FetchContent module
include(FetchContent)

# Declare where to get PFFFT.
# Using a specific commit hash ensures build NEVER breaks unexpectedly.
FetchContent_Declare(pffft
        GIT_REPOSITORY https://github.com/marton78/pffft.git
        GIT_TAG 179a48d486cbee8ec5416e5c163ad575c2efe1f1  # v1.3.0
)

# Download and make the library available to CMake
FetchContent_MakeAvailable(pffft)

# ---------------------------------------------------------------------------
# libusb — pulled at build time so we always get a known-good version.
# v1.0.27 is the first release that ships a first-class CMakeLists.txt, which
# means FetchContent_MakeAvailable works without any manual source wiring.
# ---------------------------------------------------------------------------
FetchContent_Declare(
        libusb
        GIT_REPOSITORY https://github.com/libusb/libusb-cmake.git
        GIT_TAG v1.0.30-0
)
FetchContent_MakeAvailable(libusb)

# ---------------------------------------------------------------------------
# Oboe — Google's C++ audio library that wraps AAudio (API 26+) and falls
# back to OpenSL ES on older devices. Pinned to a stable release tag so the
# build is reproducible.
# ---------------------------------------------------------------------------
FetchContent_Declare(
        oboe
        GIT_REPOSITORY https://github.com/google/oboe.git
        GIT_TAG 1.10.0
)
FetchContent_MakeAvailable(oboe)

# The USB DAC driver is a separate shared library so it can be loaded
# independently of the main audio engine. The Kotlin side loads it via
# System.loadLibrary("madmax_usb_dac") inside UsbDacDriver.
add_library(madmax_usb_dac SHARED
        usb_driver/madmax_usb_dac.cpp
        usb_driver/uac_parser.cpp
        usb_driver/uac_negotiator.cpp
        usb_driver/usb_iso_stream.cpp)

find_library(log-lib-usb log)

target_include_directories(madmax_usb_dac PRIVATE
        ${libusb_SOURCE_DIR}/libusb)

target_link_libraries(madmax_usb_dac
        usb-1.0          # target name exposed by libusb's own CMakeLists.txt
        ${log-lib-usb})

# ---------------------------------------------------------------------------
# libsoxr 0.1.3 (SoX Resampler Library, LGPL v2.1; see soxr/README.madmax.md) — the "SoX"
# resampler type. Plain C paths only (no SIMD), the same set its own CMake build compiles.
# ---------------------------------------------------------------------------
add_library(madmax_soxr STATIC
        soxr/src/soxr.c
        soxr/src/data-io.c
        soxr/src/dbesi0.c
        soxr/src/filter.c
        soxr/src/fft4g64.c
        soxr/src/cr.c
        soxr/src/cr32.c
        soxr/src/fft4g32.c
        soxr/src/cr64.c
        soxr/src/vr32.c)
target_include_directories(madmax_soxr PRIVATE soxr soxr/src)
target_compile_definitions(madmax_soxr PRIVATE SOXR_LIB)
target_compile_options(madmax_soxr PRIVATE -std=gnu89 -O2 -fPIC -w)
set_target_properties(madmax_soxr PROPERTIES POSITION_INDEPENDENT_CODE ON)

# JNI bridge code
add_library(madmax_audio_engine SHARED
        dsp/visualizer-fft.cpp
        dsp/dsp-engine.cpp
        resampler/native_resampler.cpp
        resampler/native_resampler_jni.cpp
        resampler/resampler_factory.cpp
        resampler/soxr_resampler.cpp
        aaudio/aaudio-player.cpp
        oboe/oboe-player.cpp)

# Explicitly add pffft's source root so that #include "pffft.h" resolves
# correctly regardless of how the PFFFT::PFFFT target exposes its headers.
target_include_directories(madmax_audio_engine PRIVATE ${pffft_SOURCE_DIR} soxr/src)

# Enforce no __DATE__ / __TIME__ macros in our own source only.
# Applying this globally would break Oboe's internal files that we don't control.
target_compile_options(madmax_audio_engine PRIVATE -Werror=date-time)

# Link it all together
find_library(log-lib log)
find_library(aaudio-lib aaudio)
find_library(opensl-lib OpenSLES)

# we use the namespace PFFFT::PFFFT provided by their CMakeLists
target_link_libraries(madmax_audio_engine
                      PFFFT::PFFFT
        madmax_soxr
        oboe
                      ${log-lib}
                      ${aaudio-lib}
        ${opensl-lib}
                      m)

# ---------------------------------------------------------------------------
# FFmpeg demuxer (optional) — plays Monkey's Audio, WMA, TAK, WavPack, Musepack, TTA,
# DSF and DSDIFF, which Media3 has no extractor for. It links a small static FFmpeg built
# by scripts/build-ffmpeg-android.sh into ffmpeg_demux/prebuilt/<ABI>/. Without those
# files this target is skipped, the app builds as before, and the Kotlin side reports the
# feature as unavailable (FfmpegSupport.isAvailable == false).
# ---------------------------------------------------------------------------
set(MADMAX_FFMPEG_DIR "${CMAKE_CURRENT_SOURCE_DIR}/ffmpeg_demux/prebuilt/${ANDROID_ABI}")
if (EXISTS "${MADMAX_FFMPEG_DIR}/lib/libavformat.a"
        AND EXISTS "${MADMAX_FFMPEG_DIR}/lib/libavcodec.a"
        AND EXISTS "${MADMAX_FFMPEG_DIR}/lib/libavutil.a")
    message(STATUS "MadMax FFmpeg demuxer: enabled for ${ANDROID_ABI}")
    add_library(madmax_ffmpeg SHARED ffmpeg_demux/ffmpeg_demux.cpp)
    target_include_directories(madmax_ffmpeg PRIVATE "${MADMAX_FFMPEG_DIR}/include")
    target_compile_options(madmax_ffmpeg PRIVATE -Werror=date-time)
    # Order matters for static archives: users before the libraries they depend on.
    target_link_libraries(madmax_ffmpeg
            "${MADMAX_FFMPEG_DIR}/lib/libavformat.a"
            "${MADMAX_FFMPEG_DIR}/lib/libavcodec.a"
            "${MADMAX_FFMPEG_DIR}/lib/libavutil.a"
            ${log-lib}
            m)
    # FFmpeg's hand-written assembly is position independent but not marked so for the
    # linker on every ABI; -Bsymbolic avoids text relocations in the shared library.
    target_link_options(madmax_ffmpeg PRIVATE "-Wl,-Bsymbolic")
else ()
    message(STATUS "MadMax FFmpeg demuxer: not built for ${ANDROID_ABI} (run scripts/build-ffmpeg-android.sh)")
endif ()

# FFmpeg's resampler (libswresample, LGPL) — the "SWR" resampler type. Linked into the audio
# engine with its symbols hidden, so it can't clash with the demuxer's own copy of libavutil.
if (EXISTS "${MADMAX_FFMPEG_DIR}/lib/libswresample.a"
        AND EXISTS "${MADMAX_FFMPEG_DIR}/lib/libavutil.a")
    message(STATUS "MadMax SWR resampler: enabled for ${ANDROID_ABI}")
    target_sources(madmax_audio_engine PRIVATE resampler/swr_resampler.cpp)
    target_include_directories(madmax_audio_engine PRIVATE "${MADMAX_FFMPEG_DIR}/include")
    target_compile_definitions(madmax_audio_engine PRIVATE MADMAX_HAVE_SWR)
    target_link_libraries(madmax_audio_engine
            "${MADMAX_FFMPEG_DIR}/lib/libswresample.a"
            "${MADMAX_FFMPEG_DIR}/lib/libavutil.a")
    target_link_options(madmax_audio_engine PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-Bsymbolic")
else ()
    message(STATUS "MadMax SWR resampler: not built for ${ANDROID_ABI} (FFmpeg without libswresample)")
endif ()

# ---------------------------------------------------------------------------
# Tracker modules (optional) — libopenmpt (BSD-3-Clause) plays MOD, S3M, XM, IT, MPTM and about
# 40 other module formats. Compiled from the source release unpacked into openmpt/libopenmpt/
# (see openmpt/README.madmax.md), with the same source folders as libopenmpt's own Makefile.
# Without it this target is skipped and OpenMptSupport.isAvailable is false.
# ---------------------------------------------------------------------------
set(MADMAX_OPENMPT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/openmpt/libopenmpt")
if (EXISTS "${MADMAX_OPENMPT_DIR}/libopenmpt/libopenmpt_c.cpp")
    message(STATUS "MadMax tracker modules (libopenmpt): enabled for ${ANDROID_ABI}")
    file(GLOB MADMAX_OPENMPT_SOURCES
            "${MADMAX_OPENMPT_DIR}/common/*.cpp"
            "${MADMAX_OPENMPT_DIR}/sounddsp/*.cpp"
            "${MADMAX_OPENMPT_DIR}/soundlib/*.cpp"
            "${MADMAX_OPENMPT_DIR}/soundlib/plugins/*.cpp"
            "${MADMAX_OPENMPT_DIR}/soundlib/plugins/dmo/*.cpp")
    # Same 149 files as libopenmpt 0.8.11's own build/android_ndk/Android.mk (checked 2026-12-25).
    list(SORT MADMAX_OPENMPT_SOURCES)
    list(APPEND MADMAX_OPENMPT_SOURCES
            "${MADMAX_OPENMPT_DIR}/libopenmpt/libopenmpt_c.cpp"
            "${MADMAX_OPENMPT_DIR}/libopenmpt/libopenmpt_cxx.cpp"
            "${MADMAX_OPENMPT_DIR}/libopenmpt/libopenmpt_impl.cpp"
            "${MADMAX_OPENMPT_DIR}/libopenmpt/libopenmpt_ext_impl.cpp")
    add_library(madmax_libopenmpt STATIC ${MADMAX_OPENMPT_SOURCES})
    target_include_directories(madmax_libopenmpt PUBLIC
            "${MADMAX_OPENMPT_DIR}"
            "${MADMAX_OPENMPT_DIR}/src"
            "${MADMAX_OPENMPT_DIR}/common"
            "${MADMAX_OPENMPT_DIR}/build/svn_version")
    # zlib as in libopenmpt's own Android build; the NDK ships it (libz.so on every device).
    target_compile_definitions(madmax_libopenmpt PRIVATE LIBOPENMPT_BUILD MPT_WITH_ZLIB)
    target_compile_features(madmax_libopenmpt PRIVATE cxx_std_17)
    target_compile_options(madmax_libopenmpt PRIVATE -O2 -fPIC -fexceptions -frtti -w)
    set_target_properties(madmax_libopenmpt PROPERTIES POSITION_INDEPENDENT_CODE ON)

    add_library(madmax_openmpt SHARED openmpt/openmpt_jni.cpp)
    target_compile_options(madmax_openmpt PRIVATE -Werror=date-time)
    target_link_libraries(madmax_openmpt madmax_libopenmpt z ${log-lib})
    # Keep only the JNI functions visible; libopenmpt's own symbols stay inside.
    target_link_options(madmax_openmpt PRIVATE "-Wl,--exclude-libs,ALL")
else ()
    message(STATUS "MadMax tracker modules: not built for ${ANDROID_ABI} (no libopenmpt source in openmpt/libopenmpt)")
endif ()
