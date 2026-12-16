package com.wfm.integrated.integration.tmf697;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Place;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Work;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderItem;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkSpecification;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class Tmf697WorkOrderMapperTest {

    private final Tmf697WorkOrderMapper mapper = new Tmf697WorkOrderMapper(new ObjectMapper());

    @Test
    void toCanonicalMap_broadbandInstallation_splitsInstallAndActivateTasks() {
        WorkOrder request =
                new WorkOrder(
                        null,
                        null,
                        "FTTH install",
                        "CRM-ORD-10042",
                        "2",
                        null,
                        null,
                        List.of(
                                new WorkOrderItem(
                                        "1",
                                        "Install item",
                                        "add",
                                        null,
                                        new Work(
                                                "Install ONT",
                                                new WorkSpecification("1", "BroadbandInstallation"),
                                                List.of(
                                                        new Place(
                                                                "InstallationPlace",
                                                                "123 Main St",
                                                                Map.of("latitude", 41.88, "longitude", -87.63))),
                                                List.of(new RelatedParty("C1", "Jane Doe", "Customer"))))),
                        null);

        Map<String, Object> canonical = mapper.toCanonicalMap(request);

        assertThat(canonical.get("category")).isEqualTo("BroadbandInstallation");
        assertThat(canonical.get("externalId")).isEqualTo("CRM-ORD-10042");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) canonical.get("serviceOrderItem");
        assertThat(items).hasSize(2);
        assertThat(items.get(0)).containsEntry("id", "1");
    }

    @Test
    void toCanonicalMap_ontCpeFailure_mapsReplacementServiceItem() {
        WorkOrder request =
                new WorkOrder(
                        null,
                        null,
                        "ONT/CPE failure",
                        "CRM-TT-ONT-1",
                        "1",
                        null,
                        null,
                        List.of(
                                new WorkOrderItem(
                                        "1",
                                        "Replace ONT",
                                        "add",
                                        null,
                                        new Work(
                                                "Replace failed ONT",
                                                new WorkSpecification("1", "OntCpeFailure"),
                                                List.of(
                                                        new Place(
                                                                "AffectedSite",
                                                                "123 Main St",
                                                                Map.of("latitude", 41.88, "longitude", -87.63))),
                                                List.of(new RelatedParty("C1", "Jane Doe", "Customer"))))),
                        null);

        Map<String, Object> canonical = mapper.toCanonicalMap(request);

        assertThat(canonical.get("category")).isEqualTo("OntCpeFailure");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) canonical.get("serviceOrderItem");
        assertThat(items).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> service = (Map<String, Object>) items.get(0).get("service");
        assertThat(service).containsEntry("category", "OntCpeFailure");
        assertThat(service).containsEntry("serviceType", "Fault");
        assertThat(service).containsEntry("serviceSubtype", "replacement");
    }

    @Test
    void toTmfState_mapsInternalStatuses() {
        assertThat(Tmf697StateMapper.toTmfState("in_progress")).isEqualTo("inProgress");
        assertThat(Tmf697StateMapper.toTmfState("completed")).isEqualTo("completed");
        assertThat(Tmf697StateMapper.toTmfState("planning_pending")).isEqualTo("acknowledged");
        assertThat(Tmf697StateMapper.toTmfState("manual_audit_pending")).isEqualTo("inProgress");
    }
}
