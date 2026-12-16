package com.wfm.integrated.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.LeadRepository;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import com.wfm.integrated.vendor.repository.VendorRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VendorServiceTest {

    @Mock
    private VendorRepository vendorRepository;

    @Mock
    private TechnicianRepository technicianRepository;

    @Mock
    private LeadRepository leadRepository;

    private VendorService vendorService;

    @BeforeEach
    void setUp() {
        vendorService = new VendorService(vendorRepository, technicianRepository, leadRepository);
    }

    @Test
    void findAvailableTechnicians_returnsActiveWithCapacity() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setStatus("active");
        tech.setCurrentTaskCount(0);
        tech.setMaxConcurrentTasks(3);
        tech.setSkills(List.of("Installation"));
        when(technicianRepository.findActiveBySkills(List.of("Installation"))).thenReturn(List.of(tech));

        List<Map<String, Object>> result =
                vendorService.findAvailableTechnicians(Map.of("skills", List.of("Installation")));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).get("id")).isEqualTo("tech-1");
    }

    @Test
    void findAvailableTechnicians_filtersByRadiusKm() {
        TechnicianDocument near = new TechnicianDocument();
        near.setId("tech-near");
        near.setStatus("active");
        near.setCurrentTaskCount(0);
        near.setMaxConcurrentTasks(3);
        near.setSkills(List.of("Fiber"));
        near.setLocation(Map.of("lat", 41.885, "lng", -87.635));

        TechnicianDocument far = new TechnicianDocument();
        far.setId("tech-far");
        far.setStatus("active");
        far.setCurrentTaskCount(0);
        far.setMaxConcurrentTasks(3);
        far.setSkills(List.of("Fiber"));
        far.setLocation(Map.of("lat", 41.70, "lng", -87.40));

        when(technicianRepository.findActiveBySkills(List.of("Fiber"))).thenReturn(List.of(near, far));

        List<Map<String, Object>> result =
                vendorService.findAvailableTechnicians(
                        Map.of("skills", List.of("Fiber"), "lat", 41.8781, "lng", -87.6298, "radius_km", 12.0));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).get("id")).isEqualTo("tech-near");
    }

    @Test
    void assignTask_incrementsCount() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setCurrentTaskCount(1);
        tech.setMaxConcurrentTasks(3);
        when(technicianRepository.findById("tech-1")).thenReturn(Optional.of(tech));
        when(technicianRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        vendorService.assignTask("task-1", "tech-1");

        assertThat(tech.getCurrentTaskCount()).isEqualTo(2);
        verify(technicianRepository).save(tech);
    }
}
