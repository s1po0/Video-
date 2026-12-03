package com.example.autosubtitle;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Durable, single local-file job. All access is serialized with AtomicFile's backup recovery. */
final class JobCheckpoint {
    final Uri media;
    final String model, name;
    String language;
    final boolean precise, turbo;
    double nextSeconds, duration;
    boolean completed;
    final CaptionFiles.Collector collector = new CaptionFiles.Collector();
    JobCheckpoint(Uri media, String model, String language, String name, boolean precise) {
        this(media, model, language, name, precise, false);
    }
    JobCheckpoint(Uri media, String model, String language, String name, boolean precise, boolean turbo) {
        if (media == null || !("content".equals(media.getScheme()) || "file".equals(media.getScheme())))
            throw new IllegalArgumentException("Select a local video or audio document.");
        if (!("base".equals(model) || "tiny".equals(model))) throw new IllegalArgumentException("Invalid model.");
        this.media = media; this.model = model; this.language = language;
        this.name = name == null ? "video" : name; this.precise = precise && !turbo; this.turbo = turbo;
    }
    private static AtomicFile store(Context context) { return new AtomicFile(new File(context.getFilesDir(), "caption-checkpoint.json")); }
    static synchronized boolean exists(Context context) {
        File file = store(context).getBaseFile();
        return file.isFile() || new File(file + ".bak").isFile();
    }
    static synchronized void clear(Context context) { store(context).delete(); }
    synchronized void save(Context context) throws Exception {
        JSONObject json = new JSONObject().put("media", media.toString()).put("model", model)
                .put("language", language).put("name", name).put("precise", precise).put("turbo", turbo)
                .put("completed", completed).put("next", nextSeconds).put("duration", duration).put("cues", cues());
        synchronized (JobCheckpoint.class) {
            AtomicFile file = store(context); FileOutputStream out = null;
            try {
                out = file.startWrite(); out.write(json.toString().getBytes(StandardCharsets.UTF_8)); file.finishWrite(out);
            } catch (Exception e) { if (out != null) file.failWrite(out); throw e; }
        }
    }
    private JSONArray cues() throws JSONException {
        JSONArray array = new JSONArray();
        for (CaptionFiles.Cue c : collector.cues)
            array.put(new JSONObject().put("start", c.start).put("end", c.end).put("text", c.text));
        return array;
    }
    static synchronized JobCheckpoint read(Context context) throws Exception {
        try (InputStream in = store(context).openRead()) {
            JSONObject json = new JSONObject(LocalJobs.read(in));
            JobCheckpoint job = new JobCheckpoint(Uri.parse(json.getString("media")), json.getString("model"),
                    json.getString("language"), json.optString("name", "video"), json.optBoolean("precise", false), json.optBoolean("turbo", false));
            job.completed = json.optBoolean("completed", false);
            job.nextSeconds = json.getDouble("next"); job.duration = json.getDouble("duration");
            if (!Double.isFinite(job.nextSeconds) || !Double.isFinite(job.duration) || job.nextSeconds < 0 || job.duration < 0)
                throw new IOException("Invalid saved checkpoint. Reset and choose your file again.");
            JSONArray array = json.getJSONArray("cues"); double end = 0;
            for (int i = 0; i < array.length(); i++) {
                JSONObject cue = array.getJSONObject(i);
                double a = cue.getDouble("start"), b = cue.getDouble("end");
                if (!Double.isFinite(a) || !Double.isFinite(b) || a < end || b <= a)
                    throw new IOException("Invalid saved caption timeline.");
                job.collector.cues.add(new CaptionFiles.Cue(a, b, cue.getString("text"))); end = b;
            }
            return job;
        }
    }
}
