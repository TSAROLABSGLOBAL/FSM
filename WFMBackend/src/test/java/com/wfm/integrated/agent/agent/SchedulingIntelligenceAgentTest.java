package com.wfm.integrated.agent.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.agent.config.AiProperties;
import com.wfm.integrated.agent.tool.SchedulingCandidateService;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SchedulingIntelligenceAgentTest {

    @Test
    void recommendForAppointment_ruleBasedFallback() {
        AiProperties props =
                new AiProperties(
                        true,
                        AiProperties.AiMode.RECOMMEND,
                        new AiProperties.OpenAi("", "gpt-4o-mini"),
                        new AiProperties.SchedulingAgent(5, 0.65),
                        new AiProperties.Shadow(false));
        SchedulingIntelligenceAgent agent =
                new SchedulingIntelligenceAgent(props, new ObjectMapper(), null);

        AppointmentDocument appt = new AppointmentDocument();
        appt.setId("appt-1");
        appt.setServiceLocation(Map.of("lat", 41.9, "lon", -87.65));
        appt.setWindow(Map.of("start", "2026-06-01T10:00:00Z", "end", "2026-06-01T14:00:00Z"));
        appt.setRequiredSkills(List.of("fiber"));
        appt.setDurationMinutes(60);

        SchedulingConfigDocument cfg = new SchedulingConfigDocument();
        Map<String, Object> tech = new HashMap<>();
        tech.put("id", "tech-1");
        tech.put("name", "Tech One");
        tech.put("skills", List.of("fiber"));
        tech.put("location", Map.of("lat", 41.91, "lon", -87.66));
        tech.put("currentUtilizationPct", 0.1);
        tech.put("calendar", List.of());

        SchedulingCandidateService.AppointmentContext ctx =
                new SchedulingCandidateService.AppointmentContext(appt, cfg, List.of(tech), List.of());

        var recs = agent.recommendForAppointment(ctx);
        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).technicianId()).isEqualTo("tech-1");
        assertThat(recs.get(0).source()).isEqualTo("HEURISTIC");
        assertThat(recs.get(0).rationale()).contains("skill");
    }
}
