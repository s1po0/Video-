package com.example.autosubtitle;

/** Single-worker JNI API; close only after transcribe returns. Cancellation has no handle race. */
final class WhisperBridge {
    static final String BACKEND;
    static {
        String selected = NativeCpu.libraryName(Boolean.getBoolean("autosubtitle.portable"), Boolean.getBoolean("autosubtitle.fp16Only"),
                NativeCpu.capabilities(), NativeCpu.capabilities2());
        String description;
        try {
            System.loadLibrary(selected);
            description = selected.endsWith("_i8mm") ? "ARM FP16 + DOTPROD + I8MM" :
                    selected.endsWith("_fp16") ? "ARM NEON FP16" : "portable CPU";
        } catch (UnsatisfiedLinkError e) {
            if (selected.equals("caption_whisper")) throw e;
            try {
                if (!selected.endsWith("_i8mm")) throw e;
                System.loadLibrary("caption_whisper_fp16");
                description = "ARM NEON FP16 (I8MM unavailable)";
            } catch (UnsatisfiedLinkError fallback) {
                System.loadLibrary("caption_whisper");
                description = "portable CPU (accelerated library unavailable)";
            }
        }
        BACKEND = description;
    }
    static native String systemInfo();
    static final class Segment {
        final double start, end;
        final String text;
        Segment(double start, double end, String text) { this.start = start; this.end = end; this.text = text; }
    }
    static native long open(String model);
    static native void close(long handle);
    static native void resetCancel();
    static native void cancel();
    static native int progress(long handle);
    static native String language(long handle);
    static Segment[] transcribe(long handle, float[] samples, String language, int threads) {
        return transcribeConfigured(handle, samples, language, threads, true);
    }
    static Segment[] transcribeConfigured(long handle, float[] samples, String language, int threads, boolean precise) {
        return transcribeMode(handle, samples, language, threads, precise, false);
    }
    static native Segment[] transcribeMode(long handle, float[] samples, String language, int threads, boolean precise, boolean turbo);
}
