package com.sterling.smtp;

public final class SmtpConfig {

    static final String DEFAULT_HOST = "0.0.0.0";
    static final int DEFAULT_PORT = 2525;
    static final String DEFAULT_CHARSET = "UTF-8";
    static final String DEFAULT_PATH_PATTERN = "{date}/{messageId}";

    private SmtpConfig() {
    }
}
