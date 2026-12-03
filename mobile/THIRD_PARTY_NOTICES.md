# Third-party software

The app compiles whisper.cpp v1.8.3 (commit 2eeeba56e9edd762b4b38467bab96c2517163158)
and its bundled ggml as native CPU libraries. Source is downloaded during CMake
configuration from GitHub, pinned by SHA-256. The MIT license is reproduced in
WHISPER-LICENSE. Model weights are not bundled in the APK; they are the official
multilingual ggml tiny/base conversions hosted at ggerganov/whisper.cpp on Hugging
Face, verified against the SHA-1 checksums in the pinned upstream models README.
Whisper code/model weights are released under MIT by OpenAI; see
https://github.com/openai/whisper/blob/main/LICENSE .

AndroidX/Material components are Apache-2.0. OkHttp/Okio are Apache-2.0.
The JFK sample used only in CI tests comes from upstream whisper.cpp samples/jfk.wav.
No video, model weights, or sample recordings are included in the production APK.
