package com.traneptora.jxlatte.awt;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

import javax.imageio.ImageReader;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

// based on https://github.com/Ali-RS/jxlatte/tree/main/src/main/java/com/thebombzen/jxlatte/imageio
public class JXLImageReaderSpi
    extends ImageReaderSpi
{
    private static final String VENDOR_NAME = "com.traneptora";
    private static final String VERSION = "0.1.0-SNAPSHOT";
    private static final String[] NAMES = {"jxl", "JXL"};
    private static final String[] SUFFIXES = {"jxl"};
    private static final String[] MIME_TYPES = {"image/jxl"};
    private static final String READER_CLASS_NAME = JXLImageReader.class.getName();
    private static final String[] WRITER_SPI_NAMES = {};
    private static final byte[] LONG_HEADER = new byte[] {0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20};

    public JXLImageReaderSpi()
    {
        super(VENDOR_NAME,
            VERSION,
            NAMES,
            SUFFIXES,
            MIME_TYPES,
            READER_CLASS_NAME,
            new Class<?>[] {ImageInputStream.class},
            WRITER_SPI_NAMES,
            false,
            null, null,
            null, null,
            false,
            null,
            null,
            null, null);
    }

    @Override
    public boolean canDecodeInput(Object source)
        throws IOException
    {
        if (!(source instanceof ImageInputStream)) {
            return false;
        }
        ImageInputStream is = (ImageInputStream)source;
        is.mark();
        try {
            byte[] header = new byte[8];
            is.readFully(header);
            return (header[0] == (byte)0xFF && header[1] == (byte)0x0A) || Arrays.equals(header, LONG_HEADER);
        } finally {
            is.reset();
        }
    }

    @Override
    public ImageReader createReaderInstance(Object extension)
    {
        return new JXLImageReader(this);
    }

    @Override
    public String getDescription(Locale locale)
    {
        return "Loads JPEG-XL files (.jxl)";
    }
}
