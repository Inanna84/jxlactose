package com.traneptora.jxlactose.frame.group;

import java.io.IOException;

import com.traneptora.jxlactose.frame.Frame;
import com.traneptora.jxlactose.frame.FrameFlags;
import com.traneptora.jxlactose.frame.modular.ModularChannel;
import com.traneptora.jxlactose.frame.modular.ModularStream;
import com.traneptora.jxlactose.frame.vardct.HFMetadata;
import com.traneptora.jxlactose.frame.vardct.LFCoefficients;
import com.traneptora.jxlactose.io.Bitreader;
import com.traneptora.jxlactose.io.Loggers;
import com.traneptora.jxlactose.util.Dimension;
import com.traneptora.jxlactose.util.ImageBuffer;

public class LFGroup
{

    public final LFCoefficients lfCoeff;
    public final HFMetadata hfMetadata;
    public final int lfGroupID;
    public final Frame frame;
    public final Dimension blockSize;
    public final ModularStream modularLFGroup;

    public LFGroup(Bitreader reader, Frame parent, int index, ModularChannel[] replaced,
        ImageBuffer[] lfBuffer)
        throws IOException
    {
        this.lfGroupID = index;
        this.frame = parent;
        Dimension pixelSize = this.frame.getLFGroupSize(this.lfGroupID);
        this.blockSize = new Dimension(pixelSize.height >> 3, pixelSize.width >> 3);
        if (parent.getFrameHeader().encoding == FrameFlags.VARDCT) {
            this.lfCoeff = new LFCoefficients(reader, this.lfGroupID, this.blockSize, parent, lfBuffer);
        } else {
            this.lfCoeff = null;
        }

        this.modularLFGroup = new ModularStream(reader, this.frame, 1 + this.frame.getNumLFGroups() +
            this.lfGroupID, replaced);
        try {
            this.modularLFGroup.decodeChannels(reader);
        } catch (IOException ioe) {
            this.frame.getLoggers().log(Loggers.LOG_VERBOSE, "Error in LF Group: %d", this.lfGroupID);
            throw ioe;
        }

        if (parent.getFrameHeader().encoding == FrameFlags.VARDCT) {
            this.hfMetadata = new HFMetadata(reader, this.lfGroupID, this.blockSize, parent);
        } else {
            this.hfMetadata = null;
        }
    }
}
