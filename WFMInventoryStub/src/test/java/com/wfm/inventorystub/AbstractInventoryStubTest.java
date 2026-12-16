package com.wfm.inventorystub;

import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.repository.ResourceFaultEventRepository;
import com.wfm.inventorystub.repository.ResourceRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Boots the stub against a throwaway in-memory database. The datasource is pinned here so a test
 * run can never touch the PostgreSQL instance the default profile points at.
 *
 * <p>Each test creates its own fixture resources and drops them afterwards, so the seeded demo
 * inventory stays intact and test classes do not interfere with each other.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wfminventory-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureMockMvc
@ActiveProfiles("h2")
abstract class AbstractInventoryStubTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ResourceRepository resources;

    @Autowired
    protected ResourceFaultEventRepository faultEvents;

    @Value("${uim.api.base-path}")
    protected String base;

    private final List<String> fixtureIds = new ArrayList<>();

    @AfterEach
    void removeFixtures() {
        for (String id : fixtureIds) {
            faultEvents.deleteAll(faultEvents.findByResourceIdOrderByOccurredAtDesc(id));
            resources.findById(id).ifPresent(resources::delete);
        }
        fixtureIds.clear();
    }

    /** An ONT in service at a customer premise. */
    protected ResourceEntity givenInstalledOnt(String id, String serialNumber, String macId,
                                               String customerId, String place) {
        ResourceEntity e = ont(id, serialNumber, macId);
        e.setResourceStatus("Installed");
        e.setLifecycleState("INSTALLED");
        e.setLifecycleSubState("ASSIGNED");
        e.setCustomerId(customerId);
        e.setServiceId("SVC-" + id);
        e.setPlace(place);
        e.setNetworkLocation(place);
        return save(e);
    }

    /** An unallocated ONT held as replacement stock. */
    protected ResourceEntity givenSpareOnt(String id, String serialNumber, String stockLocation) {
        ResourceEntity e = ont(id, serialNumber, "00:FF:00:FF:00:01");
        e.setResourceStatus("Available");
        e.setLifecycleState("UNAVAILABLE");
        e.setLifecycleSubState("UNASSIGNED");
        e.setStockLocation(stockLocation);
        e.setPlace("PLACE-WH-CENTRAL");
        e.setNetworkLocation("PLACE-WH-CENTRAL");
        return save(e);
    }

    protected ResourceEntity save(ResourceEntity e) {
        e.setUpdatedAt(OffsetDateTime.now());
        fixtureIds.add(e.getId());
        return resources.save(e);
    }

    protected ResourceEntity reload(String id) {
        return resources.findById(id).orElseThrow();
    }

    private ResourceEntity ont(String id, String serialNumber, String macId) {
        ResourceEntity e = new ResourceEntity();
        e.setId(id);
        e.setType("PhysicalDevice");
        e.setName("Optical Network Terminal (ONT)");
        e.setPartNumber("ONT-3200");
        e.setSerialNumber(serialNumber);
        e.setManufacturer("Nokia");
        e.setModelNumber("DJE-2425G");
        e.setOperator("AcmeTelco");
        e.setCategory("ONT");
        e.setEquipmentType("GPON-ONT");
        e.setMacId(macId);
        e.setAssetTag("AST-" + id);
        return e;
    }
}
