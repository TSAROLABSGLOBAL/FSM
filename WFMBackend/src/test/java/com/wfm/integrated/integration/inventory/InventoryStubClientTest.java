package com.wfm.integrated.integration.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.integration.inventory.config.InventoryProperties;
import com.wfm.integrated.integration.inventory.dto.BulkReservationRequest;
import com.wfm.integrated.integration.inventory.dto.ReservationDto;
import com.wfm.integrated.integration.inventory.dto.ReserveResourceRequest;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceRef;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchQuery;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchResult;
import com.wfm.integrated.integration.inventory.dto.UnreserveResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class InventoryStubClientTest {

    private MockWebServer server;
    private InventoryStubClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        InventoryProperties props = new InventoryProperties(server.url("/").toString());
        client = new InventoryStubClient(props, RestClient.builder());
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void searchPhysicalDevices_sendsQueryParamsAndReadsTotalCount() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("[{\"id\":\"4-1\",\"@type\":\"PhysicalDevice\"}]")
                        .addHeader("Content-Type", "application/json")
                        .addHeader("X-TOTAL-COUNT", "42"));

        ResourceSearchResult result =
                client.searchPhysicalDevices(
                        ResourceSearchQuery.builder()
                                .partNumber("ONT-100")
                                .resourceStatus("Available")
                                .stockLocation("WAREHOUSE-CENTRAL")
                                .limit(50)
                                .offset(0)
                                .build());

        assertThat(result.totalCount()).isEqualTo(42);
        assertThat(result.resources()).hasSize(1);
        assertThat(result.resources().get(0).type()).isEqualTo("PhysicalDevice");

        RecordedRequest req = server.takeRequest();
        assertThat(req.getMethod()).isEqualTo("GET");
        String decoded = URLDecoder.decode(req.getPath(), StandardCharsets.UTF_8);
        assertThat(decoded).startsWith("/physicalDevice?");
        assertThat(decoded).contains("partNumber=ONT-100");
        assertThat(decoded).contains("resourceStatus=Available");
        assertThat(decoded).contains("resourceCharacteristic.stockLocation=WAREHOUSE-CENTRAL");
        assertThat(decoded).contains("limit=50");
    }

    @Test
    void searchResources_sendsAtTypeParam() throws InterruptedException {
        server.enqueue(
                new MockResponse().setBody("[]").addHeader("Content-Type", "application/json"));

        client.searchResources(ResourceSearchQuery.builder().type("PhysicalDevice").build());

        String decoded =
                URLDecoder.decode(server.takeRequest().getPath(), StandardCharsets.UTF_8);
        assertThat(decoded).contains("@type=PhysicalDevice");
    }

    @Test
    void getPhysicalDevice_callsByIdPath() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"id\":\"4-1650004\",\"resourceStatus\":\"Available\"}")
                        .addHeader("Content-Type", "application/json"));

        ResourceDto dto = client.getPhysicalDevice("4-1650004");

        assertThat(dto.id()).isEqualTo("4-1650004");
        assertThat(dto.resourceStatus()).isEqualTo("Available");
        assertThat(server.takeRequest().getPath()).isEqualTo("/physicalDevice/4-1650004");
    }

    @Test
    void getResource_appendsExpandAndDepth() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"id\":\"4-1\"}")
                        .addHeader("Content-Type", "application/json"));

        client.getResource("4-1", "resourceCharacteristic", 2);

        String path = server.takeRequest().getPath();
        assertThat(path).startsWith("/resource/4-1?");
        assertThat(path).contains("expand=resourceCharacteristic");
        assertThat(path).contains("depth=2");
    }

    @Test
    void getPlace_fetchesGeographicSite() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody(
                                "{\"id\":\"GS-1\",\"@type\":\"GeographicSite\","
                                        + "\"latitude\":59.91,\"longitude\":10.75,"
                                        + "\"countryCode\":\"NO\",\"postalCode\":\"0150\"}")
                        .addHeader("Content-Type", "application/json"));

        var place = client.getPlace("GS-1");

        assertThat(place.id()).isEqualTo("GS-1");
        assertThat(place.latitude()).isEqualTo(59.91);
        assertThat(place.longitude()).isEqualTo(10.75);
        assertThat(place.countryCode()).isEqualTo("NO");
        assertThat(place.postalCode()).isEqualTo("0150");
        assertThat(server.takeRequest().getPath()).isEqualTo("/place/GS-1");
    }

    @Test
    void patchPhysicalDevice_sendsPatchBody() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"id\":\"4-1\",\"resourceStatus\":\"Reserved\"}")
                        .addHeader("Content-Type", "application/json"));

        ResourceDto dto =
                client.patchPhysicalDevice("4-1", Map.of("resourceStatus", "Reserved"));

        assertThat(dto.resourceStatus()).isEqualTo("Reserved");
        RecordedRequest req = server.takeRequest();
        assertThat(req.getMethod()).isEqualTo("PATCH");
        assertThat(req.getPath()).isEqualTo("/physicalDevice/4-1");
        assertThat(req.getBody().readUtf8()).contains("\"resourceStatus\":\"Reserved\"");
    }

    @Test
    void reserveBulk_postsReservation() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setResponseCode(201)
                        .setBody("{\"reservationNumber\":\"R-1\",\"state\":\"RESERVED\"}")
                        .addHeader("Content-Type", "application/json"));

        ReservationDto dto =
                client.reserveBulk(
                        new BulkReservationRequest(
                                "R-1",
                                "Shortterm",
                                null,
                                null,
                                "Order",
                                "ORD-9",
                                "install",
                                List.of(
                                        new BulkReservationRequest.ReservedResource(
                                                "4-1", "PhysicalDevice"))));

        assertThat(dto.reservationNumber()).isEqualTo("R-1");
        assertThat(dto.state()).isEqualTo("RESERVED");
        RecordedRequest req = server.takeRequest();
        assertThat(req.getMethod()).isEqualTo("POST");
        assertThat(req.getPath()).isEqualTo("/resourceReservation");
        assertThat(req.getBody().readUtf8()).contains("\"@type\":\"PhysicalDevice\"");
    }

    @Test
    void reserveResource_usesPathReservationNumber() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setResponseCode(201)
                        .setBody("{\"reservationNumber\":\"R-2\"}")
                        .addHeader("Content-Type", "application/json"));

        client.reserveResource(
                "R-2",
                new ReserveResourceRequest(
                        "R-2", "4-9", "PhysicalDevice", null, null, null, null, null, null));

        assertThat(server.takeRequest().getPath())
                .isEqualTo("/resourceReservation/R-2/reserveResource");
    }

    @Test
    void unreserveResources_returnsReleasedIds() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"released\":[\"4-1\",\"4-2\"],\"count\":2}")
                        .addHeader("Content-Type", "application/json"));

        UnreserveResponse response =
                client.unreserveResources(List.of(new ResourceRef("4-1"), new ResourceRef("4-2")));

        assertThat(response.count()).isEqualTo(2);
        assertThat(response.released()).containsExactly("4-1", "4-2");
        assertThat(server.takeRequest().getPath())
                .isEqualTo("/resourceReservation/unreserveResources");
    }

    @Test
    void getReservationByResource_callsResourceIdPath() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"reservationNumber\":\"R-1\"}")
                        .addHeader("Content-Type", "application/json"));

        client.getReservationByResource("4-1");

        assertThat(server.takeRequest().getPath())
                .isEqualTo("/resourceReservation/resource/id/4-1");
    }

    @Test
    void deleteReservation_sendsDelete() throws InterruptedException {
        server.enqueue(new MockResponse().setResponseCode(204));

        client.deleteReservation("R-1");

        RecordedRequest req = server.takeRequest();
        assertThat(req.getMethod()).isEqualTo("DELETE");
        assertThat(req.getPath()).isEqualTo("/resourceReservation/R-1");
    }

    @Test
    void errorResponse_isTranslatedToDownstreamServiceException() {
        server.enqueue(
                new MockResponse()
                        .setResponseCode(409)
                        .setBody("{\"detail\":\"Resource 4-1 is not Available\"}")
                        .addHeader("Content-Type", "application/json"));

        assertThatThrownBy(
                        () ->
                                client.reserveResource(
                                        "R-1",
                                        new ReserveResourceRequest(
                                                "R-1", "4-1", null, null, null, null, null, null,
                                                null)))
                .isInstanceOf(DownstreamServiceException.class)
                .satisfies(
                        ex ->
                                assertThat(((DownstreamServiceException) ex).getStatusCode())
                                        .isEqualTo(409));
    }

    @Test
    void searchResources_sendsInstalledFaultyDeviceFilters() throws InterruptedException {
        server.enqueue(
                new MockResponse().setBody("[]").addHeader("Content-Type", "application/json"));

        client.searchResources(
                ResourceSearchQuery.builder()
                        .resourceStatus("Installed")
                        .lifecycleSubState("ASSIGNED")
                        .partNumber("ONT-100")
                        .serialNumber("SN1")
                        .macId("00:11:22:33:44:55")
                        .assetTag("AST-1")
                        .modelNumber("DJE-2425G")
                        .limit(200)
                        .offset(0)
                        .build());

        String decoded = URLDecoder.decode(server.takeRequest().getPath(), StandardCharsets.UTF_8);
        assertThat(decoded).startsWith("/resource?");
        assertThat(decoded).contains("resourceStatus=Installed");
        assertThat(decoded).contains("lifecycleSubState=ASSIGNED");
        assertThat(decoded).contains("partNumber=ONT-100");
        assertThat(decoded).contains("serialNumber=SN1");
        assertThat(decoded).contains("macId=00:11:22:33:44:55");
        assertThat(decoded).contains("assetTag=AST-1");
        assertThat(decoded).contains("modelNumber=DJE-2425G");
        assertThat(decoded).contains("limit=200");
        assertThat(decoded).contains("offset=0");
    }

    @Test
    void clearFault_postsToResourceClearFault() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"id\":\"4-1\",\"lifecycleSubState\":\"ASSIGNED\"}")
                        .addHeader("Content-Type", "application/json"));

        ResourceDto dto = client.clearFault("4-1", Map.of("clearedBy", "tech@example.com"));

        assertThat(dto.id()).isEqualTo("4-1");
        assertThat(dto.lifecycleSubState()).isEqualTo("ASSIGNED");
        RecordedRequest req = server.takeRequest();
        assertThat(req.getMethod()).isEqualTo("POST");
        assertThat(req.getPath()).isEqualTo("/resource/4-1/clearFault");
        assertThat(req.getBody().readUtf8()).contains("tech@example.com");
    }
}
