package com.example.autosubtitle;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Full-screen error viewer shown after a crash. The uncaught-exception
 * handler passes the error summary and full stack trace via intent extras.
 */
public class CrashActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String error = getIntent().getStringExtra("error");
        String full = getIntent().getStringExtra("full");
        if (error == null) {
            error = "Unknown error";
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        TextView title = new TextView(this);
        title.setText("App crashed");
        title.setTextSize(20f);
        title.setPadding(0, 0, 0, 16);
        root.addView(title);

        TextView summary = new TextView(this);
        summary.setText(error);
        summary.setTextSize(14f);
        summary.setPadding(0, 0, 0, 16);
        root.addView(summary);

        ScrollView scroll = new ScrollView(this);
        TextView detail = new TextView(this);
        detail.setText(full == null ? "" : full);
        detail.setTextSize(11f);
        scroll.addView(detail);
        root.addView(scroll);

        Button ok = new Button(this);
        ok.setText("OK");
        ok.setOnClickListener(v -> finishAffinity());
        root.addView(ok);

        setContentView(root);
    }
}
