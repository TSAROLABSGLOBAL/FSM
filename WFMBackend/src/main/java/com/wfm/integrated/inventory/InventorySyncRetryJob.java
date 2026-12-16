package com.wfm.integrated.inventory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodically retries failed inventory consume/return syncs. */
@Component
@ConditionalOnProperty(
        prefix = "wfm.integration.inventory",
        name = "retry-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class InventorySyncRetryJob {

    private static final Logger log = LoggerFactory.getLogger(InventorySyncRetryJob.class);

    private final AssetInventorySyncService syncService;
    private final com.wfm.integrated.config.InventoryIntegrationProperties properties;

    public InventorySyncRetryJob(
            AssetInventorySyncService syncService,
            com.wfm.integrated.config.InventoryIntegrationProperties properties) {
        this.syncService = syncService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${wfm.integration.inventory.retry-interval-ms:300000}")
    public void retryFailed() {
        if (!properties.isEnabled()) {
            return;
        }
        int n = syncService.retryFailedReservations(20);
        if (n > 0) {
            log.info("Inventory sync retry job attempted {} failed reservation(s)", n);
        }
    }
}
