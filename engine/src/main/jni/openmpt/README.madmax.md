# libopenmpt for MadMax (tracker modules: MOD, S3M, XM, IT, MPTM and more)

MadMax plays tracker modules through libopenmpt (BSD-3-Clause, by the OpenMPT developers,
https://lib.openmpt.org/). Only its public C API is used, from `openmpt_jni.cpp`.

`libopenmpt/` holds **libopenmpt 0.8.11**, unchanged, from the makefile source release
`libopenmpt-0.8.11+release.makefile.tar.gz` (https://lib.openmpt.org/files/libopenmpt/src/,
1,735,035 bytes, SHA-256 `ae4066f3b1d2d1dd7989d6cefd94a01a3b4c4ef486a534e4bdb3a70eaad755ca`,
downloaded 2026-12-25). Only what the library build needs was kept: `LICENSE`, `README.md`,
`common/`, `sounddsp/`, `soundlib/`, `src/`, the `libopenmpt/*.h|hpp|cpp` files and
`build/svn_version/svn_version.h`. Left out: the Windows/Mac/DOS projects, tests, examples,
docs, `openmpt123`, `contrib/` and the bundled minimp3/stb_vorbis/miniz.

`CMakeLists.txt` compiles the same 149 files as the release's own
`build/android_ndk/Android.mk` (`common`, `sounddsp`, `soundlib`, `soundlib/plugins`,
`soundlib/plugins/dmo` and the four `libopenmpt/*.cpp`), with zlib from the NDK as that file
does, into `libmadmax_openmpt.so`. If this folder is removed the target is skipped, the app builds
as before, and `OpenMptSupport.isAvailable` is false: module files are then neither scanned nor
offered for playback.

Built without mpg123 and Vorbis, so MO3 files whose samples are MP3 or Vorbis compressed do not
load; every other module format does.

To update: replace `libopenmpt/` with the same folders from a newer makefile release, compare its
`build/android_ndk/Android.mk` file list with the globs in `CMakeLists.txt`, and update NOTICE.
