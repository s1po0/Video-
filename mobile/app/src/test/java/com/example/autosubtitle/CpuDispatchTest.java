package com.example.autosubtitle;

import org.junit.Test;
import static org.junit.Assert.*;

public class CpuDispatchTest {
    @Test public void requiresBothScalarAndVectorFp16() {
        assertEquals("caption_whisper", NativeCpu.libraryName(false, 0));
        assertEquals("caption_whisper", NativeCpu.libraryName(false, 1L << 9));
        assertEquals("caption_whisper", NativeCpu.libraryName(false, 1L << 10));
        assertEquals("caption_whisper_fp16", NativeCpu.libraryName(false, (1L << 9) | (1L << 10)));
    }
    @Test public void explicitPortableOverrideCannotEnableUnsafeInstructions() {
        assertEquals("caption_whisper", NativeCpu.libraryName(true, -1));
        assertEquals("caption_whisper", NativeCpu.libraryName(false, (1L << 20) | 1));
    }
    @Test public void integerVariantNeedsEveryFeatureAndBothCapabilityBanks() {
        long fp16 = (1L << 9) | (1L << 10), dot = 1L << 20, i8mm = 1L << 13;
        assertEquals("caption_whisper_i8mm", NativeCpu.libraryName(false, false, fp16 | dot, i8mm));
        assertEquals("caption_whisper_fp16", NativeCpu.libraryName(false, false, fp16 | dot, 0));
        assertEquals("caption_whisper_fp16", NativeCpu.libraryName(false, false, fp16, i8mm));
        assertEquals("caption_whisper", NativeCpu.libraryName(false, false, dot, i8mm));
        assertEquals("caption_whisper_fp16", NativeCpu.libraryName(false, true, fp16 | dot, i8mm));
        assertEquals("caption_whisper", NativeCpu.libraryName(true, false, fp16 | dot, i8mm));
    }
}
