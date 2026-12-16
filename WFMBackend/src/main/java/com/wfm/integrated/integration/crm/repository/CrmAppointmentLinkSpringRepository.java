package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.integration.crm.domain.CrmAppointmentLinkDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface CrmAppointmentLinkSpringRepository extends JpaRepository<CrmAppointmentLinkDocument, String> {

    Optional<CrmAppointmentLinkDocument> findByAppointmentId(String appointmentId);

    Optional<CrmAppointmentLinkDocument> findByExternalId(String externalId);

    Optional<CrmAppointmentLinkDocument> findByCrmOrderId(String crmOrderId);

    List<CrmAppointmentLinkDocument> findAllByOrderByCreatedAtDesc();
}
