package com.inanna.jxlactose.io;

/**
 * Decoder log levels. Higher {@link #threshold()} values are more detailed; a
 * {@link PrintWriterLoggers} emits a message when {@code level.threshold() <= verbosity.threshold()}.
 */
public enum LogLevel
{

    /** Failures or anomalous conditions; always passes the default {@link #BASE} verbosity filter. */
    ERROR(-1),
    /** Default verbosity threshold. */
    BASE(0),
    /** Informational decoder progress. */
    INFO(8),
    /** Extra detail beyond {@link #INFO}. */
    VERBOSE(16),
    /** Per-symbol / structure tracing used inside entropy and frame decode. */
    TRACE(24);

    private final int threshold;

    LogLevel(int threshold)
    {
        this.threshold = threshold;
    }

    /**
     * Numeric threshold used for verbosity comparisons (same values as the former {@code LOG_*} ints).
     *
     * @return comparison threshold
     */
    public int threshold()
    {
        return this.threshold;
    }
}
