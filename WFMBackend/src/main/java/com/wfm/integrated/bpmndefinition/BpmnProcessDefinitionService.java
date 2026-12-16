package com.wfm.integrated.bpmndefinition;

import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.CreateRequest;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DefinitionResponse;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DeployResponse;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.UpdateRequest;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.orchestration.ProcessOrchestrationSettings;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BpmnProcessDefinitionService {

    private final BpmnProcessDefinitionRepository repository;
    private final BpmnXmlParser xmlParser;

    public BpmnProcessDefinitionService(
            BpmnProcessDefinitionRepository repository, BpmnXmlParser xmlParser) {
        this.repository = repository;
        this.xmlParser = xmlParser;
    }

    @Transactional
    public DefinitionResponse create(CreateRequest req, String tenantId) {
        var doc = new BpmnProcessDefinitionDocument();
        doc.setId(IdGenerator.newId());
        doc.setTenantId(tenantId);
        doc.setName(req.name());
        doc.setDescription(req.description());
        doc.setProcessKey(req.processKey());
        doc.setBpmnXml(req.bpmnXml());
        doc.setVersion(req.version() != null ? req.version() : "1.0");
        doc.setCategory(req.category());
        doc.setTags(req.tags());
        doc.setMetadata(req.metadata());
        doc.setCreatedBy(req.createdBy());
        doc.setStatus("draft");
        doc.setParsedTasks(xmlParser.parseTasks(req.bpmnXml()));
        return toResponse(repository.save(doc));
    }

    public List<DefinitionResponse> list(String tenantId, String statusFilter) {
        List<BpmnProcessDefinitionDocument> docs =
                statusFilter != null && !statusFilter.isBlank()
                        ? repository.findByTenantIdAndStatus(tenantId, statusFilter)
                        : repository.findByTenantId(tenantId);
        return docs.stream().map(this::toResponse).toList();
    }

    public DefinitionResponse get(String id, String tenantId) {
        return toResponse(find(id, tenantId));
    }

    @Transactional
    public DefinitionResponse update(String id, String tenantId, UpdateRequest req) {
        var doc = find(id, tenantId);
        if (req.name() != null) doc.setName(req.name());
        if (req.description() != null) doc.setDescription(req.description());
        if (req.bpmnXml() != null) {
            doc.setBpmnXml(req.bpmnXml());
            doc.setParsedTasks(xmlParser.parseTasks(req.bpmnXml()));
        }
        if (req.version() != null) doc.setVersion(req.version());
        if (req.category() != null) doc.setCategory(req.category());
        if (req.tags() != null) doc.setTags(req.tags());
        if (req.metadata() != null) doc.setMetadata(req.metadata());
        if (req.status() != null) doc.setStatus(req.status());
        if (req.updatedBy() != null) doc.setUpdatedBy(req.updatedBy());
        doc.setUpdatedAt(Instant.now());
        return toResponse(repository.save(doc));
    }

    @Transactional
    public DeployResponse deploy(String id, String tenantId) {
        var doc = find(id, tenantId);
        List<Map<String, Object>> tasks = xmlParser.parseTasks(doc.getBpmnXml());
        doc.setParsedTasks(tasks);
        doc.setStatus("active");
        doc.setUpdatedAt(Instant.now());
        repository.save(doc);
        return new DeployResponse(
                doc.getId(),
                "active",
                doc.getProcessKey(),
                tasks,
                "Process definition deployed: " + tasks.size() + " task(s) ready for execution");
    }

    @Transactional
    public void delete(String id, String tenantId) {
        repository.delete(find(id, tenantId));
    }

    public List<Map<String, Object>> getTasksForExecution(String id, String tenantId) {
        var doc = find(id, tenantId);
        if (doc.getParsedTasks() != null && !doc.getParsedTasks().isEmpty()) {
            return doc.getParsedTasks();
        }
        return xmlParser.parseTasks(doc.getBpmnXml());
    }

    public Optional<List<Map<String, Object>>> findActiveTasksByProcessKey(
            String processKey, String tenantId) {
        return repository
                .findFirstByTenantIdAndProcessKeyAndStatus(tenantId, processKey, "active")
                .map(doc -> doc.getParsedTasks() != null && !doc.getParsedTasks().isEmpty()
                        ? doc.getParsedTasks()
                        : xmlParser.parseTasks(doc.getBpmnXml()));
    }

    public Optional<String> findActiveXmlByProcessKey(String processKey, String tenantId) {
        if (processKey == null || processKey.isBlank()) {
            return Optional.empty();
        }
        return repository
                .findFirstByTenantIdAndProcessKeyAndStatus(tenantId, processKey, "active")
                .map(BpmnProcessDefinitionDocument::getBpmnXml)
                .filter(xml -> xml != null && !xml.isBlank());
    }
    public ProcessOrchestrationSettings resolveSettings(
            String processDefinitionId, String processKey, String tenantId) {
        if (processDefinitionId != null && !processDefinitionId.isBlank()) {
            return settingsOf(find(processDefinitionId, tenantId));
        }
        if (processKey == null || processKey.isBlank()) {
            return ProcessOrchestrationSettings.defaults();
        }
        return repository
                .findFirstByTenantIdAndProcessKeyAndStatus(tenantId, processKey, "active")
                .map(this::settingsOf)
                .orElse(ProcessOrchestrationSettings.defaults());
    }

    private ProcessOrchestrationSettings settingsOf(BpmnProcessDefinitionDocument doc) {
        return ProcessOrchestrationSettings.from(
                xmlParser.parseProcessProperties(doc.getBpmnXml()), doc.getMetadata());
    }

    private BpmnProcessDefinitionDocument find(String id, String tenantId) {
        return repository
                .findById(id)
                .filter(d -> tenantId.equals(d.getTenantId()))
                .orElseThrow(
                        () -> new ResourceNotFoundException("BPMN process definition not found: " + id));
    }

    private DefinitionResponse toResponse(BpmnProcessDefinitionDocument doc) {
        return new DefinitionResponse(
                doc.getId(),
                doc.getTenantId(),
                doc.getName(),
                doc.getDescription(),
                doc.getProcessKey(),
                doc.getBpmnXml(),
                doc.getVersion(),
                doc.getCategory(),
                doc.getTags(),
                doc.getStatus(),
                doc.getParsedTasks(),
                doc.getMetadata(),
                settingsOf(doc).toMap(),
                doc.getCreatedBy(),
                doc.getUpdatedBy(),
                doc.getCreatedAt(),
                doc.getUpdatedAt());
    }
}
