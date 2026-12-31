package com.wfm.integrated.process.service;

import com.wfm.integrated.bpmn.BpmnEngineClient;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.bpmn.worker.BpmnServiceTaskDispatcher;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionService;
import com.wfm.integrated.common.logging.ProcessCorrelationMdc;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.agent.service.AgentOrchestrationService;
import com.wfm.integrated.config.IntegrationProperties;
import com.wfm.integrated.config.PlanningIntegrationProperties;
import com.wfm.integrated.integration.crm.CrmStatusSyncService;
import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.integration.inventory.dto.PlaceDto;
import com.wfm.integrated.integration.inventory.dto.ReservationDeviceRequest;
import com.wfm.integrated.integration.inventory.dto.ReserveResourceRequest;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceRef;
import com.wfm.integrated.integration.order.OrderIntegrationClient;
import com.wfm.integrated.integration.planning.PlanningCoordinationService;
import com.wfm.integrated.integration.testresult.ExternalTestResultBpmn;
import com.wfm.integrated.integration.testresult.ExternalTestResultBpmnSignalService;
import com.wfm.integrated.integration.testresult.PendingExternalResultAttacher;
import com.wfm.integrated.integration.vendor.VendorServiceClient;
import com.wfm.integrated.inventory.AssetCustodyService;
import com.wfm.integrated.inventory.AssetInventorySyncService;
import com.wfm.integrated.manualaudit.ManualAuditDecisionType;
import com.wfm.integrated.process.closure.ClosurePolicy;
import com.wfm.integrated.evidenceaudit.EvidenceAuditClient;
import com.wfm.integrated.evidenceaudit.EvidenceAuditDecision;
import com.wfm.integrated.evidenceaudit.EvidenceAuditProperties;
import com.wfm.integrated.evidenceaudit.EvidenceAuditResult;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.scheduling.service.ConstraintBasedDispatcher;
import com.wfm.integrated.scheduling.service.DispatchCandidate;
import com.wfm.integrated.scheduling.service.DispatchRequest;
import com.wfm.integrated.scheduling.service.SlaDeadlineService;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import com.wfm.integrated.vision.service.TaskEvaluationService;
import com.wfm.integrated.vision.service.VisionConfigService;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskDefinitionDetailPaneDocument;
import com.wfm.integrated.process.domain.TaskDeviceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.evidence.EvidenceValidationService;
import com.wfm.integrated.process.orchestration.BpmnOrchestrationMode;
import com.wfm.integrated.process.orchestration.ProcessOrchestrationSettings;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.phase.OperationalPhaseMapper;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskDefinitionDetailPaneRepository;
import com.wfm.integrated.process.repository.TaskDeviceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceUpdate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskDeviceDto;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceUpdate;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProcessService {

    private static final Logger log = LoggerFactory.getLogger(ProcessService.class);

    private static final Set<String> TERMINAL_TASK_STATUSES =
            Set.of("completed", "cancelled", "failed", "rejected");

    private static final Set<String> TERMINAL_PROCESS_STATUSES =
            Set.of("completed", "cancelled", "failed");

    private final ProcessInstanceRepository processRepository;
    private final TaskInstanceRepository taskRepository;
    private final TaskDeviceRepository taskDeviceRepository;
    private final TaskDefinitionDetailPaneRepository detailPaneRepository;
    private final InventoryStubClient inventoryStubClient;
    private final BpmnEngineClient bpmnEngineClient;
    private final BpmnProcessDefinitionService bpmnDefinitionService;
    private final VendorServiceClient vendorServiceClient;
    private final OrderIntegrationClient orderIntegrationClient;
    private final TechnicianRepository technicianRepository;
    private final NotificationService notificationService;
    private final double autoAssignMaxDistanceKm;
    private final int rejectMaxRetries;
    private final List<String> escalationRecipientIds;
    private final AgentOrchestrationService agentOrchestrationService;
    private final ConstraintBasedDispatcher constraintBasedDispatcher;
    private final SlaDeadlineService slaDeadlineService;
    private final CrmStatusSyncService crmStatusSyncService;
    private final AssignmentAuditService assignmentAuditService;
    private final EvidenceValidationService evidenceValidationService;
    private final PlanningCoordinationService planningCoordinationService;
    private final PlanningIntegrationProperties planningIntegrationProperties;
    private final AssetCustodyService assetCustodyService;
    private final EvidenceAuditClient evidenceAuditClient;
    private final EvidenceAuditProperties evidenceAuditProperties;
    private final AssetInventorySyncService assetInventorySyncService;
    private final ClosurePolicy closurePolicy;
    private final VisionConfigService visionConfigService;
    private final TaskEvaluationService taskEvaluationService;
    private final BpmnServiceTaskDispatcher serviceTaskDispatcher;
    private final BpmnOrchestrationMode bpmnOrchestrationMode;
    private PendingExternalResultAttacher pendingExternalResultAttacher;
    private ExternalTestResultBpmnSignalService bpmnSignalService;

    private static final String REJECTED_TECHS_KEY = "rejected_technician_ids";

    public ProcessService(
            ProcessInstanceRepository processRepository,
            TaskInstanceRepository taskRepository,
            TaskDeviceRepository taskDeviceRepository,
            TaskDefinitionDetailPaneRepository detailPaneRepository,
            InventoryStubClient inventoryStubClient,
            BpmnEngineClient bpmnEngineClient,
            BpmnProcessDefinitionService bpmnDefinitionService,
            VendorServiceClient vendorServiceClient,
            OrderIntegrationClient orderIntegrationClient,
            TechnicianRepository technicianRepository,
            NotificationService notificationService,
            IntegrationProperties integrationProperties,
            @Lazy @Autowired(required = false) AgentOrchestrationService agentOrchestrationService,
            @Lazy ConstraintBasedDispatcher constraintBasedDispatcher,
            SlaDeadlineService slaDeadlineService,
            @Lazy CrmStatusSyncService crmStatusSyncService,
            AssignmentAuditService assignmentAuditService,
            EvidenceValidationService evidenceValidationService,
            @Autowired(required = false) PlanningCoordinationService planningCoordinationService,
            @Autowired(required = false) PlanningIntegrationProperties planningIntegrationProperties,
            @Autowired(required = false) AssetCustodyService assetCustodyService,
            @Autowired(required = false) EvidenceAuditClient evidenceAuditClient,
            @Autowired(required = false) EvidenceAuditProperties evidenceAuditProperties,
            @Autowired(required = false) AssetInventorySyncService assetInventorySyncService,
            @Autowired(required = false) ClosurePolicy closurePolicy,
            VisionConfigService visionConfigService,
            TaskEvaluationService taskEvaluationService,
            @Autowired(required = false) BpmnServiceTaskDispatcher serviceTaskDispatcher) {
        this.processRepository = processRepository;
        this.taskRepository = taskRepository;
        this.taskDeviceRepository = taskDeviceRepository;
        this.detailPaneRepository = detailPaneRepository;
        this.inventoryStubClient = inventoryStubClient;
        this.bpmnEngineClient = bpmnEngineClient;
        this.bpmnDefinitionService = bpmnDefinitionService;
        this.vendorServiceClient = vendorServiceClient;
        this.orderIntegrationClient = orderIntegrationClient;
        this.technicianRepository = technicianRepository;
        this.notificationService = notificationService;
        this.autoAssignMaxDistanceKm = integrationProperties.autoAssign().maxDistanceKm();
        this.rejectMaxRetries = Math.max(0, integrationProperties.autoAssign().rejectMaxRetries());
        List<String> recipients = integrationProperties.autoAssign().escalationRecipientIds();
        this.escalationRecipientIds =
                recipients != null && !recipients.isEmpty() ? List.copyOf(recipients) : List.of("admin-user-id");
        this.agentOrchestrationService = agentOrchestrationService;
        this.constraintBasedDispatcher = constraintBasedDispatcher;
        this.slaDeadlineService = slaDeadlineService;
        this.crmStatusSyncService = crmStatusSyncService;
        this.assignmentAuditService = assignmentAuditService;
        this.evidenceValidationService = evidenceValidationService;
        this.planningCoordinationService = planningCoordinationService;
        this.planningIntegrationProperties = planningIntegrationProperties;
        this.assetCustodyService = assetCustodyService;
        this.evidenceAuditClient = evidenceAuditClient;
        this.evidenceAuditProperties = evidenceAuditProperties;
        this.assetInventorySyncService = assetInventorySyncService;
        this.closurePolicy = closurePolicy;
        this.visionConfigService = visionConfigService;
        this.taskEvaluationService = taskEvaluationService;
        this.serviceTaskDispatcher = serviceTaskDispatcher;
        this.bpmnOrchestrationMode =
                BpmnOrchestrationMode.from(
                        integrationProperties.bpmn() != null
                                ? integrationProperties.bpmn().orchestrationMode()
                                : null);
    }

    @Transactional
    public ProcessExecutionResponse executeProcess(ProcessExecutionRequest request, String tenantId) {
        ProcessInstanceDocument instance = new ProcessInstanceDocument();
        instance.setId(IdGenerator.newId());
        instance.setProcessId(request.processId());
        instance.setOrderId(request.orderId());
        instance.setInputData(request.inputData() != null ? new HashMap<>(request.inputData()) : new HashMap<>());
        instance.setPriority(request.priority() != null ? request.priority() : "medium");
        instance.setTenantId(tenantId);
        instance.setStartedAt(Instant.now());
        instance.setStatus("pending");
        instance = processRepository.save(instance);

        try {
            ProcessOrchestrationSettings settings =
                    bpmnDefinitionService.resolveSettings(
                            request.processDefinitionId(), request.processId(), tenantId);
            boolean evaluateGateways =
                    bpmnOrchestrationMode.evaluateGateways(settings.shouldEvaluateGatewayConditions());
            Map<String, Object> engineInput =
                    settings.applyEngineVariables(
                            request.inputData(), evidenceAuditEnvironmentEnabled(), evaluateGateways);
            instance.setInputData(new HashMap<>(engineInput));
            processRepository.save(instance);

            BpmnStartResponse bpmn =
                    bpmnEngineClient.startProcess(
                            request.processId(),
                            new BpmnStartRequest(instance.getId(), engineInput, tenantId));

            instance.setExecutionId(
                    bpmn.executionId() != null ? bpmn.executionId() : "exec-" + instance.getId());
            instance.setStatus("in_progress");
            instance.setUpdatedAt(Instant.now());
            processRepository.save(instance);
            ProcessCorrelationMdc.put(instance.getOrderId(), instance.getId(), instance.getExecutionId());
            log.info(
                    "BPMN process started key={} mode={} evaluateGateways={} engineTasks={}",
                    request.processId(),
                    bpmnOrchestrationMode,
                    evaluateGateways,
                    bpmn.tasks() != null ? bpmn.tasks().size() : 0);

            List<Map<String, Object>> bpmnTasks = bpmn.tasks() != null ? bpmn.tasks() : List.of();
            List<Map<String, Object>> blueprints;
            if (!bpmnTasks.isEmpty()) {
                blueprints = bpmnTasks;
            } else if (request.processDefinitionId() != null && !request.processDefinitionId().isBlank()) {
                List<Map<String, Object>> definitionTasks =
                        bpmnDefinitionService.getTasksForExecution(request.processDefinitionId(), tenantId);
                log.info(
                        "Using persisted process definition {} ({} task(s)) for execution",
                        request.processDefinitionId(),
                        definitionTasks.size());
                blueprints = definitionTasks;
            } else {
                var discovered = bpmnDefinitionService.findActiveTasksByProcessKey(
                        request.processId(), tenantId);
                if (discovered.isPresent()) {
                    List<Map<String, Object>> discoveredTasks = discovered.get();
                    log.info(
                            "Auto-discovered active definition for process key '{}' ({} task(s))",
                            request.processId(),
                            discoveredTasks.size());
                    blueprints = discoveredTasks;
                } else {
                    List<Map<String, Object>> fallback = PredefinedTemplateTasks.forProcess(request.processId());
                    if (!fallback.isEmpty()) {
                        log.info(
                                "BPMN returned no tasks for {}; using predefined template (engine embedded={})",
                                request.processId(),
                                bpmnEngineClient.isEmbedded());
                        blueprints = fallback;
                    } else {
                        blueprints = List.of();
                    }
                }
            }

            boolean fromEngine = !bpmnTasks.isEmpty();
            boolean autoAssign = settings.shouldAutoAssign(request.autoAssignTasks());
            if (bpmnOrchestrationMode.drainServiceTasks()
                    && serviceTaskDispatcher != null
                    && !blueprints.isEmpty()) {
                BpmnAdvanceResponse drained =
                        serviceTaskDispatcher.drainServiceTasks(
                                instance, null, tenantId, blueprints, engineInput);
                blueprints = drained.tasks() != null ? drained.tasks() : List.of();
                if (drained.variables() != null && !drained.variables().isEmpty()) {
                    Map<String, Object> input =
                            instance.getInputData() != null
                                    ? new HashMap<>(instance.getInputData())
                                    : new HashMap<>();
                    input.putAll(drained.variables());
                    instance.setInputData(input);
                    engineInput = input;
                }
            }
            List<Map<String, Object>> pending = new ArrayList<>();
            List<String> createdTaskIds =
                    materializeBlueprints(
                            instance, blueprints, engineInput, tenantId, settings, pending, fromEngine);
            if (isFiberEquipmentReplacement(request.processId())) {
                createdTaskIds = new ArrayList<>(createdTaskIds);
                createdTaskIds.addAll(
                        ensureFiberInstallAndRepairTasks(instance, engineInput, tenantId));
                pending.removeIf(ProcessService::isFiberInstallOrRepairBlueprint);
            }
            if (createdTaskIds.isEmpty() && blueprints.isEmpty()) {
                createdTaskIds.add(createDemoTask(instance, engineInput, tenantId).getId());
            }
            if (autoAssign) {
                createdTaskIds.forEach(taskId -> smartAutoAssign(taskId, tenantId));
            }

            Map<String, Object> executionData =
                    instance.getExecutionData() != null
                            ? new HashMap<>(instance.getExecutionData())
                            : new HashMap<>();
            executionData.put(ProcessOrchestrationSettings.EXECUTION_KEY, settings.toMap());
            executionData.put(ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY, pending);
            executionData.put(ProcessOrchestrationSettings.AUTO_ASSIGN_EFFECTIVE_KEY, autoAssign);
            executionData.put("orchestrationMode", bpmnOrchestrationMode.name().toLowerCase());
            instance.setExecutionData(executionData);

            instance.setTasks(createdTaskIds);
            instance.setUpdatedAt(Instant.now());
            processRepository.save(instance);
            handleExternalTestResultWait(instance, tenantId, blueprints);

            return new ProcessExecutionResponse(
                    instance.getId(),
                    instance.getExecutionId(),
                    "in_progress",
                    createdTaskIds,
                    "Process started successfully");
        } catch (RuntimeException ex) {
            instance.setStatus("failed");
            instance.setErrorMessage(ex.getMessage());
            instance.setUpdatedAt(Instant.now());
            processRepository.save(instance);
            throw ex;
        } finally {
            ProcessCorrelationMdc.clear();
        }
    }

    public ProcessInstanceResponse createProcessInstance(ProcessInstanceCreate data, String tenantId) {
        ProcessInstanceDocument doc = new ProcessInstanceDocument();
        doc.setId(IdGenerator.newId());
        doc.setProcessId(data.processId());
        doc.setOrderId(data.orderId());
        doc.setInputData(data.inputData() != null ? new HashMap<>(data.inputData()) : new HashMap<>());
        doc.setPriority(data.priority() != null ? data.priority() : "medium");
        doc.setStatus(data.status() != null ? data.status() : "pending");
        doc.setCurrentState("started");
        doc.setStartedAt(Instant.now());
        doc.setTenantId(tenantId);
        return ProcessMapper.toProcessResponse(processRepository.save(doc), List.of());
    }

    public void linkTasksToProcess(String processInstanceId, List<String> taskIds, String tenantId) {
        ProcessInstanceDocument doc =
                processRepository
                        .findById(processInstanceId)
                        .filter(p -> tenantId.equals(p.getTenantId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Process instance not found"));
        doc.setTasks(new ArrayList<>(taskIds));
        doc.setUpdatedAt(Instant.now());
        processRepository.save(doc);
    }

    public List<ProcessInstanceResponse> getProcessInstances(
            String tenantId, int skip, int limit, String statusFilter) {
        PageRequest page = PageRequest.of(skip / Math.max(limit, 1), limit);
        List<ProcessInstanceDocument> instances =
                statusFilter == null || statusFilter.isBlank()
                        ? processRepository.findByTenantId(tenantId, page)
                        : processRepository.findByTenantIdAndStatus(tenantId, statusFilter, page);
        return instances.stream().map(this::withTaskIds).toList();
    }

    public ProcessInstanceResponse getProcessInstance(String id, String tenantId) {
        ProcessInstanceDocument doc =
                processRepository
                        .findById(id)
                        .filter(p -> tenantId.equals(p.getTenantId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Process instance not found"));
        return withTaskIds(doc);
    }

    public List<ProcessInstanceResponse> getProcessInstancesByOrder(String orderId, String tenantId) {
        return processRepository.findByOrder(tenantId, orderId).stream()
                .map(this::withTaskIds)
                .toList();
    }

    public ProcessInstanceResponse updateProcessInstance(
            String id, String tenantId, ProcessInstanceUpdate update) {
        ProcessInstanceDocument doc =
                processRepository
                        .findById(id)
                        .filter(p -> tenantId.equals(p.getTenantId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Process instance not found"));
        if (update.status() != null) {
            doc.setStatus(update.status());
        }
        if (update.currentState() != null) {
            doc.setCurrentState(update.currentState());
        }
        if (update.executionData() != null) {
            doc.setExecutionData(update.executionData());
        }
        if (update.errorMessage() != null) {
            doc.setErrorMessage(update.errorMessage());
        }
        if (update.completedAt() != null) {
            doc.setCompletedAt(update.completedAt());
        }
        doc.setUpdatedAt(Instant.now());
        return withTaskIds(processRepository.save(doc));
    }

    public TaskInstanceResponse createTaskInstance(TaskInstanceCreate data, String tenantId) {
        TaskInstanceDocument saved = persistNewTask(mapTaskCreate(data, tenantId));
        return enrichTaskResponse(saved);
    }

    public List<TaskInstanceResponse> getTasks(String tenantId, int skip, int limit, String statusFilter) {
        PageRequest page = PageRequest.of(skip / Math.max(limit, 1), limit);
        List<TaskInstanceDocument> tasks =
                statusFilter == null || statusFilter.isBlank()
                        ? taskRepository.findByTenantId(tenantId, page)
                        : taskRepository.findByTenantIdAndStatus(tenantId, statusFilter, page);
        return tasks.stream().filter(this::belongsToWorkOrder).map(this::enrichTaskResponse).toList();
    }

    public TaskInstanceResponse getTaskInstance(String id, String tenantId) {
        return enrichTaskResponse(findTask(id, tenantId));
    }

    public List<TaskInstanceResponse> getTaskInstancesByProcess(String processInstanceId, String tenantId) {
        return taskRepository.findByProcessInstanceIdAndTenantId(processInstanceId, tenantId).stream()
                .map(this::enrichTaskResponse)
                .toList();
    }

    public List<TaskInstanceResponse> getTaskInstancesByTechnician(String technicianId, String tenantId) {
        return taskRepository.findByTenantIdAndAssignedTechnicianId(tenantId, technicianId).stream()
                .filter(this::belongsToWorkOrder)
                .map(this::enrichTaskResponse)
                .toList();
    }

    public List<TaskInstanceResponse> getTaskInstancesForIdentity(String identity, String tenantId) {
        if (identity == null || identity.isBlank()) {
            return List.of();
        }
        String normalized = identity.trim();
        Optional<TechnicianDocument> technician =
                technicianRepository.findByEmailIgnoreCase(normalized);
        if (technician.isEmpty()) {
            technician = technicianRepository.findById(normalized);
        }
        if (technician.isEmpty()) {
            return List.of();
        }
        return getTaskInstancesByTechnician(technician.get().getId(), tenantId);
    }

    public List<TaskInstanceResponse> getUnassignedTasks(String tenantId, List<String> skills) {
        return taskRepository.findUnassigned(tenantId).stream()
                .filter(this::belongsToWorkOrder)
                .filter(
                        task ->
                                skills == null
                                        || skills.isEmpty()
                                        || task.getRequiredSkills().stream().anyMatch(skills::contains))
                .map(this::enrichTaskResponse)
                .toList();
    }

    public TaskInstanceResponse updateTaskInstance(String id, String tenantId, TaskInstanceUpdate update) {
        TaskInstanceDocument doc = findTask(id, tenantId);
        String previousStatus = doc.getStatus();
        String previousTech = doc.getAssignedTechnicianId();
        if (update.status() != null
                && "rejected".equals(TaskStatusTransitions.normalize(update.status()))) {
            return handleTechnicianReject(doc, previousStatus, previousTech, tenantId, update);
        }
        if (update.status() != null) {
            TaskStatusTransitions.validate(previousStatus, update.status());
        }
        applyTaskUpdate(doc, update);
        if (update.status() != null
                && TaskStatusTransitions.isFieldStarted(update.status())
                && doc.getActualStart() == null) {
            doc.setActualStart(Instant.now());
        }
        doc.setUpdatedAt(Instant.now());
        TaskInstanceDocument saved = taskRepository.save(doc);
        if (!TERMINAL_TASK_STATUSES.contains(normalize(previousStatus))
                && TERMINAL_TASK_STATUSES.contains(normalize(saved.getStatus()))
                && saved.getAssignedTechnicianId() != null) {
            vendorServiceClient.releaseAssignment(saved.getId(), saved.getAssignedTechnicianId());
        }
        if (previousTech != null
                && !Objects.equals(previousTech, saved.getAssignedTechnicianId())) {
            notificationService.notifyTaskUnassigned(
                    previousTech, saved.getId(), saved.getName(), tenantId);
        }
        if (saved.getAssignedTechnicianId() != null
                && !Objects.equals(saved.getAssignedTechnicianId(), previousTech)) {
            log.debug("Task {} reassigned to {}", saved.getId(), saved.getAssignedTechnicianId());
            notificationService.notifyTaskAssigned(
                    saved.getAssignedTechnicianId(), saved.getId(), saved.getName(), tenantId);
        }
        if (update.assignedTechnicianId() != null
                && !Objects.equals(previousTech, saved.getAssignedTechnicianId())) {
            String source =
                    update.assignmentSource() != null && !update.assignmentSource().isBlank()
                            ? update.assignmentSource()
                            : (previousTech == null
                                    ? AssignmentAuditService.SOURCE_MANUAL
                                    : AssignmentAuditService.SOURCE_REASSIGN);
            assignmentAuditService.record(
                    tenantId,
                    saved.getId(),
                    previousTech,
                    saved.getAssignedTechnicianId(),
                    source,
                    update.assignmentReason(),
                    update.assignmentActor());
        }
        if (!TaskStatusTransitions.isFieldStarted(previousStatus)
                && TaskStatusTransitions.isFieldStarted(saved.getStatus())) {
            notifyCrmTaskStarted(saved);
        }
        return enrichTaskResponse(saved);
    }

    /**
     * Technician rejected the task: release them, record exclusion, auto-reassign up to
     * {@code rejectMaxRetries}, otherwise escalate to dispatcher and leave unassigned.
     */
    private TaskInstanceResponse handleTechnicianReject(
            TaskInstanceDocument doc,
            String previousStatus,
            String previousTech,
            String tenantId,
            TaskInstanceUpdate update) {
        TaskStatusTransitions.validate(previousStatus, "rejected");

        if (previousTech != null) {
            vendorServiceClient.releaseAssignment(doc.getId(), previousTech);
            notificationService.notifyTaskUnassigned(
                    previousTech, doc.getId(), doc.getName(), tenantId);
        }

        List<String> rejected = new ArrayList<>(rejectedTechnicianIds(doc));
        if (previousTech != null && !rejected.contains(previousTech)) {
            rejected.add(previousTech);
        }
        Map<String, Object> input =
                doc.getInputData() != null ? new HashMap<>(doc.getInputData()) : new HashMap<>();
        input.put(REJECTED_TECHS_KEY, rejected);
        doc.setInputData(input);
        doc.setAssignedTechnicianId(null);
        doc.setAssignedLeadId(null);
        applyStatusAndPhase(doc, "unassigned");
        if (update.notes() != null) {
            doc.setNotes(update.notes());
        }
        doc.setUpdatedAt(Instant.now());
        TaskInstanceDocument saved = taskRepository.save(doc);

        assignmentAuditService.record(
                tenantId,
                saved.getId(),
                previousTech,
                null,
                AssignmentAuditService.SOURCE_REASSIGN,
                update.assignmentReason() != null && !update.assignmentReason().isBlank()
                        ? update.assignmentReason()
                        : "technician_rejected",
                update.assignmentActor() != null && !update.assignmentActor().isBlank()
                        ? update.assignmentActor()
                        : (previousTech != null ? previousTech : "technician"));

        boolean shouldRetry = rejected.size() <= rejectMaxRetries;
        boolean reassigned = false;
        if (shouldRetry) {
            reassigned = smartAutoAssign(saved.getId(), tenantId, Set.copyOf(rejected));
        }

        TaskInstanceDocument latest = findTask(saved.getId(), tenantId);
        if (!reassigned) {
            notificationService.notifyRejectEscalation(
                    escalationRecipientIds,
                    latest.getId(),
                    latest.getName(),
                    tenantId,
                    "Technician rejected task '"
                            + latest.getName()
                            + "' ("
                            + rejected.size()
                            + " rejection(s)); left unassigned for dispatcher.");
            log.info(
                    "Task {} rejected by {}; auto-reassign failed or retries exhausted (rejected={})",
                    latest.getId(),
                    previousTech,
                    rejected);
        }
        return enrichTaskResponse(latest);
    }

    @Transactional(noRollbackFor = BusinessRuleViolationException.class)
    public TaskInstanceResponse completeTask(
            String taskId, String tenantId, Map<String, Object> outputData, String notes) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        ProcessOrchestrationSettings settings = settingsForProcess(task.getProcessInstanceId());
        assertAcceptanceReadyForCompletion(task);
        assertPlanningApprovedForCompletion(task);
        if (settings.enforceTaskSequence()) {
            SequenceCheck sequence = canCompleteInSequence(task, tenantId);
            if (!sequence.allowed()) {
                throw new BusinessRuleViolationException(
                        "Task '%s' cannot be completed before prior task '%s' is completed."
                                .formatted(task.getName(), sequence.blockingTaskName()));
            }
        }
        enforceVisionCanComplete(task, tenantId, settings);

        EvidencePayload evidence = EvidencePayload.fromOutputData(outputData);
        evidenceValidationService.validateForCompletion(resolveActivityType(task), evidence);
        assertFaultyDeviceWarehouseReturn(task, tenantId, evidence);
        Map<String, Object> normalizedOutput =
                EvidencePayload.mergeIntoOutputData(
                        outputData,
                        evidence.withExternalTestResultsFrom(
                                EvidencePayload.fromOutputData(task.getOutputData())));

        // Merge prior task output so manual_audit / evidence_audit survive a thin complete payload
        if (task.getOutputData() != null) {
            Map<String, Object> merged = new HashMap<>(task.getOutputData());
            merged.putAll(normalizedOutput);
            normalizedOutput = merged;
            if (normalizedOutput.get("evidence") == null && task.getOutputData().get("evidence") != null) {
                normalizedOutput.put("evidence", task.getOutputData().get("evidence"));
            }
        }

        String manualDecision = readManualAuditDecision(normalizedOutput);
        if (ManualAuditDecisionType.REJECTED.equals(manualDecision)) {
            throw new BusinessRuleViolationException(
                    "Task cannot be completed — manual audit rejected. Request a new assignment or retake path.");
        }

        boolean skipAiAudit = ManualAuditDecisionType.APPROVED.equals(manualDecision);

        if (!skipAiAudit
                && settings.allows(settings.evidenceAudit(), evidenceAuditEnvironmentEnabled())
                && evidenceAuditClient != null
                && hasVisionProfile(task)) {
            task.setOperationalPhase(OperationalPhase.AI_AUDIT_PENDING.wireValue());
            task.setUpdatedAt(Instant.now());
            taskRepository.save(task);

            EvidenceAuditResult audit = evidenceAuditClient.audit(taskId, tenantId);
            Map<String, Object> auditMeta = new HashMap<>();
            auditMeta.put("decision", audit.decision().name());
            auditMeta.put("can_complete", audit.canComplete());
            auditMeta.put("requires_supervisor_review", audit.requiresSupervisorReview());
            auditMeta.put("message", audit.message());
            auditMeta.put("confidence_score", audit.confidenceScore());
            normalizedOutput.put("evidence_audit", auditMeta);

            if (audit.decision() != EvidenceAuditDecision.PASS) {
                task.setOperationalPhase(OperationalPhase.MANUAL_AUDIT_PENDING.wireValue());
                task.setOutputData(normalizedOutput);
                task.setErrorMessage(
                        "Evidence AI audit "
                                + audit.decision().name()
                                + (audit.message() != null ? ": " + audit.message() : ""));
                task.setUpdatedAt(Instant.now());
                taskRepository.save(task);
                notifyCrmOperationalMilestone(task, OperationalPhase.MANUAL_AUDIT_PENDING.wireValue());
                throw new BusinessRuleViolationException(
                        "Evidence AI audit "
                                + audit.decision().name()
                                + " — task held in manual_audit_pending"
                                + (audit.message() != null ? ": " + audit.message() : ""));
                }
        }

        String previousStatus = task.getStatus();
        String assignedTech = task.getAssignedTechnicianId();

        if (settings.allows(settings.inventorySync(), true)
                && assetCustodyService != null
                && !evidence.installedSerials().isEmpty()) {
            assetCustodyService.syncInstalledSerialsFromEvidence(
                    taskId, tenantId, evidence.installedSerials(), assignedTech);
        }

        if (settings.allows(settings.inventorySync(), true)
                && assetInventorySyncService != null
                && assetInventorySyncService.isEnabled()) {
            try {
                Map<String, Object> inventorySync =
                        assetInventorySyncService.syncOnTaskComplete(taskId, tenantId);
                normalizedOutput.put("inventory_sync", inventorySync);
                task = findTask(taskId, tenantId);
            } catch (BusinessRuleViolationException ex) {
                TaskInstanceDocument held = findTask(taskId, tenantId);
                notifyCrmOperationalMilestone(held, OperationalPhase.EXCEPTION.wireValue());
                throw ex;
            }
        }

        if (settings.allows(settings.closure(), closurePolicy != null && closurePolicy.isEnabled())
                && closurePolicy != null
                && closurePolicy.isEnabled()) {
            try {
                closurePolicy.assertReadyToComplete(
                        task, resolveActivityType(task), evidence, normalizedOutput);
            } catch (BusinessRuleViolationException ex) {
                taskRepository.save(task);
                throw ex;
            }
        }

        applyStatusAndPhase(task, "completed");
        task.setActualEnd(Instant.now());
        task.setOutputData(normalizedOutput);
        task.setNotes(notes);
        task.setUpdatedAt(Instant.now());
        task = taskRepository.save(task);

        if (!TERMINAL_TASK_STATUSES.contains(normalize(previousStatus)) && assignedTech != null) {
            vendorServiceClient.releaseAssignment(taskId, assignedTech);
        }

        String processId =
                processRepository
                        .findById(task.getProcessInstanceId())
                        .map(ProcessInstanceDocument::getProcessId)
                        .orElse(null);
        ProcessInstanceDocument processForCorr =
                processRepository.findById(task.getProcessInstanceId()).orElse(null);
        ProcessCorrelationMdc.put(
                processForCorr != null ? processForCorr.getOrderId() : null,
                task.getProcessInstanceId(),
                processForCorr != null ? processForCorr.getExecutionId() : null);
        try {
            boolean evaluateGateways =
                    bpmnOrchestrationMode.evaluateGateways(settings.shouldEvaluateGatewayConditions());
            Map<String, Object> engineOutput =
                    settings.applyEngineVariables(
                            normalizedOutput, evidenceAuditEnvironmentEnabled(), evaluateGateways);
            BpmnAdvanceResponse advance =
                    bpmnEngineClient.completeTask(
                            task.getBpmnTaskId(),
                            new BpmnTaskCompleteRequest(
                                    task.getProcessInstanceId(), engineOutput, tenantId, processId));
            if (advance == null) {
                advance = BpmnAdvanceResponse.empty();
            }
            if (bpmnOrchestrationMode.drainServiceTasks()
                    && serviceTaskDispatcher != null
                    && advance.hasNextTasks()) {
                ProcessInstanceDocument processDoc =
                        processForCorr != null
                                ? processForCorr
                                : processRepository.findById(task.getProcessInstanceId()).orElse(null);
                if (processDoc != null) {
                    advance =
                            serviceTaskDispatcher.drainServiceTasks(
                                    processDoc,
                                    task,
                                    tenantId,
                                    advance.tasks(),
                                    engineOutput);
                }
            }

            if (settings.materializeOnActivation() && advance.hasNextTasks()) {
                activateEngineTasks(task.getProcessInstanceId(), tenantId, advance.tasks());
            } else {
                activateNextPendingTask(task.getProcessInstanceId(), tenantId);
            }
            List<Map<String, Object>> nextAfterComplete = advance.tasks();
            processRepository
                    .findById(task.getProcessInstanceId())
                    .ifPresent(p -> handleExternalTestResultWait(p, tenantId, nextAfterComplete));
            if (advance.processCompleted()) {
                processRepository
                        .findById(task.getProcessInstanceId())
                        .ifPresent(
                                p -> {
                                    Map<String, Object> executionData =
                                            p.getExecutionData() != null
                                                    ? new HashMap<>(p.getExecutionData())
                                                    : new HashMap<>();
                                    executionData.put(
                                            ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY, List.of());
                                    p.setExecutionData(executionData);
                                    processRepository.save(p);
                                });
            }
            checkAndCompleteProcess(task.getProcessInstanceId(), tenantId);
            syncOrderEmbeddedView(task.getProcessInstanceId(), tenantId);
            return enrichTaskResponse(task);
        } finally {
            ProcessCorrelationMdc.clear();
        }
    }

    /**
     * Completes a planning design task after plan-ready / SharePoint {@code _approved} document,
     * skipping field evidence gates and advancing BPMN to the next activity (e.g. BOM / assets).
     */
    @Transactional
    public TaskInstanceResponse completePlanningDesignTask(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        if (TERMINAL_TASK_STATUSES.contains(normalize(task.getStatus()))) {
            return enrichTaskResponse(task);
        }
        if (planningIntegrationProperties == null
                || !planningIntegrationProperties.isPlanningActivityType(
                        PlanningCoordinationService.resolveActivityType(task))) {
            throw new BusinessRuleViolationException(
                    "Task is not a planning activity: " + taskId);
        }
        if (OperationalPhase.PLANNING_PENDING.wireValue().equals(task.getOperationalPhase())) {
            throw new BusinessRuleViolationException(
                    "Planning approval required before completing task "
                            + taskId
                            + " — upload _approved document to SharePoint or POST /integration/planner/plan-ready");
        }

        Map<String, Object> normalizedOutput =
                task.getOutputData() != null ? new HashMap<>(task.getOutputData()) : new HashMap<>();
        String previousStatus = task.getStatus();
        String assignedTech = task.getAssignedTechnicianId();

        applyStatusAndPhase(task, "completed");
        task.setOperationalPhase(OperationalPhase.ASSET_RESERVATION_PENDING.wireValue());
        task.setActualEnd(Instant.now());
        task.setOutputData(normalizedOutput);
        task.setUpdatedAt(Instant.now());
        task = taskRepository.save(task);

        if (!TERMINAL_TASK_STATUSES.contains(normalize(previousStatus)) && assignedTech != null) {
            vendorServiceClient.releaseAssignment(taskId, assignedTech);
        }

        ProcessOrchestrationSettings settings = settingsForProcess(task.getProcessInstanceId());
        String processId =
                processRepository
                        .findById(task.getProcessInstanceId())
                        .map(ProcessInstanceDocument::getProcessId)
                        .orElse(null);
        ProcessInstanceDocument processForCorr =
                processRepository.findById(task.getProcessInstanceId()).orElse(null);
        ProcessCorrelationMdc.put(
                processForCorr != null ? processForCorr.getOrderId() : null,
                task.getProcessInstanceId(),
                processForCorr != null ? processForCorr.getExecutionId() : null);
        try {
            boolean evaluateGateways =
                    bpmnOrchestrationMode.evaluateGateways(settings.shouldEvaluateGatewayConditions());
            Map<String, Object> engineOutput =
                    settings.applyEngineVariables(
                            normalizedOutput, evidenceAuditEnvironmentEnabled(), evaluateGateways);
            BpmnAdvanceResponse advance =
                    bpmnEngineClient.completeTask(
                            task.getBpmnTaskId(),
                            new BpmnTaskCompleteRequest(
                                    task.getProcessInstanceId(), engineOutput, tenantId, processId));
            if (advance == null) {
                advance = BpmnAdvanceResponse.empty();
            }
            if (bpmnOrchestrationMode.drainServiceTasks()
                    && serviceTaskDispatcher != null
                    && advance.hasNextTasks()) {
                ProcessInstanceDocument processDoc =
                        processForCorr != null
                                ? processForCorr
                                : processRepository.findById(task.getProcessInstanceId()).orElse(null);
                if (processDoc != null) {
                    advance =
                            serviceTaskDispatcher.drainServiceTasks(
                                    processDoc,
                                    task,
                                    tenantId,
                                    advance.tasks(),
                                    engineOutput);
                }
            }

            if (settings.materializeOnActivation() && advance.hasNextTasks()) {
                activateEngineTasks(task.getProcessInstanceId(), tenantId, advance.tasks());
            } else {
                activateNextPendingTask(task.getProcessInstanceId(), tenantId);
            }
            List<Map<String, Object>> nextAfterPlanning = advance.tasks();
            processRepository
                    .findById(task.getProcessInstanceId())
                    .ifPresent(p -> handleExternalTestResultWait(p, tenantId, nextAfterPlanning));
            if (advance.processCompleted()) {
                processRepository
                        .findById(task.getProcessInstanceId())
                        .ifPresent(
                                p -> {
                                    Map<String, Object> executionData =
                                            p.getExecutionData() != null
                                                    ? new HashMap<>(p.getExecutionData())
                                                    : new HashMap<>();
                                    executionData.put(
                                            ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY, List.of());
                                    p.setExecutionData(executionData);
                                    processRepository.save(p);
                                });
            }
            checkAndCompleteProcess(task.getProcessInstanceId(), tenantId);
            notifyCrmOperationalMilestone(task, OperationalPhase.ASSET_RESERVATION_PENDING.wireValue());
            syncOrderEmbeddedView(task.getProcessInstanceId(), tenantId);
            return enrichTaskResponse(task);
        } finally {
            ProcessCorrelationMdc.clear();
        }
    }

    private void assertPlanningApprovedForCompletion(TaskInstanceDocument task) {
        if (planningIntegrationProperties == null) {
            return;
        }
        String activityType = PlanningCoordinationService.resolveActivityType(task);
        if (!planningIntegrationProperties.isPlanningActivityType(activityType)) {
            return;
        }
        if (!OperationalPhase.PLANNING_PENDING.wireValue().equals(task.getOperationalPhase())) {
            return;
        }
        throw new BusinessRuleViolationException(
                "Task '"
                        + task.getName()
                        + "' is awaiting planning approval — planner must upload an _approved document to SharePoint"
                        + " or call POST /integration/planner/plan-ready before this task can be completed.");
    }

    private static String resolveActivityType(TaskInstanceDocument task) {
        if (task.getTaskType() != null && !task.getTaskType().isBlank()) {
            return task.getTaskType();
        }
        if (task.getInputData() != null) {
            Object activity = task.getInputData().get("activity_type");
            if (activity == null) {
                activity = task.getInputData().get("activityType");
            }
            if (activity != null && !String.valueOf(activity).isBlank()) {
                return String.valueOf(activity);
            }
        }
        return task.getName();
    }

    @SuppressWarnings("unchecked")
    private static String readManualAuditDecision(Map<String, Object> outputData) {
        if (outputData == null) {
            return null;
        }
        Object raw = outputData.get("manual_audit");
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        Object decision = map.get("decision");
        return decision != null ? ManualAuditDecisionType.normalize(String.valueOf(decision)) : null;
    }

    @Transactional
    public void cancelProcessInstance(String instanceId, String tenantId, String reason) {
        ProcessInstanceDocument process =
                processRepository
                        .findById(instanceId)
                        .filter(p -> tenantId.equals(p.getTenantId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Process instance not found"));

        process.setStatus("cancelled");
        process.setErrorMessage(reason);
        process.setCompletedAt(Instant.now());
        process.setUpdatedAt(Instant.now());
        processRepository.save(process);

        taskRepository.findByProcessInstanceIdAndTenantId(instanceId, tenantId).stream()
                .filter(task -> !TERMINAL_TASK_STATUSES.contains(normalize(task.getStatus())))
                .forEach(
                        task -> {
                            if (assetInventorySyncService != null
                                    && assetInventorySyncService.isEnabled()) {
                                assetInventorySyncService.releaseOpenForTask(task.getId());
                            }
                            applyStatusAndPhase(task, "cancelled");
                            task.setErrorMessage(reason);
                            task.setUpdatedAt(Instant.now());
                            taskRepository.save(task);
                        });

        if (process.getExecutionId() != null) {
            bpmnEngineClient.cancelExecution(
                    process.getExecutionId(), new BpmnCancelRequest(reason, tenantId));
        }
    }

    public boolean smartAutoAssign(String taskId, String tenantId) {
        return smartAutoAssign(taskId, tenantId, Set.of());
    }

    public boolean smartAutoAssign(String taskId, String tenantId, Set<String> excludeTechnicianIds) {
        TaskInstanceDocument task =
                taskRepository.findById(taskId).filter(t -> tenantId.equals(t.getTenantId())).orElse(null);
        if (task == null) {
            return false;
        }
        if (task.getAssignedTechnicianId() != null) {
            return true;
        }

        Set<String> excluded = new java.util.HashSet<>();
        if (excludeTechnicianIds != null) {
            excluded.addAll(excludeTechnicianIds);
        }
        excluded.addAll(rejectedTechnicianIds(task));

        // Synthesize a scheduling window when the task has no explicit times yet
        Instant windowStart = task.getScheduledStart() != null ? task.getScheduledStart() : Instant.now();
        if (task.getScheduledStart() == null) {
            task.setScheduledStart(windowStart);
        }
        if (task.getScheduledEnd() == null) {
            task.setScheduledEnd(slaDeadlineService.computeDeadline(task.getPriority(), windowStart));
            taskRepository.save(task);
        }
        Instant windowEnd = task.getScheduledEnd();

        List<String> requiredSkills =
                task.getRequiredSkills() != null ? task.getRequiredSkills() : List.of();
        // Planners often work remotely; don't let a tight field radius exclude the only skill matches.
        double radiusKm =
                isPlanningRoleAssignment(requiredSkills)
                        ? Math.max(autoAssignMaxDistanceKm, 5_000.0)
                        : autoAssignMaxDistanceKm;
        DispatchRequest req = new DispatchRequest(
                requiredSkills,
                resolveLocation(task),
                windowStart, windowEnd,
                task.getEstimatedDurationMinutes(),
                task.getPriority(),
                tenantId,
                radiusKm,
                null);

        List<DispatchCandidate> candidates = constraintBasedDispatcher.rankCandidates(req);

        // Preferred-technician boost: promote sibling-task technician if they pass constraints
        String preferred = findPreferredTechnicianForOrder(task, tenantId);
        List<DispatchCandidate> ranked = candidates;
        if (preferred != null && !excluded.contains(preferred)) {
            var prefCand = candidates.stream()
                    .filter(c -> c.constraintsPassed() && preferred.equals(c.technicianId()))
                    .findFirst();
            if (prefCand.isPresent()) {
                ranked = new ArrayList<>(candidates);
                ranked.remove(prefCand.get());
                ranked.add(0, prefCand.get());
            }
        }

        DispatchCandidate best = ranked.stream()
                .filter(DispatchCandidate::constraintsPassed)
                .filter(c -> c.technicianId() == null || !excluded.contains(c.technicianId()))
                .findFirst()
                .orElse(null);
        if (best == null) {
            log.info("No suitable technician found for task {} (excluded={})", taskId, excluded);
            return false;
        }

        String technicianId = best.technicianId();
        if (!vendorServiceClient.assignTask(taskId, technicianId)) {
            return false;
        }

        String fromTech = task.getAssignedTechnicianId();
        task.setAssignedTechnicianId(technicianId);
        // Preserve planning gate only for NETWORK_PLAN (and similar) activities
        String priorPhase = task.getOperationalPhase();
        boolean preservePlanningPending =
                OperationalPhase.PLANNING_PENDING.wireValue().equals(priorPhase)
                        && planningIntegrationProperties != null
                        && planningIntegrationProperties.isPlanningActivityType(
                                PlanningCoordinationService.resolveActivityType(task));
        applyStatusAndPhase(task, "assigned");
        if (preservePlanningPending) {
            task.setOperationalPhase(priorPhase);
        }
        task.setTravelTimeMinutes(best.travelEtaMinutes());
        task.setAssignmentScore(best.score());
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);
        boolean afterReject = !excluded.isEmpty();
        assignmentAuditService.record(
                tenantId,
                taskId,
                fromTech,
                technicianId,
                afterReject ? AssignmentAuditService.SOURCE_REASSIGN : AssignmentAuditService.SOURCE_AUTO,
                afterReject ? "auto_reassign_after_reject" : "smart_auto_assign",
                "system");
        log.info("Auto-assigned task {} to technician {} (score={})", taskId, technicianId, best.score());
        notificationService.notifyTaskAssigned(technicianId, taskId, task.getName(), tenantId);
        if (agentOrchestrationService != null) {
            agentOrchestrationService.runShadowComparisonForTask(taskId, technicianId);
        }
        notifyCrmTaskStarted(task);
        return true;
    }

    @SuppressWarnings("unchecked")
    private static List<String> rejectedTechnicianIds(TaskInstanceDocument task) {
        if (task.getInputData() == null) {
            return List.of();
        }
        Object raw = task.getInputData().get(REJECTED_TECHS_KEY);
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        for (Object item : list) {
            if (item != null && !String.valueOf(item).isBlank()) {
                ids.add(String.valueOf(item));
            }
        }
        return ids;
    }

    private void notifyCrmTaskStarted(TaskInstanceDocument task) {
        String orderId = task.getOrderId();
        if (orderId == null && task.getProcessInstanceId() != null) {
            orderId =
                    processRepository
                            .findById(task.getProcessInstanceId())
                            .map(ProcessInstanceDocument::getOrderId)
                            .orElse(null);
        }
        if (orderId != null) {
            crmStatusSyncService.onTaskStartedIfNeeded(orderId, null);
        }
    }

    private void notifyCrmOperationalMilestone(TaskInstanceDocument task, String operationalPhase) {
        if (crmStatusSyncService == null || task == null || operationalPhase == null) {
            return;
        }
        String orderId = task.getOrderId();
        if (orderId == null && task.getProcessInstanceId() != null) {
            orderId =
                    processRepository
                            .findById(task.getProcessInstanceId())
                            .map(ProcessInstanceDocument::getOrderId)
                            .orElse(null);
        }
        if (orderId != null) {
            crmStatusSyncService.onOperationalMilestone(orderId, operationalPhase, null);
        }
    }

    private ProcessInstanceResponse withTaskIds(ProcessInstanceDocument doc) {
        List<String> taskIds =
                taskRepository.findByProcessInstanceIdAndTenantId(doc.getId(), doc.getTenantId()).stream()
                        .map(TaskInstanceDocument::getId)
                        .toList();
        return ProcessMapper.toProcessResponse(doc, taskIds);
    }

    private TaskInstanceDocument findTask(String id, String tenantId) {
        return taskRepository
                .findById(id)
                .filter(t -> tenantId.equals(t.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private TaskInstanceDocument createTaskFromBpmn(
            String processInstanceId, Map<String, Object> taskData, Map<String, Object> processInput, String tenantId) {
        Map<String, Object> mergedInput =
                mergeTaskInputData(processInput, mapOrEmpty(taskData.get("input_data")));
        TaskInstanceCreate create =
                new TaskInstanceCreate(
                        stringVal(taskData.get("task_definition_id")),
                        processInstanceId,
                        stringVal(taskData.get("bpmn_task_id")),
                        stringVal(taskData.get("name")),
                        stringVal(taskData.getOrDefault("task_type", "user_task")),
                        mergedInput,
                        listOfStrings(taskData.get("required_skills")),
                        intVal(taskData.get("estimated_duration_minutes"), 60),
                        stringVal(taskData.get("priority")),
                        locationFromInputOrNull(mergedInput),
                        "pending");
        return persistNewTask(mapTaskCreate(create, tenantId));
    }

    private TaskInstanceDocument createTaskFromBlueprint(
            ProcessInstanceDocument instance,
            Map<String, Object> taskData,
            Map<String, Object> inputData,
            String tenantId) {
        Map<String, Object> mergedInput =
                mergeTaskInputData(inputData, mapOrEmpty(taskData.get("input_data")));
        TaskInstanceCreate create =
                new TaskInstanceCreate(
                        stringVal(taskData.get("task_definition_id")),
                        instance.getId(),
                        stringVal(taskData.get("bpmn_task_id")),
                        stringVal(taskData.get("name")),
                        stringVal(taskData.getOrDefault("task_type", "userTask")),
                        mergedInput,
                        listOfStrings(taskData.get("required_skills")),
                        intVal(taskData.get("estimated_duration_minutes"), 60),
                        stringVal(taskData.get("priority")),
                        locationFromInputOrNull(mergedInput),
                        "pending");
        return persistNewTask(mapTaskCreate(create, tenantId));
    }

    /**
     * {@code fiber_equipment_replacement} work orders show three field tasks up front: Fiber
     * Install, Repair Equipment, and Verify equipment. On-activation materialization otherwise
     * keeps a single task and leaves the others in the pending list.
     */
    private List<String> ensureFiberInstallAndRepairTasks(
            ProcessInstanceDocument instance, Map<String, Object> inputData, String tenantId) {
        Set<String> existing =
                taskRepository.findByProcessInstanceIdAndTenantId(instance.getId(), tenantId).stream()
                        .map(TaskInstanceDocument::getBpmnTaskId)
                        .filter(id -> id != null && !id.isBlank())
                        .collect(Collectors.toSet());
        List<String> created = new ArrayList<>();
        for (Map<String, Object> task : fiberEquipmentStartTasks()) {
            String bpmnId = stringVal(task.get("bpmn_task_id"));
            if (bpmnId != null && existing.contains(bpmnId)) {
                continue;
            }
            created.add(createTaskFromBlueprint(instance, task, inputData, tenantId).getId());
        }
        return created;
    }

    private static boolean isFiberEquipmentReplacement(String processId) {
        return processId != null && "fiber_equipment_replacement".equalsIgnoreCase(processId.trim());
    }

    private static boolean isFiberInstallOrRepairBlueprint(Map<String, Object> task) {
        String id = stringVal(task.get("bpmn_task_id"));
        return "fiber-install".equals(id) || "repair_equipment".equals(id) || "verify_equipment".equals(id);
    }

    private static List<Map<String, Object>> fiberEquipmentStartTasks() {
        return List.of(
                startTask("fiber-install", "Fiber Install"),
                startTask("repair_equipment", "Repair Equipment"),
                startTask("verify_equipment", "Verify equipment"));
    }

    private static Map<String, Object> startTask(String id, String name) {
        Map<String, Object> task = new LinkedHashMap<>();
        task.put("bpmn_task_id", id);
        task.put("task_definition_id", id);
        task.put("name", name);
        task.put("task_type", "user_task");
        task.put("priority", "high");
        task.put("estimated_duration_minutes", 60);
        task.put("required_skills", List.of());
        task.put("input_data", Map.of());
        return task;
    }

    private TaskInstanceDocument createDemoTask(
            ProcessInstanceDocument instance, Map<String, Object> inputData, String tenantId) {
        TaskInstanceCreate create =
                new TaskInstanceCreate(
                        "fiber-install-def",
                        instance.getId(),
                        "fiber-install",
                        "Fiber Installation (Demo)",
                        "userTask",
                        inputData,
                        List.of("Fiber", "Installation"),
                        120,
                        "high",
                        null,
                        "pending");
        return persistNewTask(mapTaskCreate(create, tenantId));
    }

    private List<String> materializeBlueprints(
            ProcessInstanceDocument instance,
            List<Map<String, Object>> blueprints,
            Map<String, Object> inputData,
            String tenantId,
            ProcessOrchestrationSettings settings,
            List<Map<String, Object>> pendingOut,
            boolean fromEngine) {
        List<String> createdIds = new ArrayList<>();
        if (blueprints == null || blueprints.isEmpty()) {
            return createdIds;
        }
        List<Map<String, Object>> queue = new ArrayList<>(blueprints);
        if (settings.materializeOnActivation()) {
            List<Map<String, Object>> fieldTasks =
                    blueprints.stream().filter(ProcessService::isFieldTaskBlueprint).toList();
            if (!fieldTasks.isEmpty()) {
                queue = new ArrayList<>(fieldTasks);
            }
            createdIds.add(createFromBlueprint(instance, queue.remove(0), inputData, tenantId, fromEngine).getId());
            queue.forEach(task -> pendingOut.add(copyBlueprint(task)));
            return createdIds;
        }
        for (Map<String, Object> taskData : queue) {
            createdIds.add(createFromBlueprint(instance, taskData, inputData, tenantId, fromEngine).getId());
        }
        return createdIds;
    }

    private TaskInstanceDocument createFromBlueprint(
            ProcessInstanceDocument instance,
            Map<String, Object> taskData,
            Map<String, Object> inputData,
            String tenantId,
            boolean fromEngine) {
        if (fromEngine) {
            return createTaskFromBpmn(instance.getId(), taskData, inputData, tenantId);
        }
        return createTaskFromBlueprint(instance, taskData, inputData, tenantId);
    }

    private void activateEngineTasks(
            String processInstanceId, String tenantId, List<Map<String, Object>> nextTasks) {
        if (processInstanceId == null || nextTasks == null || nextTasks.isEmpty()) {
            return;
        }
        processRepository
                .findById(processInstanceId)
                .ifPresent(
                        process -> {
                            List<TaskInstanceDocument> existing =
                                    taskRepository.findByProcessInstanceIdAndTenantId(processInstanceId, tenantId);
                            java.util.Set<String> knownIds =
                                    existing.stream()
                                            .map(TaskInstanceDocument::getBpmnTaskId)
                                            .filter(id -> id != null && !id.isBlank())
                                            .collect(Collectors.toSet());
                            List<String> taskIds =
                                    process.getTasks() != null
                                            ? new ArrayList<>(process.getTasks())
                                            : new ArrayList<>();
                            boolean autoAssign =
                                    Boolean.TRUE.equals(
                                            process.getExecutionData() != null
                                                    ? process.getExecutionData()
                                                            .get(ProcessOrchestrationSettings.AUTO_ASSIGN_EFFECTIVE_KEY)
                                                    : null);
                            for (Map<String, Object> blueprint : nextTasks) {
                                if (!isFieldTaskBlueprint(blueprint)) {
                                    continue;
                                }
                                String bpmnId = stringVal(blueprint.get("bpmn_task_id"));
                                if (bpmnId != null && knownIds.contains(bpmnId)) {
                                    reopenTerminalTask(existing, bpmnId, tenantId);
                                    continue;
                                }
                                TaskInstanceDocument created =
                                        createTaskFromBlueprint(process, blueprint, process.getInputData(), tenantId);
                                taskIds.add(created.getId());
                                if (created.getBpmnTaskId() != null) {
                                    knownIds.add(created.getBpmnTaskId());
                                }
                                if (autoAssign) {
                                    smartAutoAssign(created.getId(), tenantId);
                                }
                            }
                            process.setTasks(taskIds);
                            process.setUpdatedAt(Instant.now());
                            processRepository.save(process);
                        });
    }

    private void activateNextPendingTask(String processInstanceId, String tenantId) {
        if (processInstanceId == null) {
            return;
        }
        processRepository
                .findById(processInstanceId)
                .ifPresent(
                        process -> {
                            if (!settingsOf(process).materializeOnActivation()) {
                                return;
                            }
                            List<Map<String, Object>> pending = pendingBlueprints(process);
                            if (pending.isEmpty()) {
                                return;
                            }
                            Map<String, Object> next = pending.remove(0);
                            TaskInstanceDocument created =
                                    createTaskFromBlueprint(process, next, process.getInputData(), tenantId);
                            List<String> taskIds =
                                    process.getTasks() != null
                                            ? new ArrayList<>(process.getTasks())
                                            : new ArrayList<>();
                            taskIds.add(created.getId());
                            process.setTasks(taskIds);
                            Map<String, Object> executionData =
                                    process.getExecutionData() != null
                                            ? new HashMap<>(process.getExecutionData())
                                            : new HashMap<>();
                            executionData.put(ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY, pending);
                            process.setExecutionData(executionData);
                            process.setUpdatedAt(Instant.now());
                            processRepository.save(process);
                            Object autoAssign =
                                    executionData.get(ProcessOrchestrationSettings.AUTO_ASSIGN_EFFECTIVE_KEY);
                            if (Boolean.TRUE.equals(autoAssign)) {
                                smartAutoAssign(created.getId(), tenantId);
                            }
                        });
    }

    private ProcessOrchestrationSettings settingsForProcess(String processInstanceId) {
        if (processInstanceId == null) {
            return ProcessOrchestrationSettings.defaults();
        }
        return processRepository.findById(processInstanceId).map(this::settingsOf).orElse(ProcessOrchestrationSettings.defaults());
    }

    private ProcessOrchestrationSettings settingsOf(ProcessInstanceDocument process) {
        if (process.getExecutionData() == null) {
            return ProcessOrchestrationSettings.defaults();
        }
        return ProcessOrchestrationSettings.fromStored(
                process.getExecutionData().get(ProcessOrchestrationSettings.EXECUTION_KEY));
    }

    private static boolean hasPendingBlueprints(ProcessInstanceDocument process) {
        return !pendingBlueprints(process).isEmpty();
    }

    private static List<Map<String, Object>> pendingBlueprints(ProcessInstanceDocument process) {
        if (process.getExecutionData() == null) {
            return List.of();
        }
        Object raw = process.getExecutionData().get(ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY);
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                Map<String, Object> copied = new HashMap<>();
                map.forEach((k, v) -> copied.put(String.valueOf(k), v));
                pending.add(copied);
            }
        }
        return pending;
    }

    private boolean evidenceAuditEnvironmentEnabled() {
        return evidenceAuditProperties != null && evidenceAuditProperties.enabled();
    }

    static boolean isMessageCatchBlueprint(Map<String, Object> taskData) {
        if (taskData == null) {
            return false;
        }
        if (Boolean.TRUE.equals(taskData.get("wait"))) {
            return true;
        }
        String type = stringVal(taskData.getOrDefault("task_type", "")).toLowerCase(Locale.ROOT).replace('-', '_');
        return type.contains("catch") || type.contains("intermediate_catch");
    }

    private static boolean isFieldTaskBlueprint(Map<String, Object> taskData) {
        if (isMessageCatchBlueprint(taskData)) {
            return false;
        }
        String type = stringVal(taskData.getOrDefault("task_type", "user_task")).toLowerCase().replace('-', '_');
        return !type.contains("service")
                && !type.contains("script")
                && !type.contains("send")
                && !type.contains("business_rule")
                && !type.contains("receive");
    }

    private static Map<String, Object> copyBlueprint(Map<String, Object> taskData) {
        return new HashMap<>(taskData);
    }

    /** Persists a new task and optionally notifies the planning system. */
    private TaskInstanceDocument persistNewTask(TaskInstanceDocument doc) {
        if (doc.getOrderId() == null && doc.getProcessInstanceId() != null) {
            processRepository
                    .findById(doc.getProcessInstanceId())
                    .map(ProcessInstanceDocument::getOrderId)
                    .ifPresent(doc::setOrderId);
        }
        TaskInstanceDocument saved = taskRepository.save(doc);
        if (planningCoordinationService != null) {
            planningCoordinationService.onTaskCreated(saved);
            saved = taskRepository.findById(saved.getId()).orElse(saved);
        }
        if (pendingExternalResultAttacher != null) {
            pendingExternalResultAttacher.onTaskCreated(saved);
        }
        return saved;
    }

    @Autowired(required = false)
    void setPendingExternalResultAttacher(PendingExternalResultAttacher pendingExternalResultAttacher) {
        this.pendingExternalResultAttacher = pendingExternalResultAttacher;
    }

    public boolean isWaitingForExternalTestResult(String processInstanceId) {
        if (processInstanceId == null) {
            return false;
        }
        return processRepository.findById(processInstanceId).map(this::isWaitingForExternalTestResult).orElse(false);
    }

    /**
     * Correlates {@code externalTestResultReceived} and advances the waiting process. Does not
     * complete the acceptance user task; technicians still finish it through {@link #completeTask}.
     */
    @Transactional
    public BpmnAdvanceResponse correlateExternalTestResult(
            String processInstanceId, String tenantId, Map<String, Object> variables) {
        ProcessInstanceDocument process =
                processRepository
                        .findById(processInstanceId)
                        .filter(p -> tenantId.equals(p.getTenantId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Process instance not found"));
        if (!isWaitingForExternalTestResult(process)) {
            throw new BusinessRuleViolationException(
                    "Process instance " + processInstanceId + " is not waiting for an external test result");
        }
        ProcessOrchestrationSettings settings = settingsOf(process);
        boolean evaluateGateways =
                bpmnOrchestrationMode.evaluateGateways(settings.shouldEvaluateGatewayConditions());
        Map<String, Object> engineVars =
                settings.applyEngineVariables(
                        variables != null ? variables : Map.of(),
                        evidenceAuditEnvironmentEnabled(),
                        evaluateGateways);
        Map<String, Object> input =
                process.getInputData() != null ? new HashMap<>(process.getInputData()) : new HashMap<>();
        input.putAll(engineVars);
        process.setInputData(input);

        BpmnAdvanceResponse advance =
                bpmnEngineClient.correlateMessage(
                        ExternalTestResultBpmn.MESSAGE_NAME,
                        new BpmnMessageCorrelateRequest(
                                process.getId(),
                                process.getExecutionId(),
                                input,
                                tenantId,
                                process.getProcessId()));
        if (advance == null) {
            throw new BusinessRuleViolationException("BPMN engine did not accept the external test result message");
        }

        clearExternalTestResultWait(process);
        String status = stringVal(engineVars.get(ExternalTestResultBpmn.VAR_STATUS));
        if ("failed".equalsIgnoreCase(status) || "error".equalsIgnoreCase(status)) {
            cancelOpenAcceptanceTasks(process, tenantId, status);
        }

        if (bpmnOrchestrationMode.drainServiceTasks()
                && serviceTaskDispatcher != null
                && advance.hasNextTasks()) {
            advance =
                    serviceTaskDispatcher.drainServiceTasks(
                            process, null, tenantId, advance.tasks(), input);
        }
        if (settings.materializeOnActivation() && advance.hasNextTasks()) {
            activateEngineTasks(process.getId(), tenantId, advance.tasks());
        }
        ProcessInstanceDocument refreshed = processRepository.findById(process.getId()).orElse(process);
        handleExternalTestResultWait(refreshed, tenantId, advance.tasks());
        if (advance.processCompleted()) {
            checkAndCompleteProcess(process.getId(), tenantId);
        }
        syncOrderEmbeddedView(process.getId(), tenantId);
        return advance;
    }

    private void assertAcceptanceReadyForCompletion(TaskInstanceDocument task) {
        if (task == null
                || !ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION.equals(task.getTaskDefinitionId())) {
            return;
        }
        if (isWaitingForExternalTestResult(task.getProcessInstanceId())) {
            throw new BusinessRuleViolationException(
                    "Acceptance task cannot be completed until the external test result is received.");
        }
    }

    private void handleExternalTestResultWait(
            ProcessInstanceDocument process, String tenantId, List<Map<String, Object>> nextTasks) {
        if (process == null) {
            return;
        }
        Map<String, Object> catchBlueprint = firstCatchBlueprint(nextTasks);
        if (catchBlueprint == null) {
            return;
        }
        Map<String, Object> executionData =
                process.getExecutionData() != null ? new HashMap<>(process.getExecutionData()) : new HashMap<>();
        Map<String, Object> wait = new LinkedHashMap<>();
        wait.put("messageName", ExternalTestResultBpmn.MESSAGE_NAME);
        wait.put(
                "catchEventId",
                stringVal(catchBlueprint.getOrDefault("bpmn_task_id", ExternalTestResultBpmn.CATCH_EVENT_ID)));
        wait.put("acceptanceTaskDefinitionId", ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION);
        executionData.put(ExternalTestResultBpmn.WAIT_KEY, wait);
        process.setExecutionData(executionData);
        process.setCurrentState(ExternalTestResultBpmn.CATCH_EVENT_ID);
        process.setUpdatedAt(Instant.now());
        processRepository.save(process);
        TaskInstanceDocument acceptance = ensureAcceptanceTaskOpen(process, tenantId);
        scheduleSignalReadyResults(acceptance);
    }

    private TaskInstanceDocument ensureAcceptanceTaskOpen(ProcessInstanceDocument process, String tenantId) {
        List<TaskInstanceDocument> existing =
                taskRepository.findByProcessInstanceIdAndTenantId(process.getId(), tenantId);
        Optional<TaskInstanceDocument> open =
                existing.stream()
                        .filter(task -> ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION.equals(
                                task.getTaskDefinitionId()))
                        .filter(task -> !isClosedTaskStatus(task.getStatus()))
                        .findFirst();
        if (open.isPresent()) {
            return open.get();
        }
        Optional<TaskInstanceDocument> terminal =
                existing.stream()
                        .filter(task -> ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION.equals(
                                task.getTaskDefinitionId()))
                        .findFirst();
        if (terminal.isPresent()) {
            TaskInstanceDocument task = terminal.get();
            applyStatusAndPhase(task, "pending");
            task.setActualEnd(null);
            task.setErrorMessage(null);
            task.setUpdatedAt(Instant.now());
            taskRepository.save(task);
            if (pendingExternalResultAttacher != null) {
                pendingExternalResultAttacher.onTaskCreated(task);
            }
            return task;
        }
        Map<String, Object> blueprint = new LinkedHashMap<>();
        blueprint.put("bpmn_task_id", ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION);
        blueprint.put("task_definition_id", ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION);
        blueprint.put("name", "Fiber acceptance test");
        blueprint.put("task_type", "user_task");
        blueprint.put("required_skills", List.of("field_technician"));
        TaskInstanceDocument created =
                createTaskFromBlueprint(process, blueprint, process.getInputData(), tenantId);
        List<String> taskIds = process.getTasks() != null ? new ArrayList<>(process.getTasks()) : new ArrayList<>();
        taskIds.add(created.getId());
        process.setTasks(taskIds);
        process.setUpdatedAt(Instant.now());
        processRepository.save(process);
        Object autoAssign =
                process.getExecutionData() != null
                        ? process.getExecutionData().get(ProcessOrchestrationSettings.AUTO_ASSIGN_EFFECTIVE_KEY)
                        : null;
        if (Boolean.TRUE.equals(autoAssign)) {
            smartAutoAssign(created.getId(), tenantId);
        }
        return created;
    }

    @Autowired(required = false)
    @Lazy
    void setBpmnSignalService(ExternalTestResultBpmnSignalService bpmnSignalService) {
        this.bpmnSignalService = bpmnSignalService;
    }

    private void scheduleSignalReadyResults(TaskInstanceDocument task) {
        if (bpmnSignalService == null || task == null || task.getId() == null) {
            return;
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            bpmnSignalService.signalReadyResultsForTask(task.getId());
                        }
                    });
        } else {
            bpmnSignalService.signalReadyResultsForTask(task.getId());
        }
    }

    private void cancelOpenAcceptanceTasks(ProcessInstanceDocument process, String tenantId, String status) {
        taskRepository.findByProcessInstanceIdAndTenantId(process.getId(), tenantId).stream()
                .filter(task -> ExternalTestResultBpmn.ACCEPTANCE_TASK_DEFINITION.equals(task.getTaskDefinitionId()))
                .filter(task -> !isClosedTaskStatus(task.getStatus()))
                .forEach(
                        task -> {
                            applyStatusAndPhase(task, "cancelled");
                            task.setErrorMessage("External test result " + status);
                            task.setUpdatedAt(Instant.now());
                            taskRepository.save(task);
                        });
    }

    private void reopenTerminalTask(List<TaskInstanceDocument> existing, String bpmnId, String tenantId) {
        existing.stream()
                .filter(task -> bpmnId.equals(task.getBpmnTaskId()))
                .filter(task -> isClosedTaskStatus(task.getStatus()))
                .findFirst()
                .ifPresent(
                        task -> {
                            applyStatusAndPhase(task, "pending");
                            task.setActualEnd(null);
                            task.setErrorMessage(null);
                            task.setUpdatedAt(Instant.now());
                            taskRepository.save(task);
                        });
    }

    private void clearExternalTestResultWait(ProcessInstanceDocument process) {
        Map<String, Object> executionData =
                process.getExecutionData() != null ? new HashMap<>(process.getExecutionData()) : new HashMap<>();
        executionData.remove(ExternalTestResultBpmn.WAIT_KEY);
        process.setExecutionData(executionData);
        process.setUpdatedAt(Instant.now());
        processRepository.save(process);
    }

    private boolean isWaitingForExternalTestResult(ProcessInstanceDocument process) {
        if (process == null || process.getExecutionData() == null) {
            return false;
        }
        return process.getExecutionData().get(ExternalTestResultBpmn.WAIT_KEY) instanceof Map<?, ?>;
    }

    private static Map<String, Object> firstCatchBlueprint(List<Map<String, Object>> tasks) {
        if (tasks == null) {
            return null;
        }
        for (Map<String, Object> task : tasks) {
            if (isMessageCatchBlueprint(task)) {
                return task;
            }
        }
        return null;
    }

    private static boolean isClosedTaskStatus(String status) {
        if (status == null) {
            return false;
        }
        String normalized = status.trim().toLowerCase(Locale.ROOT);
        return TERMINAL_TASK_STATUSES.contains(normalized)
                || "closed".equals(normalized)
                || "waived".equals(normalized);
    }

    private TaskInstanceDocument mapTaskCreate(TaskInstanceCreate data, String tenantId) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(IdGenerator.newId());
        doc.setTaskDefinitionId(data.taskDefinitionId());
        doc.setProcessInstanceId(data.processInstanceId());
        doc.setBpmnTaskId(data.bpmnTaskId());
        doc.setName(data.name());
        doc.setTaskType(data.taskType());
        doc.setInputData(data.inputData() != null ? new HashMap<>(data.inputData()) : new HashMap<>());
        doc.setRequiredSkills(
                data.requiredSkills() != null ? new ArrayList<>(data.requiredSkills()) : new ArrayList<>());
        doc.setEstimatedDurationMinutes(
                data.estimatedDurationMinutes() != null ? data.estimatedDurationMinutes() : 60);
        doc.setPriority(data.priority() != null ? data.priority() : "medium");
        doc.setLocation(data.location());
        applyStatusAndPhase(doc, data.status() != null ? data.status() : "pending");
        doc.setTenantId(tenantId);
        Instant start = Instant.now();
        doc.setScheduledStart(start);
        doc.setScheduledEnd(slaDeadlineService.computeDeadline(doc.getPriority(), start));
        return doc;
    }

    private void applyTaskUpdate(TaskInstanceDocument doc, TaskInstanceUpdate update) {
        if (update.status() != null) {
            doc.setStatus(update.status());
        }
        if (update.operationalPhase() != null) {
            doc.setOperationalPhase(OperationalPhase.parse(update.operationalPhase()).wireValue());
        } else if (update.status() != null) {
            doc.setOperationalPhase(OperationalPhaseMapper.defaultPhaseForStatus(update.status()));
        }
        if (update.assignedTechnicianId() != null) {
            doc.setAssignedTechnicianId(update.assignedTechnicianId());
        }
        if (update.assignedLeadId() != null) {
            doc.setAssignedLeadId(update.assignedLeadId());
        }
        if (update.scheduledStart() != null) {
            doc.setScheduledStart(update.scheduledStart());
        }
        if (update.scheduledEnd() != null) {
            doc.setScheduledEnd(update.scheduledEnd());
        }
        if (update.actualStart() != null) {
            doc.setActualStart(update.actualStart());
        }
        if (update.actualEnd() != null) {
            doc.setActualEnd(update.actualEnd());
        }
        if (update.outputData() != null) {
            doc.setOutputData(update.outputData());
        }
        if (update.notes() != null) {
            doc.setNotes(update.notes());
        }
        if (update.errorMessage() != null) {
            doc.setErrorMessage(update.errorMessage());
        }
    }

    /** Sets public status and syncs the default operational phase derived from that status. */
    private static void applyStatusAndPhase(TaskInstanceDocument doc, String status) {
        doc.setStatus(status);
        doc.setOperationalPhase(OperationalPhaseMapper.defaultPhaseForStatus(status));
    }

    private void enforceVisionCanComplete(
            TaskInstanceDocument task, String tenantId, ProcessOrchestrationSettings settings) {
        if (!settings.allows(settings.vision(), true)) {
            return;
        }
        if (!hasVisionProfile(task)) {
            return;
        }
        try {
            TaskEvaluationResponse evaluation = taskEvaluationService.evaluateTask(task.getId(), tenantId);
            if (!evaluation.canComplete()) {
                String message = evaluation.message();
                throw new BusinessRuleViolationException(
                        message != null && !message.isBlank()
                                ? message
                                : "Photo validation must pass before this task can be completed.");
            }
        } catch (IOException e) {
            throw new BusinessRuleViolationException("Photo validation could not be evaluated: " + e.getMessage());
        }
    }

    /** True when this task definition has a vision validation profile (photo / AI evidence). */
    private boolean hasVisionProfile(TaskInstanceDocument task) {
        String taskDefinitionId = task.getTaskDefinitionId();
        return taskDefinitionId != null
                && !taskDefinitionId.isBlank()
                && visionConfigService.hasValidationProfile(taskDefinitionId);
    }

    private SequenceCheck canCompleteInSequence(TaskInstanceDocument task, String tenantId) {
        List<TaskInstanceDocument> ordered = orderedTasks(task.getProcessInstanceId(), tenantId);
        int idx =
                ordered.stream()
                        .map(TaskInstanceDocument::getId)
                        .toList()
                        .indexOf(task.getId());
        if (idx <= 0) {
            return new SequenceCheck(true, null);
        }
        Optional<TaskInstanceDocument> blocking =
                ordered.subList(0, idx).stream()
                        .filter(t -> !Set.of("completed", "cancelled").contains(normalize(t.getStatus())))
                        .findFirst();
        return blocking
                .map(b -> new SequenceCheck(false, b.getName() != null ? b.getName() : b.getId()))
                .orElse(new SequenceCheck(true, null));
    }

    private List<TaskInstanceDocument> orderedTasks(String processInstanceId, String tenantId) {
        List<TaskInstanceDocument> tasks =
                new ArrayList<>(taskRepository.findByProcessInstanceIdAndTenantId(processInstanceId, tenantId));
        ProcessInstanceDocument process = processRepository.findById(processInstanceId).orElse(null);
        if (process != null && process.getTasks() != null && !process.getTasks().isEmpty()) {
            Map<String, Integer> rank =
                    process.getTasks().stream()
                            .collect(Collectors.toMap(id -> id, process.getTasks()::indexOf));
            tasks.sort(
                    Comparator.comparingInt((TaskInstanceDocument t) -> rank.getOrDefault(t.getId(), Integer.MAX_VALUE)));
            return tasks;
        }
        tasks.sort(
                Comparator.comparing(
                                TaskInstanceDocument::getCreatedAt,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(TaskInstanceDocument::getId));
        return tasks;
    }

    private void checkAndCompleteProcess(String processInstanceId, String tenantId) {
        ProcessInstanceDocument process = processRepository.findById(processInstanceId).orElse(null);
        if (process != null && hasPendingBlueprints(process)) {
            return;
        }
        List<TaskInstanceDocument> tasks =
                taskRepository.findByProcessInstanceIdAndTenantId(processInstanceId, tenantId);
        if (tasks.isEmpty()) {
            return;
        }
        boolean allTerminal =
                closurePolicy != null
                        ? closurePolicy.areTasksTerminalForClose(tasks)
                        : tasks.stream()
                                .allMatch(t -> TERMINAL_TASK_STATUSES.contains(normalize(t.getStatus())));
        if (!allTerminal) {
            return;
        }
        String processStatus =
                tasks.stream().anyMatch(t -> "failed".equals(normalize(t.getStatus()))) ? "failed" : "completed";

        processRepository
                .findById(processInstanceId)
                .ifPresent(
                        instance -> {
                            instance.setStatus(processStatus);
                            instance.setCompletedAt(Instant.now());
                            instance.setUpdatedAt(Instant.now());
                            processRepository.save(instance);
                            log.info("Process instance {} auto-completed as {}", processInstanceId, processStatus);
                            if (instance.getOrderId() != null) {
                                checkAndCompleteOrder(instance.getOrderId(), tenantId);
                            }
                        });
    }

    private void checkAndCompleteOrder(String orderId, String tenantId) {
        List<ProcessInstanceDocument> processes = processRepository.findByOrder(tenantId, orderId);
        if (processes.isEmpty()) {
            return;
        }
        boolean allDone =
                processes.stream()
                        .allMatch(p -> TERMINAL_PROCESS_STATUSES.contains(normalize(p.getStatus())));
        if (!allDone) {
            return;
        }
        String orderStatus =
                processes.stream().anyMatch(p -> "failed".equals(normalize(p.getStatus())))
                        ? "failed"
                        : "completed";
        if ("completed".equals(orderStatus) && !faultyDeviceWarehouseReturnAllowsClose(orderId, tenantId)) {
            log.info(
                    "Order {} stays open: faulty device has not been confirmed returned to the warehouse",
                    orderId);
            return;
        }
        if ("completed".equals(orderStatus)
                && closurePolicy != null
                && closurePolicy.isEnabled()
                && closurePolicy.properties().requireExternalResults()) {
            List<TaskInstanceDocument> orderTasks = taskRepository.findByOrderIdAndTenantId(orderId, tenantId);
            if (!closurePolicy.allowsWorkOrderClose(orderId, orderTasks)) {
                log.info(
                        "Order {} stays open: required external test results are missing or not passed",
                        orderId);
                return;
            }
        }
        orderIntegrationClient.updateOrderStatus(orderId, orderStatus);
    }

    /**
     * Mirror live process/task rows into {@code orders.process_instances} JSONB so list/nested
     * Orders UI stays current after completes (without requiring GET /orders/{id}/details).
     */
    private void syncOrderEmbeddedView(String processInstanceId, String tenantId) {
        if (processInstanceId == null || processInstanceId.isBlank()) {
            return;
        }
        ProcessInstanceDocument process = processRepository.findById(processInstanceId).orElse(null);
        if (process == null || process.getOrderId() == null || process.getOrderId().isBlank()) {
            return;
        }
        String orderId = process.getOrderId();
        List<Map<String, Object>> processMaps = new ArrayList<>();
        int totalTasks = 0;
        int completedTasks = 0;
        for (ProcessInstanceDocument p : processRepository.findByOrder(tenantId, orderId)) {
            List<TaskInstanceResponse> tasks = getTaskInstancesByProcess(p.getId(), tenantId);
            totalTasks += tasks.size();
            completedTasks +=
                    (int) tasks.stream().filter(t -> "completed".equals(normalize(t.status()))).count();
            Map<String, Object> pMap = new LinkedHashMap<>();
            pMap.put("_id", p.getId());
            pMap.put("id", p.getId());
            pMap.put("process_id", p.getProcessId());
            pMap.put("process_definition_key", p.getProcessId());
            pMap.put("order_id", p.getOrderId());
            pMap.put("status", p.getStatus());
            pMap.put("priority", p.getPriority());
            pMap.put("started_at", p.getStartedAt() != null ? p.getStartedAt().toString() : null);
            pMap.put("created_at", p.getCreatedAt() != null ? p.getCreatedAt().toString() : null);
            pMap.put("updated_at", p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : null);
            List<Map<String, Object>> taskMaps = new ArrayList<>();
            for (TaskInstanceResponse t : tasks) {
                Map<String, Object> tm = new LinkedHashMap<>();
                tm.put("_id", t.id());
                tm.put("id", t.id());
                tm.put("name", t.name());
                tm.put("status", t.status());
                tm.put("task_definition_id", t.taskDefinitionId());
                tm.put("assigned_technician_id", t.assignedTechnicianId());
                tm.put("technician_name", t.technicianName());
                tm.put("technician_email", t.technicianEmail());
                tm.put("operational_phase", t.operationalPhase());
                tm.put(
                        "scheduled_start",
                        t.scheduledStart() != null ? t.scheduledStart().toString() : null);
                tm.put("created_at", t.createdAt() != null ? t.createdAt().toString() : null);
                tm.put("updated_at", t.updatedAt() != null ? t.updatedAt().toString() : null);
                taskMaps.add(tm);
            }
            pMap.put("tasks", taskMaps);
            processMaps.add(pMap);
        }
        orderIntegrationClient.syncEmbeddedProcessSnapshot(
                orderId,
                processMaps,
                totalTasks,
                completedTasks,
                !faultyDeviceWarehouseReturnAllowsClose(orderId, tenantId));
    }

    /**
     * Equipment-replacement orders close only after completion evidence records that the faulty
     * device was returned to the warehouse. Other orders are unaffected.
     */
    public boolean faultyDeviceWarehouseReturnAllowsClose(String orderId, String tenantId) {
        if (orderId == null || orderId.isBlank()) {
            return true;
        }
        if (!orderLinkedToFiberEquipmentReplacement(orderId, tenantId, null)) {
            return true;
        }
        for (ProcessInstanceDocument process : processRepository.findByOrder(tenantId, orderId)) {
            for (TaskInstanceDocument sibling :
                    taskRepository.findByProcessInstanceIdAndTenantId(process.getId(), tenantId)) {
                if (Boolean.TRUE.equals(
                        EvidencePayload.fromOutputData(sibling.getOutputData())
                                .faultyDeviceReturnedToWarehouse())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Blocks the task completion that would close a fiber equipment-replacement work order unless
     * this evidence, or an earlier task on the order, confirms the faulty device was returned.
     */
    private void assertFaultyDeviceWarehouseReturn(
            TaskInstanceDocument task, String tenantId, EvidencePayload evidence) {
        String orderId = orderIdOf(task);
        if (!orderLinkedToFiberEquipmentReplacement(orderId, tenantId, task.getProcessInstanceId())) {
            return;
        }
        if (!completionWouldCloseOrder(task, tenantId)) {
            return;
        }
        if (Boolean.TRUE.equals(evidence.faultyDeviceReturnedToWarehouse())) {
            return;
        }
        if (faultyDeviceReturnAlreadyRecorded(task, tenantId, orderId)) {
            return;
        }
        throw new BusinessRuleViolationException(
                "Work order cannot be completed until the faulty device is confirmed returned to the warehouse");
    }

    private boolean faultyDeviceReturnAlreadyRecorded(
            TaskInstanceDocument task, String tenantId, String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return false;
        }
        for (ProcessInstanceDocument process : processRepository.findByOrder(tenantId, orderId)) {
            for (TaskInstanceDocument sibling :
                    taskRepository.findByProcessInstanceIdAndTenantId(process.getId(), tenantId)) {
                if (sibling.getId().equals(task.getId())) {
                    continue;
                }
                if (Boolean.TRUE.equals(
                        EvidencePayload.fromOutputData(sibling.getOutputData())
                                .faultyDeviceReturnedToWarehouse())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * True when {@code orders.processes} includes a process instance whose {@code process_id} is
     * {@code fiber_equipment_replacement}. Falls back to processes stored against the order when
     * that list is empty.
     */
    private boolean orderLinkedToFiberEquipmentReplacement(
            String orderId, String tenantId, String processInstanceId) {
        if (orderId != null && !orderId.isBlank()) {
            var order = orderIntegrationClient.findOrder(orderId);
            if (order.isPresent()) {
                List<String> linked = order.get().getProcesses();
                if (linked != null && !linked.isEmpty()) {
                    return linked.stream()
                            .map(processRepository::findById)
                            .flatMap(Optional::stream)
                            .anyMatch(p -> isFiberEquipmentReplacement(p.getProcessId()));
                }
            }
            if (processRepository.findByOrder(tenantId, orderId).stream()
                    .anyMatch(p -> isFiberEquipmentReplacement(p.getProcessId()))) {
                return true;
            }
        }
        if (processInstanceId == null || processInstanceId.isBlank()) {
            return false;
        }
        return processRepository
                .findById(processInstanceId)
                .map(p -> isFiberEquipmentReplacement(p.getProcessId()))
                .orElse(false);
    }

    private boolean completionWouldCloseOrder(TaskInstanceDocument task, String tenantId) {
        String processInstanceId = task.getProcessInstanceId();
        if (processInstanceId == null || processInstanceId.isBlank()) {
            return false;
        }
        ProcessInstanceDocument process = processRepository.findById(processInstanceId).orElse(null);
        if (process == null || hasPendingBlueprints(process)) {
            return false;
        }
        List<TaskInstanceDocument> tasks =
                taskRepository.findByProcessInstanceIdAndTenantId(processInstanceId, tenantId);
        boolean processWouldFinish =
                tasks.stream()
                        .allMatch(
                                sibling ->
                                        sibling.getId().equals(task.getId())
                                                || TERMINAL_TASK_STATUSES.contains(normalize(sibling.getStatus())));
        if (!processWouldFinish) {
            return false;
        }
        String orderId = orderIdOf(task);
        if (orderId == null) {
            return true;
        }
        List<ProcessInstanceDocument> processes = processRepository.findByOrder(tenantId, orderId);
        if (processes.isEmpty()) {
            return true;
        }
        return processes.stream()
                .allMatch(
                        candidate ->
                                candidate.getId().equals(processInstanceId)
                                        || TERMINAL_PROCESS_STATUSES.contains(normalize(candidate.getStatus())));
    }

    private String orderIdOf(TaskInstanceDocument task) {
        if (task.getOrderId() != null && !task.getOrderId().isBlank()) {
            return task.getOrderId();
        }
        if (task.getProcessInstanceId() == null || task.getProcessInstanceId().isBlank()) {
            return null;
        }
        return processRepository
                .findById(task.getProcessInstanceId())
                .map(ProcessInstanceDocument::getOrderId)
                .orElse(null);
    }

    private String findPreferredTechnicianForOrder(TaskInstanceDocument task, String tenantId) {
        String orderId = task.getOrderId();
        if (orderId == null && task.getProcessInstanceId() != null) {
            orderId =
                    processRepository
                            .findById(task.getProcessInstanceId())
                            .map(ProcessInstanceDocument::getOrderId)
                            .orElse(null);
        }
        if (orderId == null) {
            return null;
        }
        for (ProcessInstanceDocument instance : processRepository.findByOrder(tenantId, orderId)) {
            for (TaskInstanceDocument sibling :
                    taskRepository.findByProcessInstanceIdAndTenantId(instance.getId(), tenantId)) {
                if (!Objects.equals(sibling.getId(), task.getId())
                        && sibling.getAssignedTechnicianId() != null) {
                    return sibling.getAssignedTechnicianId();
                }
            }
        }
        return null;
    }

    /**
     * Resolve service coordinates for dispatch: task.location → input_data.location → order
     * payload → Chicago demo default. Empty/zero coords previously made ranking skip or exclude
     * every candidate within {@code AUTO_ASSIGN_MAX_DISTANCE_KM}.
     */
    private Map<String, Object> resolveLocation(TaskInstanceDocument task) {
        Map<String, Object> fromTask = locationMapWithCoords(task.getLocation());
        if (!fromTask.isEmpty()) {
            return fromTask;
        }
        if (task.getInputData() != null) {
            Object loc = task.getInputData().get("location");
            if (loc instanceof Map<?, ?> map) {
                Map<String, Object> out = new HashMap<>();
                map.forEach((k, v) -> out.put(String.valueOf(k), v));
                Map<String, Object> normalized = locationMapWithCoords(out);
                if (!normalized.isEmpty()) {
                    return normalized;
                }
            }
        }
        String orderId = task.getOrderId();
        if (orderId == null && task.getProcessInstanceId() != null) {
            orderId =
                    processRepository
                            .findById(task.getProcessInstanceId())
                            .map(ProcessInstanceDocument::getOrderId)
                            .orElse(null);
        }
        Optional<Map<String, Object>> fromOrder = orderIntegrationClient.findOrderLocation(orderId);
        if (fromOrder.isPresent()) {
            return fromOrder.get();
        }
        // Demo / CRM fallback — keeps Chicago-seeded techs inside the radius gate
        return Map.of(
                "lat",
                41.878876,
                "lng",
                -87.635915,
                "address",
                "Chicago, IL (default)");
    }

    private static Map<String, Object> locationFromInputOrNull(Map<String, Object> inputData) {
        if (inputData == null) {
            return null;
        }
        Object loc = inputData.get("location");
        if (!(loc instanceof Map<?, ?> map) || map.isEmpty()) {
            return null;
        }
        Map<String, Object> out = new HashMap<>();
        map.forEach((k, v) -> out.put(String.valueOf(k), v));
        Map<String, Object> normalized = locationMapWithCoords(out);
        return normalized.isEmpty() ? null : normalized;
    }

    /** Non-empty only when lat/lng are present and not both ~0 (Null Island). */
    private static Map<String, Object> locationMapWithCoords(Map<String, Object> loc) {
        if (loc == null || loc.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> out = new HashMap<>(loc);
        if (out.get("lat") == null && out.get("latitude") != null) {
            out.put("lat", out.get("latitude"));
        }
        if (out.get("lng") == null && out.get("longitude") != null) {
            out.put("lng", out.get("longitude"));
        }
        if (out.get("lng") == null && out.get("lon") != null) {
            out.put("lng", out.get("lon"));
        }
        double lat = toCoordDouble(out.get("lat"));
        double lng = toCoordDouble(out.get("lng") != null ? out.get("lng") : out.get("lon"));
        if (lat == 0.0 && lng == 0.0) {
            return Map.of();
        }
        return out;
    }

    private static double toCoordDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value == null) {
            return 0.0;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0.0;
        }
    }

    private static boolean isPlanningRoleAssignment(List<String> requiredSkills) {
        if (requiredSkills == null || requiredSkills.isEmpty()) {
            return false;
        }
        return requiredSkills.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase())
                .allMatch(s -> s.equals("network_planner") || s.equals("planning_manager"));
    }

    /** Mobile and dispatch lists only show tasks that belong to a live work order. */
    private boolean belongsToWorkOrder(TaskInstanceDocument task) {
        String orderId = task.getOrderId();
        if (orderId == null || orderId.isBlank()) {
            return false;
        }
        return orderIntegrationClient.findOrder(orderId).isPresent();
    }

    private TaskInstanceResponse enrichTaskResponse(TaskInstanceDocument doc) {
        String technicianName = null;
        String technicianEmail = null;
        if (doc.getAssignedTechnicianId() != null) {
            Optional<TechnicianDocument> technician =
                    technicianRepository.findById(doc.getAssignedTechnicianId());
            if (technician.isPresent()) {
                technicianName = technician.get().getName();
                technicianEmail = technician.get().getEmail();
            }
        }
        List<TaskDeviceDto> devices =
                taskDeviceRepository.findByTaskInstanceId(doc.getId()).stream()
                        .map(ProcessService::toDeviceDto)
                        .toList();
        return ProcessMapper.toTaskResponse(
                doc, technicianName, technicianEmail, devices, detailPanes(doc.getTaskDefinitionId()));
    }

    private List<String> detailPanes(String taskDefinitionId) {
        if (taskDefinitionId == null || taskDefinitionId.isBlank()) {
            return List.of();
        }
        return detailPaneRepository
                .findByTaskDefinitionIdOrderByDisplayOrderAscPaneKeyAsc(taskDefinitionId)
                .stream()
                .map(TaskDefinitionDetailPaneDocument::getPaneKey)
                .toList();
    }

    /**
     * Assign one or more inventory devices to a task, storing a snapshot of each device's
     * attributes in {@code tasks_devices}. Devices already assigned to the task (matched by
     * inventory device id) are skipped so the operation is idempotent.
     *
     * <p>Each newly assigned device is reserved in inventory via the UIM stub
     * {@code POST /resourceReservation/{taskId}/reserveResource} before the local snapshot is
     * saved. The reservation fails closed: if the inventory reserve call fails, the transaction
     * rolls back and no assignment is recorded.
     */
    @Transactional
    public TaskInstanceResponse assignDevices(
            String taskId, String tenantId, List<TaskDeviceDto> devices) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        if (devices != null) {
            for (TaskDeviceDto device : devices) {
                if (device == null || device.inventoryDeviceId() == null
                        || device.inventoryDeviceId().isBlank()) {
                    continue;
                }
                boolean exists =
                        taskDeviceRepository
                                .findByTaskInstanceIdAndInventoryDeviceId(
                                        task.getId(), device.inventoryDeviceId())
                                .isPresent();
                if (exists) {
                    continue;
                }
                reserveDeviceInInventory(task, device);
                TaskDeviceDocument doc = toDeviceDocument(task.getId(), device);
                // Inventory reserve flips the device to Reserved — keep the local snapshot in sync.
                doc.setResourceStatus("Reserved");
                // Capture the inventory device's UIM place snapshot plus lat/long/postal/country.
                applyDeviceLocation(doc, device.inventoryDeviceId());
                taskDeviceRepository.save(doc);
            }
        }
        return enrichTaskResponse(task);
    }

    /**
     * Reserve a single device in inventory under this task's reservation number (the task instance
     * id) via the UIM stub {@code /resourceReservation/{reservationNumber}/reserveResource}.
     */
    private void reserveDeviceInInventory(TaskInstanceDocument task, TaskDeviceDto device) {
        Instant now = Instant.now();
        ReserveResourceRequest request =
                new ReserveResourceRequest(
                        task.getId(),
                        device.inventoryDeviceId(),
                        device.type(),
                        task.getTaskDefinitionId(),
                        now.toString(),
                        now.plus(Duration.ofDays(7)).toString(),
                        task.getProcessDefinitionKey(),
                        task.getBpmnTaskId(),
                        "Reservering for " + task.getName());
        inventoryStubClient.reserveResource(task.getId(), request);
    }

    /**
     * Install a reserved device on a task — calls UIM stub
     * {@code POST /resourceReservation/{taskId}/installResource}, updates the local snapshot
     * {@code resource_status} to Installed, and moves latitude/longitude to the task site from
     * {@code task_instances.input_data}.
     */
    @Transactional
    public TaskDeviceDto installDevice(String taskId, String tenantId, String inventoryDeviceId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        TaskDeviceDocument doc = requireAssignedDevice(task.getId(), inventoryDeviceId);
        ResourceDto updated =
                inventoryStubClient.installResource(
                        task.getId(),
                        new ReservationDeviceRequest(inventoryDeviceId, doc.getDeviceType()));
        doc.setResourceStatus(
                updated != null && updated.resourceStatus() != null
                        ? updated.resourceStatus()
                        : "Installed");
        applyTaskInputLocation(doc, task);
        return toDeviceDto(taskDeviceRepository.save(doc));
    }

    /**
     * Uninstall an installed device on a task — calls UIM stub
     * {@code POST /resourceReservation/{taskId}/uninstallResource}, rolls the local snapshot
     * {@code resource_status} back to Reserved, and restores latitude/longitude from the place
     * snapshot captured at assign time.
     */
    @Transactional
    public TaskDeviceDto uninstallDevice(String taskId, String tenantId, String inventoryDeviceId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        TaskDeviceDocument doc = requireAssignedDevice(task.getId(), inventoryDeviceId);
        ResourceDto updated =
                inventoryStubClient.uninstallResource(
                        task.getId(),
                        new ReservationDeviceRequest(inventoryDeviceId, doc.getDeviceType()));
        doc.setResourceStatus(
                updated != null && updated.resourceStatus() != null
                        ? updated.resourceStatus()
                        : "Reserved");
        restorePlaceLocation(doc);
        return toDeviceDto(taskDeviceRepository.save(doc));
    }

    private TaskDeviceDocument requireAssignedDevice(String taskInstanceId, String inventoryDeviceId) {
        return taskDeviceRepository
                .findByTaskInstanceIdAndInventoryDeviceId(taskInstanceId, inventoryDeviceId)
                .orElseThrow(
                        () ->
                                new ResourceNotFoundException(
                                        "Device "
                                                + inventoryDeviceId
                                                + " is not assigned to task "
                                                + taskInstanceId));
    }

    /** List the inventory devices assigned to a task, with their full attribute snapshot. */
    public List<TaskDeviceDto> getDevices(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        return taskDeviceRepository.findByTaskInstanceId(task.getId()).stream()
                .map(ProcessService::toDeviceDto)
                .toList();
    }

    /**
     * Unassign a single inventory device from a task, removing its snapshot row and releasing the
     * inventory reservation via the UIM stub {@code /resourceReservation/unreserveResources}.
     */
    @Transactional
    public TaskInstanceResponse unassignDevice(
            String taskId, String tenantId, String inventoryDeviceId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        unreserveDevicesInInventory(List.of(inventoryDeviceId));
        taskDeviceRepository.deleteByTaskInstanceIdAndInventoryDeviceId(task.getId(), inventoryDeviceId);
        return enrichTaskResponse(task);
    }

    /**
     * Unassign all inventory devices from a task, releasing every reservation via the UIM stub
     * {@code /resourceReservation/unreserveResources}.
     */
    @Transactional
    public TaskInstanceResponse unassignAllDevices(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        List<String> deviceIds =
                taskDeviceRepository.findByTaskInstanceId(task.getId()).stream()
                        .map(TaskDeviceDocument::getInventoryDeviceId)
                        .filter(Objects::nonNull)
                        .toList();
        unreserveDevicesInInventory(deviceIds);
        taskDeviceRepository.deleteByTaskInstanceId(task.getId());
        return enrichTaskResponse(task);
    }

    /**
     * Release the given devices in inventory. Best-effort: an inventory-stub outage is logged but
     * does not block the local unassign so the WFM view stays consistent with the user's action.
     */
    private void unreserveDevicesInInventory(List<String> inventoryDeviceIds) {
        List<ResourceRef> refs =
                inventoryDeviceIds.stream()
                        .filter(id -> id != null && !id.isBlank())
                        .map(ResourceRef::new)
                        .toList();
        if (refs.isEmpty()) {
            return;
        }
        try {
            inventoryStubClient.unreserveResources(refs);
        } catch (RuntimeException ex) {
            log.warn(
                    "Failed to unreserve device(s) {} in inventory: {}",
                    inventoryDeviceIds,
                    ex.getMessage());
        }
    }

    /**
     * Resolve the inventory device's assigned UIM place, persist the place snapshot on the
     * task-device row, and copy latitude, longitude, postal code, and country code onto the
     * snapshot. Best-effort: a missing place or inventory outage leaves the fields unchanged and
     * does not block assignment.
     */
    private void applyDeviceLocation(TaskDeviceDocument doc, String inventoryDeviceId) {
        try {
            ResourceDto resource = inventoryStubClient.getResource(inventoryDeviceId);
            if (resource == null || resource.place() == null || resource.place().isBlank()) {
                return;
            }
            PlaceDto place = inventoryStubClient.getPlace(resource.place());
            if (place == null) {
                return;
            }
            doc.setPlace(toPlaceMap(place));
            doc.setLatitude(place.latitude());
            doc.setLongitude(place.longitude());
            doc.setPostalCode(place.postalCode());
            doc.setCountryCode(place.countryCode());
        } catch (RuntimeException ex) {
            log.warn(
                    "Failed to resolve location for inventory device {}: {}",
                    inventoryDeviceId,
                    ex.getMessage());
        }
    }

    /**
     * Overwrite the task-device latitude/longitude with the task site coordinates from
     * {@code task_instances.input_data} (typically {@code input_data.location}). Best-effort: a
     * missing location leaves the coordinates unchanged.
     */
    private static void applyTaskInputLocation(TaskDeviceDocument doc, TaskInstanceDocument task) {
        Map<String, Object> location = extractInputDataLocation(task);
        Double latitude = firstDouble(location, "lat", "latitude");
        Double longitude = firstDouble(location, "lng", "longitude", "lon");
        if (latitude != null) {
            doc.setLatitude(latitude);
        }
        if (longitude != null) {
            doc.setLongitude(longitude);
        }
    }

    /**
     * Restore latitude/longitude (and postal/country when present) from the place snapshot stored
     * at assign time.
     */
    private static void restorePlaceLocation(TaskDeviceDocument doc) {
        Map<String, Object> place = doc.getPlace();
        if (place == null || place.isEmpty()) {
            return;
        }
        Double latitude = firstDouble(place, "latitude", "lat");
        Double longitude = firstDouble(place, "longitude", "lng", "lon");
        if (latitude != null) {
            doc.setLatitude(latitude);
        }
        if (longitude != null) {
            doc.setLongitude(longitude);
        }
        String postalCode = firstString(place, "postalCode", "postal_code");
        if (postalCode != null) {
            doc.setPostalCode(postalCode);
        }
        String countryCode = firstString(place, "countryCode", "country_code");
        if (countryCode != null) {
            doc.setCountryCode(countryCode);
        }
    }

    /**
     * Resolve coordinates from {@code task.input_data}: prefer nested {@code location}, otherwise
     * top-level lat/lng keys on {@code input_data}.
     */
    private static Map<String, Object> extractInputDataLocation(TaskInstanceDocument task) {
        Map<String, Object> inputData = task.getInputData();
        if (inputData == null || inputData.isEmpty()) {
            return Map.of();
        }
        Object nested = inputData.get("location");
        if (nested instanceof Map<?, ?> map) {
            Map<String, Object> out = new HashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        return inputData;
    }

    private static Map<String, Object> toPlaceMap(PlaceDto place) {
        Map<String, Object> map = new HashMap<>();
        putIfNotNull(map, "id", place.id());
        putIfNotNull(map, "@type", place.type());
        putIfNotNull(map, "name", place.name());
        putIfNotNull(map, "placeType", place.placeType());
        putIfNotNull(map, "latitude", place.latitude());
        putIfNotNull(map, "longitude", place.longitude());
        putIfNotNull(map, "countryCode", place.countryCode());
        putIfNotNull(map, "postalCode", place.postalCode());
        putIfNotNull(map, "addressLine", place.addressLine());
        putIfNotNull(map, "city", place.city());
        putIfNotNull(map, "stateProvince", place.stateProvince());
        putIfNotNull(map, "parentPlaceId", place.parentPlaceId());
        putIfNotNull(map, "status", place.status());
        putIfNotNull(map, "placeVersion", place.placeVersion());
        putIfNotNull(map, "href", place.href());
        return map;
    }

    private static void putIfNotNull(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static Double firstDouble(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Double value = toDouble(map.get(key));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static String firstString(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Object value = map.get(key);
            if (value != null) {
                String text = String.valueOf(value).trim();
                if (!text.isEmpty() && !"null".equalsIgnoreCase(text)) {
                    return text;
                }
            }
        }
        return null;
    }

    private static Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                return Double.parseDouble(trimmed);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static TaskDeviceDocument toDeviceDocument(String taskInstanceId, TaskDeviceDto device) {
        TaskDeviceDocument doc = new TaskDeviceDocument();
        doc.setId(IdGenerator.newId());
        doc.setTaskInstanceId(taskInstanceId);
        doc.setInventoryDeviceId(device.inventoryDeviceId());
        doc.setName(device.name());
        doc.setPartNumber(device.partNumber());
        doc.setSerialNumber(device.serialNumber());
        doc.setManufacturer(device.manufacturer());
        doc.setModelNumber(device.modelNumber());
        doc.setCategory(device.category());
        doc.setEquipmentType(device.equipmentType());
        doc.setResourceStatus(device.resourceStatus());
        doc.setDeviceType(device.type());
        doc.setLatitude(device.latitude());
        doc.setLongitude(device.longitude());
        doc.setPostalCode(device.postalCode());
        doc.setCountryCode(device.countryCode());
        if (device.place() != null && !device.place().isEmpty()) {
            doc.setPlace(new HashMap<>(device.place()));
        }
        doc.setCreatedAt(Instant.now());
        return doc;
    }

    private static TaskDeviceDto toDeviceDto(TaskDeviceDocument doc) {
        return new TaskDeviceDto(
                doc.getInventoryDeviceId(),
                doc.getName(),
                doc.getPartNumber(),
                doc.getSerialNumber(),
                doc.getManufacturer(),
                doc.getModelNumber(),
                doc.getCategory(),
                doc.getEquipmentType(),
                doc.getResourceStatus(),
                doc.getDeviceType(),
                doc.getLatitude(),
                doc.getLongitude(),
                doc.getPostalCode(),
                doc.getCountryCode(),
                doc.getPlace());
    }

    private static String normalize(String status) {
        return status == null ? "" : status.trim().toLowerCase();
    }

    private record SequenceCheck(boolean allowed, String blockingTaskName) {}

    private static String stringVal(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int intVal(Object o, int defaultValue) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return o != null ? Integer.parseInt(String.valueOf(o)) : defaultValue;
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mergeTaskInputData(
            Map<String, Object> processInput, Map<String, Object> taskInput) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (processInput != null) {
            merged.putAll(processInput);
        }
        if (taskInput != null) {
            merged.putAll(taskInput);
        }
        return merged;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrEmpty(Object o) {
        if (o instanceof Map<?, ?> map) {
            Map<String, Object> result = new HashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), v));
            return result;
        }
        return new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<String> listOfStrings(Object o) {
        if (o instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
