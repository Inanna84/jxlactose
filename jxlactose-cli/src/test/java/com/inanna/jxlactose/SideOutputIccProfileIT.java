package com.inanna.jxlactose;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.InflaterInputStream;

import org.junit.jupiter.api.Test;

/**
 * The {@code --icc_out} profile must describe the samples of the written output.
 */
class SideOutputIccProfileIT
{

    private static JXLImage decode(String sampleName)
        throws IOException
    {
        String resource = "/samples/" + sampleName;
        try (InputStream in = SideOutputIccProfileIT.class.getResourceAsStream(resource)) {
            assertNotNull(in, "missing classpath resource " + resource);
            try (JXLDecoder decoder = new JXLDecoder(in)) {
                return decoder.decode();
            }
        }
    }

    private static byte[] bundled(String resource)
        throws IOException
    {
        try (InputStream in = SideOutputIccProfileIT.class.getResourceAsStream(resource);
            InflaterInputStream zin = new InflaterInputStream(in);
            ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = zin.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    @Test
    void pngProfileFollowsTheHdrSetting()
        throws IOException
    {
        CliOptions options = new CliOptions(); // --png-hdr=auto
        assertArrayEquals(bundled("/bt709-d65-srgb.icc.zz"), JXLactose.pngIccProfile(decode("art.jxl"), options));
        JXLImage hdr = decode("sollevante-hdr.jxl");
        assertArrayEquals(bundled("/bt2020-d65-pq.icc.zz"), JXLactose.pngIccProfile(hdr, options));
        options.hdr = CliOptions.HDR_OFF;
        assertArrayEquals(bundled("/bt709-d65-srgb.icc.zz"), JXLactose.pngIccProfile(hdr, options));
    }
}
