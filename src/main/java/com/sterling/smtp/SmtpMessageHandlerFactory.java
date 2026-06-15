package com.sterling.smtp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.subethamail.smtp.MessageContext;
import org.subethamail.smtp.MessageHandler;
import org.subethamail.smtp.MessageHandlerFactory;
import org.subethamail.smtp.RejectException;
import org.subethamail.smtp.server.SMTPServer;

final class SmtpMessageHandlerFactory implements MessageHandlerFactory {

    private final SmtpSettings settings;
    private final MimeExtractor extractor;
    private final RelayForwarder relayForwarder;
    private final SmtpOperationLogger operationLogger;

    SmtpMessageHandlerFactory(
            SmtpSettings settings,
            MimeExtractor extractor,
            RelayForwarder relayForwarder,
            SmtpOperationLogger operationLogger) {
        this.settings = settings;
        this.extractor = extractor;
        this.relayForwarder = relayForwarder;
        this.operationLogger = operationLogger;
    }

    @Override
    public MessageHandler create(MessageContext context) {
        String clientIp = resolveClientIp(context.getRemoteAddress());

        if (!settings.isClientAllowed(clientIp)) {
            throw new RejectException(554, "Client not allowed: " + clientIp);
        }

        return new InboundMessageHandler(
                clientIp,
                extractor,
                relayForwarder,
                operationLogger);
    }

    private static final class InboundMessageHandler implements MessageHandler {

        private final String clientIp;
        private final MimeExtractor extractor;
        private final RelayForwarder relayForwarder;
        private final SmtpOperationLogger operationLogger;

        private String from;
        private final ByteArrayOutputStream rawMessage = new ByteArrayOutputStream();

        InboundMessageHandler(
                String clientIp,
                MimeExtractor extractor,
                RelayForwarder relayForwarder,
                SmtpOperationLogger operationLogger) {
            this.clientIp = clientIp;
            this.extractor = extractor;
            this.relayForwarder = relayForwarder;
            this.operationLogger = operationLogger;
        }

        @Override
        public void from(String from) throws RejectException {
            this.from = from;
        }

        @Override
        public void recipient(String recipient) throws RejectException {
            // accept all recipients in capture mode
        }

        @Override
        public void data(InputStream data) throws RejectException {
            try {
                data.transferTo(rawMessage);
            } catch (IOException e) {
                throw new RejectException(451, "Temporary failure reading message data");
            }
        }

        @Override
        public void done() {
            byte[] bytes = rawMessage.toByteArray();
            try {
                MimeExtractor.ExtractionResult result = extractor.extract(bytes, from, clientIp);
                if (relayForwarder != null) {
                    relayForwarder.forward(result.message(), result.from(), result.to());
                }
                operationLogger.logReceive(
                        result.from(),
                        result.to(),
                        result.subject(),
                        result.attachmentCount(),
                        "OK",
                        clientIp,
                        result.messageDir());
            } catch (Exception e) {
                saveFallback(bytes, e.getMessage());
                operationLogger.logReceive(
                        from,
                        "-",
                        "-",
                        0,
                        "FAIL",
                        clientIp,
                        null);
                System.err.println("Message processing failed (raw saved): " + e.getMessage());
            }
        }

        private void saveFallback(byte[] bytes, String error) {
            try {
                Path fallbackDir = MimeExtractor.resolveFallbackDir(
                        extractor.settings(),
                        UUID.randomUUID().toString());
                Files.write(fallbackDir.resolve("message.eml"), bytes);
                Files.writeString(
                        fallbackDir.resolve("error.txt"),
                        error != null ? error : "unknown",
                        StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                System.err.println("Could not save fallback message");
            }
        }
    }

    private static String resolveClientIp(SocketAddress remoteAddress) {
        if (remoteAddress instanceof InetSocketAddress) {
            InetSocketAddress inet = (InetSocketAddress) remoteAddress;
            if (inet.getAddress() != null) {
                return inet.getAddress().getHostAddress();
            }
        }
        return remoteAddress != null ? remoteAddress.toString() : "unknown";
    }

    static SMTPServer createServer(
            SmtpSettings settings,
            MimeExtractor extractor,
            RelayForwarder relayForwarder,
            SmtpOperationLogger operationLogger) {
        SMTPServer server = new SMTPServer(
                new SmtpMessageHandlerFactory(settings, extractor, relayForwarder, operationLogger));
        server.setHostName(settings.listenHost());
        server.setPort(settings.listenPort());
        server.setMaxConnections(50);
        return server;
    }
}
