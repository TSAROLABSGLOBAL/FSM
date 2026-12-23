package com.wfm.integrated.bpmndefinition;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

@Component
public class BpmnXmlParser {

    private static final Logger log = LoggerFactory.getLogger(BpmnXmlParser.class);

    private static final Set<String> TASK_LOCAL_NAMES = Set.of(
            "userTask", "serviceTask", "manualTask", "scriptTask",
            "businessRuleTask", "sendTask", "receiveTask", "task");

    private static final Set<String> GRAPH_NODE_NAMES = Set.of(
            "startEvent", "endEvent", "exclusiveGateway", "parallelGateway", "inclusiveGateway",
            "userTask", "serviceTask", "manualTask", "scriptTask",
            "businessRuleTask", "sendTask", "receiveTask", "task",
            "intermediateCatchEvent");

    public List<Map<String, Object>> parseTasks(String bpmnXml) {
        if (bpmnXml == null || bpmnXml.isBlank()) {
            return List.of();
        }
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            var doc = factory
                    .newDocumentBuilder()
                    .parse(new InputSource(new StringReader(bpmnXml)));
            doc.getDocumentElement().normalize();

            // Collect all task elements keyed by id, preserving document order
            Map<String, Map<String, Object>> tasksById = new LinkedHashMap<>();
            for (String localName : TASK_LOCAL_NAMES) {
                NodeList nodes = doc.getElementsByTagNameNS("*", localName);
                for (int i = 0; i < nodes.getLength(); i++) {
                    Element el = (Element) nodes.item(i);
                    String id = el.getAttribute("id");
                    if (id == null || id.isBlank() || tasksById.containsKey(id)) continue;
                    String name = el.getAttribute("name");
                    Map<String, Object> task = new HashMap<>();
                    task.put("bpmn_task_id", id);
                    task.put("task_definition_id", id);
                    task.put("name", name != null && !name.isBlank() ? name : id);
                    task.put("task_type", camelToSnake(localName));
                    String implementation = readImplementation(el);
                    if (implementation != null) {
                        task.put("implementation", implementation);
                        task.put("topic", implementation);
                    }
                    task.put("priority", "medium");
                    task.put("estimated_duration_minutes", 60);
                    List<String> skills = readRequiredSkills(el);
                    task.put("required_skills", skills);
                    String candidateGroups = firstAttr(el, "candidateGroups", "camunda:candidateGroups");
                    if (candidateGroups != null && !candidateGroups.isBlank()) {
                        task.put("candidate_groups", candidateGroups.trim());
                    }
                    task.put("input_data", readTaskInputData(el));
                    tasksById.put(id, task);
                }
            }

            if (tasksById.isEmpty()) {
                return List.of();
            }

            // Build source→target map from sequenceFlow elements (tasks only)
            Map<String, String> next = new HashMap<>();
            NodeList flows = doc.getElementsByTagNameNS("*", "sequenceFlow");
            for (int i = 0; i < flows.getLength(); i++) {
                Element el = (Element) flows.item(i);
                String src = el.getAttribute("sourceRef");
                String tgt = el.getAttribute("targetRef");
                if (src != null && tgt != null && tasksById.containsKey(src) && tasksById.containsKey(tgt)) {
                    next.put(src, tgt);
                }
            }

            // Walk chains from roots (tasks with no incoming edge from another task)
            Set<String> hasIncoming = new HashSet<>(next.values());
            List<String> ordered = new ArrayList<>();
            for (String id : tasksById.keySet()) {
                if (!hasIncoming.contains(id)) {
                    String cur = id;
                    while (cur != null && tasksById.containsKey(cur) && !ordered.contains(cur)) {
                        ordered.add(cur);
                        cur = next.get(cur);
                    }
                }
            }
            // Append any tasks that weren't reached (parallel branches, etc.)
            for (String id : tasksById.keySet()) {
                if (!ordered.contains(id)) ordered.add(id);
            }

            return ordered.stream().map(tasksById::get).toList();
        } catch (Exception ex) {
            log.warn("Failed to parse BPMN XML for task extraction: {}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * Reads process-level WFM orchestration flags from {@code extensionElements}
     * ({@code camunda:property}, {@code wfm:property}, or any {@code property} with name/value).
     */
    public Map<String, String> parseProcessProperties(String bpmnXml) {
        if (bpmnXml == null || bpmnXml.isBlank()) {
            return Map.of();
        }
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            var doc = factory
                    .newDocumentBuilder()
                    .parse(new InputSource(new StringReader(bpmnXml)));
            doc.getDocumentElement().normalize();

            NodeList processes = doc.getElementsByTagNameNS("*", "process");
            if (processes.getLength() == 0) {
                return Map.of();
            }
            Map<String, String> properties = new LinkedHashMap<>();
            for (int p = 0; p < processes.getLength(); p++) {
                collectProperties((Element) processes.item(p), properties);
            }
            return properties;
        } catch (Exception ex) {
            log.warn("Failed to parse BPMN XML for process properties: {}", ex.getMessage());
            return Map.of();
        }
    }

    public BpmnProcessGraph parseGraph(String bpmnXml) {
        if (bpmnXml == null || bpmnXml.isBlank()) {
            return new BpmnProcessGraph(Map.of(), Map.of(), Map.of());
        }
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            var doc = factory
                    .newDocumentBuilder()
                    .parse(new InputSource(new StringReader(bpmnXml)));
            doc.getDocumentElement().normalize();

            Map<String, String> messageNamesById = readMessageNames(doc);
            Map<String, BpmnProcessGraph.Node> nodes = new LinkedHashMap<>();
            Map<String, String> defaultFlowByGateway = new HashMap<>();
            for (String localName : GRAPH_NODE_NAMES) {
                NodeList nodeList = doc.getElementsByTagNameNS("*", localName);
                for (int i = 0; i < nodeList.getLength(); i++) {
                    Element el = (Element) nodeList.item(i);
                    String id = el.getAttribute("id");
                    if (id == null || id.isBlank() || nodes.containsKey(id)) {
                        continue;
                    }
                    String name = el.getAttribute("name");
                    nodes.put(
                            id,
                            new BpmnProcessGraph.Node(
                                    id,
                                    name != null && !name.isBlank() ? name : id,
                                    localName,
                                    readImplementation(el),
                                    readRequiredSkills(el),
                                    readTaskInputData(el),
                                    readCatchMessageName(el, messageNamesById)));
                    String defaultFlow = el.getAttribute("default");
                    if (defaultFlow != null && !defaultFlow.isBlank()) {
                        defaultFlowByGateway.put(id, defaultFlow);
                    }
                }
            }

            Map<String, List<BpmnProcessGraph.Flow>> outgoing = new LinkedHashMap<>();
            NodeList flows = doc.getElementsByTagNameNS("*", "sequenceFlow");
            for (int i = 0; i < flows.getLength(); i++) {
                Element el = (Element) flows.item(i);
                String id = el.getAttribute("id");
                String src = el.getAttribute("sourceRef");
                String tgt = el.getAttribute("targetRef");
                if (src == null || tgt == null || src.isBlank() || tgt.isBlank()) {
                    continue;
                }
                String condition = null;
                NodeList expressions = el.getElementsByTagNameNS("*", "conditionExpression");
                if (expressions.getLength() > 0) {
                    condition = expressions.item(0).getTextContent();
                    if (condition != null) {
                        condition = condition.trim();
                    }
                }
                boolean isDefault = defaultFlowByGateway.containsValue(id);
                BpmnProcessGraph.Flow flow =
                        new BpmnProcessGraph.Flow(id, src, tgt, condition, isDefault);
                outgoing.computeIfAbsent(src, k -> new ArrayList<>()).add(flow);
            }
            return new BpmnProcessGraph(nodes, outgoing, defaultFlowByGateway);
        } catch (Exception ex) {
            log.warn("Failed to parse BPMN XML graph: {}", ex.getMessage());
            return new BpmnProcessGraph(Map.of(), Map.of(), Map.of());
        }
    }

    private static void collectProperties(Element process, Map<String, String> into) {
        NodeList extensions = process.getElementsByTagNameNS("*", "extensionElements");
        for (int i = 0; i < extensions.getLength(); i++) {
            Element ext = (Element) extensions.item(i);
            if (!process.equals(ext.getParentNode())) {
                continue;
            }
            collectNamedValues(ext, into);
        }
    }

    private static void collectNamedValues(Element root, Map<String, String> into) {
        NodeList children = root.getElementsByTagName("*");
        for (int i = 0; i < children.getLength(); i++) {
            Element el = (Element) children.item(i);
            String local = el.getLocalName();
            if (local == null) {
                continue;
            }
            if ("property".equals(local) || "Property".equals(local)) {
                String name = firstAttr(el, "name", "key");
                String value = firstAttr(el, "value");
                if (value == null || value.isBlank()) {
                    String text = el.getTextContent();
                    value = text != null ? text.trim() : null;
                }
                if (name != null && !name.isBlank() && value != null && !value.isBlank()) {
                    into.put(name.trim(), value.trim());
                }
            }
        }
    }

    private static String firstAttr(Element el, String... names) {
        for (String name : names) {
            if (el.hasAttribute(name)) {
                String value = el.getAttribute(name);
                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
        }
        return null;
    }

    private static String readImplementation(Element el) {
        String topic = el.getAttributeNS("http://camunda.org/schema/1.0/bpmn", "topic");
        if (topic != null && !topic.isBlank()) {
            return topic.trim();
        }
        String camundaClass = el.getAttributeNS("http://camunda.org/schema/1.0/bpmn", "class");
        if (camundaClass != null && !camundaClass.isBlank()) {
            return camundaClass.trim();
        }
        String implementation = el.getAttribute("implementation");
        if (implementation != null && !implementation.isBlank() && !implementation.startsWith("##")) {
            return implementation.trim();
        }
        return null;
    }

    /**
     * Task-level input hints from BPMN extension properties. When {@code wfm.planningRequired=true},
     * sets {@code activity_type} from {@code wfm.activityType} (default {@code NETWORK_PLAN}).
     */
    static Map<String, Object> readTaskInputData(Element el) {
        Map<String, String> props = readElementProperties(el);
        String planningRequired = props.get("wfm.planningRequired");
        if (planningRequired == null || !Boolean.parseBoolean(planningRequired.trim())) {
            return Map.of();
        }
        String activityType = props.get("wfm.activityType");
        if (activityType == null || activityType.isBlank()) {
            activityType = "NETWORK_PLAN";
        }
        return Map.of("activity_type", activityType.trim());
    }

    private static Map<String, String> readElementProperties(Element el) {
        Map<String, String> props = new HashMap<>();
        NodeList extensions = el.getElementsByTagNameNS("*", "extensionElements");
        for (int i = 0; i < extensions.getLength(); i++) {
            Element ext = (Element) extensions.item(i);
            if (!el.equals(ext.getParentNode())) {
                continue;
            }
            collectNamedValues(ext, props);
        }
        return props;
    }

    /**
     * Skills / roles for activity-based assignment. Prefer {@code wfm.requiredSkills} property,
     * else {@code camunda:candidateGroups} (comma-separated).
     */
    static List<String> readRequiredSkills(Element el) {
        List<String> fromProps = new ArrayList<>();
        NodeList extensions = el.getElementsByTagNameNS("*", "extensionElements");
        for (int i = 0; i < extensions.getLength(); i++) {
            Element ext = (Element) extensions.item(i);
            if (!el.equals(ext.getParentNode())) {
                continue;
            }
            Map<String, String> props = new HashMap<>();
            collectNamedValues(ext, props);
            String skills = props.get("wfm.requiredSkills");
            if (skills == null) {
                skills = props.get("requiredSkills");
            }
            if (skills != null && !skills.isBlank()) {
                for (String part : skills.split("[,;|]")) {
                    String s = part.trim();
                    if (!s.isEmpty() && !fromProps.contains(s)) {
                        fromProps.add(s);
                    }
                }
            }
        }
        if (!fromProps.isEmpty()) {
            return List.copyOf(fromProps);
        }
        String groups = firstAttr(el, "candidateGroups");
        if (groups == null || groups.isBlank()) {
            groups = el.getAttributeNS("http://camunda.org/schema/1.0/bpmn", "candidateGroups");
        }
        if (groups == null || groups.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : groups.split("[,;|]")) {
            String s = part.trim();
            if (!s.isEmpty() && !out.contains(s)) {
                out.add(s);
            }
        }
        return List.copyOf(out);
    }

    private static String camelToSnake(String camel) {
        return camel.replaceAll("([A-Z])", "_$1").toLowerCase();
    }

    private static Map<String, String> readMessageNames(org.w3c.dom.Document doc) {
        Map<String, String> names = new HashMap<>();
        NodeList messages = doc.getElementsByTagNameNS("*", "message");
        for (int i = 0; i < messages.getLength(); i++) {
            Element el = (Element) messages.item(i);
            String id = el.getAttribute("id");
            String name = el.getAttribute("name");
            if (id != null && !id.isBlank()) {
                names.put(id, name != null && !name.isBlank() ? name : id);
            }
        }
        return names;
    }

    private static String readCatchMessageName(Element el, Map<String, String> messageNamesById) {
        NodeList defs = el.getElementsByTagNameNS("*", "messageEventDefinition");
        if (defs.getLength() == 0) {
            return null;
        }
        Element def = (Element) defs.item(0);
        String ref = def.getAttribute("messageRef");
        if (ref != null && !ref.isBlank() && messageNamesById.containsKey(ref)) {
            return messageNamesById.get(ref);
        }
        String name = el.getAttribute("name");
        return name != null && !name.isBlank() ? name : el.getAttribute("id");
    }
}
