# AI Use Case Analysis — Agentic FSM Roadmap

> Maps [AIUsecase.txt](../prompts/AIUsecase.txt) to phased delivery. Aligns with [agentic-fsm.md](../prompts/agentic-fsm.md) and [ARCHITECTURE.md](../architecture/ARCHITECTURE.md).

## Primary use case (Phase 1–2 focus)

**Intelligent scheduling and dispatch optimization** — ML and AI agents optimize technician dispatch, scheduling, route planning, and dynamic rescheduling using skills, location, workload, SLA priority, and historical performance. **Phase 1–2 delivers** read-only AI recommendations with human approval on top of existing `SchedulingScoring` and `smartAutoAssign`.

---

## Use case catalog

| Use case | Phase | Value to product | Dependencies |
|----------|-------|------------------|--------------|
| **Intelligent Scheduling & Route Optimization** | 2 (scheduling), 3 (routes) | Core dispatch ROI: fewer SLA breaches, less drive time, higher first-time completion | Scheduling agent, telemetry, Phase 3 maps/traffic APIs |
| **Autonomous Incident Ticket Processing** | 2–3 | Faster time-to-assign on ingest; fewer dispatcher touches | Ingest orchestrator hook, incident agent, BPMN escalation |
| **Dynamic Capacity Planning & Re-Optimization** | 3–4 | Handles cancellations, delays, and emergencies without manual replanning | Event bus, route agent, real-time GPS stream |
| **Multi-Agent Workflow Orchestration** | 4 | End-to-end automation across scheduling, inventory, notifications, closure | Kafka/Temporal, tool registry, multiple domain agents |
| **Conversational On-Site Technician Assistant** | 3–4 | Faster troubleshooting; mobile differentiator | Mobile voice, offline cache, RAG on KB |
| **Predictive Maintenance** | 3+ | Shift from reactive to proactive field work | IoT/sensor feeds, failure models |
| **Proactive Issue Detection & Autonomous Field Response** | 3–4 | Auto-ticket from network anomalies | NMS integration, incident agent |
| **Predictive Demand Forecasting** | 3+ | Staffing and inventory planning | Historical demand features, external signals |
| **Computer Vision for Infrastructure Inspections** | 4+ | Quality assurance on telecom assets | Image pipeline, CV models |
| **Generative AI for Documentation** | 2+ | Less admin burden on close-out summaries | GenAI on task notes, PII controls |
| **Real-Time Remote Assist** | 3+ | Expert escalation without extra truck roll | Video/streaming, anomaly models |

---

## Phase alignment

### Phase 1 — Foundation (this release)
- AI telemetry (`scheduling_telemetry`)
- Decision audit (`ai_decision_log`)
- In-process domain events
- Feature flags (`wfm.ai.mode`: OFF | SHADOW | RECOMMEND)
- Observability (structured logs, health indicator)

### Phase 2 — Read-only recommendations (this release)
- Scheduling Intelligence Agent (Spring AI + rule fallback)
- Dispatcher UI: confidence, rationale, approve/reject
- Shadow mode comparison vs heuristics
- Human-in-the-loop before assign

### Phase 3 — Semi-autonomous
- Route optimization agent (traffic, weather)
- Semi-autonomous scheduling (approved auto-apply)
- Task dispatch recommendations on ingest
- Optional Kafka migration

### Phase 4 — Fully agentic
- Autonomous rescheduling within policy guardrails
- Multi-agent orchestration
- Self-learning feedback loops (RL / retraining)

---

## Success metrics (Phase 1–2)

| Metric | Target |
|--------|--------|
| Recommendation latency (p95) | &lt; 3s rule-based, &lt; 8s with LLM |
| Shadow agreement with heuristic top-1 | Baseline for model tuning |
| Dispatcher approval rate | &gt; 60% on pilot |
| SLA breach reduction | Measure after RECOMMEND rollout |
