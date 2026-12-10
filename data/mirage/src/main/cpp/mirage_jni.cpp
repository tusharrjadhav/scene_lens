#include <android/log.h>
#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#if SCENELENS_HAS_CACTUS
#include "cactus.h"
#endif

namespace {

constexpr const char* kLogTag = "SceneLensMirage";
std::mutex g_cactus_mutex;

void throwJavaException(JNIEnv* env, const char* className, const std::string& message) {
  jclass exceptionClass = env->FindClass(className);
  if (exceptionClass != nullptr) {
    env->ThrowNew(exceptionClass, message.c_str());
    env->DeleteLocalRef(exceptionClass);
  }
}

#if SCENELENS_HAS_CACTUS
std::string lastCactusError(const char* fallback) {
  const char* err = cactus_last_error();
  if (err == nullptr || err[0] == '\0') {
    return fallback;
  }
  return std::string(err);
}
#endif

}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_scenelens_app_data_mirage_MirageNativeBridge_nativeIsCactusLinked(
    JNIEnv*,
    jobject) {
#if SCENELENS_HAS_CACTUS
  return JNI_TRUE;
#else
  return JNI_FALSE;
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_scenelens_app_data_mirage_MirageNativeBridge_nativeSetThreads(
    JNIEnv*,
    jobject,
    jint threads) {
#if SCENELENS_HAS_CACTUS
  std::lock_guard<std::mutex> lock(g_cactus_mutex);
  if (threads > 0) {
    cactus_set_threads(static_cast<int>(threads));
  }
#else
  (void)threads;
#endif
}

extern "C" JNIEXPORT jint JNICALL
Java_com_scenelens_app_data_mirage_MirageNativeBridge_nativeLoad(
    JNIEnv* env,
    jobject,
    jbyteArray cact) {
#if !SCENELENS_HAS_CACTUS
  (void)cact;
  throwJavaException(
      env,
      "java/lang/UnsupportedOperationException",
      "Cactus native library is not linked for this device ABI (requires arm64-v8a libcactus.a).");
  return -1;
#else
  if (cact == nullptr) {
    throwJavaException(env, "java/lang/IllegalArgumentException", "Mirage weights buffer is null.");
    return -1;
  }
  const jsize length = env->GetArrayLength(cact);
  if (length <= 0) {
    throwJavaException(env, "java/lang/IllegalArgumentException", "Mirage weights buffer is empty.");
    return -1;
  }

  std::vector<unsigned char> buffer(static_cast<size_t>(length));
  env->GetByteArrayRegion(cact, 0, length, reinterpret_cast<jbyte*>(buffer.data()));
  if (env->ExceptionCheck()) {
    return -1;
  }

  std::lock_guard<std::mutex> lock(g_cactus_mutex);
  const int rc = cactus_load(buffer.data(), static_cast<unsigned long long>(length));
  if (rc < 0) {
    throwJavaException(
        env,
        "java/lang/IllegalStateException",
        "Failed to load Mirage weights: " + lastCactusError("unknown cactus_load error"));
    return rc;
  }

  const int loadedModels = cactus_models();
  if ((loadedModels & CACTUS_VISION) == 0) {
    throwJavaException(
        env,
        "java/lang/IllegalArgumentException",
        "The selected .cact archive does not contain a Mirage vision model.");
    return -1;
  }
  return rc;
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_scenelens_app_data_mirage_MirageNativeBridge_nativeDescribe(
    JNIEnv* env,
    jobject,
    jbyteArray rgb,
    jint width,
    jint height,
    jstring optionsJson,
    jstring language) {
#if !SCENELENS_HAS_CACTUS
  (void)rgb;
  (void)width;
  (void)height;
  (void)optionsJson;
  (void)language;
  throwJavaException(
      env,
      "java/lang/UnsupportedOperationException",
      "Cactus native library is not linked for this device ABI (requires arm64-v8a libcactus.a).");
  return nullptr;
#else
  if (rgb == nullptr || width <= 0 || height <= 0) {
    throwJavaException(
        env,
        "java/lang/IllegalArgumentException",
        "RGB buffer and positive image dimensions are required.");
    return nullptr;
  }

  const int64_t expectedBytes =
      static_cast<int64_t>(width) * static_cast<int64_t>(height) * 3LL;
  const jsize actualBytes = env->GetArrayLength(rgb);
  if (static_cast<int64_t>(actualBytes) != expectedBytes) {
    throwJavaException(
        env,
        "java/lang/IllegalArgumentException",
        "RGB buffer size must equal width * height * 3.");
    return nullptr;
  }

  jbyte* pixels = env->GetByteArrayElements(rgb, nullptr);
  if (pixels == nullptr) {
    throwJavaException(env, "java/lang/OutOfMemoryError", "Could not pin RGB pixel array.");
    return nullptr;
  }

  const char* opts = optionsJson != nullptr ? env->GetStringUTFChars(optionsJson, nullptr) : nullptr;
  const char* lang = language != nullptr ? env->GetStringUTFChars(language, nullptr) : nullptr;

  std::string jsonResult;
  std::string errorMessage;
  bool succeeded = false;

  {
    std::lock_guard<std::mutex> lock(g_cactus_mutex);
    // Start at 4 MiB (sufficient for structured JSON without masks), retry at 16 MiB if needed.
    constexpr int kInitialCapacity = 4 * 1024 * 1024;
    constexpr int kMaxCapacity = 16 * 1024 * 1024;
    int capacity = kInitialCapacity;

    while (capacity <= kMaxCapacity) {
      std::vector<char> out(static_cast<size_t>(capacity), '\0');
      const int rc = cactus_describe(
          reinterpret_cast<const unsigned char*>(pixels),
          static_cast<int>(width),
          static_cast<int>(height),
          opts != nullptr ? opts : "{}",
          lang != nullptr ? lang : "en",
          nullptr,
          out.data(),
          capacity);
      if (rc < 0) {
        errorMessage = "Mirage inference failed: " + lastCactusError("unknown cactus_describe error");
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "%s (rc=%d)", errorMessage.c_str(), rc);
        break;
      }
      // Guarantee NUL termination at buffer end; do NOT truncate at `rc` because
      // cactus_describe writes a NUL-terminated string and `rc` is not guaranteed to be byte length.
      out.back() = '\0';
      const size_t actualLen = std::strlen(out.data());
      __android_log_print(
          ANDROID_LOG_DEBUG,
          kLogTag,
          "cactus_describe succeeded: rc=%d, strlen=%zu, capacity=%d",
          rc,
          actualLen,
          capacity);
      if (actualLen >= static_cast<size_t>(capacity - 1) && capacity < kMaxCapacity) {
        capacity = kMaxCapacity;
        continue;
      }
      jsonResult.assign(out.data(), actualLen);
      succeeded = true;
      break;
    }
  }

  if (lang != nullptr) {
    env->ReleaseStringUTFChars(language, lang);
  }
  if (opts != nullptr) {
    env->ReleaseStringUTFChars(optionsJson, opts);
  }
  env->ReleaseByteArrayElements(rgb, pixels, JNI_ABORT);

  if (!succeeded) {
    throwJavaException(
        env,
        "java/lang/IllegalStateException",
        errorMessage.empty() ? "Mirage inference failed." : errorMessage);
    return nullptr;
  }

  return env->NewStringUTF(jsonResult.c_str());
#endif
}
