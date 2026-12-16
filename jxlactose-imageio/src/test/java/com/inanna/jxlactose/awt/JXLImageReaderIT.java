package com.inanna.jxlactose.awt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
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
                Iterator<ImageTypeSpecifier> types = reader.getImageTypes(0);
                assertNotNull(types);
                assertTrue(types.hasNext());
                BufferedImage image = reader.read(0);
                assertEquals(128, image.getWidth());
                assertEquals(128, image.getHeight());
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
                assertTrue(first.getType() == BufferedImage.TYPE_INT_RGB
                    || first.getType() == BufferedImage.TYPE_INT_ARGB);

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
    void readsRgbWithAlphaAsArgb()
        throws IOException
    {
        try (InputStream in = sample("float32-alpha-vardct.jxl");
            ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            assertNotNull(iis);
            ImageReader reader = firstJxlReader(iis);
            try {
                assertEquals(64, reader.getWidth(0));
                assertEquals(48, reader.getHeight(0));
                BufferedImage image = reader.read(0);
                assertEquals(BufferedImage.TYPE_INT_ARGB, image.getType());
                assertEquals(64, image.getWidth());
                assertEquals(48, image.getHeight());
                // Sample has a horizontal alpha ramp; left edge should be (near) transparent.
                int alphaLeft = (image.getRGB(0, 24) >>> 24) & 0xFF;
                int alphaRight = (image.getRGB(63, 24) >>> 24) & 0xFF;
                assertTrue(alphaLeft < alphaRight, "alpha ramp left < right");
            } finally {
                reader.dispose();
            }
        }
    }

    @Test
    void readsGrayExpandedToRgbWithAlpha()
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
                // Grayscale is expanded via fillColor(); alpha keeps ARGB.
                assertEquals(BufferedImage.TYPE_INT_ARGB, image.getType());
                int rgb = image.getRGB(32, 24);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                assertEquals(r, g, "gray expanded: R == G");
                assertEquals(g, b, "gray expanded: G == B");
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
}
