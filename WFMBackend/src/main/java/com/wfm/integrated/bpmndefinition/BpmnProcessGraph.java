package com.wfm.integrated.bpmndefinition;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Parsed BPMN process graph used by the embedded token engine. Exclusive gateways take the
 * default / first flow unless {@code evaluateConditions} is true (Phase 4).
 */
public final class BpmnProcessGraph {

    public record Node(
            String id,
            String name,
            String type,
            String implementation,
            List<String> requiredSkills,
            Map<String, Object> taskInputData,
            String messageName) {
        public Node(String id, String name, String type) {
            this(id, name, type, null, List.of(), Map.of(), null);
        }

        public Node(String id, String name, String type, String implementation) {
            this(id, name, type, implementation, List.of(), Map.of(), null);
        }

        public Node(
                String id,
                String name,
                String type,
                String implementation,
                List<String> requiredSkills,
                Map<String, Object> taskInputData) {
            this(id, name, type, implementation, requiredSkills, taskInputData, null);
        }

        boolean isTask() {
            return type != null && (type.endsWith("Task") || "task".equals(type));
        }

        public boolean isMessageCatch() {
            return "intermediateCatchEvent".equals(type);
        }

        boolean isStart() {
            return "startEvent".equals(type);
        }

        boolean isEnd() {
            return "endEvent".equals(type);
        }

        boolean isExclusiveGateway() {
            return "exclusiveGateway".equals(type);
        }

        boolean isParallelGateway() {
            return "parallelGateway".equals(type) || "inclusiveGateway".equals(type);
        }

        boolean isServiceLike() {
            return "serviceTask".equals(type)
                    || "scriptTask".equals(type)
                    || "sendTask".equals(type)
                    || "businessRuleTask".equals(type);
        }

        Map<String, Object> toBlueprint() {
            Map<String, Object> task = new LinkedHashMap<>();
            task.put("bpmn_task_id", id);
            task.put("task_definition_id", id);
            task.put("name", name != null && !name.isBlank() ? name : id);
            task.put("task_type", camelToSnake(type));
            if (implementation != null && !implementation.isBlank()) {
                task.put("implementation", implementation);
                task.put("topic", implementation);
            }
            task.put("priority", "medium");
            task.put("estimated_duration_minutes", 60);
            task.put(
                    "required_skills",
                    requiredSkills != null ? List.copyOf(requiredSkills) : List.of());
            task.put(
                    "input_data",
                    taskInputData != null && !taskInputData.isEmpty()
                            ? new LinkedHashMap<>(taskInputData)
                            : Map.of());
            if (isMessageCatch()) {
                task.put("wait", true);
                if (messageName != null && !messageName.isBlank()) {
                    task.put("message_name", messageName);
                }
            }
            return task;
        }

        private static String camelToSnake(String camel) {
            if (camel == null) {
                return "user_task";
            }
            return camel.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
        }
    }

    public record Flow(String id, String source, String target, String condition, boolean isDefault) {}

    private final Map<String, Node> nodes;
    private final Map<String, List<Flow>> outgoing;
    private final Map<String, String> defaultFlowByGateway;

    BpmnProcessGraph(
            Map<String, Node> nodes,
            Map<String, List<Flow>> outgoing,
            Map<String, String> defaultFlowByGateway) {
        this.nodes = nodes;
        this.outgoing = outgoing;
        this.defaultFlowByGateway = defaultFlowByGateway;
    }

    public List<Map<String, Object>> firstActiveTasks(
            Map<String, Object> variables, boolean evaluateConditions, boolean includeServiceTasks) {
        Node start =
                nodes.values().stream().filter(Node::isStart).findFirst().orElse(null);
        if (start == null) {
            return List.of();
        }
        return collectTasksFrom(start.id(), variables, evaluateConditions, includeServiceTasks);
    }

    public List<Map<String, Object>> nextTasksAfter(
            String completedNodeId,
            Map<String, Object> variables,
            boolean evaluateConditions,
            boolean includeServiceTasks) {
        if (completedNodeId == null || !nodes.containsKey(completedNodeId)) {
            return List.of();
        }
        return collectTasksFrom(completedNodeId, variables, evaluateConditions, includeServiceTasks);
    }

    public boolean reachesEndOnly(
            String completedNodeId,
            Map<String, Object> variables,
            boolean evaluateConditions,
            boolean includeServiceTasks) {
        List<Map<String, Object>> next =
                collectTasksFrom(completedNodeId, variables, evaluateConditions, includeServiceTasks);
        if (!next.isEmpty()) {
            return false;
        }
        List<Node> frontier = successors(completedNodeId, variables, evaluateConditions);
        if (frontier.isEmpty()) {
            return true;
        }
        return frontier.stream().allMatch(n -> n.isEnd() || (!includeServiceTasks && n.isServiceLike()));
    }

    private List<Map<String, Object>> collectTasksFrom(
            String fromId,
            Map<String, Object> variables,
            boolean evaluateConditions,
            boolean includeServiceTasks) {
        List<Map<String, Object>> tasks = new ArrayList<>();
        collect(fromId, variables, evaluateConditions, includeServiceTasks, tasks, new ArrayList<>());
        return tasks;
    }

    private void collect(
            String fromId,
            Map<String, Object> variables,
            boolean evaluateConditions,
            boolean includeServiceTasks,
            List<Map<String, Object>> tasks,
            List<String> visiting) {
        if (visiting.contains(fromId)) {
            return;
        }
        visiting.add(fromId);
        for (Node next : successors(fromId, variables, evaluateConditions)) {
            if (next.isMessageCatch()) {
                tasks.add(next.toBlueprint());
            } else if (next.isTask()) {
                if (!includeServiceTasks && next.isServiceLike()) {
                    collect(next.id(), variables, evaluateConditions, includeServiceTasks, tasks, visiting);
                } else {
                    tasks.add(next.toBlueprint());
                }
            } else if (next.isEnd()) {
                // stop this branch
            } else {
                collect(next.id(), variables, evaluateConditions, includeServiceTasks, tasks, visiting);
            }
        }
        visiting.remove(visiting.size() - 1);
    }

    private List<Node> successors(String fromId, Map<String, Object> variables, boolean evaluateConditions) {
        List<Flow> flows = outgoing.getOrDefault(fromId, List.of());
        Node current = nodes.get(fromId);
        List<Flow> chosen = chooseFlows(current, flows, variables, evaluateConditions);
        List<Node> result = new ArrayList<>();
        for (Flow flow : chosen) {
            Node target = nodes.get(flow.target());
            if (target != null) {
                result.add(target);
            }
        }
        return result;
    }

    private List<Flow> chooseFlows(
            Node current, List<Flow> flows, Map<String, Object> variables, boolean evaluateConditions) {
        if (flows.isEmpty()) {
            return List.of();
        }
        if (current != null && current.isExclusiveGateway()) {
            if (evaluateConditions) {
                Flow matched = firstMatchingCondition(flows, variables);
                if (matched != null) {
                    return List.of(matched);
                }
                Flow def = defaultFlow(current, flows);
                return def != null ? List.of(def) : List.of(flows.get(0));
            }
            Flow def = defaultFlow(current, flows);
            return List.of(def != null ? def : flows.get(0));
        }
        if (current != null && current.isParallelGateway()) {
            return flows;
        }
        return flows;
    }

    private Flow defaultFlow(Node gateway, List<Flow> flows) {
        String defaultId = gateway != null ? defaultFlowByGateway.get(gateway.id()) : null;
        if (defaultId != null) {
            return flows.stream().filter(f -> defaultId.equals(f.id())).findFirst().orElse(null);
        }
        return flows.stream().filter(f -> f.isDefault() || f.condition() == null || f.condition().isBlank())
                .findFirst()
                .orElse(null);
    }

    static Flow firstMatchingCondition(List<Flow> flows, Map<String, Object> variables) {
        for (Flow flow : flows) {
            if (flow.condition() != null
                    && !flow.condition().isBlank()
                    && BpmnConditionEvaluator.matches(flow.condition(), variables)) {
                return flow;
            }
        }
        return null;
    }

    public Node node(String id) {
        return nodes.get(id);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BpmnProcessGraph other)) {
            return false;
        }
        return Objects.equals(nodes.keySet(), other.nodes.keySet());
    }

    @Override
    public int hashCode() {
        return nodes.keySet().hashCode();
    }
}
