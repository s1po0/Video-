package com.example.autosubtitle;

import android.content.Intent;
import android.os.Process;
import android.app.Application;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Application entry point. Installs a default uncaught-exception handler that
 * writes the full stack trace to crash.log (internal and external files dir)
 * and then opens CrashActivity to show the error on screen. A dialog cannot
 * be shown from an Application context, so a dedicated activity is used.
 */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            StringWriter sw = new StringWriter();
            throwable.printStackTrace(new PrintWriter(sw));
            String full = sw.toString();

            writeLog(getFilesDir(), full);
            try {
                File ext = getExternalFilesDir(null);
                if (ext != null) {
                    writeLog(ext, full);
                }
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

    private static void writeLog(File dir, String full) {
        try {
            FileWriter fw = new FileWriter(new File(dir, "crash.log"), true);
            fw.write(full + "\n\n----------\n\n");
            fw.close();
        } catch (Exception ignored) {
        }
    }
}
