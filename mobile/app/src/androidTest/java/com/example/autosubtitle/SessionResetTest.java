package com.example.autosubtitle;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

/** Exercises the actual Reset button/dialog and reopening, not just a source-code assertion. */
@RunWith(AndroidJUnit4.class)
public class SessionResetTest {
    @Test public void resetClearsCaptionsAndSelectionButPreservesModelsAndExports() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LocalJobs.initialize(app);
        File model = new File(app.getFilesDir(), "models/reset-protected.marker");
        model.getParentFile().mkdirs(); write(model, "model-keep");
        File original = new File(app.getCacheDir(), "reset-original.mp4"); write(original, "source-keep");
        File exported = new File(app.getExternalFilesDir(null), "reset-exported.srt"); write(exported, "export-keep");
        String id = CaptionFiles.save(app, Collections.singletonList(new CaptionFiles.Cue(0, 2, "Old caption")),
                Uri.fromFile(original), "reset-original.mp4", "tiny", "en");
        SharedPreferences prefs = app.getSharedPreferences("local_captions", Context.MODE_PRIVATE);
        assertTrue(prefs.edit().putString("last_result", id).putString("media", Uri.fromFile(original).toString())
                .putString("name", original.getName()).putString("export_id", id).putString("export_extension", "srt")
                .putInt("model", 1).putInt("language", 3).commit());
        LocalJobs.publish("done", 100, app.getString(R.string.done), id);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            awaitRows(scenario, 1);
            scenario.onActivity(activity -> {
                assertEquals(Color.WHITE, ((Button) activity.findViewById(R.id.pickFile)).getCurrentTextColor());
                assertEquals(activity.getString(R.string.done), ((TextView) activity.findViewById(R.id.status)).getText().toString());
            });
            onView(withId(R.id.resetSession)).perform(scrollTo(), click());
            onView(withText(R.string.reset_confirm)).perform(click());
            awaitRows(scenario, 0);
            assertFalse(prefs.contains("last_result")); assertFalse(prefs.contains("media"));
            assertFalse(prefs.contains("name")); assertFalse(prefs.contains("export_id"));
            assertFalse(prefs.contains("export_extension"));
            assertEquals(1, prefs.getInt("model", -1)); assertEquals(3, prefs.getInt("language", -1));
            assertEquals("idle", LocalJobs.get().stage); assertNull(LocalJobs.get().result);
            assertFalse(CaptionFiles.directory(app, id).exists());
            assertEquals(10, model.length()); assertEquals(11, original.length()); assertEquals(11, exported.length());
            scenario.onActivity(activity -> {
                assertEquals(0, ((ProgressBar) activity.findViewById(R.id.progress)).getProgress());
                assertEquals(View.GONE, activity.findViewById(R.id.playVideo).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.copyStatus).getVisibility());
                assertEquals(0, ((LinearLayout) activity.findViewById(R.id.downloads)).getChildCount());
                assertEquals(activity.getString(R.string.no_file), ((TextView) activity.findViewById(R.id.fileName)).getText().toString());
                assertEquals(activity.getString(R.string.ready_to_start), ((TextView) activity.findViewById(R.id.status)).getText().toString());
            });
            scenario.recreate(); awaitRows(scenario, 0);
            scenario.onActivity(activity -> assertEquals(View.GONE, activity.findViewById(R.id.playVideo).getVisibility()));
        } finally { model.delete(); original.delete(); exported.delete(); }
    }
    @Test public void resetCannotRaceAnActiveJob() {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LocalJobs.initialize(app);
        LocalJobs.publish("transcribing", 40, "tiny", null);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                assertFalse(activity.findViewById(R.id.resetSession).isEnabled());
                assertTrue(activity.findViewById(R.id.cancelJob).isEnabled());
            });
            try { SessionReset.clear(app); fail("Reset must reject active processing"); }
            catch (IllegalStateException expected) { assertTrue(LocalJobs.get().active()); }
            catch (IOException unexpected) { throw new AssertionError(unexpected); }
        } finally { LocalJobs.publish("cancelled", 0, "", null); LocalJobs.reset(); }
    }
    private static void write(File file, String text) throws IOException {
        try (OutputStream out = new FileOutputStream(file)) { out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
    }
    private static void awaitRows(ActivityScenario<MainActivity> scenario, int count) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        scenario.onActivity(activity -> {
            Handler handler = new Handler(Looper.getMainLooper());
            long deadline = SystemClock.elapsedRealtime() + 10000;
            handler.post(new Runnable() {
                @Override public void run() {
                    RecyclerView list = activity.findViewById(R.id.cueList);
                    if (list.getAdapter().getItemCount() == count && activity.findViewById(R.id.resetSession).isEnabled()) {
                        latch.countDown(); return;
                    }
                    if (SystemClock.elapsedRealtime() >= deadline) {
                        failure.set(new AssertionError("Timed out waiting for caption rows=" + count)); latch.countDown();
                    } else handler.postDelayed(this, 50);
                }
            });
        });
        assertTrue("UI callback did not finish", latch.await(12, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError(failure.get());
    }
}
