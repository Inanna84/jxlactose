package com.inanna.jxlactose.io;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.inanna.jxlactose.JXLImage;
import com.inanna.jxlactose.color.CIEPrimaries;
import com.inanna.jxlactose.color.CIEXY;
import com.inanna.jxlactose.color.ColorFlags;

/**
 * Synthesizes the ICC profile that libjxl creates for an enum color encoding (a JPEG XL color
 * encoding without an embedded ICC profile). This is a port of {@code MaybeCreateProfileImpl} in
 * libjxl v0.11.0 ({@code lib/jxl/cms/jxl_cms_internal.h}), including its float arithmetic, so that
 * for SDR transfer functions the result is byte-identical to libjxl's profile. The conformance
 * corpus expects those bytes as {@code original.icc}. (libjxl v0.10 and older round negative
 * values differently, and its matrix products are float, so their profiles can differ in the last
 * bit of some {@code chad} entries; newer libjxl uses short descriptions for more encodings.)
 * <p>
 * Differences from libjxl: for PQ and HLG, libjxl writes a tone-mapping 3D LUT (Lab PCS) when the
 * primaries and white point have a CICP code; this class always writes the 1D table that libjxl
 * uses otherwise. That table describes the samples without tone mapping. XYB and unknown color
 * spaces and the unknown transfer function are not supported.
 */
public final class ICCProfileSynthesizer
{

    private static final int JXL_TF_GAMMA = 65535;
    private static final int JXL_TF_709 = 1;
    private static final int JXL_TF_UNKNOWN = 2;
    private static final int JXL_TF_LINEAR = 8;
    private static final int JXL_TF_SRGB = 13;
    private static final int JXL_TF_PQ = 16;
    private static final int JXL_TF_DCI = 17;
    private static final int JXL_TF_HLG = 18;

    private static final float[] BRADFORD = {
        0.8951f, 0.2664f, -0.1614f, -0.7502f, 1.7135f, 0.0367f, 0.0389f, -0.0685f, 1.0296f,
    };
    private static final float[] BRADFORD_INV = {
        0.9869929f, -0.1470543f, 0.1599627f, 0.4323053f, 0.5183603f, 0.0492912f, -0.0085287f,
        0.0400428f, 0.9684867f,
    };

    private ICCProfileSynthesizer()
    {
    }

    /**
     * The ICC profile for the color encoding that {@link NpyWriter#prepareFrame(JXLImage)} writes
     * the samples of {@code image} in: its tagged color space, primaries, white point and transfer
     * function.
     *
     * @return the profile, or {@code null} if this encoding has no synthesized profile
     */
    public static byte[] forTaggedEncoding(JXLImage image)
    {
        return forEncoding(image, image.getTaggedTransfer());
    }

    /**
     * The ICC profile for the tagged color space, primaries and white point of {@code image}, with
     * the given transfer function. For the samples in the image's buffer as decoded, pass
     * {@link JXLImage#getTransfer()}: for an XYB image that is linear, not the tagged transfer.
     *
     * @param transfer a {@code ColorFlags.TF_*} value, or a gamma value below {@code 1 << 24}
     * @return the profile, or {@code null} if this encoding has no synthesized profile
     */
    public static byte[] forEncoding(JXLImage image, int transfer)
    {
        return synthesize(image.getColorEncoding(), image.getWhitePoint(), image.getCIEWhitePoint(),
            image.getPrimaries(), image.getCIEPrimaries(), transfer,
            image.getHeader().getColorEncoding().renderingIntent);
    }

    /**
     * Synthesizes the profile for a color encoding, with jxlactose's {@link ColorFlags} values.
     *
     * @param colorEncoding {@link ColorFlags#CE_RGB} or {@link ColorFlags#CE_GRAY}
     * @param whitePoint the white point enum; {@code white} is used for
     * {@link ColorFlags#WP_CUSTOM}
     * @param primaries the primaries enum; {@code prim} is used for {@link ColorFlags#PRI_CUSTOM}
     * @param transfer a {@code ColorFlags.TF_*} value, or a gamma value below {@code 1 << 24}
     * @param renderingIntent a {@code ColorFlags.RI_*} value
     * @return the profile, or {@code null} if this encoding has no synthesized profile, including
     *     invalid encodings (a white point outside the unit square, primaries that are
     *     collinear or nearly so) and values outside the ICC fixed-point range
     */
    public static byte[] synthesize(int colorEncoding, int whitePoint, CIEXY white, int primaries,
        CIEPrimaries prim, int transfer, int renderingIntent)
    {
        try {
            return synthesizeOrThrow(colorEncoding, whitePoint, white, primaries, prim, transfer, renderingIntent);
        } catch (OutOfRangeException e) {
            return null;
        }
    }

    /** libjxl returns a failing {@code Status} where this throws {@link OutOfRangeException}. */
    private static byte[] synthesizeOrThrow(int colorEncoding, int whitePoint, CIEXY white, int primaries,
        CIEPrimaries prim, int transfer, int renderingIntent)
        throws OutOfRangeException
    {
        if (colorEncoding != ColorFlags.CE_RGB && colorEncoding != ColorFlags.CE_GRAY) {
            return null;
        }
        boolean gray = colorEncoding == ColorFlags.CE_GRAY;
        double[] wp = whitePointXY(whitePoint, white);
        if (wp == null || renderingIntent < 0 || renderingIntent > 3) {
            return null;
        }
        double[] pr = null;
        if (!gray) {
            pr = primariesXY(primaries, prim);
            if (pr == null) {
                return null;
            }
        }
        int tf;
        double gamma = 0;
        if (transfer < (1 << 24)) {
            tf = JXL_TF_GAMMA;
            gamma = transfer * (1.0 / 10000000);
            if (gamma <= 0 || gamma > 1) {
                return null;
            }
        } else {
            tf = transfer - (1 << 24);
            if (tf == JXL_TF_UNKNOWN) {
                return null;
            }
        }

        Tags tags = new Tags();
        tags.add("desc", mluc(description(gray, whitePoint, wp, primaries, pr, tf, gamma, renderingIntent)));
        tags.add("cprt", mluc("CC0"));
        if (gray) {
            if (!validWhite((float)wp[0], (float)wp[1])) {
                return null;
            }
            float factor = (float)(1 / wp[1]);
            tags.add("wtpt", xyz((float)(wp[0] * factor), 1f, (float)((1 - wp[0] - wp[1]) * factor)));
        } else {
            tags.add("wtpt", xyz(0.964203f, 1.0f, 0.824905f));
            float[] chad = adaptToXYZD50((float)wp[0], (float)wp[1]);
            if (chad == null) {
                return null;
            }
            ByteArrayOutputStream sf32 = new ByteArrayOutputStream();
            writeTag(sf32, "sf32");
            writeUint32(sf32, 0);
            for (float v : chad) {
                writeS15Fixed16(sf32, v);
            }
            tags.add("chad", sf32.toByteArray());
            byte[] cicp = cicp(primaries, whitePoint, tf);
            if (cicp != null) {
                tags.add("cicp", cicp);
            }
            float[] m = primariesToXYZD50((float)pr[0], (float)pr[1], (float)pr[2], (float)pr[3],
                (float)pr[4], (float)pr[5], (float)wp[0], (float)wp[1]);
            if (m == null) {
                return null;
            }
            tags.add("rXYZ", xyz(m[0], m[3], m[6]));
            tags.add("gXYZ", xyz(m[1], m[4], m[7]));
            tags.add("bXYZ", xyz(m[2], m[5], m[8]));
        }

        byte[] trc = trc(tf, gamma);
        if (trc == null) {
            return null;
        }
        if (gray) {
            tags.add("kTRC", trc);
        } else {
            tags.addShared(new String[] {"rTRC", "gTRC", "bTRC"}, trc);
        }
        return tags.toProfile(gray, renderingIntent);
    }

    private static double[] whitePointXY(int whitePoint, CIEXY white)
    {
        switch (whitePoint) {
            case ColorFlags.WP_D65:
                return new double[] {0.3127, 0.3290};

            case ColorFlags.WP_DCI:
                return new double[] {0.314, 0.351};

            case ColorFlags.WP_E:
                return new double[] {1.0 / 3, 1.0 / 3};

            case ColorFlags.WP_CUSTOM:
                return white == null ? null : new double[] {customXY(white.x), customXY(white.y)};

            default:
                return null;
        }
    }

    private static double[] primariesXY(int primaries, CIEPrimaries prim)
    {
        switch (primaries) {
            case ColorFlags.PRI_SRGB:
                return new double[] {0.639998686, 0.330010138, 0.300003784, 0.600003357, 0.150002046,
                    0.059997204};

            case ColorFlags.PRI_BT2100:
                return new double[] {0.708, 0.292, 0.170, 0.797, 0.131, 0.046};

            case ColorFlags.PRI_P3:
                return new double[] {0.680, 0.320, 0.265, 0.690, 0.150, 0.060};

            case ColorFlags.PRI_CUSTOM:
                if (prim == null) {
                    return null;
                }
                return new double[] {customXY(prim.red.x), customXY(prim.red.y), customXY(prim.green.x),
                    customXY(prim.green.y), customXY(prim.blue.x), customXY(prim.blue.y)};

            default:
                return null;
        }
    }

    /**
     * Custom xy values are signalled as integers in millionths. jxlactose stores them as
     * {@code int * 1e-6f}, which is close enough to recover the integer; libjxl uses
     * {@code int * (1.0 / 1e6)} in double precision.
     */
    private static double customXY(float value)
    {
        return Math.round(value * 1e6) * (1.0 / 1000000);
    }

    private static String description(boolean gray, int whitePoint, double[] wp, int primaries, double[] pr,
        int tf, double gamma, int renderingIntent)
    {
        // libjxl v0.11 short names (newer libjxl uses them for more encodings)
        if (!gray && whitePoint == ColorFlags.WP_D65) {
            if (renderingIntent == ColorFlags.RI_PERCEPTUAL && tf == JXL_TF_SRGB) {
                if (primaries == ColorFlags.PRI_SRGB) {
                    return "sRGB";
                }
                if (primaries == ColorFlags.PRI_P3) {
                    return "DisplayP3";
                }
            }
            if (renderingIntent == ColorFlags.RI_RELATIVE && primaries == ColorFlags.PRI_BT2100) {
                if (tf == JXL_TF_PQ) {
                    return "Rec2100PQ";
                }
                if (tf == JXL_TF_HLG) {
                    return "Rec2100HLG";
                }
            }
        }
        StringBuilder d = new StringBuilder(gray ? "Gra" : "RGB");
        d.append('_');
        switch (whitePoint) {
            case ColorFlags.WP_D65:
                d.append("D65");
                break;

            case ColorFlags.WP_E:
                d.append("EER");
                break;

            case ColorFlags.WP_DCI:
                d.append("DCI");
                break;

            default:
                d.append(formatG(wp[0])).append(';').append(formatG(wp[1]));
                break;
        }
        if (!gray) {
            d.append('_');
            switch (primaries) {
                case ColorFlags.PRI_SRGB:
                    d.append("SRG");
                    break;

                case ColorFlags.PRI_BT2100:
                    d.append("202");
                    break;

                case ColorFlags.PRI_P3:
                    d.append("DCI");
                    break;

                default:
                    for (int i = 0; i < 6; i++) {
                        if (i > 0) {
                            d.append(';');
                        }
                        d.append(formatG(pr[i]));
                    }
                    break;
            }
        }
        d.append('_').append(new String[] {"Per", "Rel", "Sat", "Abs"}[renderingIntent]);
        d.append('_');
        switch (tf) {
            case JXL_TF_GAMMA:
                d.append('g').append(formatG(gamma));
                break;

            case JXL_TF_SRGB:
                d.append("SRG");
                break;

            case JXL_TF_LINEAR:
                d.append("Lin");
                break;

            case JXL_TF_709:
                d.append("709");
                break;

            case JXL_TF_PQ:
                d.append("PeQ");
                break;

            case JXL_TF_HLG:
                d.append("HLG");
                break;

            case JXL_TF_DCI:
                d.append("DCI");
                break;

            default:
                d.append("TF?");
                break;
        }
        return d.toString();
    }

    /** Formats like C's {@code printf("%g", value)}, which libjxl's {@code ToString(double)} uses. */
    static String formatG(double value)
    {
        if (value == 0) {
            return 1 / value < 0 ? "-0" : "0";
        }
        BigDecimal bd = new BigDecimal(value).round(new MathContext(6, RoundingMode.HALF_EVEN));
        int exp = bd.precision() - bd.scale() - 1;
        if (exp < -4 || exp >= 6) {
            String mantissa = stripZeros(bd.movePointLeft(exp).setScale(5, RoundingMode.UNNECESSARY).toPlainString());
            int a = Math.abs(exp);
            return mantissa + (exp < 0 ? "e-" : "e+") + (a < 10 ? "0" : "") + a;
        }
        return stripZeros(bd.setScale(5 - exp, RoundingMode.UNNECESSARY).toPlainString());
    }

    private static String stripZeros(String s)
    {
        if (s.indexOf('.') < 0) {
            return s;
        }
        int end = s.length();
        while (s.charAt(end - 1) == '0') {
            end--;
        }
        if (s.charAt(end - 1) == '.') {
            end--;
        }
        return s.substring(0, end);
    }

    private static byte[] cicp(int primaries, int whitePoint, int tf)
    {
        int code;
        if (primaries == ColorFlags.PRI_P3) {
            if (whitePoint == ColorFlags.WP_D65) {
                code = 12;
            } else if (whitePoint == ColorFlags.WP_DCI) {
                code = 11;
            } else {
                return null;
            }
        } else if (primaries != ColorFlags.PRI_CUSTOM && whitePoint == ColorFlags.WP_D65) {
            code = primaries;
        } else {
            return null;
        }
        if (tf == JXL_TF_UNKNOWN || tf == JXL_TF_GAMMA) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTag(out, "cicp");
        writeUint32(out, 0);
        out.write(code);
        out.write(tf);
        out.write(0); // matrix coefficients
        out.write(1); // full range
        return out.toByteArray();
    }

    private static byte[] trc(int tf, double gamma)
        throws OutOfRangeException
    {
        switch (tf) {
            case JXL_TF_GAMMA:
                return para(0, (float)(1.0 / gamma));

            case JXL_TF_SRGB:
                return para(3, 2.4f, (float)(1.0 / 1.055), (float)(0.055 / 1.055), (float)(1.0 / 12.92),
                    0.04045f);

            case JXL_TF_709:
                return para(3, (float)(1.0 / 0.45), (float)(1.0 / 1.099), (float)(0.099 / 1.099),
                    (float)(1.0 / 4.5), 0.081f);

            case JXL_TF_LINEAR:
                return para(3, 1f, 1f, 0f, 1f, 0f);

            case JXL_TF_DCI:
                return para(3, 2.6f, 1f, 0f, 1f, 0f);

            case JXL_TF_PQ:
            case JXL_TF_HLG:
                return curv(tableCurve(64, tf == JXL_TF_HLG));

            default:
                return null;
        }
    }

    private static byte[] para(int type, float... params)
        throws OutOfRangeException
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTag(out, "para");
        writeUint32(out, 0);
        writeUint16(out, type);
        writeUint16(out, 0);
        for (float p : params) {
            writeS15Fixed16(out, p);
        }
        return out.toByteArray();
    }

    private static byte[] curv(int[] table)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTag(out, "curv");
        writeUint32(out, 0);
        writeUint32(out, table.length);
        for (int v : table) {
            writeUint16(out, v);
        }
        return out.toByteArray();
    }

    /** libjxl's {@code CreateTableCurve} without tone mapping: the EOTF, 1.0 = 10000 nits for PQ. */
    private static int[] tableCurve(int n, boolean hlg)
    {
        int[] table = new int[n];
        for (int i = 0; i < n; i++) {
            float x = (float)i / (n - 1);
            double e = x;
            double y = hlg ? hlgDisplayFromEncoded(e) : pqDisplayFromEncoded(e);
            if (y > 1.0) {
                y = 1.0;
            }
            table[i] = Math.round((float)(y * 65535.0));
        }
        return table;
    }

    private static double hlgDisplayFromEncoded(double e)
    {
        if (e == 0.0) {
            return 0.0;
        }
        final double a = 0.17883277;
        final double b = 1 - 4 * a;
        final double c = 0.5599107295;
        if (e <= 0.5) {
            return (float)(e * e * (1.0 / 3));
        }
        return (float)((Math.exp((e - c) * (1.0 / a)) + b) * (1.0 / 12));
    }

    private static double pqDisplayFromEncoded(double e)
    {
        if (e == 0.0) {
            return 0.0;
        }
        final double m1 = 2610.0 / 16384;
        final double m2 = (2523.0 / 4096) * 128;
        final double c1 = 3424.0 / 4096;
        final double c2 = (2413.0 / 4096) * 32;
        final double c3 = (2392.0 / 4096) * 32;
        double xp = Math.pow(e, 1.0 / m2);
        double num = Math.max(xp - c1, 0.0);
        double den = c2 - c3 * xp;
        return (float)Math.pow(num / den, 1.0 / m1);
    }

    private static byte[] mluc(String text)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTag(out, "mluc");
        writeUint32(out, 0);
        writeUint32(out, 1);
        writeUint32(out, 12);
        writeTag(out, "enUS");
        writeUint32(out, text.length() * 2);
        writeUint32(out, 28);
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        for (byte c : ascii) {
            out.write(0);
            out.write(c);
        }
        return out.toByteArray();
    }

    private static byte[] xyz(float x, float y, float z)
        throws OutOfRangeException
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTag(out, "XYZ ");
        writeUint32(out, 0);
        writeS15Fixed16(out, x);
        writeS15Fixed16(out, y);
        writeS15Fixed16(out, z);
        return out.toByteArray();
    }

    // Matrix math as in libjxl v0.11 matrix_ops.h: float matrices, double accumulation.

    private static void mul3x3Vector(float[] a, float[] b, float[] c)
    {
        for (int y = 0; y < 3; y++) {
            double e = 0;
            for (int x = 0; x < 3; x++) {
                e += a[y * 3 + x] * b[x];
            }
            c[y] = (float)e;
        }
    }

    /** The column of {@code b} is widened to double first, so the products are double. */
    private static float[] mul3x3Matrix(float[] a, float[] b)
    {
        float[] c = new float[9];
        double[] temp = new double[3];
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                temp[z] = b[z * 3 + x];
            }
            for (int y = 0; y < 3; y++) {
                c[y * 3 + x] = (float)(a[y * 3] * temp[0] + a[y * 3 + 1] * temp[1] + a[y * 3 + 2] * temp[2]);
            }
        }
        return c;
    }

    private static boolean inv3x3Matrix(float[] m)
    {
        double[] t = new double[9];
        t[0] = (double)m[4] * m[8] - (double)m[5] * m[7];
        t[1] = (double)m[2] * m[7] - (double)m[1] * m[8];
        t[2] = (double)m[1] * m[5] - (double)m[2] * m[4];
        t[3] = (double)m[5] * m[6] - (double)m[3] * m[8];
        t[4] = (double)m[0] * m[8] - (double)m[2] * m[6];
        t[5] = (double)m[2] * m[3] - (double)m[0] * m[5];
        t[6] = (double)m[3] * m[7] - (double)m[4] * m[6];
        t[7] = (double)m[1] * m[6] - (double)m[0] * m[7];
        t[8] = (double)m[0] * m[4] - (double)m[1] * m[3];
        double det = m[0] * t[0] + m[1] * t[3] + m[2] * t[6];
        if (Math.abs(det) < 1e-10) {
            return false;
        }
        double idet = 1.0 / det;
        for (int i = 0; i < 9; i++) {
            m[i] = (float)(t[i] * idet);
        }
        return true;
    }

    private static boolean validWhite(float wx, float wy)
    {
        return wx >= 0 && wx <= 1 && wy > 0 && wy <= 1;
    }

    private static float[] adaptToXYZD50(float wx, float wy)
    {
        if (!validWhite(wx, wy)) {
            return null;
        }
        float[] w = {wx / wy, 1.0f, (1.0f - wx - wy) / wy};
        if (!Float.isFinite(w[0]) || !Float.isFinite(w[2])) {
            return null;
        }
        float[] w50 = {0.96422f, 1.0f, 0.82521f};
        float[] lms = new float[3];
        float[] lms50 = new float[3];
        mul3x3Vector(BRADFORD, w, lms);
        mul3x3Vector(BRADFORD, w50, lms50);
        if (lms[0] == 0 || lms[1] == 0 || lms[2] == 0) {
            return null;
        }
        float[] a = {lms50[0] / lms[0], 0, 0, 0, lms50[1] / lms[1], 0, 0, 0, lms50[2] / lms[2]};
        if (!Float.isFinite(a[0]) || !Float.isFinite(a[4]) || !Float.isFinite(a[8])) {
            return null;
        }
        return mul3x3Matrix(BRADFORD_INV, mul3x3Matrix(a, BRADFORD));
    }

    private static float[] primariesToXYZD50(float rx, float ry, float gx, float gy, float bx, float by,
        float wx, float wy)
    {
        if (!validWhite(wx, wy)) {
            return null;
        }
        float[] primaries = {rx, gx, bx, ry, gy, by, 1.0f - rx - ry, 1.0f - gx - gy, 1.0f - bx - by};
        float[] inv = Arrays.copyOf(primaries, primaries.length);
        if (!inv3x3Matrix(inv)) {
            return null;
        }
        float[] w = {wx / wy, 1.0f, (1.0f - wx - wy) / wy};
        if (!Float.isFinite(w[0]) || !Float.isFinite(w[2])) {
            return null;
        }
        float[] xyz = new float[3];
        mul3x3Vector(inv, w, xyz);
        float[] a = {xyz[0], 0, 0, 0, xyz[1], 0, 0, 0, xyz[2]};
        float[] toXYZ = mul3x3Matrix(primaries, a);
        float[] d50 = adaptToXYZD50(wx, wy);
        return d50 == null ? null : mul3x3Matrix(d50, toXYZ);
    }

    // Big-endian ICC field writers.

    private static void writeTag(ByteArrayOutputStream out, String tag)
    {
        byte[] b = tag.getBytes(StandardCharsets.US_ASCII);
        out.write(b, 0, 4);
    }

    private static void writeUint32(ByteArrayOutputStream out, long v)
    {
        out.write((int)(v >>> 24) & 0xFF);
        out.write((int)(v >>> 16) & 0xFF);
        out.write((int)(v >>> 8) & 0xFF);
        out.write((int)v & 0xFF);
    }

    private static void writeUint16(ByteArrayOutputStream out, int v)
    {
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    /** As libjxl: {@code std::lround(value * 65536.0f)}, the product in float, ties away from zero. */
    private static void writeS15Fixed16(ByteArrayOutputStream out, float value)
        throws OutOfRangeException
    {
        if (!(value >= -32767.995f && value <= 32767.995f)) {
            throw new OutOfRangeException(value);
        }
        float scaled = value * 65536.0f;
        long rounded = (long)Math.floor(Math.abs((double)scaled) + 0.5);
        writeUint32(out, (scaled < 0 ? -rounded : rounded) & 0xFFFFFFFFL);
    }

    /** A value that doesn't fit the ICC s15Fixed16 range (or is NaN): the profile can't be written. */
    private static final class OutOfRangeException
        extends Exception
    {

        private static final long serialVersionUID = 1L;

        OutOfRangeException(float value)
        {
            super("ICC value out of range: " + value);
        }
    }

    /** Tag data, appended in order, each padded to 4 bytes, plus the tag table entries pointing into it. */
    private static final class Tags
    {

        private final ByteArrayOutputStream data = new ByteArrayOutputStream();
        private final List<String> signatures = new ArrayList<>();
        private final List<int[]> entries = new ArrayList<>(); // {offset in data, size}

        void add(String signature, byte[] tag)
        {
            this.addShared(new String[] {signature}, tag);
        }

        void addShared(String[] signatures, byte[] tag)
        {
            int offset = this.data.size();
            this.data.write(tag, 0, tag.length);
            while ((this.data.size() & 3) != 0) {
                this.data.write(0);
            }
            int size = this.data.size() - offset;
            for (String s : signatures) {
                this.signatures.add(s);
                this.entries.add(new int[] {offset, size});
            }
        }

        byte[] toProfile(boolean gray, int renderingIntent)
        {
            int tableSize = 4 + 12 * this.signatures.size();
            int total = 128 + tableSize + this.data.size();
            ByteArrayOutputStream out = new ByteArrayOutputStream(total);
            writeUint32(out, total);
            writeTag(out, "jxl ");
            writeUint32(out, 0x04400000L);
            writeTag(out, "mntr");
            writeTag(out, gray ? "GRAY" : "RGB ");
            writeTag(out, "XYZ ");
            writeUint16(out, 2019);
            writeUint16(out, 12);
            writeUint16(out, 1);
            writeUint16(out, 0);
            writeUint16(out, 0);
            writeUint16(out, 0);
            writeTag(out, "acsp");
            writeTag(out, "APPL");
            for (int i = 0; i < 5; i++) {
                writeUint32(out, 0); // flags, device manufacturer, model, attributes
            }
            writeUint32(out, renderingIntent);
            writeUint32(out, 0x0000F6D6L); // D50 illuminant of the PCS
            writeUint32(out, 0x00010000L);
            writeUint32(out, 0x0000D32DL);
            writeTag(out, "jxl ");
            while (out.size() < 128) {
                out.write(0); // profile ID (filled in below) and reserved bytes
            }
            writeUint32(out, this.signatures.size());
            for (int i = 0; i < this.signatures.size(); i++) {
                writeTag(out, this.signatures.get(i));
                writeUint32(out, 128 + tableSize + this.entries.get(i)[0]);
                writeUint32(out, this.entries.get(i)[1]);
            }
            byte[] tagData = this.data.toByteArray();
            out.write(tagData, 0, tagData.length);
            byte[] icc = out.toByteArray();

            // Profile ID: MD5 of the profile with the flags, rendering intent and ID fields zeroed.
            byte[] forSum = Arrays.copyOf(icc, icc.length);
            for (int i = 0; i < 4; i++) {
                forSum[44 + i] = 0;
                forSum[64 + i] = 0;
            }
            try {
                byte[] md5 = MessageDigest.getInstance("MD5").digest(forSum); // nosemgrep:
                                                                              // java.lang.security.audit.crypto.use-of-md5.use-of-md5
                System.arraycopy(md5, 0, icc, 84, 16);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("MD5 is not available", e);
            }
            return icc;
        }
    }
}
