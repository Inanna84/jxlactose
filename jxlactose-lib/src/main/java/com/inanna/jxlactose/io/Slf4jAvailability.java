package com.inanna.jxlactose.io;

/**
 * Lazy classpath probe for SLF4J. Kept in a separate class so probing does not load
 * {@link Slf4jLoggers} (and thus {@code org.slf4j.*}) unless the API is present.
 */
final class Slf4jAvailability
{

    static final boolean AVAILABLE = probe();

    private Slf4jAvailability()
    {
    }

    private static boolean probe()
    {
        try {
            Class.forName("org.slf4j.LoggerFactory");
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
