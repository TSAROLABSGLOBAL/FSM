package com.wfm.integrated.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "wfm.integration.crm")
public record CrmIntegrationProperties(
        String callbackUrl,
        boolean enabled,
        String callbackApiKey,
        String appointmentCallbackUrl,
        String troubleTicketCallbackUrl,
        /** When true, outbound WO callbacks include {@code workOrder.extensions} enrichment. */
        @DefaultValue("true") boolean enrichmentEnabled,
        /**
         * CRM vendor label in extensions ({@code generic} default). {@code siebel} is a config
         * alias only — same HTTP callback adapter, no proprietary stack.
         */
        @DefaultValue("generic") String vendor) {}
