# libsoxr in MadMax

- **What:** SoX Resampler Library 0.1.3 by Rob Sykes, the source of the "SoX" resampler type.
- **Licence:** LGPL v2.1 or later (`LICENCE`, `COPYING.LGPL`). MadMax is AGPL-3.0 and ships its
  full source, which meets the LGPL's relinking requirement.
- **Where from:** the official release `soxr-0.1.3-Source.tar.xz` from sourceforge.net/projects/soxr,
  SHA-256 `b111c15fdc8c029989330ff559184198c161100a59312f5dc19ddeb9b5a15889`.
- **Changes:** none to the library code. Only the files MadMax compiles (plain C paths: cr32, cr64,
  vr32, fft4g) and their headers are kept. `soxr-config.h` is written by hand instead of generated.
- **Built by:** `engine/src/main/jni/CMakeLists.txt` (target `madmax_soxr`).
