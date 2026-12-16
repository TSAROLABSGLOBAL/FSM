package com.wfm.integrated.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "wfm.integration")
public record IntegrationProperties(
        Bpmn bpmn, Vendor vendor, Order order, AutoAssign autoAssign, Ingest ingest) {

    public record Bpmn(
            String engineType,
            String baseUrl,
            @DefaultValue("hybrid") String orchestrationMode) {}

    public record Vendor(String baseUrl) {}

    public record Order(String baseUrl) {}

    public record AutoAssign(
            double maxDistanceKm,
            @DefaultValue("2") int rejectMaxRetries,
            @DefaultValue({"admin-user-id"}) List<String> escalationRecipientIds) {}

    public record Ingest(String apiKey, String apiKeyHeader) {}
}
