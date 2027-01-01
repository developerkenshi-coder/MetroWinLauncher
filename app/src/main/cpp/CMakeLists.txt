cmake_minimum_required(VERSION 3.22.1)
project(metrowin_native C)

# RNNoise (BSD 3-clause) built from the sources in rnnoise/, with the JNI glue of the video editor.
add_library(rnnoise_jni SHARED
    rnnoise_jni.c
    rnnoise/src/denoise.c
    rnnoise/src/kiss_fft.c
    rnnoise/src/pitch.c
    rnnoise/src/celt_lpc.c
    rnnoise/src/rnn.c
    rnnoise/src/rnn_data.c)
target_include_directories(rnnoise_jni PRIVATE rnnoise/include rnnoise/src)
target_compile_options(rnnoise_jni PRIVATE -O3 -w)
target_link_libraries(rnnoise_jni m)
# Android 15 and later want 16 KB pages.
target_link_options(rnnoise_jni PRIVATE -Wl,-z,max-page-size=16384)
