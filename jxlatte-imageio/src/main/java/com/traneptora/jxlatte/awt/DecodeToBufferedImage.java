package com.traneptora.jxlatte.awt;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;

import com.traneptora.jxlatte.JXLImage;
import com.traneptora.jxlatte.JXLOptions;
import com.traneptora.jxlatte.color.ColorFlags;
import com.traneptora.jxlatte.color.ColorManagement;
import com.traneptora.jxlatte.util.ImageBuffer;

/**
 * Converts a decoded {@link JXLImage} to an sRGB {@link BufferedImage}.
 */
public final class DecodeToBufferedImage
{

    private DecodeToBufferedImage()
    {
    }

    /**
     * Transforms {@code image} to sRGB and packs it into {@code TYPE_INT_ARGB} or {@code TYPE_INT_RGB}.
     */
    public static BufferedImage toBufferedImage(JXLImage image)
        throws IOException
    {
        image = image.transform(ColorManagement.PRI_SRGB, ColorManagement.WP_D65, ColorFlags.TF_SRGB,
            JXLOptions.PEAK_DETECT_AUTO);
        if (image.getColorEncoding() == ColorFlags.CE_GRAY) {
            image = image.fillColor();
        }

        boolean hasAlpha = image.hasAlpha();
        int alphaIndex = image.getAlphaIndex();
        int colorChannels = image.getColorChannelCount();
        ImageBuffer[] src = image.getBuffer(false);

        ImageBuffer[] channels = new ImageBuffer[hasAlpha ? 4 : 3];
        for (int c = 0; c < 3; c++) {
            channels[c] = new ImageBuffer(src[c]);
        }
        if (hasAlpha) {
            channels[3] = new ImageBuffer(src[colorChannels + alphaIndex]);
        }

        if (image.isAlphaPremultiplied()) {
            castChannelsToFloat(channels, image, colorChannels, alphaIndex);
        } else {
            for (int c = 0; c < channels.length; c++) {
                int tagged = taggedBitDepth(image, c, colorChannels, alphaIndex);
                if (channels[c].isInt() && tagged != 8) {
                    castChannelsToFloat(channels, image, colorChannels, alphaIndex);
                    break;
                }
            }
        }

        if (hasAlpha && image.isAlphaPremultiplied()) {
            float[][] a = channels[3].getFloatBuffer();
            for (int c = 0; c < 3; c++) {
                float[][] buff = channels[c].getFloatBuffer();
                for (int y = 0; y < channels[c].height; y++) {
                    for (int x = 0; x < channels[c].width; x++) {
                        float alpha = a[y][x];
                        if (alpha != 0.0f) {
                            buff[y][x] /= alpha;
                        }
                    }
                }
            }
        }

        for (ImageBuffer channel : channels) {
            if (!channel.isInt()) {
                channel.castToIntWithMax(255);
            }
            channel.clamp(255);
        }

        int width = image.getWidth();
        int height = image.getHeight();
        int type = hasAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage out = new BufferedImage(width, height, type);
        int[] pixels = ((DataBufferInt)out.getRaster().getDataBuffer()).getData();

        int[][] r = channels[0].getIntBuffer();
        int[][] g = channels[1].getIntBuffer();
        int[][] b = channels[2].getIntBuffer();
        int[][] a = hasAlpha ? channels[3].getIntBuffer() : null;

        int i = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = (r[y][x] << 16) | (g[y][x] << 8) | b[y][x];
                if (hasAlpha) {
                    pixels[i++] = (a[y][x] << 24) | rgb;
                } else {
                    pixels[i++] = 0xFF000000 | rgb;
                }
            }
        }
        return out;
    }

    private static void castChannelsToFloat(ImageBuffer[] channels, JXLImage image, int colorChannels,
        int alphaIndex)
    {
        for (int c = 0; c < channels.length; c++) {
            channels[c].castToFloat(taggedBitDepth(image, c, colorChannels, alphaIndex));
        }
    }

    private static int taggedBitDepth(JXLImage image, int channel, int colorChannels, int alphaIndex)
    {
        if (channel < 3) {
            return image.getTaggedBitDepth(channel);
        }
        return image.getTaggedBitDepth(colorChannels + alphaIndex);
    }
}
