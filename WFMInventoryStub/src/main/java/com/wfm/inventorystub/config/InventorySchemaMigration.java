package com.wfm.inventorystub.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

/**
 * Applies every {@code db/migration/V*.sql} script after Hibernate has created or updated the
 * device schema. The material-inventory script drops the retired roof-leak tables and creates
 * {@code mi_*} tables. Catalog rows are inserted separately and skip material ids that already exist.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InventorySchemaMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InventorySchemaMigration.class);
    private static final String PATTERN = "classpath:db/migration/V*.sql";

    private final JdbcTemplate jdbc;

    public InventorySchemaMigration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Resource[] scripts = new PathMatchingResourcePatternResolver().getResources(PATTERN);
        Arrays.sort(scripts, Comparator.comparing(resource -> resource.getFilename() == null
                ? ""
                : resource.getFilename()));
        for (Resource script : scripts) {
            apply(script);
        }
    }

    private void apply(Resource script) throws IOException {
        String sql = StreamUtils.copyToString(script.getInputStream(), StandardCharsets.UTF_8);
        int applied = 0;
        for (String raw : sql.split(";")) {
            String statement = stripComments(raw).trim();
            if (statement.isEmpty()) {
                continue;
            }
            jdbc.execute(statement);
            applied++;
        }
        log.info("Applied {} statement(s) from {}", applied, script.getFilename());
    }

    private static String stripComments(String sql) {
        StringBuilder kept = new StringBuilder();
        for (String line : sql.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("--")) {
                continue;
            }
            kept.append(line).append('\n');
        }
        return kept.toString();
    }
}
