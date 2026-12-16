package com.wfm.integrated.vision.engine;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class RuleEngineRegistry {

    private final Map<EngineType, RuleEngine> engines;

    public RuleEngineRegistry(List<RuleEngine> engines) {
        Map<EngineType, RuleEngine> mapped = new EnumMap<>(EngineType.class);
        for (RuleEngine engine : engines) {
            mapped.put(engine.type(), engine);
        }
        this.engines = Map.copyOf(mapped);
    }

    public RuleEngine get(EngineType type) {
        RuleEngine engine = engines.get(type);
        if (engine == null) {
            throw new ResourceNotFoundException("No RuleEngine registered for type=" + type);
        }
        return engine;
    }
}
