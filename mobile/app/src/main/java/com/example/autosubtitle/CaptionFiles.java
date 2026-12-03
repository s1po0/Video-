package com.example.autosubtitle;

import android.content.Context;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class CaptionFiles {
    static final class Cue {
        double start, end;
        String text;
        Cue(double start, double end, String text) { this.start = start; this.end = end; this.text = text; }
    }
    static final class Collector {
        final List<Cue> cues = new ArrayList<>();
        void append(WhisperBridge.Segment[] segments, double offset, double duration) {
            for (WhisperBridge.Segment segment : segments) {
                double start = Math.max(offset, offset + segment.start);
                double end = Math.min(offset + duration, offset + segment.end);
                String text = clean(segment.text);
                if (text.isEmpty() || !Double.isFinite(start) || !Double.isFinite(end) || end <= start) continue;
                if (!cues.isEmpty()) {
                    Cue last = cues.get(cues.size() - 1);
                    if (start < last.end + .15 && clean(last.text).equals(text)) continue;
                    // The 1-second audio overlap is decoded twice, never create overlapping cues.
                    start = Math.max(start, last.end);
                    if (end <= start) continue;
                }
                List<String> lines = lines(text);
                int groups = (lines.size() + 1) / 2;
                for (int g = 0; g < groups; g++) {
                    String part = lines.get(g * 2);
                    if (g * 2 + 1 < lines.size()) part += "\n" + lines.get(g * 2 + 1);
                    double a = start + (end - start) * g / groups, b = start + (end - start) * (g + 1) / groups;
                    int holds = Math.max(1, (int) Math.ceil((b - a) / 7));
                    for (int h = 0; h < holds; h++) cues.add(new Cue(a + (b - a) * h / holds, a + (b - a) * (h + 1) / holds, part));
                }
            }
        }
    }
    static String clean(String text) { return text == null ? "" : text.replaceAll("\\s+", " ").trim(); }
    static List<String> lines(String text) {
        List<String> out = new ArrayList<>(); String current = "";
        for (String word : clean(text).split(" ")) {
            while (word.codePointCount(0, word.length()) > 42) {
                if (!current.isEmpty()) { out.add(current); current = ""; }
                int cut = word.offsetByCodePoints(0, 42);
                out.add(word.substring(0, cut)); word = word.substring(cut);
            }
            if (word.isEmpty()) continue;
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (candidate.codePointCount(0, candidate.length()) > 42) { out.add(current); current = word; }
            else current = candidate;
        }
        if (!current.isEmpty()) out.add(current);
        return out;
    }
    static String timestamp(double seconds, char separator) {
        long ms = Math.max(0, Math.round(seconds * 1000));
        return String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d", ms / 3600000, ms / 60000 % 60,
                ms / 1000 % 60, separator, ms % 1000);
    }
    static File directory(Context context, String id) {
        if (id == null || !id.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("Invalid saved caption ID.");
        return new File(new File(context.getFilesDir(), "results"), id);
    }
    static File output(Context context, String id, String extension) {
        if (!Arrays.asList("srt", "vtt", "json").contains(extension)) throw new IllegalArgumentException("Invalid format.");
        return new File(directory(context, id), "captions." + extension);
    }
    static JSONObject read(Context context, String id) throws Exception {
        try (InputStream in = new FileInputStream(output(context, id, "json"))) { return new JSONObject(LocalJobs.read(in)); }
    }
    static String save(Context context, List<Cue> cues, Uri media, String name, String model, String language) throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "");
        File dir = directory(context, id);
        if (!dir.mkdirs()) throw new IOException("Cannot create caption output folder.");
        JSONArray array = new JSONArray();
        try (Writer srt = writer(output(context, id, "srt")); Writer vtt = writer(output(context, id, "vtt"))) {
            vtt.write("WEBVTT\n\n");
            int i = 0;
            for (Cue cue : cues) {
                // Drop sub-millisecond/invalid cues rather than exporting equal timestamps.
                if (Math.round(cue.end * 1000) <= Math.round(cue.start * 1000)) continue;
                array.put(new JSONObject().put("start", cue.start).put("end", cue.end).put("text", cue.text));
                srt.write(++i + "\n" + timestamp(cue.start, ',') + " --> " + timestamp(cue.end, ',') + "\n" + cue.text + "\n\n");
                String safe = cue.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
                vtt.write(timestamp(cue.start, '.') + " --> " + timestamp(cue.end, '.') + "\n" + safe + "\n\n");
            }
        }
        JSONObject json = new JSONObject().put("cues", array).put("media_uri", media.toString()).put("name", name)
                .put("meta", new JSONObject().put("engine", "whisper.cpp (on-device)").put("model", model)
                        .put("language", language).put("task", "transcribe").put("uploaded", false));
        try (Writer out = writer(output(context, id, "json"))) { out.write(json.toString()); }
        return id;
    }
    private static Writer writer(File file) throws IOException {
        return new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));
    }
}
