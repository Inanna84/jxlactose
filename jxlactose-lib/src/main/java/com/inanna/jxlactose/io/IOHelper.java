package com.inanna.jxlactose.io;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public final class IOHelper
{

    /** The most {@link #readBytes} allocates before any data is read */
    private static final int READ_BYTES_INITIAL_SIZE = 1 << 20;

    /**
     * Reads exactly {@code length} bytes. Unlike allocating a buffer of {@code length} bytes up front,
     * memory beyond the first MiB is only allocated as data is actually read, so a corrupt length can't cause huge
     * allocations.
     *
     * @throws EOFException if fewer than {@code length} bytes are available
     */
    public static byte[] readBytes(InputStream in, int length)
        throws IOException
    {
        if (length < 0) {
            throw new InvalidBitstreamException("Negative length: " + length);
        }
        // Read straight into the result, growing it (capped at length) as it fills up: the final array has
        // exactly length bytes, and lengths up to READ_BYTES_INITIAL_SIZE are read without any copying
        byte[] result = new byte[Math.min(length, READ_BYTES_INITIAL_SIZE)];
        int pos = 0;
        while (pos < length) {
            if (pos == result.length) {
                result = Arrays.copyOf(result, (int)Math.min(length, 2L * result.length));
            }
            int count = in.read(result, pos, result.length - pos);
            if (count <= 0) {
                throw new EOFException(String.format("Expected %d bytes, got %d", length, pos));
            }
            pos += count;
        }
        return result;
    }

    /**
     * @return How much wasn't read due to EOF
     */
    public static int readFully(InputStream in, byte[] buffer)
        throws IOException
    {
        return readFully(in, buffer, 0, buffer.length);
    }

    /**
     * @return How much wasn't read due to EOF
     */
    public static int readFully(InputStream in, byte[] buffer, int offset, int len)
        throws IOException
    {
        int remaining = len;
        while (remaining > 0) {
            int count = in.read(buffer, offset + len - remaining, remaining);
            if (count <= 0) {
                break;
            }
            remaining -= count;
        }
        return remaining;
    }

    /**
     * @return How much wasn't read due to EOF
     */
    public static long skipFully(InputStream in, long n)
        throws IOException
    {
        long remaining = n;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            remaining -= skipped;
            if (skipped == 0) {
                break;
            }
        }

        if (remaining == 0) {
            return 0;
        }

        byte[] buffer = new byte[4096];
        while (remaining > buffer.length) {
            int k = readFully(in, buffer);
            remaining = remaining - buffer.length + k;
            if (k != 0) {
                return remaining;
            }
        }

        return readFully(in, buffer, 0, (int)remaining);
    }

    private IOHelper()
    {
    }
}
