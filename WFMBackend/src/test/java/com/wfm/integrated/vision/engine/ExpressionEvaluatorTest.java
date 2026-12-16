package com.wfm.integrated.vision.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExpressionEvaluatorTest {

    private ExpressionEvaluator evaluator;
    private RuleEvaluationContext context;

    @BeforeEach
    void setUp() {
        evaluator = new ExpressionEvaluator(new EvidencePathResolver());
        Map<Integer, Map<String, Object>> evidenceBySlot = new LinkedHashMap<>();
        evidenceBySlot.put(1, Map.of("serialNumber", "41444", "labelDetected", true));
        evidenceBySlot.put(3, Map.of("readingValue", -18.5));
        evidenceBySlot.put(4, Map.of("activationStatus", "SUCCESS", "serialNumberOnScreen", "41444"));

        context = new RuleEvaluationContext(
                "task-1",
                "feasibility-step-3",
                new AssignedInventoryDto(
                        true,
                        "res-1",
                        List.of(Map.of("serialNumber", "41444", "expectedFromLabel", Map.of("cableType", "ADSS")))),
                Map.of("location", Map.of("latitude", 17.435, "longitude", 78.456)),
                List.of(),
                evidenceBySlot,
                Map.of(),
                1,
                "photo-1");
    }

    @Test
    void equals_matchesSerialToInventory() {
        boolean pass = evaluator.evaluate(
                Map.of(
                        "operator",
                        "EQUALS",
                        "left",
                        "evidence.bySlot.1.serialNumber",
                        "right",
                        "inventory.assignedResources[0].serialNumber"),
                context);
        assertThat(pass).isTrue();
    }

    @Test
    void between_acceptsPowerReading() {
        RuleEvaluationContext powerContext = new RuleEvaluationContext(
                context.taskInstanceId(),
                context.taskDefinitionId(),
                context.assignedInventory(),
                context.workOrder(),
                context.photos(),
                context.evidenceBySlot(),
                context.metadataByPhotoSlot(),
                3,
                "photo-3");

        boolean pass = evaluator.evaluate(
                Map.of("operator", "BETWEEN", "left", "evidence.readingValue", "right", List.of(-27, -8)),
                powerContext);
        assertThat(pass).isTrue();
    }

    @Test
    void matchContext_acceptsActivationSuccess() {
        RuleEvaluationContext activationContext = new RuleEvaluationContext(
                context.taskInstanceId(),
                context.taskDefinitionId(),
                context.assignedInventory(),
                context.workOrder(),
                context.photos(),
                context.evidenceBySlot(),
                context.metadataByPhotoSlot(),
                4,
                "photo-4");

        boolean pass = evaluator.evaluate(
                Map.of(
                        "operator",
                        "MATCH_CONTEXT",
                        "left",
                        "evidence.activationStatus",
                        "right",
                        List.of("SUCCESS", "ONLINE")),
                activationContext);
        assertThat(pass).isTrue();
    }

    @Test
    void gpsWithin_failsWhenPhotoGpsMissing() {
        boolean pass = evaluator.evaluate(gpsWithinExpression(), context);
        assertThat(pass).isFalse();
    }

    @Test
    void gpsWithin_failsWhenWorkOrderSiteMissing() {
        RuleEvaluationContext noSite = contextWith(Map.of(), Map.of(1, Map.of("latitude", 17.435, "longitude", 78.456)));

        boolean pass = evaluator.evaluate(gpsWithinExpression(), noSite);
        assertThat(pass).isFalse();
    }

    @Test
    void gpsWithin_passesWhenPhotoIsInsideRadius() {
        RuleEvaluationContext inside = contextWith(
                context.workOrder(), Map.of(1, Map.of("latitude", 17.4351, "longitude", 78.4561)));

        boolean pass = evaluator.evaluate(gpsWithinExpression(), inside);
        assertThat(pass).isTrue();
    }

    @Test
    void timestampWithin_failsWhenCapturedAtMissing() {
        RuleEvaluationContext withWindow = contextWith(
                Map.of("scheduledWindow", Map.of("start", "2026-08-18T10:00:00Z", "end", "2026-08-18T18:00:00Z")),
                Map.of());

        boolean pass = evaluator.evaluate(timestampWithinExpression(), withWindow);
        assertThat(pass).isFalse();
    }

    @Test
    void timestampWithin_failsWhenWindowMissing() {
        RuleEvaluationContext withCapture = contextWith(
                Map.of(), Map.of(1, Map.of("capturedAt", "2026-08-18T12:00:00Z")));

        boolean pass = evaluator.evaluate(timestampWithinExpression(), withCapture);
        assertThat(pass).isFalse();
    }

    @Test
    void timestampWithin_passesWhenCaptureIsInsideWindow() {
        RuleEvaluationContext inside = contextWith(
                Map.of("scheduledWindow", Map.of("start", "2026-08-18T10:00:00Z", "end", "2026-08-18T18:00:00Z")),
                Map.of(1, Map.of("capturedAt", "2026-08-18T12:00:00Z")));

        boolean pass = evaluator.evaluate(timestampWithinExpression(), inside);
        assertThat(pass).isTrue();
    }

    private RuleEvaluationContext contextWith(
            Map<String, Object> workOrder, Map<Integer, Map<String, Object>> metadataByPhotoSlot) {
        return new RuleEvaluationContext(
                context.taskInstanceId(),
                context.taskDefinitionId(),
                context.assignedInventory(),
                workOrder,
                context.photos(),
                context.evidenceBySlot(),
                metadataByPhotoSlot,
                context.currentPhotoSlot(),
                context.currentPhotoId());
    }

    private static Map<String, Object> gpsWithinExpression() {
        return Map.of(
                "operator", "GPS_WITHIN",
                "left", "metadata.gps",
                "right", "workOrder.location",
                "params", Map.of("radiusMeters", 500));
    }

    private static Map<String, Object> timestampWithinExpression() {
        return Map.of(
                "operator", "TIMESTAMP_WITHIN",
                "left", "metadata.capturedAt",
                "right", "workOrder.scheduledWindow");
    }
}
