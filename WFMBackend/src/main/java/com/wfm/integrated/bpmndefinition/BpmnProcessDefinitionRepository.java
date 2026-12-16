package com.wfm.integrated.bpmndefinition;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BpmnProcessDefinitionRepository
        extends JpaRepository<BpmnProcessDefinitionDocument, String> {

    List<BpmnProcessDefinitionDocument> findByTenantId(String tenantId);

    List<BpmnProcessDefinitionDocument> findByTenantIdAndStatus(String tenantId, String status);

    Optional<BpmnProcessDefinitionDocument> findFirstByTenantIdAndProcessKeyAndStatus(
            String tenantId, String processKey, String status);
}
