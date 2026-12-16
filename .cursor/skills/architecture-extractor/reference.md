# Architecture Extractor — Reference

## Investigation checklist

Copy and track while analyzing:

```
Architecture extraction:
- [ ] Top-level layout (apps, libs, infra)
- [ ] Deploy/runtime map (compose, Dockerfiles, CI, env samples)
- [ ] Public API inventory per service
- [ ] AuthN/AuthZ boundaries
- [ ] Database(s) and which module owns which tables/collections
- [ ] Sync call graph (who calls whom, with URLs/env keys)
- [ ] Async/orchestration (BPMN, jobs, ingestion, notifications)
- [ ] Shared libraries vs duplicated logic
- [ ] Anti-patterns (god service, circular deps, leaky abstractions)
- [ ] Scalability risks (N+1, single DB, no idempotency, sync chains)
- [ ] Doc vs code mismatches noted
```

## Report template

```markdown
# [System] Architecture

> Generated: [date]. Scope: [paths]. Evidence: code-first.

## Executive summary
[2–4 sentences: what the system does and how it is deployed]

## System context
[Mermaid C4-style or simple graph — actors and external systems]

## Containers / deployables
| Unit | Role | Tech | Ports / ingress | Notes |
|------|------|------|-------------------|-------|

## Service ownership
| Domain | Owner module | API prefix / package | Data store |
|--------|--------------|------------------------|------------|

## Dependencies
### Inbound
### Outbound
[Mermaid dependency graph]

## Data ownership
| Store | Owner | Key entities / migrations | Access pattern |
|-------|-------|---------------------------|----------------|

## Critical flows
### [Flow name]
[Sequence diagram + 3–5 bullet narrative with code citations]

## Deployment topology
[Local vs CI vs cloud — from compose, pipelines, README]

## Anti-patterns
| Issue | Location | Impact | Mitigation idea |
|-------|----------|--------|-----------------|

## Scalability & reliability risks
| Risk | Evidence | Severity | Notes |
|------|----------|----------|-------|

## Assumptions & open questions
- **Assumed:** ...
- **Open:** ...
```

## Mermaid starters

### System context

```mermaid
flowchart LR
  User[User]
  Admin[Admin UI]
  API[Backend API]
  DB[(Database)]
  Ext[External systems]

  User --> Admin
  Admin --> API
  API --> DB
  API --> Ext
```

### Sequence (request path)

```mermaid
sequenceDiagram
  participant C as Client
  participant B as BFF / API
  participant S as Service
  participant D as Database

  C->>B: HTTP request
  B->>S: internal call
  S->>D: query / persist
  D-->>S: result
  S-->>B: response
  B-->>C: JSON
```

### Dependency graph

```mermaid
flowchart TB
  subgraph clients
    Web[Web app]
    Mobile[Mobile app]
  end
  subgraph backend
    API[Monolith / API]
  end
  subgraph data
    PG[(PostgreSQL)]
  end
  Web --> API
  Mobile --> API
  API --> PG
```

## Monorepo hints (wfmIntegrated)

Use as starting points only — re-verify in code:

| Path | Typical role |
|------|----------------|
| `WFMBackend/` | Spring Boot monolith, `:8080`, JPA + Flyway |
| `WFMApp/` | Next.js admin; may proxy to backend via `app/api/` |
| `WFMMobile/` | Expo client |
| `docker-compose.yml` | Local Postgres + optional backend container |
| `docs/` | Dev launcher, parity docs (not source of truth) |
| `WFMApp/docs/` | May describe legacy Python microservices — compare to `WFMBackend` |

When `WFMApp` docs mention Python microservices but the repo runs `WFMBackend` as a monolith, document **current** topology and note historical/aspirational docs.

## Anti-pattern catalog (scan for)

- Multiple writers to the same tables without clear owner
- Browser calling internal service URLs directly (CORS / security)
- Chained synchronous HTTP with no timeout or circuit breaker
- God package importing every domain
- Duplicated DTO mapping across layers without boundary
- Seed or dev credentials in production paths
- Missing health/readiness on critical dependencies

## Scalability risk catalog (scan for)

- Single database for all domains
- Unbounded list endpoints (`limit` missing or very high defaults)
- Heavy work on request thread (reports, BPMN sync)
- No pagination on mobile sync paths
- Scheduler overlap / double job execution
- Push/notification fan-out without batching
