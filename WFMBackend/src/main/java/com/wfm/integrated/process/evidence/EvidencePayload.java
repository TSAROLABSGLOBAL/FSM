package com.wfm.integrated.process.evidence;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured field-completion evidence stored under {@code output_data.evidence}.
 *
 * <p>Shape:
 * <pre>
 * {
 *   "photos": ["doc-id-or-url"],
 *   "installed_serials": ["SN1"],
 *   "materials_used": [{"part_number":"ONT","quantity":1,"unit":"ea"}],
 *   "test_results": [
 *     {"name":"optical_power","value":"-18.2","passed":true},
 *     {"name":"otdr","value":"passed","passed":true,
 *      "external_result_id":"OTDR-1","source_system":"EXFO-TestCloud","test_type":"OTDR",
 *      "evidence_slot":"otdr","status":"passed","measured_at":"2026-12-17T14:32:05Z",
 *      "document_ref":{"document_id":"...","filename":"otdr.pdf","content_type":"application/pdf",
 *                      "provider":"local","url":"...","sha256":"..."}}
 *   ],
 *   "customer_acknowledgement": {"signed_at":"...","name":"Jane","signature_ref":null},
 *   "faulty_device_returned_to_warehouse": false
 * }
 * </pre>
 *
 * <p>Test results reported by external test systems carry {@code external_result_id} and
 * {@code source_system}; that pair identifies them within the evidence.
 */
public final class EvidencePayload {

    public static final String OUTPUT_KEY = "evidence";

    private final List<String> photos;
    private final List<String> installedSerials;
    private final List<MaterialUsage> materialsUsed;
    private final List<TestResult> testResults;
    private final CustomerAcknowledgement customerAcknowledgement;
    /** {@code true} when the faulty device was returned to the warehouse. Null when not asked. */
    private final Boolean faultyDeviceReturnedToWarehouse;

    public EvidencePayload(
            List<String> photos,
            List<String> installedSerials,
            List<MaterialUsage> materialsUsed,
            List<TestResult> testResults,
            CustomerAcknowledgement customerAcknowledgement,
            Boolean faultyDeviceReturnedToWarehouse) {
        this.photos = photos != null ? List.copyOf(photos) : List.of();
        this.installedSerials = installedSerials != null ? List.copyOf(installedSerials) : List.of();
        this.materialsUsed = materialsUsed != null ? List.copyOf(materialsUsed) : List.of();
        this.testResults = testResults != null ? List.copyOf(testResults) : List.of();
        this.customerAcknowledgement = customerAcknowledgement;
        this.faultyDeviceReturnedToWarehouse = faultyDeviceReturnedToWarehouse;
    }

    public List<String> photos() {
        return photos;
    }

    public List<String> installedSerials() {
        return installedSerials;
    }

    public List<MaterialUsage> materialsUsed() {
        return materialsUsed;
    }

    public List<TestResult> testResults() {
        return testResults;
    }

    public CustomerAcknowledgement customerAcknowledgement() {
        return customerAcknowledgement;
    }

    public Boolean faultyDeviceReturnedToWarehouse() {
        return faultyDeviceReturnedToWarehouse;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("photos", photos);
        map.put("installed_serials", installedSerials);
        map.put(
                "materials_used",
                materialsUsed.stream().map(MaterialUsage::toMap).toList());
        map.put("test_results", testResults.stream().map(TestResult::toMap).toList());
        if (customerAcknowledgement != null) {
            map.put("customer_acknowledgement", customerAcknowledgement.toMap());
        }
        if (faultyDeviceReturnedToWarehouse != null) {
            map.put("faulty_device_returned_to_warehouse", faultyDeviceReturnedToWarehouse);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    public static EvidencePayload fromOutputData(Map<String, Object> outputData) {
        if (outputData == null || outputData.isEmpty()) {
            return empty();
        }
        Object raw = outputData.get(OUTPUT_KEY);
        if (!(raw instanceof Map<?, ?> evidenceMap)) {
            // Allow flat keys at top level for convenience
            return fromMap(outputData);
        }
        return fromMap((Map<String, Object>) evidenceMap);
    }

    @SuppressWarnings("unchecked")
    public static EvidencePayload fromMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return empty();
        }
        List<String> photos = stringList(map.get("photos"));
        List<String> serials =
                stringList(firstNonNull(map.get("installed_serials"), map.get("installedSerials")));
        List<MaterialUsage> materials = new ArrayList<>();
        Object materialsRaw = firstNonNull(map.get("materials_used"), map.get("materialsUsed"));
        if (materialsRaw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    materials.add(MaterialUsage.fromMap((Map<String, Object>) m));
                }
            }
        }
        List<TestResult> tests = new ArrayList<>();
        Object testsRaw = firstNonNull(map.get("test_results"), map.get("testResults"));
        if (testsRaw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    tests.add(TestResult.fromMap((Map<String, Object>) m));
                }
            }
        }
        CustomerAcknowledgement ack = null;
        Object ackRaw =
                firstNonNull(map.get("customer_acknowledgement"), map.get("customerAcknowledgement"));
        if (ackRaw instanceof Map<?, ?> m) {
            ack = CustomerAcknowledgement.fromMap((Map<String, Object>) m);
        }
        Boolean returned =
                booleanVal(
                        firstNonNull(
                                map.get("faulty_device_returned_to_warehouse"),
                                map.get("faultyDeviceReturnedToWarehouse")));
        return new EvidencePayload(photos, serials, materials, tests, ack, returned);
    }

    public static EvidencePayload empty() {
        return new EvidencePayload(List.of(), List.of(), List.of(), List.of(), null, null);
    }

    public static Map<String, Object> mergeIntoOutputData(
            Map<String, Object> outputData, EvidencePayload evidence) {
        Map<String, Object> merged =
                outputData != null ? new LinkedHashMap<>(outputData) : new LinkedHashMap<>();
        merged.put(OUTPUT_KEY, evidence.toMap());
        return merged;
    }

    public boolean hasExternalTestResult(String sourceSystem, String externalResultId) {
        return testResults.stream().anyMatch(t -> t.isSameExternalResult(sourceSystem, externalResultId));
    }

    /**
     * This payload plus the external test results of {@code previous} it does not already hold, so
     * evidence resubmitted by a technician does not drop results reported by test systems.
     */
    public EvidencePayload withExternalTestResultsFrom(EvidencePayload previous) {
        if (previous == null) {
            return this;
        }
        List<TestResult> merged = new ArrayList<>(testResults);
        for (TestResult result : previous.testResults()) {
            if (result.isExternal() && !hasExternalTestResult(result.sourceSystem(), result.externalResultId())) {
                merged.add(result);
            }
        }
        if (merged.size() == testResults.size()) {
            return this;
        }
        return new EvidencePayload(
                photos, installedSerials, materialsUsed, merged, customerAcknowledgement, faultyDeviceReturnedToWarehouse);
    }

    /**
     * Appends {@code result} to {@code output_data.evidence.test_results}. Every other output and
     * evidence key and every existing test result entry is kept exactly as stored; evidence given as
     * flat top-level keys is first normalised into {@code output_data.evidence}.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> appendTestResult(Map<String, Object> outputData, TestResult result) {
        Map<String, Object> merged =
                outputData != null ? new LinkedHashMap<>(outputData) : new LinkedHashMap<>();
        Map<String, Object> evidence = merged.get(OUTPUT_KEY) instanceof Map<?, ?> existing
                ? new LinkedHashMap<>((Map<String, Object>) existing)
                : new LinkedHashMap<>(fromMap(merged).toMap());
        List<Object> tests = new ArrayList<>();
        if (firstNonNull(evidence.get("test_results"), evidence.get("testResults")) instanceof List<?> list) {
            tests.addAll(list);
        }
        tests.add(result.toMap());
        evidence.remove("testResults");
        evidence.put("test_results", tests);
        merged.put(OUTPUT_KEY, evidence);
        return merged;
    }

    private static Object firstNonNull(Object a, Object b) {
        return a != null ? a : b;
    }

    private static List<String> stringList(Object raw) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (item != null) {
                String s = String.valueOf(item).trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    public record MaterialUsage(String partNumber, double quantity, String unit) {
        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("part_number", partNumber);
            map.put("quantity", quantity);
            map.put("unit", unit);
            return map;
        }

        public static MaterialUsage fromMap(Map<String, Object> map) {
            String part =
                    stringVal(firstNonNull(map.get("part_number"), map.get("partNumber")));
            double qty = doubleVal(map.get("quantity"), 1.0);
            String unit = stringVal(map.get("unit"));
            if (unit == null || unit.isBlank()) {
                unit = "ea";
            }
            return new MaterialUsage(part, qty, unit);
        }
    }

    /**
     * A test result. Technician-entered results only use {@code name/value/passed}; results from
     * external test systems also carry the external fields, and {@code name/value/passed} mirror
     * {@code evidenceSlot/status} so existing readers can display them.
     */
    public record TestResult(
            String name,
            String value,
            Boolean passed,
            String externalResultId,
            String sourceSystem,
            String testType,
            String evidenceSlot,
            String status,
            Instant measuredAt,
            DocumentReference documentRef) {

        public TestResult(String name, String value, Boolean passed) {
            this(name, value, passed, null, null, null, null, null, null, null);
        }

        /** {@code status} is {@code passed|failed|error}; an {@code error} run has no pass/fail outcome. */
        public static TestResult external(
                String externalResultId,
                String sourceSystem,
                String testType,
                String evidenceSlot,
                String status,
                Instant measuredAt,
                DocumentReference documentRef) {
            Boolean passed = "passed".equals(status) ? Boolean.TRUE : "failed".equals(status) ? Boolean.FALSE : null;
            return new TestResult(
                    evidenceSlot,
                    status,
                    passed,
                    externalResultId,
                    sourceSystem,
                    testType,
                    evidenceSlot,
                    status,
                    measuredAt,
                    documentRef);
        }

        public boolean isExternal() {
            return externalResultId != null && sourceSystem != null;
        }

        public boolean isSameExternalResult(String sourceSystem, String externalResultId) {
            return isExternal()
                    && this.sourceSystem.equals(sourceSystem)
                    && this.externalResultId.equals(externalResultId);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", name);
            map.put("value", value);
            map.put("passed", passed);
            if (isExternal()) {
                map.put("external_result_id", externalResultId);
                map.put("source_system", sourceSystem);
                map.put("test_type", testType);
                map.put("evidence_slot", evidenceSlot);
                map.put("status", status);
                map.put("measured_at", measuredAt != null ? measuredAt.toString() : null);
                map.put("document_ref", documentRef != null ? documentRef.toMap() : null);
            }
            return map;
        }

        @SuppressWarnings("unchecked")
        public static TestResult fromMap(Map<String, Object> map) {
            String name = stringVal(map.get("name"));
            String value = stringVal(map.get("value"));
            Boolean passed = null;
            Object p = map.get("passed");
            if (p instanceof Boolean b) {
                passed = b;
            } else if (p != null) {
                passed = Boolean.parseBoolean(String.valueOf(p));
            }
            DocumentReference documentRef = null;
            if (firstNonNull(map.get("document_ref"), map.get("documentRef")) instanceof Map<?, ?> ref) {
                documentRef = DocumentReference.fromMap((Map<String, Object>) ref);
            }
            return new TestResult(
                    name,
                    value,
                    passed,
                    stringVal(firstNonNull(map.get("external_result_id"), map.get("externalResultId"))),
                    stringVal(firstNonNull(map.get("source_system"), map.get("sourceSystem"))),
                    stringVal(firstNonNull(map.get("test_type"), map.get("testType"))),
                    stringVal(firstNonNull(map.get("evidence_slot"), map.get("evidenceSlot"))),
                    stringVal(map.get("status")),
                    instantVal(firstNonNull(map.get("measured_at"), map.get("measuredAt"))),
                    documentRef);
        }
    }

    /** A report stored through the {@code DocumentStore}, referenced from a test result. */
    public record DocumentReference(
            String documentId, String filename, String contentType, String provider, String url, String sha256) {

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("document_id", documentId);
            map.put("filename", filename);
            map.put("content_type", contentType);
            map.put("provider", provider);
            map.put("url", url);
            map.put("sha256", sha256);
            return map;
        }

        public static DocumentReference fromMap(Map<String, Object> map) {
            return new DocumentReference(
                    stringVal(firstNonNull(map.get("document_id"), map.get("documentId"))),
                    stringVal(map.get("filename")),
                    stringVal(firstNonNull(map.get("content_type"), map.get("contentType"))),
                    stringVal(map.get("provider")),
                    stringVal(map.get("url")),
                    stringVal(map.get("sha256")));
        }
    }

    public record CustomerAcknowledgement(Instant signedAt, String name, String signatureRef) {
        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("signed_at", signedAt != null ? signedAt.toString() : null);
            map.put("name", name);
            map.put("signature_ref", signatureRef);
            return map;
        }

        public static CustomerAcknowledgement fromMap(Map<String, Object> map) {
            Instant signedAt = null;
            Object raw = firstNonNull(map.get("signed_at"), map.get("signedAt"));
            if (raw != null && !String.valueOf(raw).isBlank()) {
                try {
                    signedAt = Instant.parse(String.valueOf(raw));
                } catch (Exception ignored) {
                    signedAt = Instant.now();
                }
            }
            String name = stringVal(map.get("name"));
            String signatureRef =
                    stringVal(firstNonNull(map.get("signature_ref"), map.get("signatureRef")));
            return new CustomerAcknowledgement(signedAt, name, signatureRef);
        }

        public boolean isPresent() {
            return name != null && !name.isBlank();
        }
    }

    private static Boolean booleanVal(Object raw) {
        if (raw instanceof Boolean value) {
            return value;
        }
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        if ("true".equalsIgnoreCase(text) || "yes".equalsIgnoreCase(text)) {
            return true;
        }
        if ("false".equalsIgnoreCase(text) || "no".equalsIgnoreCase(text)) {
            return false;
        }
        return null;
    }

    private static String stringVal(Object raw) {
        return raw == null ? null : String.valueOf(raw).trim();
    }

    private static Instant instantVal(Object raw) {
        if (raw == null || String.valueOf(raw).isBlank()) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(raw).trim());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static double doubleVal(Object raw, double fallback) {
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        if (raw != null) {
            try {
                return Double.parseDouble(String.valueOf(raw));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
