# PRD — Agentic FSM Phase 1–2

## Problem

Dispatchers rely on fixed heuristic scoring for technician assignment. The platform lacks audit trails, explainability, and a safe path to introduce AI-assisted decisions.

## Goals

1. Capture scheduling decision telemetry and immutable audit logs.
2. Provide AI-ranked recommendations with confidence and rationale.
3. Require human approval before any AI-suggested assignment is applied.
4. Run shadow comparisons without changing production assign behavior.

## Personas

- **Dispatcher** — reviews AI vs heuristic suggestions, approves or overrides.
- **Operations lead** — reviews audit logs and shadow deltas.
- **Engineer** — configures `WFM_AI_MODE` and optional OpenAI key.

## Success metrics

- Shadow mode deployed in staging without assign regressions.
- p95 recommendation latency &lt; 3s (rule-based), &lt; 8s (LLM).
- Dispatcher approval rate tracked per tenant.

## Out of scope

Autonomous assign, route optimization, mobile voice assistant, Kafka.
