package com.wfm.integrated.territory;

import java.util.LinkedHashMap;
import java.util.Map;

/** WFM-internal territory codes resolved from site geo (country → state → city → branch → area). */
public record ResolvedTerritory(
        String countryCode,
        String stateCode,
        String cityName,
        String branchCode,
        String areaCode) {

    public String regionCode() {
        if (countryCode != null
                && !countryCode.isBlank()
                && stateCode != null
                && !stateCode.isBlank()) {
            return countryCode.trim().toUpperCase() + "-" + stateCode.trim().toUpperCase();
        }
        if (countryCode != null && !countryCode.isBlank()) {
            return countryCode.trim().toUpperCase();
        }
        return null;
    }

    public boolean isEmpty() {
        return (countryCode == null || countryCode.isBlank())
                && (stateCode == null || stateCode.isBlank())
                && (cityName == null || cityName.isBlank())
                && (branchCode == null || branchCode.isBlank())
                && (areaCode == null || areaCode.isBlank());
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        if (countryCode != null && !countryCode.isBlank()) {
            map.put("countryCode", countryCode);
        }
        if (stateCode != null && !stateCode.isBlank()) {
            map.put("stateCode", stateCode);
        }
        if (cityName != null && !cityName.isBlank()) {
            map.put("cityName", cityName);
        }
        if (branchCode != null && !branchCode.isBlank()) {
            map.put("branchCode", branchCode);
        }
        if (areaCode != null && !areaCode.isBlank()) {
            map.put("areaCode", areaCode);
        }
        String region = regionCode();
        if (region != null) {
            map.put("regionCode", region);
        }
        return Map.copyOf(map);
    }

    public static ResolvedTerritory fromMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return new ResolvedTerritory(null, null, null, null, null);
        }
        return new ResolvedTerritory(
                str(map.get("countryCode")),
                str(map.get("stateCode")),
                str(map.get("cityName")),
                str(map.get("branchCode")),
                str(map.get("areaCode")));
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
