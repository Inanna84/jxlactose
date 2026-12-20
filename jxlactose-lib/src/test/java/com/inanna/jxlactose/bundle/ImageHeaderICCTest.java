package com.inanna.jxlactose.bundle;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.inanna.jxlactose.io.BitWriter;
import com.inanna.jxlactose.io.Bitreader;
import com.inanna.jxlactose.io.InvalidBitstreamException;
import com.inanna.jxlactose.io.Loggers;

class ImageHeaderICCTest
{

    /** ICC varint of Integer.MAX_VALUE */
    private static final int[] MAX_VARINT = {0xFF, 0xFF, 0xFF, 0xFF, 0x07};

    private static byte[] bytes(int[]... parts)
    {
        int length = 0;
        for (int[] part : parts) {
            length += part.length;
        }
        byte[] result = new byte[length];
        int pos = 0;
        for (int[] part : parts) {
            for (int b : part) {
                result[pos++] = (byte)b;
            }
        }
        return result;
    }

    /**
     * An entropy stream for the 41 ICC contexts that decodes {@code symbol} for every symbol without reading any bits:
     * no LZ77, one cluster, a prefix code of one symbol from an alphabet of 129. Padded, because the entropy decoder
     * reads ahead.
     */
    private static Bitreader constantSymbolStream(BitWriter writer, int symbol)
    {
        writer.bits(0, 1); // no LZ77
        writer.bits(1, 1).bits(0, 2); // simple clustering, 0 bits per context: one cluster
        writer.bits(1, 1); // prefix codes
        writer.bits(15, 4); // hybrid integer config: split exponent 15, token = value
        writer.bits(1, 1).bits(7, 4).bits(0, 7); // alphabet size 1 + (1 << 7) + 0
        writer.bits(1, 2).bits(0, 2).bits(symbol, 8); // simple prefix code of one symbol
        return writer.reader(16);
    }

    @Test
    void readsConstantSymbolStream()
        throws IOException
    {
        // the encoded ICC is not decodable as a profile, but reading the stream itself works
        byte[] encoded = ImageHeader.readEncodedICC(Loggers.noop(),
            constantSymbolStream(new BitWriter().u64(20), 127));
        byte[] expected = new byte[20];
        Arrays.fill(expected, (byte)127);
        assertArrayEquals(expected, encoded);
    }

    @Test
    void rejectsTooLargeEncodedSize()
    {
        // libjxl's limit is 2^28 encoded bytes
        Bitreader reader = constantSymbolStream(new BitWriter().u64((1L << 28) + 1), 0);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.readEncodedICC(Loggers.noop(), reader));
        assertEquals("Too large encoded ICC profile: 268435457", ex.getMessage());
    }

    @Test
    void rejectsOutputSizeMuchSmallerThanEncodedSize()
    {
        // every byte is 127: output size 127, much smaller than the 100000 encoded bytes. Fails after 20 symbols.
        Bitreader reader = constantSymbolStream(new BitWriter().u64(100000), 127);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.readEncodedICC(Loggers.noop(), reader));
        assertEquals("Malformed ICC profile: output size 127 for 100000 encoded bytes", ex.getMessage());
    }

    @Test
    void rejectsSymbolsWithoutBits()
    {
        // output size 127 passes the preamble check for 65600 encoded bytes, but the symbols take no bits:
        // fails after 65536 symbols instead of decoding up to 2^28 symbols from a few bytes
        Bitreader reader = constantSymbolStream(new BitWriter().u64(65600), 127);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.readEncodedICC(Loggers.noop(), reader));
        assertEquals("Corrupted ICC stream: 65536 symbols from 7 bytes", ex.getMessage());
    }

    @Test
    void decodesHeaderOnlyProfile()
        throws IOException
    {
        // output size 4, no commands, 4 data bytes: the first 4 header bytes are predicted as the output size
        byte[] encoded = bytes(new int[] {4, 0}, new int[] {0, 0, 0, 0});
        assertArrayEquals(new byte[] {0, 0, 0, 4}, ImageHeader.decodeICC(encoded));
    }

    @Test
    void decodesProfileWithDataCommand()
        throws IOException
    {
        // output size 132 (varint 0x84 0x01), 3 command bytes: no tag list (tag count 0), then insert 4 data bytes;
        // 128 data bytes for the header and 4 for the insert command
        int[] data = new int[132];
        data[128] = 'a';
        data[129] = 'b';
        data[130] = 'c';
        data[131] = 'd';
        byte[] encoded = bytes(new int[] {0x84, 0x01, 3}, new int[] {0, 1, 4}, data);
        byte[] decoded = ImageHeader.decodeICC(encoded);
        assertEquals(132, decoded.length);
        assertArrayEquals(new byte[] {'a', 'b', 'c', 'd'}, Arrays.copyOfRange(decoded, 128, 132));
    }

    @Test
    void rejectsProfileEndingBeforeTheOutputSize()
    {
        // output size 140 (varint 0x8C 0x01), 1 command byte: no tag list, and no more commands, so the profile
        // ends after the 128 header bytes, 12 bytes short
        byte[] encoded = bytes(new int[] {0x8C, 0x01, 1}, new int[] {0}, new int[128]);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("ICC profile ended after 128 of 140 bytes", ex.getMessage());
    }

    @Test
    void rejectsDataLeftAfterTheHeader()
    {
        // output size 4, no commands, but 5 data bytes for a header of 4
        byte[] encoded = bytes(new int[] {4, 0}, new int[] {0, 0, 0, 0, 0});
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("ICC profile used 4 of 5 data bytes", ex.getMessage());
    }

    @Test
    void rejectsCommandsLeftAfterTheHeader()
    {
        // output size 4 is all header, but there is a command byte
        byte[] encoded = bytes(new int[] {4, 1}, new int[] {0}, new int[] {0, 0, 0, 0});
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("ICC command stream ended at byte 2, not at 3", ex.getMessage());
    }

    @Test
    void rejectsDataLeftAfterTheCommands()
    {
        // as in decodesProfileWithDataCommand, with one more data byte that no command uses
        byte[] encoded = bytes(new int[] {0x84, 0x01, 3}, new int[] {0, 1, 4}, new int[133]);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("ICC profile used 132 of 133 data bytes", ex.getMessage());
    }

    @Test
    void rejectsOutputSizeTooLargeForTheEncodedData()
    {
        // output size Integer.MAX_VALUE, but no commands and no data: fails without allocating 2 GiB
        byte[] encoded = bytes(MAX_VARINT, new int[] {0});
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("ICC output size 2147483647 too large for 0 command and 0 data bytes", ex.getMessage());
    }

    @Test
    void rejectsCommandSizeOutOfBounds()
    {
        // command size 16, but nothing follows
        byte[] encoded = bytes(new int[] {4, 16});
        assertThrows(InvalidBitstreamException.class, () -> ImageHeader.decodeICC(encoded));
    }

    @Test
    void rejectsCommandLengthLargerThanTheData()
    {
        // output size 200 (varint 0xC8 0x01) and 7 command bytes: no tag list (tag count 0), then command 2
        // with length Integer.MAX_VALUE; 128 data bytes for the header. Fails without allocating 2 GiB.
        byte[] encoded = bytes(new int[] {0xC8, 0x01, 7}, new int[] {0, 2}, MAX_VARINT, new int[128]);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("ICC command length 2147483647 larger than the 128 data bytes", ex.getMessage());
    }

    /**
     * A profile of 129 bytes with no tag list and a predict command of width 1 for one byte with the given stride,
     * after the 128 header bytes.
     */
    private static byte[] predictWithStride(int[] strideVarint)
    {
        return bytes(new int[] {0x81, 0x01, 4 + strideVarint.length}, new int[] {0, 4, 0x10}, strideVarint,
            new int[] {1}, new int[129]);
    }

    @ParameterizedTest
    @ValueSource(ints = {1 << 29, 1 << 30, Integer.MAX_VALUE})
    void rejectsStrideWhoseQuadrupleOverflows(int stride)
    {
        // stride * 4 wraps to a negative number or 0 as an int, which is smaller than the 128 bytes written so far
        int[] varint = {0x80 | (stride & 0x7F), 0x80 | (stride >>> 7 & 0x7F), 0x80 | (stride >>> 14 & 0x7F),
            0x80 | (stride >>> 21 & 0x7F), stride >>> 28};
        byte[] encoded = predictWithStride(varint);
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("Stride too large", ex.getMessage());
    }

    @Test
    void rejectsStrideReachingBeforeTheStart()
    {
        // stride 32: the third previous value would be at 128 - 4 * 32 = 0, which libjxl still rejects
        byte[] encoded = predictWithStride(new int[] {32});
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals("Stride too large", ex.getMessage());
    }

    @Test
    void decodesPredictCommand()
        throws IOException
    {
        // stride 31 is the largest allowed after 128 bytes; order 0 predicts the byte 31 bytes back, the header byte
        // 97, and adds the data byte 5
        int[] data = new int[129];
        data[128] = 5;
        byte[] encoded = bytes(new int[] {0x81, 0x01, 5}, new int[] {0, 4, 0x10, 31, 1}, data);
        byte[] decoded = ImageHeader.decodeICC(encoded);
        assertEquals(129, decoded.length);
        assertEquals((byte)(decoded[97] + 5), decoded[128]);
    }

    private static void assertWritesPastTheOutput(byte[] encoded, String message)
    {
        InvalidBitstreamException ex = assertThrows(InvalidBitstreamException.class,
            () -> ImageHeader.decodeICC(encoded));
        assertEquals(message, ex.getMessage());
    }

    @Test
    void rejectsTagCountPastTheOutputSize()
    {
        // output size 130 (varint 0x82 0x01): the tag count (1) of 4 bytes does not fit after the header
        assertWritesPastTheOutput(bytes(new int[] {0x82, 0x01, 1}, new int[] {2}, new int[128]),
            "ICC profile of 130 bytes has no room for 4 bytes at 128");
    }

    @Test
    void rejectsTagPastTheOutputSize()
    {
        // output size 140 (varint 0x8C 0x01): after the tag count of 4 bytes, the tag (code 4) of 12 bytes does
        // not fit
        assertWritesPastTheOutput(bytes(new int[] {0x8C, 0x01, 2}, new int[] {2, 4}, new int[128]),
            "ICC profile of 140 bytes has no room for 12 bytes at 132");
    }

    @Test
    void rejectsInsertPastTheOutputSize()
    {
        // as in decodesProfileWithDataCommand, but with an output size of 130
        assertWritesPastTheOutput(bytes(new int[] {0x82, 0x01, 3}, new int[] {0, 1, 4}, new int[132]),
            "ICC profile of 130 bytes has no room for 4 bytes at 128");
    }

    @Test
    void rejectsShufflePastTheOutputSize()
    {
        // output size 130, no tag list, then shuffle 4 data bytes
        assertWritesPastTheOutput(bytes(new int[] {0x82, 0x01, 3}, new int[] {0, 2, 4}, new int[132]),
            "ICC profile of 130 bytes has no room for 4 bytes at 128");
    }

    @Test
    void rejectsPredictPastTheOutputSize()
    {
        // output size 130, no tag list, then predict 4 data bytes with width 1 and the default stride 1
        assertWritesPastTheOutput(bytes(new int[] {0x82, 0x01, 4}, new int[] {0, 4, 0, 4}, new int[132]),
            "ICC profile of 130 bytes has no room for 4 bytes at 128");
    }

    @Test
    void rejectsXYZPastTheOutputSize()
    {
        // output size 140, no tag list, then an XYZ type of 20 bytes, 12 of them from the data section
        assertWritesPastTheOutput(bytes(new int[] {0x8C, 0x01, 2}, new int[] {0, 10}, new int[140]),
            "ICC profile of 140 bytes has no room for 20 bytes at 128");
    }

    @Test
    void rejectsTypePastTheOutputSize()
    {
        // output size 130, no tag list, then a type signature and reserved bytes, 8 bytes in all
        assertWritesPastTheOutput(bytes(new int[] {0x82, 0x01, 2}, new int[] {0, 16}, new int[128]),
            "ICC profile of 130 bytes has no room for 8 bytes at 128");
    }
}
