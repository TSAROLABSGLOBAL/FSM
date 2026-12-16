package com.wfm.integrated.territory;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class TerritoryResolutionIntegrationTest extends PostgresIntegrationTest {

    private static final double CHICAGO_LAT = 41.878876;
    private static final double CHICAGO_LNG = -87.635915;

    @Autowired
    private TerritoryResolutionService territoryResolutionService;

    @Autowired
    private TerritoryEnrichmentService territoryEnrichmentService;

    @Autowired
    private OrderRepository orderRepository;

    @Test
    void resolve_chicagoCoordinates_matchesSeededTerritory() {
        var resolved = territoryResolutionService.resolve("default", CHICAGO_LAT, CHICAGO_LNG);

        assertThat(resolved).isPresent();
        assertThat(resolved.get().countryCode()).isEqualTo("US");
        assertThat(resolved.get().stateCode()).isEqualTo("IL");
        assertThat(resolved.get().cityName()).isEqualTo("Chicago");
        assertThat(resolved.get().regionCode()).isEqualTo("US-IL");
    }

    @Test
    void enrichOrder_persistsTerritoryOnPayload() {
        OrderDocument order = new OrderDocument();
        order.setTenantId("default");
        order.setExternalId("EXT-CHI");
        order.setSource("API");
        order.setStatus("pending");
        Map<String, Object> payload = new HashMap<>();
        payload.put("location", Map.of("lat", CHICAGO_LAT, "lng", CHICAGO_LNG));
        order.setPayload(payload);

        var enriched = territoryEnrichmentService.enrichOrder(order);
        OrderDocument saved = orderRepository.save(order);

        assertThat(enriched).isPresent();
        assertThat(saved.getPayload()).containsKey("territory");
        @SuppressWarnings("unchecked")
        Map<String, Object> territory = (Map<String, Object>) saved.getPayload().get("territory");
        assertThat(territory).containsEntry("stateCode", "IL").containsEntry("regionCode", "US-IL");
    }
}
