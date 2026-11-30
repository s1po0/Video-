package com.example.autosubtitle;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.Menu;
import android.view.MenuItem;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Auto Subtitle — mobile shell.
 *
 * This APK is a WebView wrapper around the Flask web UI (app.py). The actual
 * transcription engine (Whisper + ffmpeg) runs on the user's PC/server that
 * hosts app.py; the phone only shows the interface. Point the app at that
 * server's address in the settings menu.
 */
public class MainActivity extends AppCompatActivity {

    private static final String PREF = "autosub_prefs";
    private static final String KEY_URL = "server_url";
    private static final String DEFAULT_URL = "http://192.168.1.10:5000";

    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webView);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        webView.setWebViewClient(new WebViewClient());

        webView.loadUrl(getServerUrl());
    }

    private String getServerUrl() {
        SharedPreferences prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        String url = prefs.getString(KEY_URL, null);
        return url != null ? url : DEFAULT_URL;
    }

    private void saveServerUrl(String url) {
        getSharedPreferences(PREF, MODE_PRIVATE)
                .edit().putString(KEY_URL, url).apply();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_server) {
            openServerDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void openServerDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("http://192.168.x.x:5000");
        input.setText(getServerUrl());
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(this)
                .setTitle("بۆردەی سەرچاوە — Server URL")
                .setMessage("ئادریسی وێب ئەپەکە داتخۆنە — Enter the address of app.py running on your PC")
                .setView(input)
                .setPositiveButton("پاشەكشە — Save", (d, w) -> {
                    String url = input.getText().toString().trim();
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        url = "http://" + url;
                    }
                    saveServerUrl(url);
                    webView.loadUrl(url);
                    Toast.makeText(this, "سڕ멥 بوو — Saved", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("وەستاند — Cancel", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
