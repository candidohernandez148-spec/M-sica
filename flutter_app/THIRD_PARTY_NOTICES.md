# Third-party notices

## AndroidX Media3

The Android playback stack uses AndroidX Media3 1.11.1, including its FFmpeg audio decoder extension. AndroidX Media3 is distributed under the Apache License 2.0. Source: https://github.com/androidx/media/tree/1.11.1

## FFmpeg

The Media3 FFmpeg decoder is built from FFmpeg 6.0 with the audio decoders needed by música (ALAC, AAC, MP3, FLAC, Opus and Vorbis). The build script disables the general-purpose feature set and enables only the listed decoders; no GPL-only decoder is requested. FFmpeg is licensed under LGPL 2.1 or later for this configuration. Source: https://github.com/FFmpeg/FFmpeg/tree/release/6.0

The FFmpeg source checkout and its license files are fetched during the Android CI build. The corresponding source must remain available to recipients of binaries in accordance with the applicable LGPL obligations. The Media3 JNI wrapper and the rest of AndroidX Media3 retain their own Apache 2.0 license.

## Application components

The música application code is maintained in this repository. Rust is used for FLAC metadata parsing and is not the audio decoder. Audio playback is performed by Media3/ExoPlayer and the native decoders described above.
