package com.wfm.integrated.agent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.ai")
public record AiProperties(
        boolean enabled,
        AiMode mode,
        OpenAi openai,
        SchedulingAgent schedulingAgent,
        Shadow shadow) {

    public enum AiMode {
        OFF,
        SHADOW,
        RECOMMEND
    }

    public record OpenAi(String apiKey, String model) {}

    public record SchedulingAgent(int maxCandidates, double confidenceThreshold) {}

    public record Shadow(boolean logHeuristicDelta) {}

    public boolean isActive() {
        return enabled && mode != AiMode.OFF;
    }

    public boolean isRecommendMode() {
        return enabled && mode == AiMode.RECOMMEND;
    }

    public boolean isShadowMode() {
        return enabled && mode == AiMode.SHADOW;
    }
}
