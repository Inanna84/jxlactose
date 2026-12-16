package com.inanna.jxlactose.awt;

/**
 * JPEG XL format signatures and shared ImageIO registration constants.
 *
 * @see <a href="https://www.iso.org/standard/85066.html">ISO/IEC 18181-1 (Codestream)</a>
 * @see <a href="https://www.iso.org/standard/85253.html">ISO/IEC 18181-2 (File format)</a>
 */
final class JXLFormat
{

    /** Signature of a naked JPEG XL codestream. */
    static final byte[] CODESTREAM_SIGNATURE = {(byte)0xFF, 0x0A};

    /** Signature of the ISO BMFF based JPEG XL container ({@code JXL } signature box). */
    static final byte[] CONTAINER_SIGNATURE = {
        0x00, 0x00, 0x00, 0x0C, 'J', 'X', 'L', ' ', 0x0D, 0x0A, (byte)0x87, 0x0A
    };

    static final String[] FORMAT_NAMES = {"jxl", "JXL", "jpeg-xl", "JPEG-XL"};
    static final String[] SUFFIXES = {"jxl"};
    static final String[] MIME_TYPES = {"image/jxl"};

    private JXLFormat()
    {
    }

    static boolean startsWith(byte[] bytes, byte[] prefix)
    {
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
