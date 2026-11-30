package com.example.autosubtitle;

import android.app.AlertDialog;
import android.app.Application;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Application entry point. Installs a default uncaught-exception handler so a
 * crash shows its error in a dialog (and writes the full trace to crash.log),
 * making the cause readable without logcat.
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

            String msg = throwable.getClass().getName();
            if (throwable.getMessage() != null) {
                msg += ": " + throwable.getMessage();
            }

            AlertDialog.Builder b = new AlertDialog.Builder(this);
            b.setTitle("App crashed");
            b.setMessage(msg + "\n\nFull log saved to crash.log");
            b.setPositiveButton("OK", (d, w) -> {
            });
            b.show();
        });
    }
}
