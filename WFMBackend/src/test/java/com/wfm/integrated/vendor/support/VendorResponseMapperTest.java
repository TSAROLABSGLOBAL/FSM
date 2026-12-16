package com.wfm.integrated.vendor.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vendor.domain.LeadDocument;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.domain.VendorDocument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VendorResponseMapperTest {

    @Test
    void toTechnicianMap_mapsEntityFields() {
        TechnicianDocument doc = new TechnicianDocument();
        doc.setId("usr_tech_001");
        doc.setName("Mike Torres");
        doc.setEmail("tech@wfm.com");
        doc.setSkills(List.of("fiber", "install"));
        doc.setExperienceYears(5);
        doc.setAvailability(Map.of("type", "full-time"));
        doc.setStatus("active");
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        doc.setUpdatedAt(Instant.parse("2026-01-02T00:00:00Z"));

        Map<String, Object> mapped = VendorResponseMapper.toTechnicianMap(doc);

        assertThat(mapped.get("id")).isEqualTo("usr_tech_001");
        assertThat(mapped.get("experience_years")).isEqualTo(5);
        assertThat(mapped.get("skills")).asList().containsExactly("fiber", "install");
    }

    @Test
    void toVendorMap_mapsEntityFields() {
        VendorDocument v = new VendorDocument();
        v.setId("vnd-1");
        v.setTenantId("default");
        v.setName("Acme Telecom");
        v.setContactEmail("ops@acme.com");
        v.setStatus("active");
        v.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        v.setUpdatedAt(Instant.parse("2026-02-01T00:00:00Z"));

        Map<String, Object> mapped = VendorResponseMapper.toVendorMap(v, 5, 2);

        assertThat(mapped.get("id")).isEqualTo("vnd-1");
        assertThat(mapped.get("name")).isEqualTo("Acme Telecom");
        assertThat(mapped.get("technician_count")).isEqualTo(5);
        assertThat(mapped.get("lead_count")).isEqualTo(2);
        assertThat(mapped.get("contact_email")).isEqualTo("ops@acme.com");
    }

    @Test
    void toLeadMap_mapsEntityFields() {
        LeadDocument l = new LeadDocument();
        l.setId("lead-1");
        l.setTenantId("default");
        l.setName("Lead Alice");
        l.setEmail("alice@wfm.com");
        l.setVendorId("vnd-1");
        l.setStatus("active");

        Map<String, Object> mapped = VendorResponseMapper.toLeadMap(l);

        assertThat(mapped.get("id")).isEqualTo("lead-1");
        assertThat(mapped.get("name")).isEqualTo("Lead Alice");
        assertThat(mapped.get("email")).isEqualTo("alice@wfm.com");
        assertThat(mapped.get("vendor_id")).isEqualTo("vnd-1");
        assertThat(mapped.get("status")).isEqualTo("active");
    }
}
