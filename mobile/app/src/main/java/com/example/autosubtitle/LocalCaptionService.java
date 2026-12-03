package com.example.autosubtitle;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import androidx.core.app.NotificationCompat;
import java.io.File;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Foreground local-file processing with user cancellation, not an upload service. */
public class LocalCaptionService extends Service {
    static final String PREPARE = "prepare", GENERATE = "generate", IMPORT = "import", RESUME = "resume", CANCEL = "cancel";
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
    private long renewWakeAt;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!running) return;
            // Renew a bounded lease while the job is alive, rather than losing CPU after six hours.
            if (wakeLock != null && SystemClock.elapsedRealtime() >= renewWakeAt) {
                wakeLock.acquire(10 * 60 * 1000L);
                renewWakeAt = SystemClock.elapsedRealtime() + 5 * 60 * 1000L;
            }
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
        if (!Arrays.asList(PREPARE, GENERATE, IMPORT, RESUME).contains(action)) { stopSelf(startId); return START_NOT_STICKY; }
        running = true; cancelled.set(false);
        LocalJobs.publish("preparing", 0, "", null);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(NOTIFICATION, notification());
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AutoSubtitle:LocalCaptions");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire(10 * 60 * 1000L);
        renewWakeAt = SystemClock.elapsedRealtime() + 5 * 60 * 1000L;
        main.post(ticker);
        executor.execute(() -> work(intent, startId));
        return START_NOT_STICKY;
    }
    private void check() { if (cancelled.get()) throw new CancellationException("Cancelled"); }
    private void work(Intent intent, int startId) {
        String terminal = "error", detail = "Processing did not complete.", savedResult = null;
        try {
            boolean generate = GENERATE.equals(intent.getAction()) || RESUME.equals(intent.getAction());
            JobCheckpoint job = RESUME.equals(intent.getAction()) ? JobCheckpoint.read(this) :
                    (generate ? new JobCheckpoint(intent.getData(), intent.getStringExtra("model"),
                            intent.getStringExtra("language") == null ? "auto" : intent.getStringExtra("language"),
                            intent.getStringExtra("name"), intent.getBooleanExtra("precise", false), intent.getBooleanExtra("turbo", true)) : null);
            String model = job == null ? intent.getStringExtra("model") : job.model;
            String language = job == null ? intent.getStringExtra("language") : job.language;
            if (language == null) language = "auto";
            if (!Arrays.asList("auto", "en", "ar", "fa", "tr", "de", "fr", "es", "it", "pt", "ru", "zh", "ja", "ko").contains(language))
                throw new IllegalArgumentException("Unsupported spoken language. Stock Whisper does not support Kurdish.");
            if (job != null && !RESUME.equals(intent.getAction())) job.save(this);
            Uri imported = IMPORT.equals(intent.getAction()) ? intent.getData() : null;
            File file = models.prepare(model, imported, cancelled::get,
                    (stage, pct) -> LocalJobs.publish(stage, pct, model, null));
            check();
            if (!generate) {
                terminal = "done"; detail = getString(R.string.model_ready);
                return;
            }
            Uri media = job.media;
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
            CaptionFiles.Collector collector = job.collector;
            final String[] selectedLanguage = {language};
            duration = job.duration; offset = job.nextSeconds;
            LocalJobs.publish("decoding", 0, model, null);
            final long started = SystemClock.elapsedRealtime();
            final double resumedAt = job.nextSeconds;
            final String engineDetail = model + (job.turbo ? " · TURBO" : " · balanced") + " · " + WhisperBridge.BACKEND;
            final String[] liveDetail = {engineDetail};
            if (!job.completed) AudioDecoder.decode(this, media, job.nextSeconds, job.turbo ? 20 : 30, cancelled::get,
                    seconds -> { duration = seconds; job.duration = seconds; }, (samples, start, last) -> {
                check(); offset = start; span = samples.length / 16000.0;
                // Digital silence must not become sample text or hallucinated filler.
                double energy = 0;
                for (float sample : samples) energy += sample * sample;
                if (Math.sqrt(energy / samples.length) >= .00001) {
                    LocalJobs.publish("transcribing", duration > 0 ? (int) Math.min(99, start * 100 / duration) : -1, liveDetail[0], null);
                    int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
                    WhisperBridge.Segment[] result = WhisperBridge.transcribeMode(loaded, samples, selectedLanguage[0], threads, job.precise, job.turbo);
                    check();
                    if (result.length > 0 && selectedLanguage[0].equals("auto")) selectedLanguage[0] = WhisperBridge.language(loaded);
                    collector.append(result, start, span);
                }
                job.language = selectedLanguage[0];
                job.nextSeconds = start + span - (last ? 0 : PcmWindow.OVERLAP / (double) PcmWindow.RATE);
                job.completed = last;
                job.save(this);
                double elapsed = (SystemClock.elapsedRealtime() - started) / 1000.0;
                double processed = job.nextSeconds - resumedAt;
                String timing = processed > 0 ? String.format(java.util.Locale.ROOT,
                        "%s · RTF %.2f · ETA ~%d min", engineDetail, elapsed / processed,
                        Math.round(Math.max(0, duration - job.nextSeconds) * elapsed / processed / 60)) : engineDetail;
                liveDetail[0] = timing;
                LocalJobs.publish("transcribing", duration > 0 ? (int) Math.min(99, job.nextSeconds * 100 / duration) : -1, timing, null);
            });
            check();
            LocalJobs.publish("saving", 99, "", null);
            String result = CaptionFiles.save(this, collector.cues, media, job.name, model, selectedLanguage[0]);
            // Keep the completed audio checkpoint until the result pointer is durable too.
            if (!getSharedPreferences("local_captions", MODE_PRIVATE).edit().putString("last_result", result).commit())
                throw new java.io.IOException("Cannot save result settings. Free storage and tap Resume.");
            JobCheckpoint.clear(this);
            terminal = "done"; savedResult = result;
            double seconds = (SystemClock.elapsedRealtime() - started) / 1000.0;
            double audioSeconds = Math.max(0, duration - resumedAt);
            String metrics = String.format(java.util.Locale.ROOT, "%s · %.1f s / %.1f s audio · RTF %.2f",
                    engineDetail, seconds, audioSeconds, audioSeconds > 0 ? seconds / audioSeconds : 0);
            if (audioSeconds > 0) getSharedPreferences("local_captions", MODE_PRIVATE).edit().putString("last_performance", metrics).apply();
            else metrics = engineDetail + " · restored export (no new audio)";
            detail = (collector.cues.isEmpty() ? getString(R.string.no_speech) : getString(R.string.done)) + "\n" + metrics;
        } catch (Exception | LinkageError e) {
            boolean stopped = cancelled.get() || e instanceof CancellationException;
            terminal = stopped ? "cancelled" : "error";
            detail = stopped ? getString(R.string.cancelled) : (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally {
            synchronized (engineLock) { if (engine != 0) { WhisperBridge.close(engine); engine = 0; } }
            final String finalStage = terminal, finalDetail = detail, finalResult = savedResult;
            main.post(() -> {
                main.removeCallbacks(ticker);
                if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
                stopForeground(STOP_FOREGROUND_REMOVE);
                running = false;
                LocalJobs.publish(finalStage, finalStage.equals("done") ? 100 : 0, finalDetail, finalResult);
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
