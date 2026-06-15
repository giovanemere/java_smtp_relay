package com.sterling.smtp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

final class SmtpLogging {

    private SmtpLogging() {
    }

    static void configure(SmtpSettings settings) throws Exception {
        Logger root = Logger.getLogger("");
        root.setLevel(toLevel(settings.logLevel()));

        for (java.util.logging.Handler handler : root.getHandlers()) {
            root.removeHandler(handler);
        }

        ConsoleHandler console = new ConsoleHandler();
        console.setLevel(toLevel(settings.logLevel()));
        console.setFormatter(new SimpleFormatter());
        root.addHandler(console);

        Path operationsLog = settings.operationsLogFile();
        if (operationsLog != null) {
            Files.createDirectories(operationsLog.getParent());
            FileHandler fileHandler = new FileHandler(operationsLog.toString(), true);
            fileHandler.setLevel(Level.ALL);
            fileHandler.setFormatter(new SimpleFormatter());
            root.addHandler(fileHandler);
        }
    }

    private static Level toLevel(String value) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "trace":
            case "debug":
                return Level.FINE;
            case "warn":
                return Level.WARNING;
            case "error":
                return Level.SEVERE;
            case "off":
                return Level.OFF;
            default:
                return Level.INFO;
        }
    }
}
