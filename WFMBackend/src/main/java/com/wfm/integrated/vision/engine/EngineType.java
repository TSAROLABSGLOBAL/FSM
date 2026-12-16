package com.wfm.integrated.vision.engine;

public enum EngineType {
    METADATA,
    OPENCV,
    HASH,
    INVENTORY,
    OCR,
    VISION,
    FRAUD_AI,
    CROSS_EVIDENCE;

    public static EngineType fromConfig(String engine) {
        if (engine == null || engine.isBlank()) {
            throw new IllegalArgumentException("Rule engine is required");
        }
        return EngineType.valueOf(engine.trim().toUpperCase());
    }
}
