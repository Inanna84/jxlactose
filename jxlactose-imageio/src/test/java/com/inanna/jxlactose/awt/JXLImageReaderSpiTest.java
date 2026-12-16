package com.inanna.jxlactose.awt;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.junit.jupiter.api.Test;

class JXLImageReaderSpiTest
{

    private final JXLImageReaderSpi provider = new JXLImageReaderSpi();

    @Test
    void canDecodeInputRejectsNull()
    {
        assertThrows(IllegalArgumentException.class, () -> this.provider.canDecodeInput(null));
    }

    @Test
    void canDecodeCodestreamMinimal()
        throws IOException
    {
        try (ImageInputStream stream = stream(0xFF, 0x0A)) {
            assertTrue(this.provider.canDecodeInput(stream));
        }
    }

    @Test
    void canDecodeCodestreamWithPayload()
        throws IOException
    {
        try (ImageInputStream stream = stream(0xFF, 0x0A, 0x5F, 0x40, 0x24, 0x08)) {
            assertTrue(this.provider.canDecodeInput(stream));
        }
    }

    @Test
    void canDecodeContainer()
        throws IOException
    {
        try (ImageInputStream stream = stream(0x00, 0x00, 0x00, 0x0C, 'J', 'X', 'L', ' ', 0x0D, 0x0A, 0x87, 0x0A,
            0x00, 0x00, 0x00, 0x14, 'f', 't', 'y', 'p')) {
            assertTrue(this.provider.canDecodeInput(stream));
        }
    }

    @Test
    void cannotDecodeOtherFormatsOrTruncated()
        throws IOException
    {
        // JPEG
        try (ImageInputStream stream = stream(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01)) {
            assertFalse(this.provider.canDecodeInput(stream));
        }
        // PNG
        try (ImageInputStream stream = stream(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            assertFalse(this.provider.canDecodeInput(stream));
        }
        // Truncated container (EOF before 12 bytes)
        try (ImageInputStream stream = stream(0x00, 0x00, 0x00, 0x0C, 'J', 'X', 'L')) {
            assertFalse(this.provider.canDecodeInput(stream));
        }
        // Empty
        try (ImageInputStream stream = stream()) {
            assertFalse(this.provider.canDecodeInput(stream));
        }
    }

    @Test
    void registeredByJpegXlAlias()
    {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg-xl");
        assertTrue(readers.hasNext(), "format jpeg-xl");
        assertTrue(ImageIO.getImageReadersByFormatName("JPEG-XL").hasNext(), "format JPEG-XL");
        assertTrue(ImageIO.getImageReadersBySuffix("jxl").hasNext(), "suffix jxl");
        assertTrue(ImageIO.getImageReadersByMIMEType("image/jxl").hasNext(), "mime image/jxl");
    }

    private static ImageInputStream stream(int... bytes)
    {
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            data[i] = (byte)bytes[i];
        }
        return new MemoryCacheImageInputStream(new ByteArrayInputStream(data));
    }
}
