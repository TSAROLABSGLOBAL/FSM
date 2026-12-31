package com.wfm.integrated.seed;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderSpringRepository;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduler.repository.JobSpringRepository;
import com.wfm.integrated.seed.domain.ProcessRuleDocument;
import com.wfm.integrated.seed.domain.ProcessRuleSpringRepository;
import com.wfm.integrated.seed.OperationalSeedData.ServiceProfile;
import com.wfm.integrated.seed.OperationalSeedData.TaskBlueprint;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.domain.VendorDocument;
import com.wfm.integrated.vendor.repository.LeadSpringRepository;
import com.wfm.integrated.vendor.repository.TechnicianSpringRepository;
import com.wfm.integrated.vendor.repository.VendorSpringRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Inserts local dev sample data into PostgreSQL (vendors, technicians, orders, processes, tasks). */
@Service
public class OperationalSeedService {

    private static final Logger log = LoggerFactory.getLogger(OperationalSeedService.class);
    private static final String TENANT = OperationalSeedData.TENANT;

    private final OrderSpringRepository orderRepository;
    private final ProcessInstanceRepository processInstanceRepository;
    private final TaskInstanceRepository taskInstanceRepository;
    private final VendorSpringRepository vendorRepository;
    private final TechnicianSpringRepository technicianRepository;
    private final LeadSpringRepository leadRepository;
    private final JobSpringRepository jobRepository;
    private final ProcessRuleSpringRepository processRuleRepository;
    private final SeedProperties seedProperties;
    private final JdbcTemplate jdbcTemplate;

    public OperationalSeedService(
            OrderSpringRepository orderRepository,
            ProcessInstanceRepository processInstanceRepository,
            TaskInstanceRepository taskInstanceRepository,
            VendorSpringRepository vendorRepository,
            TechnicianSpringRepository technicianRepository,
            LeadSpringRepository leadRepository,
            JobSpringRepository jobRepository,
            ProcessRuleSpringRepository processRuleRepository,
            SeedProperties seedProperties,
            JdbcTemplate jdbcTemplate) {
        this.orderRepository = orderRepository;
        this.processInstanceRepository = processInstanceRepository;
        this.taskInstanceRepository = taskInstanceRepository;
        this.vendorRepository = vendorRepository;
        this.technicianRepository = technicianRepository;
        this.leadRepository = leadRepository;
        this.jobRepository = jobRepository;
        this.processRuleRepository = processRuleRepository;
        this.seedProperties = seedProperties;
        this.jdbcTemplate = jdbcTemplate;
    }

    public void seedIfNeeded() {
        long orderCount = orderRepository.count();
        if (orderCount > 0 && seedProperties.skipIfPopulated() && !seedProperties.force()) {
            log.info("Skipping seed: {} orders already present (set SEED_FORCE=true to re-seed)", orderCount);
            return;
        }
        runSeed();
    }

    @Transactional
    public void runSeed() {
        log.info("Clearing operational tables...");
        // CRM link tables FK to orders — clear before order wipe (SEED_FORCE re-runs).
        jdbcTemplate.execute("DELETE FROM crm_integration_events");
        jdbcTemplate.execute("DELETE FROM crm_appointment_links");
        jdbcTemplate.execute("DELETE FROM crm_trouble_ticket_links");
        jdbcTemplate.execute("DELETE FROM crm_work_order_links");
        taskInstanceRepository.deleteAllInBatch();
        processInstanceRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        leadRepository.deleteAllInBatch();
        technicianRepository.deleteAllInBatch();
        vendorRepository.deleteAllInBatch();
        jobRepository.deleteAllInBatch();
        processRuleRepository.deleteAllInBatch();

        Instant now = Instant.now();
        SeedDataset dataset = seedProperties.resolvedDataset();
        log.info("Seeding operational dataset {}", dataset.configValue());
        List<TechnicianDocument> technicians =
                dataset == SeedDataset.TELECOM ? seedTelecom(now) : seedAll(now);
        writeCredentialsCsv(technicians);

        log.info(
                "Seed complete (dataset={}): vendors={}, technicians={}, orders={}, process_instances={},"
                        + " task_instances={}, process_rules={}",
                dataset.configValue(),
                vendorRepository.count(),
                technicianRepository.count(),
                orderRepository.count(),
                processInstanceRepository.count(),
                taskInstanceRepository.count(),
                processRuleRepository.count());
    }

    private List<TechnicianDocument> seedAll(Instant now) {
        seedProcessRules(OperationalSeedData.processRules(), now);
        List<VendorDocument> vendors =
                seedVendors(now, List.of("Fiber", "Installation", "Repair", "Roofing", "Plumbing", "HVAC"));
        List<TechnicianDocument> technicians = seedTechnicians(vendors, now);
        seedOrdersProcessesAndTasks(technicians, now);
        return technicians;
    }

    private List<TechnicianDocument> seedTelecom(Instant now) {
        seedProcessRules(TelecomSeedData.processRules(), now);
        List<VendorDocument> vendors =
                seedVendors(now, List.of("Fiber", "Installation", "Repair", "Coax", "Wireless", "Splicing"));
        List<TechnicianDocument> technicians = seedTechnicians(vendors, now);
        seedTelecomOrdersProcessesAndTasks(technicians, now);
        deleteTasksWithoutWorkOrders();
        assignJordanTelecomTasks(technicians, now);
        return technicians;
    }

    private void seedProcessRules(List<Map<String, Object>> rules, Instant now) {
        for (Map<String, Object> rule : rules) {
            ProcessRuleDocument doc = new ProcessRuleDocument();
            doc.setId(IdGenerator.newId());
            doc.setName(String.valueOf(rule.get("name")));
            doc.setOrderType(stringOrNull(rule.get("order_type")));
            doc.setProcessTemplateId(stringOrNull(rule.get("process_template_id")));
            Object metadata = rule.get("metadata");
            if (metadata instanceof Map<?, ?> m) {
                @SuppressWarnings("unchecked")
                Map<String, Object> meta = (Map<String, Object>) m;
                doc.setMetadata(new HashMap<>(meta));
            }
            doc.setCreatedAt(now);
            doc.setUpdatedAt(now);
            processRuleRepository.save(doc);
        }
    }

    private List<VendorDocument> seedVendors(Instant now, List<String> capabilities) {
        List<VendorDocument> vendors = new ArrayList<>();
        String[][] specs = {
            {"Acme Field Services", "Fiber and coax installation", "contact@acme-wfm.local"},
            {"Metro Connect LLC", "Enterprise fiber builds", "ops@metroconnect.local"}
        };
        for (String[] spec : specs) {
            VendorDocument v = new VendorDocument();
            v.setId(IdGenerator.newId());
            v.setName(spec[0]);
            v.setDescription(spec[1]);
            v.setContactEmail(spec[2]);
            v.setContactPhone("+1-555-0100");
            v.setAddress("100 Main St, Chicago, IL");
            v.setTenantId(TENANT);
            v.setStatus("active");
            v.setCapabilities(capabilities);
            v.setServiceAreas(List.of("Chicago", "Midwest"));
            v.setCreatedAt(now);
            v.setUpdatedAt(now);
            vendors.add(vendorRepository.save(v));
        }
        return vendors;
    }

    private List<TechnicianDocument> seedTechnicians(List<VendorDocument> vendors, Instant now) {
        List<TechnicianDocument> technicians = new ArrayList<>();
        // Skills must cover CRM Broadband extraction ({serviceType}_knowledge → Install_knowledge /
        // Activate_knowledge) plus legacy Fiber/Installation blueprints for seeded OSM orders.
        record SeedTech(String name, String email, List<String> skills) {}
        // Domain skills + BPMN role ids from fsm_activity_routed (hard skill match on auto-assign).
        // Multiple network_planner techs so Design / feasibility planning tasks have a pool.
        List<SeedTech> people = List.of(
                new SeedTech(
                        "Jordan Hayes",
                        "jordan.hayes@wfm.local",
                        List.of(
                                "Fiber",
                                "Installation",
                                "Install_knowledge",
                                "Activate_knowledge",
                                "field_technician",
                                "field_engineer")),
                new SeedTech(
                        "Mei Lin",
                        "mei.lin@wfm.local",
                        List.of("Splicing", "Fiber", "civil_engineer")),
                new SeedTech(
                        "Emily Foster",
                        "emily.foster@wfm.local",
                        List.of("Repair", "Coax", "quality_auditor")),
                new SeedTech(
                        "Luis Ramirez",
                        "luis.ramirez@wfm.local",
                        List.of("Fiber", "QA", "Install_knowledge", "inventory_coordinator")),
                new SeedTech(
                        "Hannah Keller",
                        "hannah.keller@wfm.local",
                        List.of(
                                "Installation",
                                "Fiber",
                                "Activate_knowledge",
                                "network_planner",
                                "planning_manager")),
                new SeedTech(
                        "Priya Sharma",
                        "priya.sharma@wfm.local",
                        List.of(
                                "Fiber",
                                "Installation",
                                "network_planner",
                                "planning_manager")),
                new SeedTech(
                        "Marcus Chen",
                        "marcus.chen@wfm.local",
                        List.of("Fiber", "network_planner", "Activate_knowledge")),
                new SeedTech(
                        "Tyler Anderson",
                        "tyler.anderson@wfm.local",
                        List.of("Repair", "Wireless", "supervisor")));
        int[] vendorCounts = new int[vendors.size()];
        for (int idx = 0; idx < people.size(); idx++) {
            SeedTech person = people.get(idx);
            VendorDocument vendor = vendors.get(idx % vendors.size());
            vendorCounts[idx % vendors.size()]++;
            TechnicianDocument t = new TechnicianDocument();
            t.setId(IdGenerator.newId());
            t.setName(person.name());
            t.setEmail(person.email());
            t.setPhone("+1-312-555-" + String.format("%04d", idx));
            t.setVendorId(vendor.getId());
            t.setTenantId(TENANT);
            t.setSkills(person.skills());
            t.setStatus("active");
            t.setExperienceYears(3 + idx);
            t.setMaxConcurrentTasks(5);
            t.setCurrentTaskCount(0);
            t.setLocation(
                    Map.of(
                            "lat",
                            41.88 + idx * 0.01,
                            "lng",
                            -87.63 - idx * 0.01,
                            "address",
                            "Job site " + (idx + 1) + ", Chicago, IL"));
            t.setAvailability(Map.of("type", "full-time"));
            t.setCreatedAt(now);
            t.setUpdatedAt(now);
            technicians.add(technicianRepository.save(t));
        }
        for (int v = 0; v < vendors.size(); v++) {
            VendorDocument vendor = vendors.get(v);
            vendor.setTechnicianCount(vendorCounts[v]);
            vendor.setLeadCount(0);
            vendorRepository.save(vendor);
        }
        return technicians;
    }

    private void seedOrdersProcessesAndTasks(List<TechnicianDocument> technicians, Instant now) {
        for (int orderIndex = 1; orderIndex <= OperationalSeedData.orderCount(); orderIndex++) {
            ServiceProfile profile = OperationalSeedData.profileForOrder(orderIndex);
            String externalId = OperationalSeedData.externalId(profile, orderIndex);
            double lat = 41.88 + orderIndex * 0.008;
            double lng = -87.63 - orderIndex * 0.008;

            String orderId = IdGenerator.newId();
            Map<String, Object> payload = OperationalSeedData.buildPayload(profile, orderIndex, lat, lng);

            List<TaskBlueprint> blueprints = OperationalSeedData.blueprintsForProcess(profile.processId());
            List<String> taskStatuses = OperationalSeedData.progressiveTaskStatuses(blueprints.size(), orderIndex);
            String orderStatus = OperationalSeedData.orderStatusFromTasks(taskStatuses);

            OrderDocument order = new OrderDocument();
            order.setId(orderId);
            order.setTenantId(TENANT);
            order.setExternalId(externalId);
            order.setSource("OSM");
            order.setStatus(orderStatus);
            order.setPriority(orderIndex % 3 == 0 ? "high" : "medium");
            order.setDescription(profile.descriptionTemplate().replace("{n}", String.valueOf(orderIndex)));
            order.setCustomerId("CUST-" + String.format("%04d", orderIndex));
            order.setPayload(payload);
            order.setPayloadType("JSON");
            order.setCreatedAt(now.minusSeconds(3600L * orderIndex));
            order.setUpdatedAt(now);

            String processId = IdGenerator.newId();
            ProcessInstanceDocument process = new ProcessInstanceDocument();
            process.setId(processId);
            process.setTenantId(TENANT);
            process.setProcessId(profile.processId());
            process.setOrderId(orderId);
            process.setExternalOrderId(externalId);
            process.setStatus("completed".equals(orderStatus) ? "completed" : "in_progress");
            process.setPriority(order.getPriority());
            process.setStartedAt(now.minusSeconds(1800L * orderIndex));
            process.setCreatedAt(now);
            process.setUpdatedAt(now);

            List<String> taskIds = new ArrayList<>();
            List<TaskInstanceDocument> tasks = new ArrayList<>();
            int completed = 0;
            for (int t = 0; t < blueprints.size(); t++) {
                TaskBlueprint blueprint = blueprints.get(t);
                String taskStatus = taskStatuses.get(t);
                String taskId = IdGenerator.newId();
                TechnicianDocument tech = technicians.get((orderIndex + t) % technicians.size());

                TaskInstanceDocument task = new TaskInstanceDocument();
                task.setId(taskId);
                task.setTenantId(TENANT);
                task.setTaskDefinitionId(blueprint.taskDefinitionId());
                task.setProcessInstanceId(processId);
                task.setBpmnTaskId(blueprint.bpmnTaskId());
                task.setName(blueprint.name());
                task.setProcessDefinitionKey(profile.processId());
                task.setOrderId(orderId);
                task.setRequiredSkills(blueprint.requiredSkills());
                task.setStatus(taskStatus);
                if (!"pending".equals(taskStatus)) {
                    task.setAssignedTechnicianId(tech.getId());
                }
                Map<String, Object> taskLocation =
                        Map.of(
                                "lat",
                                lat,
                                "lng",
                                lng,
                                "city",
                                "Chicago",
                                "address",
                                externalId + " — " + blueprint.name() + ", Chicago, IL");
                task.setLocation(taskLocation);
                task.setInputData(
                        Map.of(
                                "service_type",
                                profile.serviceType(),
                                "external_order_id",
                                externalId,
                                "location",
                                taskLocation));
                task.setCreatedAt(now);
                task.setUpdatedAt(now);
                tasks.add(task);
                taskIds.add(taskId);
                if ("completed".equals(taskStatus)) {
                    completed++;
                }
            }

            process.setTasks(taskIds);
            order.setProcesses(List.of(processId));
            order.setTotalTasks(blueprints.size());
            order.setCompletedTasks(completed);

            orderRepository.save(order);
            processInstanceRepository.save(process);
            taskInstanceRepository.saveAll(tasks);

            log.debug(
                    "Seeded order {} ({}) process {} with {} tasks",
                    externalId,
                    profile.serviceType(),
                    profile.processId(),
                    blueprints.size());
        }
    }

    private void seedTelecomOrdersProcessesAndTasks(List<TechnicianDocument> technicians, Instant now) {
        for (int orderIndex = 1; orderIndex <= TelecomSeedData.orderCount(); orderIndex++) {
            TelecomSeedData.ServiceProfile profile = TelecomSeedData.profileForOrder(orderIndex);
            String externalId = TelecomSeedData.externalId(profile, orderIndex);
            double lat = 41.88 + orderIndex * 0.008;
            double lng = -87.63 - orderIndex * 0.008;

            String orderId = IdGenerator.newId();
            Map<String, Object> payload = TelecomSeedData.buildPayload(profile, orderIndex, lat, lng);

            List<TelecomSeedData.TaskBlueprint> blueprints = TelecomSeedData.blueprintsForProfile(profile);
            List<String> taskStatuses = OperationalSeedData.progressiveTaskStatuses(blueprints.size(), orderIndex);
            String orderStatus = OperationalSeedData.orderStatusFromTasks(taskStatuses);

            OrderDocument order = new OrderDocument();
            order.setId(orderId);
            order.setTenantId(TENANT);
            order.setExternalId(externalId);
            order.setSource("OSM");
            order.setStatus(orderStatus);
            order.setPriority(orderIndex % 3 == 0 ? "high" : "medium");
            order.setDescription(profile.descriptionTemplate().replace("{n}", String.valueOf(orderIndex)));
            order.setCustomerId("CUST-" + String.format("%04d", orderIndex));
            order.setPayload(payload);
            order.setPayloadType("JSON");
            order.setCreatedAt(now.minusSeconds(3600L * orderIndex));
            order.setUpdatedAt(now);

            String processId = IdGenerator.newId();
            ProcessInstanceDocument process = new ProcessInstanceDocument();
            process.setId(processId);
            process.setTenantId(TENANT);
            process.setProcessId(profile.processId());
            process.setOrderId(orderId);
            process.setExternalOrderId(externalId);
            process.setStatus("completed".equals(orderStatus) ? "completed" : "in_progress");
            process.setPriority(order.getPriority());
            process.setInputData(
                    Map.of(
                            "requestType",
                            profile.requestType(),
                            "order_id",
                            orderId,
                            "external_order_id",
                            externalId,
                            "payload",
                            payload));
            process.setStartedAt(now.minusSeconds(1800L * orderIndex));
            process.setCreatedAt(now);
            process.setUpdatedAt(now);

            List<String> taskIds = new ArrayList<>();
            List<TaskInstanceDocument> tasks = new ArrayList<>();
            int completed = 0;
            for (int t = 0; t < blueprints.size(); t++) {
                TelecomSeedData.TaskBlueprint blueprint = blueprints.get(t);
                String taskStatus = taskStatuses.get(t);
                String taskId = IdGenerator.newId();
                TechnicianDocument tech = technicians.get((orderIndex + t) % technicians.size());

                TaskInstanceDocument task = new TaskInstanceDocument();
                task.setId(taskId);
                task.setTenantId(TENANT);
                task.setTaskDefinitionId(blueprint.taskDefinitionId());
                task.setProcessInstanceId(processId);
                task.setBpmnTaskId(blueprint.bpmnTaskId());
                task.setName(blueprint.name());
                task.setProcessDefinitionKey(profile.processId());
                task.setOrderId(orderId);
                task.setRequiredSkills(blueprint.requiredSkills());
                task.setStatus(taskStatus);
                if (!"pending".equals(taskStatus)) {
                    task.setAssignedTechnicianId(tech.getId());
                }
                Map<String, Object> taskLocation =
                        Map.of(
                                "lat",
                                lat,
                                "lng",
                                lng,
                                "city",
                                "Chicago",
                                "address",
                                profile.street() + ", Chicago, IL — " + blueprint.name());
                task.setLocation(taskLocation);
                task.setInputData(
                        Map.of(
                                "service_type",
                                profile.serviceType(),
                                "external_order_id",
                                externalId,
                                "location",
                                taskLocation));
                task.setCreatedAt(now);
                task.setUpdatedAt(now);
                tasks.add(task);
                taskIds.add(taskId);
                if ("completed".equals(taskStatus)) {
                    completed++;
                }
            }

            process.setTasks(taskIds);
            order.setProcesses(List.of(processId));
            order.setTotalTasks(blueprints.size());
            order.setCompletedTasks(completed);

            orderRepository.save(order);
            processInstanceRepository.save(process);
            taskInstanceRepository.saveAll(tasks);

            log.debug(
                    "Seeded order {} ({}) process {} with {} tasks",
                    externalId,
                    profile.serviceType(),
                    profile.processId(),
                    blueprints.size());
        }
    }

    private void deleteTasksWithoutWorkOrders() {
        int removed =
                jdbcTemplate.update(
                        """
                        DELETE FROM task_instances t
                        WHERE t.order_id IS NULL
                           OR btrim(t.order_id) = ''
                           OR NOT EXISTS (SELECT 1 FROM orders o WHERE o.id = t.order_id)
                        """);
        if (removed > 0) {
            log.info("Removed {} task instance(s) that were not linked to a work order", removed);
        }
    }

    private void assignJordanTelecomTasks(List<TechnicianDocument> technicians, Instant now) {
        TechnicianDocument jordan =
                technicians.stream()
                        .filter(t -> "jordan.hayes@wfm.local".equalsIgnoreCase(t.getEmail()))
                        .findFirst()
                        .orElse(null);
        if (jordan == null) {
            log.warn("Jordan Hayes technician was not seeded; skipping telecom task assignment");
            return;
        }

        List<TaskInstanceDocument> allTasks = taskInstanceRepository.findAll();
        for (TaskInstanceDocument task : allTasks) {
            if (jordan.getId().equals(task.getAssignedTechnicianId())
                    && !"completed".equals(task.getStatus())) {
                task.setAssignedTechnicianId(null);
                if ("assigned".equals(task.getStatus()) || "in_progress".equals(task.getStatus())) {
                    task.setStatus("pending");
                }
                task.setUpdatedAt(now);
                taskInstanceRepository.save(task);
            }
        }

        List<String> demoTaskIds =
                List.of("feasibility-step-3", "install-field", "maint-diagnose", "replace-equipment");
        int assigned = 0;
        for (String taskDefinitionId : demoTaskIds) {
            TaskInstanceDocument task =
                    allTasks.stream()
                            .filter(t -> taskDefinitionId.equals(t.getTaskDefinitionId()))
                            .filter(t -> t.getOrderId() != null && !t.getOrderId().isBlank())
                            .filter(t -> !"completed".equals(t.getStatus()))
                            .sorted(
                                    (left, right) ->
                                            Boolean.compare(
                                                    isFiberDemoOrder(right), isFiberDemoOrder(left)))
                            .findFirst()
                            .orElse(null);
            if (task == null) {
                continue;
            }
            task.setAssignedTechnicianId(jordan.getId());
            if ("pending".equals(task.getStatus()) || "ready".equals(task.getStatus())) {
                task.setStatus("assigned");
            }
            task.setUpdatedAt(now);
            taskInstanceRepository.save(task);
            assigned++;
        }
        jordan.setCurrentTaskCount(assigned);
        jordan.setUpdatedAt(now);
        technicianRepository.save(jordan);
        log.info("Assigned {} telecom task(s) to {}", assigned, jordan.getEmail());
    }

    private static boolean isFiberDemoOrder(TaskInstanceDocument task) {
        Object externalId =
                task.getInputData() == null ? null : task.getInputData().get("external_order_id");
        return externalId != null && externalId.toString().startsWith("WFM-FIBR-");
    }

    private static String stringOrNull(Object value) {
        return value == null ? null : value.toString();
    }

    private void writeCredentialsCsv(List<TechnicianDocument> technicians) {
        Path path = Path.of(seedProperties.credentialsCsvPath());
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            StringBuilder csv = new StringBuilder("email,password,role\n");
            for (TechnicianDocument t : technicians) {
                csv.append(t.getEmail())
                        .append(',')
                        .append(seedProperties.technicianPassword())
                        .append(",technician\n");
            }
            Files.writeString(path, csv.toString(), StandardCharsets.UTF_8);
            log.info("Wrote technician credentials to {}", path.toAbsolutePath());
        } catch (IOException ex) {
            log.warn("Could not write credentials CSV {}: {}", path, ex.getMessage());
        }
    }
}
