package com.traneptora.jxlatte.awt;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import com.traneptora.jxlatte.JXLDecoder;
import com.traneptora.jxlatte.JXLImage;
import com.traneptora.jxlatte.util.ImageBuffer;

// Based on
// https://git.sleeping.town/exa.mods/Yttr/src/branch/1.20.1/src/lib39/java/com/unascribed/lib39/avant/Lib39Avant.java
public class DecodeToBufferedImage
{

    private DecodeToBufferedImage()
    {
    }

    public static ByteBuffer decode(boolean swizzle, ByteBuffer buffer, IntBuffer x, IntBuffer y,
        IntBuffer channels_in_file)
        throws IOException
    {
        try (JXLDecoder dec = new JXLDecoder(new ByteBufferInputStream(buffer))) {
            JXLImage img = dec.decode();
            ImageBuffer[] bufs = img.getBuffer(false);
            int outSize = img.getWidth() * img.getHeight() * 4;
            ByteBuffer out = ByteBuffer.allocate(outSize);
            if (channels_in_file != null) {
                channels_in_file.put(0, 4);
            }
            x.put(0, img.getWidth());
            y.put(0, img.getHeight());

            int stride = img.getWidth();
            for (int ch = 0; ch < 4; ch++) {
                int idx = 0;
                if (ch == 3) {
                    if (img.hasAlpha()) {
                        idx = img.getColorChannelCount() + img.getAlphaIndex();
                    } else {
                        idx = -1;
                    }
                } else if (img.getColorChannelCount() == 3) {
                    idx = ch;
                } else {
                    idx = 0;
                }
                ImageBuffer buf = idx >= 0 && idx < bufs.length ? bufs[idx] : null;
                if (buf != null && !buf.isInt()) {
                    buf.castToInt(8);
                }
                int w = (buf == null ? img.getWidth() : buf.width);
                int h = (buf == null ? img.getHeight() : buf.height);
                for (int iy = 0; iy < h; iy++) {
                    for (int ix = 0; ix < w; ix++) {
                        int ofs = ch;
                        if (swizzle) {
                            if (ch == 3) {
                                ofs = 0;
                            } else {
                                ofs = ch + 1;
                            }
                        }
                        int col = (buf == null ? 0xFF : buf.getIntBuffer()[iy][ix]);
                        if (buf != null) {
                            int depth = img.getTaggedBitDepth(idx);
                            if (depth < 8) {
                                if (depth == 1) {
                                    col *= 255;
                                } else if (depth == 4) {
                                    col *= 2;
                                }
                            }
                        }
                        out.put((((iy * stride) + ix) * 4) + ofs, (byte)col);
                    }
                }
            }
            return out;
        }
    }
}
