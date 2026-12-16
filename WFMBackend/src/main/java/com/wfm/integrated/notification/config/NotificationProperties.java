package com.wfm.integrated.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.notification")
public record NotificationProperties(String internalApiKey, boolean expoPushMock, String expoPushUrl) {}
