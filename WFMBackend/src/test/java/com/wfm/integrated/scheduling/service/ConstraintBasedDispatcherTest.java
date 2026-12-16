package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConstraintBasedDispatcherTest {

    @Mock TechnicianRepository technicianRepository;
    @Mock SchedulingConfigRepository configRepository;
    @Mock TaskInstanceRepository taskInstanceRepository;

    ConstraintBasedDispatcher dispatcher;

    private static final Instant NOW = Instant.parse("2026-06-13T10:00:00Z");
    private static final Instant WINDOW_START = NOW;
    private static final Instant WINDOW_END = NOW.plusSeconds(3600);

    @BeforeEach
    void setUp() {
        dispatcher = new ConstraintBasedDispatcher(technicianRepository, configRepository, taskInstanceRepository);
        SchedulingConfigDocument config = new SchedulingConfigDocument();
        config.setWeights(Map.of("skill", 0.5, "travel", 0.3, "workload", 0.2));
        config.setAvgSpeedKmh(40.0);
        when(configRepository.getOrDefault()).thenReturn(config);
        // These stubs are default safety nets; not all test paths reach them (lenient avoids UnnecessaryStubbingException)
        lenient().when(taskInstanceRepository.findByTenantIdAndAssignedTechnicianId(anyString(), anyString()))
                .thenReturn(List.of());
        lenient().when(technicianRepository.calendarFor(anyString())).thenReturn(List.of());
    }

    @Test
    void rankCandidates_emptyPool_returnsEmptyList() {
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of());

        List<DispatchCandidate> result = dispatcher.rankCandidates(makeRequest(List.of("Fiber"), null));

        assertThat(result).isEmpty();
    }

    @Test
    void rankCandidates_skillMismatch_rejected() {
        TechnicianDocument tech = activeTech("t1", List.of("Plumbing"), 37.77, -122.42, 0, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));

        List<DispatchCandidate> result = dispatcher.rankCandidates(makeRequest(List.of("Fiber"), null));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).constraintsPassed()).isFalse();
        assertThat(result.get(0).rejectionReason()).isEqualTo("skills_incomplete");
    }

    @Test
    void rankCandidates_atCapacity_rejected() {
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 37.77, -122.42, 3, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));

        List<DispatchCandidate> result = dispatcher.rankCandidates(makeRequest(List.of("Fiber"), null));

        assertThat(result.get(0).constraintsPassed()).isFalse();
        assertThat(result.get(0).rejectionReason()).isEqualTo("at_capacity");
    }

    @Test
    void rankCandidates_outOfRadius_rejected() {
        // Technician is ~559 km away (SF → LA)
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 34.05, -118.24, 0, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));

        DispatchRequest req = new DispatchRequest(
                List.of("Fiber"),
                Map.of("lat", 37.77, "lon", -122.42),
                WINDOW_START, WINDOW_END, 60, "medium", "tenant1", 12.0, null);

        List<DispatchCandidate> result = dispatcher.rankCandidates(req);

        assertThat(result.get(0).constraintsPassed()).isFalse();
        assertThat(result.get(0).rejectionReason()).isEqualTo("out_of_radius");
    }

    @Test
    void rankCandidates_calendarConflict_rejected() {
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 37.77, -122.42, 0, 3);
        // Calendar entry overlapping the request window
        Map<String, Object> block = Map.of(
                "start", WINDOW_START.minusSeconds(600).toString(),
                "end", WINDOW_START.plusSeconds(1800).toString());
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("t1")).thenReturn(List.of(block));

        List<DispatchCandidate> result = dispatcher.rankCandidates(makeRequest(List.of("Fiber"), null));

        assertThat(result.get(0).constraintsPassed()).isFalse();
        assertThat(result.get(0).rejectionReason()).isEqualTo("calendar_conflict");
    }

    @Test
    void rankCandidates_inMemoryBookingBlocks_rejectsConflict() {
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 37.77, -122.42, 0, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));
        // Inject in-memory booking for t1 overlapping the window
        Map<String, Object> syntheticBlock = Map.of(
                "start", WINDOW_START.toString(),
                "end", WINDOW_END.toString());
        Map<String, List<Map<String, Object>>> inMemory = new HashMap<>();
        inMemory.put("t1", List.of(syntheticBlock));

        DispatchRequest req = new DispatchRequest(
                List.of("Fiber"),
                Map.of("lat", 37.77, "lon", -122.42),
                WINDOW_START, WINDOW_END, 60, "medium", "tenant1", 50.0, inMemory);

        List<DispatchCandidate> result = dispatcher.rankCandidates(req);

        assertThat(result.get(0).constraintsPassed()).isFalse();
        assertThat(result.get(0).rejectionReason()).isEqualTo("calendar_conflict");
    }

    @Test
    void rankCandidates_higherScoreRankedFirst() {
        // Tech A: fully available, close, half loaded → high score
        TechnicianDocument techA = activeTech("tA", List.of("Fiber"), 37.77, -122.42, 1, 3);
        // Tech B: almost at capacity → lower workload score
        TechnicianDocument techB = activeTech("tB", List.of("Fiber"), 37.77, -122.42, 2, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(techA, techB));

        List<DispatchCandidate> result = dispatcher.rankCandidates(makeRequest(List.of("Fiber"), null));

        List<DispatchCandidate> passing = result.stream().filter(DispatchCandidate::constraintsPassed).toList();
        assertThat(passing).hasSizeGreaterThanOrEqualTo(2);
        assertThat(passing.get(0).score()).isGreaterThanOrEqualTo(passing.get(1).score());
        assertThat(passing.get(0).technicianId()).isEqualTo("tA");
    }

    @Test
    void rankCandidates_travelChaining_populatesChainedMinutes() {
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 37.77, -122.42, 0, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));

        // Prior task ending before window, located 20 km away from task location
        TaskInstanceDocument priorTask = new TaskInstanceDocument();
        priorTask.setScheduledEnd(WINDOW_START.minusSeconds(1800));
        priorTask.setLocation(Map.of("lat", 37.60, "lon", -122.40)); // ~19 km away from 37.77
        when(taskInstanceRepository.findByTenantIdAndAssignedTechnicianId("tenant1", "t1"))
                .thenReturn(List.of(priorTask));

        List<DispatchCandidate> result = dispatcher.rankCandidates(makeRequest(List.of("Fiber"), null));

        assertThat(result).isNotEmpty();
        DispatchCandidate passing = result.stream().filter(DispatchCandidate::constraintsPassed).findFirst().orElseThrow();
        assertThat(passing.travelChainedMinutes()).isGreaterThan(0);
    }

    @Test
    void rankCandidates_noRequiredSkills_usesAllActiveTechnicians() {
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 37.77, -122.42, 0, 3);
        when(technicianRepository.findActive()).thenReturn(List.of(tech));

        DispatchRequest req = new DispatchRequest(
                List.of(), Map.of("lat", 37.77, "lon", -122.42),
                WINDOW_START, WINDOW_END, 60, "medium", "tenant1", 50.0, null);

        List<DispatchCandidate> result = dispatcher.rankCandidates(req);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).constraintsPassed()).isTrue();
    }

    @Test
    void rankCandidates_nearestTechnicianRankedFirst() {
        TechnicianDocument near = activeTech("t-near", List.of("Fiber"), 41.885, -87.635, 0, 3);
        TechnicianDocument far = activeTech("t-far", List.of("Fiber"), 41.70, -87.40, 0, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(far, near));

        DispatchRequest req = new DispatchRequest(
                List.of("Fiber"),
                Map.of("lat", 41.8781, "lon", -87.6298),
                WINDOW_START, WINDOW_END, 60, "medium", "tenant1", 50.0, null);

        List<DispatchCandidate> result = dispatcher.rankCandidates(req);
        List<DispatchCandidate> passing = result.stream().filter(DispatchCandidate::constraintsPassed).toList();

        assertThat(passing).hasSizeGreaterThanOrEqualTo(2);
        assertThat(passing.get(0).technicianId()).isEqualTo("t-near");
        assertThat(passing.get(0).score()).isGreaterThanOrEqualTo(passing.get(1).score());
    }

    @Test
    void rankCandidates_criticalPriority_scoresHigherThanMediumWhenSameDistance() {
        TechnicianDocument tech = activeTech("t1", List.of("Fiber"), 41.8781, -87.6298, 0, 3);
        when(technicianRepository.findActiveBySkills(anyList())).thenReturn(List.of(tech));

        DispatchRequest criticalReq = new DispatchRequest(
                List.of("Fiber"),
                Map.of("lat", 41.8781, "lon", -87.6298),
                WINDOW_START, WINDOW_END, 60, "critical", "tenant1", 50.0, null);
        DispatchRequest mediumReq = new DispatchRequest(
                List.of("Fiber"),
                Map.of("lat", 41.8781, "lon", -87.6298),
                WINDOW_START, WINDOW_END, 60, "medium", "tenant1", 50.0, null);

        double criticalScore =
                dispatcher.rankCandidates(criticalReq).get(0).score();
        double mediumScore =
                dispatcher.rankCandidates(mediumReq).get(0).score();

        assertThat(criticalScore).isGreaterThan(mediumScore);
    }

    // --- Helpers ---

    private DispatchRequest makeRequest(List<String> skills, Map<String, List<Map<String, Object>>> inMemory) {
        return new DispatchRequest(
                skills,
                Map.of("lat", 37.77, "lon", -122.42),
                WINDOW_START, WINDOW_END, 60, "medium", "tenant1", 50.0, inMemory);
    }

    private TechnicianDocument activeTech(
            String id, List<String> skills, double lat, double lon, int current, int max) {
        TechnicianDocument t = new TechnicianDocument();
        t.setId(id);
        t.setName("Tech " + id);
        t.setStatus("active");
        t.setSkills(new ArrayList<>(skills));
        t.setLocation(Map.of("lat", lat, "lng", lon));
        t.setCurrentTaskCount(current);
        t.setMaxConcurrentTasks(max);
        t.setCalendar(new ArrayList<>());
        return t;
    }
}
