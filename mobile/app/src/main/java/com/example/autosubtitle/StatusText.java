package com.example.autosubtitle;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.textclassifier.TextClassifier;
import android.widget.TextView;

/** Live text must not start Android's asynchronous smart-selection/layout animation. */
final class StatusText {
    static void configure(TextView view) {
        view.setTextIsSelectable(false);
        view.setLongClickable(false);
        view.setTextClassifier(TextClassifier.NO_OP);
    }
    static void copy(Context context, CharSequence text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            // A plain immutable snapshot: no selection handles or outstanding classifier task.
            clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text.toString()));
        }
    }
}
