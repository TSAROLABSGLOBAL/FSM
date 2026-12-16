package com.wfm.integrated.integration.ingestion;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

@Component
public class XmlOrderParser {

    public Map<String, Object> parseServiceOrder(String xmlContent) {
        Map<String, Object> json = xmlToMap(xmlContent);
        if (json.containsKey("ServiceFeasibilityRequest")) {
            Object requestObj = json.get("ServiceFeasibilityRequest");
            if (requestObj instanceof Map<?, ?> request) {
                return mapServiceFeasibilityRequest((Map<String, Object>) request);
            }
        }
        return json;
    }

    public Map<String, Object> xmlToMap(String xmlContent) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document doc =
                    factory.newDocumentBuilder().parse(new InputSource(new StringReader(xmlContent)));
            Element root = doc.getDocumentElement();
            String rootName = localName(root);
            return Map.of(rootName, elementToValue(root));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to parse XML: " + ex.getMessage(), ex);
        }
    }

  @SuppressWarnings("unchecked")
    private Map<String, Object> mapServiceFeasibilityRequest(Map<String, Object> request) {
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("id", request.get("id"));
        order.put("externalId", request.get("externalId"));
        order.put("priority", request.get("priority"));
        order.put("category", request.get("category"));
        order.put("state", request.get("state"));
        order.put("orderDate", request.get("orderDate"));
        order.put("requestedCompletionDate", request.get("requestedCompletionDate"));
        order.put("description", request.get("description"));
        order.put("relatedParty", extractRelatedParty(request.get("relatedParty")));
        order.put("serviceOrderItem", extractServiceOrderItems(request.get("serviceOrderItem")));
        order.put("note", request.get("note"));
        return order;
    }

  @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractRelatedParty(Object relatedParty) {
        if (relatedParty == null) {
            return List.of();
        }
        List<Map<String, Object>> items = asElementList(relatedParty);
        if (items.isEmpty() && relatedParty instanceof Map<?, ?> map) {
            Object nested = ((Map<String, Object>) map).get("item");
            items = asElementList(nested);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : items) {
            Map<String, Object> party = new LinkedHashMap<>();
            party.put("id", item.get("id"));
            party.put("role", item.get("role"));
            party.put("name", item.get("name"));
            party.put("referredType", item.get("attr_referredType"));
            result.add(party);
        }
        return result;
    }

  @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractServiceOrderItems(Object serviceOrderItem) {
        if (serviceOrderItem == null) {
            return List.of();
        }
        List<Map<String, Object>> items = asElementList(serviceOrderItem);
        if (items.isEmpty() && serviceOrderItem instanceof Map<?, ?> map) {
            items = asElementList(((Map<String, Object>) map).get("item"));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : items) {
            Object serviceObj = item.get("service");
            Map<String, Object> service = serviceObj instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            Map<String, Object> orderItem = new LinkedHashMap<>();
            orderItem.put("id", item.get("id"));
            orderItem.put("action", item.get("action"));
            orderItem.put("tag", item.get("tag"));
            Map<String, Object> serviceMap = new LinkedHashMap<>();
            serviceMap.put("id", service.get("id"));
            serviceMap.put("category", service.get("category"));
            serviceMap.put("serviceType", service.get("serviceType"));
            serviceMap.put("serviceCharacteristic", extractCharacteristics(service.get("serviceCharacteristic")));
            serviceMap.put("place", extractPlaces(service.get("place")));
            orderItem.put("service", serviceMap);
            result.add(orderItem);
        }
        return result;
    }

  @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractCharacteristics(Object characteristics) {
        List<Map<String, Object>> items = asElementList(characteristics);
        if (items.isEmpty() && characteristics instanceof Map<?, ?> map) {
            items = asElementList(((Map<String, Object>) map).get("item"));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : items) {
            result.add(
                    Map.of(
                            "name", item.get("name"),
                            "value", item.get("value"),
                            "valueType", item.get("valueType")));
        }
        return result;
    }

  @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractPlaces(Object place) {
        List<Map<String, Object>> items = asElementList(place);
        if (items.isEmpty() && place instanceof Map<?, ?> map) {
            items = asElementList(((Map<String, Object>) map).get("item"));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : items) {
            Object geo = item.get("geographicLocation");
            Map<String, Object> geoMap = geo instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            Map<String, Object> placeData = new LinkedHashMap<>();
            placeData.put("id", item.get("id"));
            placeData.put("role", item.get("role"));
            placeData.put("type", item.get("attr_type"));
            placeData.put("street", item.get("street"));
            placeData.put("city", item.get("city"));
            placeData.put("postalCode", item.get("postalCode"));
            placeData.put("country", item.get("country"));
            placeData.put(
                    "geographicLocation",
                    Map.of(
                            "siteA", geoMap.getOrDefault("SiteA", geoMap.get("siteA")),
                            "siteB", geoMap.getOrDefault("SiteB", geoMap.get("siteB"))));
            result.add(placeData);
        }
        return result;
    }

  @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asElementList(Object value) {
        if (value instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> map) {
                    result.add((Map<String, Object>) map);
                }
            }
            return result;
        }
        if (value instanceof Map<?, ?> map) {
            return List.of((Map<String, Object>) map);
        }
        return List.of();
    }

    private Object elementToValue(Element element) {
        NodeList children = element.getChildNodes();
        Map<String, Object> childMap = new LinkedHashMap<>();
        boolean hasElementChildren = false;
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            hasElementChildren = true;
            Element child = (Element) node;
            String tag = localName(child);
            Object childValue = elementToValue(child);
            if (childMap.containsKey(tag)) {
                Object existing = childMap.get(tag);
                if (existing instanceof List<?> list) {
                    List<Object> copy = new ArrayList<>(list);
                    copy.add(childValue);
                    childMap.put(tag, copy);
                } else {
                    List<Object> list = new ArrayList<>();
                    list.add(existing);
                    list.add(childValue);
                    childMap.put(tag, list);
                }
            } else {
                childMap.put(tag, childValue);
            }
        }
        if (!hasElementChildren) {
            String text = element.getTextContent();
            return text != null ? text.trim() : "";
        }
        if (element.hasAttributes()) {
            Map<String, String> attrs = new LinkedHashMap<>();
            for (int i = 0; i < element.getAttributes().getLength(); i++) {
                Node attr = element.getAttributes().item(i);
                attrs.put("attr_" + localName(attr), attr.getNodeValue());
            }
            childMap.put("@attributes", attrs);
        }
        return childMap;
    }

    private static String localName(Node node) {
        String name = node.getLocalName();
        if (name == null || name.isBlank()) {
            name = node.getNodeName();
        }
        int idx = name.indexOf('}');
        return idx >= 0 ? name.substring(idx + 1) : name;
    }
}
