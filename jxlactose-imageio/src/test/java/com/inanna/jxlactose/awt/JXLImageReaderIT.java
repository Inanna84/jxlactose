package com.inanna.jxlactose.awt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;

import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.junit.jupiter.api.Test;

import com.inanna.jxlactose.JXLDecoder;
import com.inanna.jxlactose.JXLImage;
import com.inanna.jxlactose.JXLOptions;
import com.inanna.jxlactose.color.ColorFlags;
import com.inanna.jxlactose.color.ColorManagement;

class JXLImageReaderIT
{

    private static final byte[] CODESTREAM_MAGIC = new byte[] {(byte)0xFF, 0x0A, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
    private static final byte[] CONTAINER_MAGIC =
        new byte[] {0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, (byte)0x87, 0x0A};

    @Test
    void spiRegisteredBySuffixAndMime()
    {
        assertTrue(ImageIO.getImageReadersBySuffix("jxl").hasNext(), "suffix jxl");
        assertTrue(ImageIO.getImageReadersByMIMEType("image/jxl").hasNext(), "mime image/jxl");
        assertTrue(ImageIO.getImageReadersByFormatName("jxl").hasNext(), "format jxl");
        assertTrue(ImageIO.getImageReadersByFormatName("jpeg-xl").hasNext(), "format jpeg-xl");
    }

    @Test
    void canDecodeCodestreamAndContainerMagic()
        throws IOException
    {
        JXLImageReaderSpi spi = new JXLImageReaderSpi();
        try (ImageInputStream codestream = memoryStream(CODESTREAM_MAGIC);
            ImageInputStream container = memoryStream(CONTAINER_MAGIC);
            ImageInputStream junk = memoryStream(new byte[] {0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07})) {
            assertTrue(spi.canDecodeInput(codestream));
            assertTrue(spi.canDecodeInput(container));
            assertFalse(spi.canDecodeInput(junk));
        }
    }

    @Test
    void hugeDeclaredSizeIsRejectedBeforeDecode()
        throws IOException
    {
        // Valid SizeHeader, no frame payload: a missing pre-decode check would fail later with a bitstream/EOF
        // error after trying to allocate 32768×32768×3 float planes (~12 GiB).
        byte[] headerOnly = headerOnlyCodestream(32768, 32768);
        ImageReader reader = new JXLImageReader(new JXLImageReaderSpi());
        try (ImageInputStream iis = memoryStream(headerOnly)) {
            reader.setInput(iis);
            assertEquals(32768, reader.getWidth(0));
            assertEquals(32768, reader.getHeight(0));
            IIOException error = assertThrows(IIOException.class, () -> reader.read(0));
            String message = error.getMessage() == null ? "" : error.getMessage();
            assertTrue(message.contains("too large to decode"), message);
            assertTrue(message.contains("32768x32768"), message);
            assertTrue(message.contains("exceeds limit"), message);
            assertFalse(message.contains("out of memory"), message);
        } finally {
            reader.dispose();
        }
    }

    @Test
    void lowMaxDecodedBytesRejectsOtherwiseReadableSample()
        throws IOException
    {
        JXLImageReader reader = new JXLImageReader(new JXLImageReaderSpi());
        try (InputStream in = sample("art.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            reader.setInput(iis);
            reader.setMaxDecodedBytes(1024L);
            assertEquals(128, reader.getWidth(0));
            IIOException error = assertThrows(IIOException.class, () -> reader.read(0));
            String message = error.getMessage() == null ? "" : error.getMessage();
            assertTrue(message.contains("too large to decode"), message);
            assertTrue(message.contains("128x128"), message);
            assertTrue(message.contains("1024"), message);
        } finally {
            reader.dispose();
        }
    }

    @Test
    void invalidMaxDecodedBytesPropertyFailsRead()
        throws IOException
    {
        String previous = System.getProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY);
        JXLImageReader reader = null;
        try (InputStream in = sample("art.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            System.setProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY, "not-a-number");
            reader = new JXLImageReader(new JXLImageReaderSpi());
            reader.setInput(iis);
            assertEquals(128, reader.getWidth(0));
            final JXLImageReader failingReader = reader;
            IIOException error = assertThrows(IIOException.class, () -> failingReader.read(0));
            assertTrue(error.getMessage().contains(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY));
        } finally {
            if (reader != null) {
                reader.dispose();
            }
            if (previous == null) {
                System.clearProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY);
            } else {
                System.setProperty(DecodeMemoryLimit.MAX_DECODED_BYTES_PROPERTY, previous);
            }
        }
    }

    @Test
    void corruptCodestreamYieldsIIOException()
        throws IOException
    {
        // Valid codestream magic, invalid payload
        byte[] junk = new byte[] {(byte)0xFF, 0x0A, 0x00, 0x01, 0x02, 0x03, 0x04, 0x05};
        ImageReader reader = new JXLImageReader(new JXLImageReaderSpi());
        try (ImageInputStream iis = memoryStream(junk)) {
            reader.setInput(iis);
            assertThrows(IIOException.class, () -> reader.getWidth(0));
            assertThrows(IIOException.class, () -> reader.read(0));
        } finally {
            reader.dispose();
        }
    }

    @Test
    void dimensionsAvailableBeforeRead()
        throws IOException
    {
        try (InputStream in = sample("art.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                assertEquals(128, reader.getWidth(0));
                assertEquals(128, reader.getHeight(0));
                ImageTypeSpecifier raw = reader.getRawImageType(0);
                Iterator<ImageTypeSpecifier> types = reader.getImageTypes(0);
                assertNotNull(types);
                assertTrue(types.hasNext());
                assertEquals(raw, types.next());
                assertFalse(types.hasNext());
                BufferedImage image = reader.read(0);
                assertEquals(128, image.getWidth());
                assertEquals(128, image.getHeight());
                assertEquals(raw.getBufferedImageType(), image.getType());
                assertEquals(DataBuffer.TYPE_BYTE, image.getSampleModel().getDataType());
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void imageIoReadSmokeAndSecondRead()
        throws IOException
    {
        try (InputStream in = sample("art.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                BufferedImage first = reader.read(0);
                assertNotNull(first);
                assertEquals(128, first.getWidth());
                assertEquals(128, first.getHeight());
                assertEquals(DataBuffer.TYPE_BYTE, first.getSampleModel().getDataType());
                assertEquals(3, first.getSampleModel().getNumBands());

                BufferedImage second = reader.read(0);
                assertEquals(first.getWidth(), second.getWidth());
                assertEquals(first.getHeight(), second.getHeight());
                assertEquals(first.getRGB(0, 0), second.getRGB(0, 0));
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void imageIoReadMatchesManualSrgbPack()
        throws IOException
    {
        BufferedImage viaImageIo;
        try (InputStream in = sample("art.jxl")) {
            viaImageIo = ImageIO.read(in);
        }
        assertNotNull(viaImageIo);

        JXLImage decoded;
        try (InputStream in = sample("art.jxl");
            JXLDecoder decoder = new JXLDecoder(in)) {
            decoded = decoder.decode();
        }
        JXLImage srgb = decoded.transform(ColorManagement.PRI_SRGB, ColorManagement.WP_D65, ColorFlags.TF_SRGB,
            JXLOptions.PEAK_DETECT_AUTO);
        BufferedImage manual = DecodeToBufferedImage.toBufferedImage(decoded);

        assertEquals(srgb.getWidth(), viaImageIo.getWidth());
        assertEquals(srgb.getHeight(), viaImageIo.getHeight());
        assertEquals(manual.getRGB(64, 64), viaImageIo.getRGB(64, 64));
        assertEquals(manual.getRGB(0, 0), viaImageIo.getRGB(0, 0));
    }

    @Test
    void rejectsBadImageIndexAndMissingInput()
        throws IOException
    {
        ImageReader reader = new JXLImageReader(new JXLImageReaderSpi());
        assertThrows(IllegalStateException.class, () -> reader.getWidth(0));

        try (InputStream in = sample("art.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            reader.setInput(iis);
            assertThrows(IndexOutOfBoundsException.class, () -> reader.getWidth(1));
            assertThrows(IndexOutOfBoundsException.class, () -> reader.read(1));
        } finally {
            reader.dispose();
        }
    }

    @Test
    void retryAfterFailedDecodeReopensDecoder()
        throws IOException
    {
        // Header parses; payload truncated so decode fails. A second read must reopen
        // rather than reuse a half-consumed decoder (which used to yield "No image data").
        byte[] full;
        try (InputStream in = sample("art.jxl")) {
            full = readAll(in);
        }
        byte[] truncated = java.util.Arrays.copyOf(full, Math.min(30, full.length));

        ImageReader reader = new JXLImageReader(new JXLImageReaderSpi());
        try (ImageInputStream iis = memoryStream(truncated)) {
            reader.setInput(iis);
            assertEquals(128, reader.getWidth(0));
            IOException first = assertThrows(IOException.class, () -> reader.read(0));
            IOException second = assertThrows(IOException.class, () -> reader.read(0));
            assertEquals(first.getClass(), second.getClass(),
                "retry should fail the same way after reopening, not with a stale decoder");
            String secondMsg = second.getMessage() == null ? "" : second.getMessage();
            assertFalse(secondMsg.contains("No image data"), "stale decoder after failed decode");
        } finally {
            reader.dispose();
        }
    }

    @Test
    void readsRgbWithAlphaAsInterleavedUShort()
        throws IOException
    {
        try (InputStream in = sample("float32-alpha-vardct.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                assertEquals(64, reader.getWidth(0));
                assertEquals(48, reader.getHeight(0));
                ImageTypeSpecifier raw = reader.getRawImageType(0);
                BufferedImage image = reader.read(0);
                assertEquals(DataBuffer.TYPE_USHORT, image.getSampleModel().getDataType());
                assertEquals(4, image.getSampleModel().getNumBands());
                assertEquals(raw.getBufferedImageType(), image.getType());
                assertEquals(64, image.getWidth());
                assertEquals(48, image.getHeight());
                // Sample has a horizontal alpha ramp; left edge should be (near) transparent.
                int alphaBand = image.getColorModel().getNumColorComponents();
                int alphaLeft = image.getRaster().getSample(0, 24, alphaBand);
                int alphaRight = image.getRaster().getSample(63, 24, alphaBand);
                assertTrue(alphaLeft < alphaRight, "alpha ramp left < right");
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsGrayWithAlphaWithoutRgbExpansion()
        throws IOException
    {
        try (InputStream in = sample("float32-alpha-vardct-gray.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                assertEquals(64, reader.getWidth(0));
                assertEquals(48, reader.getHeight(0));
                BufferedImage image = reader.read(0);
                assertEquals(ColorSpace.TYPE_GRAY, image.getColorModel().getColorSpace().getType());
                assertEquals(2, image.getSampleModel().getNumBands());
                assertEquals(DataBuffer.TYPE_USHORT, image.getSampleModel().getDataType());
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void preservesUsableEmbeddedIccProfile()
        throws IOException
    {
        // patches-lossless.jxl carries an embedded RGB ICC profile (non-XYB).
        try (InputStream in = sample("patches-lossless.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                ImageTypeSpecifier raw = reader.getRawImageType(0);
                assertTrue(DecodeToBufferedImage.isEmbeddedIccColorSpace(raw.getColorModel().getColorSpace()),
                    "embedded ICC should be preserved");
                assertEquals(3, raw.getColorModel().getColorSpace().getNumComponents());
                assertEquals(4, raw.getNumComponents(), "RGB + alpha");

                BufferedImage image = reader.read(0);
                assertTrue(DecodeToBufferedImage.isEmbeddedIccColorSpace(image.getColorModel().getColorSpace()),
                    "decoded image should keep embedded ICC colorspace");
                assertEquals(3, image.getColorModel().getColorSpace().getNumComponents());
                assertEquals(DataBuffer.TYPE_BYTE, image.getSampleModel().getDataType());
                assertEquals(1600, image.getWidth());
                assertEquals(1096, image.getHeight());
                byte[] embedded;
                try (InputStream rawIn = sample("patches-lossless.jxl");
                    JXLDecoder rawDecoder = new JXLDecoder(rawIn)) {
                    embedded = rawDecoder.readHeader().getDecodedICC();
                }
                assertNotNull(embedded);
                assertEquals(3, java.awt.color.ICC_Profile.getInstance(embedded).getNumComponents());
                assertEquals(0x0d1116, image.getRGB(0, 0) & 0xffffff, "raw ICC samples are not sRGB-converted");
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsXybWithSrgbColorSpace()
        throws IOException
    {
        // XYB images must not use an embedded ICC profile (issue #34 / libjxl quirk).
        try (InputStream in = sample("float32-alpha-vardct.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                ImageTypeSpecifier raw = reader.getRawImageType(0);
                assertFalse(DecodeToBufferedImage.isEmbeddedIccColorSpace(raw.getColorModel().getColorSpace()));
                assertEquals(ColorSpace.TYPE_RGB, raw.getColorModel().getColorSpace().getType());
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsGray8AsByteGray()
        throws IOException
    {
        try (InputStream in = sample("gray8.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                ImageTypeSpecifier raw = reader.getRawImageType(0);
                BufferedImage image = reader.read(0);
                assertEquals(64, image.getWidth());
                assertEquals(48, image.getHeight());
                assertEquals(DataBuffer.TYPE_BYTE, image.getSampleModel().getDataType());
                assertEquals(1, image.getSampleModel().getNumBands());
                assertEquals(ColorSpace.TYPE_GRAY, image.getColorModel().getColorSpace().getType());
                assertEquals(raw.getBufferedImageType(), image.getType());
                assertTrue(image.getType() == BufferedImage.TYPE_BYTE_GRAY
                    || image.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_GRAY);
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsGray16AsUShort()
        throws IOException
    {
        try (InputStream in = sample("gray16.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                BufferedImage image = reader.read(0);
                assertEquals(64, image.getWidth());
                assertEquals(48, image.getHeight());
                assertEquals(DataBuffer.TYPE_USHORT, image.getSampleModel().getDataType());
                assertEquals(1, image.getSampleModel().getNumBands());
                assertEquals(ColorSpace.TYPE_GRAY, image.getColorModel().getColorSpace().getType());
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsRgb16AsUShort()
        throws IOException
    {
        try (InputStream in = sample("rgb16.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                BufferedImage image = reader.read(0);
                assertEquals(64, image.getWidth());
                assertEquals(48, image.getHeight());
                assertEquals(DataBuffer.TYPE_USHORT, image.getSampleModel().getDataType());
                assertEquals(3, image.getSampleModel().getNumBands());
                assertEquals(ColorSpace.TYPE_RGB, image.getColorModel().getColorSpace().getType());
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsFloatSamplesAsUShort()
        throws IOException
    {
        try (InputStream in = sample("float16-lossless.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                BufferedImage image = reader.read(0);
                assertEquals(8, image.getWidth());
                assertEquals(2, image.getHeight());
                assertEquals(DataBuffer.TYPE_USHORT, image.getSampleModel().getDataType());
                assertEquals(3, image.getSampleModel().getNumBands());
            } finally {
                reader.dispose();
            }
        }
    }

    private static byte[] readAll(InputStream in)
        throws IOException
    {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            baos.write(chunk, 0, n);
        }
        return baos.toByteArray();
    }

    private static InputStream sample(String name)
    {
        InputStream in = JXLImageReaderIT.class.getResourceAsStream("/samples/" + name);
        assertNotNull(in, "missing sample " + name);
        return in;
    }

    private static ImageInputStream memoryStream(byte[] data)
    {
        return new MemoryCacheImageInputStream(new ByteArrayInputStream(data));
    }

    private static ImageReader firstJxlReader(ImageInputStream iis)
    {
        Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
        assertTrue(readers.hasNext(), "no ImageReader for JXL input");
        ImageReader reader = readers.next();
        reader.setInput(iis, true, true);
        return reader;
    }

    /**
     * Minimal level-5 codestream header: magic, SizeHeader, {@code allDefault}, {@code defaultMatrix}.
     * Dimensions must be legal for level 5 (max 2^18 per side, max 2^30 pixels).
     */
    private static byte[] headerOnlyCodestream(int width, int height)
    {
        BitWriter bits = new BitWriter();
        bits.bits(0x0AFF, 16);
        writeSizeHeader(bits, width, height);
        bits.bits(1, 1); // allDefault
        bits.bits(1, 1); // defaultMatrix
        return bits.toByteArray(8);
    }

    private static void writeSizeHeader(BitWriter bits, int width, int height)
    {
        bits.bits(0, 1); // div8 = false
        writeDimU32(bits, height);
        if (width == height) {
            bits.bits(1, 3); // ratio 1: square
        } else {
            bits.bits(0, 3);
            writeDimU32(bits, width);
        }
    }

    /** Inverse of {@code Bitreader.readU32(1, 9, 1, 13, 1, 18, 1, 30)} used by SizeHeader. */
    private static void writeDimU32(BitWriter bits, int value)
    {
        if (value < 1) {
            throw new IllegalArgumentException("dimension must be >= 1: " + value);
        }
        int payload = value - 1;
        if (payload < (1 << 9)) {
            bits.bits(0, 2);
            bits.bits(payload, 9);
        } else if (payload < (1 << 13)) {
            bits.bits(1, 2);
            bits.bits(payload, 13);
        } else if (payload < (1 << 18)) {
            bits.bits(2, 2);
            bits.bits(payload, 18);
        } else {
            bits.bits(3, 2);
            bits.bits(payload, 30);
        }
    }

    /** Writes bits least significant first, matching the JPEG XL bitstream. */
    private static final class BitWriter
    {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int current;
        private int count;

        void bits(long value, int n)
        {
            for (int i = 0; i < n; i++) {
                this.current |= (int)((value >>> i) & 1) << this.count;
                if (++this.count == 8) {
                    this.out.write(this.current);
                    this.current = 0;
                    this.count = 0;
                }
            }
        }

        byte[] toByteArray(int padding)
        {
            if (this.count > 0) {
                this.bits(0, 8 - this.count);
            }
            for (int i = 0; i < padding; i++) {
                this.out.write(0);
            }
            return this.out.toByteArray();
        }
    }
}
