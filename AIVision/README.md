# AI-Assisted Field Inspection & Validation — Assets & Configuration

**Platform name:** AI-Assisted Field Inspection & Validation Platform for Telecom Field Operations  

Config-driven field inspection for technicians. Evidence is collected per task; AI (stub today, Vision + prompting later) extracts facts; a **rules engine** decides PASS/FAIL; the mobile app blocks completion until required Evidence Groups pass.

> “AI Vision” is one service inside this platform — not the product itself. See [docs/AI-ASSISTED-FIELD-INSPECTION-PLATFORM.html](docs/AI-ASSISTED-FIELD-INSPECTION-PLATFORM.html).

**Demo work order:** `WFM-FIBR-2025-0008`  
**Process:** `fiber_feasibility_check`  
**Scope:** 3 technician tasks (Site Survey → Drop Fiber → ONT Install) — ONT is the primary demo profile

---

## What this folder is

`AIVision/` is the **single source of truth** for:

- Validation rules and profiles (`validation-rules.json`)
- Demo AI responses until Azure is connected (`demo-analysis-stubs.json`)
- Mock inventory assignments (`mock-inventory.json`)
- Sample field photos (`assets/Images/`)
- Postman collections for UIM stub (`assets/postman/`)
- Design and POC documentation (`docs/`)

**Runtime code** lives elsewhere:

| Layer | Location |
|-------|----------|
| Backend APIs & rules engine | `WFMBackend/src/main/java/.../vision/` |
| Vision table schema (Flyway) | `WFMBackend/src/main/resources/db/migration/V28__vision_demo.sql`, `V29__vision_multi_photo_per_slot.sql` |
| Mobile upload & validation UI | `WFMMobile/src/data/api/visionService.ts`, `TaskPhotoValidationSection.tsx` |
| API smoke test | `scripts/test-vision-api.ps1` |

At **build time**, Gradle copies the JSON configs from here into WFMBackend classpath resources. Those generated copies are **gitignored** — edit files here, not under `WFMBackend/src/main/resources/vision/`.

---

## Folder layout

```
AIVision/
├── README.md                 ← you are here
├── assets/                   ← SOURCE OF TRUTH (commit this)
│   ├── Images/               ← Demo photos for manual / emulator testing
│   ├── postman/              ← UIM inventory stub API collections
│   └── validation/
│       ├── validation-rules.json
│       ├── mock-inventory.json
│       ├── demo-analysis-stubs.json
│       ├── sql/                ← Flyway migrations (V5, V6)
│       └── prompts/            ← Future guided-capture prompts
└── docs/                     ← Design docs, POC explainer, roadmap
```

**Do not create duplicate folders** such as `AIVision/Images/` or `AIVision/postman/` at the repo root — use `assets/` only.

---

## The three demo tasks

| Step | Task | Technician (demo) | AI validation? | Photo slots |
|------|------|-------------------|----------------|-----------|
| 1 | Feasibility & Site Survey | Emily Foster | Evidence only | 3 (cabinet, premise, route) |
| 2 | Drop Fiber & Splice | Luis Ramirez | Yes | 3 (cable spec, manufacturer, routing) |
| 3 | ONT Install & Activation | **Jordan Hayes** | Yes | 4 (serial, mounted, meter, activation) |

**Active demo task:** Step 3 — ONT Install (`taskInstanceId: 7ff4f6e53261782ba341ff25`)

Login: `jordan.hayes@wfm.local` / `tech123`

---

## How validation works

```
Technician opens task
    → Mobile loads Validation Profile (GET /validation-profile)
    → Upload photos per evidence group (POST /photos)
    → Rules engine evaluates each photo (POST /photos/{id}/validate)
    → PASS or FAIL shown on mobile
    → All groups pass → evaluate task (POST /tasks/{id}/evaluate)
    → canComplete: true → task can be marked Complete
```

**AI today:** `DemoVisionProvider` returns fixed facts from `demo-analysis-stubs.json` (ignores image pixels). The **workflow, rules engine, PASS/FAIL, and completion gate are real**; Azure Vision/OCR and live UIM are the next integrations.

**Rules:** Defined in `validation-rules.json`. Loaded by `taskDefinitionId` (applies to all tasks of that type). Engines: OCR, vision, inventory, metadata, hash, cross-evidence. Only rules with `enabledInM1: true` run in the demo.

---

## Quick start

### 1. Build backend (copies assets automatically)

```bash
cd WFMBackend
./gradlew build
# or manually:
./gradlew copyVisionAssets
```

This copies JSON → `WFMBackend/src/main/resources/vision/` (generated, gitignored).

The vision tables are tracked backend migrations (`V28__vision_demo.sql`, `V29__vision_multi_photo_per_slot.sql`) under `WFMBackend/src/main/resources/db/migration/`. Edit them there and use the next free version number in that folder; nothing is copied from AIVision.

### 2. Run API smoke test

```powershell
.\scripts\test-vision-api.ps1
```

### 3. Demo on mobile

1. Start backend + WFMMobile (see root `README.md`).
2. Login as `jordan.hayes@wfm.local` / `tech123`.
3. Open **ONT Install & Activation** → tap **Start**.
4. For each slot, tap **Demo** (bundled images) or use Camera / Gallery.
5. Confirm **PASS** on all 4 slots (`4/4 passed`); tap **Complete** only when all pass.

Bundled demo images ship in `WFMMobile/assets/vision-demo/` (no emulator gallery required).

---

## ONT demo photos (Step 3)

| Slot | Evidence group | Bundled (Demo button) | Source originals (`assets/Images/`) |
|------|----------------|----------------------|-------------------------------------|
| 1 | ONT Serial Label | `ont-serial-label.jpg` | `CPS or CX Battery details.jpeg` |
| 2 | Mounted ONT | `ont-mounted.jpg` | `ONT-02-Mounted-ONT-PON-Connected.jpg` |
| 3 | Power Meter | `power-meter.jpg` | `ONT-03-Fiber-Distribution-Internal.jpg` |
| 4 | Activation Screen | `activation-screen.jpg` | `ONT-04-Activation-Screen-Success.jpg` |

Optional: push originals to emulator gallery via `scripts/push-demo-images-to-android.ps1`.

---

## API reference

Base path: `/api/v1/vision` (JWT required except `/health`)

| Method | Endpoint | Purpose |
|--------|----------|---------|
| `GET` | `/health` | Service health, demo mode |
| `GET` | `/tasks/{id}/validation-profile` | Required photos + rules for task |
| `GET` | `/tasks/{id}/assigned-inventory` | Mock UIM device assignment |
| `POST` | `/tasks/{id}/photos` | Upload photo (multipart) |
| `GET` | `/tasks/{id}/photos` | List uploaded photos |
| `GET` | `/photos/{id}/content` | Download image bytes |
| `POST` | `/photos/{id}/validate` | Run rules → PASS/FAIL for one photo |
| `POST` | `/tasks/{id}/evaluate` | Evaluate all groups → `canComplete` |

---

## Editing validation rules

1. Edit `assets/validation/validation-rules.json` (task photos, rules, `enabledInM1` flags).
2. Edit `assets/validation/demo-analysis-stubs.json` for demo AI facts per `photoType`.
3. Edit `assets/validation/mock-inventory.json` for assigned serials / cable expectations.
4. Rebuild backend: `cd WFMBackend && ./gradlew copyVisionAssets`
5. Restart WFMBackend and re-test.

**Adding a new rule:** Use existing `expression` operators (`EQUALS`, `NOT_EMPTY`, `BETWEEN`, `ALL`, `CONTAINS`, `MATCH_CONTEXT`, etc.) and set `engine` to match (`ocr`, `vision`, `inventory`, `metadata`, `cross_evidence`, `hash`, `opencv`).

---

## What to commit vs ignore

| Commit | Ignore (see root `.gitignore`) |
|--------|--------------------------------|
| `AIVision/assets/` (JSON, images) | `WFMBackend/src/main/resources/vision/` (generated) |
| `AIVision/docs/` | Build output, `.gradle/`, `node_modules/` |
| Vision Java code, Flyway migrations and mobile vision files | Runtime photo uploads, secrets, IDE files |

---

## Documentation index

| Read this | When you need… |
|-----------|----------------|
| [POC-SO-FAR-EXPLAINER.md](docs/POC-SO-FAR-EXPLAINER.md) | **Start here** — real vs mock, demo script, post-demo targets |
| [BUILD-STATUS-AND-NEXT-STEPS.md](docs/BUILD-STATUS-AND-NEXT-STEPS.md) | Technical status, mocked vs real table, phased task backlog |
| [AI-ASSISTED-FIELD-INSPECTION-PLATFORM.html](docs/AI-ASSISTED-FIELD-INSPECTION-PLATFORM.html) | Official project name, problem, solution, architecture |
| [AI-VISION-PROJECT-DESIGN-AND-PROGRESS.html](docs/AI-VISION-PROJECT-DESIGN-AND-PROGRESS.html) | Full design, flow, gaps, stakeholder demo guide |
| [AI-VISION-DEMO-CLARITY-AND-DISCUSSION.html](docs/AI-VISION-DEMO-CLARITY-AND-DISCUSSION.html) | Demo vs production, discussion points (camera, GPS, offline) |
| [TASK-VALIDATION-RULES.html](docs/TASK-VALIDATION-RULES.html) | Per-task rule and photo-type detail |
| [VISION-ARCHITECTURE-EXPLAINED.html](docs/VISION-ARCHITECTURE-EXPLAINED.html) | Architecture rationale and alternatives |

---

## Inventory (UIM mock)

- **Config:** `assets/validation/mock-inventory.json`
- **Postman:** `assets/postman/mock_inventory_APIs.json`
- **Live stub:** `WFMInventoryStub` on port `7001`

ONT serial for demo: **41444** (must match stub + `mock-inventory.json`).

---

## Deferred (post-M1 demo)

See [BUILD-STATUS-AND-NEXT-STEPS.md](docs/BUILD-STATUS-AND-NEXT-STEPS.md) for the full phased backlog. Summary:

- Real Azure Vision / OCR (`AzureVisionProvider`)
- Live Oracle UIM inventory (replace mock JSON)
- Server-side completion gate (today: mobile only)
- In-app camera with live GPS / offline queue
- Guided capture overlays (`assets/validation/prompts/`)
- Fraud AI rules (`enabledInM1: false` in config)
- Supervisor review UI in WFMApp
- Evidence / evaluation persistence tables (schema exists)

---

## Related

- Root repo setup: [../README.md](../README.md)
- WFMBackend: [../WFMBackend/README.md](../WFMBackend/README.md)
- WFMMobile: [../WFMMobile/README.md](../WFMMobile/README.md)
