package com.wfm.integrated.agent.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.agent.config.AiProperties;
import com.wfm.integrated.agent.scoring.EnhancedSchedulingScorer;
import com.wfm.integrated.agent.tool.SchedulingCandidateService;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.service.SchedulingScoring;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

@Component
public class SchedulingIntelligenceAgent {

    private static final Logger log = LoggerFactory.getLogger(SchedulingIntelligenceAgent.class);

    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;
    private final Optional<ChatModel> chatModel;

    public SchedulingIntelligenceAgent(
            AiProperties aiProperties,
            ObjectMapper objectMapper,
            @Autowired(required = false) ChatModel chatModel) {
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
        this.chatModel = Optional.ofNullable(chatModel);
    }

    public List<AgentRecommendation> recommendForAppointment(SchedulingCandidateService.AppointmentContext ctx) {
        AppointmentDocument appt = ctx.appointment();
        SchedulingConfigDocument cfg = ctx.config();
        return rankCandidates(
                ctx.candidates(),
                appt.getServiceLocation(),
                appt.getRequiredSkills(),
                cfg.getWeights(),
                cfg.getAvgSpeedKmh(),
                "medium",
                appt.getId());
    }

    public List<AgentRecommendation> recommendForTask(SchedulingCandidateService.TaskContext ctx) {
        return rankCandidates(
                ctx.candidates(),
                ctx.serviceLocation(),
                ctx.requiredSkills(),
                Map.of("skill", 0.5, "travel", 0.3, "workload", 0.2),
                SchedulingScoring.DEFAULT_AVG_SPEED_KMH,
                ctx.task().getPriority(),
                ctx.task().getId());
    }

    private List<AgentRecommendation> rankCandidates(
            List<Map<String, Object>> candidates,
            Map<String, Object> location,
            List<String> skills,
            Map<String, Double> weights,
            double avgSpeedKmh,
            String slaPriority,
            String entityId) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        int max = Math.min(aiProperties.schedulingAgent().maxCandidates(), candidates.size());
        List<ScoredCandidate> scored = new ArrayList<>();
        for (Map<String, Object> tech : candidates) {
            EnhancedSchedulingScorer.EnhancedScoreResult result =
                    EnhancedSchedulingScorer.calculate(
                            tech, location, skills, weights, avgSpeedKmh, slaPriority);
            String techId = String.valueOf(tech.get("id"));
            String name = String.valueOf(tech.getOrDefault("name", techId));
            double confidence = EnhancedSchedulingScorer.confidenceFromScore(result.finalScore());
            String rationale = EnhancedSchedulingScorer.buildRationale(name, result, result.base().etaMinutes());
            scored.add(new ScoredCandidate(techId, name, result, confidence, rationale));
        }
        scored.sort(Comparator.comparingDouble((ScoredCandidate s) -> s.result.finalScore()).reversed());
        List<ScoredCandidate> top = scored.subList(0, Math.min(max, scored.size()));

        if (chatModel.isPresent()) {
            try {
                List<AgentRecommendation> llm = tryLlmRanking(top, entityId, location, skills);
                if (!llm.isEmpty()) {
                    return llm;
                }
            } catch (Exception ex) {
                log.warn("LLM scheduling ranking failed, using rule-based fallback: {}", ex.getMessage());
            }
        }
        return toRecommendations(top, "HEURISTIC");
    }

    private List<AgentRecommendation> tryLlmRanking(
            List<ScoredCandidate> scored, String entityId, Map<String, Object> location, List<String> skills)
            throws IOException {
        String systemPrompt =
                StreamUtils.copyToString(
                        new ClassPathResource("prompts/scheduling-agent-system.txt").getInputStream(),
                        StandardCharsets.UTF_8);
        List<Map<String, Object>> candidatePayload =
                scored.stream()
                        .map(
                                s ->
                                        Map.<String, Object>of(
                                                "technicianId", s.technicianId,
                                                "name", s.name,
                                                "score", s.result.finalScore(),
                                                "etaMinutes", s.result.base().etaMinutes()))
                        .toList();
        String userMessage =
                objectMapper.writeValueAsString(
                        Map.of(
                                "entityId", entityId,
                                "requiredSkills", skills != null ? skills : List.of(),
                                "serviceLocation", location,
                                "candidates", candidatePayload));
        String response =
                chatModel
                        .get()
                        .call(new Prompt(systemPrompt + "\n\nContext:\n" + userMessage))
                        .getResult()
                        .getOutput()
                        .getText();
        if (response == null) {
            return List.of();
        }
        String json = extractJson(response);
        Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<>() {});
        Object recs = parsed.get("recommendations");
        if (!(recs instanceof List<?> list)) {
            return List.of();
        }
        Set<String> validIds =
                scored.stream().map(ScoredCandidate::technicianId).collect(Collectors.toSet());
        List<AgentRecommendation> out = new ArrayList<>();
        int rank = 1;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> raw)) {
                continue;
            }
            String techId = String.valueOf(raw.get("technicianId"));
            if (!validIds.contains(techId)) {
                continue;
            }
            ScoredCandidate match =
                    scored.stream().filter(s -> s.technicianId.equals(techId)).findFirst().orElse(null);
            if (match == null) {
                continue;
            }
            double confidence =
                    raw.get("confidence") instanceof Number n
                            ? n.doubleValue()
                            : match.confidence;
            String rationale =
                    raw.get("rationale") != null ? String.valueOf(raw.get("rationale")) : match.rationale;
            out.add(buildRecommendation(match, rank++, confidence, rationale, "AI"));
        }
        return out.isEmpty() ? List.of() : out;
    }

    private static String extractJson(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }

    private List<AgentRecommendation> toRecommendations(List<ScoredCandidate> scored, String source) {
        List<AgentRecommendation> out = new ArrayList<>();
        int rank = 1;
        for (ScoredCandidate s : scored) {
            out.add(buildRecommendation(s, rank++, s.confidence, s.rationale, source));
        }
        return out;
    }

    private AgentRecommendation buildRecommendation(
            ScoredCandidate s, int rank, double confidence, String rationale, String source) {
        Map<String, Object> breakdown =
                Map.of(
                        "skillMatch", s.result.base().skillMatch(),
                        "travelScore", s.result.base().travelScore(),
                        "workloadScore", s.result.base().workloadScore(),
                        "slaScore", s.result.slaScore());
        return new AgentRecommendation(
                s.technicianId,
                s.name,
                rank,
                confidence,
                s.result.finalScore(),
                rationale,
                breakdown,
                s.result.factors(),
                source);
    }

    public record AgentRecommendation(
            String technicianId,
            String technicianName,
            int rank,
            double confidence,
            double score,
            String rationale,
            Map<String, Object> scoreBreakdown,
            List<String> factors,
            String source) {}

    private record ScoredCandidate(
            String technicianId,
            String name,
            EnhancedSchedulingScorer.EnhancedScoreResult result,
            double confidence,
            String rationale) {}
}
