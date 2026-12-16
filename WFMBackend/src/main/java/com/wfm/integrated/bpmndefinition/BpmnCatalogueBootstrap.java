package com.wfm.integrated.bpmndefinition;

import com.wfm.integrated.process.orchestration.ProcessOrchestrationSettings;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ensures Telco catalogue BPMN definitions are active so CRM/API routing and the
 * Designer “Predefined Processes” list resolve without manual upload.
 *
 * <p>Legacy demo_* / fiber_install_* catalogue entries remain retired; classpath
 * BPMN resources stay available for unit tests and optional re-import.
 */
@Component
@Order(40)
public class BpmnCatalogueBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BpmnCatalogueBootstrap.class);
    private static final String TENANT = "default";

    /** Catalogue ids / process keys that must not remain installed on the product surface. */
    private static final List<String> RETIRE_IDS =
            List.of("cat_fiber_full", "cat_fiber_lite");

    private static final List<String> RETIRE_PROCESS_KEYS =
            List.of(
                    "fiber_install_full",
                    "fiber_install_lite",
                    "fsm_e2e_full",
                    "demo_fiber_install_full",
                    "demo_fiber_install_lite",
                    "demo_fsm_activity_routed");

    private final BpmnProcessDefinitionRepository repository;
    private final BpmnXmlParser xmlParser;

    public BpmnCatalogueBootstrap(
            BpmnProcessDefinitionRepository repository, BpmnXmlParser xmlParser) {
        this.repository = repository;
        this.xmlParser = xmlParser;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        try {
            retireUnwantedCatalogueEntries();
            upsert(
                    "cat_fsm_activity_routed",
                    "fsm_activity_routed",
                    "FSM activity-routed (new deploy + maintenance)",
                    "Request type gateway: new install (default) or maintenance — Telco pack seed",
                    "bpmn/fsm-activity-routed.bpmn",
                    "telco",
                    List.of("telco", "fiber", "activity-routed", "pack", "telco_fiber"));
            upsert(
                    "cat_fiber_equip_replace",
                    "fiber_equipment_replacement",
                    "Fiber equipment replacement",
                    "Phase 1 OntCpeFailure repair/replace/escalate demo",
                    "bpmn/fiber-equipment-replacement.bpmn",
                    "telco",
                    List.of("telco", "fiber", "equipment-replacement", "pack", "telco_fiber"));
        } catch (RuntimeException ex) {
            log.warn("BPMN catalogue bootstrap skipped: {}", ex.getMessage());
        }
    }

    private void retireUnwantedCatalogueEntries() {
        for (String id : RETIRE_IDS) {
            repository
                    .findById(id)
                    .ifPresent(
                            doc -> {
                                repository.delete(doc);
                                log.info(
                                        "BPMN catalogue retired id={} process_key={}",
                                        id,
                                        doc.getProcessKey());
                            });
        }
        for (BpmnProcessDefinitionDocument doc : repository.findByTenantId(TENANT)) {
            String key = doc.getProcessKey() == null ? "" : doc.getProcessKey();
            boolean unwanted =
                    RETIRE_PROCESS_KEYS.contains(key)
                            || key.startsWith("demo_")
                            || "fsm_e2e_full".equals(key);
            if (!unwanted) {
                continue;
            }
            repository.delete(doc);
            log.info(
                    "BPMN catalogue retired process_key={} id={} status={}",
                    key,
                    doc.getId(),
                    doc.getStatus());
        }
    }

    private void upsert(
            String id,
            String processKey,
            String name,
            String description,
            String classpathResource,
            String category,
            List<String> tags) {
        String xml = readClasspath(classpathResource);
        if (xml == null) {
            log.warn("BPMN catalogue resource missing: {}", classpathResource);
            return;
        }
        List<Map<String, Object>> tasks = xmlParser.parseTasks(xml);
        BpmnProcessDefinitionDocument doc =
                repository
                        .findById(id)
                        .orElseGet(
                                () ->
                                        repository
                                                .findFirstByTenantIdAndProcessKeyAndStatus(
                                                        TENANT, processKey, "active")
                                                .orElseGet(BpmnProcessDefinitionDocument::new));
        if (doc.getId() == null) {
            doc.setId(id);
            doc.setCreatedAt(Instant.now());
            doc.setCreatedBy("catalogue-bootstrap");
        }
        doc.setTenantId(TENANT);
        doc.setProcessKey(processKey);
        doc.setName(name);
        doc.setDescription(description);
        doc.setBpmnXml(xml);
        doc.setVersion("1.0");
        doc.setCategory(category);
        doc.setTags(tags);
        doc.setStatus("active");
        doc.setParsedTasks(tasks);
        doc.setMetadata(
                Map.of(
                        "orchestration",
                        ProcessOrchestrationSettings.from(
                                        xmlParser.parseProcessProperties(xml), Map.of())
                                .toMap(),
                        "source",
                        classpathResource,
                        "industryPackId",
                        tags.contains("telco_fiber") ? "telco_fiber" : ""));
        doc.setUpdatedBy("catalogue-bootstrap");
        doc.setUpdatedAt(Instant.now());
        repository.save(doc);
        log.info(
                "BPMN catalogue upserted process_key={} tasks={} source={}",
                processKey,
                tasks.size(),
                classpathResource);
    }

    private static String readClasspath(String path) {
        try {
            ClassPathResource resource = new ClassPathResource(path);
            if (!resource.exists()) {
                return null;
            }
            try (InputStream in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            log.warn("Failed to read {}: {}", path, ex.getMessage());
            return null;
        }
    }
}
