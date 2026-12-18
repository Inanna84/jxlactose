package com.inanna.jxlactose.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.slf4j.helpers.MarkerIgnoringBase;

import com.inanna.jxlactose.JXLOptions;

class Slf4jLoggersTest
{

    @Test
    void mapsLevelsToSlf4j()
    {
        RecordingLogger recording = new RecordingLogger();
        recording.traceEnabled = false;
        recording.debugEnabled = true;
        recording.infoEnabled = true;
        recording.errorEnabled = true;

        JXLOptions options = new JXLOptions();
        options.verbosity = LogLevel.TRACE;
        Loggers loggers = new Slf4jLoggers(options, recording);
        loggers.error("err %d", 1);
        loggers.info("inf %d", 2);
        loggers.log(LogLevel.VERBOSE, "verb %d", 3);
        loggers.log(LogLevel.TRACE, "trace %d", 4);

        assertEquals(Collections.singletonList("err 1"), recording.errors);
        assertEquals(Collections.singletonList("inf 2"), recording.infos);
        assertEquals(Collections.singletonList("verb 3"), recording.debugs);
        assertTrue(recording.traces.isEmpty());
    }

    @Test
    void respectsVerbosityThreshold()
    {
        RecordingLogger recording = new RecordingLogger();
        recording.traceEnabled = true;
        recording.debugEnabled = true;
        recording.infoEnabled = true;
        recording.errorEnabled = true;

        JXLOptions options = new JXLOptions();
        options.verbosity = LogLevel.INFO;
        Loggers loggers = new Slf4jLoggers(options, recording);

        loggers.info("hello %s", "world");
        loggers.log(LogLevel.VERBOSE, "noisy");
        loggers.log(LogLevel.TRACE, "noisier");
        loggers.error("boom");

        assertEquals(Collections.singletonList("hello world"), recording.infos);
        assertEquals(Collections.singletonList("boom"), recording.errors);
        assertTrue(recording.debugs.isEmpty());
        assertTrue(recording.traces.isEmpty());
    }

    @SuppressWarnings("serial")
    private static final class RecordingLogger
        extends MarkerIgnoringBase
    {
        boolean errorEnabled;
        boolean infoEnabled;
        boolean debugEnabled;
        boolean traceEnabled;
        final List<String> errors = new ArrayList<>();
        final List<String> infos = new ArrayList<>();
        final List<String> debugs = new ArrayList<>();
        final List<String> traces = new ArrayList<>();

        RecordingLogger()
        {
            this.name = "test";
        }

        @Override
        public boolean isErrorEnabled()
        {
            return this.errorEnabled;
        }

        @Override
        public void error(String msg)
        {
            this.errors.add(msg);
        }

        @Override
        public void error(String format, Object arg)
        {
            this.errors.add(String.valueOf(arg));
        }

        @Override
        public void error(String format, Object arg1, Object arg2)
        {
            this.errors.add(arg1 + " " + arg2);
        }

        @Override
        public void error(String format, Object... arguments)
        {
            this.errors.add(java.util.Arrays.toString(arguments));
        }

        @Override
        public void error(String msg, Throwable t)
        {
            this.errors.add(msg);
        }

        @Override
        public boolean isWarnEnabled()
        {
            return false;
        }

        @Override
        public void warn(String msg)
        {
        }

        @Override
        public void warn(String format, Object arg)
        {
        }

        @Override
        public void warn(String format, Object arg1, Object arg2)
        {
        }

        @Override
        public void warn(String format, Object... arguments)
        {
        }

        @Override
        public void warn(String msg, Throwable t)
        {
        }

        @Override
        public boolean isInfoEnabled()
        {
            return this.infoEnabled;
        }

        @Override
        public void info(String msg)
        {
            this.infos.add(msg);
        }

        @Override
        public void info(String format, Object arg)
        {
            this.infos.add(String.valueOf(arg));
        }

        @Override
        public void info(String format, Object arg1, Object arg2)
        {
            this.infos.add(arg1 + " " + arg2);
        }

        @Override
        public void info(String format, Object... arguments)
        {
            this.infos.add(java.util.Arrays.toString(arguments));
        }

        @Override
        public void info(String msg, Throwable t)
        {
            this.infos.add(msg);
        }

        @Override
        public boolean isDebugEnabled()
        {
            return this.debugEnabled;
        }

        @Override
        public void debug(String msg)
        {
            this.debugs.add(msg);
        }

        @Override
        public void debug(String format, Object arg)
        {
            this.debugs.add(String.valueOf(arg));
        }

        @Override
        public void debug(String format, Object arg1, Object arg2)
        {
            this.debugs.add(arg1 + " " + arg2);
        }

        @Override
        public void debug(String format, Object... arguments)
        {
            this.debugs.add(java.util.Arrays.toString(arguments));
        }

        @Override
        public void debug(String msg, Throwable t)
        {
            this.debugs.add(msg);
        }

        @Override
        public boolean isTraceEnabled()
        {
            return this.traceEnabled;
        }

        @Override
        public void trace(String msg)
        {
            this.traces.add(msg);
        }

        @Override
        public void trace(String format, Object arg)
        {
            this.traces.add(String.valueOf(arg));
        }

        @Override
        public void trace(String format, Object arg1, Object arg2)
        {
            this.traces.add(arg1 + " " + arg2);
        }

        @Override
        public void trace(String format, Object... arguments)
        {
            this.traces.add(java.util.Arrays.toString(arguments));
        }

        @Override
        public void trace(String msg, Throwable t)
        {
            this.traces.add(msg);
        }
    }
}
