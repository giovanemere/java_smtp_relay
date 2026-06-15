package com.sterling.smtp;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

public final class SmtpSettings {

    private final String listenHost;
    private final int listenPort;
    private final Path dataDir;
    private final boolean storeEml;
    private final boolean storeAttachments;
    private final boolean storeInline;
    private final boolean storeBody;
    private final String pathPattern;
    private final String defaultCharset;
    private final boolean filenameNormalize;
    private final boolean relayEnabled;
    private final String relayHost;
    private final int relayPort;
    private final boolean relayStartTls;
    private final String relayUser;
    private final String relayPassword;
    private final List<String> allowedClients;
    private final String logLevel;
    private final Path operationsLogFile;
    private final Path loadedFrom;
    private final Path baseDirectory;

    private SmtpSettings(
            String listenHost,
            int listenPort,
            Path dataDir,
            boolean storeEml,
            boolean storeAttachments,
            boolean storeInline,
            boolean storeBody,
            String pathPattern,
            String defaultCharset,
            boolean filenameNormalize,
            boolean relayEnabled,
            String relayHost,
            int relayPort,
            boolean relayStartTls,
            String relayUser,
            String relayPassword,
            List<String> allowedClients,
            String logLevel,
            Path operationsLogFile,
            Path loadedFrom,
            Path baseDirectory) {
        this.listenHost = listenHost;
        this.listenPort = listenPort;
        this.dataDir = dataDir;
        this.storeEml = storeEml;
        this.storeAttachments = storeAttachments;
        this.storeInline = storeInline;
        this.storeBody = storeBody;
        this.pathPattern = pathPattern;
        this.defaultCharset = defaultCharset;
        this.filenameNormalize = filenameNormalize;
        this.relayEnabled = relayEnabled;
        this.relayHost = relayHost;
        this.relayPort = relayPort;
        this.relayStartTls = relayStartTls;
        this.relayUser = relayUser;
        this.relayPassword = relayPassword;
        this.allowedClients = allowedClients;
        this.logLevel = logLevel;
        this.operationsLogFile = operationsLogFile;
        this.loadedFrom = loadedFrom;
        this.baseDirectory = baseDirectory;
    }

    public static SmtpSettings load(String[] args) throws Exception {
        Properties fileProps = new Properties();
        Path propertiesFile = resolvePropertiesFile();
        Path baseDirectory = resolveBaseDirectory(propertiesFile);

        if (propertiesFile != null) {
            try (InputStream input = Files.newInputStream(propertiesFile)) {
                fileProps.load(input);
            }
        }

        PropertiesSource source = new PropertiesSource(fileProps, baseDirectory);

        String listenHost = firstNonBlank(
                System.getenv("SMTP_LISTEN_HOST"),
                source.get("smtp.listen.host"),
                SmtpConfig.DEFAULT_HOST);
        int listenPort = readInt(arg(args, 0), "SMTP_LISTEN_PORT", source, "smtp.listen.port",
                SmtpConfig.DEFAULT_PORT);

        Path dataDir = resolveDirectory(
                firstNonBlank(System.getenv("SMTP_DATA_DIR"), source.get("smtp.data.dir")),
                baseDirectory,
                baseDirectory.resolve("mail-inbound"));

        boolean storeEml = source.getBoolean("smtp.store.eml", true);
        boolean storeAttachments = source.getBoolean("smtp.store.attachments", true);
        boolean storeInline = source.getBoolean("smtp.store.inline", true);
        boolean storeBody = source.getBoolean("smtp.store.body", true);
        String pathPattern = source.getOrDefault("smtp.path.pattern", SmtpConfig.DEFAULT_PATH_PATTERN);
        String defaultCharset = source.getOrDefault("smtp.default.charset", SmtpConfig.DEFAULT_CHARSET);
        boolean filenameNormalize = source.getBoolean("smtp.filename.normalize", true);

        boolean relayEnabled = source.getBoolean("smtp.relay.enabled", false);
        String relayHost = firstNonBlank(
                System.getenv("SMTP_RELAY_HOST"),
                source.get("smtp.relay.host"));
        int relayPort = source.getInt("smtp.relay.port", "SMTP_RELAY_PORT", 1025);
        boolean relayStartTls = source.getBoolean("smtp.relay.starttls", false);
        String relayUser = firstNonBlank(System.getenv("SMTP_RELAY_USER"), source.get("smtp.relay.user"));
        String relayPassword = firstNonBlank(
                System.getenv("SMTP_RELAY_PASSWORD"),
                source.get("smtp.relay.password"));

        if (relayEnabled && (relayHost == null || relayHost.isBlank())) {
            throw new IllegalArgumentException("smtp.relay.host is required when smtp.relay.enabled=true");
        }

        List<String> allowedClients = parseAllowedClients(source.get("smtp.allowed.clients"));

        String logLevel = source.getOrDefault("smtp.log.level", "info").toLowerCase();
        String operationsLogValue = firstNonBlank(
                System.getenv("SMTP_LOG_OPS_FILE"),
                source.get("smtp.log.ops.file"));
        Path operationsLogFile = operationsLogValue != null
                ? resolvePath(operationsLogValue, baseDirectory)
                : null;

        return new SmtpSettings(
                listenHost,
                listenPort,
                dataDir,
                storeEml,
                storeAttachments,
                storeInline,
                storeBody,
                pathPattern,
                defaultCharset,
                filenameNormalize,
                relayEnabled,
                relayHost,
                relayPort,
                relayStartTls,
                relayUser,
                relayPassword,
                allowedClients,
                logLevel,
                operationsLogFile,
                propertiesFile,
                baseDirectory);
    }

    public static void printHelp() {
        System.out.println(
                "SMTP Relay con extracción MIME\n"
                + "  java -jar java-smtp-relay-1.0.0.jar [listenPort]\n"
                + "\n"
                + "Configuración (prioridad: CLI > env > smtp.properties > defaults):\n"
                + "  Ver smtp.properties.example para todas las opciones.\n"
                + "\n"
                + "Secciones en smtp.properties:\n"
                + "  Escucha        smtp.listen.host, smtp.listen.port\n"
                + "  Almacenamiento smtp.data.dir, smtp.store.eml, smtp.store.attachments\n"
                + "                 smtp.store.inline, smtp.store.body\n"
                + "  Codificación   smtp.default.charset, smtp.filename.normalize\n"
                + "  Relay          smtp.relay.enabled, smtp.relay.host, smtp.relay.port\n"
                + "  Seguridad      smtp.allowed.clients\n"
                + "  Logs           smtp.log.level, smtp.log.ops.file\n"
                + "\n"
                + "Salida por mensaje:\n"
                + "  mail-inbound/<fecha>/<messageId>/message.eml  (abrir en Outlook)\n"
                + "  mail-inbound/<fecha>/<messageId>/attachments/  (adjuntos extraídos)\n"
                + "  mail-inbound/<fecha>/<messageId>/metadata.json\n"
                + "\n"
                + "Variables de entorno clave:\n"
                + "  SMTP_CONFIG_FILE, SMTP_DATA_DIR, SMTP_LISTEN_PORT\n"
                + "  SMTP_RELAY_HOST, SMTP_RELAY_PORT, SMTP_RELAY_USER, SMTP_RELAY_PASSWORD");
    }

    static Path resolvePath(String value, Path baseDirectory) {
        Path path = Path.of(value);
        if (path.isAbsolute()) {
            return path.normalize();
        }
        return baseDirectory.resolve(path).toAbsolutePath().normalize();
    }

    private static Path resolveDirectory(String configured, Path baseDirectory, Path defaultDir) throws IOException {
        Path dir = configured != null ? resolvePath(configured, baseDirectory) : defaultDir;
        Files.createDirectories(dir);
        return dir;
    }

    private static Path resolveBaseDirectory(Path propertiesFile) {
        if (propertiesFile != null) {
            return propertiesFile.getParent();
        }
        Path jarDir = jarDirectory();
        return jarDir != null ? jarDir : Path.of(".").toAbsolutePath().normalize();
    }

    private static Path resolvePropertiesFile() {
        String override = System.getenv("SMTP_CONFIG_FILE");
        if (override != null && !override.isBlank()) {
            Path custom = Path.of(override).toAbsolutePath().normalize();
            if (Files.isRegularFile(custom)) {
                return custom;
            }
            throw new IllegalArgumentException("SMTP_CONFIG_FILE not found: " + custom);
        }

        Path cwdFile = Path.of("smtp.properties").toAbsolutePath().normalize();
        if (Files.isRegularFile(cwdFile)) {
            return cwdFile;
        }

        Path jarDir = jarDirectory();
        if (jarDir != null) {
            Path jarFile = jarDir.resolve("smtp.properties");
            if (Files.isRegularFile(jarFile)) {
                return jarFile;
            }
        }
        return null;
    }

    private static Path jarDirectory() {
        try {
            URI location = SmtpSettings.class.getProtectionDomain().getCodeSource().getLocation().toURI();
            Path path = Path.of(location);
            if (Files.isRegularFile(path)) {
                return path.getParent();
            }
            if (Files.isDirectory(path)) {
                return path;
            }
        } catch (Exception ignored) {
            // running from IDE/classes
        }
        return null;
    }

    private static String arg(String[] args, int index) {
        if (args.length <= index) {
            return null;
        }
        String value = args[index];
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private static int readInt(String cli, String envName, PropertiesSource source, String key, int defaultValue) {
        if (cli != null) {
            return Integer.parseInt(cli.trim());
        }
        return source.getInt(key, envName, defaultValue);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static List<String> parseAllowedClients(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    public boolean isClientAllowed(String clientIp) {
        if (allowedClients.isEmpty()) {
            return true;
        }
        if (clientIp == null) {
            return false;
        }
        for (String prefix : allowedClients) {
            if (clientIp.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public String listenHost() { return listenHost; }
    public int listenPort() { return listenPort; }
    public Path dataDir() { return dataDir; }
    public boolean storeEml() { return storeEml; }
    public boolean storeAttachments() { return storeAttachments; }
    public boolean storeInline() { return storeInline; }
    public boolean storeBody() { return storeBody; }
    public String pathPattern() { return pathPattern; }
    public String defaultCharset() { return defaultCharset; }
    public boolean filenameNormalize() { return filenameNormalize; }
    public boolean relayEnabled() { return relayEnabled; }
    public String relayHost() { return relayHost; }
    public int relayPort() { return relayPort; }
    public boolean relayStartTls() { return relayStartTls; }
    public String relayUser() { return relayUser; }
    public String relayPassword() { return relayPassword; }
    public List<String> allowedClients() { return new ArrayList<>(allowedClients); }
    public String logLevel() { return logLevel; }
    public Path operationsLogFile() { return operationsLogFile; }
    public Path loadedFrom() { return loadedFrom; }
    public Path baseDirectory() { return baseDirectory; }
}
