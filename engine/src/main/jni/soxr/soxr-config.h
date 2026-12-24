/* Written by hand for MadMax (the soxr CMake build normally generates this file from
 * soxr-config.h.in). Plain C code paths only: no SIMD, no FFmpeg FFT, so it builds the same
 * on arm64-v8a and x86_64.
 * SoX Resampler Library, Copyright (c) 2007-16 robs@users.sourceforge.net, LGPL v2.1. */

#if !defined soxr_config_included
#define soxr_config_included

#define AVCODEC_FOUND 0
#define AVUTIL_FOUND 0
#define WITH_PFFFT 0

#define HAVE_FENV_H 1
#define HAVE_STDBOOL_H 1
#define HAVE_STDINT_H 1
#define HAVE_LRINT 1
#define HAVE_BIGENDIAN 0

#define WITH_CR32 1
#define WITH_CR32S 0
#define WITH_CR64 1
#define WITH_CR64S 0
#define WITH_VR32 1

#define WITH_HI_PREC_CLOCK 1
#define WITH_FLOAT_STD_PREC_CLOCK 0
#define WITH_DEV_TRACE 0

#endif
