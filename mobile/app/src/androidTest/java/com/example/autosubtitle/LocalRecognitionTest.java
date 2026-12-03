package com.example.autosubtitle;

import android.content.Context;
import android.net.Uri;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.JSONObject;
import java.io.*;
import java.util.Locale;
import static org.junit.Assert.*;

/** Real model + Android audio decoder + JNI + subtitle exports, not mock recognition. */
@RunWith(AndroidJUnit4.class)
public class LocalRecognitionTest {
    @Test public void transcribesKnownSpeechLocally() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context test = InstrumentationRegistry.getInstrumentation().getContext();
        File sample = new File(app.getCacheDir(), "jfk.wav");
        try (InputStream in = test.getAssets().open("jfk.wav"); OutputStream out = new FileOutputStream(sample)) {
            byte[] b = new byte[8192]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n);
        }
        File sourceModel = new File(app.getExternalFilesDir(null), "ggml-tiny.bin");
        assertTrue("CI must stage the actual tiny model", sourceModel.isFile());
        ModelFiles models = new ModelFiles(app);
        File model = models.prepare("tiny", Uri.fromFile(sourceModel), () -> false, (stage, percent) -> { });
        assertTrue(models.ready("tiny"));
        WhisperBridge.resetCancel();
        long handle = WhisperBridge.open(model.getAbsolutePath());
        assertNotEquals(0, handle);
        CaptionFiles.Collector collector = new CaptionFiles.Collector();
        try {
            AudioDecoder.decode(app, Uri.fromFile(sample), () -> false, seconds -> assertTrue(seconds > 5),
                    (samples, offset, last) -> collector.append(WhisperBridge.transcribe(handle, samples, "en", 2), offset, samples.length / 16000.0));
            StringBuilder transcript = new StringBuilder();
            double end = 0;
            for (CaptionFiles.Cue cue : collector.cues) {
                assertTrue(cue.start >= end); assertTrue(cue.end > cue.start);
                end = cue.end; transcript.append(cue.text).append(' ');
            }
            String text = transcript.toString().toLowerCase(Locale.ROOT);
            assertTrue("Expected actual JFK speech, got: " + text, text.contains("country"));
            assertTrue(text.contains("ask"));
            String id = CaptionFiles.save(app, collector.cues, Uri.fromFile(sample), "jfk.wav", "tiny", "en");
            JSONObject result = CaptionFiles.read(app, id);
            assertFalse(result.getJSONObject("meta").getBoolean("uploaded"));
            assertTrue(CaptionFiles.output(app, id, "srt").length() > 40);
            try (InputStream in = new FileInputStream(CaptionFiles.output(app, id, "vtt"))) {
                assertTrue(LocalJobs.read(in).startsWith("WEBVTT"));
            }
            WhisperBridge.cancel();
            try {
                WhisperBridge.transcribe(handle, new float[16000], "en", 1);
                fail("Cancellation must abort native recognition");
            } catch (IllegalStateException expected) { assertTrue(expected.getMessage().contains("Cancelled")); }
        } finally { WhisperBridge.close(handle); WhisperBridge.resetCancel(); }
    }
}
