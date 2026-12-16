package com.wfm.integrated.vision.service;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.engine.DecisionPolicyEvaluator;
import com.wfm.integrated.vision.engine.DecisionPolicyEvaluator.TaskDecision;
import com.wfm.integrated.vision.engine.DecisionMessageResolver;
import com.wfm.integrated.vision.engine.EngineType;
import com.wfm.integrated.vision.engine.EvidenceContext;
import com.wfm.integrated.vision.engine.EvidenceContextBuilder;
import com.wfm.integrated.vision.engine.RuleEngine;
import com.wfm.integrated.vision.engine.RuleEngineRegistry;
import com.wfm.integrated.vision.engine.RuleEvaluationContext;
import com.wfm.integrated.vision.engine.RuleResult;
import com.wfm.integrated.vision.provider.VisionProvider;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import com.wfm.integrated.vision.web.dto.DecisionPolicyDto;
import com.wfm.integrated.vision.web.dto.DecisionReportDto;
import com.wfm.integrated.vision.web.dto.EvaluatedRuleDto;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import com.wfm.integrated.vision.web.dto.PhotoValidationResponse;
import com.wfm.integrated.vision.web.dto.RequiredPhotoDto;
import com.wfm.integrated.vision.web.dto.SlotEvaluationDto;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskEvaluationService {

    static final String GPS_PASS_MESSAGE = "GPS within job boundary";
    static final String GPS_FAIL_MESSAGE = "GPS outside job boundary";
    static final String QUALITY_PASS_MESSAGE = "Quality check success";
    static final String QUALITY_FAIL_MESSAGE = "Quality check failed";
    static final String AI_PASS_MESSAGE = "Photo validation success";
    static final String QUALITY_RULE_ID = "IMG_QUALITY";
    static final String AI_RULE_ID = "EVIDENCE_SAMPLE_IMAGE";
    static final String GPS_RULE_ID = "META_GPS_GEOFENCE";
    private static final double DEFAULT_GPS_RADIUS_METERS = 500d;

    private final VisionTaskSupport visionTaskSupport;
    private final VisionConfigService visionConfigService;
    private final EvidenceContextBuilder evidenceContextBuilder;
    private final RuleEngineRegistry ruleEngineRegistry;
    private final PhotoService photoService;
    private final VisionProvider visionProvider;

    public TaskEvaluationService(
            VisionTaskSupport visionTaskSupport,
            VisionConfigService visionConfigService,
            EvidenceContextBuilder evidenceContextBuilder,
            RuleEngineRegistry ruleEngineRegistry,
            PhotoService photoService,
            VisionProvider visionProvider) {
        this.visionTaskSupport = visionTaskSupport;
        this.visionConfigService = visionConfigService;
        this.evidenceContextBuilder = evidenceContextBuilder;
        this.ruleEngineRegistry = ruleEngineRegistry;
        this.photoService = photoService;
        this.visionProvider = visionProvider;
    }

    @Transactional
    public PhotoValidationResponse validatePhoto(String photoId, String tenantId) throws IOException {
        TaskPhoto photo = photoService.requirePhoto(photoId, tenantId);
        TaskInstanceDocument task = visionTaskSupport.requireTask(photo.getTaskInstanceId(), tenantId);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        String taskDefinitionId = task.getTaskDefinitionId();
        RequiredPhotoDto required = visionConfigService
                .findEvidenceGroup(taskDefinitionId, photo.getCaptureStep())
                .orElse(null);

        ImageQualityReportDto quality = photoService.qualityReportOf(photo);
        boolean qualityPass = quality == null || !quality.failed();

        String uploadedName = VisionConfigService.uploadedFileName(photo.getOriginalFileName(), photo.getFilePath());
        boolean filenamePass = required == null
                || required.sampleImage() == null
                || required.sampleImage().isBlank()
                || VisionConfigService.matchesSampleImage(required.sampleImage(), uploadedName);
        ValidationRuleDto mockRule =
                visionConfigService.findMockFailRule(taskDefinitionId, photo.getCaptureStep()).orElse(null);
        String aiFailMessage = mockRule != null
                ? mockRule.resolvedFailMessage()
                : visionConfigService.mockFailMessage(taskDefinitionId, photo.getCaptureStep());

        EvidenceContext evidence = null;
        try {
            evidence = evidenceContextBuilder.build(task);
        } catch (Exception ex) {
            evidence = null;
        }
        Map<String, Object> slotFacts = evidence != null
                ? evidence.evidenceBySlot().getOrDefault(photo.getCaptureStep(), Map.of())
                : Map.of();

        if (photoService.isDemoForcedPass(photo)) {
            photo.setStatus(PhotoService.STATUS_VALIDATED_PASS);
            photoService.updatePhotoStatus(photo);
            String expected = extractExpectedValue(taskDefinitionId, photo);
            String detected = extractPrimaryValue(slotFacts, photo.getPhotoType());
            List<EvaluatedRuleDto> demoRules = demoPassRules(photo, expected, detected);
            return new PhotoValidationResponse(
                    photo.getId(),
                    photo.getTaskInstanceId(),
                    photo.getCaptureStep(),
                    photo.getPhotoType(),
                    true,
                    true,
                    AI_PASS_MESSAGE,
                    detected,
                    expected,
                    visionProvider.providerId(),
                    slotFacts,
                    demoRules,
                    decisionReportOf(demoRules),
                    false,
                    100);
        }

        boolean gpsPass = evaluateGpsWithin(photo, evidence, taskDefinitionId);
        EvaluatedRuleDto qualityRule = qualityRule(photo, quality, qualityPass);
        // M1 demo gate: sample-image filename match, not OCR/serial analysis. Keep rule id honest.
        EvaluatedRuleDto aiRule = filenameRule(photo, required, filenamePass, aiFailMessage);
        EvaluatedRuleDto gpsRule = gpsRule(photo, gpsPass);
        List<EvaluatedRuleDto> evaluated = List.of(qualityRule, aiRule, gpsRule);

        boolean allPass = qualityPass && filenamePass && gpsPass;
        if (!PhotoService.STATUS_QUALITY_FAILED.equals(photo.getStatus())) {
            photo.setStatus(allPass ? PhotoService.STATUS_VALIDATED_PASS : "validated_fail");
            photoService.updatePhotoStatus(photo);
        }

        Map<String, Object> facts = new LinkedHashMap<>(slotFacts);
        facts.put("sampleImageMatched", filenamePass);
        facts.put("uploadedFileName", uploadedName);
        if (required != null && required.sampleImage() != null) {
            facts.put("expectedSampleImage", required.sampleImage());
        }
        if (quality != null) {
            facts.put("opencv", ImageQualityService.toRuleEngineFacts(quality));
        }
        facts.put("gpsWithinJobBoundary", gpsPass);

        String message = !qualityPass
                ? qualityRule.message()
                : !filenamePass ? aiFailMessage : !gpsPass ? GPS_FAIL_MESSAGE : AI_PASS_MESSAGE;

        return new PhotoValidationResponse(
                photo.getId(),
                photo.getTaskInstanceId(),
                photo.getCaptureStep(),
                photo.getPhotoType(),
                allPass,
                true,
                message,
                filenamePass
                        ? extractPrimaryValue(slotFacts, photo.getPhotoType())
                        : uploadedName,
                required != null ? required.sampleImage() : extractExpectedValue(taskDefinitionId, photo),
                visionProvider.providerId(),
                facts,
                evaluated,
                decisionReportOf(evaluated),
                false,
                allPass ? 100 : 0);
    }

    private EvaluatedRuleDto qualityRule(TaskPhoto photo, ImageQualityReportDto quality, boolean qualityPass) {
        String message = qualityPass
                ? (quality != null && quality.summary() != null && !quality.summary().isBlank()
                        ? quality.summary()
                        : QUALITY_PASS_MESSAGE)
                : QUALITY_FAIL_MESSAGE;
        if (!qualityPass && quality != null && quality.failureReasons() != null && !quality.failureReasons().isEmpty()) {
            message = QUALITY_FAIL_MESSAGE + ": " + String.join(" ", quality.failureReasons());
        }
        return new EvaluatedRuleDto(
                QUALITY_RULE_ID,
                "Image quality",
                "opencv",
                photo.getCaptureStep(),
                photo.getPhotoType(),
                qualityPass,
                qualityPass ? "PASS" : "FAIL",
                qualityPass ? "INFO" : "ERROR",
                qualityPass ? 100.0 : 0.0,
                message,
                qualityPass ? QUALITY_PASS_MESSAGE : QUALITY_FAIL_MESSAGE,
                null,
                null);
    }

    private EvaluatedRuleDto filenameRule(
            TaskPhoto photo,
            RequiredPhotoDto required,
            boolean filenamePass,
            String aiFailMessage) {
        String uploadedName = VisionConfigService.uploadedFileName(photo.getOriginalFileName(), photo.getFilePath());
        // Always EVIDENCE_SAMPLE_IMAGE — do not reuse inventory/OCR rule ids for a filename gate.
        // Fail copy may still come from the slot's configured failMessage for demo UX.
        String message = filenamePass ? AI_PASS_MESSAGE : aiFailMessage;
        return new EvaluatedRuleDto(
                AI_RULE_ID,
                "Photo validation",
                "vision",
                photo.getCaptureStep(),
                photo.getPhotoType(),
                filenamePass,
                filenamePass ? "PASS" : "FAIL",
                filenamePass ? "INFO" : "ERROR",
                filenamePass ? 100.0 : 0.0,
                message,
                message,
                required != null ? required.sampleImage() : null,
                uploadedName);
    }

    private EvaluatedRuleDto gpsRule(TaskPhoto photo, boolean gpsPass) {
        String message = gpsPass ? GPS_PASS_MESSAGE : GPS_FAIL_MESSAGE;
        return new EvaluatedRuleDto(
                GPS_RULE_ID,
                "GPS within job boundary",
                "metadata",
                photo.getCaptureStep(),
                photo.getPhotoType(),
                gpsPass,
                gpsPass ? "PASS" : "FAIL",
                gpsPass ? "INFO" : "ERROR",
                gpsPass ? 100.0 : 0.0,
                message,
                message,
                null,
                null);
    }

    private boolean evaluateGpsWithin(TaskPhoto photo, EvidenceContext evidence, String taskDefinitionId) {
        Double photoLat = photo.getGpsLat();
        Double photoLng = photo.getGpsLng();
        if (photoLat == null || photoLng == null) {
            return false;
        }
        Map<String, Object> location = workOrderLocation(evidence);
        Double siteLat = asDouble(location.get("latitude"));
        if (siteLat == null) {
            siteLat = asDouble(location.get("lat"));
        }
        Double siteLng = asDouble(location.get("longitude"));
        if (siteLng == null) {
            siteLng = asDouble(location.get("lng"));
        }
        if (siteLat == null || siteLng == null) {
            return false;
        }
        return haversineMeters(photoLat, photoLng, siteLat, siteLng) <= gpsRadiusMeters(taskDefinitionId);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> workOrderLocation(EvidenceContext evidence) {
        if (evidence == null || evidence.workOrder() == null) {
            return Map.of();
        }
        Object location = evidence.workOrder().get("location");
        if (location instanceof Map<?, ?> map) {
            Map<String, Object> converted = new LinkedHashMap<>();
            map.forEach((key, value) -> converted.put(String.valueOf(key), value));
            return converted;
        }
        return Map.of();
    }

    private double gpsRadiusMeters(String taskDefinitionId) {
        return visionConfigService.getValidationRulesForTask(taskDefinitionId).stream()
                .filter(rule -> GPS_RULE_ID.equals(rule.ruleId()))
                .map(ValidationRuleDto::expression)
                .filter(expression -> expression != null)
                .map(expression -> expression.get("params"))
                .filter(params -> params instanceof Map<?, ?>)
                .map(params -> asDouble(((Map<?, ?>) params).get("radiusMeters")))
                .filter(radius -> radius != null && radius > 0)
                .findFirst()
                .orElse(DEFAULT_GPS_RADIUS_METERS);
    }

    private static DecisionReportDto decisionReportOf(List<EvaluatedRuleDto> rules) {
        List<String> approved = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        for (EvaluatedRuleDto rule : rules) {
            String line = rule.decisionMessage() != null ? rule.decisionMessage() : rule.message();
            if (line == null || line.isBlank()) {
                continue;
            }
            if (rule.pass()) {
                approved.add("✓ " + line);
            } else {
                rejected.add(line);
            }
        }
        return new DecisionReportDto(approved, rejected, List.of());
    }

    private static Double asDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
        double earthRadius = 6371000d;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                        * Math.cos(Math.toRadians(lat2))
                        * Math.sin(dLng / 2)
                        * Math.sin(dLng / 2);
        return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    @Transactional(readOnly = true)
    public TaskEvaluationResponse evaluateTask(String taskInstanceId, String tenantId) throws IOException {
        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        List<RequiredPhotoDto> requiredPhotos = visionConfigService.getRequiredPhotos(task.getTaskDefinitionId());
        List<TaskPhoto> storedPhotos = photoService.findPhotosForTask(taskInstanceId);

        // When every required slot was filled via Demo force-pass, return success for both quality
        // and photo validation without re-applying inventory/serial rules that may lack an expected value.
        if (allRequiredSlotsDemoForced(requiredPhotos, storedPhotos)) {
            return demoForcedTaskEvaluation(task, requiredPhotos, storedPhotos);
        }

        EvidenceContext evidence = evidenceContextBuilder.build(task);
        List<ValidationRuleDto> allRules =
                visionConfigService.getValidationRulesForTask(task.getTaskDefinitionId()).stream()
                        .filter(ValidationRuleDto::enabledInM1)
                        .toList();

        Map<Integer, Long> uploadsBySlot = evidence.photos().stream()
                .collect(Collectors.groupingBy(EvidenceContext.PhotoEvidence::photoSlot, Collectors.counting()));

        List<SlotEvaluationDto> slotResults = new ArrayList<>();
        List<RuleResult> allRuleResults = new ArrayList<>();
        boolean allSlotsComplete = true;

        for (RequiredPhotoDto required : requiredPhotos) {
            int slot = required.photoSlot();
            long uploaded = uploadsBySlot.getOrDefault(slot, 0L);
            boolean complete = uploaded >= required.resolvedMinPhotos();
            if (!complete) {
                allSlotsComplete = false;
            }

            RuleEvaluationContext slotContext = evidenceContextBuilder.toRuleContext(evidence, slot, null);
            List<ValidationRuleDto> slotRules = allRules.stream()
                    .filter(rule -> appliesToSlot(rule, slot))
                    .toList();
            List<RuleResult> results = evaluateRules(slotRules, slotContext);
            allRuleResults.addAll(results);
            boolean slotPass = complete && results.stream().noneMatch(RuleResult::isBlockingFailure);
            boolean slotNeedsReview = results.stream()
                    .anyMatch(result -> result.outcome() == com.wfm.integrated.vision.engine.RuleOutcome.SUPERVISOR_REVIEW);

            slotResults.add(new SlotEvaluationDto(
                    slot,
                    required.photoType(),
                    required.label(),
                    (int) uploaded,
                    required.resolvedMinPhotos(),
                    complete,
                    slotPass && !slotNeedsReview,
                    toDto(results)));
        }

        RuleEvaluationContext taskContext = evidenceContextBuilder.toRuleContext(evidence, null, null);
        List<ValidationRuleDto> taskLevelRules = allRules.stream()
                .filter(rule -> isTaskLevelRule(rule) || isGlobalCrossCuttingRule(rule))
                .toList();
        List<RuleResult> taskRuleResults = evaluateRules(taskLevelRules, taskContext);
        allRuleResults.addAll(taskRuleResults);

        DecisionPolicyDto policy = visionConfigService.getDecisionPolicy();
        TaskDecision decision = DecisionPolicyEvaluator.evaluate(allRuleResults, policy);
        boolean pass = allSlotsComplete && decision.pass();
        boolean canComplete = allSlotsComplete && decision.canComplete();
        String message = allSlotsComplete
                ? decision.summary()
                : "One or more evidence groups are incomplete.";

        return new TaskEvaluationResponse(
                taskInstanceId,
                task.getTaskDefinitionId(),
                visionConfigService.getTaskName(task.getTaskDefinitionId()),
                pass,
                canComplete,
                message,
                slotResults,
                toDto(taskRuleResults),
                decision.report(),
                decision.requiresSupervisorReview(),
                decision.confidenceScore(),
                visionProvider.providerId());
    }

    private List<RuleResult> evaluateRules(List<ValidationRuleDto> rules, RuleEvaluationContext context) {
        List<RuleResult> results = new ArrayList<>();
        for (ValidationRuleDto rule : rules) {
            if (!rule.enabledInM1()) {
                continue;
            }
            EngineType engineType = EngineType.fromConfig(rule.engine());
            RuleEngine engine = ruleEngineRegistry.get(engineType);
            results.add(engine.evaluate(rule, context));
        }
        return results;
    }

    private static List<ValidationRuleDto> applicableRulesForPhoto(List<ValidationRuleDto> rules, TaskPhoto photo) {
        int slot = photo.getCaptureStep();
        return rules.stream()
                .filter(ValidationRuleDto::enabledInM1)
                .filter(rule -> !isGlobalCrossCuttingRule(rule))
                .filter(rule -> !isTaskLevelRule(rule))
                .filter(rule -> appliesToPhotoSlot(rule, slot))
                .toList();
    }

    static List<ValidationRuleDto> applicableRulesForPhotoForTest(List<ValidationRuleDto> rules, TaskPhoto photo) {
        return applicableRulesForPhoto(rules, photo);
    }

    /** Rules that belong in a single evidence-group report (not task-wide globals). */
    private static boolean appliesToPhotoSlot(ValidationRuleDto rule, int slot) {
        if (rule.photoSlot() != null) {
            return rule.photoSlot() == slot;
        }
        if ("task".equalsIgnoreCase(rule.scope())) {
            return false;
        }
        return "photo".equalsIgnoreCase(rule.scope());
    }

    /**
     * Task-wide rules (fraud, work-order META). Photo-scoped {@code META_*} rules — GPS and
     * timestamp — evaluate per slot so fail-closed metadata checks see that photo's capture data.
     */
    private static boolean isGlobalCrossCuttingRule(ValidationRuleDto rule) {
        String ruleId = rule.ruleId();
        if (ruleId == null) {
            return false;
        }
        if (ruleId.startsWith("META_") && "photo".equalsIgnoreCase(rule.scope())) {
            return false;
        }
        return ruleId.startsWith("META_") || ruleId.startsWith("FRAUD_");
    }

    private static boolean isTaskLevelRule(ValidationRuleDto rule) {
        if (EngineType.CROSS_EVIDENCE.name().equalsIgnoreCase(rule.engine())) {
            return true;
        }
        if ("work_order".equalsIgnoreCase(rule.scope())) {
            return true;
        }
        return "task".equalsIgnoreCase(rule.scope()) && rule.photoSlot() == null;
    }

    private static boolean appliesToSlot(ValidationRuleDto rule, int slot) {
        if (isTaskLevelRule(rule) || isGlobalCrossCuttingRule(rule)) {
            return false;
        }
        return appliesToPhotoSlot(rule, slot);
    }

    private static List<EvaluatedRuleDto> toDto(List<RuleResult> results) {
        return results.stream()
                .map(result -> new EvaluatedRuleDto(
                        result.ruleId(),
                        result.ruleName(),
                        null,
                        null,
                        null,
                        result.pass(),
                        result.outcome().name(),
                        result.severity(),
                        result.confidence(),
                        result.message(),
                        result.decisionMessage(),
                        result.expectedValue(),
                        result.actualValue()))
                .toList();
    }

    private boolean allRequiredSlotsDemoForced(List<RequiredPhotoDto> requiredPhotos, List<TaskPhoto> photos) {
        if (requiredPhotos == null || requiredPhotos.isEmpty()) {
            return false;
        }
        for (RequiredPhotoDto required : requiredPhotos) {
            long demoForced = photos.stream()
                    .filter(photo -> photo.getCaptureStep() == required.photoSlot())
                    .filter(photoService::isDemoForcedPass)
                    .count();
            if (demoForced < required.resolvedMinPhotos()) {
                return false;
            }
        }
        return true;
    }

    private TaskEvaluationResponse demoForcedTaskEvaluation(
            TaskInstanceDocument task, List<RequiredPhotoDto> requiredPhotos, List<TaskPhoto> photos) {
        List<SlotEvaluationDto> slots = new ArrayList<>();
        for (RequiredPhotoDto required : requiredPhotos) {
            int uploaded = (int) photos.stream()
                    .filter(photo -> photo.getCaptureStep() == required.photoSlot())
                    .filter(photoService::isDemoForcedPass)
                    .count();
            slots.add(new SlotEvaluationDto(
                    required.photoSlot(),
                    required.photoType(),
                    required.label(),
                    uploaded,
                    required.resolvedMinPhotos(),
                    true,
                    true,
                    List.of(
                            new EvaluatedRuleDto(
                                    "DEMO_QUALITY_PASS",
                                    "Quality check",
                                    "opencv",
                                    required.photoSlot(),
                                    required.photoType(),
                                    true,
                                    "PASS",
                                    "INFO",
                                    100.0,
                                    "Quality check success",
                                    "Quality check success",
                                    null,
                                    null),
                            new EvaluatedRuleDto(
                                    "DEMO_VALIDATION_PASS",
                                    "Photo validation",
                                    "vision",
                                    required.photoSlot(),
                                    required.photoType(),
                                    true,
                                    "PASS",
                                    "INFO",
                                    100.0,
                                    "Photo validation success",
                                    "Photo validation success",
                                    null,
                                    null))));
        }
        return new TaskEvaluationResponse(
                task.getId(),
                task.getTaskDefinitionId(),
                visionConfigService.getTaskName(task.getTaskDefinitionId()),
                true,
                true,
                "Photo validation success",
                slots,
                List.of(),
                new DecisionReportDto(
                        List.of("✓ Quality check success", "✓ Photo validation success"),
                        List.of(),
                        List.of()),
                false,
                100,
                visionProvider.providerId());
    }

    private static List<EvaluatedRuleDto> demoPassRules(TaskPhoto photo, String expected, String detected) {
        return List.of(
                new EvaluatedRuleDto(
                        QUALITY_RULE_ID,
                        "Image quality",
                        "opencv",
                        photo.getCaptureStep(),
                        photo.getPhotoType(),
                        true,
                        "PASS",
                        "INFO",
                        100.0,
                        QUALITY_PASS_MESSAGE,
                        QUALITY_PASS_MESSAGE,
                        null,
                        null),
                new EvaluatedRuleDto(
                        AI_RULE_ID,
                        "Photo validation",
                        "vision",
                        photo.getCaptureStep(),
                        photo.getPhotoType(),
                        true,
                        "PASS",
                        "INFO",
                        100.0,
                        AI_PASS_MESSAGE,
                        AI_PASS_MESSAGE,
                        expected,
                        detected),
                new EvaluatedRuleDto(
                        GPS_RULE_ID,
                        "GPS within job boundary",
                        "metadata",
                        photo.getCaptureStep(),
                        photo.getPhotoType(),
                        true,
                        "PASS",
                        "INFO",
                        100.0,
                        GPS_PASS_MESSAGE,
                        GPS_PASS_MESSAGE,
                        null,
                        null));
    }

    private String extractExpectedValue(String taskDefinitionId, TaskPhoto photo) {
        if ("ONT_SERIAL_LABEL".equals(photo.getPhotoType())) {
            var inventory = visionConfigService.toAssignedInventoryDto(
                    visionConfigService.getMockAssignment(photo.getTaskInstanceId(), taskDefinitionId));
            if (inventory != null && inventory.assignedResources() != null && !inventory.assignedResources().isEmpty()) {
                Object serial = inventory.assignedResources().get(0).get("serialNumber");
                return serial != null ? serial.toString() : null;
            }
        }
        return null;
    }

    private static String extractPrimaryValue(Map<String, Object> facts, String photoType) {
        if (facts == null || facts.isEmpty()) {
            return null;
        }
        List<String> keys = switch (photoType) {
            case "ONT_SERIAL_LABEL" -> List.of("serialNumber");
            case "POWER_METER" -> List.of("readingValue");
            case "ACTIVATION_SCREEN" -> List.of("activationStatus", "serialNumberOnScreen");
            case "DROP_FIBER" -> List.of("cableType", "manufacturer", "fiberCount");
            default -> List.of();
        };
        for (String key : keys) {
            Object value = facts.get(key);
            if (value != null && !value.toString().isBlank()) {
                return value.toString();
            }
        }
        return null;
    }
}
