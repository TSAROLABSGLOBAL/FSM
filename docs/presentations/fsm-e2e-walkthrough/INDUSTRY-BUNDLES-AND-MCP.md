# Industry workflow bundles + MCP authoring

Leadership direction (follow-on to activity-routed FSM):

1. **Pre-package industry-specific workflow bundles** customers can clone and tweak with minimal change — similar to Oracle “solution packages” on top of the product.
2. **MCP-based authoring** — an MCP server so a chatbot / agent can create and deploy process flows for that tenant.

The activity-routed BPMN we are building (`fsm_activity_routed`) is the **pattern** for a package, not a one-off demo: request-type gateways, per-activity roles, editable BPMN in the designer, deploy via API.

---

## Path 1 — Industry bundles (solution packages)

### Idea

Ship a catalogue of **starter BPMN packs** by vertical. Customer picks a pack, clones it into their tenant, edits only what differs for their use cases.

| Industry example | Typical request types / paths | Roles that differ |
|------------------|-------------------------------|-------------------|
| **Telco / fiber** (current) | Feasibility · New install · Maintenance | Field eng, civil, planner, tech, auditor |
| **Electric grid** | Outage · Planned work · Inspection | Line crew, switching authority, safety officer |
| **Roofing** | Estimate · Install · Warranty callback | Estimator, crew lead, QA |
| **Plumbing** | Emergency · Scheduled install · Inspection | Dispatcher, plumber, inspector |

Same product substrate for all:

- BPMN process definitions (XML + `wfm.*` properties)
- Designer edit / version / deploy
- Activity-level `requiredSkills` + auto-assign on activation
- Service-task topics (CRM, inventory, vision, audit) reused where relevant

### What we already have

| Capability | Today |
|------------|--------|
| Store / version / deploy definitions | `POST/PUT /bpmn/process-definitions`, deploy endpoint |
| Bootstrap catalogue | `BpmnCatalogueBootstrap` (`fiber_install_full`, `fiber_install_lite`) |
| Designer UI | WFMApp BPMN mode (`:3100`) |
| Category + tags on definitions | Used for filtering / packaging metadata |
| Activity-routed template | `fsm_activity_routed` (Telco-shaped package seed) |

### Product shape (next)

```
Industry pack (e.g. "Telco Fiber")
  ├── process: feasibility_routed
  ├── process: install_routed
  ├── process: maintenance_routed   (or one process with request-type gateway)
  ├── role/skill map (field_engineer, civil_engineer, …)
  └── optional: vision slots, closure policy defaults
```

Customer flow:

1. **Browse packs** → Telco / Grid / Roofing / Plumbing  
2. **Install pack** → clone definitions into tenant (new IDs, same XML as start)  
3. **Edit in designer** → rename activities, add/remove gateways, change skills  
4. **Deploy** → active for CRM / order routing with minimal code change  

Oracle-style: we own the **solution package**; the platform stays generic.

---

## Path 2 — MCP server for process authoring

### Idea

Expose FSM process management as **MCP tools** so a chat agent can:

- List industry packs and installed definitions  
- Clone a pack or blank process  
- Propose / apply BPMN changes (add activity, set skills, set gateway conditions)  
- Validate XML / graph  
- Deploy to the tenant  

Same APIs the designer already uses — MCP is another client, not a second engine.

### Suggested MCP tools (sketch)

| Tool | Purpose |
|------|---------|
| `list_industry_packs` | Catalogue of prepackaged verticals |
| `install_pack` | Clone pack → tenant definitions |
| `list_process_definitions` | What is installed / active |
| `get_process_bpmn` | Fetch XML + orchestration flags |
| `update_process_bpmn` | Save edited XML (from agent or designer) |
| `set_activity_skills` | Patch `wfm.requiredSkills` on a user task |
| `validate_process` | Parse graph, gateway conditions, required skills |
| `deploy_process` | Activate for execution |
| `run_smoke_execute` | Optional: start with sample `requestType` and report first task |

Chat example:

> “Clone the Telco fiber pack, rename feasibility step 2 to ‘Permit check’, require skill `permit_coordinator`, and deploy.”

Agent: `install_pack` → `get_process_bpmn` → edit → `validate_process` → `deploy_process`.

### Why MCP fits

- Customers who will not open a BPMN canvas can still get a tailored flow  
- Agents stay within guarded tools (no arbitrary SQL / deploy without validate)  
- Bundles (path 1) remain the **starting point**; MCP is how power users / ops customize at scale  

---

## How to talk about this with leadership

> “Two ways to land industry process. **One:** we pre-package vertical workflows — Telco, grid, roofing, plumbing — as editable solution packs on our BPMN catalogue, the way Oracle ships solution packages; customers clone and adjust. **Two:** we expose the same catalogue over **MCP** so a chatbot can assemble and deploy a tenant’s flow. The activity-routed Telco process we’re building now is the first pack pattern: request type first, assign per activity, customer edits in designer or via agent.”

---

## Suggested sequencing

1. **Done** — Industry pack catalogue + install API; Telco pack seeds `fsm_activity_routed` (+ fiber full/lite).
2. **Done** — Designer UI: `/modelling/industry-packs` — browse, install, link to definitions.
3. **Next** — Additional packs (grid, roofing, plumbing) as BPMN + skill maps.
4. **Optional path 2** — MCP over the same install/edit/deploy APIs.

### Path 1 API (implemented)

```http
GET  /bpmn/industry-packs
GET  /bpmn/industry-packs/{packId}
POST /bpmn/industry-packs/{packId}/install
     { "deploy": false, "process_key_prefix": "", "installed_by": "admin" }
```

Install clones pack BPMN into the tenant as **draft** definitions (or **active** if `deploy: true`). Metadata includes `industryPackId`, roles, and source process key. Edit in the designer, then deploy.

**Designer UI:** `http://localhost:3100/modelling/industry-packs` (BPMN designer mode) — browse packs, install, then edit under Process Definitions.

Classpath packs: `WFMBackend/src/main/resources/bpmn/packs/*/pack.json`  
Telco available now; grid / roofing / plumbing listed as `available: false` placeholders.
