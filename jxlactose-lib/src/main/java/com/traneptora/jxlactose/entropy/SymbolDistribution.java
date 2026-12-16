package com.traneptora.jxlactose.entropy;

import java.io.IOException;

import com.traneptora.jxlactose.io.Bitreader;

public abstract class SymbolDistribution
{
    protected HybridIntegerConfig config;
    protected int logBucketSize;
    protected int alphabetSize;
    protected int logAlphabetSize;

    public abstract int readSymbol(Bitreader reader, EntropyState state)
        throws IOException;
}
