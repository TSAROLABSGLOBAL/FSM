package com.wfm.integrated.integration.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class ExtractionRulesEngine {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^}]+)}");

    private final ObjectMapper objectMapper;
    private JsonNode rulesRoot;

    public ExtractionRulesEngine(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void loadRules() throws IOException {
        try (InputStream in = new ClassPathResource("integration/extraction_rules.json").getInputStream()) {
            this.rulesRoot = objectMapper.readTree(in);
        }
    }

    public List<Map<String, Object>> identifyProcesses(Map<String, Object> payload) {
        List<Map<String, Object>> processes = new ArrayList<>();
        for (JsonNode rule : rulesRoot.path("rules")) {
            if (!"process".equals(rule.path("type").asText()) || !rule.path("enabled").asBoolean(true)) {
                continue;
            }
            if (!conditionsMet(payload, rule.path("conditions"))) {
                continue;
            }
            JsonNode extraction = rule.path("extraction");
            String sourceField = extraction.path("source_field").asText();
            Object sourceValue = getNestedValue(payload, sourceField);
            if (sourceValue == null || String.valueOf(sourceValue).isBlank()) {
                continue;
            }
            String template = extraction.path("process_name_template").asText("{category}");
            String processName = template.replace("{category}", String.valueOf(sourceValue));
            Map<String, Object> process = new LinkedHashMap<>();
            process.put("id", UUID.randomUUID().toString());
            process.put("rule_id", rule.path("id").asText());
            process.put("process_name", processName);
            process.put("process_id", processName);
            process.put("execution_mode", extraction.path("execution_mode").asText("DYNAMIC"));
            process.put("priority", extraction.path("default_priority").asText("medium"));
            processes.add(process);
        }
        return processes;
    }

    public List<Map<String, Object>> identifyTasks(Map<String, Object> payload) {
        List<Map<String, Object>> tasks = new ArrayList<>();
        for (JsonNode rule : rulesRoot.path("rules")) {
            if (!"task".equals(rule.path("type").asText()) || !rule.path("enabled").asBoolean(true)) {
                continue;
            }
            if (!conditionsMet(payload, rule.path("conditions"))) {
                continue;
            }
            JsonNode extraction = rule.path("extraction");
            String sourceField = extraction.path("source_field").asText();
            Object itemsObj = getNestedValue(payload, sourceField);
            List<Map<String, Object>> items = asMapList(itemsObj);
            if (items.isEmpty()) {
                continue;
            }
            String nameTemplate = extraction.path("task_name_template").asText();
            List<String> itemFields = new ArrayList<>();
            rule.path("conditions").path("item_fields_must_exist").forEach(n -> itemFields.add(n.asText()));

            for (int idx = 0; idx < items.size(); idx++) {
                Map<String, Object> item = items.get(idx);
                if (!itemFieldsMet(item, itemFields)) {
                    continue;
                }
                String taskName = applyTemplate(nameTemplate, item);
                Map<String, Object> task = new LinkedHashMap<>();
                task.put("id", UUID.randomUUID().toString());
                task.put("rule_id", rule.path("id").asText());
                task.put("task_name", taskName);
                task.put("task_type", extraction.path("task_type").asText("user_task"));
                task.put("priority", extraction.path("default_priority").asText("medium"));
                task.put("estimated_duration_minutes", extraction.path("estimated_duration_minutes").asInt(60));
                task.put("source_item", item);
                task.put("source_item_id", item.get("id"));
                task.put("source_item_index", idx);
                task.put("required_skills", extractSkills(item));
                tasks.add(task);
            }
        }
        return tasks;
    }

    private static boolean conditionsMet(Map<String, Object> payload, JsonNode conditions) {
        for (JsonNode field : conditions.path("field_must_exist")) {
            if (getNestedValue(payload, field.asText()) == null) {
                return false;
            }
        }
        for (JsonNode field : conditions.path("field_must_not_be_empty")) {
            Object value = getNestedValue(payload, field.asText());
            if (value == null || String.valueOf(value).isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static boolean itemFieldsMet(Map<String, Object> item, List<String> fields) {
        for (String field : fields) {
            if (getNestedValue(item, field) == null) {
                return false;
            }
        }
        return true;
    }

    private static String applyTemplate(String template, Map<String, Object> item) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            Object value = getNestedValue(item, matcher.group(1));
            matcher.appendReplacement(sb, value != null ? Matcher.quoteReplacement(String.valueOf(value)) : "");
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

  @SuppressWarnings("unchecked")
    private static List<String> extractSkills(Map<String, Object> item) {
        List<String> skills = new ArrayList<>();
        Object serviceObj = item.get("service");
        if (serviceObj instanceof Map<?, ?> service) {
            Object serviceType = ((Map<String, Object>) service).get("serviceType");
            if (serviceType != null) {
                skills.add(serviceType + "_knowledge");
            }
            Object characteristics = ((Map<String, Object>) service).get("serviceCharacteristic");
            if (characteristics instanceof List<?> list) {
                for (Object c : list) {
                    if (c instanceof Map<?, ?> charMap) {
                        String name = String.valueOf(((Map<String, Object>) charMap).get("name"));
                        String value = String.valueOf(((Map<String, Object>) charMap).get("value"));
                        if ("SplicingRequired".equals(name) && "true".equalsIgnoreCase(value)) {
                            skills.add("fiber_splicing");
                        }
                        if ("ConnectionType".equals(name) && value != null && !value.isBlank()) {
                            skills.add(value.toLowerCase() + "_installation");
                        }
                    }
                }
            }
        }
        return skills.stream().distinct().toList();
    }

  @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> asMapList(Object itemsObj) {
        if (itemsObj == null) {
            return List.of();
        }
        if (itemsObj instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> map) {
                    result.add((Map<String, Object>) map);
                }
            }
            return result;
        }
        if (itemsObj instanceof Map<?, ?> map) {
            return List.of((Map<String, Object>) map);
        }
        return List.of();
    }

  @SuppressWarnings("unchecked")
    private static Object getNestedValue(Map<String, Object> data, String dottedKey) {
        if (data == null) {
            return null;
        }
        String[] keys = dottedKey.split("\\.");
        Object current = data;
        for (String key : keys) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = ((Map<String, Object>) map).get(key);
            if (current == null) {
                return null;
            }
        }
        return current;
    }
}
