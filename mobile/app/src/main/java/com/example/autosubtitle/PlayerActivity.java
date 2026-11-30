package com.example.autosubtitle;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Auto Subtitle: player screen.
 *
 * Plays the uploaded media from the backend and overlays the active caption.
 * Tap a cue to seek. The caption engine already ran on the server.
 */
public class PlayerActivity extends AppCompatActivity {

    static final String EXTRA_MEDIA = "media_url";
    static final String EXTRA_CUES = "cues";

    private VideoView video;
    private TextView caption;
    private Button ccBtn;
    private LinearLayout cueListView;
    private TextView noCuesView;

    private final List<MainActivity.Cue> cues = new ArrayList<>();
    private boolean ccOn = true;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (video.isPlaying()) {
                renderCaption(currentTime());
            }
            handler.postDelayed(this, 200);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        video = findViewById(R.id.video);
        caption = findViewById(R.id.caption);
        ccBtn = findViewById(R.id.ccBtn);
        cueListView = findViewById(R.id.cueList);
        noCuesView = new TextView(this);
        noCuesView.setText(R.string.no_cues);
        noCuesView.setTextColor(getResources().getColor(R.color.muted));
        noCuesView.setPadding(12, 12, 12, 12);

        String media = getIntent().getStringExtra(EXTRA_MEDIA);
        ArrayList<MainActivity.Cue> passed = getIntent().getParcelableArrayListExtra(EXTRA_CUES);
        if (passed != null) cues.addAll(passed);

        if (media != null && !media.isEmpty()) {
            video.setVideoURI(Uri.parse(media));
            video.setOnPreparedListener(mp -> {
                video.start();
                handler.post(poll);
            });
        }

        ccBtn.setOnClickListener(v -> {
            ccOn = !ccOn;
            ccBtn.setAlpha(ccOn ? 1f : 0.45f);
            renderCaption(currentTime());
        });

        renderCues();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(poll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (video.isPlaying()) {
            handler.post(poll);
        }
    }

    private double currentTime() {
        return video.getCurrentPosition() / 1000.0;
    }

    private void renderCaption(double t) {
        if (!ccOn) {
            caption.setVisibility(View.GONE);
            return;
        }
        for (MainActivity.Cue c : cues) {
            if (t >= c.start && t < c.end) {
                caption.setText(c.text);
                caption.setVisibility(View.VISIBLE);
                return;
            }
        }
        caption.setVisibility(View.GONE);
    }

    private void renderCues() {
        cueListView.removeAllViews();
        if (cues.isEmpty()) {
            cueListView.addView(noCuesView);
            return;
        }
        for (MainActivity.Cue c : cues) {
            Button btn = (Button) getLayoutInflater().inflate(R.layout.item_cue, cueListView, false);
            btn.setText(fmt(c.start) + " - " + fmt(c.end) + "\n" + c.text);
            btn.setOnClickListener(v -> {
                video.seekTo((int) (c.start * 1000));
                video.start();
                handler.post(poll);
            });
            cueListView.addView(btn);
        }
    }

    private String fmt(double t) {
        int m = (int) (t / 60), s = (int) (t % 60);
        return String.format("%02d:%02d", m, s);
    }
}
