package com.wfm.integrated.notification.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.notification.config.NotificationProperties;
import com.wfm.integrated.notification.domain.PushTokenDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class ExpoPushSender {

    private static final Logger log = LoggerFactory.getLogger(ExpoPushSender.class);
    private static final String EXPO_PUSH_URL_DEFAULT = "https://exp.host/--/api/v2/push/send";
    private static final String ANDROID_CHANNEL_ID = "wfm_alerts_v3";

    private final NotificationProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public ExpoPushSender(NotificationProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = RestClient.create();
    }

    ExpoPushSender(NotificationProperties properties, RestClient restClient, ObjectMapper objectMapper) {
        this.properties = properties;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> send(
            String event,
            String title,
            String body,
            Map<String, Object> data,
            List<PushTokenDocument> tokens) {
        if (tokens.isEmpty()) {
            return Map.of("status", "no_tokens", "tokens", 0);
        }
        if (properties.expoPushMock()) {
            log.info("Mock push event={} tokens={}", event, tokens.size());
            return Map.of("status", "mocked", "tokens", tokens.size(), "expo_ok", tokens.size());
        }

        List<Map<String, Object>> messages = new ArrayList<>();
        for (PushTokenDocument token : tokens) {
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("to", token.getExpoPushToken());
            message.put("title", title);
            message.put("body", body);
            message.put("sound", "default");
            message.put("priority", "high");
            message.put("channelId", ANDROID_CHANNEL_ID);
            message.put("ttl", 86400);
            message.put("data", expoStringData(data, event));
            messages.add(message);
        }

        try {
            String responseBody =
                    restClient
                            .post()
                            .uri(properties.expoPushUrl() != null && !properties.expoPushUrl().isBlank()
                                    ? properties.expoPushUrl() : EXPO_PUSH_URL_DEFAULT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .accept(MediaType.APPLICATION_JSON)
                            .body(messages)
                            .retrieve()
                            .body(String.class);

            int ok = 0;
            if (responseBody != null && !responseBody.isBlank()) {
                JsonNode root = objectMapper.readTree(responseBody);
                JsonNode batch = root.get("data");
                if (batch != null && batch.isArray()) {
                    for (JsonNode item : batch) {
                        if (item.has("status") && "ok".equals(item.get("status").asText())) {
                            ok++;
                        }
                    }
                }
            }
            return Map.of(
                    "status",
                    ok > 0 ? "sent" : "failed",
                    "tokens_targeted",
                    tokens.size(),
                    "expo_ok",
                    ok);
        } catch (Exception ex) {
            log.warn("Expo push HTTP error: {}", ex.getMessage());
            return Map.of("status", "failed", "error", ex.getMessage(), "tokens_targeted", tokens.size());
        }
    }

    private static Map<String, String> expoStringData(Map<String, Object> data, String event) {
        Map<String, String> out = new LinkedHashMap<>();
        out.put("event", event);
        if (data != null) {
            data.forEach(
                    (key, value) -> {
                        if (value != null) {
                            out.put(key, String.valueOf(value));
                        }
                    });
        }
        return out;
    }
}
