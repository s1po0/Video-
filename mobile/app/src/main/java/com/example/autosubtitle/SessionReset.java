package com.example.autosubtitle;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.io.IOException;

/** Reset generated app results, never the models, source document or exported files. */
final class SessionReset {
    static void clear(Context context) throws IOException {
        synchronized (LocalJobs.class) {
            if (LocalJobs.get().active()) throw new IllegalStateException("Stop processing before resetting.");
            SharedPreferences prefs = context.getSharedPreferences("local_captions", Context.MODE_PRIVATE);
            boolean saved = prefs.edit().remove("last_result").remove("media").remove("name")
                    .remove("export_id").remove("export_extension").remove("last_performance").commit();
            if (!saved) throw new IOException("Cannot save reset settings. Please free storage and try again.");
            LocalJobs.reset();
            JobCheckpoint.clear(context);
            remove(new File(context.getFilesDir(), "results"));
        }
    }
    private static void remove(File file) throws IOException {
        if (!file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Cannot read saved caption folder.");
            for (File child : children) remove(child);
        }
        if (!file.delete()) throw new IOException("Some private caption files could not be removed. Try resetting again.");
    }
}
