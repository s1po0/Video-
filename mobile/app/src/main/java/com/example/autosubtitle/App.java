package com.example.autosubtitle;

import android.content.Intent;
import android.os.Process;
import android.app.Application;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Application entry point. Installs a default uncaught-exception handler that
 * writes the full stack trace to crash.log and then opens CrashActivity to
 * show the error on screen (a dialog cannot be shown from an Application
 * context, so a dedicated activity is used instead).
 */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            StringWriter sw = new StringWriter();
            throwable.printStackTrace(new PrintWriter(sw));
            String full = sw.toString();

            try {
                FileWriter fw = new FileWriter(getFilesDir() + "/crash.log", true);
                fw.write(full + "\n\n----------\n\n");
                fw.close();
            } catch (Exception ignored) {
            }

            try {
                Intent intent = new Intent(this, CrashActivity.class);
                intent.putExtra("error", throwable.getClass().getName()
                        + (throwable.getMessage() != null
                        ? ": " + throwable.getMessage() : ""));
                intent.putExtra("full", full);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
            } catch (Exception ignored) {
            }

            Process.killProcess(Process.myPid());
        });
    }
}
