package com.example.autosubtitle;

import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.view.textclassifier.TextClassifier;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.*;

/** Regression for SelectionActionModeHelper receiving a null Layout after live text changes. */
@RunWith(AndroidJUnit4.class)
public class StatusSelectionTest {
    @Test public void changingStatusNeverStartsSmartSelection() {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LocalJobs.initialize(app); LocalJobs.publish("error", 0, "Status selection regression", null);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                TextView status = activity.findViewById(R.id.status);
                assertSafe(status);
                for (int i = 0; i < 40; i++) {
                    status.setText("Progress changed " + i);
                    status.requestLayout();
                    status.performLongClick();
                    assertFalse(status.hasSelection());
                }
                assertSafe(status);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.recreate();
            scenario.onActivity(activity -> assertSafe(activity.findViewById(R.id.status)));
        } finally { LocalJobs.reset(); }
    }
    @Test public void copyButtonCopiesSnapshotWithoutTextSelection() {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LocalJobs.initialize(app); LocalJobs.publish("error", 0, "Example error for copy", null);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            final String[] expected = new String[1];
            scenario.onActivity(activity -> expected[0] = ((TextView) activity.findViewById(R.id.status)).getText().toString());
            onView(withId(R.id.copyStatus)).perform(scrollTo(), click());
            scenario.onActivity(activity -> {
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                assertNotNull(clipboard.getPrimaryClip());
                assertEquals(expected[0], clipboard.getPrimaryClip().getItemAt(0).getText().toString());
                TextView status = activity.findViewById(R.id.status);
                assertSafe(status); assertFalse(status.hasSelection());
            });
            LocalJobs.reset(); scenario.recreate();
            scenario.onActivity(activity -> assertEquals(View.GONE, activity.findViewById(R.id.copyStatus).getVisibility()));
        } finally { LocalJobs.reset(); }
    }
    private static void assertSafe(TextView status) {
        assertFalse(status.isTextSelectable());
        assertFalse(status.isLongClickable());
        assertSame(TextClassifier.NO_OP, status.getTextClassifier());
    }
}
