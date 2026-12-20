package com.inanna.jxlactose.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;

class IOHelperTest
{

    private static byte[] data(int length)
    {
        byte[] data = new byte[length];
        for (int i = 0; i < length; i++) {
            data[i] = (byte)(i * 31 + 7);
        }
        return data;
    }

    /** Returns at most 3 bytes per read, like a slow network stream */
    private static InputStream trickle(byte[] data)
    {
        return new FilterInputStream(new ByteArrayInputStream(data)) {
            @Override
            public int read(byte[] b, int off, int len)
                throws IOException
            {
                return super.read(b, off, Math.min(len, 3));
            }
        };
    }

    @Test
    void readBytesReadsExactlyLength()
        throws IOException
    {
        byte[] data = data(20000);
        InputStream in = new ByteArrayInputStream(data);
        byte[] result = IOHelper.readBytes(in, 12345);
        assertEquals(12345, result.length);
        for (int i = 0; i < result.length; i++) {
            assertEquals(data[i], result[i]);
        }
        // the rest is left in the stream
        assertEquals(data[12345], (byte)in.read());
    }

    @Test
    void readBytesGrowsBeyondTheInitialSize()
        throws IOException
    {
        // larger than the 1 MiB allocated up front, and not a power of two times it
        byte[] data = data((3 << 20) + 12345);
        InputStream in = new ByteArrayInputStream(data);
        assertArrayEquals(data, IOHelper.readBytes(in, data.length));
        assertEquals(-1, in.read());
    }

    @Test
    void readBytesHandlesShortReads()
        throws IOException
    {
        byte[] data = data(100);
        assertArrayEquals(data, IOHelper.readBytes(trickle(data), 100));
    }

    @Test
    void readBytesZeroLength()
        throws IOException
    {
        assertArrayEquals(new byte[0], IOHelper.readBytes(new ByteArrayInputStream(new byte[0]), 0));
    }

    @Test
    void readBytesThrowsOnEofWithoutAllocatingLength()
    {
        // a corrupt length near Integer.MAX_VALUE fails with EOFException, not OutOfMemoryError
        InputStream in = new ByteArrayInputStream(data(10));
        EOFException ex = assertThrows(EOFException.class, () -> IOHelper.readBytes(in, Integer.MAX_VALUE - 8));
        assertEquals("Expected " + (Integer.MAX_VALUE - 8) + " bytes, got 10", ex.getMessage());
    }

    @Test
    void readBytesRejectsNegativeLength()
    {
        assertThrows(InvalidBitstreamException.class,
            () -> IOHelper.readBytes(new ByteArrayInputStream(new byte[0]), -1));
    }
}
