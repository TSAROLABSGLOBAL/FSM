package com.wfm.integrated.agent.event;

public record AgentRecommendationGeneratedEvent(
        String batchId, String entityType, String entityId, String tenantId, int count) {}
