package com.example.autosubtitle;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import java.io.File;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Foreground local-file processing with user cancellation, not an upload service. */
public class LocalCaptionService extends Service {
    static final String PREPARE = "prepare", GENERATE = "generate", IMPORT = "import", CANCEL = "cancel";
    private static final int NOTIFICATION = 40;
    private static final String CHANNEL = "local-captions";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final Object engineLock = new Object();
    private volatile boolean running, nativeLoaded;
    private volatile double duration, offset, span;
    private long engine;
    private ModelFiles models;
    private PowerManager.WakeLock wakeLock;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!running) return;
            LocalJobs.State state = LocalJobs.get();
            if (state.stage.equals("transcribing")) {
                int nativePercent = 0;
                synchronized (engineLock) { if (engine != 0) nativePercent = WhisperBridge.progress(engine); }
                int percent = duration > 0 ? (int) Math.min(99, (offset + span * nativePercent / 100) * 100 / duration) : -1;
                LocalJobs.publish("transcribing", Math.max(state.percent, percent), state.detail, null);
            }
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION, notification());
            main.postDelayed(this, 1000);
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        LocalJobs.initialize(this);
        models = new ModelFiles(this);
        NotificationChannel channel = new NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopSelf(startId); return START_NOT_STICKY; }
        if (CANCEL.equals(intent.getAction())) {
            cancelled.set(true); models.cancel();
            if (nativeLoaded) WhisperBridge.cancel();
            if (!running) stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        String action = intent.getAction();
        if (!Arrays.asList(PREPARE, GENERATE, IMPORT).contains(action)) { stopSelf(startId); return START_NOT_STICKY; }
        running = true; cancelled.set(false);
        LocalJobs.publish("preparing", 0, "", null);
        ServiceCompat.startForeground(this, NOTIFICATION, notification(),
                Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0);
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AutoSubtitle:LocalCaptions");
        wakeLock.acquire(6 * 60 * 60 * 1000L);
        main.post(ticker);
        executor.execute(() -> work(intent, startId));
        return START_NOT_STICKY;
    }
    private void check() { if (cancelled.get()) throw new CancellationException("Cancelled"); }
    private void work(Intent intent, int startId) {
        try {
            String model = intent.getStringExtra("model");
            String language = intent.getStringExtra("language");
            if (language == null) language = "auto";
            if (!Arrays.asList("auto", "en", "ar", "fa", "tr", "de", "fr", "es", "it", "pt", "ru", "zh", "ja", "ko").contains(language))
                throw new IllegalArgumentException("Unsupported spoken language. Stock Whisper does not support Kurdish.");
            Uri imported = IMPORT.equals(intent.getAction()) ? intent.getData() : null;
            File file = models.prepare(model, imported, cancelled::get,
                    (stage, pct) -> LocalJobs.publish(stage, pct, model, null));
            check();
            if (!GENERATE.equals(intent.getAction())) {
                LocalJobs.publish("done", 100, getString(R.string.model_ready), null);
                return;
            }
            Uri media = intent.getData();
            if (media == null) throw new IllegalArgumentException("Choose a video or audio file first.");
            LocalJobs.publish("loading", 0, model, null);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memory);
            if (memory.lowMemory || memory.availMem < (model.equals("base") ? 450L : 250L) * 1024 * 1024)
                throw new java.io.IOException("Not enough free RAM. Close other apps or choose Tiny.");
            WhisperBridge.resetCancel(); nativeLoaded = true;
            long loaded = WhisperBridge.open(file.getAbsolutePath());
            synchronized (engineLock) { engine = loaded; }
            check();
            CaptionFiles.Collector collector = new CaptionFiles.Collector();
            final String[] selectedLanguage = {language};
            duration = 0; offset = 0;
            LocalJobs.publish("decoding", 0, model, null);
            AudioDecoder.decode(this, media, cancelled::get, seconds -> duration = seconds, (samples, start, last) -> {
                check(); offset = start; span = samples.length / 16000.0;
                // Digital silence must not become sample text or hallucinated filler.
                double energy = 0;
                for (float sample : samples) energy += sample * sample;
                if (Math.sqrt(energy / samples.length) < .00001) return;
                LocalJobs.publish("transcribing", duration > 0 ? (int) Math.min(99, start * 100 / duration) : -1, model, null);
                int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
                WhisperBridge.Segment[] result = WhisperBridge.transcribe(loaded, samples, selectedLanguage[0], threads);
                check();
                if (result.length > 0 && selectedLanguage[0].equals("auto")) selectedLanguage[0] = WhisperBridge.language(loaded);
                collector.append(result, start, span);
            });
            check();
            LocalJobs.publish("saving", 99, "", null);
            String name = intent.getStringExtra("name");
            String result = CaptionFiles.save(this, collector.cues, media, name == null ? "video" : name, model, selectedLanguage[0]);
            getSharedPreferences("local_captions", MODE_PRIVATE).edit().putString("last_result", result).apply();
            LocalJobs.publish("done", 100, collector.cues.isEmpty() ? getString(R.string.no_speech) : getString(R.string.done), result);
        } catch (Exception | LinkageError e) {
            boolean stopped = cancelled.get() || e instanceof CancellationException;
            LocalJobs.publish(stopped ? "cancelled" : "error", 0,
                    stopped ? getString(R.string.cancelled) : (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), null);
        } finally {
            synchronized (engineLock) { if (engine != 0) { WhisperBridge.close(engine); engine = 0; } }
            running = false;
            main.post(() -> {
                main.removeCallbacks(ticker);
                if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf(startId);
            });
        }
    }
    private Notification notification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent tap = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent cancel = new Intent(this, LocalCaptionService.class).setAction(CANCEL);
        PendingIntent stop = PendingIntent.getService(this, 1, cancel, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        LocalJobs.State state = LocalJobs.get();
        return new NotificationCompat.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.working_local))
                .setContentIntent(tap).setOnlyAlertOnce(true).setOngoing(true)
                .setProgress(100, Math.max(0, state.percent), state.percent < 0)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.cancel), stop).build();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        cancelled.set(true); models.cancel();
        if (nativeLoaded) WhisperBridge.cancel();
        main.removeCallbacksAndMessages(null);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        executor.shutdownNow();
        super.onDestroy();
    }
}
