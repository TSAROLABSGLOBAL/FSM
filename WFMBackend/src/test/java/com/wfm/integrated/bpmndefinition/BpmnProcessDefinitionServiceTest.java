package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.CreateRequest;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DeployResponse;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.UpdateRequest;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.process.orchestration.ProcessOrchestrationSettings;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BpmnProcessDefinitionServiceTest {

    @Mock
    private BpmnProcessDefinitionRepository repository;

    @Mock
    private BpmnXmlParser xmlParser;

    private BpmnProcessDefinitionService service;

    @BeforeEach
    void setUp() {
        service = new BpmnProcessDefinitionService(repository, xmlParser);
        lenient().when(xmlParser.parseProcessProperties(any())).thenReturn(Map.of());
    }

    private BpmnProcessDefinitionDocument doc(String id) {
        var doc = new BpmnProcessDefinitionDocument();
        doc.setId(id);
        doc.setTenantId("default");
        doc.setName("Test Process");
        doc.setProcessKey("test_proc");
        doc.setBpmnXml("<bpmn/>");
        doc.setVersion("1.0");
        doc.setStatus("draft");
        return doc;
    }

    @Test
    void create_parsesTasksAndSetsStatusDraft() {
        var parsedTasks = List.of(Map.<String, Object>of("bpmn_task_id", "T1", "name", "Step 1"));
        when(xmlParser.parseTasks(any())).thenReturn(parsedTasks);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var req = new CreateRequest("Test", "desc", "test_proc", "<bpmn/>", "1.0", null, null, null, "user1");
        var response = service.create(req, "default");

        assertThat(response.status()).isEqualTo("draft");
        assertThat(response.parsedTasks()).isEqualTo(parsedTasks);
        assertThat(response.processKey()).isEqualTo("test_proc");
    }

    @Test
    void deploy_setsStatusActiveAndReparsesTasks() {
        var docEntity = doc("def-1");
        var tasks = List.of(Map.<String, Object>of("bpmn_task_id", "T1", "name", "Task"));
        when(repository.findById("def-1")).thenReturn(Optional.of(docEntity));
        when(xmlParser.parseTasks(any())).thenReturn(tasks);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        DeployResponse resp = service.deploy("def-1", "default");

        assertThat(resp.status()).isEqualTo("active");
        assertThat(resp.parsedTasks()).isEqualTo(tasks);
        assertThat(resp.message()).contains("1 task(s)");
    }

    @Test
    void get_throwsWhenNotFound() {
        when(repository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get("missing", "default"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void get_throwsWhenWrongTenant() {
        var docEntity = doc("def-2");
        docEntity.setTenantId("other");
        when(repository.findById("def-2")).thenReturn(Optional.of(docEntity));

        assertThatThrownBy(() -> service.get("def-2", "default"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void update_reparsesBpmnXmlWhenProvided() {
        var docEntity = doc("def-3");
        var newTasks = List.of(Map.<String, Object>of("bpmn_task_id", "T2", "name", "Updated Step"));
        when(repository.findById("def-3")).thenReturn(Optional.of(docEntity));
        when(xmlParser.parseTasks("<new/>")).thenReturn(newTasks);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var req = new UpdateRequest(null, null, "<new/>", null, null, null, null, null, null);
        var resp = service.update("def-3", "default", req);

        assertThat(resp.parsedTasks()).isEqualTo(newTasks);
    }

    @Test
    void getTasksForExecution_returnsParsedTasksIfCached() {
        var docEntity = doc("def-4");
        var cached = List.of(Map.<String, Object>of("bpmn_task_id", "T1", "name", "Cached"));
        docEntity.setParsedTasks(cached);
        when(repository.findById("def-4")).thenReturn(Optional.of(docEntity));

        var tasks = service.getTasksForExecution("def-4", "default");

        assertThat(tasks).isEqualTo(cached);
    }

    @Test
    void delete_removesEntity() {
        var docEntity = doc("def-5");
        when(repository.findById("def-5")).thenReturn(Optional.of(docEntity));

        service.delete("def-5", "default");

        verify(repository).delete(docEntity);
    }

    @Test
    void list_filtersByStatusWhenProvided() {
        when(repository.findByTenantIdAndStatus("default", "active")).thenReturn(List.of());

        var result = service.list("default", "active");

        assertThat(result).isEmpty();
        verify(repository).findByTenantIdAndStatus("default", "active");
    }

    @Test
    void findActiveTasksByProcessKey_returnsCachedTasksWhenDefinitionFound() {
        var docEntity = doc("def-6");
        docEntity.setProcessKey("fiber_install");
        docEntity.setStatus("active");
        var tasks = List.of(Map.<String, Object>of("bpmn_task_id", "T1", "name", "Install Fiber"));
        docEntity.setParsedTasks(tasks);
        when(repository.findFirstByTenantIdAndProcessKeyAndStatus("default", "fiber_install", "active"))
                .thenReturn(Optional.of(docEntity));

        var result = service.findActiveTasksByProcessKey("fiber_install", "default");

        assertThat(result).isPresent();
        assertThat(result.get()).isEqualTo(tasks);
    }

    @Test
    void findActiveTasksByProcessKey_returnsEmptyWhenNoActiveDefinition() {
        when(repository.findFirstByTenantIdAndProcessKeyAndStatus("default", "unknown_process", "active"))
                .thenReturn(Optional.empty());

        var result = service.findActiveTasksByProcessKey("unknown_process", "default");

        assertThat(result).isEmpty();
    }

    @Test
    void findActiveTasksByProcessKey_reparsesBpmnXmlWhenCacheEmpty() {
        var docEntity = doc("def-7");
        docEntity.setProcessKey("plumbing_repair");
        docEntity.setStatus("active");
        docEntity.setParsedTasks(Collections.emptyList());
        var reparsed = List.of(Map.<String, Object>of("bpmn_task_id", "P1", "name", "Check Pipe"));
        when(repository.findFirstByTenantIdAndProcessKeyAndStatus("default", "plumbing_repair", "active"))
                .thenReturn(Optional.of(docEntity));
        when(xmlParser.parseTasks("<bpmn/>")).thenReturn(reparsed);

        var result = service.findActiveTasksByProcessKey("plumbing_repair", "default");

        assertThat(result).isPresent();
        assertThat(result.get()).isEqualTo(reparsed);
    }

    @Test
    void resolveSettings_readsActiveDefinitionXmlAndMetadata() {
        var docEntity = doc("def-8");
        docEntity.setProcessKey("fiber_lite");
        docEntity.setStatus("active");
        docEntity.setMetadata(Map.of("autoAssign", false));
        when(repository.findFirstByTenantIdAndProcessKeyAndStatus("default", "fiber_lite", "active"))
                .thenReturn(Optional.of(docEntity));
        when(xmlParser.parseProcessProperties("<bpmn/>"))
                .thenReturn(Map.of("wfm.taskMaterialization", "on_activation"));

        ProcessOrchestrationSettings settings = service.resolveSettings(null, "fiber_lite", "default");

        assertThat(settings.materializeOnActivation()).isTrue();
        assertThat(settings.autoAssign()).isFalse();
    }

    @Test
    void resolveSettings_defaultsWhenNoActiveDefinition() {
        when(repository.findFirstByTenantIdAndProcessKeyAndStatus("default", "unknown", "active"))
                .thenReturn(Optional.empty());

        ProcessOrchestrationSettings settings = service.resolveSettings(null, "unknown", "default");

        assertThat(settings.materializeOnActivation()).isFalse();
        assertThat(settings.enforceTaskSequence()).isTrue();
    }
}
