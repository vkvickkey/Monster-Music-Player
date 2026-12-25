# libopenmpt for MadMax (tracker modules: MOD, S3M, XM, IT, MPTM and more)

MadMax plays tracker modules through libopenmpt (BSD-3-Clause, by the OpenMPT developers,
https://lib.openmpt.org/). Only its public C API is used, from `openmpt_jni.cpp`.

The library source is not in the repository. To build with tracker support, unpack the
libopenmpt **makefile** source release (`libopenmpt-<version>+release.makefile.tar.gz` from
https://lib.openmpt.org/libopenmpt/download/) so that this file exists:

    engine/src/main/jni/openmpt/libopenmpt/libopenmpt/libopenmpt_c.cpp

`CMakeLists.txt` then compiles it (the same source folders as libopenmpt's own Makefile:
`common`, `soundbase`, `sounddsp`, `soundlib`, `soundlib/plugins`, `soundlib/plugins/dmo` and the
four `libopenmpt/*.cpp` files) into `libmadmax_openmpt.so`. Without it the target is skipped,
the app builds as before, and `OpenMptSupport.isAvailable` is false: module files are then
neither scanned nor offered for playback.

Built without zlib, mpg123 and Vorbis, so MO3 files with MP3/Vorbis samples and a few compressed
formats are not supported; every plain module format is.
