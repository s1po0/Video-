package com.example.autosubtitle;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;

/** Native Android client. Recognition is on your configured server, not on-device. */
public class MainActivity extends AppCompatActivity {
    private static final int PICK_FILE = 1, SAVE_FILE = 2;
    private static final String[] LANGUAGES = {"خۆکار / Auto-detect", "English", "العربية", "فارسی",
            "Türkçe", "Deutsch", "Français", "Español", "Italiano", "Português"};
    private static final String[] CODES = {"auto", "en", "ar", "fa", "tr", "de", "fr", "es", "it", "pt"};
    private static final String[] MODELS = {"tiny", "base", "small", "medium", "large", "turbo"};
    private static final String[] FORMATS = {"SRT + VTT + JSON", "SRT", "VTT", "JSON"};
    private static final String[] FORMAT_CODES = {"both", "srt", "vtt", "json"};
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.MINUTES).build();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::pollJob;
    private SharedPreferences prefs;
    private EditText serverView;
    private TextView statusView, fileView, noCues;
    private ProgressBar progress;
    private Button generate, play, retry, check;
    private LinearLayout downloads;
    private CaptionAdapter captions;
    private Uri pickedUri;
    private String pickedName, activeJob, jobServer, resultFile;
    private String pendingDownload;
    private boolean foreground, busy, polling, destroyed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences("autosub_prefs", MODE_PRIVATE);
        serverView = findViewById(R.id.serverUrl);
        statusView = findViewById(R.id.status);
        fileView = findViewById(R.id.fileName);
        noCues = findViewById(R.id.noCues);
        progress = findViewById(R.id.progress);
        generate = findViewById(R.id.generate);
        play = findViewById(R.id.playVideo);
        retry = findViewById(R.id.retry);
        check = findViewById(R.id.checkServer);
        downloads = findViewById(R.id.downloads);
        serverView.setText(prefs.getString("server_url", ""));
        setupSpinner(R.id.language, LANGUAGES, 0);
        setupSpinner(R.id.model, MODELS, 1);
        setupSpinner(R.id.format, FORMATS, 0);
        captions = new CaptionAdapter(this::openPlayer);
        RecyclerView list = findViewById(R.id.cueList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(captions);
        findViewById(R.id.pickFile).setOnClickListener(v -> pickFile());
        generate.setOnClickListener(v -> startJob());
        check.setOnClickListener(v -> checkServer());
        retry.setOnClickListener(v -> { retry.setVisibility(View.GONE); setBusy(true); pollJob(); });
        play.setOnClickListener(v -> openPlayer(0));
        activeJob = prefs.getString("active_job", null);
        jobServer = prefs.getString("job_server", null);
        pendingDownload = prefs.getString("pending_download", null);
        resultFile = prefs.getString("result_file", null);
        String selected = prefs.getString("picked_uri", null);
        if (selected != null) {
            pickedUri = Uri.parse(selected);
            pickedName = prefs.getString("picked_name", "video.mp4");
            fileView.setText(pickedName);
        }
        if (activeJob != null) setBusy(true);
        else if (resultFile != null) loadResult();
    }

    private void setupSpinner(int id, String[] items, int selected) {
        Spinner spinner = findViewById(id);
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        spinner.setSelection(selected);
    }
    private String serverUrl() {
        String raw = serverView.getText().toString().trim();
        if (raw.isEmpty()) throw new IllegalArgumentException(getString(R.string.server_url_hint));
        if (!raw.contains("://")) raw = "http://" + raw;
        HttpUrl parsed = HttpUrl.parse(raw);
        if (parsed == null || !parsed.encodedUsername().isEmpty() || !parsed.encodedPassword().isEmpty()
                || parsed.query() != null || parsed.fragment() != null)
            throw new IllegalArgumentException("Enter a valid HTTP/HTTPS server URL without credentials or query.");
        String url = parsed.toString();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        prefs.edit().putString("server_url", url).apply();
        return url;
    }
    private JSONObject getJson(String url) throws Exception {
        try (Response response = http.newCall(new Request.Builder().url(url).build()).execute()) {
            return jsonResponse(response);
        }
    }
    private JSONObject jsonResponse(Response response) throws Exception {
        String text = response.body() == null ? "" : response.body().string();
        JSONObject json;
        try { json = new JSONObject(text); }
        catch (Exception ex) { throw new IOException("HTTP " + response.code() + ": server did not return JSON."); }
        if (!response.isSuccessful()) throw new IOException(json.optString("error", "HTTP " + response.code()));
        return json;
    }
    private void checkServer() {
        if (busy) return;
        final String url;
        try { url = serverUrl(); } catch (Exception e) { showError(e.getMessage()); return; }
        setBusy(true);
        statusView.setText(R.string.checking_server);
        io.execute(() -> {
            try {
                JSONObject health = getJson(url + "/api/health");
                ui.post(() -> {
                    setBusy(false);
                    statusView.setText(health.optBoolean("ready")
                            ? getString(R.string.server_ready) + " · " + health.optString("engine")
                            : getString(R.string.server_not_ready));
                });
            } catch (Exception e) { showError(e.getMessage()); }
        });
    }
    private void pickFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_FILE);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == SAVE_FILE) { saveDownload(uri); return; }
        if (requestCode != PICK_FILE) return;
        pickedUri = uri;
        if ((data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Some document providers grant access only for this session.
            }
        }
        String name = null;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) { }
        if (name == null || name.trim().isEmpty()) name = "media";
        name = name.replace('\\', '_').replace('/', '_').replace('\r', '_').replace('\n', '_');
        // Document URIs aren't filenames. Preserve DISPLAY_NAME, or infer the extension from MIME.
        if (!name.contains(".")) {
            String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(getContentResolver().getType(uri));
            if (extension != null) name += "." + extension;
        }
        pickedName = name;
        fileView.setText(name);
        prefs.edit().putString("picked_uri", uri.toString()).putString("picked_name", name).apply();
    }
    private void startJob() {
        if (busy) return;
        if (pickedUri == null) { showError(getString(R.string.no_file)); return; }
        final String url;
        final double chunk;
        try {
            url = serverUrl();
            chunk = Double.parseDouble(((EditText) findViewById(R.id.chunk)).getText().toString());
            if (Double.isNaN(chunk) || Double.isInfinite(chunk) || !(chunk == 0 || chunk >= 10 && chunk <= 3600))
                throw new IllegalArgumentException("Chunk size: 0 or 10–3600 seconds.");
        } catch (Exception e) { showError(e.getMessage()); return; }
        final Uri uri = pickedUri;
        final String name = pickedName;
        final String language = CODES[((Spinner) findViewById(R.id.language)).getSelectedItemPosition()];
        final String model = MODELS[((Spinner) findViewById(R.id.model)).getSelectedItemPosition()];
        final String format = FORMAT_CODES[((Spinner) findViewById(R.id.format)).getSelectedItemPosition()];
        final boolean burn = ((CheckBox) findViewById(R.id.burn)).isChecked();
        final boolean mux = ((CheckBox) findViewById(R.id.mux)).isChecked();
        activeJob = null;
        resultFile = null;
        prefs.edit().remove("active_job").remove("result_file").apply();
        captions.clear();
        noCues.setVisibility(View.VISIBLE);
        downloads.removeAllViews();
        play.setVisibility(View.GONE);
        retry.setVisibility(View.GONE);
        setBusy(true);
        progress.setProgress(0);
        statusView.setText(R.string.checking_server);
        io.execute(() -> {
            try {
                JSONObject health = getJson(url + "/api/health");
                if (!health.optBoolean("ready")) throw new IOException(getString(R.string.server_not_ready));
                ui.post(() -> statusView.setText(R.string.uploading));
                MultipartBody body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                        .addFormDataPart("language", language).addFormDataPart("model", model)
                        .addFormDataPart("format", format).addFormDataPart("chunk_seconds", String.valueOf(chunk))
                        .addFormDataPart("burn", String.valueOf(burn)).addFormDataPart("mux", String.valueOf(mux))
                        .addFormDataPart("video", name, mediaBody(uri)).build();
                // No automatic retry: creating a job twice wastes server resources.
                try (Response response = http.newCall(new Request.Builder().url(url + "/api/process").post(body).build()).execute()) {
                    String id = jsonResponse(response).getString("job_id");
                    prefs.edit().putString("active_job", id).putString("job_server", url).apply();
                    ui.post(() -> {
                        activeJob = id;
                        jobServer = url;
                        statusView.setText(R.string.generating);
                        progress.setProgress(0);
                        if (foreground) pollJob();
                    });
                }
            } catch (Exception e) { showError(e.getMessage()); }
        });
    }
    private RequestBody mediaBody(Uri uri) {
        return new RequestBody() {
            @Override public MediaType contentType() { return MediaType.parse("application/octet-stream"); }
            @Override public long contentLength() {
                try (AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
                    return fd == null ? -1 : fd.getLength();
                } catch (Exception e) { return -1; }
            }
            @Override public boolean isOneShot() { return true; }
            @Override public void writeTo(BufferedSink sink) throws IOException {
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IOException("Cannot read selected file. Select it again.");
                    byte[] buffer = new byte[65536];
                    int n;
                    while ((n = input.read(buffer)) != -1) sink.write(buffer, 0, n);
                }
            }
        };
    }
    private void pollJob() {
        if (destroyed || !foreground || polling || activeJob == null) return;
        polling = true;
        final String id = activeJob, url = jobServer;
        io.execute(() -> {
            try {
                JSONObject job = getJson(url + "/api/job/" + id);
                String status = job.getString("status");
                if ("done".equals(status)) {
                    File file = new File(getFilesDir(), id + ".json");
                    try (OutputStream out = new FileOutputStream(file)) {
                        out.write(job.toString().getBytes(StandardCharsets.UTF_8));
                    }
                    prefs.edit().remove("active_job").putString("result_file", file.getName()).apply();
                    ui.post(() -> {
                        polling = false;
                        activeJob = null;
                        resultFile = file.getName();
                        setBusy(false);
                        renderResult(job);
                    });
                } else if ("error".equals(status)) {
                    prefs.edit().remove("active_job").apply();
                    ui.post(() -> { polling = false; activeJob = null; showError(job.optString("error")); });
                } else {
                    ui.post(() -> {
                        polling = false;
                        progress.setProgress(job.optInt("progress", 0));
                        statusView.setText(job.optString("log", status));
                        if (foreground) ui.postDelayed(poll, 1200);
                    });
                }
            } catch (Exception e) {
                ui.post(() -> {
                    polling = false;
                    showError(e.getMessage());
                    retry.setVisibility(View.VISIBLE);
                });
            }
        });
    }
    private void loadResult() {
        final String file = resultFile;
        io.execute(() -> {
            try {
                JSONObject job = readResult(new File(getFilesDir(), file));
                ui.post(() -> renderResult(job));
            } catch (Exception e) { showError("Cannot restore captions: " + e.getMessage()); }
        });
    }
    static JSONObject readResult(File file) throws Exception {
        try (InputStream in = new FileInputStream(file);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        }
    }
    private void renderResult(JSONObject job) {
        try {
            captions.setCues(job.getJSONArray("cues"));
            noCues.setVisibility(captions.getItemCount() == 0 ? View.VISIBLE : View.GONE);
            progress.setProgress(100);
            JSONObject meta = job.getJSONObject("meta");
            statusView.setText((captions.getItemCount() == 0 ? getString(R.string.no_speech) : getString(R.string.done))
                    + " · " + meta.optString("language") + " · " + captions.getItemCount());
            play.setVisibility(job.has("media_url") ? View.VISIBLE : View.GONE);
            downloads.removeAllViews();
            JSONObject files = job.getJSONObject("files");
            Iterator<String> keys = files.keys();
            while (keys.hasNext()) {
                String kind = keys.next();
                String rel = files.getString(kind);
                Button button = new Button(this);
                button.setText(getString(R.string.save_file) + " " + kind.toUpperCase(Locale.ROOT));
                button.setOnClickListener(v -> chooseDownload(jobServer + rel));
                downloads.addView(button);
            }
        } catch (Exception e) { showError("Invalid caption response: " + e.getMessage()); }
    }
    private void chooseDownload(String url) {
        pendingDownload = url;
        prefs.edit().putString("pending_download", url).apply();
        String name = Uri.parse(url).getLastPathSegment();
        String mime = "application/octet-stream";
        if (name != null && name.endsWith(".srt")) mime = "application/x-subrip";
        else if (name != null && name.endsWith(".vtt")) mime = "text/vtt";
        else if (name != null && name.endsWith(".json")) mime = "application/json";
        else if (name != null && name.endsWith(".mp4")) mime = "video/mp4";
        else if (name != null && name.endsWith(".mkv")) mime = "video/x-matroska";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(intent, SAVE_FILE);
    }
    private void saveDownload(Uri destination) {
        final String url = pendingDownload;
        if (url == null) return;
        statusView.setText(R.string.saving);
        io.execute(() -> {
            try (Response response = http.newCall(new Request.Builder().url(url).build()).execute()) {
                if (!response.isSuccessful() || response.body() == null) throw new IOException("Download HTTP " + response.code());
                try (InputStream in = response.body().byteStream();
                     OutputStream out = getContentResolver().openOutputStream(destination, "wt")) {
                    if (out == null) throw new IOException("Cannot open destination.");
                    byte[] buffer = new byte[65536];
                    int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                }
                prefs.edit().remove("pending_download").apply();
                ui.post(() -> {
                    statusView.setText(R.string.downloaded);
                    Toast.makeText(this, R.string.downloaded, Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) { showError("Download: " + e.getMessage()); }
        });
    }
    private void openPlayer(double start) {
        if (resultFile == null) return;
        startActivity(new Intent(this, PlayerActivity.class)
                .putExtra("result_file", resultFile).putExtra("server", jobServer).putExtra("start", start));
    }
    private void setBusy(boolean value) {
        busy = value;
        generate.setEnabled(!value);
        check.setEnabled(!value);
        serverView.setEnabled(!value);
        findViewById(R.id.pickFile).setEnabled(!value);
    }
    private void showError(String message) {
        if (destroyed) return;
        ui.post(() -> { setBusy(false); statusView.setText(getString(R.string.error_prefix) + " " + message); });
    }
    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (busy && activeJob != null) pollJob();
    }
    @Override protected void onPause() {
        foreground = false;
        ui.removeCallbacks(poll);
        super.onPause();
    }
    @Override protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        http.dispatcher().cancelAll();
        io.shutdownNow();
        super.onDestroy();
    }
}
