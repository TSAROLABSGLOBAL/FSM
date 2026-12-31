package com.wfm.integrated.seed;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Service profiles and task blueprints used by the PostgreSQL seed runner. */
public final class OperationalSeedData {

    static final String TENANT = "default";
    static final String FIBER_PROCESS_ID = "fiber_feasibility_check";
    static final int ORDER_COUNT = 10;

    static int orderCount() {
        return ORDER_COUNT;
    }

    private OperationalSeedData() {}

    record ServiceProfile(
            String lineTag,
            String displayType,
            String category,
            String serviceType,
            String serviceSubtype,
            String connectionType,
            String processId,
            String orderType,
            String descriptionTemplate) {}

    record TaskBlueprint(String taskDefinitionId, String bpmnTaskId, String name, List<String> requiredSkills) {}

    static ServiceProfile profileForOrder(int orderIndex) {
        return switch (orderIndex) {
            case 1 ->
                    new ServiceProfile(
                            "ROOF",
                            "Roofing",
                            "Roofing",
                            "Roofing",
                            "inspection_repair",
                            "AsphaltShingle",
                            "roofing_inspection_repair",
                            "roofing:inspection_repair",
                            "[Roofing] Inspection and minor repair - customer {n}");
            case 2 ->
                    new ServiceProfile(
                            "ROOF",
                            "Roofing",
                            "Roofing",
                            "Roofing",
                            "emergency_leak",
                            "EmergencyWaterIntrusion",
                            "roofing_emergency_leak",
                            "roofing:emergency_leak",
                            "[Roofing] Emergency leak response - customer {n}");
            case 3 ->
                    new ServiceProfile(
                            "AUTO",
                            "Auto/Collision",
                            "Automotive",
                            "Collision",
                            "body_repair",
                            "BodyPanelRepair",
                            "auto_collision_body_repair",
                            "collision:body_repair",
                            "[Auto / Collision] Body repair with manager approval - customer {n}");
            case 4 ->
                    new ServiceProfile(
                            "PLMB",
                            "Plumbing",
                            "Plumbing",
                            "Plumbing",
                            "service_repair",
                            "PipeLeakRepair",
                            "plumbing_service_repair",
                            "plumbing:service_repair",
                            "[Plumbing] Diagnosis, manager approval, repair, and leak verification - customer {n}");
            case 5 ->
                    new ServiceProfile(
                            "HVAC",
                            "HVAC",
                            "HVAC",
                            "HVAC",
                            "maintenance",
                            "PreventiveMaintenance",
                            "hvac_maintenance_cycle",
                            "hvac:maintenance",
                            "[HVAC] Preventive maintenance cycle - customer {n}");
            case 6 ->
                    new ServiceProfile(
                            "ELEC",
                            "Electrical",
                            "Electrical",
                            "Electrical",
                            "install_or_repair",
                            "CircuitRepair",
                            "electrical_install_repair",
                            "electrical:install_or_repair",
                            "[Electrical] Install or repair service - customer {n}");
            case 7 ->
                    new ServiceProfile(
                            "VET",
                            "Veterinary",
                            "Veterinary",
                            "Veterinary",
                            "wellness_visit",
                            "WellnessVisit",
                            "veterinary_wellness_visit",
                            "veterinary:wellness_visit",
                            "[Vet] Wellness visit and follow-up plan - customer {n}");
            default ->
                    new ServiceProfile(
                            "FIBR",
                            "Fiber",
                            "Broadband",
                            "Fiber",
                            "feasibility",
                            "FTTH",
                            FIBER_PROCESS_ID,
                            "fiber:feasibility",
                            "[Fiber / Demo] Feasibility and installation prep - customer {n}");
        };
    }

    static List<TaskBlueprint> blueprintsForProcess(String processId) {
        return switch (processId) {
            case "roofing_inspection_repair" ->
                    List.of(
                            bp(
                                    "roofing-inspection-intake",
                                    "Task_RoofInspection",
                                    "Perform Roof Inspection",
                                    List.of("Roofing", "Inspection")),
                            bp(
                                    "roofing-minor-repair",
                                    "Task_MinorRepair",
                                    "Complete Minor Repair",
                                    List.of("Roofing", "Repair")),
                            bp(
                                    "roofing-repair-qc",
                                    "Task_CloseInspectionRepair",
                                    "Quality Check and Close",
                                    List.of("Roofing", "Quality")));
            case "roofing_emergency_leak" ->
                    List.of(
                            bp(
                                    "roofing-emergency-triage",
                                    "Task_LeakTriage",
                                    "Emergency Leak Triage",
                                    List.of("Roofing", "EmergencyResponse")),
                            bp(
                                    "roofing-temporary-mitigation",
                                    "Task_LeakMitigation",
                                    "Temporary Leak Mitigation",
                                    List.of("Roofing", "LeakMitigation")),
                            bp(
                                    "roofing-emergency-followup",
                                    "Task_SchedulePermanentFix",
                                    "Schedule Permanent Fix",
                                    List.of("Roofing", "Planning")));
            case "auto_collision_body_repair" ->
                    List.of(
                            bp(
                                    "collision-intake-estimate",
                                    "Task_CollisionIntakeEstimate",
                                    "Collision Intake and Estimate",
                                    List.of("Collision", "Assessment")),
                            bp(
                                    "collision-manager-approval",
                                    "Task_CollisionManagerApproval",
                                    "Manager Approval for Estimate",
                                    List.of("Collision", "Supervision")),
                            bp(
                                    "collision-body-repair",
                                    "Task_CollisionBodyRepair",
                                    "Body Repair and Panel Alignment",
                                    List.of("Collision", "BodyWork")),
                            bp(
                                    "collision-refinish-qc",
                                    "Task_CollisionRefinishQC",
                                    "Refinish and Quality Check",
                                    List.of("Collision", "Paint", "Quality")));
            case "plumbing_service_repair" ->
                    List.of(
                            bp(
                                    "plumbing-intake-diagnosis",
                                    "Task_PlumbingIntakeDiagnosis",
                                    "Intake and Leak Diagnosis",
                                    List.of("Plumbing", "Diagnosis")),
                            bp(
                                    "plumbing-manager-approval",
                                    "Task_PlumbingManagerApproval",
                                    "Manager Approval to Proceed",
                                    List.of("Plumbing", "Supervision")),
                            bp(
                                    "plumbing-repair",
                                    "Task_PlumbingRepair",
                                    "Perform Plumbing Repair",
                                    List.of("Plumbing", "Repair")),
                            bp(
                                    "plumbing-pressure-test",
                                    "Task_PlumbingPressureTest",
                                    "Pressure Test and Verification",
                                    List.of("Plumbing", "Testing")));
            case "hvac_maintenance_cycle" ->
                    List.of(
                            bp(
                                    "hvac-system-inspection",
                                    "Task_HvacSystemInspection",
                                    "HVAC System Inspection",
                                    List.of("HVAC", "Inspection")),
                            bp(
                                    "hvac-filter-coil-service",
                                    "Task_HvacFilterCoilService",
                                    "Filter and Coil Service",
                                    List.of("HVAC", "Maintenance")),
                            bp(
                                    "hvac-performance-validation",
                                    "Task_HvacPerformanceValidation",
                                    "Performance Validation",
                                    List.of("HVAC", "Testing")));
            case "electrical_install_repair" ->
                    List.of(
                            bp(
                                    "electrical-safety-assessment",
                                    "Task_ElectricalSafetyAssessment",
                                    "Safety Assessment",
                                    List.of("Electrical", "Safety")),
                            bp(
                                    "electrical-install-repair",
                                    "Task_ElectricalInstallRepair",
                                    "Install or Repair Electrical Components",
                                    List.of("Electrical", "Installation", "Repair")),
                            bp(
                                    "electrical-load-test",
                                    "Task_ElectricalLoadTest",
                                    "Load Test and Compliance Check",
                                    List.of("Electrical", "Testing")));
            case "veterinary_wellness_visit" ->
                    List.of(
                            bp(
                                    "vet-intake-triage",
                                    "Task_VetIntakeTriage",
                                    "Pet Intake and Triage",
                                    List.of("Veterinary", "Triage")),
                            bp(
                                    "vet-exam-treatment",
                                    "Task_VetExamTreatment",
                                    "Exam and Preventive Treatment",
                                    List.of("Veterinary", "ClinicalCare")),
                            bp(
                                    "vet-followup-plan",
                                    "Task_VetFollowupPlan",
                                    "Follow-up Plan and Owner Guidance",
                                    List.of("Veterinary", "Planning")));
            case FIBER_PROCESS_ID ->
                    List.of(
                            bp(
                                    "feasibility-step-1",
                                    "Task_1",
                                    "Feasibility & site survey",
                                    List.of("Fiber", "Installation")),
                            bp(
                                    "feasibility-step-2",
                                    "Task_2",
                                    "Drop fiber & splice",
                                    List.of("Fiber", "Splicing")),
                            bp(
                                    "feasibility-step-3",
                                    "Task_3",
                                    "ONT install & activation",
                                    List.of("Fiber", "QA")));
            default -> List.of();
        };
    }

    static Map<String, Object> buildPayload(ServiceProfile profile, int orderIndex, double lat, double lng) {
        String externalId = externalId(profile, orderIndex);
        Map<String, Object> service = new LinkedHashMap<>();
        service.put("id", "service-" + orderIndex);
        service.put("category", profile.category());
        service.put("serviceType", profile.serviceType());
        service.put("serviceSubtype", profile.serviceSubtype());
        service.put(
                "serviceSpecification",
                Map.of("id", "123", "name", "FiberBroadband", "version", "1.0"));
        service.put(
                "serviceCharacteristic",
                List.of(
                        Map.of(
                                "name",
                                "ConnectionType",
                                "value",
                                profile.connectionType(),
                                "valueType",
                                "string"),
                        Map.of(
                                "name",
                                "SplicingRequired",
                                "value",
                                "true",
                                "valueType",
                                "boolean")));
        service.put(
                "place",
                Map.of(
                        "item",
                        Map.of(
                                "id",
                                "loc-" + orderIndex,
                                "role",
                                "InstallationSite",
                                "street",
                                (100 + orderIndex) + " Main St",
                                "city",
                                "Chicago",
                                "postalCode",
                                "60601",
                                "country",
                                "USA",
                                "geographicLocation",
                                Map.of("SiteA", Map.of("latitude", lat, "longitude", lng)))));

        Map<String, Object> serviceOrderItem =
                Map.of(
                        "item",
                        Map.of(
                                "id",
                                "item-" + orderIndex,
                                "action",
                                "add",
                                "tag",
                                "Task-" + orderIndex,
                                "service",
                                service));

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("id", externalId);
        request.put("href", "http://api.wfm.com/orders/" + externalId);
        request.put("externalId", externalId);
        request.put("priority", orderIndex % 3 == 0 ? "high" : "medium");
        request.put("category", profile.category());
        request.put("state", "acknowledged");
        request.put(
                "description",
                profile.displayType() + " - " + profile.serviceSubtype() + " - job " + orderIndex);
        request.put("serviceOrderItem", serviceOrderItem);
        request.put(
                "relatedParty",
                Map.of(
                        "item",
                        Map.of(
                                "id",
                                "CUST-" + String.format("%04d", orderIndex),
                                "role",
                                "Customer",
                                "name",
                                "Customer " + orderIndex + " Name")));

        return Map.of("ServiceFeasibilityRequest", request);
    }

    static String externalId(ServiceProfile profile, int orderIndex) {
        return "WFM-" + profile.lineTag() + "-2025-" + String.format("%04d", orderIndex);
    }

    static List<String> progressiveTaskStatuses(int numTasks, int orderIndex) {
        if (numTasks <= 0) {
            return List.of();
        }
        int completedPrefix = orderIndex % numTasks;
        if (completedPrefix >= numTasks) {
            completedPrefix = numTasks - 1;
        }
        java.util.ArrayList<String> statuses = new java.util.ArrayList<>();
        for (int i = 0; i < completedPrefix; i++) {
            statuses.add("completed");
        }
        int remaining = numTasks - completedPrefix;
        if (remaining > 0) {
            String active =
                    switch (orderIndex % 3) {
                        case 0 -> "in_progress";
                        case 1 -> "assigned";
                        default -> "pending";
                    };
            statuses.add(active);
            for (int i = 1; i < remaining; i++) {
                statuses.add("pending");
            }
        }
        return statuses;
    }

    static String orderStatusFromTasks(List<String> taskStatuses) {
        if (taskStatuses.isEmpty()) {
            return "pending";
        }
        boolean allCompleted = taskStatuses.stream().allMatch("completed"::equals);
        if (allCompleted) {
            return "completed";
        }
        boolean anyActive =
                taskStatuses.stream()
                        .anyMatch(s -> "completed".equals(s) || "in_progress".equals(s) || "assigned".equals(s));
        return anyActive ? "in_progress" : "pending";
    }

    static List<Map<String, Object>> processRules() {
        return List.of(
                rule("Roofing Inspection Mapping", "roofing:inspection_repair", "roofing_inspection_repair"),
                rule("Roofing Emergency Leak Mapping", "roofing:emergency_leak", "roofing_emergency_leak"),
                rule("Auto Collision Body Repair Mapping", "collision:body_repair", "auto_collision_body_repair"),
                rule("Plumbing Service Repair Mapping", "plumbing:service_repair", "plumbing_service_repair"),
                rule("HVAC Maintenance Mapping", "hvac:maintenance", "hvac_maintenance_cycle"),
                rule("Electrical Install or Repair Mapping", "electrical:install_or_repair", "electrical_install_repair"),
                rule("Veterinary Wellness Visit Mapping", "veterinary:wellness_visit", "veterinary_wellness_visit"),
                rule("Fiber Feasibility Mapping", "fiber:feasibility", FIBER_PROCESS_ID));
    }

    private static Map<String, Object> rule(String name, String orderType, String processTemplateId) {
        return Map.of(
                "name",
                name,
                "order_type",
                orderType,
                "process_template_id",
                processTemplateId,
                "description",
                "Seed mapping for " + orderType,
                "is_active",
                true,
                "tenant_id",
                TENANT);
    }

    /** Maps for {@link com.wfm.integrated.process.service.PredefinedTemplateTasks} fallback. */
    public static List<Map<String, Object>> runtimeBlueprintMaps(String processId) {
        List<Map<String, Object>> seeded =
                blueprintsForProcess(processId).stream().map(OperationalSeedData::toRuntimeMap).toList();
        if (!seeded.isEmpty()) {
            return seeded;
        }
        return TelecomSeedData.runtimeBlueprintMaps(processId);
    }

    private static Map<String, Object> toRuntimeMap(TaskBlueprint bp) {
        return Map.of(
                "task_definition_id",
                bp.taskDefinitionId(),
                "bpmn_task_id",
                bp.bpmnTaskId(),
                "name",
                bp.name(),
                "task_type",
                "userTask",
                "priority",
                "medium",
                "required_skills",
                bp.requiredSkills(),
                "estimated_duration_minutes",
                60);
    }

    private static TaskBlueprint bp(
            String taskDefinitionId, String bpmnTaskId, String name, List<String> skills) {
        return new TaskBlueprint(taskDefinitionId, bpmnTaskId, name, skills);
    }
}
