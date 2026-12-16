# HLD — Agent orchestration (Phase 1–2)

## Components

| Component | Responsibility |
|-----------|----------------|
| `SchedulingIntelligenceAgent` | Rank candidates; LLM or rule fallback |
| `AgentOrchestrationService` | Batch persistence, shadow, telemetry |
| `RecommendationApprovalService` | Human approve → existing assign APIs |
| `AiDecisionLogService` | Immutable audit |

## Feature flags

| `wfm.ai.mode` | Behavior |
|---------------|----------|
| `OFF` | No agent execution |
| `SHADOW` | Async compare + audit only |
| `RECOMMEND` | API + UI recommendations |

## Events (in-process)

- `AgentRecommendationGeneratedEvent` — after batch save
- Shadow hooks from `SchedulingService` / `ProcessService`

## Phase 3 Kafka mapping (planned)

| In-process | Future topic |
|------------|--------------|
| Recommendation generated | `ai-recommendation-generated` |
| Schedule optimized | `schedule-optimized` |
