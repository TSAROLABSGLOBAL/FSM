---
name: architecture-extractor
description: Analyzes repositories to infer system boundaries, service ownership, dependencies, database ownership, orchestration flows, anti-patterns, and scalability risks; produces markdown architecture docs with Mermaid, sequence, and dependency diagrams. Use when the user asks for architecture extraction, system design docs, dependency graphs, deployment topology, or repo-wide structural analysis.
---

# Architecture Extractor

Analyze the repository and infer:
- system boundaries
- service ownership
- dependencies
- database ownership
- orchestration flows
- anti-patterns
- scalability risks

Generate:
- markdown architecture docs
- Mermaid diagrams
- sequence diagrams
- dependency graphs

Always prioritize:
- actual code usage
- runtime flows
- deployment topology
over documentation assumptions.

## Workflow

1. **Scope** — Confirm target (whole repo vs folder) and output path (default `docs/architecture/`).
2. **Inventory** — Map deployable units: apps, services, workers, infra (`docker-compose*`, `Dockerfile`, CI, `scripts/`).
3. **Evidence pass** — Trace real behavior before reading narrative docs (see [reference.md](reference.md)).
4. **Synthesize** — Fill the report template; label every claim **Verified** (code/config) or **Assumed** (docs only).
5. **Diagrams** — Add at least: context (C4 L1), container/deployment, one critical sequence, dependency graph.
6. **Risks** — List anti-patterns and scalability risks with file pointers.
7. **Deliver** — Write markdown under the output path; link diagrams inline.

## Evidence hierarchy

When sources conflict, trust in this order:

1. Entry points (`main`, `Application`, `index`, API routes/controllers)
2. Runtime wiring (env vars, `application*.yml`, compose, pipelines)
3. Cross-service calls (HTTP clients, message producers, BPMN/orchestrators)
4. Data layer (entities, migrations/Flyway, repositories, schema ownership)
5. README and `docs/` — use only to fill gaps; mark **Assumed** if not confirmed in code

## Quick search patterns

| Goal | Where to look |
|------|----------------|
| HTTP surface | `*Controller*`, `route.ts`, `app/api/`, OpenAPI/Swagger |
| Outbound deps | `*Client*`, `RestTemplate`, `WebClient`, `fetch(`, axios base URLs |
| DB ownership | `*Repository*`, `@Entity`, Flyway/Liquibase, `docker-compose` DB services |
| Auth boundary | `SecurityConfig`, JWT filters, API keys, middleware |
| Async / orchestration | BPMN clients, schedulers, queues, `@Scheduled`, ingestion pipelines |
| Frontend → backend | Next.js `app/api/`, env `*_URL`, mobile API config |

## Output rules

- Prefer **one** `ARCHITECTURE.md` index plus focused files (`deployment.md`, `data-ownership.md`, `flows/<name>.md`) when the repo is large.
- Every diagram must be valid Mermaid (fenced ` ```mermaid ` blocks).
- Cite code with `startLine:endLine:path` when stating ownership or a critical flow.
- Call out stale docs explicitly (e.g. microservices doc vs monolith in tree).

## Additional resources

- Investigation checklist, report template, and diagram starters: [reference.md](reference.md)
