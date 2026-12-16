package com.wfm.integrated.scheduler.engine;

import com.wfm.integrated.scheduling.service.SchedulingScoring;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Port of wfmServices/scheduler_service/scheduler.py {@code AvailabilityChecker}. */
@Component
public class AvailabilityChecker {

    private static final Logger log = LoggerFactory.getLogger(AvailabilityChecker.class);

    public boolean isAvailable(Map<String, Object> analyst, Instant startTime, Instant endTime) {
        try {
            if (!"active".equals(String.valueOf(analyst.get("status")))) {
                return false;
            }
            int current = intValue(analyst.get("current_job_count"));
            int max = intValue(analyst.get("max_concurrent_jobs"));
            if (current >= max) {
                return false;
            }
            if (!isWithinWorkingHours(startTime, endTime)) {
                return false;
            }
            return !hasScheduleConflict(analyst, startTime, endTime);
        } catch (Exception ex) {
            log.error("Error checking availability: {}", ex.getMessage());
            return false;
        }
    }

    private static boolean isWithinWorkingHours(Instant startTime, Instant endTime) {
        try {
            int startHour = startTime.atZone(ZoneOffset.UTC).getHour();
            int endHour = endTime.atZone(ZoneOffset.UTC).getHour();
            int weekday = startTime.atZone(ZoneOffset.UTC).getDayOfWeek().getValue();
            // Monday=1 .. Sunday=7; Saturday=6, Sunday=7
            if (weekday >= 6) {
                return false;
            }
            return startHour >= 9 && startHour < 17 && endHour >= 9 && endHour <= 17;
        } catch (Exception ex) {
            log.error("Error checking working hours: {}", ex.getMessage());
            return false;
        }
    }

    private static boolean hasScheduleConflict(
            Map<String, Object> analyst, Instant startTime, Instant endTime) {
        try {
            List<Map<String, Object>> schedule = castToScheduleList(analyst.get("schedule"));
            int durationMinutes = (int) Duration.between(startTime, endTime).toMinutes();
            return !SchedulingScoring.isAvailableInWindow(
                    schedule, startTime.toString(), endTime.toString(), durationMinutes, 0);
        } catch (Exception ex) {
            log.error("Error checking schedule conflicts: {}", ex.getMessage());
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castToScheduleList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream()
                    .filter(o -> o instanceof Map)
                    .map(o -> (Map<String, Object>) o)
                    .toList();
        }
        return List.of();
    }

    private static int intValue(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return 0;
    }
}
