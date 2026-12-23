package com.inanna.jxlactose.awt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.imageio.IIOException;

import org.junit.jupiter.api.Test;

class DecodeMemoryLimitTest
{

    @Test
    void estimatesRgbGrayAndExtraChannels()
    {
        assertEquals(128L * 128L * 3L * 4L, DecodeMemoryLimit.estimateDecodedBytes(128, 128, 3));
        assertEquals(64L * 48L * 1L * 4L, DecodeMemoryLimit.estimateDecodedBytes(64, 48, 1));
        assertEquals(64L * 48L * 4L * 4L, DecodeMemoryLimit.estimateDecodedBytes(64, 48, 4));
    }

    @Test
    void zeroSizeOrChannelsEstimatesZero()
    {
        assertEquals(0L, DecodeMemoryLimit.estimateDecodedBytes(0, 128, 3));
        assertEquals(0L, DecodeMemoryLimit.estimateDecodedBytes(128, 0, 3));
        assertEquals(0L, DecodeMemoryLimit.estimateDecodedBytes(128, 128, 0));
    }

    @Test
    void overflowReportsMaxLong()
    {
        assertEquals(Long.MAX_VALUE, DecodeMemoryLimit.estimateDecodedBytes(Integer.MAX_VALUE, Integer.MAX_VALUE, 3));
        assertEquals(Long.MAX_VALUE,
            DecodeMemoryLimit.estimateDecodedBytes(1 << 30, 1 << 30, Integer.MAX_VALUE));
    }

    @Test
    void rejectsNegativeDimensions()
    {
        assertThrows(IllegalArgumentException.class, () -> DecodeMemoryLimit.estimateDecodedBytes(-1, 1, 3));
        assertThrows(IllegalArgumentException.class, () -> DecodeMemoryLimit.estimateDecodedBytes(1, -1, 3));
        assertThrows(IllegalArgumentException.class, () -> DecodeMemoryLimit.estimateDecodedBytes(1, 1, -1));
    }

    @Test
    void defaultMaxIsHalfHeapCappedAtTwoGib()
    {
        assertEquals(512L * 1024L * 1024L, DecodeMemoryLimit.defaultMaxDecodedBytes(1024L * 1024L * 1024L));
        assertEquals(DecodeMemoryLimit.ABSOLUTE_CAP_BYTES,
            DecodeMemoryLimit.defaultMaxDecodedBytes(8L * 1024L * 1024L * 1024L));
        assertEquals(1L, DecodeMemoryLimit.defaultMaxDecodedBytes(0L));
        assertEquals(1L, DecodeMemoryLimit.defaultMaxDecodedBytes(1L));
        long runtimeDefault = DecodeMemoryLimit.defaultMaxDecodedBytes();
        assertTrue(runtimeDefault > 0L);
        assertTrue(runtimeDefault <= DecodeMemoryLimit.ABSOLUTE_CAP_BYTES);
        assertEquals(DecodeMemoryLimit.defaultMaxDecodedBytes(Runtime.getRuntime().maxMemory()), runtimeDefault);
    }

    @Test
    void parsesPositiveByteLimit()
        throws IIOException
    {
        assertEquals(1L, DecodeMemoryLimit.parseMaxDecodedBytes("1"));
        assertEquals(4096L, DecodeMemoryLimit.parseMaxDecodedBytes(" 4096 "));
    }

    @Test
    void rejectsInvalidPropertyValues()
    {
        IIOException empty = assertThrows(IIOException.class, () -> DecodeMemoryLimit.parseMaxDecodedBytes("  "));
        assertTrue(empty.getMessage().contains(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY));

        IIOException zero = assertThrows(IIOException.class, () -> DecodeMemoryLimit.parseMaxDecodedBytes("0"));
        assertTrue(zero.getMessage().contains("positive"));

        IIOException negative = assertThrows(IIOException.class, () -> DecodeMemoryLimit.parseMaxDecodedBytes("-8"));
        assertTrue(negative.getMessage().contains("positive"));

        IIOException text = assertThrows(IIOException.class, () -> DecodeMemoryLimit.parseMaxDecodedBytes("2GiB"));
        assertTrue(text.getMessage().contains("2GiB"));
        assertTrue(text.getCause() instanceof NumberFormatException);
    }

    @Test
    void configuredMaxUsesPropertyWhenSet()
        throws IIOException
    {
        String previous = System.getProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY);
        try {
            System.clearProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY);
            assertEquals(DecodeMemoryLimit.defaultMaxDecodedBytes(), DecodeMemoryLimit.configuredMaxDecodedBytes());

            System.setProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY, "12345");
            assertEquals(12345L, DecodeMemoryLimit.configuredMaxDecodedBytes());

            System.setProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY, "nope");
            assertThrows(IIOException.class, DecodeMemoryLimit::configuredMaxDecodedBytes);
        } finally {
            if (previous == null) {
                System.clearProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY);
            } else {
                System.setProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY, previous);
            }
        }
    }
}
