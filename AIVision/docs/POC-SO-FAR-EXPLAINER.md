# What We Built — Plain-Language Explainer

**Audience:** Team, product owners, stakeholders  
**Platform name:** AI-Assisted Field Inspection & Validation Platform  
**Demo:** ONT Install on work order **WFM-FIBR-2025-0008**  
**Last updated:** July 2026

---

## One-minute answers

| Question | Answer |
|----------|--------|
| **Did we use real AI?** | **No.** Facts come from a JSON stub (`demo-analysis-stubs.json`). The image pixels are not analyzed. |
| **Is the workflow real?** | **Yes.** Upload → store → validate → PASS/FAIL → block Complete until all pass. |
| **Is the rules engine real?** | **Yes.** Rules load from `validation-rules.json` and run on the backend. |
| **Is inventory real?** | **No.** Serial **41444** comes from `mock-inventory.json` (stand-in for UIM). |
| **Can we demo today?** | **Yes** — all 4 ONT photo slots validate and Complete is gated. |

---

## What we are building (the big picture)

Today, managers manually review technician photos. We are building:

```
Technician collects evidence (photos)
        ↓
System extracts facts (AI — stubbed for now)
        ↓
Rules engine checks facts (inventory, ranges, GPS, etc.)
        ↓
PASS or FAIL on each evidence group
        ↓
All pass → task can be completed
```

**“AI Vision” is one service inside this platform** — not the whole product name.

---

## What is REAL vs what is MOCKED

### Real — show these in the demo

| What | Why it matters |
|------|----------------|
| Task from WFM (My Tasks) | Real work order and technician assignment |
| Required photos list | Driven by task type config, served by API |
| Photo upload to server | Stored in database + disk; survives app restart |
| Rules engine | Config-driven PASS/FAIL (serial match, dBm range, etc.) |
| PASS/FAIL badges on mobile | After each upload, backend validates |
| Complete button blocked | Until all 4 ONT groups pass |
| Work order GPS / schedule | Read from database (task + order), not a static JSON file |
| Demo button on mobile | Bundled sample images — reliable on emulator |

### Mocked — say this clearly in the demo

| What | What we use instead | Future |
|------|---------------------|--------|
| Reading the photo (OCR / vision) | Fixed JSON per photo type | Azure Computer Vision / Document Intelligence |
| Inventory (ONT serial 41444) | `mock-inventory.json` | Live Oracle UIM API |
| Fraud / screen-replay detection | Rules exist but disabled for M1 | Enable when model + policy ready |
| Manager review queue | Not built | WFMApp supervisor screen |

**Script line:**  
*“The workflow and rules are production-shaped. AI facts are simulated so we can demo the full loop before Azure is connected.”*

---

## What happens when Jordan uploads a photo

```mermaid
sequenceDiagram
    participant Tech as Mobile App
    participant API as WFM Backend
    participant Stub as DemoVisionProvider
    participant Rules as Rules Engine
    participant Inv as Mock Inventory

    Tech->>API: POST /tasks/{id}/photos
    API->>API: Save to task_photos + disk
    API-->>Tech: photo id

    Tech->>API: POST /photos/{id}/validate
    API->>Stub: analyze(photoType, image bytes)
    Note over Stub: Ignores pixels; reads demo-analysis-stubs.json
    Stub-->>API: facts (e.g. serialNumber=41444)
    API->>Inv: get assignment for task
    Inv-->>API: expected serial 41444
    API->>Rules: run enabledInM1 rules
    Rules-->>API: PASS / FAIL
    API-->>Tech: pass, message, extracted vs expected
    Tech->>Tech: Show PASS badge

    Note over Tech,API: On Complete → POST /tasks/{id}/evaluate
    API-->>Tech: canComplete true only if all slots pass
```

---

## ONT demo — 4 evidence groups

Login: `jordan.hayes@wfm.local` / `tech123`  
Task: **ONT Install & Activation** → tap **Start**

| # | Evidence group | Tap **Demo** uses | Stub checks |
|---|----------------|-------------------|-------------|
| 1 | ONT Serial Label | `ont-serial-label.jpg` | Serial matches **41444** |
| 2 | Mounted ONT | `ont-mounted.jpg` | Device mounted, PON connected |
| 3 | Power Meter | `power-meter.jpg` | **-18.5 dBm** in allowed range |
| 4 | Activation Screen | `activation-screen.jpg` | Status **SUCCESS** |

When all show **PASS**, header reads **4/4 passed** and **Complete** is allowed.

---

## Progress checklist (M1)

```
[✅] Slot 1 — ONT Serial Label     → upload → validate → PASS/FAIL
[✅] Slot 2 — Mounted ONT           → upload → validate → PASS/FAIL
[✅] Slot 3 — Power Meter           → upload → validate → PASS/FAIL
[✅] Slot 4 — Activation Screen     → upload → validate → PASS/FAIL
[✅] Task evaluate                  → canComplete when all pass
[✅] Mobile Complete gate           → blocked until validation passes
[✅] Config-driven rules engine     → validation-rules.json
[ ] Real Azure / OCR                → not connected
[ ] Live UIM inventory              → mock JSON today
[ ] Server-side Complete enforcement → mobile only today
[ ] Supervisor review in WFMApp     → not built
```

---

## After the demo — planned next steps

These are the **targets once M1 is shown to stakeholders**. Full detail with IDs and priorities: [BUILD-STATUS-AND-NEXT-STEPS.md](./BUILD-STATUS-AND-NEXT-STEPS.md).

### Immediate (1–2 weeks)

- Rehearse demo; keep smoke test green (`scripts/test-vision-api.ps1`).
- Optional: walk through Site Survey and Drop Fiber tasks (configured, not primary demo).

### Short term (1–2 months)

| Target | Outcome |
|--------|---------|
| **Real AI provider** | Azure reads actual labels, meters, screens |
| **Live inventory** | Serial match against UIM, not mock JSON |
| **Server completion gate** | Cannot complete task via API if validation fails |

### Medium term (2–4 months)

| Target | Outcome |
|--------|---------|
| Guided capture | On-screen hints (“frame the serial label”) |
| In-app camera + GPS | Metadata captured at shutter time |
| Offline queue | Upload when back online |
| Durable photo storage | Cloud blob, not local Docker disk |

### Longer term

| Target | Outcome |
|--------|---------|
| Supervisor review UI | Managers approve / reject / override |
| More task types | Pole, rack, server, splice — same platform |
| Fraud rules | Screen replay, duplicate photos, GPS anomalies |
| Config governance | Safe way to change rules in production |

---

## How to run the demo (step by step)

1. Backend on `http://localhost:8080` (Docker or local Spring Boot).
2. Mobile: `EXPO_PUBLIC_USE_MOCK=false`, `EXPO_PUBLIC_WFM_BACKEND_URL=http://localhost:8080`.
3. `npx expo start -c` in `WFMMobile`.
4. Login as Jordan → open ONT task → **Start**.
5. For each slot, tap **Demo** → wait for **PASS**.
6. Tap **Complete** when **4/4 passed**.
7. Explain: workflow real, AI stubbed, Azure + UIM are next.

---

## Files to know

| If you want… | Open |
|--------------|------|
| This summary | `AIVision/docs/POC-SO-FAR-EXPLAINER.md` |
| Technical status + task backlog | `AIVision/docs/BUILD-STATUS-AND-NEXT-STEPS.md` |
| Fake AI responses | `AIVision/assets/validation/demo-analysis-stubs.json` |
| Rules & required photos | `AIVision/assets/validation/validation-rules.json` |
| Mock inventory | `AIVision/assets/validation/mock-inventory.json` |
| Mobile UI | `WFMMobile/.../TaskPhotoValidationSection.tsx` |
| API test | `scripts/test-vision-api.ps1` |

---

## Presentation sentences

**What we did:**  
We built an AI-assisted field inspection workflow for fiber ONT install: required evidence on mobile, real server upload, a config-driven rules engine, and PASS/FAIL with completion gating — using simulated AI facts for the demo.

**What is mocked:**  
OCR/vision output and inventory assignments. The stub always returns the right facts for a PASS demo; fail scenarios exist in config for API testing only.

**What is next:**  
Connect Azure for real image analysis, connect live UIM for inventory, enforce validation on the server, then guided capture and supervisor review.
