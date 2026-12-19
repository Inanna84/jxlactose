package com.inanna.jxlactose.awt;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferUShort;
import java.awt.image.PixelInterleavedSampleModel;
import java.io.IOException;

import javax.imageio.ImageTypeSpecifier;

import com.inanna.jxlactose.JXLImage;
import com.inanna.jxlactose.JXLOptions;
import com.inanna.jxlactose.bundle.ImageHeader;
import com.inanna.jxlactose.color.ColorFlags;
import com.inanna.jxlactose.color.ColorManagement;
import com.inanna.jxlactose.util.ImageBuffer;

/**
 * Converts a decoded {@link JXLImage} to an interleaved {@link BufferedImage}.
 * <p>
 * An embedded ICC profile is preserved when it can be decoded and its component count matches the color
 * channels; otherwise samples are converted to sRGB (or gray with sRGB transfer). XYB is always converted to
 * sRGB.
 * <p>
 * Bit depth: ≤8 → {@link DataBuffer#TYPE_BYTE}; &gt;8 or float → {@link DataBuffer#TYPE_USHORT}.
 */
public final class DecodeToBufferedImage
{

    private DecodeToBufferedImage()
    {
    }

    /**
     * Builds the {@link ImageTypeSpecifier} for a JPEG XL image from its header (no pixel decode).
     */
    public static ImageTypeSpecifier createImageType(ImageHeader header)
    {
        int colors = header.getColorChannelCount();
        boolean hasAlpha = header.hasAlpha();

        int colorBitDepth = header.getBitDepthHeader().bitsPerSample;
        int alphaBitDepth = hasAlpha ? header.getExtraChannelInfo(header.getAlphaIndex(0)).bitDepth.bitsPerSample : 0;
        int dataType = Math.max(colorBitDepth, alphaBitDepth) > 8 ? DataBuffer.TYPE_USHORT : DataBuffer.TYPE_BYTE;

        ColorSpace colorSpace = colorSpaceFor(header, colors);
        int bands = colors + (hasAlpha ? 1 : 0);
        return ImageTypeSpecifier.createInterleaved(colorSpace, createBandOffsets(bands, hasAlpha), dataType, hasAlpha,
            false);
    }

    /**
     * Packs {@code image} into an interleaved {@link BufferedImage} matching
     * {@link #createImageType(ImageHeader)}. Embedded ICC is preserved when usable; otherwise samples are
     * converted to sRGB (or gray with sRGB transfer).
     */
    public static BufferedImage toBufferedImage(JXLImage image)
        throws IOException
    {
        return toBufferedImage(image, createImageType(image.getHeader()));
    }

    /**
     * Same as {@link #toBufferedImage(JXLImage)} but packs into a destination type chosen by the caller
     * (typically {@link #createImageType(ImageHeader)} from the stream header).
     */
    public static BufferedImage toBufferedImage(JXLImage image, ImageTypeSpecifier type)
        throws IOException
    {
        int colors = image.getColorChannelCount();
        int colorBitDepth = image.getTaggedBitDepth(0);
        ImageBuffer[] buffers = image.getBuffer(false);

        // Snapshot alpha before any color transform: transforms may not retain extra channels.
        ImageBuffer alpha = null;
        int alphaBitDepth = 0;
        if (image.hasAlpha()) {
            int alphaChannel = colors + image.getAlphaIndex();
            alpha = new ImageBuffer(buffers[alphaChannel]);
            alphaBitDepth = image.getTaggedBitDepth(alphaChannel);
            if (image.isAlphaPremultiplied()) {
                unpremultiply(buffers, colors, colorBitDepth, alpha, alphaBitDepth);
            }
        }

        if (isEmbeddedIccColorSpace(type.getColorModel().getColorSpace())) {
            buffers = image.getBuffer(false);
        } else {
            buffers = convertToSRGB(image, colors, colorBitDepth).getBuffer(false);
        }

        int bands = colors + (alpha != null ? 1 : 0);
        ImageBuffer[] channels = new ImageBuffer[bands];
        int[] bitDepths = new int[bands];
        for (int c = 0; c < colors; c++) {
            channels[c] = new ImageBuffer(buffers[c]);
            bitDepths[c] = colorBitDepth;
        }
        if (alpha != null) {
            channels[colors] = alpha;
            bitDepths[colors] = alphaBitDepth;
        }

        int maxValue = type.getSampleModel().getDataType() == DataBuffer.TYPE_BYTE ? 0xFF : 0xFFFF;
        toIntSamples(channels, bitDepths, maxValue);

        BufferedImage result = type.createBufferedImage(image.getWidth(), image.getHeight());
        interleave(channels, result);
        return result;
    }

    private static JXLImage convertToSRGB(JXLImage image, int colors, int colorBitDepth)
    {
        if (image.getTransfer() == ColorFlags.TF_LINEAR) {
            // Avoid wrong int→float scaling inside transfer for linear-tagged integer samples.
            toFloat(image.getBuffer(false), colors, colorBitDepth);
        }
        if (colors == 1) {
            // Gray: transfer only — never fillColor()/transform (would expand to RGB).
            return image.transfer(ColorFlags.TF_SRGB, JXLOptions.PEAK_DETECT_AUTO);
        }
        return image.transform(ColorManagement.PRI_SRGB, ColorManagement.WP_D65, ColorFlags.TF_SRGB,
            JXLOptions.PEAK_DETECT_AUTO);
    }

    private static ColorSpace colorSpaceFor(ImageHeader header, int colors)
    {
        ICC_ColorSpace icc = usableIccColorSpace(header, colors);
        if (icc != null) {
            return icc;
        }
        return ColorSpace.getInstance(colors == 1 ? ColorSpace.CS_GRAY : ColorSpace.CS_sRGB);
    }

    static ICC_ColorSpace usableIccColorSpace(ImageHeader header, int colors)
    {
        if (header == null || header.isXYBEncoded()) {
            return null;
        }
        try {
            byte[] icc = header.getDecodedICC();
            if (icc == null || icc.length == 0) {
                return null;
            }
            ICC_Profile profile = ICC_Profile.getInstance(icc);
            if (profile.getNumComponents() != colors) {
                return null;
            }
            return new ICC_ColorSpace(profile);
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    static boolean isEmbeddedIccColorSpace(ColorSpace colorSpace)
    {
        if (!(colorSpace instanceof ICC_ColorSpace)) {
            return false;
        }
        return colorSpace != ColorSpace.getInstance(ColorSpace.CS_sRGB)
            && colorSpace != ColorSpace.getInstance(ColorSpace.CS_GRAY);
    }

    private static void interleave(ImageBuffer[] channels, BufferedImage destination)
    {
        int width = destination.getWidth();
        int height = destination.getHeight();
        int bands = channels.length;

        DataBuffer dataBuffer = destination.getRaster().getDataBuffer();
        int[] offsets = ((PixelInterleavedSampleModel)destination.getSampleModel()).getBandOffsets();

        for (int c = 0; c < bands; c++) {
            int[][] samples = channels[c].getIntBuffer();
            for (int y = 0; y < height; y++) {
                int pos = y * width * bands + offsets[c];
                if (dataBuffer instanceof DataBufferByte) {
                    copyRow(samples[y], width, ((DataBufferByte)dataBuffer).getData(), pos, bands);
                } else {
                    copyRow(samples[y], width, ((DataBufferUShort)dataBuffer).getData(), pos, bands);
                }
            }
        }
    }

    private static void copyRow(int[] row, int width, byte[] destination, int pos, int stride)
    {
        for (int x = 0; x < width; x++, pos += stride) {
            destination[pos] = (byte)row[x];
        }
    }

    private static void copyRow(int[] row, int width, short[] destination, int pos, int stride)
    {
        for (int x = 0; x < width; x++, pos += stride) {
            destination[pos] = (short)row[x];
        }
    }

    static int[] createBandOffsets(int bands, boolean hasAlpha)
    {
        int[] offsets = new int[bands];
        if (bands >= 3) {
            // BGR / ABGR (alpha first when present), matching common Java2D layouts.
            int colorBands = hasAlpha ? bands - 1 : bands;
            for (int c = 0; c < colorBands; c++) {
                offsets[c] = bands - 1 - c;
            }
        } else {
            for (int c = 0; c < bands; c++) {
                offsets[c] = c;
            }
        }
        return offsets;
    }

    private static int maxValue(int bitDepth)
    {
        return bitDepth >= 31 ? Integer.MAX_VALUE : (1 << bitDepth) - 1;
    }

    private static void toFloat(ImageBuffer[] buffers, int count, int bitDepth)
    {
        for (int c = 0; c < count; c++) {
            buffers[c].castToFloatWithMax(maxValue(bitDepth));
        }
    }

    private static void unpremultiply(ImageBuffer[] buffers, int colors, int colorBitDepth, ImageBuffer alphaBuffer,
        int alphaBitDepth)
    {
        alphaBuffer.castToFloatWithMax(maxValue(alphaBitDepth));
        toFloat(buffers, colors, colorBitDepth);
        float[][] alpha = alphaBuffer.getFloatBuffer();
        for (int c = 0; c < colors; c++) {
            float[][] samples = buffers[c].getFloatBuffer();
            for (int y = 0; y < alphaBuffer.height; y++) {
                for (int x = 0; x < alphaBuffer.width; x++) {
                    float a = alpha[y][x];
                    samples[y][x] = a > 0 ? samples[y][x] / a : 0;
                }
            }
        }
    }

    private static void toIntSamples(ImageBuffer[] channels, int[] bitDepths, int maxValue)
    {
        for (int c = 0; c < channels.length; c++) {
            ImageBuffer channel = channels[c];
            if (channel.isInt() && maxValue(bitDepths[c]) != maxValue) {
                channel.castToFloatWithMax(maxValue(bitDepths[c]));
            }
            channel.castToIntWithMax(maxValue);
            channel.clamp(maxValue);
        }
    }
}
