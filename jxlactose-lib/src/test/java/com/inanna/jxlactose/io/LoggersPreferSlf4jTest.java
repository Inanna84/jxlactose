package com.inanna.jxlactose.io;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LoggersPreferSlf4jTest
{

    @Test
    void detectsSlf4jOnTestClasspath()
    {
        assertTrue(Loggers.slf4jAvailable());
        assertInstanceOf(Slf4jLoggers.class, Loggers.preferSlf4j(Loggers.noop()));
    }
}
