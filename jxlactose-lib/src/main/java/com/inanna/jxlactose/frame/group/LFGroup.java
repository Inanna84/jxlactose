package com.inanna.jxlactose.frame.group;

import java.io.IOException;

import com.inanna.jxlactose.frame.Frame;
import com.inanna.jxlactose.frame.FrameFlags;
import com.inanna.jxlactose.frame.modular.ModularChannel;
import com.inanna.jxlactose.frame.modular.ModularStream;
import com.inanna.jxlactose.frame.vardct.HFMetadata;
import com.inanna.jxlactose.frame.vardct.LFCoefficients;
import com.inanna.jxlactose.io.Bitreader;
import com.inanna.jxlactose.io.LogLevel;
import com.inanna.jxlactose.io.Loggers;
import com.inanna.jxlactose.util.Dimension;
import com.inanna.jxlactose.util.ImageBuffer;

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
            this.frame.getLoggers().log(LogLevel.VERBOSE, "Error in LF Group: %d", this.lfGroupID);
            throw ioe;
        }

        if (parent.getFrameHeader().encoding == FrameFlags.VARDCT) {
            this.hfMetadata = new HFMetadata(reader, this.lfGroupID, this.blockSize, parent);
        } else {
            this.hfMetadata = null;
        }
    }
}
