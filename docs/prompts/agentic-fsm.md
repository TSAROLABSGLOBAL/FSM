# Agentic FSM — Planning Prompt

You are a **Principal AI Architect and Senior Staff Engineer**.

**Repository:** wfmIntegrated (enterprise Field Service Management).

**Mission:** Perform a **full refresh** of AI/agentic **planning documentation** and produce a phased, **implementation-ready** transformation roadmap. Plans must be **evidence-based** (grounded in the actual codebase), not generic FSM templates.

**Code constraint:** Incremental augmentation of the existing platform — **do not rewrite** `WFMBackend`, `WFMApp`, or `WFMMobile`.

---

## Non-negotiable constraints

- Augment existing `SchedulingScoring`, `ProcessService.smartAutoAssign`, and scheduling APIs — **do not replace** heuristic assign paths in Phase 1–3.
- **Human-in-the-loop** until policy explicitly allows autonomy.
- **Feature-flagged** rollout with **degraded mode** (rule-based / LLM-off fallback).
- **Multi-tenant safe** — tenant scoping on all AI tables, APIs, and audit logs.
- Every AI decision must be **explainable**; every AI action must be **auditable**.
- Support **human override** everywhere AI touches dispatch or scheduling.
- Prefer **augmentation over replacement**; minimize production disruption.

---

## Existing platform (context)

The application already includes:

- **WFMBackend** — Spring Boot monolith (REST APIs, scheduling, process/tasks, ingest, notifications)
- **WFMApp** — Next.js admin / dispatcher UI (BFF proxy to backend)
- **WFMMobile** — Expo field technician app
- Rule-based scheduling (`SchedulingScoring`), dispatch (`smartAutoAssign`), work orders, technician tracking, inventory hooks
- Optional integrations: Spiff BPMN, Paperless-ngx, Expo push

The system is primarily **rule-based** today. Agentic capabilities must be introduced **incrementally** with feature flags and rollback paths.

---

## Step 0 — Codebase discovery (required)

**Before** writing architecture or roadmaps, read and cite evidence from:

| Area | Paths to inspect |
|------|------------------|
| System overview | `docs/architecture/ARCHITECTURE.md` |
| Scheduling | `WFMBackend/.../scheduling/` — `SchedulingService`, `SchedulingScoring` |
| Dispatch / assign | `WFMBackend/.../process/` — `ProcessService.smartAutoAssign`, ingest hooks |
| AI agent (if present) | `WFMBackend/.../agent/` — `com.wfm.integrated.agent.*` |
| Prior AI docs | `docs/ai/*.md` |
| Web scheduling UI | `WFMApp/app/scheduling/`, `WFMApp/components/scheduling/`, `WFMApp/lib/ai-scheduling-service.ts` |
| Mobile | `WFMMobile/` — task, map, navigation, push flows |
| Configuration | `WFMBackend/src/main/resources/application.yml`, `.env.sample` — `wfm.ai.*` |

**Label every architectural claim:**

- **Verified** — cite file path and behavior found in repo.
- **Assumed** — not found in repo; state what evidence would confirm it.

Do not invent microservices, Kafka clusters, or infrastructure that gap analysis has not justified.

---

## Existing implementation baseline

Treat current agent work as the **baseline to assess and supersede** in documentation (not to ignore). During discovery, inventory and reconcile:

| Component | Typical location | Reconcile as |
|-----------|------------------|--------------|
| Scheduling Intelligence Agent | `SchedulingIntelligenceAgent` | Keep / Extend / Replace / Defer |
| Orchestration | `AgentOrchestrationService` | Keep / Extend / Replace / Defer |
| Feature flags | `AiProperties`, `wfm.ai.mode` (`OFF`, `SHADOW`, `RECOMMEND`) | Keep / Extend |
| Audit & telemetry | `ai_decision_log`, `scheduling_telemetry`, Flyway migrations | Keep / Extend |
| Human approval | `RecommendationApprovalService`, dispatcher UI panel | Keep / Extend |
| Domain events | In-process events (e.g. `AgentRecommendationGeneratedEvent`) | Keep / Extend → Kafka only if justified |
| Prior docs | `docs/ai/PRD-phase1-2.md`, `HLD-agent-orchestration.md`, `LLD-scheduling-agent.md`, `migration-rollout.md`, `use-case-analysis.md` | **Refresh** — note what changed from prior versions |

**Supersede rule:** You may replace content in `docs/ai/*`, but each refreshed doc must briefly state what changed relative to the prior baseline.

---

## Use case catalog (mandatory)

Source: [`docs/prompts/AIUsecase.txt`](AIUsecase.txt)

All **11 use cases** must appear in the phased roadmap. **Use case #3** is the Phase 1–2 anchor; no orphan use cases.

### ML / analytics use cases

| # | Use case |
|---|----------|
| 1 | Predictive Maintenance |
| 2 | Computer Vision for Infrastructure Inspections |
| 3 | **Intelligent Scheduling and Route Optimization** *(primary wedge)* |
| 4 | Predictive Demand Forecasting and Capacity Planning |
| 5 | Generative AI for Automated Documentation and Work Summaries |
| 6 | Real-Time Remote Assist and Anomaly Detection |

### Agentic use cases

| # | Use case |
|---|----------|
| 7 | Autonomous Incident Ticket Processing and Dispatching |
| 8 | Conversational On-Site Technician Assistant Agent |
| 9 | Multi-Agent Workflow Orchestration for Field Operations |
| 10 | Dynamic Capacity Planning and Re-Optimization Agent |
| 11 | Proactive Issue Detection and Autonomous Field Response Agent |

### Use case #3 — scheduling signals (inputs only)

Under use case #3, optimization must consider (as available in data model or integrations):

- Technician skills and certifications
- GPS location, traffic, weather (Phase 3+ for external signals)
- Parts / inventory availability
- SLA priority, workload, customer availability windows
- Historical technician performance, predicted job duration
- Emergency job insertion, real-time cancellations

Continuous improvement via telemetry and feedback loops — design explicitly per phase; do not assume RL before telemetry exists.

### Required output: use case analysis document

Create or **refresh** a **separate** file:

**Path:** `docs/ai/use-case-analysis.md`

**Table columns (required for all 11 rows):**

| Column | Description |
|--------|-------------|
| Use case | Name from catalog above |
| Type | ML or Agentic |
| Phase | 1, 2, 3, or 4 |
| Value proposition | 2–3 sentences on product value |
| Product surfaces | Web / Mobile / Backend / API |
| Dependencies | Systems, data, prior phases |
| Risks | Top 1–2 risks |
| Success metric | Measurable outcome |

---

## Verified stack vs evaluate later

### Verified — plans must align to this

| Layer | Technology |
|-------|------------|
| Backend | Java, Spring Boot 3.5 monolith (`WFMBackend`), REST |
| Data | PostgreSQL, Flyway migrations |
| Web | Next.js 15 (`WFMApp`), BFF `/api/backend/*` |
| Mobile | Expo / React Native (`WFMMobile`) |
| Optional | Spiff BPMN, Paperless-ngx, Expo push |

### In use for AI (Phase 1–2 pattern)

- **Spring AI** with optional OpenAI; **rule-based fallback** when LLM unavailable
- **In-process** Spring application events
- `wfm.ai.*` configuration (`enabled`, `mode`, thresholds)

### Evaluate in gap analysis — do not assume present

- Kafka, Redis, vector DB
- Temporal.io, Camunda (beyond existing BPMN if any)
- Separate AI microservices
- Kubernetes-only deployment model
- LangChain4j (mention only as **alternative to justify or reject** vs Spring AI)

**Event architecture default:** In-process events until Phase 3. If recommending Kafka, provide trigger volume, ops cost, and migration path from in-process events.

---

## Your objectives

Analyze the repository and produce:

### 1. Current state analysis

- Architecture assessment (**Verified / Assumed** table)
- Scheduling workflow (`SchedulingScoring` → assign paths)
- Domain modules and API dependencies
- DB schema relevant to scheduling and AI tables
- Event readiness (in-process today vs bus future)
- Mobile sync and offline behavior
- Technical debt and **AI readiness** scorecard

### 2. Gap analysis

Identify gaps for:

- AI infrastructure, telemetry, feature extraction
- Real-time optimization (routes, GPS stream)
- ML feature pipelines and model serving
- Orchestration and multi-agent coordination
- Semantic / vector memory (if needed per use case)
- Observability for AI workflows (logs, metrics, audit)

### 3. Agentic transformation strategy

Phased migration that is: backward compatible, incremental, feature-flag enabled, production safe, observable, rollback friendly.

### 4. System modernization map

Explain explicitly:

1. Modules to **modify**
2. Modules to **leave unchanged**
3. New packages or services to **introduce** (prefer in-monolith first)
4. APIs to **extend**
5. Events to **add** (in-process and/or bus)
6. Database changes (Flyway)
7. What runs **sync vs async**
8. What stays in the monolith vs justifies extraction (Tier C only)

---

## Target agentic architecture

Design three conceptual agents. Implementation starts **in-monolith**; extract only when gap analysis requires it.

### 1. Scheduling Intelligence Agent

**Phases:** Shadow → recommend (HITL) → semi-autonomous (approved auto-apply) → policy-bound autonomy.

Capabilities:

- Optimize technician assignment; re-evaluate schedules
- Dynamic rescheduling; SLA breach prediction; workload rebalance
- Explain **why** each recommendation was made

Integrate with: scheduling APIs, work orders / tasks, technicians, inventory hooks, mobile (read-only until Phase 3+).

Deliver in LLD: agent architecture, system prompt design, tool-calling strategy, decision engine, human approval, confidence scoring, feedback loop.

### 2. Route Optimization Agent (Phase 3+)

- Real-time traffic, weather, technician GPS
- Dynamic route updates; fuel/time efficiency; delay / ETA risk

Integrate with: Google Maps or Mapbox (evaluate), mobile tracking, dispatch UI.

Deliver: algorithms, orchestration triggers, real-time update flow, mobile sync design.

### 3. AI orchestration layer

- Start with **in-monolith** orchestration (`AgentOrchestrationService` pattern)
- Multi-agent collaboration, planner/executor pattern, tool registry, agent memory
- External workflow engine (Temporal/Camunda) **only if** gap analysis proves need beyond Spiff BPMN

**Technology preference:** **Spring AI** (already in repo). Do not mandate parallel stacks without pick-one analysis.

---

## Backend requirements

Design within the **verified monolith** unless Tier C appendix justifies extraction:

- Agent orchestration (in-process)
- ML inference hooks (Phase 3+)
- Feature extraction from `scheduling_telemetry` and domain tables
- Event-driven optimization triggers

Produce (in Tier A/B docs):

- Architecture and sequence diagrams (Mermaid)
- Service interaction flows
- Event design: in-process schemas; optional Kafka topic mapping for Phase 3+
- Retry / idempotency / DLQ (if bus adopted)
- AI observability strategy

---

## Frontend requirements (phase-gated)

| Phase | WFMApp scope |
|-------|----------------|
| **2** | AI recommendations, confidence, rationale, approve/reject, override, shadow indicators |
| **3+** | SLA risk alerts, route dashboard, enhanced live map |

Deliver: FE integration strategy, API contract updates, WebSocket/SSE if needed, state management, UX patterns for recommendations.

**Baseline:** `WFMApp/components/scheduling/ai-suggestion-panel.tsx`, `lib/ai-scheduling-service.ts`.

---

## Mobile requirements (phase-gated)

| Phase | WFMMobile scope |
|-------|-----------------|
| **3+** | Dynamic route updates, push for route changes, smart prioritization |
| **3–4** | AI troubleshooting suggestions, offline decision cache |
| **4** | Voice-enabled field assistant (use case #8) |

Deliver: integration architecture, offline sync impact, AI event sync, GPS streaming, battery optimization.

**Out of scope for Phase 1–2** unless explicitly marked optional spike.

---

## Data and ML requirements (phase-gated)

| Phase | ML scope |
|-------|----------|
| **1–2** | Heuristic scoring + LLM ranking; telemetry for future models |
| **3+** | Job duration, travel time, SLA breach prediction, efficiency scoring |
| **4+** | Reinforcement learning / retraining only after feedback loops exist |

Design (Phase 3+ docs): feature store, training pipeline, online vs batch inference, real-time features, feedback loop.

**Do not** design full RL pipelines before telemetry and approval metrics exist.

---

## Event-driven AI architecture

### Phase 1–2 (default): in-process events

Document Spring application events, publishers, and consumers. Example domain events:

- Recommendation generated
- Decision approved / rejected
- Shadow comparison completed

### Phase 3+ (evaluate): message bus

If Kafka (or similar) is recommended, map from in-process equivalents:

| Concept | Example topic name |
|---------|-------------------|
| Work order lifecycle | `work-order-created` |
| Scheduling | `scheduling-requested`, `schedule-optimized` |
| Location | `technician-location-updated` |
| Routes | `route-recalculated` |
| Risk | `sla-risk-detected`, `technician-delayed` |
| Inventory | `inventory-shortage-detected` |
| AI | `ai-recommendation-generated`, `ai-decision-approved` |

Provide: schemas, idempotency, retry, DLQ, versioning — **only if bus is adopted**.

---

## AI safety and governance

Design across all phases:

- Human-in-the-loop controls
- Explainability and confidence scoring
- Immutable audit logging (`ai_decision_log` pattern)
- AI rollback via feature flags
- Prompt security and PII masking
- Hallucination mitigation for LLM paths
- Decision traceability end-to-end

---

## Implementation roadmap

Generate a **use case × phase matrix** plus detailed phase sections.

### Summary matrix

| Phase | Theme | Use case #3 (scheduling) | Other use cases (examples) |
|-------|--------|---------------------------|----------------------------|
| **1** | Foundation | Telemetry, audit, flags, observability | #4 data collection; #5 logging prep for GenAI |
| **2** | Recommend + HITL | Agent recommendations, dispatcher approve/reject, shadow mode | #7 incident classify (read-only); #5 draft summaries |
| **3** | Semi-autonomous | Route agent, approved auto-apply, predictive ETA | #8 mobile assist MVP; #10 re-optimization; #1, #6 pilots |
| **4** | Policy-bound autonomy | Multi-agent orchestration, guarded auto-reschedule | #9, #11, #2 CV, full #4 capacity agent |

### Per-phase detail (required for phases 1–4)

- Deliverables
- Architecture changes
- Risks
- Rollback strategy (feature flags + config)
- Estimated complexity (S / M / L)
- Dependencies

---

## Tiered deliverables

**Do not paste hundreds of pages in chat.** Write artifacts to repo paths below.

### Tier A — Required files (create or refresh under `docs/ai/`)

| Artifact | Output path |
|----------|-------------|
| PRD | `docs/ai/PRD-phase{N}.md` or `docs/ai/PRD-agentic-fsm.md` |
| HLD | `docs/ai/HLD-agent-orchestration.md` |
| LLD (scheduling agent first) | `docs/ai/LLD-scheduling-agent.md` |
| Migration and rollout | `docs/ai/migration-rollout.md` |
| Use case analysis (11 rows) | `docs/ai/use-case-analysis.md` |

### Tier B — Sections inside HLD or `docs/ai/AI-architecture.md`

Consolidate where it reduces duplication:

- Updated service / container architecture
- AI orchestration design
- Database migration strategy
- Event architecture (in-process vs Kafka recommendation)
- API contract changes (method, path, auth, idempotency)
- FE integration plan
- Mobile integration plan
- ML pipeline design (Phase 3+)
- Security architecture
- Observability architecture
- Deployment and production rollout
- Feature flag strategy
- Risk mitigation plan

### Tier C — Appendix (only if gap analysis requires)

- Sample package layout under `com.wfm.integrated.agent`
- CI/CD updates
- Kubernetes / service mesh
- Separate AI microservices proposal

**Omit Tier C** if the monolith path satisfies scale and team constraints.

### Original deliverable checklist (mapped)

| # | Item | Tier |
|---|------|------|
| 1 | PRD | A |
| 2 | HLD | A |
| 3 | LLD | A |
| 4 | Migration strategy | A |
| 5 | AI architecture | B (`AI-architecture.md` or HLD sections) |
| 6 | Updated service architecture | B |
| 7 | AI orchestration design | B |
| 8 | Database migration strategy | B |
| 9 | Kafka / event architecture | B (evaluate necessity) |
| 10 | API contract changes | B |
| 11 | FE integration plan | B |
| 12 | Mobile integration plan | B |
| 13 | ML pipeline design | B (Phase 3+) |
| 14 | Security architecture | B |
| 15 | Observability architecture | B |
| 16 | Deployment strategy | B |
| 17 | CI/CD updates | C |
| 18 | Feature flag strategy | B |
| 19 | Risk mitigation plan | B |
| 20 | Sample code structure | C |
| 21 | Suggested folder structure | C |
| 22 | Production rollout plan | B (in migration-rollout) |

---

## Implementation rules

- **Do not** rewrite the existing application.
- Prefer augmentation over replacement; reuse existing services.
- Use **domain-driven** boundaries within the monolith (`scheduling`, `process`, `agent`, etc.).
- Use **clean architecture** for new agent code (domain → application → infrastructure).
- **Event-driven** where appropriate; default in-process before distributed bus.
- Support **multi-tenancy** on all new persistence and APIs.
- Design for **horizontal scalability** of the monolith and async workers if added later.
- Every AI feature must support **rollback** and **degraded mode**.

---

## Output quality rubric

Before considering the plan complete, verify:

- [ ] Opening current-state section includes **Verified vs Assumed** table with file citations
- [ ] `docs/ai/use-case-analysis.md` has **all 11 use cases** with required columns
- [ ] Phase 1–2 extends `SchedulingIntelligenceAgent` / `wfm.ai.mode` — not greenfield microservices
- [ ] Kafka appears only in Phase 3+ with explicit **why / why not**
- [ ] Sequence diagrams for: recommend flow, approve flow, shadow compare
- [ ] API changes in OpenAPI-style tables (method, path, auth, idempotency)
- [ ] Every phase has rollback via `wfm.ai.mode` or documented successor flags
- [ ] Every autonomous action maps to audit row design
- [ ] Risks cover: LLM latency, assign regression, PII in prompts, cost caps
- [ ] **No absolute local file paths** — only repo-relative links
- [ ] Artifacts written to `docs/ai/` paths, not only chat output

---

## Expected output format (executive bundle)

The planning run should produce or refresh:

1. **Executive summary** (1–2 pages)
2. Current state assessment
3. Gap analysis
4. Transformation architecture
5. Migration roadmap with use case × phase matrix
6. AI agent designs (scheduling first)
7. Sequence diagrams and event workflows
8. Database and API change summaries
9. FE / Mobile integration summaries (phase-gated)
10. Infrastructure and rollout strategy
11. Risks and mitigations
12. Future enhancement recommendations

Output must be **implementation-ready** for enterprise engineering execution.
