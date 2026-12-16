# AI-Assisted Field Inspection — Build Status & Next Steps

**Last updated:** July 2026  
**Platform:** AI-Assisted Field Inspection & Validation (not just “AI Vision”)  
**M1 demo:** Work order **WFM-FIBR-2025-0008** · ONT Install & Activation (`feasibility-step-3`)  
**Demo technician:** Jordan Hayes — `jordan.hayes@wfm.local` / `tech123`

---

## Executive summary

The **M1 demo workflow is complete** for the ONT Install task:

```
Upload photo → Store on server → AI facts (stubbed) → Rules engine → PASS/FAIL → Complete gate
```

| Question | Answer today |
|----------|----------------|
| Can a technician see required photos per task? | **Yes** — from `validation-rules.json` via API |
| Can they upload photos (camera, gallery, or bundled Demo)? | **Yes** — when task is `in_progress` |
| Does the system validate each photo? | **Yes** — all 4 ONT slots |
| Does mobile show PASS/FAIL per photo? | **Yes** |
| Does the rules engine run from config? | **Yes** — `ExpressionRuleEngine` + `validation-rules.json` (`enabledInM1: true`) |
| Is task Complete blocked until all pass? | **Yes on mobile** — `evaluateTask` before Complete |
| Is real Azure / OCR used? | **No** — `DemoVisionProvider` returns fixed facts from JSON |
| Is inventory live from UIM? | **No** — `mock-inventory.json` |

**Bottom line for stakeholders:** The **platform workflow is real**. The **AI brain is mocked** until Azure (or another provider) is wired in.

---

## What is REAL vs MOCKED

Use this table in demos and planning discussions.

### Real (production-quality in M1)

| Component | What it does | Where |
|-----------|--------------|-------|
| WFM tasks & work orders | Technician opens real seeded task from DB | `WFMBackend` process + order services |
| Validation profile API | Required photos + rules per **task type** (`taskDefinitionId`) | `GET /api/v1/vision/tasks/{id}/validation-profile` |
| Photo upload & storage | Multipart upload, SHA-256 hash, slot limits, GPS metadata | `PhotoService`, `task_photos` table, disk |
| Rules engine | Config-driven expressions (`EQUALS`, `BETWEEN`, `ALL`, `GPS_WITHIN`, etc.) | `ExpressionRuleEngine`, `ExpressionEvaluator` |
| Per-photo validation | Runs applicable rules → PASS/FAIL, updates photo status | `POST /api/v1/vision/photos/{id}/validate` |
| Task evaluation | All slots + task-level rules → `canComplete` | `POST /api/v1/vision/tasks/{id}/evaluate` |
| Work order context | GPS, schedule window, order metadata from **DB** (task + order) | `WorkOrderContextService` |
| Mobile Required Photos UI | Card layout, Camera / Gallery / Demo, PASS badges, progress | `TaskPhotoValidationSection.tsx` |
| Mobile completion gate | Blocks Complete if `canComplete` is false | `TaskDetailScreen.tsx` |
| Bundled demo images | Reliable upload on emulator (no gallery dependency) | `WFMMobile/assets/vision-demo/` |
| API smoke test | End-to-end API verification | `scripts/test-vision-api.ps1` |

### Mocked / stubbed (intentional for M1)

| Component | What is faked | Source | When it becomes real |
|-----------|----------------|--------|----------------------|
| **AI / OCR / Vision** | Facts per `photoType` — **ignores image pixels** | `demo-analysis-stubs.json` via `DemoVisionProvider` | Azure Computer Vision, Document Intelligence, or custom model |
| **Inventory assignment** | ONT serial **41444**, cable specs, etc. | `mock-inventory.json` via `MockAssignedInventoryService` | Live Oracle UIM / `WFMInventoryStub` → production API |
| **Fail scenarios (optional)** | Backend can return FAIL stubs if filename contains `demo-fail` | `failStubsByPhotoType` in stubs JSON | Used for API testing; not exposed in mobile UI |
| **Fraud / advanced rules** | Defined in config but `enabledInM1: false` | `validation-rules.json` | Enable after fraud model + policy sign-off |
| **Evidence persistence** | Tables exist; facts computed at validate time, not fully persisted | `photo_analyses`, `evidence`, `evaluation_results` | Phase: audit trail + re-evaluation |
| **Photo storage durability** | Local disk in Docker volume | `vision.photo-storage-dir` | S3 / Azure Blob + retention policy |
| **Backend Complete API gate** | Mobile checks vision; **backend `completeTask` does not enforce** | Process service | Server-side enforcement (security) |
| **Guided capture** | Prompts folder placeholder | `assets/validation/prompts/` | In-app overlays + live hints |
| **Supervisor review** | Not built | — | WFMApp manager queue |

### Mobile: live vs mock mode

| Mode | When | Behavior |
|------|------|----------|
| **Live (default)** | `EXPO_PUBLIC_USE_MOCK=false` | Tasks + vision from WFMBackend |
| **Full mock** | `EXPO_PUBLIC_USE_MOCK=true` | In-memory photos; bundled profiles only |

Rules are **never** evaluated on the device — mobile only displays results from the backend.

---

## M1 demo flow (ONT Install)

1. Login as **Jordan Hayes** (`jordan.hayes@wfm.local` / `tech123`).
2. Open work order **WFM-FIBR-2025-0008** → **ONT Install & Activation**.
3. Tap **Start** (task → `in_progress`).
4. For each of 4 evidence groups, tap **Demo** (or Camera / Gallery).
5. Confirm **PASS** on each slot; header shows `4/4 passed`.
6. Tap **Complete** — succeeds only when all groups pass evaluate.

| Slot | Photo type | Demo image (bundled) | Key rule (stub facts) |
|------|------------|----------------------|------------------------|
| 1 | `ONT_SERIAL_LABEL` | `ont-serial-label.jpg` | Serial **41444** matches inventory |
| 2 | `ONT_MOUNTED` | `ont-mounted.jpg` | PON port used, cables connected |
| 3 | `POWER_METER` | `power-meter.jpg` | Reading **-18.5 dBm** in range |
| 4 | `ACTIVATION_SCREEN` | `activation-screen.jpg` | Activation **SUCCESS** |

**Demo talk track:** “Upload and storage are real. The rules engine is real. AI facts are stubbed today — we swap in Azure without changing the workflow.”

---

## Architecture (current)

```mermaid
flowchart TB
    subgraph Mobile
        UI[Required Photos UI]
        Upload[Camera / Gallery / Demo]
    end

    subgraph Backend
        Profile[Validation Profile]
        Photos[Photo Service]
        Stub[DemoVisionProvider]
        Engine[Expression Rule Engine]
        Eval[Task Evaluation]
    end

    subgraph Config
        Rules[validation-rules.json]
        Stubs[demo-analysis-stubs.json]
        Inv[mock-inventory.json]
    end

    subgraph Data
        DB[(PostgreSQL task_photos)]
        Disk[Photo files]
        Orders[(Orders / Tasks DB)]
    end

    UI --> Profile
    Upload --> Photos
    Photos --> DB
    Photos --> Disk
    Profile --> Rules
    Photos --> Eval
    Eval --> Stub
    Stub --> Stubs
    Eval --> Engine
    Engine --> Rules
    Eval --> Inv
    Eval --> Orders
```

**Key design rule:** AI produces **facts** at analysis time. Rules consume facts and return PASS/FAIL. The technician never sees raw model output — only validation results.

---

## What is built (by layer)

### Configuration (`AIVision/assets/validation/`)

| File | Purpose |
|------|---------|
| `validation-rules.json` | 3 fiber tasks, required photos, rules, `enabledInM1` flags |
| `demo-analysis-stubs.json` | PASS + optional FAIL facts per `photoType` |
| `mock-inventory.json` | Device/cable assignments per task instance |
| `sql/V5__*.sql`, `V6__*.sql` | Flyway migrations (copied at build) |

Rules apply by **`taskDefinitionId`** (task type), not a single work order — any ONT install task uses the same profile.

### Backend (`WFMBackend/.../vision/`)

| Component | Status |
|-----------|--------|
| `VisionController` | Health, profile, inventory, upload, list, content, validate, evaluate |
| `VisionConfigService` | Load JSON config; graceful empty profile when task type has no rules |
| `PhotoService` | Upload, hash, slot validation, status updates |
| `TaskEvaluationService` | Per-photo + task-level evaluation |
| `EvidenceContextBuilder` | Builds context from photos + stub AI + inventory + work order |
| `ExpressionRuleEngine` | One engine per `EngineType` (except `FRAUD_AI`) |
| `DemoVisionProvider` | Stub AI — **only provider wired today** |
| `WorkOrderContextService` | Real GPS/schedule from DB |
| `MockAssignedInventoryService` | Mock UIM |
| Unit tests | `com.wfm.integrated.vision.*` |

### Mobile (`WFMMobile/`)

| Component | Status |
|-----------|--------|
| `visionService.ts` | Profile, upload, validate, evaluate APIs |
| `visionDemoAssets.ts` | Bundled sample images per `photoType` |
| `TaskPhotoValidationSection.tsx` | Required Photos UI (cards, Demo button) |
| `TaskDetailScreen.tsx` | Completion gate via `evaluateTask` |

### Tooling

| Script | Purpose |
|--------|---------|
| `scripts/test-vision-api.ps1` | API smoke test |
| `scripts/push-demo-images-to-android.ps1` | Push images to emulator gallery (optional) |

---

## Three demo tasks (fiber feasibility)

| Step | Task definition | Instance ID | Technician | M1 validation |
|------|-----------------|-------------|------------|---------------|
| 1 | `feasibility-step-1` | `5dfff63611e7a5390b75a50f` | Emily Foster | Configured; task seeded **completed** |
| 2 | `feasibility-step-2` | `21d8e9246765f02cfb02c525` | Luis Ramirez | Configured; task seeded **completed** |
| 3 | `feasibility-step-3` | `7ff4f6e53261782ba341ff25` | **Jordan Hayes** | **Primary demo — full 4-slot flow** |

---

## Post-demo: next steps & targets

Work below starts **after the M1 stakeholder demo**. Priorities assume: prove platform → plug real AI → production hardening.

### Phase A — Demo polish & confidence (1–2 weeks)

| ID | Task | Target | Priority |
|----|------|--------|----------|
| A1 | Rehearse ONT demo end-to-end (mobile + talking points) | Repeatable 15-min demo | P0 |
| A2 | Run `test-vision-api.ps1` in CI or pre-demo checklist | Green smoke test before each demo | P0 |
| A3 | Document/demo Tasks 1 & 2 (Site Survey, Drop Fiber) if stakeholders ask | Emily / Luis logins, 3 slots each | P1 |
| A4 | Clear demo photos between runs (`DELETE FROM task_photos WHERE …`) | Clean slate for next presenter | P2 |

### Phase B — Replace mocks with real integrations (4–8 weeks)

| ID | Task | Target | Priority |
|----|------|--------|----------|
| B1 | **`AzureVisionProvider`** — OCR for serials, meter readings, screen text | Real facts from image bytes | P0 |
| B2 | **Live UIM inventory** — replace `MockAssignedInventoryService` | Serial match against real assignment | P0 |
| B3 | Provider selection via config (`vision.provider=azure|demo`) | Swap without code deploy | P1 |
| B4 | Confidence thresholds & fallback (low confidence → FAIL + message) | Production-safe behavior | P1 |
| B5 | Persist `photo_analyses` + `evidence` rows on validate | Audit trail, re-evaluation | P2 |

### Phase C — Platform hardening (4–6 weeks)

| ID | Task | Target | Priority |
|----|------|--------|----------|
| C1 | **Server-side completion gate** — reject `completeTask` if vision fails | Cannot bypass via API | P0 |
| C2 | Durable photo storage (S3 / Azure Blob) | Survive container rebuild | P0 |
| C3 | Enable remaining `enabledInM1` rules per task after testing | Full rule coverage for 3 fiber tasks | P1 |
| C4 | Fraud rules (`FRAUD_AI` engine) — policy + model decision | `enabledInM1: false` → true when ready | P2 |
| C5 | GPS / timestamp rules enforced with real device metadata | Field integrity checks | P1 |
| C6 | Duplicate photo hash detection across technicians | `UNIQUE_HASH` rule live | P2 |

### Phase D — Mobile & field UX (4–6 weeks)

| ID | Task | Target | Priority |
|----|------|--------|----------|
| D1 | In-app camera with live GPS capture | Metadata at shutter time | P0 |
| D2 | Guided capture overlays (`prompts/` per photo type) | “Point at serial label” hints | P1 |
| D3 | Offline upload queue + sync when online | Rural / basement installs | P1 |
| D4 | Per-rule breakdown UI (not only slot PASS/FAIL) | Technician sees why FAIL | P2 |
| D5 | Thumbnail preview of uploaded photos | Visual confirmation | P2 |

### Phase E — Operations & scale (ongoing)

| ID | Task | Target | Priority |
|----|------|--------|----------|
| E1 | **WFMApp supervisor view** — review queue, override, audit | Manager workflow | P1 |
| E2 | Config admin UI for rules (or governed GitOps pipeline) | No JSON hand-edits in prod | P1 |
| E3 | New task types beyond fiber feasibility (pole, rack, server, …) | Platform expansion | P1 |
| E4 | Metrics: validation pass rate, time-to-complete, model latency | Observability | P2 |
| E5 | Multi-tenant rule packs | Per customer / region | P3 |

---

## Suggested sequence (after demo)

```
M1 demo (ONT 4 slots) ✅
    ↓
Phase A — polish & rehearsal
    ↓
Phase B — Azure + live UIM (biggest stakeholder ask)
    ↓
Phase C — server gate + storage + full rules
    ↓
Phase D — guided capture + offline
    ↓
Phase E — supervisor UI + more task types
```

---

## How to verify

### Sync config to backend

```bash
cd WFMBackend
./gradlew copyVisionAssets
# Docker: docker compose up -d --build wfmbackend
```

### API smoke test

```powershell
.\scripts\test-vision-api.ps1
```

### Mobile

```powershell
cd WFMMobile
# .env.local: EXPO_PUBLIC_WFM_BACKEND_URL=http://localhost:8080
#             EXPO_PUBLIC_USE_MOCK=false
npx expo start -c
```

---

## Key files

| Topic | Path |
|-------|------|
| Rules & photos config | `AIVision/assets/validation/validation-rules.json` |
| Mock AI facts | `AIVision/assets/validation/demo-analysis-stubs.json` |
| Mock inventory | `AIVision/assets/validation/mock-inventory.json` |
| Stub provider | `WFMBackend/.../vision/provider/DemoVisionProvider.java` |
| Rules engine | `WFMBackend/.../vision/engine/ExpressionRuleEngine.java` |
| Evaluation | `WFMBackend/.../vision/service/TaskEvaluationService.java` |
| Mobile UI | `WFMMobile/.../TaskPhotoValidationSection.tsx` |
| Stakeholder summary | `AIVision/docs/POC-SO-FAR-EXPLAINER.md` |

---

## Related documentation

| Document | Use when |
|----------|----------|
| [POC-SO-FAR-EXPLAINER.md](./POC-SO-FAR-EXPLAINER.md) | Plain-language real vs mock, demo script |
| [AI-ASSISTED-FIELD-INSPECTION-PLATFORM.html](./AI-ASSISTED-FIELD-INSPECTION-PLATFORM.html) | Official problem / solution / architecture |
| [TASK-VALIDATION-RULES.html](./TASK-VALIDATION-RULES.html) | Per-rule and photo-type detail |
| [AIVision/README.md](../README.md) | Quick start, folder layout, API summary |

---

## Summary one-liner

**Built:** End-to-end field inspection workflow for ONT install — real upload, config-driven rules engine, PASS/FAIL on mobile, completion gate — with **mocked AI facts and mock inventory**.  
**Next:** Azure vision, live UIM, server-side gate, then guided capture and supervisor review.
