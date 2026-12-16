package com.wfm.integrated.integration.planning;

import com.wfm.integrated.config.PlanningIntegrationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls the local SharePoint stand-in folder for {@code _approved} planning documents. */
@Component
public class SharePointPlanningIngestScheduler {

    private static final Logger log = LoggerFactory.getLogger(SharePointPlanningIngestScheduler.class);

    private final PlanningIntegrationProperties properties;
    private final SharePointPlanningIngestService ingestService;

    public SharePointPlanningIngestScheduler(
            PlanningIntegrationProperties properties, SharePointPlanningIngestService ingestService) {
        this.properties = properties;
        this.ingestService = ingestService;
    }

    @Scheduled(fixedDelayString = "${wfm.integration.planning.sharepoint-ingest.poll-interval-ms:30000}")
    public void pollSharePointFolder() {
        if (!properties.sharepointIngestEnabled()) {
            return;
        }
        int count = ingestService.pollLocalSharePointFolder();
        if (count > 0) {
            log.info("SharePoint planning ingest poll registered {} approved document(s)", count);
        }
    }
}
