package com.evently.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Configures application logging to logs/evently.log. */
public final class LogConfig {
    private LogConfig() {
    }

    public static void configure() throws IOException {
        Path logDirectory = Path.of("logs");
        Files.createDirectories(logDirectory);

        Logger rootLogger = Logger.getLogger("");
        for (var handler : rootLogger.getHandlers()) {
            if (handler instanceof FileHandler) {
                rootLogger.removeHandler(handler);
                handler.close();
            }
        }

        FileHandler fileHandler = new FileHandler(logDirectory.resolve("evently.log").toString(), true);
        fileHandler.setFormatter(new SimpleFormatter());
        fileHandler.setLevel(Level.ALL);
        rootLogger.addHandler(fileHandler);
        rootLogger.setLevel(Level.INFO);
    }
}
