package com.wfm.integrated.seed;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class DatabaseSeedRunnerTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private SeedProperties seedProperties;

    @Mock
    private OperationalSeedService operationalSeedService;

    @InjectMocks
    private DatabaseSeedRunner databaseSeedRunner;

    @Test
    void run_pingsDatabaseAndSeeds() {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        when(seedProperties.force()).thenReturn(false);
        when(seedProperties.skipIfPopulated()).thenReturn(true);
        when(seedProperties.dataset()).thenReturn("All");

        assertThatCode(() -> databaseSeedRunner.run(null)).doesNotThrowAnyException();

        verify(jdbcTemplate).queryForObject("SELECT 1", Integer.class);
        verify(operationalSeedService).seedIfNeeded();
    }
}
