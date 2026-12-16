package com.wfm.integrated.territory;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.order.domain.OrderDocument;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TerritoryLocationExtractorTest {

    @Test
    void fromOrder_readsNestedLocation() {
        OrderDocument order = new OrderDocument();
        order.setPayload(Map.of("location", Map.of("lat", 41.88, "lng", -87.63)));

        Optional<TerritoryLocationExtractor.GeoPoint> point = TerritoryLocationExtractor.fromOrder(order);

        assertThat(point).isPresent();
        assertThat(point.get().lat()).isEqualTo(41.88);
        assertThat(point.get().lng()).isEqualTo(-87.63);
    }

    @Test
    void fromOrder_readsRootLatLng() {
        OrderDocument order = new OrderDocument();
        order.setPayload(Map.of("latitude", 41.88, "longitude", -87.63));

        assertThat(TerritoryLocationExtractor.fromOrder(order)).isPresent();
    }

    @Test
    void resolvedTerritory_regionCode_countryOnlyWhenNoState() {
        ResolvedTerritory territory = new ResolvedTerritory("US", null, null, null, null);
        assertThat(territory.regionCode()).isEqualTo("US");
    }
}
