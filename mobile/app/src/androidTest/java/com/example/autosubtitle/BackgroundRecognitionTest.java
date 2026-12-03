package com.example.autosubtitle;

import android.content.*;
import android.net.Uri;
import android.os.SystemClock;
import androidx.core.content.ContextCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.Locale;
import static org.junit.Assert.*;

/** Actual foreground-service inference after destroying its Activity; no mocked engine. */
@RunWith(AndroidJUnit4.class)
public class BackgroundRecognitionTest {
    @Test public void fastServiceFinishesWithoutActivityAndCompletedJobCanResume() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context test = InstrumentationRegistry.getInstrumentation().getContext();
        LocalJobs.initialize(app);
        File sample = new File(app.getCacheDir(), "background-jfk.wav");
        try (InputStream in = test.getAssets().open("jfk.wav"); OutputStream out = new FileOutputStream(sample)) {
            byte[] b = new byte[8192]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n);
        }
        File source = new File(app.getExternalFilesDir(null), "ggml-tiny.bin");
        new ModelFiles(app).prepare("tiny", Uri.fromFile(source), () -> false, (s, p) -> {});
        long began = SystemClock.elapsedRealtime();
        try {
            launchAndLeave(new Intent(app, LocalCaptionService.class).setAction(LocalCaptionService.GENERATE)
                    .setData(Uri.fromFile(sample)).putExtra("model", "tiny").putExtra("language", "en")
                    .putExtra("name", "background-jfk.wav").putExtra("precise", false));
            LocalJobs.State done = awaitDone();
            String text = CaptionFiles.read(app, done.result).getJSONArray("cues").toString().toLowerCase(Locale.ROOT);
            assertTrue(text, text.contains("country")); assertTrue(text, text.contains("ask"));
            assertFalse(JobCheckpoint.exists(app));
            System.out.println("FAST_BACKGROUND_JFK_ELAPSED_MS=" + (SystemClock.elapsedRealtime() - began));

            // Restore a partially completed job: keep prior cues and decode only the tail.
            JobCheckpoint partial = new JobCheckpoint(Uri.fromFile(sample), "tiny", "en", "partial", false);
            partial.collector.cues.add(new CaptionFiles.Cue(0, 5, "preserved prefix"));
            partial.nextSeconds = 5; partial.duration = 11; partial.save(app);
            launchAndLeave(new Intent(app, LocalCaptionService.class).setAction(LocalCaptionService.RESUME));
            done = awaitDone();
            text = CaptionFiles.read(app, done.result).getJSONArray("cues").toString().toLowerCase(Locale.ROOT);
            assertTrue(text, text.contains("preserved prefix"));
            assertTrue("Resume must decode the remaining speech: " + text, text.contains("country"));

            // Simulate death after the final durable audio checkpoint, before final export.
            JobCheckpoint job = new JobCheckpoint(Uri.fromFile(sample), "tiny", "en", "restored", false);
            job.collector.cues.add(new CaptionFiles.Cue(0, 2, "durable caption"));
            job.nextSeconds = 11; job.duration = 11; job.completed = true; job.save(app);
            launchAndLeave(new Intent(app, LocalCaptionService.class).setAction(LocalCaptionService.RESUME));
            done = awaitDone();
            assertTrue(CaptionFiles.read(app, done.result).getJSONArray("cues").toString().contains("durable caption"));
            assertFalse(JobCheckpoint.exists(app));
        } finally {
            if (LocalJobs.get().active()) {
                app.startService(new Intent(app, LocalCaptionService.class).setAction(LocalCaptionService.CANCEL));
                long until = SystemClock.elapsedRealtime() + 30000;
                while (LocalJobs.get().active() && SystemClock.elapsedRealtime() < until) SystemClock.sleep(50);
            }
            JobCheckpoint.clear(app);
        }
    }
    private static void launchAndLeave(Intent intent) {
        LocalJobs.reset();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                ContextCompat.startForegroundService(activity, intent);
                // Go Home while the service is active, then destroy the Activity on close.
                activity.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            });
        }
    }
    private static LocalJobs.State awaitDone() {
        long until = SystemClock.elapsedRealtime() + 180000;
        // Service startup is dispatched on the main thread; wait for a NEW state.
        while (SystemClock.elapsedRealtime() < until) {
            LocalJobs.State state = LocalJobs.get();
            if (state.stage.equals("done") && state.result != null) return state;
            if (state.stage.equals("error") || state.stage.equals("cancelled")) fail(state.stage + ": " + state.detail);
            SystemClock.sleep(50);
        }
        throw new AssertionError("Foreground job did not finish: " + LocalJobs.get().stage);
    }
}
