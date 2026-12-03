package com.example.autosubtitle;

/** Linux/Android kernel HWCAP, not unreliable /proc/cpuinfo text or phone-name guesses. */
final class NativeCpu {
    static long capabilities() {
        System.loadLibrary("caption_cpu");
        return readCapabilities();
    }
    static long capabilities2() {
        System.loadLibrary("caption_cpu");
        return readCapabilities2();
    }
    private static native long readCapabilities();
    private static native long readCapabilities2();
    static String libraryName(boolean forcePortable, boolean fp16Only, long caps, long caps2) {
        String base = libraryName(forcePortable, caps);
        if (!fp16Only && base.endsWith("_fp16") && (caps & (1L << 20)) != 0 && (caps2 & (1L << 13)) != 0)
            return "caption_whisper_i8mm";
        return base;
    }
    static String libraryName(boolean forcePortable, long capabilities) {
        // AArch64 Linux UAPI: FPHP bit 9, ASIMDHP bit 10. Need both, not just scalar half.
        long required = (1L << 9) | (1L << 10);
        return !forcePortable && (capabilities & required) == required
                ? "caption_whisper_fp16" : "caption_whisper";
    }
}
