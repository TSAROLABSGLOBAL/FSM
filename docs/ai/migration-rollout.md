# Migration & rollout — Phase 1–2

## Database

Flyway `V2__ai_agent_foundation.sql` adds `ai_decision_log`, `ai_recommendations`, `scheduling_telemetry`.

## Rollout steps

1. Deploy backend with `WFM_AI_MODE=SHADOW`.
2. Monitor `ai_decision_log` for heuristic vs agent deltas.
3. Enable `RECOMMEND` for pilot tenant.
4. Train dispatchers on approve flow in WFMApp scheduling UI.

## Rollback

Set `WFM_AI_MODE=OFF` — heuristic assign paths unchanged; no data migration rollback required.

## Environment

```bash
WFM_AI_ENABLED=true
WFM_AI_MODE=RECOMMEND
OPENAI_API_KEY=          # optional; rule-based fallback if empty
OPENAI_MODEL=gpt-4o-mini
NEXT_PUBLIC_WFM_AI_MODE=RECOMMEND
```
