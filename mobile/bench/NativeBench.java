package com.example.autosubtitle;

import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Uses the SAME production Java bridge and JNI DSOs, in separate JVMs per ISA. */
public final class NativeBench {
    public static void main(String[] args) throws Exception {
        boolean portable = Boolean.getBoolean("autosubtitle.portable");
        String expected = portable ? "portable CPU" : "ARM NEON FP16";
        if (!WhisperBridge.BACKEND.equals(expected)) throw new AssertionError("Expected " + expected + ", got " + WhisperBridge.BACKEND);
        byte[] wav = Files.readAllBytes(Paths.get(args[1]));
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        int data = -1, size = 0;
        for (int p = 12; p + 8 <= wav.length;) {
            int length = b.getInt(p + 4);
            if (length < 0 || (long) p + 8 + length > wav.length) throw new AssertionError("Invalid WAV");
            String kind = new String(wav, p, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if (kind.equals("fmt ") && (b.getShort(p + 8) != 1 || b.getShort(p + 10) != 1 || b.getInt(p + 12) != 16000 || b.getShort(p + 22) != 16))
                throw new AssertionError("Expected PCM16 mono 16kHz fixture");
            if (kind.equals("data")) { data = p + 8; size = length; break; }
            p += 8 + length + (length & 1);
        }
        if (data < 0) throw new AssertionError("No WAV data");
        float[] pcm = new float[size / 2];
        for (int i = 0; i < pcm.length; i++) pcm[i] = b.getShort(data + i * 2) / 32768f;
        WhisperBridge.resetCancel();
        long engine = WhisperBridge.open(args[0]);
        double[] times = new double[3];
        try {
            for (int trial = -1; trial < 3; trial++) { // same warmup and three measured trials per ISA
                long before = System.nanoTime();
                WhisperBridge.Segment[] result = WhisperBridge.transcribeConfigured(engine, pcm, "en", 2, false);
                double elapsed = (System.nanoTime() - before) / 1e9;
                StringBuilder text = new StringBuilder();
                double end = 0;
                for (WhisperBridge.Segment segment : result) {
                    if (segment.start < end || segment.end <= segment.start) throw new AssertionError("Invalid timestamps");
                    end = segment.end; text.append(segment.text).append(' ');
                }
                String actual = text.toString().toLowerCase(Locale.ROOT);
                if (!actual.contains("ask") || !actual.contains("country")) throw new AssertionError(actual);
                if (trial >= 0) times[trial] = elapsed;
            }
        } finally { WhisperBridge.close(engine); }
        Arrays.sort(times);
        double rtf = times[1] / (pcm.length / 16000.0);
        String report = String.format(Locale.ROOT, "ARM_BENCH model=%s backend=%s median_seconds=%.3f RTF=%.3f threads=2 trials=3 audio_seconds=%.3f",
                Paths.get(args[0]).getFileName(), WhisperBridge.BACKEND, times[1], rtf, pcm.length / 16000.0);
        System.out.println(report);
        System.out.println("CPU_INFO " + WhisperBridge.systemInfo());
        Files.write(Paths.get(args[2]), (report + "\n" + WhisperBridge.systemInfo() + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
