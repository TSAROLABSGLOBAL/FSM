package com.wfm.integrated.process.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.process.evidence.EvidencePayload.DocumentReference;
import com.wfm.integrated.process.evidence.EvidencePayload.TestResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EvidencePayloadExternalTestResultTest {

    private static final Instant MEASURED_AT = Instant.parse("2026-12-17T14:32:05Z");
    private static final DocumentReference REPORT =
            new DocumentReference("doc-1", "otdr.pdf", "application/pdf", "local", "/api/v1/tasks/storage/doc-1/otdr.pdf", "abc");

    private static TestResult otdr(String externalResultId, DocumentReference documentRef) {
        return TestResult.external(externalResultId, "EXFO-TestCloud", "OTDR", "otdr", "passed", MEASURED_AT, documentRef);
    }

    private static Map<String, Object> technicianOutput() {
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("photos", new ArrayList<>(List.of("photo-1", "photo-2")));
        evidence.put("installed_serials", new ArrayList<>(List.of("SN-1")));
        evidence.put("test_results", new ArrayList<>(List.of(
                new LinkedHashMap<>(Map.of("name", "rx_power", "value", "-18.2", "passed", true, "note", "kept")))));
        evidence.put("vision_tags", List.of("ont_mounted"));
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("evidence", evidence);
        output.put("manual_audit", Map.of("decision", "approved"));
        return output;
    }

    @Test
    void external_mapsStatusToLegacyFieldsAndSerialisesExternalDetails() {
        Map<String, Object> map = otdr("OTDR-1", REPORT).toMap();

        assertThat(map)
                .containsEntry("name", "otdr")
                .containsEntry("value", "passed")
                .containsEntry("passed", true)
                .containsEntry("external_result_id", "OTDR-1")
                .containsEntry("source_system", "EXFO-TestCloud")
                .containsEntry("test_type", "OTDR")
                .containsEntry("evidence_slot", "otdr")
                .containsEntry("status", "passed")
                .containsEntry("measured_at", "2026-12-17T14:32:05Z");
        assertThat(map.get("document_ref")).isEqualTo(REPORT.toMap());
        assertThat(TestResult.external("E", "S", "OTDR", "otdr", "failed", MEASURED_AT, null).passed()).isFalse();
        assertThat(TestResult.external("E", "S", "OTDR", "otdr", "error", MEASURED_AT, null).passed()).isNull();
    }

    @Test
    void technicianResult_keepsLegacyShape() {
        assertThat(new TestResult("power", "-18", true).toMap()).containsOnlyKeys("name", "value", "passed");
    }

    @Test
    void externalResult_roundTripsThroughOutputData() {
        Map<String, Object> output = EvidencePayload.appendTestResult(Map.of(), otdr("OTDR-1", REPORT));

        TestResult parsed = EvidencePayload.fromOutputData(output).testResults().getFirst();

        assertThat(parsed).isEqualTo(otdr("OTDR-1", REPORT));
        assertThat(EvidencePayload.fromOutputData(output).hasExternalTestResult("EXFO-TestCloud", "OTDR-1")).isTrue();
        assertThat(EvidencePayload.fromOutputData(output).hasExternalTestResult("Other", "OTDR-1")).isFalse();
    }

    @Test
    void fromMap_acceptsCamelCaseExternalFields() {
        TestResult parsed = TestResult.fromMap(Map.of(
                "externalResultId", "R-1",
                "sourceSystem", "Viavi",
                "testType", "OLTS",
                "evidenceSlot", "olts",
                "status", "failed",
                "measuredAt", "not-a-date",
                "documentRef", Map.of("documentId", "doc-9")));

        assertThat(parsed.isSameExternalResult("Viavi", "R-1")).isTrue();
        assertThat(parsed.measuredAt()).isNull();
        assertThat(parsed.documentRef().documentId()).isEqualTo("doc-9");
    }

    @Test
    void appendTestResult_preservesTechnicianEvidenceAndUnknownKeys() {
        Map<String, Object> before = technicianOutput();

        Map<String, Object> after = EvidencePayload.appendTestResult(before, otdr("OTDR-1", REPORT));

        @SuppressWarnings("unchecked")
        Map<String, Object> evidence = (Map<String, Object>) after.get("evidence");
        assertThat(evidence.get("photos")).isEqualTo(List.of("photo-1", "photo-2"));
        assertThat(evidence.get("installed_serials")).isEqualTo(List.of("SN-1"));
        assertThat(evidence.get("vision_tags")).isEqualTo(List.of("ont_mounted"));
        assertThat(after).containsEntry("manual_audit", Map.of("decision", "approved"));
        assertThat((List<?>) evidence.get("test_results")).hasSize(2).first().isEqualTo(
                Map.of("name", "rx_power", "value", "-18.2", "passed", true, "note", "kept"));
        assertThat(technicianOutput()).isEqualTo(before);
    }

    @Test
    void appendTestResult_multipleResultsAccumulate() {
        Map<String, Object> output = EvidencePayload.appendTestResult(technicianOutput(), otdr("OTDR-1", REPORT));
        output = EvidencePayload.appendTestResult(output, otdr("OTDR-2", null));

        EvidencePayload evidence = EvidencePayload.fromOutputData(output);
        assertThat(evidence.testResults()).extracting(TestResult::externalResultId).containsExactly(null, "OTDR-1", "OTDR-2");
        assertThat(evidence.photos()).containsExactly("photo-1", "photo-2");
    }

    @Test
    void appendTestResult_normalisesFlatEvidenceAndCamelCaseKey() {
        Map<String, Object> flat = new LinkedHashMap<>();
        flat.put("photos", List.of("flat-photo"));
        flat.put("testResults", List.of(Map.of("name", "a", "value", "1", "passed", true)));

        EvidencePayload evidence =
                EvidencePayload.fromOutputData(EvidencePayload.appendTestResult(flat, otdr("OTDR-1", null)));

        assertThat(evidence.photos()).containsExactly("flat-photo");
        assertThat(evidence.testResults()).extracting(TestResult::name).containsExactly("a", "otdr");
    }

    @Test
    void withExternalTestResultsFrom_keepsStoredExternalResultsMissingFromResubmission() {
        EvidencePayload stored = EvidencePayload.fromOutputData(
                EvidencePayload.appendTestResult(technicianOutput(), otdr("OTDR-1", REPORT)));
        EvidencePayload submitted = new EvidencePayload(
                List.of("photo-3"), List.of(), List.of(), List.of(new TestResult("rx_power", "-17", true)), null, null);

        EvidencePayload merged = submitted.withExternalTestResultsFrom(stored);

        assertThat(merged.photos()).containsExactly("photo-3");
        assertThat(merged.testResults()).extracting(TestResult::name).containsExactly("rx_power", "otdr");
        assertThat(merged.withExternalTestResultsFrom(stored)).isSameAs(merged);
        assertThat(submitted.withExternalTestResultsFrom(null)).isSameAs(submitted);
    }
}
