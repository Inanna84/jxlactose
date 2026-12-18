package com.inanna.jxlactose.io;

/**
 * {@link Loggers} that discards all messages.
 */
final class NoOpLoggers
    implements Loggers
{

    static final NoOpLoggers INSTANCE = new NoOpLoggers();

    private NoOpLoggers()
    {
    }

    @Override
    public void log(LogLevel level, String format, Object... args)
    {
        // discard
    }
}
