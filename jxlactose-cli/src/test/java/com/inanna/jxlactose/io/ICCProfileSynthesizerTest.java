package com.inanna.jxlactose.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.InflaterInputStream;

import org.junit.jupiter.api.Test;

import com.inanna.jxlactose.color.CIEPrimaries;
import com.inanna.jxlactose.color.CIEXY;
import com.inanna.jxlactose.color.ColorFlags;

/**
 * Checks the synthesized profiles against profiles libjxl generated: the bundled CLI resources, and
 * the {@code original.icc} of libjxl/conformance testcases (by the SHA-256 the corpus records for
 * them in {@code test.json}).
 */
class ICCProfileSynthesizerTest
{

    private static byte[] synthesize(int ce, int primaries, int transfer, int intent)
    {
        return ICCProfileSynthesizer.synthesize(ce, ColorFlags.WP_D65, null, primaries, null, transfer, intent);
    }

    private static byte[] resource(String name)
        throws IOException
    {
        try (InputStream in = ICCProfileSynthesizerTest.class.getResourceAsStream(name);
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

    private static String sha256(byte[] data)
        throws NoSuchAlgorithmException
    {
        StringBuilder s = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) {
            s.append(String.format("%02x", Integer.valueOf(b & 0xFF)));
        }
        return s.toString();
    }

    @Test
    void srgbMatchesBundledLibjxlProfileApartFromChadRounding()
        throws IOException
    {
        // The bundled profile was made by libjxl <= 0.10, which rounds the negative chad entries
        // differently. Everything else (tags, offsets, description, curves) must be equal.
        byte[] bundled = resource("/bt709-d65-srgb.icc.zz");
        byte[] icc = synthesize(ColorFlags.CE_RGB, ColorFlags.PRI_SRGB, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE);
        assertEquals(bundled.length, icc.length);
        int chadValues = 388 + 8; // chad tag at 388 (+ type and reserved), 9 values
        for (int i = 0; i < icc.length; i++) {
            boolean profileId = i >= 84 && i < 100;
            boolean chad = i >= chadValues && i < chadValues + 36;
            if (!profileId && !chad) {
                assertEquals(bundled[i], icc[i], "byte " + i);
            }
        }
    }

    @Test
    void perceptualSrgbUsesShortDescription()
    {
        byte[] icc = synthesize(ColorFlags.CE_RGB, ColorFlags.PRI_SRGB, ColorFlags.TF_SRGB, ColorFlags.RI_PERCEPTUAL);
        // desc is the first tag, right after the 128-byte header and the 4 + 12 * n byte tag table
        int tagCount = icc[131] & 0xFF;
        int desc = 128 + 4 + 12 * tagCount;
        assertEquals("mluc", new String(icc, desc, 4, StandardCharsets.US_ASCII));
        assertEquals(8, icc[desc + 23]); // 4 UTF-16 characters
        assertEquals("sRGB", new String(icc, desc + 28, 8, StandardCharsets.UTF_16BE));
    }

    @Test
    void graySrgbMatchesBundledLibjxlProfile()
        throws IOException, NoSuchAlgorithmException
    {
        byte[] icc = synthesize(ColorFlags.CE_GRAY, ColorFlags.PRI_SRGB, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE);
        assertArrayEquals(resource("/bt709-d65-srgb-gray.icc.zz"), icc);
        // conformance grayscale_public_university/original.icc
        assertEquals("48d006762d583f6e354a3223c0a5aeaff7f45a324e229d237d69630bcc170241", sha256(icc));
    }

    @Test
    void bt709PerceptualMatchesConformanceBike()
        throws NoSuchAlgorithmException
    {
        byte[] icc = synthesize(ColorFlags.CE_RGB, ColorFlags.PRI_SRGB, ColorFlags.TF_BT709,
            ColorFlags.RI_PERCEPTUAL);
        assertEquals("045567821c2b986ea4218c62d67068c26415cb5c7655fe7ae0f6c9ce0f5f6daf", sha256(icc));
    }

    @Test
    void gammaMatchesConformanceLz77Flower()
        throws NoSuchAlgorithmException
    {
        byte[] icc = synthesize(ColorFlags.CE_RGB, ColorFlags.PRI_SRGB, 4545500, ColorFlags.RI_RELATIVE);
        assertEquals("c102d13c98a6a9f47c2cbf9d45f40350c2b9fd45009bb501537b95601f086f28", sha256(icc));
    }

    /**
     * Parses the tag table and checks that it is consistent: the size field matches, and every tag
     * lies inside the profile, after the tag table, and starts on a 4-byte boundary.
     */
    private static Map<String, byte[]> tags(byte[] icc)
    {
        ByteBuffer b = ByteBuffer.wrap(icc);
        assertEquals(icc.length, b.getInt(0), "size field");
        int count = b.getInt(128);
        int tagData = 128 + 4 + 12 * count;
        Map<String, byte[]> tags = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            String sig = new String(icc, 132 + 12 * i, 4, StandardCharsets.US_ASCII);
            int offset = b.getInt(136 + 12 * i);
            int size = b.getInt(140 + 12 * i);
            assertTrue(offset >= tagData && offset % 4 == 0 && offset + size <= icc.length, sig);
            tags.put(sig, Arrays.copyOfRange(icc, offset, offset + size));
        }
        return tags;
    }

    private static String description(Map<String, byte[]> tags)
    {
        byte[] desc = tags.get("desc");
        int length = ByteBuffer.wrap(desc).getInt(20);
        return new String(desc, 28, length, StandardCharsets.UTF_16BE);
    }

    @Test
    void customPrimariesAndWhitePointMatchTheEquivalentEnums()
    {
        // P3 primaries and the D65 white point, signalled as custom values (in millionths)
        CIEPrimaries prim = new CIEPrimaries(new CIEXY(0.68f, 0.32f), new CIEXY(0.265f, 0.69f),
            new CIEXY(0.15f, 0.06f));
        byte[] custom = ICCProfileSynthesizer.synthesize(ColorFlags.CE_RGB, ColorFlags.WP_CUSTOM,
            new CIEXY(0.3127f, 0.329f), ColorFlags.PRI_CUSTOM, prim, ColorFlags.TF_LINEAR, ColorFlags.RI_RELATIVE);
        byte[] enums = synthesize(ColorFlags.CE_RGB, ColorFlags.PRI_P3, ColorFlags.TF_LINEAR, ColorFlags.RI_RELATIVE);
        Map<String, byte[]> customTags = tags(custom);
        Map<String, byte[]> enumTags = tags(enums);

        // custom primaries have no CICP code, so the custom profile has no cicp tag
        assertEquals(Arrays.asList("desc", "cprt", "wtpt", "chad", "rXYZ", "gXYZ", "bXYZ", "rTRC", "gTRC", "bTRC"),
            new ArrayList<>(customTags.keySet()));
        assertEquals("RGB_0.3127;0.329_0.68;0.32;0.265;0.69;0.15;0.06_Rel_Lin", description(customTags));
        assertEquals("RGB_D65_DCI_Rel_Lin", description(enumTags));
        for (String sig : new String[] {"wtpt", "chad", "rXYZ", "gXYZ", "bXYZ", "rTRC"}) {
            assertArrayEquals(enumTags.get(sig), customTags.get(sig), sig);
        }
        // the enum encoding has a CICP code
        assertTrue(enumTags.containsKey("cicp"));
    }

    @Test
    void grayWithWhitePointOutsideTheUnitSquareReturnsNull()
    {
        assertNull(ICCProfileSynthesizer.synthesize(ColorFlags.CE_GRAY, ColorFlags.WP_CUSTOM, new CIEXY(0.3f, 0f),
            ColorFlags.PRI_SRGB, null, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE));
        assertNull(ICCProfileSynthesizer.synthesize(ColorFlags.CE_GRAY, ColorFlags.WP_CUSTOM, new CIEXY(-0.1f, 0.3f),
            ColorFlags.PRI_SRGB, null, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE));
    }

    @Test
    void grayWithTinyWhitePointYReturnsNull()
    {
        // 1 / y overflows the s15Fixed16 range of the wtpt tag
        assertNull(ICCProfileSynthesizer.synthesize(ColorFlags.CE_GRAY, ColorFlags.WP_CUSTOM,
            new CIEXY(0.3f, 0.000001f), ColorFlags.PRI_SRGB, null, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE));
    }

    @Test
    void nearlyCollinearPrimariesReturnNull()
    {
        // the determinant passes the 1e-10 check, but the colorants overflow s15Fixed16
        CIEPrimaries prim = new CIEPrimaries(new CIEXY(0.64f, 0.33f), new CIEXY(0.3f, 0.6f),
            new CIEXY(0.300001f, 0.6f));
        assertNull(ICCProfileSynthesizer.synthesize(ColorFlags.CE_RGB, ColorFlags.WP_D65, null, ColorFlags.PRI_CUSTOM,
            prim, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE));
    }

    @Test
    void unsupportedEncodingsReturnNull()
    {
        assertNull(synthesize(ColorFlags.CE_XYB, ColorFlags.PRI_SRGB, ColorFlags.TF_SRGB, ColorFlags.RI_RELATIVE));
        assertNull(synthesize(ColorFlags.CE_RGB, ColorFlags.PRI_SRGB, ColorFlags.TF_UNKNOWN, ColorFlags.RI_RELATIVE));
    }

    @Test
    void formatGMatchesPrintf()
    {
        assertEquals("0.45455", ICCProfileSynthesizer.formatG(0.45455));
        assertEquals("0.3127", ICCProfileSynthesizer.formatG(0.3127));
        assertEquals("0.333333", ICCProfileSynthesizer.formatG(1.0 / 3));
        assertEquals("1", ICCProfileSynthesizer.formatG(1.0));
        assertEquals("0.0001", ICCProfileSynthesizer.formatG(0.0001));
        assertEquals("1e-05", ICCProfileSynthesizer.formatG(0.00001));
        assertEquals("-0.0366", ICCProfileSynthesizer.formatG(-0.0366));
        assertEquals("1.23457e+06", ICCProfileSynthesizer.formatG(1234567.0));
        assertEquals("99999.9", ICCProfileSynthesizer.formatG(99999.95)); // the double is just below
        assertEquals("1e+06", ICCProfileSynthesizer.formatG(999999.5)); // exact tie, to even
    }
}
