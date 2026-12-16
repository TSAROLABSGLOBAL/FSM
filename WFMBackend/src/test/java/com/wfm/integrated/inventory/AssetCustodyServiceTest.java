package com.wfm.integrated.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.inventory.domain.AssetCustodyEventDocument;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetCustodyEventRepository;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AssetCustodyServiceTest {

    @Mock
    private AssetReservationRepository reservationRepository;

    @Mock
    private AssetCustodyEventRepository custodyEventRepository;

    @Mock
    private TaskInstanceRepository taskRepository;

    private AssetCustodyService service;
    private StubInventoryClient stubClient;

    @BeforeEach
    void setUp() {
        stubClient = new StubInventoryClient();
        InventoryIntegrationProperties props =
                new InventoryIntegrationProperties(
                        "stub",
                        new InventoryIntegrationProperties.Uim(null, null, null, null));
        service =
                new AssetCustodyService(
                        stubClient,
                        props,
                        reservationRepository,
                        custodyEventRepository,
                        taskRepository);
    }

    @Test
    void collect_recordsEventAndSetsInCustody() {
        AssetReservationDocument row = reservation("res-1", "stub-ont-001", "ONT-3200", "SN-STUB-001");
        when(reservationRepository.findById("res-1")).thenReturn(Optional.of(row));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(custodyEventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result =
                service.recordEvent(
                        "t1",
                        "default",
                        "res-1",
                        "collected",
                        "SN-CONFIRMED-1",
                        "WAREHOUSE-CENTRAL",
                        null,
                        "tech-1",
                        false);

        assertThat(row.getStatus()).isEqualTo("in_custody");
        assertThat(row.getCustodyStatus()).isEqualTo("collected");
        assertThat(row.getConfirmedSerialNumber()).isEqualTo("SN-CONFIRMED-1");
        assertThat(result.get("event")).isInstanceOf(java.util.Map.class);
        @SuppressWarnings("unchecked")
        var event = (java.util.Map<String, Object>) result.get("event");
        assertThat(event.get("event_type")).isEqualTo("collected");
        assertThat(event.get("serial_number")).isEqualTo("SN-CONFIRMED-1");
    }

    @Test
    void unavailable_suggestsAlternatesFromStub() {
        AssetReservationDocument row = reservation("res-1", "stub-ont-001", "ONT-3200", "SN-STUB-001");
        when(reservationRepository.findById("res-1")).thenReturn(Optional.of(row));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(custodyEventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Reserve the primary so stub marks it reserved; alternatives still include ont-002
        stubClient.reserve(
                new InventoryReserveRequest(
                        "t1",
                        "wo-1",
                        "default",
                        "stub-ont-001",
                        "PhysicalDevice",
                        "ONT-3200",
                        "SN-STUB-001",
                        "WAREHOUSE-CENTRAL",
                        1));

        var result =
                service.recordEvent(
                        "t1",
                        "default",
                        "res-1",
                        "unavailable",
                        null,
                        null,
                        "not on shelf",
                        "tech-1",
                        false);

        assertThat(row.getStatus()).isEqualTo("unavailable");
        assertThat(result.get("reschedule_suggested")).isEqualTo(false);
        assertThat(result.get("alternatives")).isInstanceOf(List.class);
        @SuppressWarnings("unchecked")
        List<?> alts = (List<?>) result.get("alternatives");
        assertThat(alts).isNotEmpty();
    }

    @Test
    void unavailable_withoutAlternates_flagsRescheduleAndExceptionPhase() {
        AssetReservationDocument row =
                reservation("res-1", "stub-unique", "UNIQUE-PART-XYZ", "SN-X");
        row.setPartNumber("UNIQUE-PART-XYZ");
        when(reservationRepository.findById("res-1")).thenReturn(Optional.of(row));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(custodyEventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("t1");
        task.setTenantId("default");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result =
                service.recordEvent(
                        "t1",
                        "default",
                        "res-1",
                        "unavailable",
                        null,
                        null,
                        null,
                        "tech-1",
                        false);

        assertThat(result.get("reschedule_suggested")).isEqualTo(true);
        assertThat(task.getOperationalPhase()).isEqualTo("exception");
    }

    @Test
    void syncInstalledSerials_marksMatchingReservationInstalled() {
        AssetReservationDocument row = reservation("res-1", "stub-ont-001", "ONT-3200", "SN-STUB-001");
        when(reservationRepository.findByTaskIdOrderByCreatedAtDesc("t1")).thenReturn(List.of(row));
        when(reservationRepository.findById("res-1")).thenReturn(Optional.of(row));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(custodyEventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.syncInstalledSerialsFromEvidence(
                "t1", "default", List.of("SN-STUB-001"), "tech-1");

        assertThat(row.getStatus()).isEqualTo("installed");
        assertThat(row.getCustodyStatus()).isEqualTo("installed");
        ArgumentCaptor<AssetCustodyEventDocument> captor =
                ArgumentCaptor.forClass(AssetCustodyEventDocument.class);
        verify(custodyEventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo("installed");
        assertThat(captor.getValue().getNotes()).isEqualTo("synced_from_evidence");
    }

    @Test
    void noop_rejectsCustody() {
        InventoryIntegrationProperties noop =
                new InventoryIntegrationProperties(
                        "noop", new InventoryIntegrationProperties.Uim(null, null, null, null));
        AssetCustodyService svc =
                new AssetCustodyService(
                        new NoOpInventoryClient(),
                        noop,
                        reservationRepository,
                        custodyEventRepository,
                        taskRepository);
        assertThatThrownBy(
                        () ->
                                svc.recordEvent(
                                        "t1",
                                        "default",
                                        "res-1",
                                        "collected",
                                        null,
                                        null,
                                        null,
                                        null,
                                        false))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void recordFaultyReturn_createsSyntheticReservationAndEvent() {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("t-replace");
        task.setTenantId("default");
        task.setOrderId("wo-1");
        when(taskRepository.findById("t-replace")).thenReturn(Optional.of(task));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(custodyEventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result =
                service.recordFaultyReturn(
                        "t-replace",
                        "default",
                        "SN-FAULTY-99",
                        "ONT-3200",
                        "CUSTOMER-SITE",
                        "RMA",
                        "tech-1");

        ArgumentCaptor<AssetReservationDocument> resCaptor =
                ArgumentCaptor.forClass(AssetReservationDocument.class);
        verify(reservationRepository).save(resCaptor.capture());
        assertThat(resCaptor.getValue().getStatus()).isEqualTo("faulty_returned");
        assertThat(resCaptor.getValue().getCustodyStatus()).isEqualTo("faulty_returned");
        assertThat(resCaptor.getValue().getSerialNumber()).isEqualTo("SN-FAULTY-99");

        ArgumentCaptor<AssetCustodyEventDocument> evtCaptor =
                ArgumentCaptor.forClass(AssetCustodyEventDocument.class);
        verify(custodyEventRepository).save(evtCaptor.capture());
        assertThat(evtCaptor.getValue().getEventType()).isEqualTo("faulty_returned");
        assertThat(result.get("reservation")).isInstanceOf(java.util.Map.class);
    }

    @Test
    void recordFaultyReturn_requiresSerial() {
        assertThatThrownBy(
                        () ->
                                service.recordFaultyReturn(
                                        "t1", "default", "  ", null, null, null, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("serial_number");
    }

    private static AssetReservationDocument reservation(
            String id, String resourceId, String part, String serial) {
        AssetReservationDocument row = new AssetReservationDocument();
        row.setId(id);
        row.setTaskId("t1");
        row.setWorkOrderId("wo-1");
        row.setTenantId("default");
        row.setExternalResourceId(resourceId);
        row.setPartNumber(part);
        row.setSerialNumber(serial);
        row.setCollectionLocation("WAREHOUSE-CENTRAL");
        row.setStatus("reserved");
        row.setCreatedAt(Instant.now());
        row.setUpdatedAt(Instant.now());
        return row;
    }
}
