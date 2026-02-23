package com.traneptora.jxlatte.awt;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Iterator;

import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

// based on https://github.com/Ali-RS/jxlatte/tree/main/src/main/java/com/thebombzen/jxlatte/imageio
// based on
// https://git.sleeping.town/exa.mods/Yttr/src/branch/1.20.1/src/lib39/java/com/unascribed/lib39/avant/awt/JXLImageReader.java
public class JXLImageReader
    extends ImageReader
{

    private int width, height;

    public JXLImageReader(ImageReaderSpi originatingProvider)
    {
        super(originatingProvider);
    }

    @Override
    public int getNumImages(boolean allowSearch)
    {
        return 1;
    }

    @Override
    public int getWidth(int imageIndex)
    {
        return this.width;
    }

    @Override
    public int getHeight(int imageIndex)
    {
        return this.height;
    }

    @Override
    public Iterator<ImageTypeSpecifier> getImageTypes(int imageIndex)
    {
        return null;
    }

    @Override
    public IIOMetadata getStreamMetadata()
    {
        return null;
    }

    @Override
    public IIOMetadata getImageMetadata(int imageIndex)
    {
        return null;
    }

    @Override
    public BufferedImage read(int imageIndex, ImageReadParam param)
        throws IOException
    {
        final ImageInputStream iis = (ImageInputStream)this.input;
        InputStream is = new InputStream() {
            @Override
            public int read()
                throws IOException
            {
                return iis.read();
            }

            @Override
            public int read(byte[] b, int off, int len)
                throws IOException
            {
                return iis.read(b, off, len);
            }

        };
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = is.read(chunk)) != -1) {
            baos.write(chunk, 0, n);
        }
        ByteBuffer data = ByteBuffer.wrap(baos.toByteArray());
        IntBuffer width = IntBuffer.allocate(1);
        IntBuffer height = IntBuffer.allocate(1);
        ByteBuffer out = DecodeToBufferedImage.decode(true, data, width, height, null);
        this.width = width.get(0);
        this.height = height.get(0);
        BufferedImage img = new BufferedImage(this.width, this.height, BufferedImage.TYPE_INT_ARGB);
        out.asIntBuffer().get(((DataBufferInt)img.getRaster().getDataBuffer()).getData());
        return img;
    }

}
