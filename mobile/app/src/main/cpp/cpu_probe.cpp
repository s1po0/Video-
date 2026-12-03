#include <jni.h>
#if defined(__aarch64__) && defined(__linux__)
#include <sys/auxv.h>
#endif

// Compiled WITHOUT optional ISA flags. Never run FP16 instructions to test support.
extern "C" JNIEXPORT jlong JNICALL
Java_com_example_autosubtitle_NativeCpu_readCapabilities(JNIEnv *, jclass) {
#if defined(__aarch64__) && defined(__linux__)
    return static_cast<jlong>(getauxval(AT_HWCAP));
#else
    return 0;
#endif
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_autosubtitle_NativeCpu_readCapabilities2(JNIEnv *, jclass) {
#if defined(__aarch64__) && defined(__linux__)
    return static_cast<jlong>(getauxval(AT_HWCAP2));
#else
    return 0;
#endif
}
