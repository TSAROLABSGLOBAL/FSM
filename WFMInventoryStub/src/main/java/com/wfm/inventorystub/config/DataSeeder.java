package com.wfm.inventorystub.config;

import com.wfm.inventorystub.domain.FaultEventSource;
import com.wfm.inventorystub.domain.FaultEventType;
import com.wfm.inventorystub.domain.FaultStatus;
import com.wfm.inventorystub.domain.LifecycleState;
import com.wfm.inventorystub.domain.PlaceEntity;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.domain.ResourceFaultEventEntity;
import com.wfm.inventorystub.domain.ResourceReservationEntity;
import com.wfm.inventorystub.repository.PlaceRepository;
import com.wfm.inventorystub.repository.ResourceFaultEventRepository;
import com.wfm.inventorystub.repository.ResourceRepository;
import com.wfm.inventorystub.repository.ResourceReservationRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Seeds a representative set of UIM inventory across multiple stock locations so the
 * search → reserve → confirm → release flow can be exercised out of the box.
 * Disable with {@code uim.seed.enabled=false}.
 */
@Configuration
@ConditionalOnProperty(name = "uim.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    /** Devices seeded per CPE / fiber network resource type. */
    private static final int DEVICES_PER_TYPE = 12;

    // ---- Faulty-device replacement demo ids (referenced by the README and the Postman collection) ----
    /** Healthy in-service ONT — starting point for the installed-device search. */
    public static final String DEMO_INSTALLED_ONT = "4-1650910";
    /** In-service ONT with an open CRITICAL fault — ready to replace. */
    public static final String DEMO_FAULTY_ONT = "4-1650911";
    /** In-service router with an open MAJOR fault. */
    public static final String DEMO_FAULTY_ROUTER = "4-1650912";
    /** Faulty ONT already swapped out and shipped back under an RMA. */
    public static final String DEMO_REPLACED_ONT = "4-1650913";
    /** The ONT that took over from {@link #DEMO_REPLACED_ONT}. */
    public static final String DEMO_REPLACEMENT_ONT = "4-1650914";
    /** Spare ONT on the technician van. */
    public static final String DEMO_SPARE_ONT_VAN = "4-1650920";
    /** Spare ONT in the central warehouse. */
    public static final String DEMO_SPARE_ONT_WAREHOUSE = "4-1650921";
    /** Spare router on the technician van. */
    public static final String DEMO_SPARE_ROUTER_VAN = "4-1650922";
    /** Spare ONT at the east regional store — same model as the van and warehouse spares. */
    public static final String DEMO_SPARE_ONT_REGIONAL = "4-1650923";
    /**
     * In-service ONT with an open fault and an earlier cleared episode, so fault history has more
     * than the current report.
     */
    public static final String DEMO_FAULTY_ONT_WITH_HISTORY = "4-1650940";
    /** Scrapped ONT — terminal lifecycle state, demonstrates the 409 guard. */
    public static final String DEMO_SCRAPPED_ONT = "4-1650930";

    private static final String PLACE_CUST_CHICAGO_A = "PLACE-CUST-CHI-101";
    private static final String PLACE_CUST_CHICAGO_B = "PLACE-CUST-CHI-102";
    private static final String PLACE_CUST_NEWYORK_A = "PLACE-CUST-NYC-201";

    /** US stock locations used to distribute the CPE / fiber seed inventory. */
    private static final String[][] CPE_STOCK_LOCS = {
            {"WAREHOUSE-CENTRAL", "PLACE-WH-CENTRAL"},
            {"REGIONAL-STORE-EAST", "PLACE-RS-EAST"},
            {"REGIONAL-STORE-WEST", "PLACE-RS-WEST"},
            {"VAN-123", "PLACE-VAN-123"},
            {"WAREHOUSE-NYC", "PLACE-WH-NYC"},
            {"WAREHOUSE-LA", "PLACE-WH-LA"},
            {"WAREHOUSE-ATLANTA", "PLACE-WH-ATLANTA"},
            {"DEPOT-HOUSTON", "PLACE-DEPOT-HOUSTON"},
            {"DEPOT-DENVER", "PLACE-DEPOT-DENVER"},
            {"DEPOT-SEATTLE", "PLACE-DEPOT-SEATTLE"},
            {"WAREHOUSE-PHOENIX", "PLACE-WH-PHOENIX"},
            {"WAREHOUSE-MIAMI", "PLACE-WH-MIAMI"}
    };

    @Bean
    public ApplicationRunner seedInventory(ResourceRepository resources,
                                           ResourceReservationRepository reservations,
                                           PlaceRepository places,
                                           ResourceFaultEventRepository faultEvents) {
        return args -> {
            seedPlaces(places);
            seedCustomerPremisePlaces(places);
            if (resources.count() > 0) {
                log.info("Inventory already present ({} resources) — skipping base seed", resources.count());
                seedReplacementDemo(resources, faultEvents);
                return;
            }
            List<ResourceEntity> seed = new ArrayList<>();

            // --- Serialized devices (ONT, router) across stock locations ---
            seed.add(device("4-1650004", "PhysicalDevice", "ONT-GPON", "ONT-3200", "SN123456",
                    "Nokia", "G-010G-A", "AcmeTelco", "ONT", "GPON-ONT", "10.20.0.4", "00:11:22:33:44:04",
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    "WAREHOUSE-CENTRAL", "PLACE-WH-CENTRAL", null, null));
            seed.add(device("4-1650005", "PhysicalDevice", "ONT-GPON", "ONT-3200", "SN123457",
                    "Nokia", "G-010G-A", "AcmeTelco", "ONT", "GPON-ONT", "10.20.0.5", "00:11:22:33:44:05",
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    "VAN-123", "PLACE-VAN-123", null, null));
            seed.add(device("4-1650006", "PhysicalDevice", "Home Router", "RTR-9000", "SN778899",
                    "Cisco", "ISR-1100", "AcmeTelco", "Router", "CPE-Router", "10.20.0.6", "00:11:22:33:44:06",
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    "REGIONAL-STORE-EAST", "PLACE-RS-EAST", null, null));
            seed.add(device("4-1650007", "PhysicalDevice", "ONT-GPON", "ONT-3200", "SN123458",
                    "Nokia", "G-010G-A", "AcmeTelco", "ONT", "GPON-ONT", "10.20.0.7", "00:11:22:33:44:07",
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    "REGIONAL-STORE-WEST", "PLACE-RS-WEST", null, null));

            // --- Equipment (fiber cable drum) — consumable with quantity ---
            ResourceEntity cable = device("4-1650220", "Equipment", "Fiber Cable Drum", "FBR-CABLE-100",
                    "DRUM-0001", "Corning", "SMF-28", "AcmeTelco", "Cable", "Fiber-Drum", null, null,
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    "WAREHOUSE-CENTRAL", "PLACE-WH-CENTRAL", 1000.0, null);
            seed.add(cable);

            // --- Physical connectors — consumable carried on the van ---
            ResourceEntity connectors = device("4-1650333", "PhysicalConnector", "SC/APC Connectors",
                    "CONN-SCAPC", "LOT-7781", "CommScope", "SC-APC", "AcmeTelco", "Connector", "Optical-Connector",
                    null, null, "Available", "UNAVAILABLE", "UNASSIGNED",
                    "VAN-123", "PLACE-VAN-123", 500.0, null);
            seed.add(connectors);

            // --- Logical device ---
            seed.add(device("4-1650400", "LogicalDevice", "VLAN Profile", "LD-VLAN-200", null,
                    "Generic", "VLAN", "AcmeTelco", "LogicalProfile", "VLAN-Profile", null, null,
                    "Available", "PLANNED", "UNASSIGNED",
                    "WAREHOUSE-CENTRAL", "PLACE-WH-CENTRAL", null, null));

            // --- A pre-reserved device, to demonstrate the 409 conflict path on reserve ---
            ResourceEntity reserved = device("4-1650500", "PhysicalDevice", "ONT-GPON", "ONT-3200", "SN555000",
                    "Nokia", "G-010G-A", "AcmeTelco", "ONT", "GPON-ONT", "10.20.0.50", "00:11:22:33:44:50",
                    "Reserved", "UNAVAILABLE", "UNASSIGNED",
                    "WAREHOUSE-CENTRAL", "PLACE-WH-CENTRAL", null, null);
            reserved.setReservationNumber("WFM-default-ORD-009-TASK-1");
            seed.add(reserved);
            // --- AI Vision M1 demo: ONT reserved for WFM-FIBR-2025-0008 ONT install task ---
            // Serial 41444 matches sample photo assets/Images/CPS or CX Battery details.jpeg
            ResourceEntity demoOnt = device("4-1650008", "PhysicalDevice", "ONT-GPON", "ONT-3200", "41444",
                    "Nokia", "G-010G-A", "AcmeTelco", "ONT", "GPON-ONT", "10.20.0.8", "00:11:22:33:44:08",
                    "Reserved", "UNAVAILABLE", "UNASSIGNED",
                    "VAN-123", "PLACE-VAN-123", null,null);
            demoOnt.setReservationNumber("WFM-default-WFM-FIBR-2025-0008-feasibility-step-3");
            seed.add(demoOnt);
            // --- CPE / fiber network resources (10–15 each) across US locations ---
            seed.addAll(seedCpeNetworkResources());

            resources.saveAll(seed);

            ResourceReservationEntity existing = new ResourceReservationEntity();
            existing.setReservationNumber("WFM-default-ORD-009-TASK-1");
            existing.setReservationType("Shortterm");
            existing.setStartDate("2026-06-10");
            existing.setExpiryDate("2026-06-17");
            existing.setReservedForType("Order");
            existing.setReservedFor("ORD-009");
            existing.setReason("Seeded pre-existing reservation");
            existing.setState("RESERVED");
            existing.getResourceIds().add("4-1650500");
            existing.setCreatedAt(OffsetDateTime.now());
            existing.setUpdatedAt(OffsetDateTime.now());
            reservations.save(existing);

            ResourceReservationEntity demoReservation = new ResourceReservationEntity();
            demoReservation.setReservationNumber("WFM-default-WFM-FIBR-2025-0008-feasibility-step-3");
            demoReservation.setReservationType("Shortterm");
            demoReservation.setStartDate("2026-06-01");
            demoReservation.setExpiryDate("2026-12-31");
            demoReservation.setReservedForType("Order");
            demoReservation.setReservedFor("WFM-FIBR-2025-0008");
            demoReservation.setReason("AI Vision M1 demo — ONT install & activation for task feasibility-step-3");
            demoReservation.setState("RESERVED");
            demoReservation.getResourceIds().add("4-1650008");
            demoReservation.setCreatedAt(OffsetDateTime.now());
            demoReservation.setUpdatedAt(OffsetDateTime.now());
            reservations.save(demoReservation);

            log.info("Seeded {} UIM resources and {} reservation(s)", seed.size(), 2);
            seedReplacementDemo(resources, faultEvents);
        };
    }

    /**
     * Seeds Fiber Drop Cable, ONT/ONU, Power Adapter, Wi-Fi Router, Fiber Patch Cord, and
     * Fiber Termination Box inventory across multiple USA warehouses/depots.
     */
    private List<ResourceEntity> seedCpeNetworkResources() {
        List<ResourceEntity> seed = new ArrayList<>();

        // Optical Network Terminal (ONT) / ONU — sample: ONT-100245 / Nokia / DJE-2425G
        for (int i = 0; i < DEVICES_PER_TYPE; i++) {
            String[] loc = CPE_STOCK_LOCS[i % CPE_STOCK_LOCS.length];
            int n = 100245 + i;
            Map<String, String> chars = Map.of(
                    "warrantyEndDate", "2029-06-14",
                    "quantity", "1");
            seed.add(device(
                    "ONT-" + n,
                    "PhysicalDevice",
                    "Optical Network Terminal (ONT)",
                    "ONT-" + n,
                    "S638HDF" + String.format("%05d", 12345 + i),
                    "Nokia",
                    "DJE-2425G",
                    "AcmeTelco",
                    "ONT",
                    "GPON-ONT",
                    String.format("10.30.%d.%d", (i / 250) + 1, (i % 250) + 1),
                    mac("A4", "B2", "C3", i),
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    loc[0], loc[1], 1.0, chars));
        }

        // Wi-Fi Router — sample: RTR-200145 / TP-Link / DJE-AX1800
        for (int i = 0; i < DEVICES_PER_TYPE; i++) {
            String[] loc = CPE_STOCK_LOCS[(i + 2) % CPE_STOCK_LOCS.length];
            int n = 200145 + i;
            Map<String, String> chars = Map.of("quantity", "1");
            seed.add(device(
                    "RTR-" + n,
                    "PhysicalDevice",
                    "Wi-Fi Router",
                    "RTR-" + n,
                    "S638HDF" + String.format("%05d", 56789 + i),
                    "TP-Link",
                    "DJE-AX1800",
                    "AcmeTelco",
                    "Router",
                    "CPE-Router",
                    String.format("10.40.%d.%d", (i / 250) + 1, (i % 250) + 1),
                    mac("B1", "C2", "D3", i),
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    loc[0], loc[1], 1.0, chars));
        }

        // Fiber Drop Cable — sample: FDC-300125 / Sterlite / DJE-SM01 / Single Mode / 100 Meters / 1 Reel
        int[] dropLengths = {50, 75, 100, 150, 200, 250};
        for (int i = 0; i < DEVICES_PER_TYPE; i++) {
            String[] loc = CPE_STOCK_LOCS[(i + 4) % CPE_STOCK_LOCS.length];
            int n = 300125 + i;
            int lengthM = dropLengths[i % dropLengths.length];
            Map<String, String> chars = new LinkedHashMap<>();
            chars.put("cableType", "Single Mode");
            chars.put("length", lengthM + " Meters");
            chars.put("quantity", "1 Reel");
            seed.add(device(
                    "FDC-" + n,
                    "Equipment",
                    "Fiber Drop Cable",
                    "FDC-" + n,
                    "S638HDF" + String.format("%05d", 98765 + i),
                    "Sterlite",
                    "DJE-SM01",
                    "AcmeTelco",
                    "Cable",
                    "Fiber-Drop",
                    null, null,
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    loc[0], loc[1], 1.0, chars));
        }

        // Power Adapter for ONT
        for (int i = 0; i < DEVICES_PER_TYPE; i++) {
            String[] loc = CPE_STOCK_LOCS[(i + 1) % CPE_STOCK_LOCS.length];
            int n = 400125 + i;
            Map<String, String> chars = Map.of(
                    "inputVoltage", "100-240V AC",
                    "outputVoltage", "12V DC",
                    "quantity", "1");
            seed.add(device(
                    "ADP-" + n,
                    "PhysicalDevice",
                    "Power Adapter for ONT",
                    "ADP-" + n,
                    "S638ADP" + String.format("%05d", 10001 + i),
                    "Nokia",
                    "DJE-PA12",
                    "AcmeTelco",
                    "PowerAdapter",
                    "ONT-Power-Adapter",
                    null, null,
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    loc[0], loc[1], 1.0, chars));
        }

        // Fiber Patch Cord
        String[] connectorTypes = {"SC/APC", "SC/UPC", "LC/APC", "LC/UPC"};
        int[] patchLengths = {1, 2, 3, 5, 10};
        for (int i = 0; i < DEVICES_PER_TYPE; i++) {
            String[] loc = CPE_STOCK_LOCS[(i + 3) % CPE_STOCK_LOCS.length];
            int n = 500125 + i;
            Map<String, String> chars = new LinkedHashMap<>();
            chars.put("cableType", "Single Mode");
            chars.put("connectorType", connectorTypes[i % connectorTypes.length]);
            chars.put("length", patchLengths[i % patchLengths.length] + " Meters");
            chars.put("quantity", "1");
            seed.add(device(
                    "FPC-" + n,
                    "PhysicalConnector",
                    "Fiber Patch Cord",
                    "FPC-" + n,
                    "S638FPC" + String.format("%05d", 20001 + i),
                    "Corning",
                    "DJE-PC-SM",
                    "AcmeTelco",
                    "PatchCord",
                    "Fiber-Patch-Cord",
                    null, null,
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    loc[0], loc[1], 1.0, chars));
        }

        // Fiber Termination Box (FTB) / Rosette
        for (int i = 0; i < DEVICES_PER_TYPE; i++) {
            String[] loc = CPE_STOCK_LOCS[(i + 5) % CPE_STOCK_LOCS.length];
            int n = 600125 + i;
            int ports = (i % 2 == 0) ? 2 : 4;
            Map<String, String> chars = Map.of(
                    "portCount", String.valueOf(ports),
                    "mountType", i % 3 == 0 ? "Wall" : "Indoor",
                    "quantity", "1");
            seed.add(device(
                    "FTB-" + n,
                    "PhysicalDevice",
                    "Fiber Termination Box (FTB) / Rosette",
                    "FTB-" + n,
                    "S638FTB" + String.format("%05d", 30001 + i),
                    "CommScope",
                    "DJE-FTB-" + ports + "P",
                    "AcmeTelco",
                    "FTB",
                    "Fiber-Termination-Box",
                    null, null,
                    "Available", "UNAVAILABLE", "UNASSIGNED",
                    loc[0], loc[1], 1.0, chars));
        }

        return seed;
    }

    /**
     * Faulty-device replacement demo inventory, seeded id-by-id so it also lands in a database that
     * already holds the base inventory. Covers every step of
     * search installed → report fault → find replacement → replace → lifecycle → disposition.
     */
    private void seedReplacementDemo(ResourceRepository resources, ResourceFaultEventRepository faultEvents) {
        List<ResourceEntity> seed = new ArrayList<>();
        List<ResourceFaultEventEntity> events = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now();

        // 1. Healthy in-service ONT — starting point for GET /resource/installed.
        if (!resources.existsById(DEMO_INSTALLED_ONT)) {
            ResourceEntity healthy = installedOnt(DEMO_INSTALLED_ONT, "SN910001", "00:11:22:33:49:10",
                    "10.60.0.10", "CUST-1001", "SVC-FIBR-1001", PLACE_CUST_CHICAGO_A);
            seed.add(healthy);
        }

        // 2. In-service ONT with an open CRITICAL fault — ready to be replaced.
        if (!resources.existsById(DEMO_FAULTY_ONT)) {
            ResourceEntity faulty = installedOnt(DEMO_FAULTY_ONT, "SN910002", "00:11:22:33:49:11",
                    "10.60.0.11", "CUST-1002", "SVC-FIBR-1002", PLACE_CUST_CHICAGO_B);
            applyOpenFault(faulty, "ONT-LOS", "CRITICAL",
                    "Loss of signal on PON port; no downstream light", "TT-5001", "nms-collector",
                    now.minusHours(3), "TASK-42", "WFM-FIBR-2025-0008", "fr-seed-0911",
                    "photo_881;photo_882");
            seed.add(faulty);
            events.add(faultReported(faulty, now.minusHours(3),
                    "Raised automatically from the NMS alarm stream"));
        }

        // 3. In-service router with an open MAJOR fault at a different location.
        if (!resources.existsById(DEMO_FAULTY_ROUTER)) {
            ResourceEntity faulty = device(DEMO_FAULTY_ROUTER, "PhysicalDevice", "Wi-Fi Router",
                    "RTR-9000", "SN910003", "TP-Link", "DJE-AX1800", "AcmeTelco", "Router", "CPE-Router",
                    "10.60.0.12", "00:11:22:33:49:12", "Installed", "INSTALLED", "ASSIGNED",
                    null, PLACE_CUST_NEWYORK_A, null, null);
            faulty.setLifecycleSubState("ASSIGNED");
            faulty.setCustomerId("CUST-1003");
            faulty.setServiceId("SVC-BBND-1003");
            applyOpenFault(faulty, "RTR-PWR-FAIL", "MAJOR",
                    "Router reboots every few minutes; suspected power supply failure", "TT-5002",
                    "tech-004", now.minusHours(26), "TASK-77", "WFM-BBND-2025-0012", "fr-seed-0912",
                    "photo_901");
            seed.add(faulty);
            events.add(faultReported(faulty, now.minusHours(26), "Reported by the technician on site"));
        }

        // 4. A completed swap: faulty ONT recovered and shipped back under an RMA, replacement live.
        if (!resources.existsById(DEMO_REPLACED_ONT) && !resources.existsById(DEMO_REPLACEMENT_ONT)) {
            OffsetDateTime reportedAt = now.minusDays(6);
            OffsetDateTime replacedAt = now.minusDays(5);
            OffsetDateTime dispositionAt = now.minusDays(4);

            ResourceEntity replaced = installedOnt(DEMO_REPLACED_ONT, "SN910004", "00:11:22:33:49:13",
                    "10.60.0.13", "CUST-1004", "SVC-FIBR-1004", PLACE_CUST_CHICAGO_A);
            applyOpenFault(replaced, "ONT-HW-FAIL", "CRITICAL", "Device does not power on after surge",
                    "TT-4900", "tech-001", reportedAt, "equipment-replacement-step-1",
                    "WFM-FIBR-2026-0041", "fr-seed-0913", "photo_441;photo_442");
            replaced.setResourceStatus("Suspended");
            replaced.setLifecycleState("RETURNED");
            replaced.setLifecycleSubState("UNASSIGNED");
            replaced.setCustomerId(null);
            replaced.setServiceId(null);
            replaced.setStockLocation("WAREHOUSE-CENTRAL");
            replaced.setReplacedByResourceId(DEMO_REPLACEMENT_ONT);
            replaced.setReplacedAt(replacedAt);
            replaced.setReplacementReason("ONT hardware failure after power surge");
            replaced.setReplacementWorkOrderId("WFM-FIBR-2026-0041");
            replaced.setReplacementTaskId("equipment-replacement-step-2");
            replaced.setDisposition("RMA");
            replaced.setDispositionAction("RMA");
            replaced.setDispositionStatus("IN_TRANSIT");
            replaced.setRmaNumber("RMA-2026-0091");
            replaced.setDispositionVendor("Nokia");
            replaced.setDispositionCarrier("UPS");
            replaced.setDispositionTrackingNumber("1Z999AA10123456784");
            replaced.setDispositionLocation("WAREHOUSE-CENTRAL");
            replaced.setDispositionNotes("Returned under warranty; awaiting vendor receipt");
            replaced.setDispositionBy("warehouse-ops");
            replaced.setDispositionAt(dispositionAt);
            seed.add(replaced);

            ResourceEntity replacement = installedOnt(DEMO_REPLACEMENT_ONT, "SN910005",
                    "00:11:22:33:49:14", "10.60.0.14", "CUST-1004", "SVC-FIBR-1004",
                    PLACE_CUST_CHICAGO_A);
            replacement.setReplacesResourceId(DEMO_REPLACED_ONT);
            replacement.setReplacedAt(replacedAt);
            replacement.setReplacementReason("ONT hardware failure after power surge");
            replacement.setReplacementWorkOrderId("WFM-FIBR-2026-0041");
            replacement.setReplacementTaskId("equipment-replacement-step-2");
            seed.add(replacement);

            events.add(faultReported(replaced, reportedAt, "Reported by the customer via care"));
            ResourceFaultEventEntity replacedEvent =
                    event(DEMO_REPLACED_ONT, FaultEventType.REPLACED, replacedAt, "tech-001");
            replacedEvent.setRelatedResourceId(DEMO_REPLACEMENT_ONT);
            replacedEvent.setFaultCode("ONT-HW-FAIL");
            replacedEvent.setFaultSeverity("CRITICAL");
            replacedEvent.setWorkOrderId("WFM-FIBR-2026-0041");
            replacedEvent.setTaskId("equipment-replacement-step-2");
            replacedEvent.setFromLifecycleState("FAULTY");
            replacedEvent.setToLifecycleState("PENDING_RETURN");
            replacedEvent.setNotes("Replaced by " + DEMO_REPLACEMENT_ONT);
            events.add(replacedEvent);

            ResourceFaultEventEntity installedEvent = event(DEMO_REPLACEMENT_ONT,
                    FaultEventType.REPLACEMENT_INSTALLED, replacedAt, "tech-001");
            installedEvent.setRelatedResourceId(DEMO_REPLACED_ONT);
            installedEvent.setWorkOrderId("WFM-FIBR-2026-0041");
            installedEvent.setTaskId("equipment-replacement-step-2");
            installedEvent.setFromLifecycleState("UNAVAILABLE");
            installedEvent.setToLifecycleState("INSTALLED");
            installedEvent.setNotes("Replaces " + DEMO_REPLACED_ONT);
            events.add(installedEvent);

            ResourceFaultEventEntity dispositionEvent = event(DEMO_REPLACED_ONT,
                    FaultEventType.DISPOSITION_RECORDED, dispositionAt, "warehouse-ops");
            dispositionEvent.setDispositionAction("RMA");
            dispositionEvent.setRmaNumber("RMA-2026-0091");
            dispositionEvent.setDescription("IN_TRANSIT");
            dispositionEvent.setFaultCode("ONT-HW-FAIL");
            dispositionEvent.setFromLifecycleState("PENDING_RETURN");
            dispositionEvent.setToLifecycleState("RETURNED");
            dispositionEvent.setNotes("Returned under warranty; awaiting vendor receipt");
            events.add(dispositionEvent);
        }

        // 5. A scrapped device — terminal lifecycle state, rejects further transitions.
        if (!resources.existsById(DEMO_SCRAPPED_ONT)) {
            ResourceEntity scrapped = installedOnt(DEMO_SCRAPPED_ONT, "SN910006", "00:11:22:33:49:15",
                    null, null, null, null);
            scrapped.setResourceStatus("Suspended");
            scrapped.setLifecycleState("SCRAPPED");
            scrapped.setLifecycleSubState("UNASSIGNED");
            scrapped.setStockLocation("WAREHOUSE-CENTRAL");
            applyOpenFault(scrapped, "ONT-WATER-DAMAGE", "CRITICAL", "Water ingress; beyond repair",
                    "TT-4800", "tech-002", now.minusDays(20), "TASK-12", "WFM-FIBR-2026-0007",
                    "fr-seed-0906", "photo_220");
            scrapped.setDisposition("SCRAP");
            scrapped.setDispositionAction("SCRAP");
            scrapped.setDispositionStatus("COMPLETED");
            scrapped.setDispositionLocation("WAREHOUSE-CENTRAL");
            scrapped.setDispositionNotes("Scrap certificate SC-2026-0007");
            scrapped.setDispositionBy("warehouse-ops");
            scrapped.setDispositionAt(now.minusDays(19));
            seed.add(scrapped);

            ResourceFaultEventEntity dispositionEvent = event(DEMO_SCRAPPED_ONT,
                    FaultEventType.DISPOSITION_RECORDED, now.minusDays(19), "warehouse-ops");
            dispositionEvent.setDispositionAction("SCRAP");
            dispositionEvent.setDescription("COMPLETED");
            dispositionEvent.setFaultCode("ONT-WATER-DAMAGE");
            dispositionEvent.setFromLifecycleState("PENDING_RETURN");
            dispositionEvent.setToLifecycleState("SCRAPPED");
            dispositionEvent.setNotes("Scrap certificate SC-2026-0007");
            events.add(dispositionEvent);
        }

        // 6. Matching spares so POST /resource/{id}/replace works out of the box.
        if (!resources.existsById(DEMO_SPARE_ONT_VAN)) {
            seed.add(spareOnt(DEMO_SPARE_ONT_VAN, "SN920001", "00:11:22:33:4A:01", "10.61.0.1",
                    "VAN-123", "PLACE-VAN-123"));
        }
        if (!resources.existsById(DEMO_SPARE_ONT_WAREHOUSE)) {
            seed.add(spareOnt(DEMO_SPARE_ONT_WAREHOUSE, "SN920002", "00:11:22:33:4A:02", "10.61.0.2",
                    "WAREHOUSE-CENTRAL", "PLACE-WH-CENTRAL"));
        }
        if (!resources.existsById(DEMO_SPARE_ROUTER_VAN)) {
            ResourceEntity spare = device(DEMO_SPARE_ROUTER_VAN, "PhysicalDevice", "Wi-Fi Router",
                    "RTR-9000", "SN920003", "TP-Link", "DJE-AX1800", "AcmeTelco", "Router", "CPE-Router",
                    "10.61.0.3", "00:11:22:33:4A:03", "Available", "UNAVAILABLE", "UNASSIGNED",
                    "VAN-123", "PLACE-VAN-123", 1.0, null);
            seed.add(spare);
        }
        if (!resources.existsById(DEMO_SPARE_ONT_REGIONAL)) {
            seed.add(spareOnt(DEMO_SPARE_ONT_REGIONAL, "SN920004", "00:11:22:33:4A:04", "10.61.0.4",
                    "REGIONAL-STORE-EAST", "PLACE-RS-EAST"));
        }

        // 7. Installed ONT whose history has a cleared episode and a later open fault.
        if (!resources.existsById(DEMO_FAULTY_ONT_WITH_HISTORY)) {
            OffsetDateTime firstReported = now.minusDays(40);
            OffsetDateTime clearedAt = now.minusDays(39);
            OffsetDateTime reportedAgain = now.minusHours(8);
            ResourceEntity faulty = installedOnt(DEMO_FAULTY_ONT_WITH_HISTORY, "SN910007",
                    "00:11:22:33:49:16", "10.60.0.16", "CUST-1010", "SVC-FIBR-1010",
                    PLACE_CUST_CHICAGO_A);
            applyOpenFault(faulty, "ONT-HW-DEGRADE", "MAJOR",
                    "Optical power has fallen below the service threshold", "TT-5104", "tech-001",
                    reportedAgain, "TASK-88", "WFM-FIBR-2026-0088", "fr-seed-0940-b", "photo_610");
            faulty.setFaultCount(2);
            seed.add(faulty);

            ResourceFaultEventEntity first = event(DEMO_FAULTY_ONT_WITH_HISTORY,
                    FaultEventType.FAULT_REPORTED, firstReported, "nms-collector");
            first.setFaultCode("ONT-NO-SYNC");
            first.setFaultSeverity("MINOR");
            first.setDescription("PON sync lost after a brief power dip");
            first.setFaultReason("PON sync lost after a brief power dip");
            first.setTicketId("TT-4701");
            first.setFaultReportId("fr-seed-0940-a");
            first.setEvidenceRefs("photo_101");
            first.setTaskId("TASK-18");
            first.setWorkOrderId("WFM-FIBR-2026-0018");
            first.setFromLifecycleState("INSTALLED");
            first.setToLifecycleState(LifecycleState.FAULTY);
            first.setSource(FaultEventSource.F1);
            first.setNotes("Earlier episode, later cleared on site");
            events.add(first);

            ResourceFaultEventEntity cleared = event(DEMO_FAULTY_ONT_WITH_HISTORY,
                    FaultEventType.FAULT_CLEARED, clearedAt, "tech-003");
            cleared.setFaultCode("ONT-NO-SYNC");
            cleared.setFaultSeverity("MINOR");
            cleared.setFaultReason("PON sync lost after a brief power dip");
            cleared.setTicketId("TT-4701");
            cleared.setFaultReportId("fr-seed-0940-a");
            cleared.setFromLifecycleState(LifecycleState.FAULTY);
            cleared.setToLifecycleState(LifecycleState.INSTALLED);
            cleared.setSource(FaultEventSource.F2);
            cleared.setNotes("Reseated the drop fiber; light levels restored");
            events.add(cleared);

            events.add(faultReported(faulty, reportedAgain,
                    "Power dropped again; technician recommends replacement"));
        }

        if (seed.isEmpty()) {
            log.info("Replacement demo inventory already present — skipping");
            return;
        }
        resources.saveAll(seed);
        faultEvents.saveAll(events);
        log.info("Seeded {} replacement-workflow resources and {} fault event(s)", seed.size(), events.size());
    }

    /** An ONT in service at a customer premise. */
    private ResourceEntity installedOnt(String id, String serialNumber, String macId, String ipAddress,
                                        String customerId, String serviceId, String premisePlace) {
        ResourceEntity e = device(id, "PhysicalDevice", "Optical Network Terminal (ONT)", "ONT-3200",
                serialNumber, "Nokia", "DJE-2425G", "AcmeTelco", "ONT", "GPON-ONT", ipAddress, macId,
                "Installed", "INSTALLED", "ASSIGNED", null, premisePlace, null,
                Map.of("warrantyEndDate", "2029-06-14", "quantity", "1"));
        e.setCustomerId(customerId);
        e.setServiceId(serviceId);
        return e;
    }

    /** An unallocated ONT held as replacement stock. */
    private ResourceEntity spareOnt(String id, String serialNumber, String macId, String ipAddress,
                                    String stockLocation, String place) {
        return device(id, "PhysicalDevice", "Optical Network Terminal (ONT)", "ONT-3200", serialNumber,
                "Nokia", "DJE-2425G", "AcmeTelco", "ONT", "GPON-ONT", ipAddress, macId,
                "Available", "UNAVAILABLE", "UNASSIGNED", stockLocation, place, 1.0,
                Map.of("warrantyEndDate", "2030-01-31", "quantity", "1"));
    }

    private void applyOpenFault(ResourceEntity e, String faultCode, String severity, String description,
                                String ticketId, String reportedBy, OffsetDateTime reportedAt,
                                String taskId, String workOrderId, String reportId, String evidenceRefs) {
        e.setFaultStatus(FaultStatus.FAULTY);
        e.setFaultCode(faultCode);
        e.setFaultSeverity(severity);
        e.setFaultDescription(description);
        e.setFaultReason(description);
        e.setFaultTicketId(ticketId);
        e.setFaultReportedBy(reportedBy);
        e.setFaultReportedAt(reportedAt);
        e.setFaultTaskId(taskId);
        e.setFaultWorkOrderId(workOrderId);
        e.setFaultReportId(reportId);
        e.setFaultEvidenceRefs(evidenceRefs);
        e.setPreFaultLifecycleState(e.getLifecycleState());
        e.setFaultCount(1);
        e.setLifecycleState(LifecycleState.FAULTY);
    }

    private ResourceFaultEventEntity faultReported(ResourceEntity e, OffsetDateTime occurredAt, String notes) {
        ResourceFaultEventEntity event =
                event(e.getId(), FaultEventType.FAULT_REPORTED, occurredAt, e.getFaultReportedBy());
        event.setFaultCode(e.getFaultCode());
        event.setFaultSeverity(e.getFaultSeverity());
        event.setDescription(e.getFaultDescription());
        event.setFaultReason(e.getFaultReason());
        event.setTicketId(e.getFaultTicketId());
        event.setFaultReportId(e.getFaultReportId());
        event.setEvidenceRefs(e.getFaultEvidenceRefs());
        event.setTaskId(e.getFaultTaskId());
        event.setWorkOrderId(e.getFaultWorkOrderId());
        event.setFromLifecycleState(e.getPreFaultLifecycleState());
        event.setToLifecycleState(LifecycleState.FAULTY);
        event.setSource(FaultEventSource.F1);
        event.setNotes(notes);
        return event;
    }

    private ResourceFaultEventEntity event(String resourceId, String eventType, OffsetDateTime occurredAt,
                                           String recordedBy) {
        ResourceFaultEventEntity event = new ResourceFaultEventEntity();
        event.setId("FEV-SEED-" + resourceId.replaceAll("[^A-Za-z0-9]", "") + "-"
                + eventType.charAt(0) + occurredAt.toEpochSecond());
        event.setResourceId(resourceId);
        event.setEventType(eventType);
        event.setOccurredAt(occurredAt);
        event.setRecordedBy(recordedBy);
        return event;
    }

    /** Builds a deterministic MAC address from a prefix and index. */
    private static String mac(String o1, String o2, String o3, int index) {
        int o4 = (index / 256) % 256;
        int o5 = index % 256;
        int o6 = (0x10 + index) % 256;
        return String.format("%s:%s:%s:%02X:%02X:%02X", o1, o2, o3, o4, o5, o6);
    }

    private ResourceEntity device(String id, String type, String name, String partNumber, String serialNumber,
                                  String manufacturer, String modelNumber, String operator, String category,
                                  String equipmentType, String ipAddress, String macId, String resourceStatus,
                                  String lifecycleState, String lifecycleSubState,
                                  String stockLocation, String networkLocation, Double availableQuantity,
                                  Map<String, String> characteristics) {
        ResourceEntity e = new ResourceEntity();
        e.setId(id);
        e.setType(type);
        e.setName(name);
        e.setPartNumber(partNumber);
        e.setSerialNumber(serialNumber);
        e.setManufacturer(manufacturer);
        e.setModelNumber(modelNumber);
        e.setOperator(operator);
        e.setCategory(category);
        e.setEquipmentType(equipmentType);
        e.setIpAddress(ipAddress);
        e.setMacId(macId);
        e.setResourceStatus(resourceStatus);
        e.setLifecycleState(lifecycleState);
        e.setLifecycleSubState(lifecycleSubState);
        // Serialized assets carry a stencilled asset tag, searchable via assetTag=.
        if (serialNumber != null) {
            e.setAssetTag("AST-" + id.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT));
        }
        e.setStockLocation(stockLocation);
        e.setNetworkLocation(networkLocation);
        // Assign the device to the place whose id matches its networkLocation, so it inherits the
        // place's coordinates/country for the "devices nearby" search.
        e.setPlace(networkLocation);
        e.setAvailableQuantity(availableQuantity);
        if (characteristics != null && !characteristics.isEmpty()) {
            e.getCharacteristics().putAll(characteristics);
        }
        e.setUpdatedAt(OffsetDateTime.now());
        return e;
    }

    /**
     * Seeds a hierarchy of places with US coordinates (Chicago ops seed plus warehouses/depots in
     * major US metros), and a Canadian data center for country filtering.
     */
    private void seedPlaces(PlaceRepository places) {
        if (places.count() > 0) {
            log.info("Places already present ({}) — skipping place seed", places.count());
            return;
        }
        List<PlaceEntity> seed = new ArrayList<>();

        // Company root (hierarchy parent).
        seed.add(place("PLACE-COMPANY", "AcmeTelco HQ", "Company", 41.8781, -87.6298,
                "US", "60601", "233 S Wacker Dr", "Chicago", "IL", null));

        // Chicago-area stock locations — within radius of the seeded tasks/technicians.
        seed.add(place("PLACE-WH-CENTRAL", "Central Warehouse", "Warehouse", 41.8781, -87.6298,
                "US", "60601", "400 W Congress Pkwy", "Chicago", "IL", "PLACE-COMPANY"));
        seed.add(place("PLACE-RS-EAST", "Regional Store - East", "Store", 41.8919, -87.6051,
                "US", "60611", "500 N Michigan Ave", "Chicago", "IL", "PLACE-COMPANY"));
        seed.add(place("PLACE-RS-WEST", "Regional Store - West", "Store", 41.8500, -87.7500,
                "US", "60623", "3500 W Roosevelt Rd", "Chicago", "IL", "PLACE-COMPANY"));
        seed.add(place("PLACE-VAN-123", "Van - Tech001", "Vehicle", 41.9200, -87.6600,
                "US", "60614", "Mobile unit", "Chicago", "IL", "PLACE-WH-CENTRAL"));

        // Additional USA warehouses / depots in different metros.
        seed.add(place("PLACE-WH-NYC", "New York Warehouse", "Warehouse", 40.7128, -74.0060,
                "US", "10007", "1 World Trade Center", "New York", "NY", "PLACE-COMPANY"));
        seed.add(place("PLACE-WH-LA", "Los Angeles Warehouse", "Warehouse", 34.0522, -118.2437,
                "US", "90012", "200 N Spring St", "Los Angeles", "CA", "PLACE-COMPANY"));
        seed.add(place("PLACE-WH-ATLANTA", "Atlanta Warehouse", "Warehouse", 33.7490, -84.3880,
                "US", "30303", "1 Peachtree Center", "Atlanta", "GA", "PLACE-COMPANY"));
        seed.add(place("PLACE-DEPOT-HOUSTON", "Houston Depot", "Depot", 29.7604, -95.3698,
                "US", "77002", "1001 Fannin St", "Houston", "TX", "PLACE-COMPANY"));
        seed.add(place("PLACE-DEPOT-DENVER", "Denver Depot", "Depot", 39.7392, -104.9903,
                "US", "80202", "1700 Broadway", "Denver", "CO", "PLACE-COMPANY"));
        seed.add(place("PLACE-DEPOT-SEATTLE", "Seattle Depot", "Depot", 47.6062, -122.3321,
                "US", "98101", "600 4th Ave", "Seattle", "WA", "PLACE-COMPANY"));
        seed.add(place("PLACE-WH-PHOENIX", "Phoenix Warehouse", "Warehouse", 33.4484, -112.0740,
                "US", "85003", "200 W Washington St", "Phoenix", "AZ", "PLACE-COMPANY"));
        seed.add(place("PLACE-WH-MIAMI", "Miami Warehouse", "Warehouse", 25.7617, -80.1918,
                "US", "33130", "444 SW 2nd Ave", "Miami", "FL", "PLACE-COMPANY"));

        // Canadian site (country filter).
        seed.add(place("PLACE-DC-TORONTO", "Toronto Data Center", "DataCenter", 43.6532, -79.3832,
                "CA", "M5H 2N2", "151 Front St W", "Toronto", "ON", "PLACE-COMPANY"));

        places.saveAll(seed);
        log.info("Seeded {} UIM places", seed.size());
    }

    /**
     * Customer premises where the replacement-workflow devices are installed. Seeded id-by-id so an
     * existing database picks them up, and so city/place-scoped installed-device searches resolve.
     */
    private void seedCustomerPremisePlaces(PlaceRepository places) {
        List<PlaceEntity> seed = new ArrayList<>();
        if (!places.existsById(PLACE_CUST_CHICAGO_A)) {
            seed.add(place(PLACE_CUST_CHICAGO_A, "Customer Premise - Lincoln Park", "CustomerSite",
                    41.9214, -87.6513, "US", "60614", "2100 N Clark St", "Chicago", "IL", "PLACE-COMPANY"));
        }
        if (!places.existsById(PLACE_CUST_CHICAGO_B)) {
            seed.add(place(PLACE_CUST_CHICAGO_B, "Customer Premise - Hyde Park", "CustomerSite",
                    41.7943, -87.5907, "US", "60615", "5300 S Hyde Park Blvd", "Chicago", "IL",
                    "PLACE-COMPANY"));
        }
        if (!places.existsById(PLACE_CUST_NEWYORK_A)) {
            seed.add(place(PLACE_CUST_NEWYORK_A, "Customer Premise - Brooklyn Heights", "CustomerSite",
                    40.6960, -73.9933, "US", "11201", "75 Henry St", "Brooklyn", "NY", "PLACE-COMPANY"));
        }
        if (seed.isEmpty()) {
            return;
        }
        places.saveAll(seed);
        log.info("Seeded {} customer premise place(s)", seed.size());
    }

    private PlaceEntity place(String id, String name, String placeType, double latitude, double longitude,
                             String countryCode, String postalCode, String addressLine, String city,
                             String stateProvince, String parentPlaceId) {
        PlaceEntity p = new PlaceEntity();
        p.setId(id);
        p.setName(name);
        p.setPlaceType(placeType);
        p.setLatitude(latitude);
        p.setLongitude(longitude);
        p.setCountryCode(countryCode);
        p.setPostalCode(postalCode);
        p.setAddressLine(addressLine);
        p.setCity(city);
        p.setStateProvince(stateProvince);
        p.setParentPlaceId(parentPlaceId);
        p.setStatus("ACTIVE");
        p.setCreatedAt(OffsetDateTime.now());
        p.setUpdatedAt(OffsetDateTime.now());
        return p;
    }
}
