package com.inanna.jxlactose;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;

import com.inanna.jxlactose.bundle.ImageHeader;
import com.inanna.jxlactose.io.Demuxer;
import com.inanna.jxlactose.io.Loggers;
import com.inanna.jxlactose.io.PushbackInputStream;

public class JXLDecoder
    implements Closeable
{
    private Demuxer demuxer;
    private JXLCodestreamDecoder decoder;
    private boolean headerRead = false;

    public JXLDecoder(String filename)
        throws FileNotFoundException
    {
        this(filename, new JXLOptions());
    }

    public JXLDecoder(InputStream in)
    {
        this(in, new JXLOptions());
    }

    public JXLDecoder(String filename, JXLOptions options)
        throws FileNotFoundException
    {
        this(new BufferedInputStream(new FileInputStream(filename)), options);
    }

    public JXLDecoder(InputStream in, JXLOptions options)
    {
        this.demuxer = new Demuxer(in);
        this.decoder = new JXLCodestreamDecoder(new PushbackInputStream(this.demuxer), options, this.demuxer);
    }

    /**
     * Reads the image header (size, bit depth, channels, color encoding, ICC profile etc.), without decoding the image.
     * A subsequent call to {@link #decode()} continues from the header, and decodes the corresponding image.
     *
     * @return the image header
     */
    public ImageHeader readHeader()
        throws IOException
    {
        this.beginHeaderRead();
        return this.decoder.readHeader();
    }

    /**
     * @param err destination for log lines
     * @return the image header
     */
    public ImageHeader readHeader(PrintWriter err)
        throws IOException
    {
        this.beginHeaderRead();
        return this.decoder.readHeader(err);
    }

    /**
     * @param loggers logger for decoder diagnostics
     * @return the image header
     */
    public ImageHeader readHeader(Loggers loggers)
        throws IOException
    {
        this.beginHeaderRead();
        return this.decoder.readHeader(loggers);
    }

    public JXLImage decode()
        throws IOException
    {
        this.beginDecode();
        return this.decoder.decode();
    }

    /**
     * @param err destination for log lines
     * @return the decoded image, or {@code null} at end / parse-only
     */
    public JXLImage decode(PrintWriter err)
        throws IOException
    {
        this.beginDecode();
        return this.decoder.decode(err);
    }

    /**
     * @param loggers logger for decoder diagnostics
     * @return the decoded image, or {@code null} at end / parse-only
     */
    public JXLImage decode(Loggers loggers)
        throws IOException
    {
        this.beginDecode();
        return this.decoder.decode(loggers);
    }

    public boolean atEnd()
        throws IOException
    {
        return this.decoder.atEnd();
    }

    @Override
    public void close()
        throws IOException
    {
        this.demuxer.close();
    }

    private void beginHeaderRead()
        throws IOException
    {
        if (!this.headerRead) {
            this.demuxer.reset();
            this.headerRead = true;
        }
    }

    private void beginDecode()
        throws IOException
    {
        // don't reset the demuxer if the header was already read, as decoding continues after the header
        if (!this.headerRead) {
            this.demuxer.reset();
        }
        this.headerRead = false;
    }
}
