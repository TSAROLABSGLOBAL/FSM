package com.wfm.integrated.integration.crm.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "crm_work_order_links")
public class CrmWorkOrderLinkDocument {

    @Id
    private String id;

    @Column(name = "crm_order_id")
    private String crmOrderId;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "tmf_external_id")
    private String tmfExternalId;

    @Column(name = "created_at")
    private Instant createdAt;
}
