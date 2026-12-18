package com.inanna.jxlactose.io;

import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link Loggers} backed by SLF4J. Level mapping:
 * {@link LogLevel#ERROR}→error, {@link LogLevel#BASE}/{@link LogLevel#INFO}→info,
 * {@link LogLevel#VERBOSE}→debug, {@link LogLevel#TRACE}→trace.
 * <p>
 * Filtering is done by the SLF4J binding ({@code is*Enabled}); {@link JXLOptions#verbosity}
 * is not consulted. Requires {@code slf4j-api} on the classpath (optional dependency of
 * {@code jxlactose-lib}).
 */
public final class Slf4jLoggers
    implements Loggers
{

    private static final String DEFAULT_NAME = "com.inanna.jxlactose";

    private final Logger logger;

    /**
     * Uses the logger named {@code com.inanna.jxlactose}.
     */
    public Slf4jLoggers()
    {
        this(LoggerFactory.getLogger(DEFAULT_NAME));
    }

    /**
     * @param name SLF4J logger name
     */
    public Slf4jLoggers(String name)
    {
        this(LoggerFactory.getLogger(name));
    }

    /**
     * @param logger SLF4J logger to write to
     */
    public Slf4jLoggers(Logger logger)
    {
        this.logger = logger;
    }

    @Override
    public void log(LogLevel level, String format, Object... args)
    {
        switch (level) {
            case ERROR:
                if (this.logger.isErrorEnabled()) {
                    this.logger.error(formatMessage(format, args));
                }
                break;

            case BASE:
            case INFO:
                if (this.logger.isInfoEnabled()) {
                    this.logger.info(formatMessage(format, args));
                }
                break;

            case VERBOSE:
                if (this.logger.isDebugEnabled()) {
                    this.logger.debug(formatMessage(format, args));
                }
                break;

            case TRACE:
                if (this.logger.isTraceEnabled()) {
                    this.logger.trace(formatMessage(format, args));
                }
                break;

            default:
                throw new IllegalArgumentException("Unknown log level: " + level);
        }
    }

    private static String formatMessage(String format, Object... args)
    {
        Object[] things = Stream.of(args).map(Loggers::deepToThing).toArray();
        return String.format(format, things);
    }
}
