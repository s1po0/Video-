package com.example.autosubtitle;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Small crash-safe job journal. An interrupted native job is not silently restarted. */
final class LocalJobs {
    static final class State {
        final String stage, detail, result;
        final int percent;
        final long version;
        State(String stage, int percent, String detail, String result, long version) {
            this.stage = stage; this.percent = percent; this.detail = detail; this.result = result; this.version = version;
        }
        boolean active() { return !(stage.equals("idle") || stage.equals("done") || stage.equals("error") || stage.equals("cancelled")); }
    }
    private static volatile State state = new State("idle", 0, "", null, 0);
    private static AtomicFile journal;
    private static long lastPersist;
    static synchronized void initialize(Context context) {
        if (journal != null) return;
        journal = new AtomicFile(new File(context.getFilesDir(), "local-job.json"));
        try (InputStream in = journal.openRead()) {
            JSONObject json = new JSONObject(read(in));
            state = new State(json.getString("stage"), json.optInt("percent"), json.optString("detail"),
                    json.optString("result", null), 1);
            if (state.active()) publish("error", state.percent,
                    "Processing was interrupted by Android or a restart. Your file is unchanged; tap Resume to continue from the last saved chunk.", null);
        } catch (Exception ignored) { }
    }
    static State get() { return state; }
    static synchronized void reset() {
        if (state.active()) throw new IllegalStateException("Stop processing before resetting.");
        if (journal != null) journal.delete();
        state = new State("idle", 0, "", null, state.version + 1);
    }
    static synchronized void publish(String stage, int percent, String detail, String result) {
        boolean progressOnly = stage.equals(state.stage) && stage.equals("transcribing");
        if (progressOnly) percent = Math.max(percent, state.percent);
        state = new State(stage, percent, detail, result, state.version + 1);
        if (journal == null) return;
        // The UI polls in-memory state. Do not fsync the main thread every second.
        long now = android.os.SystemClock.elapsedRealtime();
        if (progressOnly && now - lastPersist < 15000) return;
        lastPersist = now;
        FileOutputStream out = null;
        try {
            JSONObject json = new JSONObject().put("stage", stage).put("percent", percent).put("detail", detail);
            if (result != null) json.put("result", result);
            out = journal.startWrite();
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            journal.finishWrite(out);
        } catch (Exception e) { if (out != null) journal.failWrite(out); }
    }
    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int n;
        while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
