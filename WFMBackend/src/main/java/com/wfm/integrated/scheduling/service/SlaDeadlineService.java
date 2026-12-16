package com.wfm.integrated.scheduling.service;

import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Applies configurable SLA deadline windows based on task priority. */
@Service
public class SlaDeadlineService {

    private static final Map<String, Integer> DEFAULT_HOURS = Map.of(
            "critical", 4,
            "emergency", 4,
            "high", 8,
            "medium", 24,
            "low", 48);

    private final SchedulingConfigRepository configRepository;

    public SlaDeadlineService(SchedulingConfigRepository configRepository) {
        this.configRepository = configRepository;
    }

    public Instant computeDeadline(String priority, Instant start) {
        Instant base = start != null ? start : Instant.now();
        int hours = hoursForPriority(priority);
        return base.plusSeconds(hours * 3600L);
    }

    public int hoursForPriority(String priority) {
        Map<String, Integer> configured = configuredHours();
        if (priority == null || priority.isBlank()) {
            return configured.getOrDefault("medium", 24);
        }
        String key = priority.toLowerCase();
        return configured.getOrDefault(key, configured.getOrDefault("medium", 24));
    }

    public Map<String, Integer> configuredHours() {
        SchedulingConfigDocument cfg = configRepository.getOrDefault();
        Map<String, Integer> out = new LinkedHashMap<>(DEFAULT_HOURS);
        if (cfg.getSlaHoursByPriority() != null) {
            cfg.getSlaHoursByPriority().forEach((k, v) -> {
                if (k != null && v != null && v > 0) {
                    out.put(k.toLowerCase(), v.intValue());
                }
            });
        }
        return out;
    }
}
