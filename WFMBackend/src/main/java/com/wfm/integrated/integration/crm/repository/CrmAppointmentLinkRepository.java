package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.crm.domain.CrmAppointmentLinkDocument;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class CrmAppointmentLinkRepository {

    private final CrmAppointmentLinkSpringRepository jpa;

    public CrmAppointmentLinkRepository(CrmAppointmentLinkSpringRepository jpa) {
        this.jpa = jpa;
    }

    public CrmAppointmentLinkDocument save(CrmAppointmentLinkDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        if (doc.getCreatedAt() == null) {
            doc.setCreatedAt(Instant.now());
        }
        return jpa.save(doc);
    }

    public Optional<CrmAppointmentLinkDocument> findByAppointmentId(String appointmentId) {
        return jpa.findByAppointmentId(appointmentId);
    }

    public Optional<CrmAppointmentLinkDocument> findByExternalId(String externalId) {
        return jpa.findByExternalId(externalId);
    }

    public Optional<CrmAppointmentLinkDocument> findByCrmOrderId(String crmOrderId) {
        return jpa.findByCrmOrderId(crmOrderId);
    }

    public List<CrmAppointmentLinkDocument> findAll() {
        return jpa.findAllByOrderByCreatedAtDesc();
    }
}
