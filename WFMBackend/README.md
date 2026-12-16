# WFMBackend

Spring Boot 3 modular monolith for **wfmIntegrated**. All JVM code lives here.

## Quick commands

```bash
cp ../.env.sample ../.env   # optional, from repo root
./gradlew bootRun
./gradlew test
./gradlew test jacocoTestCoverageVerification   # unit tests + coverage gate (CI)
./gradlew bootJar
```

**Coverage:** JaCoCo report at `build/reports/jacoco/test/html/index.html`. Python→Java test mapping index: `src/test/java/com/wfm/integrated/testsupport/PythonTestMapping.java`.

**Local dev with verbose logs:**

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
```

**Seed profile** (exits after run):

```bash
export DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/wfm
export DATABASE_USERNAME=wfm
export DATABASE_PASSWORD=wfm
./gradlew bootRun --args='--spring.profiles.active=seed'
```

From repo root: `./scripts/seed-postgres.sh` (starts local Postgres if needed via `./scripts/dev-up-postgres.sh`)

## Packages

| Package | Purpose |
|---------|---------|
| `com.wfm.integrated.config` | Auth (legacy config-service paths) |
| `com.wfm.integrated.order` | Orders read (Phase 1) |
| `com.wfm.integrated.common` | Logging, errors, health |
| `com.wfm.integrated.seed` | PostgreSQL seed runner (Flyway + JPA) |
| `com.wfm.integrated.security` | JWT |

See root [README.md](../README.md) for full mono-repo setup.

## Logging and debugging

### Log levels

| Level | When to use | Examples in WFMBackend |
|-------|-------------|------------------------|
| **ERROR** | Failures that need investigation or paging | Unhandled exceptions (`GlobalExceptionHandler`), downstream 5xx (`DownstreamServiceException`) |
| **WARN** | Client errors, validation failures, missing resources | 400 validation, 404 not found, failed login (no password logged), downstream 4xx |
| **INFO** | Request lifecycle and operational milestones | `RequestCorrelationFilter` (method, path, status, duration); seed start/skip/complete; successful login username |
| **DEBUG** | Service decisions and entry/exit (dev only) | `LoggingAspect` on `*..service..*` methods; order lookup by id; token verify outcome (never the token value) |
| **TRACE** | Repository/query detail | Enable only locally via `logging.level.org.hibernate.SQL=TRACE` and `logging.level.org.hibernate.orm.jdbc.bind=TRACE` |

**Profiles**

| Profile | `com.wfm.integrated` level | File |
|---------|---------------------------|------|
| default | INFO | `application.yml` |
| `dev` | DEBUG | `application-dev.yml` |
| `prod` | INFO | `application-prod.yml` |
| `test` | WARN | `application-test.yml` |

### Correlation ID

Every HTTP request gets a correlation id:

1. Reuse `X-Correlation-Id` or `X-Request-Id` from the client when present.
2. Otherwise generate a UUID.
3. Store in SLF4J MDC as `correlationId` and echo on the response as `X-Correlation-Id`.
4. Include in RFC 7807 Problem Details as `correlationId` when an error occurs.

Console pattern (see `logback-spring.xml`): `[correlationId]` appears on each line.

### What not to log

Never log JWTs, passwords, private keys, or full order `payload` JSON.

### Docker / compose

```bash
docker compose logs -f wfmbackend
```

Pass a correlation header to trace a single call end-to-end:

```bash
curl -H "X-Correlation-Id: my-debug-1" http://localhost:8080/orders
```

## Error handling

API errors use [RFC 7807 Problem Details](https://datatracker.ietf.org/doc/html/rfc7807) (`application/problem+json`):

| Exception / case | HTTP | `type` fragment |
|--------------------|------|-----------------|
| Bean validation (`@Valid`) | 400 | `#validation` |
| `ResourceNotFoundException` | 404 | `#not-found` |
| `BusinessRuleViolationException` | 409 | `#conflict` |
| `ResponseStatusException` | as specified | `#response-status` |
| `AuthenticationException` / `AccessDeniedException` | 401 | `#unauthorized` |
| `DownstreamServiceException` | status from upstream (or 502) | `#downstream` |
| Unhandled | 500 | `#internal` (no stack trace in response body) |

Domain code should throw typed exceptions and let `GlobalExceptionHandler` map them — avoid try/catch in controllers except where a legacy client requires a specific body.

**New controllers and services (Phases 1–4):**

- Controllers: DEBUG for request metadata (ids, filters); no secrets.
- Services: rely on `LoggingAspect` for DEBUG entry/exit; use `ResourceNotFoundException`, `BusinessRuleViolationException`, or `DownstreamServiceException` instead of raw `ResponseEntity` error bodies.
- Outbound HTTP (BPMN, vendors): wrap failures in `DownstreamServiceException` with a safe message; log status + truncated body at WARN/ERROR.
