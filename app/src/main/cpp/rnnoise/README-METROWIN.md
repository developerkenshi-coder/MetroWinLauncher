RNNoise 0.1.1 (https://github.com/xiph/rnnoise, tag v0.1.1, BSD 3-clause, see COPYING).
Copied unchanged: the files of `src/` that the library needs (not the training and reader files) and `include/rnnoise.h`.
The network weights are in `src/rnn_data.c` as C source, so the library is built from source with the rest of the app (no prebuilt binary).
It is used by `photos/video/VoiceSplit.kt` through `cpp/rnnoise_jni.c` to tell the voice from the background noise of a video.
