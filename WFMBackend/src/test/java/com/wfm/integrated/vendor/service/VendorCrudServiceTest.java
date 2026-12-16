package com.wfm.integrated.vendor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.domain.VendorDocument;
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
class VendorCrudServiceTest {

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
    void createVendor_persistsAndReturnsCounts() {
        VendorDocument saved = new VendorDocument();
        saved.setId("v1");
        saved.setName("Acme");
        saved.setContactEmail("a@acme.com");
        when(vendorRepository.save(any())).thenReturn(saved);

        Map<String, Object> result =
                vendorService.createVendor(
                        Map.of(
                                "name", "Acme",
                                "contact_email", "a@acme.com",
                                "tenant_id", "default"));

        assertThat(result.get("id")).isEqualTo("v1");
        assertThat(result.get("technician_count")).isEqualTo(0);
    }

    @Test
    void getVendor_notFound() {
        when(vendorRepository.findById("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> vendorService.getVendor("missing"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createTechnician_incrementsVendorCount() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("t1");
        tech.setVendorId("v1");
        when(technicianRepository.save(any())).thenReturn(tech);

        Map<String, Object> result =
                vendorService.createTechnician(
                        Map.of("name", "Tech", "email", "t@wfm.com", "vendor_id", "v1", "tenant_id", "default"));

        assertThat(result.get("id")).isEqualTo("t1");
        verify(vendorRepository).incrementTechnicianCount("v1", 1);
    }

    @Test
    void listTechniciansByVendor() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("t1");
        when(technicianRepository.findByVendorId("v1")).thenReturn(List.of(tech));

        assertThat(vendorService.listTechniciansByVendor("v1")).hasSize(1);
    }
}
