package com.inanna.jxlactose.entropy;

import java.io.IOException;

import com.inanna.jxlactose.io.Bitreader;

public abstract class SymbolDistribution
{
    protected HybridIntegerConfig config;
    protected int logBucketSize;
    protected int alphabetSize;
    protected int logAlphabetSize;

    public abstract int readSymbol(Bitreader reader, EntropyState state)
        throws IOException;
}
