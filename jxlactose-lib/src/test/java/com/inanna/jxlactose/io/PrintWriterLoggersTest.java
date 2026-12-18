package com.inanna.jxlactose.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;

import org.junit.jupiter.api.Test;

import com.inanna.jxlactose.JXLOptions;

class PrintWriterLoggersTest
{

    @Test
    void respectsVerbosityThreshold()
    {
        JXLOptions options = new JXLOptions();
        options.verbosity = LogLevel.INFO;
        StringWriter buf = new StringWriter();
        Loggers loggers = Loggers.toPrintWriter(options, new PrintWriter(buf));

        loggers.info("hello %s", "world");
        loggers.log(LogLevel.VERBOSE, "noisy");
        loggers.log(LogLevel.TRACE, "noisier");
        loggers.error("boom");

        String out = buf.toString();
        assertTrue(out.contains("hello world"));
        assertTrue(out.contains("boom"));
        assertFalse(out.contains("noisy"));
        assertFalse(out.contains("noisier"));
    }

    @Test
    void formatsArrays()
    {
        JXLOptions options = new JXLOptions();
        options.verbosity = LogLevel.TRACE;
        StringWriter buf = new StringWriter();
        Loggers loggers = Loggers.toPrintWriter(options, new PrintWriter(buf));

        loggers.log(LogLevel.TRACE, "map: %s", new int[] {1, 2, 3});

        assertTrue(buf.toString().contains("[1, 2, 3]"));
        assertEquals("[1, 2, 3]", Loggers.deepToString(new int[] {1, 2, 3}));
    }

    @Test
    void infoAndErrorShortcuts()
    {
        JXLOptions options = new JXLOptions();
        options.verbosity = LogLevel.BASE;
        StringWriter buf = new StringWriter();
        Loggers loggers = Loggers.toPrintWriter(options, new PrintWriter(buf));

        loggers.info("suppressed at BASE");
        loggers.error("always at BASE");

        String out = buf.toString();
        assertFalse(out.contains("suppressed"));
        assertTrue(out.contains("always at BASE"));
    }
}
