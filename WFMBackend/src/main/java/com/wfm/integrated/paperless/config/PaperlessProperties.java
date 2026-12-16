package com.wfm.integrated.paperless.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.paperless")
public record PaperlessProperties(String baseUrl, int requestTimeoutSeconds, int uploadTimeoutSeconds) {}
