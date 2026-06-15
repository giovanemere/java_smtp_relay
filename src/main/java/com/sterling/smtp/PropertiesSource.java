package com.sterling.smtp;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

final class PropertiesSource {

    private final Properties properties;
    private final Path baseDirectory;

    PropertiesSource(Properties properties, Path baseDirectory) {
        this.properties = properties;
        this.baseDirectory = baseDirectory;
    }

    Path baseDirectory() {
        return baseDirectory;
    }

    Set<String> keys() {
        Set<String> keys = new HashSet<>();
        for (Object key : properties.keySet()) {
            keys.add(String.valueOf(key));
        }
        return keys;
    }

    String get(String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    String get(String key, String envName) {
        String env = System.getenv(envName);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        return get(key);
    }

    String getOrDefault(String key, String defaultValue) {
        String value = get(key);
        return value != null ? value : defaultValue;
    }

    boolean getBoolean(String key, boolean defaultValue) {
        String value = get(key);
        if (value == null) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value);
    }

    int getInt(String key, String envName, int defaultValue) {
        String value = get(key, envName);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer for " + key + ": " + value);
        }
    }
}
