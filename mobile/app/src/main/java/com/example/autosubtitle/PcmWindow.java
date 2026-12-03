package com.example.autosubtitle;

import java.util.Arrays;

/** Streaming mono resampler and bounded, overlapping 30-second inference windows. */
final class PcmWindow {
    interface Consumer { void accept(float[] samples, double offsetSeconds, boolean last) throws Exception; }
    static final int RATE = 16000, WINDOW = 30 * RATE, OVERLAP = RATE;
    private final Consumer consumer;
    private final int window;
    private final float[] buffer;
    private int used;
    private long emitted, inputFrame = -1;
    private double nextOutput, ratio, firstTimestamp;
    private float previous;
    private boolean hasNewAudio, started;
    PcmWindow(Consumer consumer) { this(consumer, 30); }
    PcmWindow(Consumer consumer, int seconds) {
        if (seconds < 5 || seconds > 30) throw new IllegalArgumentException("Window must be 5–30 seconds");
        this.consumer = consumer; this.window = seconds * RATE; this.buffer = new float[window];
    }
    void configure(int sampleRate, double timestamp) {
        if (started) throw new IllegalStateException("Audio format changed mid-stream.");
        if (sampleRate < 8000 || sampleRate > 192000) throw new IllegalArgumentException("Unsupported audio sample rate.");
        ratio = sampleRate / (double) RATE;
        firstTimestamp = Math.max(0, timestamp);
        started = true;
    }
    void add(float sample) throws Exception {
        if (!started) throw new IllegalStateException("Audio format not configured.");
        if (Float.isNaN(sample) || Float.isInfinite(sample)) sample = 0;
        sample = Math.max(-1, Math.min(1, sample));
        inputFrame++;
        if (inputFrame == 0) {
            previous = sample;
            put(sample); nextOutput = ratio; return;
        }
        while (nextOutput <= inputFrame) {
            double fraction = nextOutput - (inputFrame - 1);
            put((float) (previous + (sample - previous) * fraction));
            nextOutput += ratio;
        }
        previous = sample;
    }
    private void put(float sample) throws Exception {
        buffer[used++] = sample;
        hasNewAudio = true;
        if (used == window) {
            consumer.accept(Arrays.copyOf(buffer, used), firstTimestamp + emitted / (double) RATE, false);
            System.arraycopy(buffer, window - OVERLAP, buffer, 0, OVERLAP);
            used = OVERLAP;
            emitted += window - OVERLAP;
            hasNewAudio = false;
        }
    }
    void finish() throws Exception {
        if (hasNewAudio && used > 0) consumer.accept(Arrays.copyOf(buffer, used), firstTimestamp + emitted / (double) RATE, true);
        used = 0;
    }
}
