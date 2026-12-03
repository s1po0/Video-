#include <jni.h>
#include <whisper.h>
#include <atomic>
#include <algorithm>
#include <cstring>
#include <string>

namespace {
std::atomic<bool> cancelled{false};
struct Engine { whisper_context * ctx; std::atomic<int> progress{0}; };
void error(JNIEnv * env, const char * message) {
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
}
bool abort_work(void *) { return cancelled.load(); }
void report(whisper_context *, whisper_state *, int percent, void * ptr) {
    static_cast<Engine *>(ptr)->progress.store(percent);
}
jstring utf8(JNIEnv * env, const char * text) {
    // NewStringUTF uses modified UTF-8, not the UTF-8 emitted by Whisper.
    jbyteArray data = env->NewByteArray(static_cast<jsize>(strlen(text)));
    env->SetByteArrayRegion(data, 0, static_cast<jsize>(strlen(text)), reinterpret_cast<const jbyte *>(text));
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    jstring encoding = env->NewStringUTF("UTF-8");
    auto result = static_cast<jstring>(env->NewObject(cls, ctor, data, encoding));
    env->DeleteLocalRef(data); env->DeleteLocalRef(encoding); env->DeleteLocalRef(cls);
    return result;
}
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_example_autosubtitle_WhisperBridge_open(JNIEnv * env, jclass, jstring path) {
    const char * file = env->GetStringUTFChars(path, nullptr);
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    auto ctx = whisper_init_from_file_with_params(file, params);
    env->ReleaseStringUTFChars(path, file);
    if (!ctx) { error(env, "Cannot load the speech model. Free memory or download the model again."); return 0; }
    return reinterpret_cast<jlong>(new Engine{ctx});
}
extern "C" JNIEXPORT void JNICALL
Java_com_example_autosubtitle_WhisperBridge_resetCancel(JNIEnv *, jclass) { cancelled.store(false); }
extern "C" JNIEXPORT void JNICALL
Java_com_example_autosubtitle_WhisperBridge_cancel(JNIEnv *, jclass) { cancelled.store(true); }
extern "C" JNIEXPORT jint JNICALL
Java_com_example_autosubtitle_WhisperBridge_progress(JNIEnv *, jclass, jlong handle) {
    return reinterpret_cast<Engine *>(handle)->progress.load();
}
extern "C" JNIEXPORT void JNICALL
Java_com_example_autosubtitle_WhisperBridge_close(JNIEnv *, jclass, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (engine) { whisper_free(engine->ctx); delete engine; }
}
extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_example_autosubtitle_WhisperBridge_transcribeMode(JNIEnv * env, jclass, jlong handle,
        jfloatArray audio, jstring language, jint threads, jboolean precise, jboolean turbo) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (!engine || !audio || !language) { error(env, "Invalid speech engine input."); return nullptr; }
    const char * lang = env->GetStringUTFChars(language, nullptr);
    if (std::string(lang) != "auto" && whisper_lang_id(lang) < 0) {
        env->ReleaseStringUTFChars(language, lang);
        error(env, "Unsupported spoken language."); return nullptr;
    }
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = std::max(1, std::min(4, static_cast<int>(threads)));
    params.translate = false;
    params.language = lang;
    params.no_context = true;
    params.no_timestamps = false;
    params.token_timestamps = precise && !turbo;
    params.split_on_word = precise && !turbo;
    params.max_len = precise && !turbo ? 42 : 0;
    params.greedy.best_of = 1;
    // Balanced retains upstream quality recovery. Explicit Turbo trades that
    // recovery and some padding/context for speed, with a visible quality warning.
    params.temperature_inc = turbo ? 0.0f : 0.2f;
    if (turbo) {
        // Avoid encoding unused 30s padding. 1s margin, 64-frame alignment, >=5.12s.
        // Input windows are <=20s in Turbo. Never truncate audio to fit this context.
        int needed = (env->GetArrayLength(audio) + 319) / 320 + 50;
        params.audio_ctx = std::min(whisper_n_audio_ctx(engine->ctx), std::max(256, ((needed + 63) / 64) * 64));
    }
    params.print_progress = params.print_realtime = params.print_timestamps = false;
    params.print_special = false;
    params.suppress_nst = true;
    params.abort_callback = abort_work;
    params.progress_callback = report;
    params.progress_callback_user_data = engine;
    engine->progress.store(0);
    float * samples = env->GetFloatArrayElements(audio, nullptr);
    if (!samples) { env->ReleaseStringUTFChars(language, lang); return nullptr; }
    int code = whisper_full(engine->ctx, params, samples, env->GetArrayLength(audio));
    env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
    env->ReleaseStringUTFChars(language, lang);
    if (code != 0 || cancelled.load()) {
        error(env, cancelled.load() ? "Cancelled" : "Speech recognition failed. Try the smaller model.");
        return nullptr;
    }
    jclass cls = env->FindClass("com/example/autosubtitle/WhisperBridge$Segment");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "(DDLjava/lang/String;)V");
    int count = whisper_full_n_segments(engine->ctx);
    jobjectArray result = env->NewObjectArray(count, cls, nullptr);
    for (int i = 0; i < count && !env->ExceptionCheck(); ++i) {
        jstring text = utf8(env, whisper_full_get_segment_text(engine->ctx, i));
        jobject segment = env->NewObject(cls, ctor,
                whisper_full_get_segment_t0(engine->ctx, i) / 100.0,
                whisper_full_get_segment_t1(engine->ctx, i) / 100.0, text);
        env->SetObjectArrayElement(result, i, segment);
        env->DeleteLocalRef(segment); env->DeleteLocalRef(text);
    }
    env->DeleteLocalRef(cls);
    engine->progress.store(100);
    return result;
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_autosubtitle_WhisperBridge_language(JNIEnv * env, jclass, jlong handle) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    const char * code = whisper_lang_str(whisper_full_lang_id(engine->ctx));
    return env->NewStringUTF(code ? code : "auto");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_autosubtitle_WhisperBridge_systemInfo(JNIEnv * env, jclass) {
    return utf8(env, whisper_print_system_info());
}
