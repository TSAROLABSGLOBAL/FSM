package com.wfm.integrated.vision.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.vision.config.VisionProperties;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import com.wfm.integrated.vision.web.dto.DecisionPolicyDto;
import com.wfm.integrated.vision.web.dto.RequiredPhotoDto;
import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
public class VisionConfigService {

    private static final String VALIDATION_RULES = "validation-rules.json";
    private static final String MOCK_INVENTORY = "mock-inventory.json";
    private static final String DEMO_STUBS = "demo-analysis-stubs.json";

    private final ObjectMapper objectMapper;
    private final VisionProperties visionProperties;

    private JsonNode validationRulesRoot;
    private JsonNode mockInventoryRoot;
    private JsonNode demoStubsRoot;

    public VisionConfigService(ObjectMapper objectMapper, VisionProperties visionProperties) {
        this.objectMapper = objectMapper;
        this.visionProperties = visionProperties;
    }

    @PostConstruct
    void loadConfigs() throws IOException {
        validationRulesRoot = readConfig(VALIDATION_RULES);
        mockInventoryRoot = readConfig(MOCK_INVENTORY);
        demoStubsRoot = readConfig(DEMO_STUBS);
    }

    public boolean isDemoMode() {
        return visionProperties.demoMode();
    }

    /**
     * Resolves a process-step key (e.g. feasibility-step-3) or canonical profile id (TASK-1001)
     * to the enterprise validation profile id used in taskDefinitions.
     */
    public Optional<String> resolveValidationProfileId(String processStepOrProfileId) {
        if (processStepOrProfileId == null || processStepOrProfileId.isBlank()) {
            return Optional.empty();
        }
        JsonNode direct = validationRulesRoot.path("taskDefinitions").path(processStepOrProfileId);
        if (!direct.isMissingNode() && !direct.isNull() && direct.isObject()) {
            return Optional.of(processStepOrProfileId);
        }
        JsonNode alias = validationRulesRoot.path("processStepAliases").path(processStepOrProfileId);
        if (!alias.isMissingNode() && !alias.isNull() && !alias.asText().isBlank()) {
            return Optional.of(alias.asText());
        }
        JsonNode legacy = validationRulesRoot.path("tasks").path(processStepOrProfileId);
        if (!legacy.isMissingNode() && !legacy.isNull() && legacy.isObject()) {
            return Optional.of(processStepOrProfileId);
        }
        return Optional.empty();
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getWorkOrderMetadata() {
        JsonNode workOrder = validationRulesRoot.path("workOrder");
        if (workOrder.isMissingNode() || workOrder.isNull()) {
            return Map.of();
        }
        return objectMapper.convertValue(workOrder, Map.class);
    }

    public boolean hasValidationProfile(String processStepOrProfileId) {
        return resolveValidationProfileId(processStepOrProfileId).isPresent();
    }

    public boolean isVisionEnabledForTask(String processStepOrProfileId) {
        return hasValidationProfile(processStepOrProfileId);
    }

    public List<RequiredPhotoDto> getRequiredPhotos(String processStepOrProfileId) {
        return findTaskDefinitionNode(processStepOrProfileId)
                .map(this::readEvidenceGroups)
                .orElse(List.of());
    }

    public List<ValidationRuleDto> getTaskRules(String processStepOrProfileId) {
        return findTaskDefinitionNode(processStepOrProfileId)
                .map(this::readValidationRules)
                .orElse(List.of());
    }

    public List<ValidationRuleDto> getValidationRulesForTask(String processStepOrProfileId) {
        List<ValidationRuleDto> merged = new ArrayList<>(getTaskRules(processStepOrProfileId));
        merged.addAll(getGlobalRulesForTask(processStepOrProfileId));
        return merged;
    }

    public List<ValidationRuleDto> getGlobalRulesForTask(String processStepOrProfileId) {
        Optional<String> profileId = resolveValidationProfileId(processStepOrProfileId);
        if (profileId.isEmpty()) {
            return List.of();
        }
        List<ValidationRuleDto> applicable = new ArrayList<>();
        appendGlobalRulesTyped(applicable, validationRulesRoot.path("globalRules").path("metadata"), profileId.get());
        appendGlobalRulesTyped(applicable, validationRulesRoot.path("globalRules").path("fraud"), profileId.get());
        return applicable;
    }

    public String getTaskName(String processStepOrProfileId) {
        return findTaskDefinitionNode(processStepOrProfileId)
                .map(node -> {
                    String name = textOrNull(node, "name");
                    if (name != null) {
                        return name;
                    }
                    return textOrNull(node, "taskName");
                })
                .orElse(null);
    }

    public AssignedInventoryDto toAssignedInventoryDto(Map<String, Object> assignment) {
        if (assignment == null || assignment.isEmpty()) {
            return null;
        }
        boolean requiresInventory = Boolean.TRUE.equals(assignment.get("requiresInventory"));
        if (!requiresInventory) {
            return null;
        }
        String reservationNumber = assignment.get("reservationNumber") != null
                ? assignment.get("reservationNumber").toString()
                : null;
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> resources =
                (List<Map<String, Object>>) assignment.getOrDefault("assignedResources", List.of());
        return new AssignedInventoryDto(requiresInventory, reservationNumber, resources);
    }

    public DecisionPolicyDto getDecisionPolicy() {
        JsonNode node = validationRulesRoot.path("decisionPolicy");
        if (node.isMissingNode() || node.isNull()) {
            return new DecisionPolicyDto(95, 80, 0, true, "ALL_BLOCKING_RULES_PASS");
        }
        return objectMapper.convertValue(node, DecisionPolicyDto.class);
    }

    public Map<String, Object> getTaskValidationProfile(String processStepOrProfileId) {
        JsonNode taskNode = findTaskDefinitionNode(processStepOrProfileId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No validation profile for task=" + processStepOrProfileId));
        String profileId = resolveValidationProfileId(processStepOrProfileId).orElse(processStepOrProfileId);
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("validationProfileId", profileId);
        profile.put("taskDefinitionId", profileId);
        profile.put("taskName", getTaskName(processStepOrProfileId));
        profile.put("name", getTaskName(processStepOrProfileId));
        profile.put("evidenceGroups", objectMapper.convertValue(readEvidenceGroupsNode(taskNode), List.class));
        profile.put("photos", objectMapper.convertValue(readEvidenceGroupsNode(taskNode), List.class));
        profile.put("validationRules", objectMapper.convertValue(readValidationRulesNode(taskNode), List.class));
        profile.put("rules", objectMapper.convertValue(readValidationRulesNode(taskNode), List.class));
        profile.put(
                "excludedCategories",
                objectMapper.convertValue(taskNode.path("excludedCategories"), List.class));
        profile.put("globalRules", collectGlobalRulesForTask(profileId));
        profile.put("decisionPolicy", objectMapper.convertValue(getDecisionPolicy(), Map.class));
        return profile;
    }

    public Map<String, Object> getMockAssignment(String taskInstanceId) {
        return getMockAssignment(taskInstanceId, null);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getMockAssignment(String taskInstanceId, String taskDefinitionId) {
        JsonNode assignments = mockInventoryRoot.path("taskAssignments");
        for (JsonNode assignment : assignments) {
            if (taskInstanceId != null && taskInstanceId.equals(assignment.path("taskInstanceId").asText())) {
                return objectMapper.convertValue(assignment, Map.class);
            }
        }
        // Runtime seed tasks rarely keep the fixture taskInstanceId; match the process step instead
        // so serial comparison (expected 41444) still runs for ONT install demos.
        if (taskDefinitionId != null && !taskDefinitionId.isBlank()) {
            for (JsonNode assignment : assignments) {
                if (taskDefinitionId.equals(assignment.path("taskDefinitionId").asText())) {
                    Map<String, Object> matched = objectMapper.convertValue(assignment, Map.class);
                    matched.put("taskInstanceId", taskInstanceId);
                    return matched;
                }
            }
        }
        return Map.of(
                "taskInstanceId", taskInstanceId != null ? taskInstanceId : "",
                "requiresInventory", false,
                "assignedResources", List.of());
    }

    public Map<String, Object> getAnalysisStub(String photoType) {
        return getAnalysisStub(photoType, false);
    }

    public Map<String, Object> getAnalysisStub(String photoType, boolean failScenario) {
        String branch = failScenario ? "failStubsByPhotoType" : "stubsByPhotoType";
        JsonNode typeStub = demoStubsRoot.path(branch).path(photoType);
        if (!typeStub.isMissingNode() && !typeStub.isNull()) {
            return objectMapper.convertValue(typeStub, Map.class);
        }
        if (failScenario) {
            Map<String, Object> genericFail = new LinkedHashMap<>();
            genericFail.put("confidence", 0.2);
            genericFail.put("sampleImageMatched", false);
            return genericFail;
        }
        throw new ResourceNotFoundException("No demo analysis stub for photoType=" + photoType);
    }

    public Optional<RequiredPhotoDto> findEvidenceGroup(String processStepOrProfileId, int photoSlot) {
        return getRequiredPhotos(processStepOrProfileId).stream()
                .filter(photo -> photo.photoSlot() == photoSlot)
                .findFirst();
    }

    /**
     * True when the uploaded file name matches {@code evidenceGroups[].sampleImage} for the slot,
     * or when that slot has no sample image configured.
     */
    public boolean matchesEvidenceSampleImage(String processStepOrProfileId, int photoSlot, String uploadedFilePath) {
        return findEvidenceGroup(processStepOrProfileId, photoSlot)
                .map(RequiredPhotoDto::sampleImage)
                .filter(sample -> sample != null && !sample.isBlank())
                .map(sample -> matchesSampleImage(sample, uploadedFilePath))
                .orElse(true);
    }

    /**
     * Prefer the persisted original upload name; fall back to the leaf of {@code file_path}
     * (stripping the {@code {uuid}_} storage prefix).
     */
    public static String uploadedFileName(String originalFileName, String filePath) {
        if (originalFileName != null && !originalFileName.isBlank()) {
            return extractOriginalFileName(originalFileName);
        }
        return extractOriginalFileName(filePath);
    }

    /**
     * Demo mismatch copy for a slot: {@code failMessage} from validation-rules.json, then
     * {@code decisionMessages.fail}, never the raw filename-gate explanation.
     */
    public String mockFailMessage(String processStepOrProfileId, int photoSlot) {
        return findMockFailRule(processStepOrProfileId, photoSlot)
                .map(ValidationRuleDto::resolvedFailMessage)
                .orElse("Photo validation failed.");
    }

    public Optional<ValidationRuleDto> findMockFailRule(String processStepOrProfileId, int photoSlot) {
        List<ValidationRuleDto> slotRules = getValidationRulesForTask(processStepOrProfileId).stream()
                .filter(ValidationRuleDto::enabledInM1)
                .filter(rule -> rule.photoSlot() != null && rule.photoSlot() == photoSlot)
                .toList();
        return slotRules.stream()
                .filter(rule -> rule.failMessage() != null && !rule.failMessage().isBlank())
                .findFirst()
                .or(() -> slotRules.stream()
                        .filter(rule -> {
                            Map<String, String> messages = rule.decisionMessages();
                            return messages != null
                                    && messages.get("fail") != null
                                    && !messages.get("fail").isBlank();
                        })
                        .findFirst())
                .or(() -> slotRules.stream().findFirst());
    }

    public String sampleImageMismatchMessage(RequiredPhotoDto required, String uploadedFilePath) {
        String expected = required != null ? required.sampleImage() : null;
        String uploaded = extractOriginalFileName(uploadedFilePath);
        String label = required != null && required.label() != null && !required.label().isBlank()
                ? required.label()
                : required != null ? required.photoType() : "this slot";
        return "Image validation failed: uploaded file '"
                + (uploaded.isBlank() ? "(unnamed)" : uploaded)
                + "' does not match the expected sample image '"
                + (expected != null ? expected : "")
                + "' for "
                + label
                + ".";
    }

    public static boolean matchesSampleImage(String expectedSampleImage, String uploadedFilePath) {
        if (expectedSampleImage == null || expectedSampleImage.isBlank()) {
            return true;
        }
        String expected = normalizeFileName(expectedSampleImage);
        String uploaded = normalizeFileName(extractOriginalFileName(uploadedFilePath));
        return !expected.isBlank() && expected.equals(uploaded);
    }

    /**
     * Filename stored as {@code {uuid}_{sanitizedOriginal}}. Strips the UUID prefix so it can be
     * compared with {@code sampleImage} from validation-rules.json.
     */
    public static String extractOriginalFileName(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return "";
        }
        String name = Path.of(filePath).getFileName().toString();
        return name.replaceFirst(
                "(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}_", "");
    }

    /**
     * Compare names ignoring path, UUID prefix, case, spaces, and punctuation so
     * {@code Circle Manhole - Airtel.jpeg} matches the sanitised storage name
     * {@code Circle_Manhole_-_Airtel.jpeg}.
     */
    static String normalizeFileName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String base = name.trim();
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        return base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    public static boolean isFailDemoUpload(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return false;
        }
        String lower = filePath.toLowerCase(Locale.ROOT);
        return lower.contains("demo-fail") || lower.contains("demo_fail");
    }

    public int countValidationTasks() {
        JsonNode definitions = validationRulesRoot.path("taskDefinitions");
        if (definitions.isObject() && definitions.size() > 0) {
            return definitions.size();
        }
        JsonNode legacy = validationRulesRoot.path("tasks");
        return legacy.isObject() ? legacy.size() : 0;
    }

    private List<Map<String, Object>> collectGlobalRulesForTask(String validationProfileId) {
        List<Map<String, Object>> applicable = new ArrayList<>();
        appendGlobalRules(applicable, validationRulesRoot.path("globalRules").path("metadata"), validationProfileId);
        appendGlobalRules(applicable, validationRulesRoot.path("globalRules").path("fraud"), validationProfileId);
        return applicable;
    }

    private void appendGlobalRules(List<Map<String, Object>> target, JsonNode rules, String validationProfileId) {
        if (!rules.isArray()) {
            return;
        }
        for (JsonNode rule : rules) {
            if (!ruleAppliesToProfile(rule, validationProfileId)) {
                continue;
            }
            target.add(objectMapper.convertValue(rule, Map.class));
        }
    }

    private JsonNode readConfig(String fileName) throws IOException {
        try (InputStream in = new ClassPathResource("vision/" + fileName).getInputStream()) {
            return objectMapper.readTree(in);
        }
    }

    private Optional<JsonNode> findTaskDefinitionNode(String processStepOrProfileId) {
        return resolveValidationProfileId(processStepOrProfileId).flatMap(this::loadTaskDefinitionByProfileId);
    }

    private Optional<JsonNode> loadTaskDefinitionByProfileId(String profileId) {
        JsonNode modern = validationRulesRoot.path("taskDefinitions").path(profileId);
        if (!modern.isMissingNode() && !modern.isNull() && modern.isObject()) {
            return Optional.of(modern);
        }
        return findLegacyTaskNode(profileId);
    }

    private Optional<JsonNode> findLegacyTaskNode(String processStepId) {
        JsonNode legacy = validationRulesRoot.path("tasks").path(processStepId);
        if (legacy.isMissingNode() || legacy.isNull() || !legacy.isObject()) {
            return Optional.empty();
        }
        return Optional.of(legacy);
    }

    private List<RequiredPhotoDto> readEvidenceGroups(JsonNode taskNode) {
        return objectMapper.convertValue(
                readEvidenceGroupsNode(taskNode),
                objectMapper.getTypeFactory().constructCollectionType(List.class, RequiredPhotoDto.class));
    }

    private JsonNode readEvidenceGroupsNode(JsonNode taskNode) {
        JsonNode groups = taskNode.path("evidenceGroups");
        if (!groups.isMissingNode() && groups.isArray()) {
            return groups;
        }
        return taskNode.path("photos");
    }

    private List<ValidationRuleDto> readValidationRules(JsonNode taskNode) {
        return objectMapper.convertValue(
                readValidationRulesNode(taskNode),
                objectMapper.getTypeFactory().constructCollectionType(List.class, ValidationRuleDto.class));
    }

    private JsonNode readValidationRulesNode(JsonNode taskNode) {
        JsonNode rules = taskNode.path("validationRules");
        if (!rules.isMissingNode() && rules.isArray()) {
            return rules;
        }
        return taskNode.path("rules");
    }

    private void appendGlobalRulesTyped(List<ValidationRuleDto> target, JsonNode rules, String validationProfileId) {
        if (!rules.isArray()) {
            return;
        }
        for (JsonNode rule : rules) {
            if (!ruleAppliesToProfile(rule, validationProfileId)) {
                continue;
            }
            target.add(objectMapper.convertValue(rule, ValidationRuleDto.class));
        }
    }

    private boolean ruleAppliesToProfile(JsonNode rule, String validationProfileId) {
        JsonNode appliesTo = rule.path("appliesToTasks");
        if (!appliesTo.isArray()) {
            return true;
        }
        for (JsonNode taskId : appliesTo) {
            if (validationProfileId.equals(taskId.asText())) {
                return true;
            }
        }
        return false;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }
}
