package com.example.autosubtitle;

/** Linux/Android kernel HWCAP, not unreliable /proc/cpuinfo text or phone-name guesses. */
final class NativeCpu {
    static long capabilities() {
        System.loadLibrary("caption_cpu");
        return readCapabilities();
    }
    private static native long readCapabilities();
    static String libraryName(boolean forcePortable, long capabilities) {
        // AArch64 Linux UAPI: FPHP bit 9, ASIMDHP bit 10. Need both, not just scalar half.
        long required = (1L << 9) | (1L << 10);
        return !forcePortable && (capabilities & required) == required
                ? "caption_whisper_fp16" : "caption_whisper";
    }
}
