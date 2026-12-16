package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.bpmn.BpmnEngineClient;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs leading BPMN service tasks via registered handlers, completing each in the engine until a
 * user/manual task (or end) is reached.
 */
@Service
public class BpmnServiceTaskDispatcher {

    private static final Logger log = LoggerFactory.getLogger(BpmnServiceTaskDispatcher.class);
    private static final int MAX_HOPS = 25;

    private final List<BpmnServiceTaskHandler> handlers;
    private final BpmnEngineClient bpmnEngineClient;

    public BpmnServiceTaskDispatcher(List<BpmnServiceTaskHandler> handlers, BpmnEngineClient bpmnEngineClient) {
        this.handlers = handlers != null ? handlers : List.of();
        this.bpmnEngineClient = bpmnEngineClient;
    }

    public BpmnAdvanceResponse drainServiceTasks(
            ProcessInstanceDocument process,
            TaskInstanceDocument relatedTask,
            String tenantId,
            List<Map<String, Object>> activeTasks,
            Map<String, Object> seedVariables) {
        List<Map<String, Object>> active = activeTasks != null ? new ArrayList<>(activeTasks) : new ArrayList<>();
        Map<String, Object> variables = new HashMap<>();
        if (seedVariables != null) {
            variables.putAll(seedVariables);
        }
        BpmnAdvanceResponse last =
                new BpmnAdvanceResponse(
                        process.getExecutionId(), active, variables, false);

        for (int hop = 0; hop < MAX_HOPS && !active.isEmpty(); hop++) {
            Map<String, Object> head = active.get(0);
            if (!isServiceTask(head)) {
                break;
            }
            active.remove(0);
            String topic = resolveTopic(head);
            BpmnServiceTaskHandler handler = findHandler(topic);
            Map<String, Object> output = new HashMap<>(variables);
            if (handler != null) {
                log.info(
                        "Executing BPMN service task topic={} bpmnId={} process={}",
                        topic,
                        head.get("bpmn_task_id"),
                        process.getId());
                Map<String, Object> result =
                        handler.execute(
                                new BpmnServiceTaskContext(process, relatedTask, tenantId, variables, head));
                if (result != null) {
                    output.putAll(result);
                    variables.putAll(result);
                }
            } else {
                log.warn("No handler for BPMN service topic {} — completing as no-op", topic);
                output.put("service_task_skipped", topic);
            }
            output.put("service_task_topic", topic);
            last =
                    bpmnEngineClient.completeTask(
                            stringVal(head.get("bpmn_task_id")),
                            new BpmnTaskCompleteRequest(
                                    process.getId(), output, tenantId, process.getProcessId()));
            if (last == null) {
                last = BpmnAdvanceResponse.empty();
            }
            // A live engine returns the next tokens. An unavailable engine returns no tasks and
            // does not complete the process; keep the remaining local blueprints so a user task
            // later in the list is not discarded.
            if (last.hasNextTasks() || last.processCompleted()) {
                active = last.tasks() != null ? new ArrayList<>(last.tasks()) : new ArrayList<>();
            }
            if (last.variables() != null) {
                variables.putAll(last.variables());
            }
            if (last.processCompleted()) {
                break;
            }
        }
        return new BpmnAdvanceResponse(
                last.executionId(), active, variables, last.processCompleted());
    }

    private BpmnServiceTaskHandler findHandler(String topic) {
        if (topic == null) {
            return null;
        }
        String normalized = topic.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
        for (BpmnServiceTaskHandler handler : handlers) {
            if (handler.topic() == null) {
                continue;
            }
            String handlerKey =
                    handler.topic().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
            if (normalized.contains(handlerKey) || handlerKey.contains(normalized)) {
                return handler;
            }
            String bare = handlerKey.replace("wfm.", "");
            if (!bare.isBlank() && normalized.contains(bare)) {
                return handler;
            }
        }
        return null;
    }

    static boolean isServiceTask(Map<String, Object> task) {
        String type = stringVal(task.getOrDefault("task_type", "")).toLowerCase(Locale.ROOT).replace('-', '_');
        return type.contains("service")
                || type.contains("script")
                || type.contains("send")
                || type.contains("business_rule");
    }

    static String resolveTopic(Map<String, Object> task) {
        for (String key : List.of("implementation", "topic")) {
            Object value = task.get(key);
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value);
            }
        }
        String name = stringVal(task.get("name"));
        String id = stringVal(task.get("bpmn_task_id"));
        String hay = ((name != null ? name : "") + " " + (id != null ? id : "")).toLowerCase(Locale.ROOT);
        if (hay.contains("assign")) {
            return "wfm.autoAssign";
        }
        if (hay.contains("vision") || hay.contains("photo")) {
            return "wfm.vision";
        }
        if ((hay.contains("audit") && hay.contains("evidence")) || hay.contains("evidenceaudit")) {
            return "wfm.evidenceAudit";
        }
        if (hay.contains("inventory") || hay.contains("custody") || hay.contains("consume")) {
            return "wfm.inventory";
        }
        if (hay.contains("closure") || hay.contains("close")) {
            return "wfm.closure";
        }
        if (hay.contains("crm") || hay.contains("callback")) {
            return "wfm.crm";
        }
        if (name != null && !name.isBlank()) {
            return name;
        }
        return id != null ? id : "unknown";
    }

    private static String stringVal(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
