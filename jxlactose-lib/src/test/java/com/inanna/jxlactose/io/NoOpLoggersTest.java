package com.inanna.jxlactose.io;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

class NoOpLoggersTest
{

    @Test
    void discardsAllLevels()
    {
        Loggers loggers = Loggers.noop();
        assertDoesNotThrow(() -> {
            loggers.error("e");
            loggers.info("i");
            loggers.log(LogLevel.VERBOSE, "v");
            loggers.log(LogLevel.TRACE, "t");
        });
    }
}
