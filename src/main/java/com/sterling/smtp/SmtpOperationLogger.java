package com.sterling.smtp;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

final class SmtpOperationLogger {

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path operationsLogFile;

    SmtpOperationLogger(Path operationsLogFile) {
        this.operationsLogFile = operationsLogFile;
    }

    void logReceive(
            String from,
            String to,
            String subject,
            int attachmentCount,
            String status,
            String clientIp,
            Path messageDir) {
        String line = String.format(
                "%s RECEIVE from=%s to=%s subject=%s attachments=%d status=%s client=%s dir=%s%n",
                TIMESTAMP.format(LocalDateTime.now()),
                sanitize(from),
                sanitize(to),
                sanitize(subject),
                attachmentCount,
                status,
                sanitize(clientIp),
                messageDir != null ? messageDir : "-");
        write(line);
    }

    void logRelay(String from, String to, String status, String detail) {
        String line = String.format(
                "%s RELAY from=%s to=%s status=%s detail=%s%n",
                TIMESTAMP.format(LocalDateTime.now()),
                sanitize(from),
                sanitize(to),
                status,
                sanitize(detail));
        write(line);
    }

    private void write(String line) {
        if (operationsLogFile == null) {
            System.out.print(line);
            return;
        }
        try {
            Files.createDirectories(operationsLogFile.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(
                    operationsLogFile,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND)) {
                writer.write(line);
            }
        } catch (IOException e) {
            System.err.println("Failed to write operations log: " + e.getMessage());
            System.out.print(line);
        }
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "-";
        }
        return value.replace('\n', ' ').replace('\r', ' ').trim();
    }
}
