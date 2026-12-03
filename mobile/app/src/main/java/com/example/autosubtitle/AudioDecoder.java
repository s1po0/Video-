package com.example.autosubtitle;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Android system audio decoder: no ffmpeg binary, no upload, no full-film PCM allocation. */
final class AudioDecoder {
    interface Duration { void found(double seconds); }
    static void decode(Context context, Uri uri, BooleanSupplier cancelled, Duration duration,
                       PcmWindow.Consumer consumer) throws Exception {
        decode(context, uri, 0, cancelled, duration, consumer);
    }
    static void decode(Context context, Uri uri, double resumeSeconds, BooleanSupplier cancelled,
                       Duration duration, PcmWindow.Consumer consumer) throws Exception {
        decode(context, uri, resumeSeconds, 30, cancelled, duration, consumer);
    }
    static void decode(Context context, Uri uri, double resumeSeconds, int windowSeconds, BooleanSupplier cancelled,
                       Duration duration, PcmWindow.Consumer consumer) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        boolean codecStarted = false;
        try {
            extractor.setDataSource(context, uri, null);
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                String mime = candidate.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(i); format = candidate; break;
                }
            }
            if (format == null) throw new IOException("No audio track found in this file.");
            duration.found(format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) / 1e6 : 0);
            if (resumeSeconds > 0) extractor.seekTo((long) (resumeSeconds * 1e6), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start(); codecStarted = true;
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding = AudioFormat.ENCODING_PCM_16BIT;
            boolean inputEnded = false, outputEnded = false, configured = false;
            PcmWindow window = new PcmWindow(consumer, windowSeconds);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long lastActivity = SystemClock.elapsedRealtime();
            while (!outputEnded) {
                if (cancelled.getAsBoolean()) throw new CancellationException("Cancelled");
                if (!inputEnded) {
                    int index = codec.dequeueInputBuffer(10000);
                    if (index >= 0) {
                        ByteBuffer input = codec.getInputBuffer(index);
                        if (input == null) throw new IOException("Decoder input unavailable.");
                        input.clear();
                        int size = extractor.readSampleData(input, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnded = true;
                        } else {
                            codec.queueInputBuffer(index, 0, size, Math.max(0, extractor.getSampleTime()), 0);
                            extractor.advance();
                        }
                        lastActivity = SystemClock.elapsedRealtime();
                    }
                }
                int index = codec.dequeueOutputBuffer(info, 10000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat output = codec.getOutputFormat();
                    int newRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    int newChannels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (configured && (newRate != rate || newChannels != channels))
                        throw new IOException("Changing audio format is unsupported. Convert this video to MP4/AAC first.");
                    rate = newRate; channels = newChannels;
                    encoding = output.containsKey(MediaFormat.KEY_PCM_ENCODING) ? output.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
                    lastActivity = SystemClock.elapsedRealtime();
                } else if (index >= 0) {
                    try {
                        ByteBuffer output = codec.getOutputBuffer(index);
                        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            if (output == null || channels < 1 || channels > 32) throw new IOException("Invalid decoded audio.");
                            output.position(info.offset); output.limit(info.offset + info.size);
                            output.order(ByteOrder.LITTLE_ENDIAN);
                            int bytes = encoding == AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2;
                            if (encoding != AudioFormat.ENCODING_PCM_FLOAT && encoding != AudioFormat.ENCODING_PCM_16BIT)
                                throw new IOException("Unsupported decoder PCM format.");
                            int frame = 0;
                            while (output.remaining() >= channels * bytes) {
                                double time = info.presentationTimeUs / 1e6 + frame++ / (double) rate;
                                if (time + 0.5 / rate < resumeSeconds) {
                                    output.position(output.position() + channels * bytes); continue;
                                }
                                if (!configured) { window.configure(rate, time); configured = true; }
                                float mono = 0;
                                for (int c = 0; c < channels; c++) mono += bytes == 4 ? output.getFloat() : output.getShort() / 32768f;
                                window.add(mono / channels);
                            }
                        }
                        outputEnded = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    } finally { codec.releaseOutputBuffer(index, false); }
                    // Inference can take minutes inside window.add; reset the stall clock afterwards.
                    lastActivity = SystemClock.elapsedRealtime();
                }
                if (SystemClock.elapsedRealtime() - lastActivity > 30000)
                    throw new IOException("Audio decoder stalled. Try an MP4/AAC or WAV file.");
            }
            if (!configured) throw new IOException("The audio track contains no decoded samples.");
            window.finish();
        } finally {
            if (codec != null) {
                try { if (codecStarted) codec.stop(); } finally { codec.release(); }
            }
            extractor.release();
        }
    }
}
