package com.example.autosubtitle;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class LocalCaptionTest {
    @Test public void resamplesBoundedOverlappingWindows() throws Exception {
        List<Double> offsets = new ArrayList<>(); List<Integer> sizes = new ArrayList<>();
        PcmWindow window = new PcmWindow((pcm, offset, last) -> { offsets.add(offset); sizes.add(pcm.length); });
        window.configure(48000, 1.25);
        for (int i = 0; i < 65 * 48000; i++) window.add(.1f);
        window.finish();
        assertEquals(Arrays.asList(1.25, 30.25, 59.25), offsets);
        assertEquals(Arrays.asList(480000, 480000, 112000), sizes);
    }
    @Test public void tinyAudioDoesNotDisappear() throws Exception {
        List<float[]> arrays = new ArrayList<>();
        PcmWindow window = new PcmWindow((pcm, offset, last) -> arrays.add(pcm));
        window.configure(16000, 0);
        for (int i = 0; i < 100; i++) window.add(i == 0 ? Float.NaN : .5f);
        window.finish();
        assertEquals(1, arrays.size()); assertEquals(100, arrays.get(0).length);
        assertEquals(0, arrays.get(0)[0], 0);
    }
    @Test public void exactWindowDoesNotRepeatOverlapOnlyTail() throws Exception {
        List<float[]> arrays = new ArrayList<>();
        PcmWindow window = new PcmWindow((pcm, offset, last) -> arrays.add(pcm));
        window.configure(16000, 0);
        for (int i = 0; i < PcmWindow.WINDOW; i++) window.add(.1f);
        window.finish(); assertEquals(1, arrays.size());
    }
    @Test public void timestampCarriesMilliseconds() {
        assertEquals("01:00:00,000", CaptionFiles.timestamp(3599.9996, ','));
        assertEquals("00:00:00.000", CaptionFiles.timestamp(-1, '.'));
    }
    @Test public void linesPreserveUnicodeAndStayWithinBounds() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 90; i++) text.append("سڵاو ");
        List<String> lines = CaptionFiles.lines(text.toString());
        for (String line : lines) assertTrue(line.codePointCount(0, line.length()) <= 42);
        assertEquals(text.toString().replace(" ", ""), String.join("", lines).replace(" ", ""));
    }
    @Test public void overlappingSegmentsCannotOverlapCues() {
        CaptionFiles.Collector collector = new CaptionFiles.Collector();
        collector.append(new WhisperBridge.Segment[]{new WhisperBridge.Segment(28, 30, "Hello")}, 0, 30);
        collector.append(new WhisperBridge.Segment[]{new WhisperBridge.Segment(0, 1, "Hello"),
                new WhisperBridge.Segment(1, 2, "world")}, 29, 5);
        assertEquals(2, collector.cues.size());
        assertTrue(collector.cues.get(0).end <= collector.cues.get(1).start);
    }
    @Test public void turboWindowsAreTwentySecondsWithOriginalTimelineAndOverlap() throws Exception {
        List<Double> offsets = new ArrayList<>(); List<Integer> sizes = new ArrayList<>();
        PcmWindow window = new PcmWindow((pcm, offset, last) -> { offsets.add(offset); sizes.add(pcm.length); }, 20);
        window.configure(16000, 5);
        for (int i = 0; i < 44 * 16000; i++) window.add(.1f);
        window.finish();
        assertEquals(Arrays.asList(5.0, 24.0, 43.0), offsets);
        assertEquals(Arrays.asList(320000, 320000, 96000), sizes);
    }
}
