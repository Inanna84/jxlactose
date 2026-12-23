package com.inanna.jxlactose.awt;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.Iterator;

import javax.imageio.IIOException;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

import com.inanna.jxlactose.JXLDecoder;
import com.inanna.jxlactose.JXLImage;
import com.inanna.jxlactose.JXLOptions;
import com.inanna.jxlactose.bundle.ImageHeader;
import com.inanna.jxlactose.io.InvalidBitstreamException;
import com.inanna.jxlactose.io.Loggers;
import com.inanna.jxlactose.util.Dimension;

// based on https://github.com/Ali-RS/jxlatte/tree/main/src/main/java/com/thebombzen/jxlatte/imageio
// based on
// https://git.sleeping.town/exa.mods/Yttr/src/branch/1.20.1/src/lib39/java/com/unascribed/lib39/avant/awt/JXLImageReader.java
public class JXLImageReader
    extends ImageReader
{

    private byte[] codestream;
    private JXLDecoder decoder;
    private ImageHeader header;
    private int width = -1;
    private int height = -1;
    private boolean decoded;
    private long maxDecodedBytes;
    private IIOException maxDecodedBytesError;

    public JXLImageReader(ImageReaderSpi originatingProvider)
    {
        super(originatingProvider);
        try {
            this.maxDecodedBytes = DecodeMemoryLimit.configuredMaxDecodedBytes();
        } catch (IIOException e) {
            this.maxDecodedBytes = -1L;
            this.maxDecodedBytesError = e;
        }
    }

    /**
     * Maximum estimated decoder buffer size accepted by {@link #read(int, ImageReadParam)}, in bytes.
     *
     * @throws IllegalStateException if {@code com.inanna.jxlactose.imageio.maxDecodedBytes} is set to an invalid
     * value and {@link #setMaxDecodedBytes(long)} has not overridden it
     */
    public long getMaxDecodedBytes()
    {
        if (this.maxDecodedBytesError != null) {
            throw new IllegalStateException(this.maxDecodedBytesError.getMessage(), this.maxDecodedBytesError);
        }
        return this.maxDecodedBytes;
    }

    /**
     * Overrides the estimated decoder buffer limit for this reader. Does not change the system property
     * {@code com.inanna.jxlactose.imageio.maxDecodedBytes}.
     *
     * @param maxDecodedBytes positive byte limit
     */
    public void setMaxDecodedBytes(long maxDecodedBytes)
    {
        if (maxDecodedBytes <= 0L) {
            throw new IllegalArgumentException("maxDecodedBytes must be positive: " + maxDecodedBytes);
        }
        this.maxDecodedBytes = maxDecodedBytes;
        this.maxDecodedBytesError = null;
    }

    @Override
    public void setInput(Object input, boolean seekForwardOnly, boolean ignoreMetadata)
    {
        this.resetState();
        super.setInput(input, seekForwardOnly, ignoreMetadata);
    }

    @Override
    public void dispose()
    {
        this.resetState();
        super.dispose();
    }

    /**
     * Animated JXL is not implemented yet; always reports a single image.
     */
    @Override
    public int getNumImages(boolean allowSearch)
        throws IOException
    {
        this.requireInput();
        return 1;
    }

    @Override
    public int getWidth(int imageIndex)
        throws IOException
    {
        this.checkImageIndex(imageIndex);
        this.ensureHeader();
        return this.width;
    }

    @Override
    public int getHeight(int imageIndex)
        throws IOException
    {
        this.checkImageIndex(imageIndex);
        this.ensureHeader();
        return this.height;
    }

    @Override
    public ImageTypeSpecifier getRawImageType(int imageIndex)
        throws IOException
    {
        this.checkImageIndex(imageIndex);
        this.ensureHeader();
        return DecodeToBufferedImage.createImageType(this.header);
    }

    @Override
    public Iterator<ImageTypeSpecifier> getImageTypes(int imageIndex)
        throws IOException
    {
        return Collections.singletonList(this.getRawImageType(imageIndex)).iterator();
    }

    @Override
    public IIOMetadata getStreamMetadata()
    {
        return null;
    }

    @Override
    public IIOMetadata getImageMetadata(int imageIndex)
        throws IOException
    {
        this.checkImageIndex(imageIndex);
        return null;
    }

    @Override
    public BufferedImage read(int imageIndex, ImageReadParam param)
        throws IOException
    {
        this.checkImageIndex(imageIndex);
        this.ensureHeader();
        this.refuseIfTooLarge();
        if (this.decoded) {
            this.reopenDecoderAfterHeader();
        }
        JXLImage image;
        try {
            image = decodeViaLib(() -> this.decoder.decode(this.decoderLoggers()));
        } finally {
            // Success or failure: the decoder is past a clean post-header state.
            this.decoded = true;
        }
        if (image == null) {
            throw new IIOException("No image data decoded from JXL stream");
        }
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.processImageStarted(imageIndex);
        ImageTypeSpecifier type = DecodeToBufferedImage.createImageType(this.header);
        BufferedImage out = decodeViaLib(() -> DecodeToBufferedImage.toBufferedImage(image, type));
        this.processImageComplete();
        return out;
    }

    private void refuseIfTooLarge()
        throws IIOException
    {
        if (this.maxDecodedBytesError != null) {
            throw this.maxDecodedBytesError;
        }
        DecodeMemoryLimit.check(this.header, this.maxDecodedBytes);
    }

    private void requireInput()
    {
        if (this.input == null) {
            throw new IllegalStateException("No input source set");
        }
    }

    private void checkImageIndex(int imageIndex)
    {
        this.requireInput();
        if (imageIndex != 0) {
            throw new IndexOutOfBoundsException("imageIndex out of bounds: " + imageIndex);
        }
    }

    private void ensureHeader()
        throws IOException
    {
        this.requireInput();
        if (this.header != null) {
            return;
        }
        this.bufferInput();
        this.closeDecoderQuietly();
        this.decoder = this.createDecoder();
        this.header = decodeViaLib(() -> this.decoder.readHeader(this.decoderLoggers()));
        Dimension size = this.header.getOrientedSize();
        this.width = size.width;
        this.height = size.height;
        this.decoded = false;
    }

    private void reopenDecoderAfterHeader()
        throws IOException
    {
        this.closeDecoderQuietly();
        this.decoder = this.createDecoder();
        this.header = decodeViaLib(() -> this.decoder.readHeader(this.decoderLoggers()));
        this.decoded = false;
    }

    private JXLDecoder createDecoder()
    {
        return new JXLDecoder(new ByteArrayInputStream(this.codestream), new JXLOptions());
    }

    /**
     * Prefer SLF4J when present (still gated by default {@link JXLOptions#verbosity});
     * otherwise stay silent (do not write decoder diagnostics to stderr from ImageIO).
     */
    private Loggers decoderLoggers()
    {
        return Loggers.preferSlf4j(new JXLOptions(), Loggers.noop());
    }

    private void bufferInput()
        throws IOException
    {
        if (this.codestream != null) {
            return;
        }
        if (!(this.input instanceof ImageInputStream)) {
            throw new IllegalStateException("Input is not an ImageInputStream");
        }
        ImageInputStream iis = (ImageInputStream)this.input;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = iis.read(chunk)) != -1) {
            baos.write(chunk, 0, n);
        }
        this.codestream = baos.toByteArray();
    }

    private void resetState()
    {
        this.closeDecoderQuietly();
        this.codestream = null;
        this.header = null;
        this.width = -1;
        this.height = -1;
        this.decoded = false;
    }

    private void closeDecoderQuietly()
    {
        if (this.decoder != null) {
            try {
                this.decoder.close();
            } catch (IOException ignored) {
                // best-effort dispose
            }
            this.decoder = null;
        }
    }

    private interface LibOperation<T>
    {
        T run()
            throws IOException;
    }

    /**
     * Runs a jxlactose-lib call and maps decoder failures to {@link IIOException}.
     * Ordinary I/O errors ({@link java.io.EOFException}, etc.) are rethrown unchanged.
     */
    private static <T> T decodeViaLib(LibOperation<T> operation)
        throws IOException
    {
        try {
            return operation.run();
        } catch (InvalidBitstreamException e) {
            throw new IIOException("Invalid JPEG XL bitstream: " + e.getMessage(), e);
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IIOException("Could not decode JPEG XL image: " + cause.getMessage(), cause);
        } catch (OutOfMemoryError e) {
            throw new IIOException("Could not decode JPEG XL image, out of memory (corrupt data or image too large)",
                e);
        }
    }
}
