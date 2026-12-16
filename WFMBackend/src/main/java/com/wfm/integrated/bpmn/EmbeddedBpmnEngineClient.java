package com.wfm.integrated.bpmn;

import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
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
        return new BpmnAdvanceResponse(
                instanceId != null ? "embedded-" + instanceId : null, next, request.outputData(), completed);
    }

    @Override
    public void cancelExecution(String executionId, BpmnCancelRequest request) {
        if (executionId != null && executionId.startsWith("embedded-")) {
            String instanceId = executionId.substring("embedded-".length());
            xmlByInstance.remove(instanceId);
            processKeyByInstance.remove(instanceId);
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

    private static boolean evaluateConditions(Map<String, Object> data) {
        if (data == null) {
            return false;
        }
        Object flag = data.get(EVALUATE_CONDITIONS_KEY);
        return Boolean.TRUE.equals(flag) || "true".equalsIgnoreCase(String.valueOf(flag));
    }
}
