package com.wfm.integrated.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.order.repository.OrderSpringRepository;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import com.wfm.integrated.vendor.repository.TechnicianSpringRepository;
import com.wfm.integrated.vendor.repository.VendorSpringRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class PostgresMigrationIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private OperationalSeedService operationalSeedService;

    @Autowired
    private VendorSpringRepository vendorRepository;

    @Autowired
    private TechnicianSpringRepository technicianRepository;

    @Autowired
    private OrderSpringRepository orderRepository;

    @Autowired
    private ProcessInstanceRepository processInstanceRepository;

    @Autowired
    private TaskInstanceRepository taskInstanceRepository;

    @Test
    void runSeed_populatesPostgresTables() {
        operationalSeedService.runSeed();

        assertThat(vendorRepository.count()).isEqualTo(2);
        assertThat(technicianRepository.count()).isEqualTo(6);
        assertThat(orderRepository.count()).isEqualTo(10);
        assertThat(processInstanceRepository.count()).isEqualTo(10);
        assertThat(taskInstanceRepository.count()).isPositive();
    }
}
