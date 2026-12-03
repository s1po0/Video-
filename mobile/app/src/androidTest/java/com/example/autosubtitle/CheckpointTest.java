package com.example.autosubtitle;

import android.content.Context;
import android.net.Uri;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CheckpointTest {
    @Test public void checkpointRoundTripAndReset() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LocalJobs.initialize(app);
        assertFalse(LocalJobs.get().active());
        try {
            JobCheckpoint job = new JobCheckpoint(Uri.parse("content://test/film"), "tiny", "ar", "film", false);
            job.duration = 120; job.nextSeconds = 29;
            job.collector.append(new WhisperBridge.Segment[]{new WhisperBridge.Segment(1, 4, "hello")}, 0, 30);
            job.save(app);
            assertTrue(JobCheckpoint.exists(app));
            JobCheckpoint restored = JobCheckpoint.read(app);
            assertEquals(29, restored.nextSeconds, .0001);
            assertEquals("ar", restored.language); assertFalse(restored.precise);
            assertFalse(restored.completed); assertEquals(1, restored.collector.cues.size());
            restored.collector.append(new WhisperBridge.Segment[]{new WhisperBridge.Segment(0, 2, "world")}, 29, 30);
            restored.completed = true; restored.save(app);
            assertTrue(JobCheckpoint.read(app).completed);
            assertEquals(2, JobCheckpoint.read(app).collector.cues.size());
            JobCheckpoint turbo = new JobCheckpoint(restored.media, "tiny", "en", "turbo", true, true);
            turbo.save(app);
            assertTrue(JobCheckpoint.read(app).turbo);
            assertFalse(JobCheckpoint.read(app).precise);
            SessionReset.clear(app);
            assertFalse(JobCheckpoint.exists(app));
        } finally { JobCheckpoint.clear(app); }
    }

    @Test public void decoderResumesAtRequestedTimestamp() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context test = InstrumentationRegistry.getInstrumentation().getContext();
        File sample = new File(app.getCacheDir(), "resume-jfk.wav");
        try (InputStream in = test.getAssets().open("jfk.wav"); OutputStream out = new FileOutputStream(sample)) {
            byte[] b = new byte[8192]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n);
        }
        final double[] first = {-1}, total = {0};
        AudioDecoder.decode(app, Uri.fromFile(sample), 5, () -> false, seconds -> assertTrue(seconds > 5),
                (samples, offset, last) -> { if (first[0] < 0) first[0] = offset; total[0] += samples.length / 16000.0; });
        assertEquals(5, first[0], .002);
        assertTrue(total[0] > 2); assertTrue(total[0] < 7);
    }
}
