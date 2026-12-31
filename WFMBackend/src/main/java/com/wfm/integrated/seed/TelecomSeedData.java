package com.wfm.integrated.seed;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Telecom service profiles and task blueprints used by the PostgreSQL seed runner. */
public final class TelecomSeedData {

    static final String TENANT = OperationalSeedData.TENANT;
    static final String FIBER_PROCESS_ID = "fiber_feasibility_check";
    static final String ACTIVITY_ROUTED_PROCESS_ID = "fsm_activity_routed";
    static final String EQUIPMENT_REPLACEMENT_PROCESS_ID = "fiber_equipment_replacement";
    static final int ORDER_COUNT = 18;
    static final int DEMO_FIBER_ORDER_INDEX = 8;

    private static final String BLUEPRINT_FEASIBILITY_DEMO = "fiber_feasibility_demo";
    private static final String BLUEPRINT_FEASIBILITY = "telecom_feasibility";
    private static final String BLUEPRINT_INSTALL = "telecom_install";
    private static final String BLUEPRINT_MAINTENANCE = "telecom_maintenance";
    private static final String BLUEPRINT_EQUIPMENT = "telecom_equipment_replacement";

    private TelecomSeedData() {}

    record ServiceProfile(
            String lineTag,
            String displayType,
            String category,
            String serviceType,
            String serviceSubtype,
            String connectionType,
            String specificationName,
            String processId,
            String orderType,
            String requestType,
            String blueprintKey,
            String descriptionTemplate,
            String street,
            boolean splicingRequired) {}

    record TaskBlueprint(String taskDefinitionId, String bpmnTaskId, String name, List<String> requiredSkills) {}

    static int orderCount() {
        return ORDER_COUNT;
    }

    static ServiceProfile profileForOrder(int orderIndex) {
        List<ServiceProfile> profiles = telecomProfiles();
        int idx = Math.floorMod(orderIndex - 1, profiles.size());
        return profiles.get(idx);
    }

    static List<ServiceProfile> telecomProfiles() {
        return List.of(
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "feasibility",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:feasibility",
                        "feasibility",
                        BLUEPRINT_FEASIBILITY,
                        "[Fiber] FTTH feasibility and site survey - customer {n}",
                        "233 S Wacker Dr",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "installation",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:installation",
                        "new_install",
                        BLUEPRINT_INSTALL,
                        "[Fiber] New FTTH installation and activation - customer {n}",
                        "401 N Michigan Ave",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "maintenance",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:maintenance",
                        "maintenance",
                        BLUEPRINT_MAINTENANCE,
                        "[Fiber] Broadband outage diagnosis and restore - customer {n}",
                        "150 N Riverside Plaza",
                        true),
                profile(
                        "EQRP",
                        "Fiber",
                        "OntCpeFailure",
                        "Fiber",
                        "replacement",
                        "FTTH",
                        "OntCpeReplacement",
                        EQUIPMENT_REPLACEMENT_PROCESS_ID,
                        "fiber:equipment_replacement",
                        "replacement",
                        BLUEPRINT_EQUIPMENT,
                        "[Fiber] ONT / CPE equipment replacement - customer {n}",
                        "875 N Michigan Ave",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "feasibility",
                        "EnterpriseFiber",
                        "EnterpriseFiber",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:feasibility",
                        "feasibility",
                        BLUEPRINT_FEASIBILITY,
                        "[Fiber] Enterprise fiber feasibility for office build - customer {n}",
                        "200 E Randolph St",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "installation",
                        "GPON",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:installation",
                        "new_install",
                        BLUEPRINT_INSTALL,
                        "[Fiber] GPON drop installation - customer {n}",
                        "600 W Chicago Ave",
                        true),
                profile(
                        "COAX",
                        "Coax",
                        "Broadband",
                        "Coax",
                        "repair",
                        "HFC",
                        "CoaxBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:maintenance",
                        "maintenance",
                        BLUEPRINT_MAINTENANCE,
                        "[Coax] HFC last-mile repair and signal restore - customer {n}",
                        "1200 S Indiana Ave",
                        false),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "feasibility",
                        "FTTH",
                        "FiberBroadband",
                        FIBER_PROCESS_ID,
                        "fiber:feasibility",
                        "feasibility",
                        BLUEPRINT_FEASIBILITY_DEMO,
                        "[Fiber / Demo] Feasibility and installation prep - customer {n}",
                        "108 Main St",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "feasibility",
                        "FTTH",
                        "FiberBroadband",
                        FIBER_PROCESS_ID,
                        "fiber:feasibility",
                        "feasibility",
                        BLUEPRINT_FEASIBILITY_DEMO,
                        "[Fiber / Demo] Feasibility and installation prep - customer {n}",
                        "233 E Wacker Dr",
                        true),
                profile(
                        "WLES",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "feasibility",
                        "FTTH",
                        "FiberBroadband",
                        FIBER_PROCESS_ID,
                        "fiber:feasibility",
                        "feasibility",
                        BLUEPRINT_FEASIBILITY_DEMO,
                        "[Fiber / Demo] Feasibility and installation prep - customer {n}",
                        "55 E Monroe St",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "installation",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:installation",
                        "new_install",
                        BLUEPRINT_INSTALL,
                        "[Fiber] FTTH reconnect after customer move - customer {n}",
                        "350 W Hubbard St",
                        true),
                profile(
                        "EQRP",
                        "Fiber",
                        "OntCpeFailure",
                        "Fiber",
                        "ont",
                        "FTTH",
                        "OntCpeReplacement",
                        EQUIPMENT_REPLACEMENT_PROCESS_ID,
                        "fiber:equipment_replacement",
                        "replacement",
                        BLUEPRINT_EQUIPMENT,
                        "[Fiber] ONT swap and CPE upgrade - customer {n}",
                        "500 W Madison St",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "feasibility",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:feasibility",
                        "feasibility",
                        BLUEPRINT_FEASIBILITY,
                        "[Fiber] Network expansion site survey - customer {n}",
                        "1 E Upper Wacker Dr",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "repair",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:maintenance",
                        "maintenance",
                        BLUEPRINT_MAINTENANCE,
                        "[Fiber] Emergency fiber-cut restoration - customer {n}",
                        "800 S Wells St",
                        true),
                profile(
                        "BBND",
                        "Broadband",
                        "Broadband",
                        "Broadband",
                        "installation",
                        "FTTH",
                        "BusinessBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:installation",
                        "new_install",
                        BLUEPRINT_INSTALL,
                        "[Broadband] Business broadband install - customer {n}",
                        "333 W Wacker Dr",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "maintenance",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:maintenance",
                        "maintenance",
                        BLUEPRINT_MAINTENANCE,
                        "[Fiber] Drop cable replacement - customer {n}",
                        "215 W Ohio St",
                        true),
                profile(
                        "FIBR",
                        "Fiber",
                        "Broadband",
                        "Fiber",
                        "installation",
                        "GPON",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:installation",
                        "new_install",
                        BLUEPRINT_INSTALL,
                        "[Fiber] PON port activation for new service - customer {n}",
                        "737 N Michigan Ave",
                        true),
                profile(
                        "BBND",
                        "Broadband",
                        "Broadband",
                        "Broadband",
                        "repair",
                        "FTTH",
                        "FiberBroadband",
                        ACTIVITY_ROUTED_PROCESS_ID,
                        "fiber:maintenance",
                        "maintenance",
                        BLUEPRINT_MAINTENANCE,
                        "[Broadband] Trouble ticket: loss of signal - customer {n}",
                        "190 S LaSalle St",
                        true));
    }

    static List<TaskBlueprint> blueprintsForProcess(String processId) {
        return switch (processId) {
            case FIBER_PROCESS_ID, BLUEPRINT_FEASIBILITY_DEMO -> fiberFeasibilityDemoBlueprints();
            case ACTIVITY_ROUTED_PROCESS_ID, BLUEPRINT_INSTALL -> telecomInstallBlueprints();
            case BLUEPRINT_FEASIBILITY -> telecomFeasibilityBlueprints();
            case BLUEPRINT_MAINTENANCE -> telecomMaintenanceBlueprints();
            case EQUIPMENT_REPLACEMENT_PROCESS_ID, BLUEPRINT_EQUIPMENT -> telecomEquipmentBlueprints();
            default -> List.of();
        };
    }

    static List<TaskBlueprint> blueprintsForProfile(ServiceProfile profile) {
        return blueprintsForProcess(profile.blueprintKey());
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
                Map.of("id", "123", "name", profile.specificationName(), "version", "1.0"));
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
                                Boolean.toString(profile.splicingRequired()),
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
                                profile.street(),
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
        request.put("requestType", profile.requestType());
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

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestType", profile.requestType());
        payload.put("ServiceFeasibilityRequest", request);
        return payload;
    }

    static String externalId(ServiceProfile profile, int orderIndex) {
        return "WFM-" + profile.lineTag() + "-2025-" + String.format("%04d", orderIndex);
    }

    static List<Map<String, Object>> processRules() {
        return List.of(
                rule("Fiber Feasibility Mapping", "fiber:feasibility", ACTIVITY_ROUTED_PROCESS_ID),
                rule("Fiber Installation Mapping", "fiber:installation", ACTIVITY_ROUTED_PROCESS_ID),
                rule("Fiber Maintenance Mapping", "fiber:maintenance", ACTIVITY_ROUTED_PROCESS_ID),
                rule(
                        "Fiber Equipment Replacement Mapping",
                        "fiber:equipment_replacement",
                        EQUIPMENT_REPLACEMENT_PROCESS_ID));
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

    static List<Map<String, Object>> runtimeBlueprintMaps(String processId) {
        return blueprintsForProcess(processId).stream().map(TelecomSeedData::toRuntimeMap).toList();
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

    private static List<TaskBlueprint> fiberFeasibilityDemoBlueprints() {
        return List.of(
                bp(
                        "feasibility-step-1",
                        "Task_1",
                        "Feasibility & site survey",
                        List.of("Fiber", "Installation")),
                bp("feasibility-step-2", "Task_2", "Drop fiber & splice", List.of("Fiber", "Splicing")),
                bp("feasibility-step-3", "Task_3", "ONT install & activation", List.of("Fiber", "QA")));
    }

    private static List<TaskBlueprint> telecomFeasibilityBlueprints() {
        return List.of(
                bp(
                        "feas-site-survey",
                        "feas_site_survey",
                        "Site survey / access check",
                        List.of("field_engineer", "Fiber")),
                bp(
                        "feas-civil",
                        "feas_civil",
                        "Civil / wayleave assessment",
                        List.of("civil_engineer", "Fiber")),
                bp(
                        "feas-network",
                        "feas_network",
                        "Technical / network feasibility",
                        List.of("network_planner", "Fiber")),
                bp(
                        "feas-approval",
                        "feas_approval",
                        "Feasibility approval",
                        List.of("planning_manager")));
    }

    private static List<TaskBlueprint> telecomInstallBlueprints() {
        return List.of(
                bp(
                        "install-design",
                        "install_design",
                        "Design and network plan",
                        List.of("network_planner", "Fiber")),
                bp(
                        "install-bom-assets",
                        "install_bom_assets",
                        "BOM and asset reservation",
                        List.of("inventory_coordinator")),
                bp(
                        "install-field",
                        "install_field",
                        "Field install and activation",
                        List.of("field_technician", "Fiber", "Installation")),
                bp(
                        "install-photos",
                        "install_photos",
                        "Capture photos and job details",
                        List.of("field_technician")),
                bp(
                        "fiber-acceptance-test",
                        "fiber_acceptance_test",
                        "Fiber acceptance test",
                        List.of("field_technician", "QA")));
    }

    private static List<TaskBlueprint> telecomMaintenanceBlueprints() {
        return List.of(
                bp(
                        "maint-diagnose",
                        "maint_diagnose",
                        "Diagnose and repair",
                        List.of("field_technician", "Repair")),
                bp(
                        "maint-approval",
                        "maint_approval",
                        "Maintenance closure approval",
                        List.of("supervisor")));
    }

    private static List<TaskBlueprint> telecomEquipmentBlueprints() {
        return List.of(
                bp(
                        "verify-equipment",
                        "verify_equipment",
                        "Verify equipment",
                        List.of("field_technician", "Fiber")),
                bp(
                        "fault-diagnosis",
                        "fault_diagnosis",
                        "Fault diagnosis",
                        List.of("field_technician", "Repair")),
                bp(
                        "replace-equipment",
                        "replace_equipment",
                        "Replace equipment",
                        List.of("field_technician", "Installation")),
                bp("test-service", "test_service", "Test service", List.of("field_technician", "QA")),
                bp(
                        "capture-evidence",
                        "capture_evidence",
                        "Capture after evidence",
                        List.of("field_technician")));
    }

    private static ServiceProfile profile(
            String lineTag,
            String displayType,
            String category,
            String serviceType,
            String serviceSubtype,
            String connectionType,
            String specificationName,
            String processId,
            String orderType,
            String requestType,
            String blueprintKey,
            String descriptionTemplate,
            String street,
            boolean splicingRequired) {
        return new ServiceProfile(
                lineTag,
                displayType,
                category,
                serviceType,
                serviceSubtype,
                connectionType,
                specificationName,
                processId,
                orderType,
                requestType,
                blueprintKey,
                descriptionTemplate,
                street,
                splicingRequired);
    }

    private static TaskBlueprint bp(
            String taskDefinitionId, String bpmnTaskId, String name, List<String> skills) {
        return new TaskBlueprint(taskDefinitionId, bpmnTaskId, name, skills);
    }
}
