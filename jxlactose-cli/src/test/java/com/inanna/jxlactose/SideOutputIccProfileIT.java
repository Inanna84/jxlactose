package com.inanna.jxlactose;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.InflaterInputStream;

import org.junit.jupiter.api.Test;

/**
 * The {@code --icc_out} profile must describe the samples of the written output: NPY in the tagged
 * encoding, PFM as decoded (linear for XYB images), PNG as {@code PNGWriter} converts it.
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

    /** The text of the desc tag, the first tag of a synthesized profile. */
    private static String description(byte[] icc)
    {
        ByteBuffer b = ByteBuffer.wrap(icc);
        int offset = b.getInt(132 + 4);
        assertEquals("desc", new String(icc, 132, 4, StandardCharsets.US_ASCII));
        int length = b.getInt(offset + 20);
        return new String(icc, offset + b.getInt(offset + 24), length, StandardCharsets.UTF_16BE);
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
    void xybImageIsLinearInPfmAndTaggedInNpy()
        throws IOException
    {
        JXLImage image = decode("vardct-afv-64x48.jxl");
        assertTrue(image.getHeader().isXYBEncoded());
        assertEquals("RGB_D65_SRG_Rel_Lin", description(JXLactose.pfmIccProfile(image)));
        assertEquals("RGB_D65_SRG_Rel_SRG", description(JXLactose.npyIccProfile(image)));
    }

    @Test
    void xybGrayImageIsLinearGrayInPfm()
        throws IOException
    {
        JXLImage image = decode("float32-alpha-vardct-gray.jxl");
        assertTrue(image.getHeader().isXYBEncoded());
        assertEquals("Gra_D65_Rel_Lin", description(JXLactose.pfmIccProfile(image)));
    }

    @Test
    void nonXybImageHasTheSameProfileInPfmAndNpy()
        throws IOException
    {
        JXLImage image = decode("rgb16.jxl");
        byte[] pfm = JXLactose.pfmIccProfile(image);
        assertEquals("RGB_D65_SRG_Rel_SRG", description(pfm));
        assertArrayEquals(JXLactose.npyIccProfile(image), pfm);
    }

    @Test
    void embeddedProfileIsUsedForEveryOutput()
        throws IOException
    {
        JXLImage image = decode("bench.jxl");
        assertTrue(image.hasICCProfile());
        assertArrayEquals(image.getICCProfile(), JXLactose.pfmIccProfile(image));
        assertArrayEquals(image.getICCProfile(), JXLactose.npyIccProfile(image));
        assertArrayEquals(image.getICCProfile(), JXLactose.pngIccProfile(image, new CliOptions()));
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
