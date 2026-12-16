package com.inanna.jxlactose.awt;

import java.io.EOFException;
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
    private static final String VENDOR_NAME = "com.inanna";
    private static final String VERSION = "0.1.0-SNAPSHOT";
    private static final String READER_CLASS_NAME = JXLImageReader.class.getName();
    private static final String[] WRITER_SPI_NAMES = {};

    public JXLImageReaderSpi()
    {
        super(VENDOR_NAME,
            VERSION,
            JXLFormat.FORMAT_NAMES,
            JXLFormat.SUFFIXES,
            JXLFormat.MIME_TYPES,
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
        if (source == null) {
            throw new IllegalArgumentException("source == null");
        }
        if (!(source instanceof ImageInputStream)) {
            return false;
        }
        return canDecode((ImageInputStream)source);
    }

    private static boolean canDecode(ImageInputStream stream)
        throws IOException
    {
        stream.mark();
        try {
            byte[] signature = new byte[JXLFormat.CONTAINER_SIGNATURE.length];

            // Codestream magic is only 2 bytes; test first so short streams still match
            stream.readFully(signature, 0, JXLFormat.CODESTREAM_SIGNATURE.length);
            if (JXLFormat.startsWith(signature, JXLFormat.CODESTREAM_SIGNATURE)) {
                return true;
            }

            stream.readFully(signature, JXLFormat.CODESTREAM_SIGNATURE.length,
                signature.length - JXLFormat.CODESTREAM_SIGNATURE.length);
            return Arrays.equals(signature, JXLFormat.CONTAINER_SIGNATURE);
        } catch (EOFException ignore) {
            return false;
        } finally {
            stream.reset();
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
        return "JPEG XL (JXL) image reader";
    }
}
