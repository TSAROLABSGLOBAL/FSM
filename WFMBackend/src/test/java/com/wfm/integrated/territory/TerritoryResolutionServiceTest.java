package com.wfm.integrated.territory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@ExtendWith(MockitoExtension.class)
class TerritoryResolutionServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private TerritoryResolutionService service;

    @BeforeEach
    void setUp() {
        service = new TerritoryResolutionService(jdbcTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolve_chicagoPoint_returnsHierarchy() {
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq("default"), anyDouble(), anyDouble()))
                .thenReturn(List.of("US"))
                .thenReturn(List.of("IL"))
                .thenReturn(List.of("Chicago"))
                .thenReturn(List.of("CHI-SOUTH"))
                .thenReturn(List.of("CHI-SW"));

        var resolved = service.resolve("default", 41.878876, -87.635915);

        assertThat(resolved).isPresent();
        assertThat(resolved.get().countryCode()).isEqualTo("US");
        assertThat(resolved.get().stateCode()).isEqualTo("IL");
        assertThat(resolved.get().cityName()).isEqualTo("Chicago");
        assertThat(resolved.get().branchCode()).isEqualTo("CHI-SOUTH");
        assertThat(resolved.get().areaCode()).isEqualTo("CHI-SW");
        assertThat(resolved.get().regionCode()).isEqualTo("US-IL");
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolve_noMatch_returnsEmpty() {
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), anyString(), anyDouble(), anyDouble()))
                .thenReturn(List.of());

        assertThat(service.resolve("default", 0.0, 0.0)).isEmpty();
    }
}
