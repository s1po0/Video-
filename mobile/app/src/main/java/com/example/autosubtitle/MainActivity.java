package com.example.autosubtitle;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.Parcelable;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Auto Subtitle: native Android client.
 *
 * Talks to the Flask backend (app.py): uploads a media file, polls the job,
 * renders the caption list, downloads SRT/VTT/JSON, and launches the player.
 * The transcription engine runs on the server, not on the device.
 */
public class MainActivity extends AppCompatActivity {

    private static final String PREF = "autosub_prefs";
    private static final String KEY_URL = "server_url";
    private static final String DEFAULT_URL = "http://192.168.1.10:5000";
    private static final int PICK_FILE = 1;

    private static final String[] LANGUAGES = {
        "Auto", "Kurdish (Sorani), کوردی سۆرانی", "Kurdish (Kurmanji), Kurmancî",
        "Arabic, العربية", "English", "Turkish, Türkçe", "Persian, فارسی",
        "German", "French", "Spanish", "Italian", "Portuguese"
    };
    private static final String[] LANG_CODES = {
        "auto", "ckb", "kmr", "ar", "en", "tr", "fa", "de", "fr", "es", "it", "pt"
    };
    private static final String[] MODELS = {"tiny", "base", "small", "medium", "large", "turbo"};
    private static final String[] FORMATS = {"SRT + VTT", "SRT", "VTT", "JSON"};
    private static final String[] FORMAT_CODES = {"both", "srt", "vtt", "json"};

    private final OkHttpClient http = new OkHttpClient();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private Uri pickedUri;
    private String pickedName = "";
    private String jobId;
    private final List<Cue> cues = new ArrayList<>();
    private final List<String> fileUrls = new ArrayList<>();
    private String mediaUrl;

    private TextView serverUrlView;
    private TextView fileNameView;
    private TextView statusView;
    private ProgressBar progressView;
    private LinearLayout cueListView;
    private LinearLayout downloadsView;
    private Button generateBtn;
    private Button playBtn;
    private TextView noCuesView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        serverUrlView = findViewById(R.id.serverUrl);
        fileNameView = findViewById(R.id.fileName);
        statusView = findViewById(R.id.status);
        progressView = findViewById(R.id.progress);
        cueListView = findViewById(R.id.cueList);
        downloadsView = findViewById(R.id.downloads);
        generateBtn = findViewById(R.id.generate);
        playBtn = findViewById(R.id.playVideo);
        noCuesView = findViewById(R.id.noCues);

        serverUrlView.setText(getServerUrl());

        setupSpinners();

        findViewById(R.id.pickFile).setOnClickListener(v -> pickFile());
        generateBtn.setOnClickListener(v -> startJob());
        playBtn.setOnClickListener(v -> openPlayer());
        serverUrlView.setOnClickListener(v -> editServerUrl());
    }

    private void setupSpinners() {
        Spinner lang = findViewById(R.id.language);
        lang.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, LANGUAGES));

        Spinner model = findViewById(R.id.model);
        model.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, MODELS));
        model.setSelection(1); // base

        Spinner format = findViewById(R.id.format);
        format.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, FORMATS));
    }

    private String getServerUrl() {
        SharedPreferences prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        String url = prefs.getString(KEY_URL, null);
        return url != null ? url : DEFAULT_URL;
    }

    private String normalizeUrl(String raw) {
        String url = raw.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://" + url;
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private void editServerUrl() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint(getString(R.string.server_url_hint));
        input.setText(getServerUrl());
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.server_url_label))
                .setView(input)
                .setPositiveButton(getString(R.string.save_server), (d, w) -> {
                    String url = normalizeUrl(input.getText().toString());
                    getSharedPreferences(PREF, MODE_PRIVATE).edit().putString(KEY_URL, url).apply();
                    serverUrlView.setText(url);
                    Toast.makeText(this, getString(R.string.saved), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void pickFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        String[] mime = {"video/*", "audio/*", "*/*"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mime);
        startActivityForResult(intent, PICK_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_FILE && resultCode == Activity.RESULT_OK && data != null) {
            pickedUri = data.getData();
            pickedName = pickedUri != null ? lastSegment(pickedUri.getPath()) : "media";
            fileNameView.setText(getString(R.string.file_chosen) + ": " + pickedName);
        }
    }

    private String lastSegment(String path) {
        if (path == null) return "media";
        int i = path.lastIndexOf('/');
        return i >= 0 ? path.substring(i + 1) : path;
    }

    private void startJob() {
        String serverUrl = normalizeUrl(serverUrlView.getText().toString());
        if (serverUrl.isEmpty()) {
            Toast.makeText(this, getString(R.string.server_url_hint), Toast.LENGTH_LONG).show();
            return;
        }
        boolean demo = ((CheckBox) findViewById(R.id.demo)).isChecked();
        if (!demo && pickedUri == null) {
            Toast.makeText(this, getString(R.string.no_file), Toast.LENGTH_LONG).show();
            return;
        }

        cues.clear();
        fileUrls.clear();
        mediaUrl = null;
        clearCues();
        downloadsView.setVisibility(View.GONE);
        playBtn.setVisibility(View.GONE);
        generateBtn.setEnabled(false);
        progressView.setProgress(0);
        statusView.setText(getString(R.string.generating));

        MultipartBody.Builder body = new MultipartBody.Builder().setType(MultipartBody.FORM);
        body.addFormDataPart("demo", String.valueOf(demo));
        body.addFormDataPart("language", LANG_CODES[((Spinner) findViewById(R.id.language)).getSelectedItemPosition()]);
        body.addFormDataPart("model", (String) ((Spinner) findViewById(R.id.model)).getSelectedItem());
        body.addFormDataPart("format", FORMAT_CODES[((Spinner) findViewById(R.id.format)).getSelectedItemPosition()]);
        body.addFormDataPart("duration", ((EditText) findViewById(R.id.duration)).getText().toString());
        body.addFormDataPart("chunk_seconds", ((EditText) findViewById(R.id.chunk)).getText().toString());
        body.addFormDataPart("burn", String.valueOf(((CheckBox) findViewById(R.id.burn)).isChecked()));
        body.addFormDataPart("mux", String.valueOf(((CheckBox) findViewById(R.id.mux)).isChecked()));
        if (!demo && pickedUri != null) {
            try {
                File temp = copyToTemp(pickedUri);
                body.addFormDataPart("video", temp.getName(),
                        RequestBody.create(MediaType.parse("application/octet-stream"), temp));
            } catch (Exception e) {
                onError("File read failed: " + e.getMessage());
                return;
            }
        }

        Request request = new Request.Builder()
                .url(serverUrl + "/api/process")
                .post(body.build())
                .build();

        io.execute(() -> {
            try (Response response = http.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    onError("Upload failed: HTTP " + response.code());
                    return;
                }
                String json = response.body().string();
                JSONObject obj = new JSONObject(json);
                jobId = obj.getString("job_id");
                pollJob(serverUrl);
            } catch (Exception e) {
                onError("Upload error: " + e.getMessage());
            }
        });
    }

    private File copyToTemp(Uri uri) throws Exception {
        File out = new File(getCacheDir(), "upload_" + System.currentTimeMillis() + ".bin");
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
        }
        return out;
    }

    private void pollJob(String serverUrl) {
        final String url = serverUrl;
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (jobId == null) return;
                io.execute(() -> {
                    try {
                        Request req = new Request.Builder().url(url + "/api/job/" + jobId).get().build();
                        try (Response resp = http.newCall(req).execute()) {
                            if (!resp.isSuccessful()) {
                                ui.post(() -> onError("Job query failed: HTTP " + resp.code()));
                                return;
                            }
                            JSONObject job = new JSONObject(resp.body().string());
                            String status = job.getString("status");
                            int pct = job.optInt("progress", 0);
                            String log = job.optString("log", "");
                            ui.post(() -> {
                                progressView.setProgress(pct);
                                statusView.setText(log.isEmpty() ? status : log);
                            });
                            if ("done".equals(status)) {
                                finishJob(job);
                            } else if ("error".equals(status)) {
                                ui.post(() -> onError(job.optString("error", "unknown")));
                            } else {
                                ui.postDelayed(this, 800);
                            }
                        }
                    } catch (Exception e) {
                        ui.post(() -> onError("Polling error: " + e.getMessage()));
                    }
                });
            }
        };
        tick.run();
    }

    private void finishJob(JSONObject job) {
        try {
            JSONArray arr = job.getJSONArray("cues");
            cues.clear();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject c = arr.getJSONObject(i);
                cues.add(new Cue(c.getDouble("start"), c.getDouble("end"), c.getString("text")));
            }
            JSONObject files = job.optJSONObject("files");
            fileUrls.clear();
            if (files != null) {
                java.util.Iterator<String> it = files.keys();
                while (it.hasNext()) {
                    fileUrls.add(files.getString(it.next()));
                }
            }
            mediaUrl = job.optString("media_url", null);

            ui.post(() -> {
                progressView.setProgress(100);
                statusView.setText(getString(R.string.done));
                generateBtn.setEnabled(true);
                renderCues();
                renderDownloads();
                if (mediaUrl != null) playBtn.setVisibility(View.VISIBLE);
            });
        } catch (Exception e) {
            ui.post(() -> onError("Parse error: " + e.getMessage()));
        }
    }

    private void onError(String msg) {
        ui.post(() -> {
            statusView.setText(getString(R.string.error_prefix) + msg);
            generateBtn.setEnabled(true);
        });
    }

    private void renderCues() {
        cueListView.removeAllViews();
        noCuesView.setVisibility(cues.isEmpty() ? View.VISIBLE : View.GONE);
        for (Cue c : cues) {
            Button btn = (Button) getLayoutInflater().inflate(R.layout.item_cue, cueListView, false);
            btn.setText(fmt(c.start) + " - " + fmt(c.end) + "\n" + c.text);
            btn.setOnClickListener(v -> {
                Intent i = new Intent(this, PlayerActivity.class);
                i.putExtra(PlayerActivity.EXTRA_MEDIA, fullMediaUrl());
                i.putParcelableArrayListExtra(PlayerActivity.EXTRA_CUES, new ArrayList<>(cues));
                startActivity(i);
            });
            cueListView.addView(btn);
        }
    }

    private void renderDownloads() {
        downloadsView.removeAllViews();
        if (fileUrls.isEmpty()) {
            downloadsView.setVisibility(View.GONE);
            return;
        }
        downloadsView.setVisibility(View.VISIBLE);
        for (String rel : fileUrls) {
            String name = rel.contains("/") ? rel.substring(rel.lastIndexOf('/') + 1).toUpperCase() : rel;
            Button btn = new Button(this);
            btn.setText("⬇ " + name);
            btn.setTextColor(getResources().getColor(R.color.text));
            btn.setBackgroundColor(getResources().getColor(R.color.panel2));
            btn.setOnClickListener(v -> downloadFile(normalizeUrl(serverUrlView.getText().toString()) + rel, name));
            downloadsView.addView(btn);
        }
    }

    private void downloadFile(String url, String name) {
        io.execute(() -> {
            try {
                Request req = new Request.Builder().url(url).get().build();
                try (Response resp = http.newCall(req).execute()) {
                    if (!resp.isSuccessful()) {
                        ui.post(() -> Toast.makeText(this, "Download failed: HTTP " + resp.code(), Toast.LENGTH_SHORT).show());
                        return;
                    }
                    ResponseBody body = resp.body();
                    if (body == null) return;
                    File out = new File(getFilesDir(), name.toLowerCase());
                    try (InputStream in = body.byteStream(); OutputStream os = new FileOutputStream(out)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
                    }
                    ui.post(() -> Toast.makeText(this, getString(R.string.downloaded) + ": " + out.getAbsolutePath(), Toast.LENGTH_LONG).show());
                }
            } catch (Exception e) {
                ui.post(() -> Toast.makeText(this, "Download error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void clearCues() {
        cueListView.removeAllViews();
        noCuesView.setVisibility(View.VISIBLE);
    }

    private void openPlayer() {
        if (mediaUrl == null) return;
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra(PlayerActivity.EXTRA_MEDIA, fullMediaUrl());
        i.putParcelableArrayListExtra(PlayerActivity.EXTRA_CUES, new ArrayList<>(cues));
        startActivity(i);
    }

    private String fullMediaUrl() {
        if (mediaUrl == null) return null;
        if (mediaUrl.startsWith("http://") || mediaUrl.startsWith("https://")) return mediaUrl;
        return normalizeUrl(serverUrlView.getText().toString()) + mediaUrl;
    }

    private String fmt(double t) {
        int m = (int) (t / 60), s = (int) (t % 60);
        return String.format("%02d:%02d", m, s);
    }

    static class Cue implements Parcelable {
        final double start, end;
        final String text;
        Cue(double start, double end, String text) {
            this.start = start; this.end = end; this.text = text;
        }
        protected Cue(Parcel in) {
            start = in.readDouble();
            end = in.readDouble();
            text = in.readString();
        }
        public static final Creator<Cue> CREATOR = new Creator<Cue>() {
            @Override public Cue createFromParcel(Parcel in) { return new Cue(in); }
            @Override public Cue[] newArray(int size) { return new Cue[size]; }
        };
        @Override public int describeContents() { return 0; }
        @Override public void writeToParcel(Parcel out, int flags) {
            out.writeDouble(start);
            out.writeDouble(end);
            out.writeString(text);
        }
    }
}
