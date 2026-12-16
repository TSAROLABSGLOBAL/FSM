package com.wfm.integrated.process.service;

import com.wfm.integrated.seed.OperationalSeedData;
import java.util.List;
import java.util.Map;

final class PredefinedTemplateTasks {

    private PredefinedTemplateTasks() {}

    static List<Map<String, Object>> forProcess(String processId) {
        List<Map<String, Object>> seeded = OperationalSeedData.runtimeBlueprintMaps(processId);
        return seeded.isEmpty() ? List.of() : seeded;
    }
}
