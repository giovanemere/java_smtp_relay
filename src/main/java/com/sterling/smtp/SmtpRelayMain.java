package com.sterling.smtp;

import org.subethamail.smtp.server.SMTPServer;

public final class SmtpRelayMain {

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && ("--help".equals(args[0]) || "-h".equals(args[0]))) {
            SmtpSettings.printHelp();
            return;
        }

        SmtpSettings settings = SmtpSettings.load(args);
        SmtpLogging.configure(settings);

        MimeExtractor extractor = new MimeExtractor(settings);
        SmtpOperationLogger operationLogger = new SmtpOperationLogger(settings.operationsLogFile());
        RelayForwarder relayForwarder = new RelayForwarder(settings, operationLogger);

        SMTPServer server = SmtpMessageHandlerFactory.createServer(
                settings,
                extractor,
                relayForwarder,
                operationLogger);

        server.start();
        printStartupSummary(settings);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            System.out.println("SMTP relay stopped.");
        }));

        Thread.currentThread().join();
    }

    private static void printStartupSummary(SmtpSettings settings) {
        System.out.println("SMTP relay started (self-contained JAR):");
        System.out.printf("  Listen: %s:%d%n", settings.listenHost(), settings.listenPort());
        System.out.printf("  Data dir: %s%n", settings.dataDir());
        System.out.printf("  Store .eml: %s%n", settings.storeEml());
        System.out.printf("  Store attachments: %s%n", settings.storeAttachments());
        System.out.printf("  Store inline: %s%n", settings.storeInline());
        System.out.printf("  Store body: %s%n", settings.storeBody());
        System.out.printf("  Path pattern: %s%n", settings.pathPattern());
        System.out.printf("  Default charset: %s (ASCII + tildes/UTF-8)%n", settings.defaultCharset());
        System.out.printf("  Filename normalize: %s%n", settings.filenameNormalize());
        if (settings.relayEnabled()) {
            System.out.printf("  Relay: %s:%d (starttls=%s)%n",
                    settings.relayHost(),
                    settings.relayPort(),
                    settings.relayStartTls());
        } else {
            System.out.println("  Relay: disabled (capture-only mode)");
        }
        if (!settings.allowedClients().isEmpty()) {
            System.out.printf("  Allowed clients: %s%n", settings.allowedClients());
        }
        if (settings.operationsLogFile() != null) {
            System.out.printf("  Operations log: %s%n", settings.operationsLogFile());
        }
        if (settings.loadedFrom() != null) {
            System.out.printf("  Config file: %s%n", settings.loadedFrom());
        }
        System.out.println();
        System.out.println("Abrir message.eml en Outlook para revisar el correo completo.");
        System.out.println("Press Ctrl+C to stop.");
    }
}
