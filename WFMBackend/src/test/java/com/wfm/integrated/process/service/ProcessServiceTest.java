package com.wfm.integrated.process.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.bpmn.BpmnEngineClient;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionService;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.config.IntegrationProperties;
import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.integration.order.OrderIntegrationClient;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.integration.vendor.VendorServiceClient;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.scheduling.service.ConstraintBasedDispatcher;
import com.wfm.integrated.scheduling.service.DispatchCandidate;
import com.wfm.integrated.scheduling.service.SlaDeadlineService;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import com.wfm.integrated.process.orchestration.ProcessOrchestrationSettings;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskDefinitionDetailPaneDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskDefinitionDetailPaneRepository;
import com.wfm.integrated.process.repository.TaskDeviceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceUpdate;
import com.wfm.integrated.vision.service.TaskEvaluationService;
import com.wfm.integrated.vision.service.VisionConfigService;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ProcessServiceTest {

    @Mock
    private ProcessInstanceRepository processRepository;

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private TaskDeviceRepository taskDeviceRepository;

    @Mock
    private TaskDefinitionDetailPaneRepository detailPaneRepository;

    @Mock
    private InventoryStubClient inventoryStubClient;

    @Mock
    private BpmnEngineClient bpmnEngineClient;

    @Mock
    private VendorServiceClient vendorServiceClient;

    @Mock
    private OrderIntegrationClient orderIntegrationClient;

    @Mock
    private TechnicianRepository technicianRepository;

    @Mock
    private NotificationService notificationService;

    @Mock
    private ConstraintBasedDispatcher constraintBasedDispatcher;

    @Mock
    private SlaDeadlineService slaDeadlineService;

    @Mock
    private com.wfm.integrated.integration.crm.CrmStatusSyncService crmStatusSyncService;

    @Mock
    private BpmnProcessDefinitionService bpmnDefinitionService;

    @Mock
    private AssignmentAuditService assignmentAuditService;

    @Mock
    private com.wfm.integrated.process.evidence.EvidenceValidationService evidenceValidationService;

    @Mock
    private VisionConfigService visionConfigService;

    @Mock
    private TaskEvaluationService taskEvaluationService;

    private ProcessService processService;

    @BeforeEach
    void setUp() {
        IntegrationProperties props =
                new IntegrationProperties(
                        new IntegrationProperties.Bpmn("spiff", "http://bpmn", "hybrid"),
                        new IntegrationProperties.Vendor("http://vendor"),
                        new IntegrationProperties.Order("http://order"),
                        new IntegrationProperties.AutoAssign(12.0, 2, List.of("admin-user-id")),
                        new IntegrationProperties.Ingest("", "X-API-Key"));
        lenient().when(slaDeadlineService.computeDeadline(any(), any())).thenAnswer(inv -> {
            Instant start = inv.getArgument(1);
            return start.plusSeconds(24 * 3600L);
        });
        lenient().when(visionConfigService.hasValidationProfile(any())).thenReturn(false);
        lenient()
                .when(bpmnDefinitionService.resolveSettings(any(), any(), any()))
                .thenReturn(ProcessOrchestrationSettings.defaults());
        lenient()
                .when(bpmnEngineClient.completeTask(any(), any()))
                .thenReturn(BpmnAdvanceResponse.empty());
        lenient()
                .when(orderIntegrationClient.findOrder(any()))
                .thenReturn(Optional.of(new OrderDocument()));
        processService =
                new ProcessService(
                        processRepository,
                        taskRepository,
                        taskDeviceRepository,
                        detailPaneRepository,
                        inventoryStubClient,
                        bpmnEngineClient,
                        bpmnDefinitionService,
                        vendorServiceClient,
                        orderIntegrationClient,
                        technicianRepository,
                        notificationService,
                        props,
                        null,
                        constraintBasedDispatcher,
                        slaDeadlineService,
                        crmStatusSyncService,
                        assignmentAuditService,
                        evidenceValidationService,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        visionConfigService,
                        taskEvaluationService,
                        null);
    }

    @Test
    void getTaskInstancesForIdentity_resolvesTechnicianByEmail() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-99");
        tech.setEmail("tech@wfm.com");
        when(technicianRepository.findByEmailIgnoreCase("tech@wfm.com")).thenReturn(Optional.of(tech));

        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("task-1");
        task.setName("Install");
        task.setTenantId("default");
        task.setAssignedTechnicianId("tech-99");
        task.setOrderId("order-1");
        when(taskRepository.findByTenantIdAndAssignedTechnicianId("default", "tech-99"))
                .thenReturn(List.of(task));

        var result = processService.getTaskInstancesForIdentity("tech@wfm.com", "default");
        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("task-1");
    }

    @Test
    void getTaskInstancesForIdentity_hidesTasksWithoutWorkOrder() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-99");
        tech.setEmail("tech@wfm.com");
        when(technicianRepository.findByEmailIgnoreCase("tech@wfm.com")).thenReturn(Optional.of(tech));

        TaskInstanceDocument linked = new TaskInstanceDocument();
        linked.setId("task-linked");
        linked.setName("ONT install");
        linked.setTenantId("default");
        linked.setAssignedTechnicianId("tech-99");
        linked.setOrderId("order-1");

        TaskInstanceDocument orphan = new TaskInstanceDocument();
        orphan.setId("task-orphan");
        orphan.setName("Roof inspection");
        orphan.setTenantId("default");
        orphan.setAssignedTechnicianId("tech-99");

        when(taskRepository.findByTenantIdAndAssignedTechnicianId("default", "tech-99"))
                .thenReturn(List.of(linked, orphan));
        when(orderIntegrationClient.findOrder("order-1")).thenReturn(Optional.of(new OrderDocument()));

        var result = processService.getTaskInstancesForIdentity("tech@wfm.com", "default");
        assertThat(result).extracting(TaskInstanceResponse::id).containsExactly("task-linked");
    }

    @Test
    void executeProcess_createsTasksFromBpmn() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("proc-1");
        when(processRepository.save(any())).thenReturn(saved);
        when(bpmnEngineClient.startProcess(eq("fiber_install"), any()))
                .thenReturn(
                        new BpmnStartResponse(
                                "exec-1",
                                List.of(
                                        Map.of(
                                                "task_definition_id", "t1",
                                                "bpmn_task_id", "B1",
                                                "name", "Install"))));
        when(taskRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            TaskInstanceDocument t = inv.getArgument(0);
                            t.setId("task-1");
                            return t;
                        });

        var response =
                processService.executeProcess(
                        new ProcessExecutionRequest("fiber_install", "order-1", null, Map.of(), "high", false),
                        "default");

        assertThat(response.processInstanceId()).isEqualTo("proc-1");
        assertThat(response.createdTasks()).containsExactly("task-1");
    }

    @Test
    void executeProcess_usesPredefinedTemplateWhenBpmnEmpty() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("proc-2");
        when(processRepository.save(any())).thenReturn(saved);
        when(bpmnEngineClient.startProcess(eq("plumbing_service_repair"), any()))
                .thenReturn(new BpmnStartResponse(null, List.of()));
        when(taskRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            TaskInstanceDocument t = inv.getArgument(0);
                            t.setId("task-" + t.getBpmnTaskId());
                            return t;
                        });

        var response =
                processService.executeProcess(
                        new ProcessExecutionRequest(
                                "plumbing_service_repair", "order-2", null, Map.of(), "medium", false),
                        "default");

        assertThat(response.createdTasks()).hasSize(4);
    }

    @Test
    void completeTask_rejectsOutOfSequence() {
        TaskInstanceDocument first = task("task-a", "Task A", "pending");
        TaskInstanceDocument second = task("task-b", "Task B", "pending");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setTasks(List.of("task-a", "task-b"));

        when(taskRepository.findById("task-b")).thenReturn(Optional.of(second));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(first, second));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));

        assertThatThrownBy(
                        () -> processService.completeTask("task-b", "default", Map.of(), null))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void completeTask_normalizesEvidenceIntoOutputData() {
        TaskInstanceDocument task = task("task-1", "Only", "in_progress");
        task.setBpmnTaskId("Bpmn1");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setOrderId("order-1");
        process.setTasks(List.of("task-1"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(processRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.completeTask(
                "task-1",
                "default",
                Map.of(
                        "evidence",
                        Map.of(
                                "installed_serials", List.of("SN-42"),
                                "customer_acknowledgement", Map.of("name", "Pat"))),
                "done");

        assertThat(task.getOutputData()).containsKey("evidence");
        @SuppressWarnings("unchecked")
        Map<String, Object> evidence = (Map<String, Object>) task.getOutputData().get("evidence");
        assertThat(evidence.get("installed_serials")).isEqualTo(List.of("SN-42"));
        verify(evidenceValidationService).validateForCompletion(any(), any());
    }

    @Test
    void completeTask_keepsExternalTestResultsAlreadyInTaskEvidence() {
        TaskInstanceDocument task = task("task-1", "Only", "in_progress");
        task.setBpmnTaskId("Bpmn1");
        task.setOutputData(EvidencePayload.appendTestResult(
                Map.of(),
                EvidencePayload.TestResult.external(
                        "OTDR-1", "EXFO-TestCloud", "OTDR", "otdr", "passed", Instant.parse("2026-12-17T14:32:05Z"), null)));
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setOrderId("order-1");
        process.setTasks(List.of("task-1"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(processRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.completeTask(
                "task-1",
                "default",
                Map.of("evidence", Map.of(
                        "photos", List.of("photo-1"),
                        "test_results", List.of(Map.of("name", "rx_power", "value", "-18", "passed", true)))),
                "done");

        EvidencePayload stored = EvidencePayload.fromOutputData(task.getOutputData());
        assertThat(stored.photos()).containsExactly("photo-1");
        assertThat(stored.testResults())
                .extracting(EvidencePayload.TestResult::name)
                .containsExactly("rx_power", "otdr");
        assertThat(stored.hasExternalTestResult("EXFO-TestCloud", "OTDR-1")).isTrue();
        ArgumentCaptor<EvidencePayload> validated = ArgumentCaptor.forClass(EvidencePayload.class);
        verify(evidenceValidationService).validateForCompletion(any(), validated.capture());
        assertThat(validated.getValue().testResults()).hasSize(1);
    }

    @Test
    void completeTask_cascadesToOrder() throws Exception {
        TaskInstanceDocument task = task("task-1", "Only", "assigned");
        task.setBpmnTaskId("Bpmn1");
        task.setAssignedTechnicianId("tech-1");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setOrderId("order-1");
        process.setTasks(List.of("task-1"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(processRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(processRepository.findByOrder("default", "order-1")).thenReturn(List.of(process));

        processService.completeTask("task-1", "default", Map.of("ok", true), "done");

        verify(bpmnEngineClient).completeTask(eq("Bpmn1"), any(BpmnTaskCompleteRequest.class));
        verify(orderIntegrationClient).updateOrderStatus("order-1", "completed");
        assertThat(task.getStatus()).isEqualTo("completed");
        verify(taskEvaluationService, never()).evaluateTask(any(), any());
    }

    @Test
    void completeTask_blocksFiberEquipmentOrderCloseUntilFaultyDeviceReturned() {
        TaskInstanceDocument task = task("task-1", "Verify equipment", "assigned");
        task.setOrderId("order-1");
        task.setBpmnTaskId("Bpmn1");
        ProcessInstanceDocument process = fiberEquipmentProcess();
        OrderDocument order = new OrderDocument();
        order.setId("order-1");
        order.setProcesses(List.of("proc-seq"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default")).thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(processRepository.findByOrder("default", "order-1")).thenReturn(List.of(process));
        when(orderIntegrationClient.findOrder("order-1")).thenReturn(Optional.of(order));

        assertThatThrownBy(
                        () ->
                                processService.completeTask(
                                        "task-1",
                                        "default",
                                        Map.of(
                                                "evidence",
                                                Map.of("faulty_device_returned_to_warehouse", false)),
                                        null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("returned to the warehouse");
        verify(orderIntegrationClient, never()).updateOrderStatus(any(), any());
        assertThat(task.getStatus()).isEqualTo("assigned");
    }

    @Test
    void completeTask_closesFiberEquipmentOrderWhenFaultyDeviceReturned() throws Exception {
        TaskInstanceDocument task = task("task-1", "Verify equipment", "assigned");
        task.setOrderId("order-1");
        task.setBpmnTaskId("Bpmn1");
        ProcessInstanceDocument process = fiberEquipmentProcess();
        OrderDocument order = new OrderDocument();
        order.setId("order-1");
        order.setProcesses(List.of("proc-seq"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default")).thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(processRepository.findByOrder("default", "order-1")).thenReturn(List.of(process));
        when(orderIntegrationClient.findOrder("order-1")).thenReturn(Optional.of(order));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(processRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.completeTask(
                "task-1",
                "default",
                Map.of("evidence", Map.of("faulty_device_returned_to_warehouse", true)),
                "done");

        verify(orderIntegrationClient).updateOrderStatus("order-1", "completed");
        assertThat(task.getStatus()).isEqualTo("completed");
    }

    @Test
    void completeTask_rejectsWhenVisionCannotComplete() throws Exception {
        TaskInstanceDocument task = task("task-1", "Install ONT", "assigned");
        task.setTaskDefinitionId("feasibility-step-3");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setTasks(List.of("task-1"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(visionConfigService.hasValidationProfile("feasibility-step-3")).thenReturn(true);
        when(taskEvaluationService.evaluateTask("task-1", "default"))
                .thenReturn(
                        new TaskEvaluationResponse(
                                "task-1",
                                "feasibility-step-3",
                                "Install ONT",
                                false,
                                false,
                                "GPS outside job boundary.",
                                List.of(),
                                List.of(),
                                null,
                                false,
                                0,
                                "demo-stub"));

        assertThatThrownBy(() -> processService.completeTask("task-1", "default", Map.of(), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("GPS outside");
        verify(bpmnEngineClient, never()).completeTask(any(), any());
    }

    @Test
    void completeTask_allowsWhenVisionCanComplete() throws Exception {
        TaskInstanceDocument task = task("task-1", "Install ONT", "assigned");
        task.setTaskDefinitionId("feasibility-step-3");
        task.setBpmnTaskId("Bpmn1");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setTasks(List.of("task-1"));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(visionConfigService.hasValidationProfile("feasibility-step-3")).thenReturn(true);
        when(taskEvaluationService.evaluateTask("task-1", "default"))
                .thenReturn(
                        new TaskEvaluationResponse(
                                "task-1",
                                "feasibility-step-3",
                                "Install ONT",
                                true,
                                true,
                                "Approved",
                                List.of(),
                                List.of(),
                                null,
                                false,
                                90,
                                "demo-stub"));

        processService.completeTask("task-1", "default", Map.of(), null);

        verify(taskEvaluationService).evaluateTask("task-1", "default");
        verify(bpmnEngineClient).completeTask(eq("Bpmn1"), any(BpmnTaskCompleteRequest.class));
        assertThat(task.getStatus()).isEqualTo("completed");
    }

    @Test
    void cancelProcessInstance_cancelsOpenTasks() {
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-cancel");
        process.setExecutionId("exec-1");
        process.setTenantId("default");
        TaskInstanceDocument open = task("t1", "Open", "pending");

        when(processRepository.findById("proc-cancel")).thenReturn(Optional.of(process));
        when(processRepository.save(any())).thenReturn(process);
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-cancel", "default"))
                .thenReturn(List.of(open));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.cancelProcessInstance("proc-cancel", "default", "reason");

        assertThat(open.getStatus()).isEqualTo("cancelled");
        verify(bpmnEngineClient).cancelExecution(eq("exec-1"), any());
    }

    @Test
    void smartAutoAssign_preferredTechnicianOnSameOrder_boostsSiblingAssignee() {
        TaskInstanceDocument sibling = task("t-sib", "Sibling", "assigned");
        sibling.setOrderId("order-1");
        sibling.setProcessInstanceId("proc-1");
        sibling.setAssignedTechnicianId("tech-pref");

        TaskInstanceDocument target = task("t-new", "New Task", "pending");
        target.setOrderId("order-1");
        target.setProcessInstanceId("proc-1");
        target.setLocation(Map.of("lat", 41.88, "lng", -87.63));

        ProcessInstanceDocument proc = new ProcessInstanceDocument();
        proc.setId("proc-1");
        proc.setOrderId("order-1");
        proc.setTenantId("default");

        when(taskRepository.findById("t-new")).thenReturn(Optional.of(target));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(processRepository.findByOrder("default", "order-1")).thenReturn(List.of(proc));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-1", "default"))
                .thenReturn(List.of(sibling, target));

        DispatchCandidate preferred = new DispatchCandidate(
                "tech-pref", "Preferred", 80.0, 0.8, 8, 0, 100.0, 70.0, "pref", true, null);
        DispatchCandidate other = new DispatchCandidate(
                "tech-other", "Other", 90.0, 0.9, 5, 0, 100.0, 80.0, "best score", true, null);
        when(constraintBasedDispatcher.rankCandidates(any())).thenReturn(List.of(other, preferred));
        when(vendorServiceClient.assignTask("t-new", "tech-pref")).thenReturn(true);

        assertThat(processService.smartAutoAssign("t-new", "default")).isTrue();
        assertThat(target.getAssignedTechnicianId()).isEqualTo("tech-pref");
    }

    @Test
    void smartAutoAssign_assignsTechnician() {
        TaskInstanceDocument t = task("t-assign", "Assign", "pending");
        when(taskRepository.findById("t-assign")).thenReturn(Optional.of(t));
        DispatchCandidate candidate = new DispatchCandidate(
                "tech-9", "Tech Nine", 85.0, 0.85, 10, 0, 100.0, 80.0, "good match", true, null);
        when(constraintBasedDispatcher.rankCandidates(any())).thenReturn(List.of(candidate));
        when(vendorServiceClient.assignTask("t-assign", "tech-9")).thenReturn(true);
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(processService.smartAutoAssign("t-assign", "default")).isTrue();
        assertThat(t.getAssignedTechnicianId()).isEqualTo("tech-9");
        assertThat(t.getAssignmentScore()).isEqualTo(85.0);
    }

    @Test
    void getProcessInstance_missingThrows() {
        when(processRepository.findById("x")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> processService.getProcessInstance("x", "default"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void smartAutoAssign_skipsWhenAlreadyAssigned() {
        TaskInstanceDocument task = task("t", "T", "assigned");
        task.setAssignedTechnicianId("existing");
        when(taskRepository.findById("t")).thenReturn(Optional.of(task));

        assertThat(processService.smartAutoAssign("t", "default")).isTrue();
        verify(constraintBasedDispatcher, never()).rankCandidates(any());
    }

    @Test
    void updateTaskInstance_rejectsInvalidFieldTransition() {
        TaskInstanceDocument task = task("t1", "T", "traveling");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));

        assertThatThrownBy(
                        () ->
                                processService.updateTaskInstance(
                                        "t1",
                                        "default",
                                        new TaskInstanceUpdate("completed", null, null, null, null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Invalid task status transition");
        verify(taskRepository, never()).save(any());
    }

    @Test
    void updateTaskInstance_allowsTravelingThenArrived() {
        TaskInstanceDocument task = task("t1", "T", "assigned");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.updateTaskInstance(
                "t1",
                "default",
                new TaskInstanceUpdate("traveling", null, null, null, null, null, null, null, null, null, null, null, null, null));

        assertThat(task.getStatus()).isEqualTo("traveling");
        assertThat(task.getOperationalPhase()).isEqualTo("traveling");
        assertThat(task.getActualStart()).isNotNull();
    }

    @Test
    void updateTaskInstance_setsExplicitOperationalPhaseWithoutChangingDerivedDefault() {
        TaskInstanceDocument task = task("t1", "T", "in_progress");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response =
                processService.updateTaskInstance(
                        "t1",
                        "default",
                        new TaskInstanceUpdate(
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "evidence_uploaded"));

        assertThat(task.getStatus()).isEqualTo("in_progress");
        assertThat(task.getOperationalPhase()).isEqualTo("evidence_uploaded");
        assertThat(response.operationalPhase()).isEqualTo("evidence_uploaded");
    }

    @Test
    void updateTaskInstance_releasesVendorOnTerminal() {
        TaskInstanceDocument task = task("t1", "T", "assigned");
        task.setAssignedTechnicianId("tech-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.updateTaskInstance(
                "t1",
                "default",
                new TaskInstanceUpdate("cancelled", null, null, null, null, null, null, null, null, null, null, null, null, null));

        verify(vendorServiceClient).releaseAssignment("t1", "tech-1");
    }

    @Test
    void updateTaskInstance_recordsManualAssignmentWithReason() {
        TaskInstanceDocument task = task("t1", "T", "pending");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.updateTaskInstance(
                "t1",
                "default",
                new TaskInstanceUpdate("assigned", "tech-2", null, null, null, null, null, null, null, null, "Dispatcher override — sick cover", "manual", "dispatcher@wfm.com", null));

        verify(assignmentAuditService)
                .record(
                        eq("default"),
                        eq("t1"),
                        eq(null),
                        eq("tech-2"),
                        eq("manual"),
                        eq("Dispatcher override — sick cover"),
                        eq("dispatcher@wfm.com"));
    }

    @Test
    void updateTaskInstance_rejectAutoReassignsExcludingRejector() {
        TaskInstanceDocument task = task("t1", "Install", "assigned");
        task.setAssignedTechnicianId("tech-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(vendorServiceClient.assignTask("t1", "tech-2")).thenReturn(true);
        when(constraintBasedDispatcher.rankCandidates(any()))
                .thenReturn(
                        List.of(
                                new DispatchCandidate(
                                        "tech-1", "One", 90, 0.9, 5, 0, 100, 80, "ok", true, null),
                                new DispatchCandidate(
                                        "tech-2", "Two", 80, 0.8, 8, 0, 90, 70, "ok", true, null)));

        TaskInstanceResponse response =
                processService.updateTaskInstance(
                        "t1",
                        "default",
                        new TaskInstanceUpdate("rejected", null, null, null, null, null, null, null, null, null, null, null, null, null));

        assertThat(response.status()).isEqualTo("assigned");
        assertThat(response.assignedTechnicianId()).isEqualTo("tech-2");
        verify(vendorServiceClient).releaseAssignment("t1", "tech-1");
        verify(vendorServiceClient).assignTask("t1", "tech-2");
        verify(notificationService)
                .notifyTaskUnassigned(eq("tech-1"), eq("t1"), eq("Install"), eq("default"));
        verify(notificationService).notifyTaskAssigned(eq("tech-2"), eq("t1"), eq("Install"), eq("default"));
        verify(notificationService, never()).notifyRejectEscalation(any(), any(), any(), any(), any());
    }

    @Test
    void updateTaskInstance_rejectEscalatesWhenNoReplacement() {
        TaskInstanceDocument task = task("t1", "Install", "assigned");
        task.setAssignedTechnicianId("tech-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(constraintBasedDispatcher.rankCandidates(any()))
                .thenReturn(
                        List.of(
                                new DispatchCandidate(
                                        "tech-1", "One", 90, 0.9, 5, 0, 100, 80, "ok", true, null)));

        TaskInstanceResponse response =
                processService.updateTaskInstance(
                        "t1",
                        "default",
                        new TaskInstanceUpdate("rejected", null, null, null, null, null, null, null, null, null, null, null, null, null));

        assertThat(response.status()).isEqualTo("unassigned");
        assertThat(response.assignedTechnicianId()).isNull();
        verify(notificationService)
                .notifyRejectEscalation(
                        eq(List.of("admin-user-id")),
                        eq("t1"),
                        eq("Install"),
                        eq("default"),
                        any());
    }

    @Test
    void getTasks_paginated() {
        when(taskRepository.findByTenantId(eq("default"), any(Pageable.class)))
                .thenReturn(List.of(task("t", "T", "pending")));
        assertThat(processService.getTasks("default", 0, 10, null)).hasSize(1);
    }

    @Test
    void smartAutoAssign_taskNotFound_returnsFalse() {
        when(taskRepository.findById("missing")).thenReturn(Optional.empty());

        assertThat(processService.smartAutoAssign("missing", "default")).isFalse();
        verify(constraintBasedDispatcher, never()).rankCandidates(any());
    }

    @Test
    void smartAutoAssign_noPassingCandidates_returnsFalse() {
        TaskInstanceDocument t = task("t-noc", "No Candidate", "pending");
        when(taskRepository.findById("t-noc")).thenReturn(Optional.of(t));
        DispatchCandidate rejected = new DispatchCandidate(
                "tech-x", "Tech X", 0, 0, 0, 0, 0, 0, null, false, "at_capacity");
        when(constraintBasedDispatcher.rankCandidates(any())).thenReturn(List.of(rejected));

        assertThat(processService.smartAutoAssign("t-noc", "default")).isFalse();
    }

    @Test
    void smartAutoAssign_vendorAssignFails_returnsFalse() {
        TaskInstanceDocument t = task("t-fail", "Fail Assign", "pending");
        when(taskRepository.findById("t-fail")).thenReturn(Optional.of(t));
        DispatchCandidate candidate = new DispatchCandidate(
                "tech-9", "Tech Nine", 85.0, 0.85, 10, 0, 100.0, 80.0, "good", true, null);
        when(constraintBasedDispatcher.rankCandidates(any())).thenReturn(List.of(candidate));
        when(vendorServiceClient.assignTask("t-fail", "tech-9")).thenReturn(false);

        assertThat(processService.smartAutoAssign("t-fail", "default")).isFalse();
    }

    @Test
    void createProcessInstance_returnsNewInstance() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("new-proc");
        saved.setProcessId("fiber_install");
        saved.setOrderId("order-1");
        saved.setTenantId("default");
        when(processRepository.save(any())).thenReturn(saved);

        var req = new ProcessInstanceCreate("fiber_install", "order-1", null, "high", null, "pending");
        var result = processService.createProcessInstance(req, "default");

        assertThat(result.processId()).isEqualTo("fiber_install");
    }

    @Test
    void linkTasksToProcess_updatesProcessTasks() {
        ProcessInstanceDocument proc = new ProcessInstanceDocument();
        proc.setId("proc-link");
        proc.setTenantId("default");
        when(processRepository.findById("proc-link")).thenReturn(Optional.of(proc));
        when(processRepository.save(any())).thenReturn(proc);

        processService.linkTasksToProcess("proc-link", List.of("t1", "t2"), "default");

        verify(processRepository).save(proc);
        assertThat(proc.getTasks()).containsExactly("t1", "t2");
    }

    @Test
    void getProcessInstances_returnsFilteredList() {
        ProcessInstanceDocument proc = new ProcessInstanceDocument();
        proc.setId("proc-a");
        proc.setTenantId("default");
        when(processRepository.findByTenantId(eq("default"), any())).thenReturn(List.of(proc));
        when(taskRepository.findByProcessInstanceIdAndTenantId(eq("proc-a"), eq("default")))
                .thenReturn(List.of());

        var result = processService.getProcessInstances("default", 0, 10, null);

        assertThat(result).hasSize(1);
    }

    @Test
    void getProcessInstance_returnsInstance() {
        ProcessInstanceDocument proc = new ProcessInstanceDocument();
        proc.setId("pi-1");
        proc.setTenantId("default");
        when(processRepository.findById("pi-1")).thenReturn(Optional.of(proc));
        when(taskRepository.findByProcessInstanceIdAndTenantId("pi-1", "default")).thenReturn(List.of());

        var result = processService.getProcessInstance("pi-1", "default");

        assertThat(result.id()).isEqualTo("pi-1");
    }

    @Test
    void getTaskInstancesByProcess_returnsTasks() {
        TaskInstanceDocument taskDoc = new TaskInstanceDocument();
        taskDoc.setId("t1");
        taskDoc.setTenantId("default");
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-1", "default"))
                .thenReturn(List.of(taskDoc));

        var result = processService.getTaskInstancesByProcess("proc-1", "default");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("t1");
    }

    @Test
    void getTaskInstance_returnsTask() {
        TaskInstanceDocument taskDoc = new TaskInstanceDocument();
        taskDoc.setId("t1");
        taskDoc.setTenantId("default");
        taskDoc.setName("Fiber Install");
        taskDoc.setStatus("pending");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(taskDoc));

        var result = processService.getTaskInstance("t1", "default");

        assertThat(result.id()).isEqualTo("t1");
        assertThat(result.name()).isEqualTo("Fiber Install");
        assertThat(result.detailPanes()).isEmpty();
    }

    @Test
    void getTaskInstance_includesDetailPanesMappedToTaskDefinition() {
        TaskInstanceDocument taskDoc = new TaskInstanceDocument();
        taskDoc.setId("t1");
        taskDoc.setTenantId("default");
        taskDoc.setTaskDefinitionId("fiber-install");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(taskDoc));
        TaskDefinitionDetailPaneDocument pane = new TaskDefinitionDetailPaneDocument();
        pane.setTaskDefinitionId("fiber-install");
        pane.setPaneKey("inventory-device");
        when(detailPaneRepository.findByTaskDefinitionIdOrderByDisplayOrderAscPaneKeyAsc("fiber-install"))
                .thenReturn(List.of(pane));

        var result = processService.getTaskInstance("t1", "default");

        assertThat(result.detailPanes()).containsExactly("inventory-device");
    }

    @Test
    void getTaskInstance_unmappedTaskDefinitionHasNoDetailPanes() {
        TaskInstanceDocument taskDoc = new TaskInstanceDocument();
        taskDoc.setId("t1");
        taskDoc.setTenantId("default");
        taskDoc.setTaskDefinitionId("site_survey");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(taskDoc));
        when(detailPaneRepository.findByTaskDefinitionIdOrderByDisplayOrderAscPaneKeyAsc("site_survey"))
                .thenReturn(List.of());

        var result = processService.getTaskInstance("t1", "default");

        assertThat(result.detailPanes()).isEmpty();
    }

    @Test
    void getProcessInstancesByOrder_returnsRelatedInstances() {
        ProcessInstanceDocument proc = new ProcessInstanceDocument();
        proc.setId("proc-order");
        proc.setOrderId("ord-1");
        proc.setTenantId("default");
        when(processRepository.findByOrder("default", "ord-1")).thenReturn(List.of(proc));
        when(taskRepository.findByProcessInstanceIdAndTenantId(eq("proc-order"), eq("default")))
                .thenReturn(List.of());

        var result = processService.getProcessInstancesByOrder("ord-1", "default");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).orderId()).isEqualTo("ord-1");
    }

    @Test
    void executeProcess_autoDiscoversActiveDefinitionByProcessKey() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("proc-auto");
        when(processRepository.save(any())).thenReturn(saved);
        when(bpmnEngineClient.startProcess(eq("fiber_install"), any()))
                .thenReturn(new BpmnStartResponse(null, List.of()));
        when(bpmnDefinitionService.findActiveTasksByProcessKey("fiber_install", "default"))
                .thenReturn(Optional.of(List.of(
                        Map.of("bpmn_task_id", "A1", "task_definition_id", "A1",
                                "name", "Site Survey", "task_type", "user_task",
                                "priority", "medium", "estimated_duration_minutes", 60,
                                "required_skills", List.of(), "input_data", Map.of()),
                        Map.of("bpmn_task_id", "A2", "task_definition_id", "A2",
                                "name", "Cable Pull", "task_type", "manual_task",
                                "priority", "medium", "estimated_duration_minutes", 90,
                                "required_skills", List.of(), "input_data", Map.of()))));
        when(taskRepository.save(any())).thenAnswer(inv -> {
            TaskInstanceDocument t = inv.getArgument(0);
            t.setId("task-" + t.getBpmnTaskId());
            return t;
        });

        // No process_definition_id supplied — system auto-discovers by process key
        var response = processService.executeProcess(
                new ProcessExecutionRequest("fiber_install", "order-auto", null, Map.of(), "high", false),
                "default");

        assertThat(response.createdTasks()).containsExactly("task-A1", "task-A2");
    }

    @Test
    void executeProcess_usesProcessDefinitionWhenIdProvided() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("proc-def");
        when(processRepository.save(any())).thenReturn(saved);
        when(bpmnEngineClient.startProcess(eq("custom_process"), any()))
                .thenReturn(new BpmnStartResponse(null, List.of()));
        when(bpmnDefinitionService.getTasksForExecution("def-1", "default"))
                .thenReturn(List.of(
                        Map.of("bpmn_task_id", "T1", "task_definition_id", "T1",
                                "name", "Step One", "task_type", "user_task",
                                "priority", "medium", "estimated_duration_minutes", 60,
                                "required_skills", List.of(), "input_data", Map.of()),
                        Map.of("bpmn_task_id", "T2", "task_definition_id", "T2",
                                "name", "Step Two", "task_type", "user_task",
                                "priority", "medium", "estimated_duration_minutes", 30,
                                "required_skills", List.of(), "input_data", Map.of())));
        when(taskRepository.save(any())).thenAnswer(inv -> {
            TaskInstanceDocument t = inv.getArgument(0);
            t.setId("task-" + t.getBpmnTaskId());
            return t;
        });

        var response = processService.executeProcess(
                new ProcessExecutionRequest("custom_process", "order-def", "def-1", Map.of(), "high", false),
                "default");

        assertThat(response.createdTasks()).containsExactly("task-T1", "task-T2");
    }

    @Test
    void executeProcess_onActivationCreatesOnlyFirstFieldTask() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("proc-dyn");
        when(processRepository.save(any())).thenReturn(saved);
        when(bpmnEngineClient.startProcess(eq("fiber_lite"), any()))
                .thenReturn(new BpmnStartResponse(null, List.of()));
        when(bpmnDefinitionService.resolveSettings(any(), eq("fiber_lite"), any()))
                .thenReturn(
                        ProcessOrchestrationSettings.fromMap(
                                Map.of("taskMaterialization", "on_activation")));
        when(bpmnDefinitionService.getTasksForExecution("def-dyn", "default"))
                .thenReturn(
                        List.of(
                                Map.of(
                                        "bpmn_task_id",
                                        "T1",
                                        "task_definition_id",
                                        "T1",
                                        "name",
                                        "Install",
                                        "task_type",
                                        "user_task"),
                                Map.of(
                                        "bpmn_task_id",
                                        "S1",
                                        "task_definition_id",
                                        "S1",
                                        "name",
                                        "AI Audit",
                                        "task_type",
                                        "service_task"),
                                Map.of(
                                        "bpmn_task_id",
                                        "T2",
                                        "task_definition_id",
                                        "T2",
                                        "name",
                                        "Sign-off",
                                        "task_type",
                                        "user_task")));
        when(taskRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            TaskInstanceDocument t = inv.getArgument(0);
                            t.setId("task-" + t.getBpmnTaskId());
                            return t;
                        });

        var response =
                processService.executeProcess(
                        new ProcessExecutionRequest("fiber_lite", "order-dyn", "def-dyn", Map.of(), "high", false),
                        "default");

        assertThat(response.createdTasks()).containsExactly("task-T1");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pending =
                (List<Map<String, Object>>)
                        saved.getExecutionData().get(ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY);
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).get("bpmn_task_id")).isEqualTo("T2");
    }

    @Test
    void executeProcess_fiberEquipmentReplacementCreatesFiberInstallAndRepairEquipment() {
        ProcessInstanceDocument saved = new ProcessInstanceDocument();
        saved.setId("proc-equip");
        when(processRepository.save(any())).thenReturn(saved);
        when(processRepository.findById("proc-equip")).thenReturn(java.util.Optional.of(saved));
        when(bpmnEngineClient.startProcess(eq("fiber_equipment_replacement"), any()))
                .thenReturn(new BpmnStartResponse(null, List.of()));
        when(bpmnDefinitionService.resolveSettings(any(), eq("fiber_equipment_replacement"), any()))
                .thenReturn(
                        ProcessOrchestrationSettings.fromMap(
                                Map.of("taskMaterialization", "on_activation")));
        when(bpmnDefinitionService.findActiveTasksByProcessKey("fiber_equipment_replacement", "default"))
                .thenReturn(
                        java.util.Optional.of(
                                List.of(
                                        Map.of(
                                                "bpmn_task_id",
                                                "auto_assign",
                                                "task_definition_id",
                                                "auto_assign",
                                                "name",
                                                "Auto Assign",
                                                "task_type",
                                                "service_task"),
                                        Map.of(
                                                "bpmn_task_id",
                                                "verify_equipment",
                                                "task_definition_id",
                                                "verify_equipment",
                                                "name",
                                                "Verify equipment",
                                                "task_type",
                                                "user_task"))));
        java.util.List<TaskInstanceDocument> stored = new java.util.ArrayList<>();
        when(taskRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            TaskInstanceDocument t = inv.getArgument(0);
                            if (t.getId() == null) {
                                t.setId("task-" + t.getBpmnTaskId());
                            }
                            stored.add(t);
                            return t;
                        });
        when(taskRepository.findByProcessInstanceIdAndTenantId(eq("proc-equip"), eq("default")))
                .thenAnswer(inv -> java.util.List.copyOf(stored));

        var response =
                processService.executeProcess(
                        new ProcessExecutionRequest(
                                "fiber_equipment_replacement", "order-equip", null, Map.of(), "high", false),
                        "default");

        assertThat(stored)
                .extracting(TaskInstanceDocument::getName)
                .contains("Fiber Install", "Repair Equipment", "Verify equipment");
        assertThat(stored)
                .extracting(TaskInstanceDocument::getBpmnTaskId)
                .contains("fiber-install", "repair_equipment", "verify_equipment");
        assertThat(response.createdTasks())
                .containsAll(
                        stored.stream()
                                .filter(
                                        t ->
                                                "fiber-install".equals(t.getBpmnTaskId())
                                                        || "repair_equipment".equals(t.getBpmnTaskId())
                                                        || "verify_equipment".equals(t.getBpmnTaskId()))
                                .map(TaskInstanceDocument::getId)
                                .toList());
        assertThat(stored).extracting(TaskInstanceDocument::getName).doesNotContain("Fiber Installation (Demo)");
    }

    @Test
    void completeTask_onActivationCreatesNextPendingTaskWithoutClosingProcess() {
        TaskInstanceDocument first = task("task-T1", "Install", "in_progress");
        first.setBpmnTaskId("T1");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setTasks(List.of("task-T1"));
        process.setExecutionData(
                new java.util.HashMap<>(
                        Map.of(
                                ProcessOrchestrationSettings.EXECUTION_KEY,
                                Map.of("taskMaterialization", "on_activation"),
                                ProcessOrchestrationSettings.PENDING_BLUEPRINTS_KEY,
                                List.of(
                                        Map.of(
                                                "bpmn_task_id",
                                                "T2",
                                                "task_definition_id",
                                                "T2",
                                                "name",
                                                "Sign-off",
                                                "task_type",
                                                "user_task")))));

        when(taskRepository.findById("task-T1")).thenReturn(Optional.of(first));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(first))
                .thenReturn(List.of(first, task("task-T2", "Sign-off", "pending")));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            TaskInstanceDocument t = inv.getArgument(0);
                            if ("T2".equals(t.getBpmnTaskId())) {
                                t.setId("task-T2");
                            }
                            return t;
                        });

        processService.completeTask("task-T1", "default", Map.of(), null);

        assertThat(process.getTasks()).contains("task-T1", "task-T2");
        verify(orderIntegrationClient, never()).updateOrderStatus(any(), any());
        assertThat(process.getStatus()).isNotEqualTo("completed");
    }

    @Test
    void completeTask_skipsVisionWhenProcessDisablesIt() throws Exception {
        TaskInstanceDocument task = task("task-1", "Install ONT", "assigned");
        task.setTaskDefinitionId("feasibility-step-3");
        task.setBpmnTaskId("Bpmn1");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setTasks(List.of("task-1"));
        process.setExecutionData(
                Map.of(
                        ProcessOrchestrationSettings.EXECUTION_KEY,
                        Map.of("vision", false)));

        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(task));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.completeTask("task-1", "default", Map.of(), null);

        verify(taskEvaluationService, never()).evaluateTask(any(), any());
        assertThat(task.getStatus()).isEqualTo("completed");
    }

    @Test
    void completeTask_allowsOutOfSequenceWhenProcessDisablesEnforcement() {
        TaskInstanceDocument first = task("task-a", "Task A", "pending");
        TaskInstanceDocument second = task("task-b", "Task B", "pending");
        second.setBpmnTaskId("BpmnB");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setTasks(List.of("task-a", "task-b"));
        process.setExecutionData(
                Map.of(
                        ProcessOrchestrationSettings.EXECUTION_KEY,
                        Map.of("enforceSequence", false)));

        when(taskRepository.findById("task-b")).thenReturn(Optional.of(second));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(first, second));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        processService.completeTask("task-b", "default", Map.of(), null);

        assertThat(second.getStatus()).isEqualTo("completed");
    }

    @Test
    void completeTask_usesEngineNextTasksWhenOnActivation() {
        TaskInstanceDocument first = task("task-T1", "Install", "in_progress");
        first.setBpmnTaskId("Task_A");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setProcessId("fiber_lite");
        process.setTasks(List.of("task-T1"));
        process.setExecutionData(
                new java.util.HashMap<>(
                        Map.of(
                                ProcessOrchestrationSettings.EXECUTION_KEY,
                                Map.of("taskMaterialization", "on_activation"))));

        when(taskRepository.findById("task-T1")).thenReturn(Optional.of(first));
        when(taskRepository.findByProcessInstanceIdAndTenantId("proc-seq", "default"))
                .thenReturn(List.of(first));
        when(processRepository.findById("proc-seq")).thenReturn(Optional.of(process));
        when(taskRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            TaskInstanceDocument t = inv.getArgument(0);
                            if ("Task_B".equals(t.getBpmnTaskId())) {
                                t.setId("task-T2");
                            }
                            return t;
                        });
        when(bpmnEngineClient.completeTask(any(), any()))
                .thenReturn(
                        new BpmnAdvanceResponse(
                                "exec-1",
                                List.of(
                                        Map.of(
                                                "bpmn_task_id",
                                                "Task_B",
                                                "task_definition_id",
                                                "Task_B",
                                                "name",
                                                "Sign-off",
                                                "task_type",
                                                "user_task")),
                                Map.of(),
                                false));

        processService.completeTask("task-T1", "default", Map.of(), null);

        assertThat(process.getTasks()).contains("task-T1", "task-T2");
    }

    private static ProcessInstanceDocument fiberEquipmentProcess() {
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-seq");
        process.setProcessId("fiber_equipment_replacement");
        process.setOrderId("order-1");
        process.setTasks(List.of("task-1"));
        return process;
    }

    private static TaskInstanceDocument task(String id, String name, String status) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setName(name);
        doc.setStatus(status);
        doc.setTenantId("default");
        doc.setProcessInstanceId("proc-seq");
        doc.setOrderId("order-1");
        doc.setTaskDefinitionId("def");
        doc.setBpmnTaskId("bpmn-" + id);
        doc.setTaskType("userTask");
        doc.setCreatedAt(Instant.now());
        return doc;
    }
}
