package com.example.autosubtitle;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.*;

/** Standalone Android app: one model download, all media processing on the phone. */
public class MainActivity extends AppCompatActivity {
    private static final int PICK = 1, IMPORT_MODEL = 2, SAVE = 3;
    private static final String[] LANGUAGE_NAMES = {"خۆکار / Auto", "English", "العربية", "فارسی", "Türkçe", "Deutsch", "Français", "Español", "Italiano", "Português", "Русский", "中文", "日本語", "한국어"};
    private static final String[] LANGUAGE_CODES = {"auto", "en", "ar", "fa", "tr", "de", "fr", "es", "it", "pt", "ru", "zh", "ja", "ko"};
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private ModelFiles models;
    private Spinner model, language;
    private CheckBox preciseTiming, turbo;
    private Button resume;
    private TextView status, filename, modelStatus, noCues;
    private Button generate, prepare, importModel, pick, cancel, play, reset, copyStatus;
    private ProgressBar progress;
    private LinearLayout exports;
    private CaptionAdapter captions;
    private Uri picked;
    private String pickedName, resultId, loadedId;
    private long shownVersion = -1, startVersion, sessionGeneration;
    private boolean foreground, destroyed, starting, resetting;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            renderState();
            ui.postDelayed(this, 500);
        }
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences("local_captions", MODE_PRIVATE);
        models = new ModelFiles(this);
        LocalJobs.initialize(this);
        status = findViewById(R.id.status); filename = findViewById(R.id.fileName);
        StatusText.configure(status);
        copyStatus = findViewById(R.id.copyStatus);
        copyStatus.setOnClickListener(v -> {
            StatusText.copy(this, status.getText());
            Toast.makeText(this, R.string.status_copied, Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.copyPerformance).setOnClickListener(v -> {
            String report = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                    + " · Android " + android.os.Build.VERSION.RELEASE
                    + " · " + java.util.Arrays.toString(android.os.Build.SUPPORTED_ABIS)
                    + "\n" + prefs.getString("last_performance", "No completed timing yet.")
                    + "\n" + status.getText();
            StatusText.copy(this, report);
            Toast.makeText(this, R.string.status_copied, Toast.LENGTH_SHORT).show();
        });
        modelStatus = findViewById(R.id.modelStatus); noCues = findViewById(R.id.noCues);
        generate = findViewById(R.id.generate); prepare = findViewById(R.id.prepareModel);
        importModel = findViewById(R.id.importModel); pick = findViewById(R.id.pickFile);
        cancel = findViewById(R.id.cancelJob); play = findViewById(R.id.playVideo);
        reset = findViewById(R.id.resetSession);
        preciseTiming = findViewById(R.id.preciseTiming);
        preciseTiming.setChecked(prefs.getBoolean("precise_timing", false));
        turbo = findViewById(R.id.turboMode);
        turbo.setChecked(prefs.getBoolean("turbo", true));
        if (turbo.isChecked()) preciseTiming.setChecked(false);
        preciseTiming.setEnabled(!turbo.isChecked());
        turbo.setOnCheckedChangeListener((button, enabled) -> {
            if (enabled) preciseTiming.setChecked(false);
            preciseTiming.setEnabled(!enabled && !LocalJobs.get().active());
        });
        resume = findViewById(R.id.resumeJob);
        resume.setOnClickListener(v -> start(LocalCaptionService.RESUME, null));
        findViewById(R.id.backgroundSettings).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.background_settings).setMessage(R.string.background_notice)
                .setPositiveButton(R.string.open_settings, (d, w) -> {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()))); }
                    catch (RuntimeException e) { error(e.getMessage()); }
                }).setNegativeButton(R.string.keep_session, null).show());
        progress = findViewById(R.id.progress); exports = findViewById(R.id.downloads);
        model = findViewById(R.id.model); language = findViewById(R.id.language);
        model.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Base · 142 MiB · وردتر", "Tiny · 75 MiB · خێراتر"}));
        model.setSelection(prefs.getInt("model", 0));
        language.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, LANGUAGE_NAMES));
        language.setSelection(prefs.getInt("language", 0));
        model.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int i, long id) { updateModel(); }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        captions = new CaptionAdapter(this::openPlayer);
        RecyclerView list = findViewById(R.id.cueList);
        list.setLayoutManager(new LinearLayoutManager(this)); list.setAdapter(captions);
        pick.setOnClickListener(v -> choose("*/*", PICK));
        importModel.setOnClickListener(v -> choose("application/octet-stream", IMPORT_MODEL));
        prepare.setOnClickListener(v -> confirm(LocalCaptionService.PREPARE, null));
        generate.setOnClickListener(v -> {
            if (picked == null) { error(getString(R.string.no_file)); return; }
            if (JobCheckpoint.exists(this)) {
                new AlertDialog.Builder(this).setMessage(R.string.replace_checkpoint)
                        .setPositiveButton(R.string.download_start, (d, w) -> confirm(LocalCaptionService.GENERATE, picked))
                        .setNegativeButton(R.string.keep_session, null).show();
            } else confirm(LocalCaptionService.GENERATE, picked);
        });
        cancel.setOnClickListener(v -> {
            startService(new Intent(this, LocalCaptionService.class).setAction(LocalCaptionService.CANCEL));
            cancel.setEnabled(false);
            status.setText(R.string.cancelling);
        });
        play.setOnClickListener(v -> openPlayer(0));
        reset.setOnClickListener(v -> confirmReset());
        String uri = prefs.getString("media", null);
        if (uri != null) {
            picked = Uri.parse(uri); pickedName = prefs.getString("name", "video"); filename.setText(pickedName);
        }
        resultId = prefs.getString("last_result", null);
        if (resultId != null) loadResult(resultId);
        updateModel(); renderState();
    }
    private String selectedModel() { return ModelFiles.IDS[model.getSelectedItemPosition()]; }
    private void updateModel() {
        modelStatus.setText(models.ready(selectedModel()) ? R.string.model_ready : R.string.model_missing);
    }
    private void choose(String mime, int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (request == PICK) intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"});
        startActivityForResult(intent, request);
    }
    private void confirm(String action, Uri uri) {
        if (LocalJobs.get().active() || starting || resetting) return;
        if (!models.ready(selectedModel())) {
            String size = selectedModel().equals("base") ? "142 MiB" : "75 MiB";
            new AlertDialog.Builder(this).setTitle(R.string.download_title)
                    .setMessage(getString(R.string.download_consent, size))
                    .setPositiveButton(R.string.download_start, (d, w) -> start(action, uri))
                    .setNegativeButton(R.string.cancel, null).show();
        } else start(action, uri);
    }
    private void start(String action, Uri uri) {
        if (LocalJobs.get().active() || starting || resetting) return;
        prefs.edit().putInt("model", model.getSelectedItemPosition()).putInt("language", language.getSelectedItemPosition())
                .putBoolean("precise_timing", preciseTiming.isChecked()).putBoolean("turbo", turbo.isChecked()).apply();
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("notification_asked", false)) {
            prefs.edit().putBoolean("notification_asked", true).apply();
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 4);
        }
        Intent intent = new Intent(this, LocalCaptionService.class).setAction(action)
                .putExtra("model", selectedModel()).putExtra("language", LANGUAGE_CODES[language.getSelectedItemPosition()])
                .putExtra("name", pickedName).putExtra("precise", preciseTiming.isChecked()).putExtra("turbo", turbo.isChecked()).setData(uri);
        try {
            starting = true;
            startVersion = LocalJobs.get().version;
            ContextCompat.startForegroundService(this, intent);
            shownVersion = -1; renderState();
            status.setText(R.string.preparing);
        } catch (RuntimeException e) {
            starting = false; shownVersion = -1; renderState(); error(e.getMessage());
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == SAVE) { export(uri); return; }
        if ((data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (SecurityException ignored) { }
        }
        if (request == IMPORT_MODEL) { start(LocalCaptionService.IMPORT, uri); return; }
        if (request != PICK) return;
        picked = uri; pickedName = "video";
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) pickedName = c.getString(0);
        } catch (Exception ignored) { }
        filename.setText(pickedName);
        prefs.edit().putString("media", uri.toString()).putString("name", pickedName).apply();
    }
    private void renderState() {
        LocalJobs.State state = LocalJobs.get();
        if (starting && state.version > startVersion) starting = false;
        if (state.version == shownVersion || resetting) return;
        shownVersion = state.version;
        boolean busy = state.active() || starting;
        generate.setEnabled(!busy); prepare.setEnabled(!busy); importModel.setEnabled(!busy);
        pick.setEnabled(!busy); model.setEnabled(!busy); language.setEnabled(!busy);
        reset.setEnabled(!busy); turbo.setEnabled(!busy); preciseTiming.setEnabled(!busy && !turbo.isChecked());
        resume.setVisibility(!busy && JobCheckpoint.exists(this) ? View.VISIBLE : View.GONE);
        resume.setEnabled(!busy);
        copyStatus.setEnabled(true);
        copyStatus.setVisibility(state.stage.equals("idle") ? View.GONE : View.VISIBLE);
        cancel.setVisibility(state.active() ? View.VISIBLE : View.GONE); cancel.setEnabled(state.active());
        progress.setIndeterminate(busy && state.percent < 0);
        progress.setProgress(Math.max(0, state.percent));
        int label;
        switch (state.stage) {
            case "preparing": label = R.string.preparing; break;
            case "downloading": label = R.string.downloading; break;
            case "verifying": label = R.string.verifying; break;
            case "loading": label = R.string.loading_model; break;
            case "decoding": label = R.string.decoding; break;
            case "transcribing": label = R.string.working_local; break;
            case "saving": label = R.string.saving; break;
            case "done": label = R.string.done; break;
            case "cancelled": label = R.string.cancelled; break;
            case "error": label = R.string.error_prefix; break;
            default: label = R.string.ready_to_start;
        }
        String suffix = busy && state.percent >= 0 ? " · " + state.percent + "%" : "";
        String detail = state.detail.equals(getString(label)) ? "" : state.detail;
        status.setText(getString(label) + suffix + (detail.isEmpty() ? "" : "\n" + detail));
        updateModel();
        if (state.result != null && !state.result.equals(loadedId)) loadResult(state.result);
    }
    private void loadResult(String id) {
        if (resetting) return;
        final long generation = sessionGeneration;
        loadedId = id;
        io.execute(() -> {
            try {
                JSONObject json = CaptionFiles.read(this, id);
                ui.post(() -> {
                    if (destroyed || resetting || generation != sessionGeneration) return;
                    try {
                        captions.setCues(json.getJSONArray("cues")); resultId = id;
                        noCues.setVisibility(captions.getItemCount() == 0 ? View.VISIBLE : View.GONE);
                        noCues.setText(R.string.no_speech);
                        play.setVisibility(View.VISIBLE); exports.removeAllViews();
                        for (String extension : new String[]{"srt", "vtt", "json"}) {
                            Button button = new MaterialButton(this);
                            button.setText(getString(R.string.save_file) + " " + extension.toUpperCase(java.util.Locale.ROOT));
                            button.setOnClickListener(v -> chooseExport(id, extension)); exports.addView(button);
                        }
                    } catch (Exception e) { error(e.getMessage()); }
                });
            } catch (Exception e) { sessionError(generation, "Cannot load saved captions: " + e.getMessage()); }
        });
    }
    private void chooseExport(String id, String extension) {
        prefs.edit().putString("export_id", id).putString("export_extension", extension).apply();
        String mime = extension.equals("srt") ? "application/x-subrip" : extension.equals("vtt") ? "text/vtt" : "application/json";
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, "captions." + extension), SAVE);
    }
    private void export(Uri uri) {
        String id = prefs.getString("export_id", ""), extension = prefs.getString("export_extension", "");
        final long generation = sessionGeneration;
        status.setText(R.string.saving);
        io.execute(() -> {
            try (InputStream in = new FileInputStream(CaptionFiles.output(this, id, extension));
                 OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException("Cannot open the chosen destination.");
                byte[] bytes = new byte[65536]; int n;
                while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
                ui.post(() -> { if (!destroyed && generation == sessionGeneration) status.setText(R.string.downloaded); });
            } catch (Exception e) { sessionError(generation, e.getMessage()); }
        });
    }
    private void confirmReset() {
        if (LocalJobs.get().active() || starting || resetting) return;
        new AlertDialog.Builder(this).setTitle(R.string.reset_session)
                .setMessage(R.string.reset_description)
                .setPositiveButton(R.string.reset_confirm, (dialog, which) -> resetSession())
                .setNegativeButton(R.string.keep_session, null).show();
    }
    private void resetSession() {
        if (LocalJobs.get().active() || starting || resetting) return;
        resetting = true;
        sessionGeneration++; // Pending read/export callbacks must not resurrect the old session.
        reset.setEnabled(false); generate.setEnabled(false); prepare.setEnabled(false);
        importModel.setEnabled(false); pick.setEnabled(false); model.setEnabled(false); language.setEnabled(false);
        play.setEnabled(false); copyStatus.setEnabled(false);
        status.setText(R.string.resetting);
        io.execute(() -> {
            String problem = null;
            try { SessionReset.clear(this); } catch (Exception e) { problem = e.getMessage(); }
            final String errorMessage = problem;
            ui.post(() -> {
                if (destroyed) return;
                resetting = false;
                picked = null; pickedName = null; resultId = null; loadedId = null;
                captions.clear(); exports.removeAllViews();
                filename.setText(R.string.no_file);
                noCues.setText(R.string.no_cues); noCues.setVisibility(View.VISIBLE);
                play.setVisibility(View.GONE); play.setEnabled(true);
                progress.setIndeterminate(false); progress.setProgress(0);
                shownVersion = -1; renderState();
                if (errorMessage != null) error(errorMessage);
            });
        });
    }
    private void sessionError(long generation, String detail) {
        ui.post(() -> { if (!destroyed && !resetting && generation == sessionGeneration) {
            status.setText(getString(R.string.error_prefix) + " " + detail);
            copyStatus.setVisibility(View.VISIBLE);
        } });
    }
    private void openPlayer(double start) {
        if (resultId != null) startActivity(new Intent(this, PlayerActivity.class)
                .putExtra("result_id", resultId).putExtra("start", start));
    }
    private void error(String detail) {
        if (!destroyed) ui.post(() -> {
            if (destroyed) return;
            status.setText(getString(R.string.error_prefix) + " " + detail);
            copyStatus.setVisibility(View.VISIBLE);
        });
    }
    @Override protected void onResume() { super.onResume(); foreground = true; ui.removeCallbacks(refresh); ui.post(refresh); }
    @Override protected void onPause() { foreground = false; ui.removeCallbacks(refresh); super.onPause(); }
    @Override protected void onDestroy() { destroyed = true; ui.removeCallbacksAndMessages(null); io.shutdown(); super.onDestroy(); }
}
