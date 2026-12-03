package com.example.autosubtitle;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import okhttp3.*;

/** Only this class uses the network. Media is never uploaded. */
final class ModelFiles {
    // Official whisper.cpp v1.8.3 models/README.md checksums (legacy SHA-1).
    static final String[] IDS = {"base", "tiny"};
    static final String[] HASHES = {"465707469ff3a37a2b9b8d8f89f2f99de7299dac", "bd577a113a864445d4c299885e0cb97d4ba92b5f"};
    interface Progress { void update(String stage, int percent); }
    private final Context context;
    private volatile Call call;
    private final OkHttpClient http = new OkHttpClient.Builder().connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS).build();
    ModelFiles(Context context) { this.context = context.getApplicationContext(); }
    private int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        throw new IllegalArgumentException("Unknown speech model.");
    }
    File file(String id) { index(id); return new File(new File(context.getFilesDir(), "models"), "ggml-" + id + ".bin"); }
    boolean ready(String id) {
        File model = file(id), mark = new File(model + ".verified");
        try {
            return model.isFile() && mark.isFile() && readSmall(mark).equals(HASHES[index(id)] + ":" + model.length());
        } catch (Exception e) { return false; }
    }
    private String readSmall(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            byte[] b = new byte[200];
            int n = in.read(b);
            return n < 0 ? "" : new String(b, 0, n, StandardCharsets.UTF_8);
        }
    }
    void cancel() { Call c = call; if (c != null) c.cancel(); }
    private void check(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) throw new CancellationException("Cancelled");
    }
    void verify(String id, BooleanSupplier cancelled) throws Exception {
        File model = file(id);
        if (!digest(model, cancelled).equals(HASHES[index(id)])) {
            new File(model + ".verified").delete();
            throw new IOException("Model checksum failed. Download or import the official model again.");
        }
    }
    private String digest(File file, BooleanSupplier cancelled) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        try (InputStream in = new FileInputStream(file)) {
            byte[] b = new byte[131072]; int n;
            while ((n = in.read(b)) != -1) { check(cancelled); digest.update(b, 0, n); }
        }
        StringBuilder out = new StringBuilder();
        for (byte b : digest.digest()) out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
    File prepare(String id, Uri imported, BooleanSupplier cancelled, Progress progress) throws Exception {
        File destination = file(id);
        if (imported == null && ready(id)) {
            progress.update("verifying", 0); verify(id, cancelled); return destination;
        }
        File dir = destination.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create model folder.");
        long required = id.equals("base") ? 180L * 1024 * 1024 : 100L * 1024 * 1024;
        if (dir.getUsableSpace() < required + 32L * 1024 * 1024)
            throw new IOException("Free at least 220 MB of phone storage before downloading a model.");
        File part = new File(destination + ".part");
        if (imported != null) {
            try (InputStream in = context.getContentResolver().openInputStream(imported);
                 OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new IOException("Cannot open the selected model file.");
                copy(in, out, 0, -1, required, cancelled, progress);
            }
        } else {
            long offset = part.isFile() ? part.length() : 0;
            Request.Builder request = new Request.Builder().url(
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-" + id + ".bin?download=true");
            if (offset > 0) request.header("Range", "bytes=" + offset + "-");
            call = http.newCall(request.build());
            try (Response response = call.execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    if (response.code() == 416) part.delete();
                    throw new IOException("Model download HTTP " + response.code() + ". Retry, or import the official .bin file.");
                }
                if (!response.request().url().isHttps()) throw new IOException("Refusing a non-HTTPS model download.");
                boolean append = offset > 0 && response.code() == 206;
                if (response.code() == 206 && !response.header("Content-Range", "").startsWith("bytes " + offset + "-")) {
                    part.delete(); throw new IOException("Invalid resumed download. Please retry.");
                }
                if (!append) offset = 0;
                long total = response.body().contentLength();
                if (total >= 0) total += offset;
                if (total > required) throw new IOException("Unexpected model size.");
                try (InputStream in = response.body().byteStream(); OutputStream out = new FileOutputStream(part, append)) {
                    copy(in, out, offset, total, required, cancelled, progress);
                }
            } finally { call = null; }
        }
        progress.update("verifying", 100);
        check(cancelled);
        if (!digest(part, cancelled).equals(HASHES[index(id)])) {
            part.delete(); throw new IOException("Downloaded file is incomplete or is not the official model. Please retry.");
        }
        check(cancelled);
        if (!part.renameTo(destination)) throw new IOException("Cannot save the verified model.");
        try (OutputStream out = new FileOutputStream(new File(destination + ".verified"))) {
            out.write((HASHES[index(id)] + ":" + destination.length()).getBytes(StandardCharsets.UTF_8));
        }
        return destination;
    }
    private void copy(InputStream in, OutputStream out, long current, long total, long limit,
                      BooleanSupplier cancelled, Progress progress) throws Exception {
        byte[] b = new byte[131072]; int n, last = -2;
        while ((n = in.read(b)) != -1) {
            check(cancelled); current += n;
            if (current > limit) throw new IOException("Unexpected model file size.");
            out.write(b, 0, n);
            int percent = total > 0 ? (int) (current * 100 / total) : -1;
            if (percent != last) { progress.update("downloading", percent); last = percent; }
        }
        if (total > 0 && current != total) throw new IOException("Download interrupted; retry to resume.");
    }
}
