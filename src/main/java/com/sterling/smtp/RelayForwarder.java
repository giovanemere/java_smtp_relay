package com.sterling.smtp;

import java.util.Properties;
import javax.mail.Message;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.MimeMessage;

final class RelayForwarder {

    private final SmtpSettings settings;
    private final SmtpOperationLogger operationLogger;

    RelayForwarder(SmtpSettings settings, SmtpOperationLogger operationLogger) {
        this.settings = settings;
        this.operationLogger = operationLogger;
    }

    void forward(MimeMessage message, String from, String to) {
        if (!settings.relayEnabled()) {
            return;
        }

        try {
            Properties props = new Properties();
            props.put("mail.smtp.host", settings.relayHost());
            props.put("mail.smtp.port", String.valueOf(settings.relayPort()));
            props.put("mail.smtp.auth", settings.relayUser() != null ? "true" : "false");
            if (settings.relayStartTls()) {
                props.put("mail.smtp.starttls.enable", "true");
            }

            Session session = Session.getInstance(props);
            Transport transport = session.getTransport("smtp");
            try {
                if (settings.relayUser() != null) {
                    transport.connect(
                            settings.relayHost(),
                            settings.relayPort(),
                            settings.relayUser(),
                            settings.relayPassword());
                } else {
                    transport.connect();
                }
                transport.sendMessage(message, message.getAllRecipients());
                operationLogger.logRelay(from, to, "OK", settings.relayHost() + ":" + settings.relayPort());
            } finally {
                transport.close();
            }
        } catch (Exception e) {
            operationLogger.logRelay(from, to, "FAIL", e.getMessage());
            throw new RuntimeException("Relay failed: " + e.getMessage(), e);
        }
    }
}
