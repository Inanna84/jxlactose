package com.inanna.jxlactose.io;

import java.io.PrintWriter;
import java.util.Arrays;

import com.inanna.jxlactose.JXLOptions;
import com.inanna.jxlactose.util.functional.FunctionalHelper;

/**
 * Decoder logging sink. Call sites use {@link #log(LogLevel, String, Object...)} or the
 * shortcuts {@link #info} / {@link #error}.
 * <p>
 * The default implementation is {@link PrintWriterLoggers} (typically stderr), gated by
 * {@link JXLOptions#verbosity}. {@link Slf4jLoggers} is available when SLF4J is on the
 * classpath. {@link #noop()} discards all messages (e.g. ImageIO).
 * <p>
 * Array arguments are stringified with {@link Arrays#toString} / {@link Arrays#deepToString}
 * so cluster maps and similar structures print usefully in format strings.
 */
public interface Loggers
{

    /**
     * Prints a formatted line at {@code level} if the implementation accepts that level.
     * Array arguments are expanded via {@link #deepToString}-equivalent conversion before
     * {@link String#format}.
     *
     * @param level message level
     * @param format {@link String#format} pattern
     * @param args format arguments (arrays are stringified first)
     */
    void log(LogLevel level, String format, Object... args);

    /**
     * Prints {@code arg} with {@code "%s"} if the implementation accepts {@code level}.
     *
     * @param level message level
     * @param arg single value or array to print
     */
    default void log(LogLevel level, Object arg)
    {
        this.log(level, "%s", arg);
    }

    /**
     * Logs at {@link LogLevel#INFO}.
     *
     * @param format {@link String#format} pattern
     * @param args format arguments
     */
    default void info(String format, Object... args)
    {
        this.log(LogLevel.INFO, format, args);
    }

    /**
     * Logs {@code arg} at {@link LogLevel#INFO}.
     *
     * @param arg single value or array to print
     */
    default void info(Object arg)
    {
        this.log(LogLevel.INFO, arg);
    }

    /**
     * Logs at {@link LogLevel#ERROR}.
     *
     * @param format {@link String#format} pattern
     * @param args format arguments
     */
    default void error(String format, Object... args)
    {
        this.log(LogLevel.ERROR, format, args);
    }

    /**
     * Logs {@code arg} at {@link LogLevel#ERROR}.
     *
     * @param arg single value or array to print
     */
    default void error(Object arg)
    {
        this.log(LogLevel.ERROR, arg);
    }

    /**
     * Stringifies {@code arg}, expanding arrays the same way {@link #log} does for format args.
     *
     * @param arg value or array to stringify; {@code null} becomes {@code "null"}
     * @return a printable representation
     */
    static String deepToString(Object arg)
    {
        return deepToThing(arg).toString();
    }

    /**
     * Default stderr-oriented logger gated by {@code options.verbosity}.
     *
     * @param options decoder options providing the verbosity threshold
     * @param err destination writer for log lines
     * @return a {@link PrintWriterLoggers}
     */
    static Loggers toPrintWriter(JXLOptions options, PrintWriter err)
    {
        return new PrintWriterLoggers(options, err);
    }

    /**
     * Logger that discards every message.
     *
     * @return a no-op {@link Loggers}
     */
    static Loggers noop()
    {
        return NoOpLoggers.INSTANCE;
    }

    /**
     * Converts {@code null} and arrays into printable objects for {@link String#format}.
     *
     * @param arg value or array
     * @return a format-friendly object
     */
    static Object deepToThing(Object arg)
    {
        if (arg == null) {
            return "null";
        }
        if (arg.getClass().isArray()) {
            Class<?> argClass = arg.getClass();
            Class<?> componentType = argClass.getComponentType();
            if (componentType.isArray()) {
                Object[] deep = (Object[])arg;
                return Arrays.deepToString(deep);
            } else {
                try {
                    return Arrays.class.getMethod("toString", componentType.isPrimitive() ? argClass : Object[].class)
                        .invoke(null, arg);
                } catch (Exception ex) {
                    FunctionalHelper.sneakyThrow(ex);
                }
            }
        }
        return arg;
    }
}
