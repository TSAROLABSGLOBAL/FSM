# Activity-routed BPMN — response to leadership feedback

## What was wrong with the first demo flow

The earlier `fsm_e2e_full` process **assigned one technician up front**, then walked a single linear journey (planning → field → audit). That does not match how FSM really works.

Leadership feedback:

1. **Assignment is per activity**, not once at the start of the work order.
2. A use case such as **feasibility analysis** is itself several steps — each may need a **different specialist**.
3. From CRM, the first decision is **request type** (feasibility vs new install vs maintenance). Each type has a **different flow**.
4. The person who gets the site depends on the activity: field tech, civil engineer, network planner, or sometimes **only an approval** (no site visit).

## New process: `fsm_activity_routed`

File: `WFMApp/public/bpmn/fsm-activity-routed.bpmn`

```
CRM customer request
        │
        ▼
   Request type?
   ┌────┼────────────────┐
   │    │                │
Feasibility     New installation     Maintenance
   │                │                    │
   ▼                ▼                    ▼
4 role-specific   Planner → inventory →  Field tech →
activities        field tech → photos →  supervisor approval
(field / civil /  vision → audit → CRM
 network / approval)
```

### Feasibility path (example of “four different steps”)

| Step | Activity | Who (skill / role) |
|------|----------|--------------------|
| 1 | Site survey / access check | `field_engineer` |
| 2 | Civil / wayleave assessment | `civil_engineer` |
| 3 | Technical / network feasibility | `network_planner` |
| 4 | Feasibility approval | `planning_manager` (approval state — not necessarily on site) |

Only when that activity **activates** does auto-assign look for someone with that skill.

### New installation path

Different journey: design (planner) → BOM/assets (inventory) → field install (technician) → photos → vision/audit → CRM.

### Maintenance path

Short path: diagnose/repair (technician) → closure approval (supervisor) → CRM.

## How assignment works now

- Process flag: `wfm.autoAssign=true` + `wfm.taskMaterialization=on_activation`
- Each user task declares `wfm.requiredSkills` (and `camunda:candidateGroups`)
- When the previous activity completes, the next task is created and **smart auto-assign** runs using **that task’s skills** — not a single engineer for the whole order

Parser support: `BpmnXmlParser` / `BpmnProcessGraph` now read `wfm.requiredSkills` and `candidateGroups` into `required_skills`.

## How to demo to the boss

1. Designer → Process Definitions → **FSM activity-routed (by request type)** → Edit (show three branches)
2. Create work order with payload / execute input:
   - Feasibility: `"requestType": "feasibility"`
   - New install: `"requestType": "new_install"` (or default)
   - Maintenance: `"requestType": "maintenance"`
3. Show first open task is **activity 1 of that path** (e.g. Site survey), not a global “Auto Assign”

### Talk track (one minute)

> “From CRM we don’t assign a tech first — we decide **what kind of request** this is. Feasibility is four activities: field survey, civil, network, then a planning-manager **approval**. Each activity activates on its own and picks the right role. New install and maintenance take completely different paths. Sometimes the ‘assignee’ is only an approver — no site visit.”

## Runtime note (local)

Request-type routing needs the **embedded** BPMN engine (graph + gateway conditions). Spiff on `:8100` is optional; if Spiff is down and `BPMN_ENGINE_TYPE=spiff`, the backend falls back to a flat task list and always opens the first user task.

```bash
export BPMN_ENGINE_TYPE=embedded
```

## Still true from the earlier demo

- BPMN owns the journey; Java runs service tasks (vision, audit, inventory, CRM)
- Dispatchers can still override assignment on a given task
- Mobile / admin still execute the **current** user task only

## Follow-on leadership direction

Pre-packaged **industry workflow bundles** (clone + edit) and optional **MCP chatbot authoring** of process flows. See `INDUSTRY-BUNDLES-AND-MCP.md`.
