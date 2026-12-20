#include <jni.h>
#include <android/log.h>
#include <mutex>
#include <string>
#include <vector>

#include "whisper.h"

namespace {
std::mutex whisper_mutex;

const char* empty_string = "";
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tnb_tools_1deteksi_1kebohongan_logic_speech_WhisperNative_initModel(
        JNIEnv* env, jobject, jstring model_path) {
    const char* path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) return 0;

    auto params = whisper_context_default_params();
    params.use_gpu = false;
    params.flash_attn = false;

    whisper_context* context = whisper_init_from_file_with_params(path, params);
    env->ReleaseStringUTFChars(model_path, path);
    return reinterpret_cast<jlong>(context);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tnb_tools_1deteksi_1kebohongan_logic_speech_WhisperNative_freeModel(
        JNIEnv*, jobject, jlong context_ptr) {
    if (context_ptr == 0) return;
    std::lock_guard<std::mutex> lock(whisper_mutex);
    whisper_free(reinterpret_cast<whisper_context*>(context_ptr));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tnb_tools_1deteksi_1kebohongan_logic_speech_WhisperNative_transcribe(
        JNIEnv* env, jobject, jlong context_ptr, jfloatArray pcm_samples) {
    if (context_ptr == 0 || pcm_samples == nullptr) return env->NewStringUTF(empty_string);

    jsize sample_count = env->GetArrayLength(pcm_samples);
    if (sample_count < 800) return env->NewStringUTF(empty_string);

    std::vector<float> samples(static_cast<size_t>(sample_count));
    env->GetFloatArrayRegion(pcm_samples, 0, sample_count, samples.data());

    std::lock_guard<std::mutex> lock(whisper_mutex);
    whisper_context* context = reinterpret_cast<whisper_context*>(context_ptr);

    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = 4;
    params.translate = false;
    params.no_context = true;
    params.no_timestamps = true;
    params.single_segment = true;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_special = false;
    params.language = "id";
    params.detect_language = false;
    params.initial_prompt = "Percakapan dalam Bahasa Indonesia:";
    params.suppress_blank = true;
    params.suppress_nst = true;
    params.temperature = 0.0f;
    params.temperature_inc = 0.0f;
    params.no_speech_thold = 0.45f;
    params.entropy_thold = 2.4f;

    if (whisper_full(context, params, samples.data(), sample_count) != 0) {
        return env->NewStringUTF(empty_string);
    }

    std::string text;
    const int segment_count = whisper_full_n_segments(context);
    for (int i = 0; i < segment_count; ++i) {
        const char* segment = whisper_full_get_segment_text(context, i);
        if (segment != nullptr) {
            if (!text.empty()) text += ' ';
            text += segment;
        }
    }

    while (!text.empty() && (text.back() == ' ' || text.back() == '\n')) text.pop_back();
    return env->NewStringUTF(text.c_str());
}
