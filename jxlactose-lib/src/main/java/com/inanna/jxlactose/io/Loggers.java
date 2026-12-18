package com.inanna.jxlactose.io;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.stream.Stream;

import com.inanna.jxlactose.JXLOptions;
import com.inanna.jxlactose.util.functional.FunctionalHelper;

/**
 * Lightweight decoder logger gated by {@link JXLOptions#verbosity}.
 * <p>
 * Messages go to a {@link PrintWriter} (typically stderr). A line is emitted only when its
 * {@code logLevel} is less than or equal to the configured verbosity. Higher level constants
 * mean more detail ({@link #LOG_TRACE} is the noisiest). There is no external logging
 * framework dependency.
 * <p>
 * Array arguments are stringified with {@link Arrays#toString} / {@link Arrays#deepToString}
 * so cluster maps and similar structures print usefully in format strings.
 */
public class Loggers
{

    /** Default verbosity; only messages at this level or below are shown unless raised. */
    public static final int LOG_BASE = 0;
    /** Informational decoder progress. */
    public static final int LOG_INFO = 8;
    /** Extra detail beyond {@link #LOG_INFO}. */
    public static final int LOG_VERBOSE = 16;
    /** Per-symbol / structure tracing used inside entropy and frame decode. */
    public static final int LOG_TRACE = 24;

    /** Options whose {@link JXLOptions#verbosity} gates {@link #log} output. */
    public final JXLOptions options;
    /** Destination for log lines (flushed after each message). */
    public final PrintWriter err;

    /**
     * @param options decoder options providing the verbosity threshold
     * @param err destination writer for log lines
     */
    public Loggers(JXLOptions options, PrintWriter err)
    {
        this.options = options;
        this.err = err;
    }

    private static Object deepToThing(Object arg)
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

    /**
     * Stringifies {@code arg}, expanding arrays the same way {@link #log} does for format args.
     *
     * @param arg value or array to stringify; {@code null} becomes {@code "null"}
     * @return a printable representation
     */
    public static String deepToString(Object arg)
    {
        return deepToThing(arg).toString();
    }

    /**
     * Prints a formatted line if {@code logLevel} is within {@link JXLOptions#verbosity}.
     * Array arguments are expanded via {@link #deepToString}-equivalent conversion before
     * {@link String#format}.
     *
     * @param logLevel message severity; higher values need higher verbosity to appear
     * @param format {@link String#format} pattern
     * @param args format arguments (arrays are stringified first)
     */
    public void log(int logLevel, String format, Object... args)
    {
        if (logLevel > this.options.verbosity) {
            return;
        }
        Object[] things = Stream.of(args).map(Loggers::deepToThing).toArray();
        this.err.println(String.format(format, things));
        this.err.flush();
    }

    /**
     * Prints {@code arg} with {@code "%s"} if {@code logLevel} is within verbosity.
     *
     * @param logLevel message severity; higher values need higher verbosity to appear
     * @param arg single value or array to print
     */
    public void log(int logLevel, Object arg)
    {
        this.log(logLevel, "%s", arg);
    }
}
