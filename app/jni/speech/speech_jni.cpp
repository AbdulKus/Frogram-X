#include <android/log.h>
#include <jni.h>
#include <sched.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <memory>
#include <string>
#include <thread>
#include <vector>

extern "C" {
struct LidHandle;
struct AsrHandle;

LidHandle *frogram_lid_load(const uint8_t *data, size_t len);
void frogram_lid_free(LidHandle *handle);
float frogram_lid_detect(const LidHandle *handle, const float *pcm, size_t n,
                         const char *supported_csv, char *out_lang, size_t out_cap);

AsrHandle *frogram_asr_load(const uint8_t *asr, size_t asr_len,
                            const uint8_t *vad, size_t vad_len,
                            const uint8_t *para, size_t para_len,
                            uint32_t threads);
void frogram_asr_free(AsrHandle *handle);
int frogram_asr_transcribe(const AsrHandle *handle, const float *pcm, size_t n,
                           const char *lang, uint32_t beam,
                           const std::atomic<bool> *cancelled,
                           uint8_t **out_ptr, size_t *out_len);
void frogram_speech_free_buf(uint8_t *ptr, size_t len);
}

namespace {

constexpr const char *kLogTag = "OfflineSpeech";
constexpr uint32_t kDefaultBeam = 4;
constexpr jsize kMaxLidSamples = 16000 * 45;
constexpr jsize kMaxAsrSamples = 16000 * 1200;

std::atomic<bool> gCancelled{false};
std::unique_ptr<LidHandle, decltype(&frogram_lid_free)> gLidHandle(nullptr, frogram_lid_free);
std::string gLoadedLidPath;

std::unique_ptr<AsrHandle, decltype(&frogram_asr_free)> gAsrHandle(nullptr, frogram_asr_free);
std::string gLoadedAsrPath;
std::string gLoadedVadPath;
std::string gLoadedParaPath;

std::string jstringToStd(JNIEnv *env, jstring value) {
  if (!value) return {};
  const char *chars = env->GetStringUTFChars(value, nullptr);
  if (!chars) return {};
  std::string out(chars);
  env->ReleaseStringUTFChars(value, chars);
  return out;
}

bool readFileBytes(const std::string &path, std::vector<uint8_t> &out) {
  out.clear();
  if (path.empty()) return false;
  FILE *f = std::fopen(path.c_str(), "rb");
  if (!f) return false;
  if (std::fseek(f, 0, SEEK_END) != 0) {
    std::fclose(f);
    return false;
  }
  long size = std::ftell(f);
  if (size <= 0 || std::fseek(f, 0, SEEK_SET) != 0) {
    std::fclose(f);
    return false;
  }
  out.resize(static_cast<size_t>(size));
  size_t readBytes = std::fread(out.data(), 1, out.size(), f);
  std::fclose(f);
  if (readBytes != out.size()) {
    out.clear();
    return false;
  }
  return true;
}

int pinToBigCores() {
  int cap[CPU_SETSIZE];
  int count = 0;
  int maxCap = 0;
  for (; count < CPU_SETSIZE; ++count) {
    char path[64];
    std::snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", count);
    FILE *f = std::fopen(path, "r");
    if (!f) break;
    if (std::fscanf(f, "%d", &cap[count]) != 1) cap[count] = 0;
    std::fclose(f);
    if (cap[count] > maxCap) maxCap = cap[count];
  }
  if (count <= 0 || maxCap <= 0) return 0;
  cpu_set_t set;
  CPU_ZERO(&set);
  int big = 0;
  for (int i = 0; i < count; ++i) {
    if (cap[i] * 10 >= maxCap * 9) {
      CPU_SET(i, &set);
      ++big;
    }
  }
  if (big > 0) {
    sched_setaffinity(0, sizeof(set), &set);
  }
  return big;
}

uint32_t chooseWorkerThreads() {
  static int pinnedBigCores = pinToBigCores();
  if (pinnedBigCores > 0) {
    return static_cast<uint32_t>(std::min(4, pinnedBigCores));
  }
  unsigned int hw = std::thread::hardware_concurrency();
  return std::max(1u, std::min(4u, hw == 0 ? 2u : hw));
}

}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_org_thunderdog_challegram_util_OfflineSpeech_resetNative(JNIEnv *, jclass) {
  gCancelled.store(false);
}

extern "C" JNIEXPORT void JNICALL
Java_org_thunderdog_challegram_util_OfflineSpeech_cancelNative(JNIEnv *, jclass) {
  gCancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_org_thunderdog_challegram_util_OfflineSpeech_releaseModelNative(JNIEnv *, jclass) {
  gAsrHandle.reset();
  gLoadedAsrPath.clear();
  gLoadedVadPath.clear();
  gLoadedParaPath.clear();
  gLidHandle.reset();
  gLoadedLidPath.clear();
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_thunderdog_challegram_util_OfflineSpeech_detectLanguageNative(
    JNIEnv *env, jclass, jstring lidPathObj, jfloatArray audio, jstring supportedCsvObj) {
  if (gCancelled.load() || !lidPathObj || !audio) return nullptr;
  const std::string lidPath = jstringToStd(env, lidPathObj);
  if (lidPath.empty()) return nullptr;

  const jsize totalCount = env->GetArrayLength(audio);
  if (totalCount <= 0) return nullptr;
  const jsize count = std::min(totalCount, kMaxLidSamples);

  if (!gLidHandle || gLoadedLidPath != lidPath) {
    gLidHandle.reset();
    gLoadedLidPath.clear();
    std::vector<uint8_t> bytes;
    if (!readFileBytes(lidPath, bytes)) return nullptr;
    auto t0 = std::chrono::steady_clock::now();
    gLidHandle.reset(frogram_lid_load(bytes.data(), bytes.size()));
    if (!gLidHandle) return nullptr;
    gLoadedLidPath = lidPath;
    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Loaded tinylid in %lld ms", static_cast<long long>(ms));
  }
  if (gCancelled.load()) return nullptr;

  std::vector<float> samples(static_cast<size_t>(count));
  env->GetFloatArrayRegion(audio, 0, count, samples.data());
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
    return nullptr;
  }

  const std::string supportedCsv = jstringToStd(env, supportedCsvObj);
  char detected[32] = {0};
  auto t0 = std::chrono::steady_clock::now();
  float score = frogram_lid_detect(
      gLidHandle.get(), samples.data(), samples.size(),
      supportedCsv.empty() ? nullptr : supportedCsv.c_str(),
      detected, sizeof(detected));
  auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
      std::chrono::steady_clock::now() - t0).count();
  if (score < 0.0f || detected[0] == '\0' || gCancelled.load()) return nullptr;

  __android_log_print(ANDROID_LOG_INFO, kLogTag, "tinylid -> %s (%.2f) in %lld ms",
                      detected, score, static_cast<long long>(ms));
  char formatted[48];
  std::snprintf(formatted, sizeof(formatted), "%s|%.3f", detected, score);
  return env->NewStringUTF(formatted);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_thunderdog_challegram_util_OfflineSpeech_transcribeNative(
    JNIEnv *env, jclass,
    jstring asrPathObj, jstring vadPathObj, jstring paraPathObj, jstring langObj, jfloatArray audio) {
  if (gCancelled.load() || !asrPathObj || !vadPathObj || !audio) return nullptr;
  const std::string asrPath = jstringToStd(env, asrPathObj);
  const std::string vadPath = jstringToStd(env, vadPathObj);
  const std::string paraPath = jstringToStd(env, paraPathObj);
  const std::string langCode = jstringToStd(env, langObj);
  if (asrPath.empty() || vadPath.empty()) return nullptr;

  const jsize count = env->GetArrayLength(audio);
  if (count <= 0 || count > kMaxAsrSamples) return nullptr;

  if (!gAsrHandle || gLoadedAsrPath != asrPath || gLoadedVadPath != vadPath || gLoadedParaPath != paraPath) {
    gAsrHandle.reset();
    gLoadedAsrPath.clear();
    gLoadedVadPath.clear();
    gLoadedParaPath.clear();

    std::vector<uint8_t> asrBytes;
    std::vector<uint8_t> vadBytes;
    std::vector<uint8_t> paraBytes;
    if (!readFileBytes(asrPath, asrBytes) || !readFileBytes(vadPath, vadBytes)) {
      return nullptr;
    }
    if (!paraPath.empty()) {
      readFileBytes(paraPath, paraBytes);
    }
    if (gCancelled.load()) return nullptr;

    const uint32_t threads = chooseWorkerThreads();
    auto t0 = std::chrono::steady_clock::now();
    gAsrHandle.reset(frogram_asr_load(
        asrBytes.data(), asrBytes.size(),
        vadBytes.data(), vadBytes.size(),
        paraBytes.empty() ? nullptr : paraBytes.data(), paraBytes.size(),
        threads));
    if (!gAsrHandle) return nullptr;
    gLoadedAsrPath = asrPath;
    gLoadedVadPath = vadPath;
    gLoadedParaPath = paraPath;
    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Loaded tinyasr (%s, %u threads) in %lld ms",
                        asrPath.c_str(), threads, static_cast<long long>(ms));
  }
  if (gCancelled.load()) return nullptr;

  std::vector<float> samples(static_cast<size_t>(count));
  env->GetFloatArrayRegion(audio, 0, count, samples.data());
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
    return nullptr;
  }

  uint8_t *outPtr = nullptr;
  size_t outLen = 0;
  auto t0 = std::chrono::steady_clock::now();
  int rc = frogram_asr_transcribe(
      gAsrHandle.get(), samples.data(), samples.size(),
      langCode.empty() ? nullptr : langCode.c_str(),
      kDefaultBeam, &gCancelled, &outPtr, &outLen);
  auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
      std::chrono::steady_clock::now() - t0).count();
  if (rc != 0 || gCancelled.load()) {
    frogram_speech_free_buf(outPtr, outLen);
    return nullptr;
  }

  __android_log_print(ANDROID_LOG_INFO, kLogTag, "tinyasr (%s, %.2fs) transcribed in %lld ms (%zu bytes)",
                      langCode.c_str(), count / 16000.0, static_cast<long long>(ms), outLen);

  jbyteArray result = env->NewByteArray(static_cast<jsize>(outLen));
  if (result && outLen > 0) {
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(outLen),
                            reinterpret_cast<const jbyte *>(outPtr));
  }
  frogram_speech_free_buf(outPtr, outLen);
  return result;
}
