package com.example.autosubtitle;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONObject;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Uses a private result file, not a potentially megabyte-sized Binder extra. */
public class PlayerActivity extends AppCompatActivity {
    private VideoView video;
    private TextView caption;
    private CaptionAdapter captions;
    private boolean ccOn = true, resumed, prepared, wasPlaying = true;
    private int position;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!resumed || !prepared) return;
            String text = ccOn ? captions.captionAt(video.getCurrentPosition() / 1000.0) : "";
            caption.setText(text);
            caption.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            // Update even while paused: seeking must also change the caption.
            ui.postDelayed(this, 100);
        }
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_player);
        video = findViewById(R.id.video);
        caption = findViewById(R.id.caption);
        Button cc = findViewById(R.id.ccBtn);
        position = state == null ? (int) (getIntent().getDoubleExtra("start", 0) * 1000)
                : state.getInt("position");
        ccOn = state == null || state.getBoolean("cc", true);
        wasPlaying = state == null || state.getBoolean("playing", true);
        cc.setAlpha(ccOn ? 1f : .45f);
        cc.setOnClickListener(v -> { ccOn = !ccOn; cc.setAlpha(ccOn ? 1f : .45f); });
        captions = new CaptionAdapter(start -> {
            position = (int) (start * 1000);
            video.seekTo(position);
            video.start();
            wasPlaying = true;
        });
        RecyclerView list = findViewById(R.id.cueList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(captions);
        MediaController controller = new MediaController(this);
        controller.setAnchorView(video);
        video.setMediaController(controller);
        video.setOnPreparedListener(mp -> {
            prepared = true;
            video.seekTo(position);
            if (resumed && wasPlaying) video.start();
            scheduleTick();
        });
        video.setOnCompletionListener(mp -> wasPlaying = false);
        video.setOnErrorListener((mp, what, extra) -> {
            Toast.makeText(this, R.string.playback_error, Toast.LENGTH_LONG).show();
            return true;
        });
        final String name = getIntent().getStringExtra("result_file");
        final String server = getIntent().getStringExtra("server");
        if (name == null || !name.equals(new File(name).getName()) || server == null) { finish(); return; }
        io.execute(() -> {
            try {
                JSONObject job = MainActivity.readResult(new File(getFilesDir(), name));
                String media = job.getString("media_url");
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    try {
                        captions.setCues(job.getJSONArray("cues"));
                        video.setVideoURI(Uri.parse(server + media));
                    } catch (Exception e) { fail(); }
                });
            } catch (Exception e) { ui.post(this::fail); }
        });
    }
    private void fail() {
        Toast.makeText(this, R.string.playback_error, Toast.LENGTH_LONG).show();
        finish();
    }
    private void scheduleTick() {
        ui.removeCallbacks(tick);
        if (resumed && prepared) ui.post(tick);
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (prepared && wasPlaying) video.start();
        scheduleTick();
    }
    @Override protected void onPause() {
        resumed = false;
        if (prepared) {
            position = video.getCurrentPosition();
            wasPlaying = video.isPlaying();
            video.pause();
        }
        ui.removeCallbacks(tick);
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("position", prepared ? video.getCurrentPosition() : position);
        out.putBoolean("cc", ccOn);
        out.putBoolean("playing", resumed && prepared ? video.isPlaying() : wasPlaying);
        super.onSaveInstanceState(out);
    }
    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        video.stopPlayback();
        super.onDestroy();
    }
}
