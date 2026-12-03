package com.example.autosubtitle;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Recycled rows keep long films from allocating thousands of Android views. */
final class CaptionAdapter extends RecyclerView.Adapter<CaptionAdapter.Row> {
    interface Listener { void onCue(double start); }
    static final class Cue {
        final double start, end;
        final String text;
        Cue(JSONObject json) throws Exception {
            start = json.getDouble("start");
            end = json.getDouble("end");
            text = json.getString("text");
        }
    }
    private final List<Cue> cues = new ArrayList<>();
    private final Listener listener;
    CaptionAdapter(Listener listener) { this.listener = listener; }
    void setCues(JSONArray array) throws Exception {
        List<Cue> parsed = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) parsed.add(new Cue(array.getJSONObject(i)));
        cues.clear();
        cues.addAll(parsed);
        notifyDataSetChanged();
    }
    void clear() { cues.clear(); notifyDataSetChanged(); }
    String captionAt(double time) {
        // Cues are sorted and non-overlapping by the server.
        int lo = 0, hi = cues.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            Cue cue = cues.get(mid);
            if (time < cue.start) hi = mid - 1;
            else if (time >= cue.end) lo = mid + 1;
            else return cue.text;
        }
        return "";
    }
    @Override public Row onCreateViewHolder(ViewGroup parent, int type) {
        return new Row((Button) LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_cue, parent, false));
    }
    @Override public void onBindViewHolder(Row row, int position) {
        Cue cue = cues.get(position);
        row.button.setText(formatTime(cue.start) + " – " + formatTime(cue.end) + "\n" + cue.text);
        row.button.setOnClickListener(v -> listener.onCue(cue.start));
    }
    @Override public int getItemCount() { return cues.size(); }
    static String formatTime(double seconds) {
        int t = (int) seconds;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60);
    }
    static final class Row extends RecyclerView.ViewHolder {
        final Button button;
        Row(Button button) { super(button); this.button = button; }
    }
}
