package com.wfm.integrated.scheduling.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Port of wfmServices/scheduling_service/scoring.py */
public final class SchedulingScoring {

    public static final double DEFAULT_AVG_SPEED_KMH = 40.0;
    public static final int MAX_ETA_MINUTES = 120;

    private SchedulingScoring() {}

    public record ScoreResult(
            double finalScore,
            double skillMatch,
            double travelScore,
            double workloadScore,
            int etaMinutes,
            double distanceKm) {}

    public static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                        * Math.cos(Math.toRadians(lat2))
                        * Math.sin(dLon / 2)
                        * Math.sin(dLon / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    public static int etaMinutes(double lat1, double lon1, double lat2, double lon2, double avgSpeedKmh) {
        double km = haversineKm(lat1, lon1, lat2, lon2);
        int minutes = (int) Math.floor((km / avgSpeedKmh) * 60);
        return Math.max(5, minutes);
    }

    public static double skillMatchScore(List<String> techSkills, List<String> requiredSkills) {
        if (requiredSkills == null || requiredSkills.isEmpty()) {
            return 100.0;
        }
        Set<String> tech = techSkills.stream().map(String::toLowerCase).collect(Collectors.toSet());
        Set<String> req = requiredSkills.stream().map(String::toLowerCase).collect(Collectors.toSet());
        long matched = req.stream().filter(tech::contains).count();
        if (matched == req.size()) {
            return 100.0;
        }
        return 50.0 * ((double) matched / req.size());
    }

    public static double travelScore(int etaMinutesVal) {
        return Math.max(0, Math.min(100, 100.0 - (etaMinutesVal / (double) MAX_ETA_MINUTES) * 100));
    }

    public static double workloadScore(double utilizationPct) {
        return Math.max(0, Math.min(100, 100.0 - utilizationPct * 100));
    }

    public static ScoreResult calculateScore(
            Map<String, Object> tech,
            Map<String, Object> apptLocation,
            List<String> requiredSkills,
            Map<String, Double> weights,
            double avgSpeedKmh) {
        Map<String, Double> w =
                weights != null && !weights.isEmpty()
                        ? weights
                        : Map.of("skill", 0.5, "travel", 0.3, "workload", 0.2);

        Map<String, Object> loc = tech.get("location") instanceof Map<?, ?> m ? cast(m) : Map.of();
        double lat1 = toDouble(loc.get("lat"));
        double lon1 = toDouble(loc.get("lon"));
        if (lon1 == 0 && loc.get("lng") != null) {
            lon1 = toDouble(loc.get("lng"));
        }
        double lat2 = toDouble(apptLocation.get("lat"));
        double lon2 = toDouble(apptLocation.get("lon"));

        double skillVal = skillMatchScore(castList(tech.get("skills")), requiredSkills);
        double distKm = haversineKm(lat1, lon1, lat2, lon2);
        int etaMin = etaMinutes(lat1, lon1, lat2, lon2, avgSpeedKmh);
        double travelVal = travelScore(etaMin);
        double util = toDouble(tech.get("currentUtilizationPct"));
        double workloadVal = workloadScore(util);

        double finalScore =
                skillVal * w.getOrDefault("skill", 0.5)
                        + travelVal * w.getOrDefault("travel", 0.3)
                        + workloadVal * w.getOrDefault("workload", 0.2);

        return new ScoreResult(
                Math.round(finalScore * 10) / 10.0,
                skillVal,
                travelVal,
                workloadVal,
                etaMin,
                Math.round(distKm * 100) / 100.0);
    }

    @SuppressWarnings("unchecked")
    public static boolean isAvailableInWindow(
            List<Map<String, Object>> calendar,
            String windowStart,
            String windowEnd,
            int durationMinutes,
            int travelBufferMinutes) {
        Instant start = Instant.parse(windowStart);
        Instant end = Instant.parse(windowEnd);
        long neededMinutes = durationMinutes + 2L * travelBufferMinutes;
        long windowMinutes = (end.getEpochSecond() - start.getEpochSecond()) / 60;
        Instant checkStart;
        Instant checkEnd;
        if (windowMinutes >= neededMinutes) {
            checkStart = start;
            checkEnd = end;
        } else {
            checkStart = start.minusSeconds(travelBufferMinutes * 60L);
            checkEnd = start.plusSeconds((durationMinutes + travelBufferMinutes) * 60L);
        }
        for (Map<String, Object> entry : calendar != null ? calendar : List.<Map<String, Object>>of()) {
            Instant es = Instant.parse(String.valueOf(entry.get("start")));
            Instant ee = Instant.parse(String.valueOf(entry.get("end")));
            if (!(ee.isBefore(checkStart) || es.isAfter(checkEnd) || es.equals(checkEnd) || ee.equals(checkStart))) {
                return false;
            }
        }
        return true;
    }

  @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

  @SuppressWarnings("unchecked")
    private static List<String> castList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private static double toDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value == null) {
            return 0;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
