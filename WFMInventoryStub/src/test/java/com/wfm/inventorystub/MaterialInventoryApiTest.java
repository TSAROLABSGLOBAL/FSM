package com.wfm.inventorystub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.inventorystub.material.MaterialCatalog;
import com.wfm.inventorystub.material.MaterialInventorySeeder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Material Inventory API. Each test starts from the catalog seed. Device inventory is not modified.
 */
class MaterialInventoryApiTest extends AbstractInventoryStubTest {

    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    private MaterialInventorySeeder seeder;

    @Autowired
    private JdbcTemplate jdbc;

    @Value("${material-inventory.api.base-path}")
    private String stockBase;

    @BeforeEach
    void resetCatalog() {
        seeder.restoreSeed();
    }

    @Test
    @DisplayName("startup seed stores every catalog material and drops the roof-leak tables")
    void seedsCatalog() {
        assertThat(count("SELECT COUNT(*) FROM mi_material")).isEqualTo(MaterialCatalog.materials().size());
        assertThat(count("SELECT COUNT(*) FROM mi_material WHERE material_id = 'RM-001' AND quantity = 72"))
                .isEqualTo(1);
        assertThat(text("SELECT specifications FROM mi_material WHERE material_id = 'RM-001'"))
                .isEqualTo("SS 304, 65 mm length, hex head");
        assertThat(text("SELECT pack_size FROM mi_material WHERE material_id = 'RM-008'"))
                .isEqualTo("20 kg/bag");
        for (String retired : new String[] {
                "INV_LOCATION", "INV_BALANCE", "INV_RESERVATION", "INV_MATERIAL_ISSUE",
                "INV_CONSUMPTION", "INV_RETURN", "INV_IDEMPOTENCY", "INV_MATERIAL"}) {
            assertThat(count(
                    "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE UPPER(TABLE_NAME) = ?", retired))
                    .isZero();
        }
        assertThat(count("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE UPPER(TABLE_NAME) = ?",
                "UIM_RESOURCE")).isEqualTo(1);
    }

    @Test
    @DisplayName("search returns available matches for material id and name")
    void searchesAvailableMaterials() throws Exception {
        mvc.perform(get(stockBase + "/materials")
                        .param("materialId", "RM-001")
                        .param("materialName", "screw"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].materialId").value("RM-001"))
                .andExpect(jsonPath("$[0].materialName").value("Roofing Screw with EPDM Washer"))
                .andExpect(jsonPath("$[0].packSize").value("100 pcs/box"))
                .andExpect(jsonPath("$[0].quantity").value(72))
                .andExpect(jsonPath("$[0].manufacturer").value("Hilti"))
                .andExpect(jsonPath("$[0].specifications").value("SS 304, 65 mm length, hex head"))
                .andExpect(jsonPath("$[0].stockLocation").value("PLACE-WH-CENTRAL"));

        mvc.perform(get(stockBase + "/materials").param("materialName", "Roofing Screw"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        mvc.perform(get(stockBase + "/materials")
                        .param("materialId", "RM-001")
                        .param("materialName", "sealant"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("city search resolves uim_place.city to the material stock location")
    void searchesByCity() throws Exception {
        assertThat(count("SELECT COUNT(*) FROM mi_material WHERE stock_location IS NULL")).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM mi_material m
                WHERE NOT EXISTS (SELECT 1 FROM uim_place p WHERE p.id = m.stock_location)
                """)).isZero();

        mvc.perform(get(stockBase + "/materials")
                        .param("materialName", "Roofing Screw")
                        .param("city", "chicago"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].materialId").value("RM-001"))
                .andExpect(jsonPath("$[0].stockLocation").value("PLACE-WH-CENTRAL"))
                .andExpect(jsonPath("$[1].materialId").value("RM-011"))
                .andExpect(jsonPath("$[1].stockLocation").value("PLACE-RS-EAST"));

        mvc.perform(get(stockBase + "/materials").param("city", "New York"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].stockLocation").value(everyItem(is("PLACE-WH-NYC"))));

        mvc.perform(get(stockBase + "/materials").param("city", "Nowhere"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("search hides a material once its available quantity is zero")
    void hidesZeroQuantity() throws Exception {
        reserve("RSV-ALL", "RM-013", 19);

        mvc.perform(get(stockBase + "/materials").param("materialId", "RM-013"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-013'")).isZero();
    }

    @Test
    @DisplayName("reserve uses the caller id, reduces quantity, and rejects stock past available")
    void reservesWithinAvailableQuantity() throws Exception {
        MvcResult created = mvc.perform(post(stockBase + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reservationId":"RSV-1001","materials":[
                                  {"materialId":"RM-001","quantity":10},
                                  {"materialId":"rm-002","quantity":4}
                                ]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reservationId").value("RSV-1001"))
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.materials.length()").value(2))
                .andExpect(jsonPath("$.materials[0].materialId").value("RM-001"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(10))
                .andExpect(jsonPath("$.materials[0].consumedQuantity").value(0))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(62))
                .andExpect(jsonPath("$.materials[1].materialId").value("RM-002"))
                .andExpect(jsonPath("$.materials[1].availableQuantity").value(52))
                .andReturn();
        assertThat(created).isNotNull();

        mvc.perform(post(stockBase + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reservationId":"RSV-1001","materials":[
                                  {"materialId":"RM-003","quantity":1}
                                ]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_ALREADY_EXISTS"));
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-003'")).isEqualTo(61);

        mvc.perform(post(stockBase + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reservationId":"RSV-TOO-MUCH","materials":[
                                  {"materialId":"RM-001","quantity":1},
                                  {"materialId":"RM-002","quantity":1000}
                                ]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_QUANTITY"))
                .andExpect(jsonPath("$.materialId").value("RM-002"))
                .andExpect(jsonPath("$.available").value(52));
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-001'")).isEqualTo(62);
        assertThat(count("SELECT COUNT(*) FROM mi_reservation WHERE reservation_id = 'RSV-TOO-MUCH'")).isZero();
    }

    @Test
    @DisplayName("reserve generates an id when the caller does not send one")
    void generatesReservationId() throws Exception {
        MvcResult result = reserve(null, "RM-006", 2);
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("reservationId").asText()).startsWith("RSV-");
        assertThat(body.get("status").asText()).isEqualTo("RESERVED");
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-006'")).isEqualTo(15);
    }

    @Test
    @DisplayName("unknown material and a duplicate line are rejected")
    void rejectsUnknownAndDuplicateMaterials() throws Exception {
        mvc.perform(post(stockBase + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reservationId":"RSV-MISSING","materials":[
                                  {"materialId":"RM-999","quantity":1}
                                ]}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MATERIAL_NOT_FOUND"));

        mvc.perform(post(stockBase + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reservationId":"RSV-DUP","materials":[
                                  {"materialId":"RM-001","quantity":1},
                                  {"materialId":"RM-001","quantity":1}
                                ]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DUPLICATE_MATERIAL"));
    }

    @Test
    @DisplayName("unreserve restores quantity, confirm consumes, and release returns to reserved")
    void unreserveConfirmAndRelease() throws Exception {
        reserve("RSV-FLOW", "RM-001", 10);

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/unreserve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":3}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(7))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(65));

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":4}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_CONSUMED"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(3))
                .andExpect(jsonPath("$.materials[0].consumedQuantity").value(4))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(65));

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/unreserve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":4}]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUANTITY_EXCEEDS_RESERVED"));
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-001'")).isEqualTo(65);

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":4}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(7))
                .andExpect(jsonPath("$.materials[0].consumedQuantity").value(0))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(65));

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":7}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONSUMED"))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(65));

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":8}]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUANTITY_EXCEEDS_CONSUMED"));

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":7}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(7))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(65));

        mvc.perform(post(stockBase + "/reservations/RSV-FLOW/unreserve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":7}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNRESERVED"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(0))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(72));
    }

    @Test
    @DisplayName("updateReservation reserves more, adds lines, and unreserves partially or fully")
    void updateReservationAdjustsReservedQuantities() throws Exception {
        reserve("TASK-UPD", "RM-001", 10);

        mvc.perform(patch(stockBase + "/reservations/TASK-UPD")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[
                                  {"materialId":"RM-001","quantity":15},
                                  {"materialId":"RM-002","quantity":4}
                                ]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.materials.length()").value(2))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(15))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(57))
                .andExpect(jsonPath("$.materials[1].materialId").value("RM-002"))
                .andExpect(jsonPath("$.materials[1].reservedQuantity").value(4))
                .andExpect(jsonPath("$.materials[1].availableQuantity").value(52));

        mvc.perform(patch(stockBase + "/reservations/TASK-UPD")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":6}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(6))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(66))
                .andExpect(jsonPath("$.materials[1].reservedQuantity").value(4));

        mvc.perform(patch(stockBase + "/reservations/TASK-UPD")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-002","quantity":1000}]}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_QUANTITY"));
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-002'")).isEqualTo(52);

        mvc.perform(patch(stockBase + "/reservations/TASK-UPD")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[
                                  {"materialId":"RM-001","quantity":0},
                                  {"materialId":"RM-002","quantity":0}
                                ]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNRESERVED"))
                .andExpect(jsonPath("$.materials.length()").value(0));
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-001'")).isEqualTo(72);
        assertThat(count("SELECT quantity FROM mi_material WHERE material_id = 'RM-002'")).isEqualTo(56);

        mvc.perform(get(stockBase + "/reservations/TASK-UPD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value("TASK-UPD"))
                .andExpect(jsonPath("$.materials.length()").value(0));
    }

    @Test
    @DisplayName("updateReservation keeps consumed quantity and the line when unreserving to zero")
    void updateReservationKeepsConsumed() throws Exception {
        reserve("TASK-CONS", "RM-001", 10);
        mvc.perform(post(stockBase + "/reservations/TASK-CONS/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":4}]}
                                """))
                .andExpect(status().isOk());

        mvc.perform(patch(stockBase + "/reservations/TASK-CONS")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":0}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONSUMED"))
                .andExpect(jsonPath("$.materials[0].reservedQuantity").value(0))
                .andExpect(jsonPath("$.materials[0].consumedQuantity").value(4))
                .andExpect(jsonPath("$.materials[0].availableQuantity").value(68));
    }

    @Test
    @DisplayName("get and update of a missing reservation are not found")
    void missingReservationOnGetAndUpdate() throws Exception {
        mvc.perform(get(stockBase + "/reservations/RSV-NONE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
        mvc.perform(patch(stockBase + "/reservations/RSV-NONE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":1}]}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("changes to a missing reservation are not found")
    void missingReservation() throws Exception {
        mvc.perform(post(stockBase + "/reservations/RSV-NONE/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"materials":[{"materialId":"RM-001","quantity":1}]}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }

    private MvcResult reserve(String reservationId, String materialId, int quantity) throws Exception {
        String idField = reservationId == null ? "" : "\"reservationId\":\"" + reservationId + "\",";
        return mvc.perform(post(stockBase + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{" + idField + "\"materials\":[{\"materialId\":\"" + materialId
                                + "\",\"quantity\":" + quantity + "}]}"))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private int count(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }

    private String text(String sql) {
        return jdbc.queryForObject(sql, String.class);
    }
}
