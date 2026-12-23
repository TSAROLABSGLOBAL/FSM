package com.wfm.integrated.bpmn;

import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionService;
import com.wfm.integrated.bpmndefinition.BpmnProcessGraph;
import com.wfm.integrated.bpmndefinition.BpmnXmlParser;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * In-process token engine: walks the stored BPMN graph for the process instance.
 * Exclusive-gateway conditions are evaluated when {@code evaluateGatewayConditions} is true.
 */
@Component
@ConditionalOnProperty(prefix = "wfm.integration.bpmn", name = "engine-type", havingValue = "embedded")
public class EmbeddedBpmnEngineClient implements BpmnEngineClient {

    static final String EVALUATE_CONDITIONS_KEY = "evaluate_gateway_conditions";

    private final BpmnXmlParser xmlParser;
    private final BpmnProcessDefinitionService definitionService;
    private final ConcurrentHashMap<String, String> xmlByInstance = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> processKeyByInstance = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> waitingCatchByInstance = new ConcurrentHashMap<>();

    public EmbeddedBpmnEngineClient(
            BpmnXmlParser xmlParser,
            @Autowired(required = false) BpmnProcessDefinitionService definitionService) {
        this.xmlParser = xmlParser;
        this.definitionService = definitionService;
    }

    @Override
    public BpmnStartResponse startProcess(String processId, BpmnStartRequest request) {
        String instanceId = request.processInstanceId();
        String tenantId = request.tenantId() != null ? request.tenantId() : "default";
        String xml = resolveXml(processId, tenantId, request.inputData());
        if (xml != null && instanceId != null) {
            xmlByInstance.put(instanceId, xml);
            processKeyByInstance.put(instanceId, processId);
            boolean evaluate = evaluateConditions(request.inputData());
            BpmnProcessGraph graph = xmlParser.parseGraph(xml);
            List<Map<String, Object>> tasks = graph.firstActiveTasks(request.inputData(), evaluate, true);
            rememberWait(instanceId, tasks);
            return new BpmnStartResponse("embedded-" + instanceId, tasks);
        }
        return new BpmnStartResponse("embedded-" + instanceId, List.of());
    }

    @Override
    public BpmnAdvanceResponse completeTask(String bpmnTaskId, BpmnTaskCompleteRequest request) {
        String instanceId = request.processInstanceId();
        String xml = instanceId != null ? xmlByInstance.get(instanceId) : null;
        if (xml == null) {
            xml = resolveXml(request.processId(), request.tenantId(), request.outputData());
            if (xml != null && instanceId != null) {
                xmlByInstance.put(instanceId, xml);
            }
        }
        if (xml == null) {
            return BpmnAdvanceResponse.empty();
        }
        boolean evaluate = evaluateConditions(request.outputData());
        BpmnProcessGraph graph = xmlParser.parseGraph(xml);
        List<Map<String, Object>> next = graph.nextTasksAfter(bpmnTaskId, request.outputData(), evaluate, true);
        boolean completed = graph.reachesEndOnly(bpmnTaskId, request.outputData(), evaluate, true);
        rememberWait(instanceId, next);
        return new BpmnAdvanceResponse(
                instanceId != null ? "embedded-" + instanceId : null, next, request.outputData(), completed);
    }

    @Override
    public BpmnAdvanceResponse correlateMessage(String messageName, BpmnMessageCorrelateRequest request) {
        String instanceId = request.processInstanceId();
        if (instanceId == null || instanceId.isBlank()) {
            throw new BusinessRuleViolationException("process_instance_id is required to correlate a BPMN message");
        }
        String xml = xmlByInstance.get(instanceId);
        if (xml == null) {
            xml = resolveXml(request.processId(), request.tenantId(), request.variables());
            if (xml != null) {
                xmlByInstance.put(instanceId, xml);
            }
        }
        if (xml == null) {
            throw new DownstreamServiceException("BPMN definition is not available for message correlation", 502);
        }
        BpmnProcessGraph graph = xmlParser.parseGraph(xml);
        String catchId = waitingCatchByInstance.get(instanceId);
        if (catchId == null) {
            catchId = findCatchId(graph, messageName);
        }
        BpmnProcessGraph.Node catchNode = catchId != null ? graph.node(catchId) : null;
        if (catchNode == null || !catchNode.isMessageCatch()) {
            throw new BusinessRuleViolationException(
                    "Process instance " + instanceId + " is not waiting for message " + messageName);
        }
        String expected = catchNode.messageName() != null ? catchNode.messageName() : catchNode.id();
        if (messageName != null && !messageName.equals(expected) && !messageName.equals(catchNode.id())) {
            throw new BusinessRuleViolationException(
                    "Process instance " + instanceId + " is waiting for message " + expected);
        }
        waitingCatchByInstance.remove(instanceId);
        Map<String, Object> variables = request.variables() != null ? request.variables() : Map.of();
        boolean evaluate = evaluateConditions(variables);
        List<Map<String, Object>> next = graph.nextTasksAfter(catchId, variables, evaluate, true);
        boolean completed = graph.reachesEndOnly(catchId, variables, evaluate, true);
        rememberWait(instanceId, next);
        return new BpmnAdvanceResponse("embedded-" + instanceId, next, variables, completed);
    }

    @Override
    public void cancelExecution(String executionId, BpmnCancelRequest request) {
        if (executionId != null && executionId.startsWith("embedded-")) {
            String instanceId = executionId.substring("embedded-".length());
            xmlByInstance.remove(instanceId);
            processKeyByInstance.remove(instanceId);
            waitingCatchByInstance.remove(instanceId);
        }
    }

    @Override
    public boolean isEmbedded() {
        return true;
    }

    private String resolveXml(String processId, String tenantId, Map<String, Object> data) {
        if (data != null && data.get("bpmn_xml") instanceof String xml && !xml.isBlank()) {
            return xml;
        }
        if (definitionService == null || processId == null || processId.isBlank()) {
            return null;
        }
        String tenant = tenantId != null ? tenantId : "default";
        return definitionService.findActiveXmlByProcessKey(processId, tenant).orElse(null);
    }

    private void rememberWait(String instanceId, List<Map<String, Object>> tasks) {
        if (instanceId == null) {
            return;
        }
        String catchId = firstCatchId(tasks);
        if (catchId != null) {
            waitingCatchByInstance.put(instanceId, catchId);
        } else {
            waitingCatchByInstance.remove(instanceId);
        }
    }

    private static String firstCatchId(List<Map<String, Object>> tasks) {
        if (tasks == null) {
            return null;
        }
        for (Map<String, Object> task : tasks) {
            Object type = task.get("task_type");
            if (type != null && String.valueOf(type).contains("catch")) {
                Object id = task.get("bpmn_task_id");
                return id != null ? String.valueOf(id) : null;
            }
        }
        return null;
    }

    private static String findCatchId(BpmnProcessGraph graph, String messageName) {
        if (messageName == null) {
            return null;
        }
        BpmnProcessGraph.Node named = graph.node(messageName);
        if (named != null && named.isMessageCatch()) {
            return named.id();
        }
        return null;
    }

    private static boolean evaluateConditions(Map<String, Object> data) {
        if (data == null) {
            return false;
        }
        Object flag = data.get(EVALUATE_CONDITIONS_KEY);
        return Boolean.TRUE.equals(flag) || "true".equalsIgnoreCase(String.valueOf(flag));
    }
}
