package com.inanna.jxlactose.io;

import java.io.PrintWriter;
import java.util.stream.Stream;

import com.inanna.jxlactose.JXLOptions;

/**
 * {@link Loggers} implementation that writes to a {@link PrintWriter} when
 * {@code level.threshold() <= options.verbosity.threshold()}.
 */
public final class PrintWriterLoggers
    implements Loggers
{

    private final JXLOptions options;
    private final PrintWriter err;

    /**
     * @param options decoder options providing the verbosity threshold
     * @param err destination writer for log lines
     */
    public PrintWriterLoggers(JXLOptions options, PrintWriter err)
    {
        this.options = options;
        this.err = err;
    }

    @Override
    public void log(LogLevel level, String format, Object... args)
    {
        if (level.threshold() > this.options.verbosity.threshold()) {
            return;
        }
        Object[] things = Stream.of(args).map(Loggers::deepToThing).toArray();
        this.err.println(String.format(format, things));
        this.err.flush();
    }
}
