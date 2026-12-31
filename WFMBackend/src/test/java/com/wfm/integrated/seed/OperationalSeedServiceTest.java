package com.wfm.integrated.seed;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.order.repository.OrderSpringRepository;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduler.repository.JobSpringRepository;
import com.wfm.integrated.seed.domain.ProcessRuleSpringRepository;
import com.wfm.integrated.vendor.repository.LeadSpringRepository;
import com.wfm.integrated.vendor.repository.TechnicianSpringRepository;
import com.wfm.integrated.vendor.repository.VendorSpringRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class OperationalSeedServiceTest {

    @Mock
    private OrderSpringRepository orderRepository;

    @Mock
    private ProcessInstanceRepository processInstanceRepository;

    @Mock
    private TaskInstanceRepository taskInstanceRepository;

    @Mock
    private VendorSpringRepository vendorRepository;

    @Mock
    private TechnicianSpringRepository technicianRepository;

    @Mock
    private LeadSpringRepository leadRepository;

    @Mock
    private JobSpringRepository jobRepository;

    @Mock
    private ProcessRuleSpringRepository processRuleRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void seedIfNeeded_skipsWhenPopulated() {
        when(orderRepository.count()).thenReturn(3L);
        SeedProperties props = new SeedProperties(false, true, "tech123", "docs/out.csv", false, "All");
        OperationalSeedService service = new OperationalSeedService(
                orderRepository,
                processInstanceRepository,
                taskInstanceRepository,
                vendorRepository,
                technicianRepository,
                leadRepository,
                jobRepository,
                processRuleRepository,
                props,
                jdbcTemplate);
        service.seedIfNeeded();
        verify(orderRepository, never()).deleteAllInBatch();
    }

    @Test
    void runSeed_persistsDocuments() {
        when(orderRepository.count()).thenReturn(0L);
        when(vendorRepository.save(any())).thenAnswer(inv -> {
            var v = inv.getArgument(0, com.wfm.integrated.vendor.domain.VendorDocument.class);
            if (v.getId() == null) {
                v.setId("vendor-test-id");
            }
            return v;
        });
        when(technicianRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SeedProperties props = new SeedProperties(true, true, "tech123", "target/test-credentials.csv", false, "All");
        OperationalSeedService service = new OperationalSeedService(
                orderRepository,
                processInstanceRepository,
                taskInstanceRepository,
                vendorRepository,
                technicianRepository,
                leadRepository,
                jobRepository,
                processRuleRepository,
                props,
                jdbcTemplate);
        service.runSeed();

        verify(orderRepository).deleteAllInBatch();
        verify(orderRepository, times(OperationalSeedData.orderCount())).save(any());
        verify(vendorRepository, atLeastOnce()).save(any());
    }

    @Test
    void runSeed_telecomDataset_persistsTelecomOrders() {
        when(orderRepository.count()).thenReturn(0L);
        when(vendorRepository.save(any())).thenAnswer(inv -> {
            var v = inv.getArgument(0, com.wfm.integrated.vendor.domain.VendorDocument.class);
            if (v.getId() == null) {
                v.setId("vendor-test-id");
            }
            return v;
        });
        when(technicianRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SeedProperties props =
                new SeedProperties(true, true, "tech123", "target/test-credentials-telecom.csv", false, "Telecom");
        OperationalSeedService service = new OperationalSeedService(
                orderRepository,
                processInstanceRepository,
                taskInstanceRepository,
                vendorRepository,
                technicianRepository,
                leadRepository,
                jobRepository,
                processRuleRepository,
                props,
                jdbcTemplate);
        service.runSeed();

        verify(orderRepository).deleteAllInBatch();
        verify(orderRepository, times(TelecomSeedData.orderCount())).save(any());
        verify(vendorRepository, atLeastOnce()).save(any());
    }
}
