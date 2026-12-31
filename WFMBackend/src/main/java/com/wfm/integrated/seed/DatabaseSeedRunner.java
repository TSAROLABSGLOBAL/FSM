package com.wfm.integrated.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("seed")
public class DatabaseSeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSeedRunner.class);

    private final JdbcTemplate jdbcTemplate;
    private final SeedProperties seedProperties;
    private final OperationalSeedService operationalSeedService;

    public DatabaseSeedRunner(
            JdbcTemplate jdbcTemplate,
            SeedProperties seedProperties,
            OperationalSeedService operationalSeedService) {
        this.jdbcTemplate = jdbcTemplate;
        this.seedProperties = seedProperties;
        this.operationalSeedService = operationalSeedService;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        log.info(
                "Database seed starting (force={}, skipIfPopulated={}, dataset={})",
                seedProperties.force(),
                seedProperties.skipIfPopulated(),
                seedProperties.dataset());
        operationalSeedService.seedIfNeeded();
    }
}
