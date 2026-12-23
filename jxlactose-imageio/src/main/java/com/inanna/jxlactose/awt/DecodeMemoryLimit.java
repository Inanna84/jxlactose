package com.inanna.jxlactose.awt;

import javax.imageio.IIOException;

import com.inanna.jxlactose.bundle.ImageHeader;
import com.inanna.jxlactose.util.Dimension;

/**
 * Estimates decoder buffer memory from a JPEG XL header and refuses images above a configurable limit.
 */
final class DecodeMemoryLimit
{

    static final String MAX_DECODED_BYTES_PROPERTY = "com.inanna.jxlactose.imageio.maxDecodedBytes";

    /** Absolute default cap so a large heap still rejects a single huge decode. */
    static final long ABSOLUTE_CAP_BYTES = 2L * 1024L * 1024L * 1024L;

    static final int BYTES_PER_SAMPLE = 4;

    private DecodeMemoryLimit()
    {
    }

    /**
     * {@code width × height × channels × 4}, using {@code long} arithmetic. Overflow is reported as
     * {@link Long#MAX_VALUE}.
     */
    static long estimateDecodedBytes(int width, int height, int channels)
    {
        if (width < 0 || height < 0 || channels < 0) {
            throw new IllegalArgumentException(
                "width, height and channels must be non-negative: " + width + ", " + height + ", " + channels);
        }
        try {
            long pixels = Math.multiplyExact((long)width, (long)height);
            long samples = Math.multiplyExact(pixels, (long)channels);
            return Math.multiplyExact(samples, (long)BYTES_PER_SAMPLE);
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    static long estimateDecodedBytes(ImageHeader header)
    {
        Dimension size = header.getOrientedSize();
        return estimateDecodedBytes(size.width, size.height, header.getTotalChannelCount());
    }

    static long defaultMaxDecodedBytes()
    {
        return defaultMaxDecodedBytes(Runtime.getRuntime().maxMemory());
    }

    static long defaultMaxDecodedBytes(long maxMemory)
    {
        long halfHeap = maxMemory <= 1L ? 1L : maxMemory / 2L;
        return Math.min(halfHeap, ABSOLUTE_CAP_BYTES);
    }

    /**
     * Maximum decoded size from {@link #MAX_DECODED_BYTES_PROPERTY}, or {@link #defaultMaxDecodedBytes()} when
     * unset.
     */
    static long configuredMaxDecodedBytes()
        throws IIOException
    {
        String property = System.getProperty(MAX_DECODED_BYTES_PROPERTY);
        if (property == null) {
            return defaultMaxDecodedBytes();
        }
        return parseMaxDecodedBytes(property);
    }

    static long parseMaxDecodedBytes(String property)
        throws IIOException
    {
        String trimmed = property.trim();
        if (trimmed.isEmpty()) {
            throw new IIOException("Invalid " + MAX_DECODED_BYTES_PROPERTY + ": empty value");
        }
        try {
            long value = Long.parseLong(trimmed);
            if (value <= 0L) {
                throw new IIOException(
                    "Invalid " + MAX_DECODED_BYTES_PROPERTY + ": must be a positive number of bytes, got " + trimmed);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IIOException("Invalid " + MAX_DECODED_BYTES_PROPERTY + ": " + trimmed, e);
        }
    }

    static void check(ImageHeader header, long maxBytes)
        throws IIOException
    {
        long estimate = estimateDecodedBytes(header);
        if (estimate > maxBytes) {
            Dimension size = header.getOrientedSize();
            throw new IIOException(String.format(
                "JPEG XL image too large to decode: %dx%d, %d channels, estimated %d bytes exceeds limit of %d bytes",
                size.width, size.height, header.getTotalChannelCount(), estimate, maxBytes));
        }
    }
}
