package com.sterling.smtp;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.mail.BodyPart;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.mail.internet.MimeUtility;

public final class MimeExtractor {

    private static final Pattern UNSAFE_FILENAME = Pattern.compile("[\\\\/:*?\"<>|\\x00-\\x1f]");
    private static final DateTimeFormatter DATE_DIR = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final SmtpSettings settings;

    public MimeExtractor(SmtpSettings settings) {
        this.settings = settings;
    }

    SmtpSettings settings() {
        return settings;
    }

    public ExtractionResult extract(byte[] rawMessage, String from, String clientIp) throws Exception {
        Session session = Session.getInstance(new Properties());
        MimeMessage message = new MimeMessage(session, new ByteArrayInputStream(rawMessage));

        String messageId = resolveMessageId(message);
        String subject = decodeHeader(message.getSubject());
        String to = formatAddresses(message.getRecipients(Message.RecipientType.TO));
        String cc = formatAddresses(message.getRecipients(Message.RecipientType.CC));
        String fromHeader = formatAddresses(message.getFrom());
        String effectiveFrom = fromHeader != null ? fromHeader : from;

        Path messageDir = resolveMessageDir(messageId, effectiveFrom);
        Files.createDirectories(messageDir);

        if (settings.storeEml()) {
            Files.write(messageDir.resolve("message.eml"), rawMessage);
        }

        List<String> attachmentNames = new ArrayList<>();
        List<String> inlineNames = new ArrayList<>();
        String textBody = null;
        String htmlBody = null;

        if (settings.storeAttachments() || settings.storeInline() || settings.storeBody()) {
            Path attachmentsDir = messageDir.resolve("attachments");
            Path inlineDir = messageDir.resolve("inline");
            if (settings.storeAttachments()) {
                Files.createDirectories(attachmentsDir);
            }
            if (settings.storeInline()) {
                Files.createDirectories(inlineDir);
            }

            PartContentCollector collector = new PartContentCollector(
                    attachmentsDir,
                    inlineDir,
                    attachmentNames,
                    inlineNames);
            collectParts(message, collector);

            if (settings.storeBody()) {
                textBody = collector.textBody;
                htmlBody = collector.htmlBody;
                if (textBody != null) {
                    Files.writeString(messageDir.resolve("body.txt"), textBody, StandardCharsets.UTF_8);
                }
                if (htmlBody != null) {
                    Files.writeString(messageDir.resolve("body.html"), htmlBody, StandardCharsets.UTF_8);
                }
            }
        }

        writeMetadata(
                messageDir,
                messageId,
                effectiveFrom,
                to,
                cc,
                subject,
                attachmentNames,
                inlineNames,
                textBody != null,
                htmlBody != null,
                clientIp);

        return new ExtractionResult(
                messageDir,
                messageId,
                effectiveFrom,
                to,
                subject,
                attachmentNames.size() + inlineNames.size(),
                message);
    }

    private void collectParts(Part part, PartContentCollector collector) throws Exception {
        if (part.isMimeType("multipart/*")) {
            MimeMultipart multipart = (MimeMultipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                collectParts(multipart.getBodyPart(i), collector);
            }
            return;
        }

        if (part.isMimeType("message/rfc822")) {
            Object nested = part.getContent();
            if (nested instanceof MimeMessage) {
                collectParts((MimeMessage) nested, collector);
            }
            return;
        }

        String disposition = part.getDisposition();
        String contentId = extractContentId(part);
        String filename = decodeHeader(part.getFileName());
        String contentType = part.getContentType();
        boolean isTextPlain = part.isMimeType("text/plain");
        boolean isTextHtml = part.isMimeType("text/html");
        boolean isInline = Part.INLINE.equalsIgnoreCase(disposition) || contentId != null;
        boolean isAttachment = Part.ATTACHMENT.equalsIgnoreCase(disposition)
                || (filename != null && !filename.isBlank() && !isTextPlain && !isTextHtml);

        if (settings.storeBody() && isTextPlain && collector.textBody == null) {
            collector.textBody = readTextPart(part);
            return;
        }
        if (settings.storeBody() && isTextHtml && collector.htmlBody == null) {
            collector.htmlBody = readTextPart(part);
            if (!settings.storeInline() || !isInline) {
                return;
            }
        }

        if (isInline && settings.storeInline()) {
            String name = resolvePartFilename(part, filename, contentId, "inline");
            savePart(part, collector.inlineDir, name, collector.inlineNames);
            return;
        }

        if (isAttachment && settings.storeAttachments()) {
            String name = resolvePartFilename(part, filename, contentId, "attachment");
            savePart(part, collector.attachmentsDir, name, collector.attachmentNames);
        }
    }

    private void savePart(Part part, Path dir, String filename, List<String> names) throws Exception {
        Object content = part.getContent();
        if (content instanceof InputStream) {
            saveAttachment(dir, filename, (InputStream) content, names);
        } else if (content instanceof String) {
            saveTextAttachment(dir, filename, (String) content, part, names);
        } else if (content instanceof byte[]) {
            saveBytesAttachment(dir, filename, (byte[]) content, names);
        }
    }

    private static String readTextPart(Part part) throws Exception {
        Object content = part.getContent();
        if (content instanceof String) {
            return (String) content;
        }
        if (content instanceof InputStream) {
            Charset charset = resolveCharset(part.getContentType(), SmtpConfig.DEFAULT_CHARSET);
            try (InputStream in = (InputStream) content) {
                return new String(in.readAllBytes(), charset);
            }
        }
        return null;
    }

    private static String extractContentId(Part part) throws MessagingException {
        String[] ids = part.getHeader("Content-ID");
        if (ids == null || ids.length == 0 || ids[0].isBlank()) {
            return null;
        }
        return ids[0].replaceAll("[<>]", "").trim();
    }

    private static String resolvePartFilename(
            Part part,
            String filename,
            String contentId,
            String fallbackPrefix) throws MessagingException {
        if (filename != null && !filename.isBlank()) {
            return filename;
        }
        if (contentId != null && !contentId.isBlank()) {
            return contentId + guessExtension(part.getContentType());
        }
        return fallbackPrefix + guessExtension(part.getContentType());
    }

    private void saveAttachment(
            Path dir,
            String filename,
            InputStream input,
            List<String> names) throws IOException {
        String safeName = sanitizeFilename(filename);
        Path target = uniquePath(dir, safeName);
        try (InputStream in = input; OutputStream out = Files.newOutputStream(target)) {
            in.transferTo(out);
        }
        names.add(target.getFileName().toString());
    }

    private void saveTextAttachment(
            Path dir,
            String filename,
            String text,
            Part part,
            List<String> names) throws IOException, MessagingException {
        Charset charset = resolveCharset(part.getContentType(), settings.defaultCharset());
        saveBytesAttachment(dir, filename, text.getBytes(charset), names);
    }

    private void saveBytesAttachment(
            Path dir,
            String filename,
            byte[] bytes,
            List<String> names) throws IOException {
        String safeName = sanitizeFilename(filename);
        Path target = uniquePath(dir, safeName);
        Files.write(target, bytes);
        names.add(target.getFileName().toString());
    }

    private void writeMetadata(
            Path messageDir,
            String messageId,
            String from,
            String to,
            String cc,
            String subject,
            List<String> attachmentNames,
            List<String> inlineNames,
            boolean hasTextBody,
            boolean hasHtmlBody,
            String clientIp) throws IOException {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        appendJsonField(json, "messageId", messageId, true);
        appendJsonField(json, "from", from, true);
        appendJsonField(json, "to", to, true);
        appendJsonField(json, "cc", cc, true);
        appendJsonField(json, "subject", subject, true);
        appendJsonField(json, "clientIp", clientIp, true);
        appendJsonField(json, "charset", settings.defaultCharset(), true);
        appendJsonField(json, "hasTextBody", String.valueOf(hasTextBody), true);
        appendJsonField(json, "hasHtmlBody", String.valueOf(hasHtmlBody), true);
        appendJsonArray(json, "attachments", attachmentNames, true);
        appendJsonArray(json, "inline", inlineNames, false);
        json.append("}\n");
        Files.writeString(messageDir.resolve("metadata.json"), json.toString(), StandardCharsets.UTF_8);
    }

    private static void appendJsonArray(
            StringBuilder json,
            String key,
            List<String> values,
            boolean commaAfter) {
        json.append("  \"").append(key).append("\": [");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('\n').append("    ").append(quoteJson(values.get(i)));
        }
        if (!values.isEmpty()) {
            json.append('\n');
        }
        json.append("  ]");
        if (commaAfter) {
            json.append(',');
        }
        json.append('\n');
    }

    private static void appendJsonField(StringBuilder json, String key, String value, boolean comma) {
        json.append("  \"").append(key).append("\": ").append(quoteJson(value));
        if (comma) {
            json.append(',');
        }
        json.append('\n');
    }

    private static String quoteJson(String value) {
        if (value == null) {
            return "null";
        }
        String escaped = value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
        return "\"" + escaped + "\"";
    }

    private Path resolveMessageDir(String messageId, String from) {
        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("date", LocalDate.now().format(DATE_DIR));
        tokens.put("messageId", sanitizeDirToken(messageId));
        tokens.put("from", sanitizeDirToken(extractEmailLocalPart(from)));

        String pattern = settings.pathPattern();
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            pattern = pattern.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return settings.dataDir().resolve(pattern).normalize();
    }

    static Path resolveFallbackDir(SmtpSettings settings, String messageId) throws IOException {
        Path dir = settings.dataDir()
                .resolve("failed")
                .resolve(LocalDate.now().format(DATE_DIR))
                .resolve(sanitizeDirToken(messageId));
        Files.createDirectories(dir);
        return dir;
    }

    private static String resolveMessageId(MimeMessage message) throws MessagingException {
        String[] ids = message.getHeader("Message-ID");
        if (ids != null && ids.length > 0 && !ids[0].isBlank()) {
            return sanitizeDirToken(ids[0]);
        }
        return UUID.randomUUID().toString();
    }

    static String decodeHeader(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        try {
            return MimeUtility.decodeText(value);
        } catch (Exception e) {
            return value;
        }
    }

    private static String formatAddresses(javax.mail.Address[] addresses) {
        if (addresses == null || addresses.length == 0) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (javax.mail.Address address : addresses) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            if (address instanceof InternetAddress) {
                InternetAddress internetAddress = (InternetAddress) address;
                String personal = decodeHeader(internetAddress.getPersonal());
                if (personal != null && !personal.isBlank()) {
                    builder.append(personal).append(" <").append(internetAddress.getAddress()).append('>');
                } else {
                    builder.append(internetAddress.getAddress());
                }
            } else {
                builder.append(address.toString());
            }
        }
        return builder.toString();
    }

    static Charset resolveCharset(String contentType, String defaultCharset) {
        if (contentType != null) {
            String lower = contentType.toLowerCase(Locale.ROOT);
            int idx = lower.indexOf("charset=");
            if (idx >= 0) {
                String charsetName = contentType.substring(idx + 8).trim();
                int end = charsetName.indexOf(';');
                if (end >= 0) {
                    charsetName = charsetName.substring(0, end);
                }
                charsetName = charsetName.replace("\"", "").trim();
                try {
                    return Charset.forName(charsetName);
                } catch (Exception ignored) {
                    // fall through
                }
            }
        }
        try {
            return Charset.forName(defaultCharset);
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    private String sanitizeFilename(String filename) {
        String decoded = decodeHeader(filename);
        if (decoded == null || decoded.isBlank()) {
            decoded = "attachment.bin";
        }
        if (settings.filenameNormalize()) {
            decoded = UNSAFE_FILENAME.matcher(decoded).replaceAll("_");
        }
        return decoded.trim();
    }

    private static String sanitizeDirToken(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        String cleaned = value.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (cleaned.length() > 120) {
            cleaned = cleaned.substring(0, 120);
        }
        return cleaned.isEmpty() ? "unknown" : cleaned;
    }

    private static String extractEmailLocalPart(String from) {
        if (from == null) {
            return "unknown";
        }
        int lt = from.indexOf('<');
        int gt = from.indexOf('>');
        if (lt >= 0 && gt > lt) {
            String email = from.substring(lt + 1, gt);
            int at = email.indexOf('@');
            return at > 0 ? email.substring(0, at) : email;
        }
        int at = from.indexOf('@');
        return at > 0 ? from.substring(0, at) : from;
    }

    private static String guessExtension(String contentType) {
        if (contentType == null) {
            return ".bin";
        }
        String lower = contentType.toLowerCase(Locale.ROOT);
        if (lower.contains("text/plain")) {
            return ".txt";
        }
        if (lower.contains("text/html")) {
            return ".html";
        }
        if (lower.contains("image/png")) {
            return ".png";
        }
        if (lower.contains("image/jpeg") || lower.contains("image/jpg")) {
            return ".jpg";
        }
        if (lower.contains("image/gif")) {
            return ".gif";
        }
        if (lower.contains("application/pdf")) {
            return ".pdf";
        }
        if (lower.contains("application/json")) {
            return ".json";
        }
        if (lower.contains("application/vnd.ms-excel")
                || lower.contains("spreadsheetml")) {
            return ".xlsx";
        }
        return ".bin";
    }

    private static Path uniquePath(Path dir, String filename) {
        Path candidate = dir.resolve(filename);
        if (!Files.exists(candidate)) {
            return candidate;
        }
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        String ext = dot > 0 ? filename.substring(dot) : "";
        int counter = 2;
        while (Files.exists(candidate)) {
            candidate = dir.resolve(base + "-" + counter + ext);
            counter++;
        }
        return candidate;
    }

    private static final class PartContentCollector {
        private final Path attachmentsDir;
        private final Path inlineDir;
        private final List<String> attachmentNames;
        private final List<String> inlineNames;
        private String textBody;
        private String htmlBody;

        PartContentCollector(
                Path attachmentsDir,
                Path inlineDir,
                List<String> attachmentNames,
                List<String> inlineNames) {
            this.attachmentsDir = attachmentsDir;
            this.inlineDir = inlineDir;
            this.attachmentNames = attachmentNames;
            this.inlineNames = inlineNames;
        }
    }

    public static final class ExtractionResult {
        private final Path messageDir;
        private final String messageId;
        private final String from;
        private final String to;
        private final String subject;
        private final int partCount;
        private final MimeMessage message;

        ExtractionResult(
                Path messageDir,
                String messageId,
                String from,
                String to,
                String subject,
                int partCount,
                MimeMessage message) {
            this.messageDir = messageDir;
            this.messageId = messageId;
            this.from = from;
            this.to = to;
            this.subject = subject;
            this.partCount = partCount;
            this.message = message;
        }

        public Path messageDir() { return messageDir; }
        public String messageId() { return messageId; }
        public String from() { return from; }
        public String to() { return to; }
        public String subject() { return subject; }
        public int attachmentCount() { return partCount; }
        public MimeMessage message() { return message; }
    }
}
