package com.wfm.integrated.process.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EvidenceValidationServiceTest {

    @Test
    void skipsWhenValidationDisabled() {
        EvidenceValidationService service =
                new EvidenceValidationService(
                        new EvidenceProperties(false, List.of(), false, true, false, false, true));
        service.validateForCompletion("install", EvidencePayload.empty());
    }

    @Test
    void requiresSerialsAndCustomerAckWhenEnabled() {
        EvidenceValidationService service =
                new EvidenceValidationService(
                        new EvidenceProperties(true, List.of(), false, true, false, false, true));

        assertThatThrownBy(() -> service.validateForCompletion("install", EvidencePayload.empty()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("installed_serials")
                .hasMessageContaining("customer_acknowledgement");
    }

    @Test
    void passesWithRequiredFields() {
        EvidenceValidationService service =
                new EvidenceValidationService(
                        new EvidenceProperties(true, List.of(), false, true, false, false, true));
        EvidencePayload payload =
                new EvidencePayload(
                        List.of(),
                        List.of("SN-1"),
                        List.of(),
                        List.of(),
                        new EvidencePayload.CustomerAcknowledgement(null, "Jane Doe", null),
                        null);
        service.validateForCompletion("install", payload);
    }

    @Test
    void activityTypeFilterSkipsUnlistedTypes() {
        EvidenceValidationService service =
                new EvidenceValidationService(
                        new EvidenceProperties(
                                true, List.of("NEW_DEPLOYMENT"), false, true, false, false, true));
        service.validateForCompletion("maintenance", EvidencePayload.empty());
    }
}

class EvidencePayloadTest {

    @Test
    void roundTripsThroughOutputData() {
        EvidencePayload original =
                new EvidencePayload(
                        List.of("photo-1"),
                        List.of("SN-9"),
                        List.of(new EvidencePayload.MaterialUsage("ONT", 1, "ea")),
                        List.of(new EvidencePayload.TestResult("power", "-18", true)),
                        new EvidencePayload.CustomerAcknowledgement(null, "Alex", "sig-1"),
                        false);
        Map<String, Object> output = EvidencePayload.mergeIntoOutputData(Map.of("note", "ok"), original);
        EvidencePayload parsed = EvidencePayload.fromOutputData(output);
        assertThat(parsed.photos()).containsExactly("photo-1");
        assertThat(parsed.installedSerials()).containsExactly("SN-9");
        assertThat(parsed.materialsUsed()).hasSize(1);
        assertThat(parsed.testResults().get(0).passed()).isTrue();
        assertThat(parsed.customerAcknowledgement().name()).isEqualTo("Alex");
        assertThat(parsed.faultyDeviceReturnedToWarehouse()).isFalse();
        assertThat(output).containsKey("note");
    }
}
