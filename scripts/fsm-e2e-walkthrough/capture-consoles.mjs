#!/usr/bin/env node
/**
 * Capture each FSM E2E step from:
 *  - Admin order detail
 *  - Admin Tasks console (technician queue view)
 *  - BPMN designer (once)
 *
 * Note: Expo web currently crashes (codegenNativeComponent) so native mobile
 * screenshots need a device/simulator; Tasks console is used as the tech view.
 */
import { createRequire } from "node:module";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "../..");
const require = createRequire(path.join(ROOT, "scripts/bpmn-spine-demo/package.json"));
const { chromium } = require("playwright");

const OUT = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough/screenshots/console");
const META_PATH = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough/meta-console.json");
const MANIFEST = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough/console-manifest.json");

const ADMIN = process.env.WFMAPP_URL ?? "http://127.0.0.1:3000";
const BPMN = process.env.WFMAPP_BPMN_URL ?? "http://127.0.0.1:3100";
const API = process.env.WFM_URL ?? "http://127.0.0.1:8080";

const STAGE_BY_TASK = {
  "Review / Override assignment": { n: 1, stage: "2 Assign" },
  "Accept task (technician)": { n: 2, stage: "2 Assign" },
  "Feasibility analysis": { n: 3, stage: "3 Planning" },
  "Design and network plan": { n: 4, stage: "3 Planning" },
  "Generate BOM": { n: 5, stage: "3 Planning" },
  "Fetch / review plan (mobile)": { n: 6, stage: "3 Planning" },
  "Reserve / block asset": { n: 7, stage: "4 Assets" },
  "Suggest alternate location / ETA": { n: 8, stage: "4 Assets" },
  "Collect asset (scan / confirm)": { n: 9, stage: "4 Assets" },
  "Execute work / installation": { n: 10, stage: "4 Field" },
  "Capture photos and job details": { n: 11, stage: "4 Field" },
  "Manual audit": { n: 12, stage: "5 Audit" },
};

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function api(method, url, body, token) {
  const headers = { "Content-Type": "application/json" };
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(url, {
    method,
    headers,
    body: body != null ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`${method} ${url} → ${res.status}: ${text.slice(0, 400)}`);
  return text ? JSON.parse(text) : null;
}

function slug(name) {
  return String(name)
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-|-$/g, "")
    .slice(0, 48);
}

async function createProcess(adminToken) {
  const defs = await api("GET", `${API}/bpmn/process-definitions`, null, adminToken);
  const defn = defs.find((d) => d.process_key === "fsm_e2e_full");
  if (!defn) throw new Error("fsm_e2e_full missing");
  const ext = `fsm-console-caps-${Date.now()}`;
  const order = await api(
    "POST",
    `${API}/orders`,
    {
      external_id: ext,
      source: "presentation",
      description: "Console capture walkthrough — 42 Oak Lane",
      payload: {
        category: "demo",
        serviceType: "fsm",
        serviceSubtype: "console_capture",
        customer: "Thornton Family",
        address: "42 Oak Lane, Springfield",
      },
      priority: "high",
      customer_id: "demo-customer-thornton",
      tenant_id: "default",
    },
    adminToken
  );
  const ex = await api(
    "POST",
    `${API}/processes/execute`,
    {
      process_id: "fsm_e2e_full",
      order_id: order.id,
      process_definition_id: defn.id,
      priority: "high",
      auto_assign_tasks: true,
      input_data: {
        dispatcherReviewRequired: true,
        taskAccepted: true,
        assetAvailable: true,
        auditRequired: true,
      },
    },
    adminToken
  );
  const tasks = await api(
    "GET",
    `${API}/process-instances/${ex.process_instance_id}/task-instances`,
    null,
    adminToken
  );
  const open = (tasks || []).filter(
    (t) => !["completed", "cancelled", "failed", "closed"].includes(t.status)
  );
  const meta = {
    order_id: order.id,
    external_id: ext,
    process_instance_id: ex.process_instance_id,
    definition_id: defn.id,
    admin_url: `${ADMIN}/orders/${order.id}`,
    tasks_url: `${ADMIN}/tasks`,
    dispatch_url: `${ADMIN}/dispatch`,
    bpmn_url: `${BPMN}/modelling/definitions`,
    first_task: open[0]
      ? {
          id: open[0]._id,
          name: open[0].name,
          tech_email: open[0].technician_email,
          tech_name: open[0].technician_name,
        }
      : null,
  };
  fs.writeFileSync(META_PATH, JSON.stringify(meta, null, 2));
  console.log("Created", meta.external_id, "→", meta.first_task?.name);
  return meta;
}

async function shot(page, file) {
  await page.screenshot({ path: path.join(OUT, file), fullPage: false });
  return file;
}

async function uiLogin(page, user, pass, expectPathIncludes) {
  await page.goto(`${page.url().includes("3100") ? BPMN : ADMIN}/login`, {
    waitUntil: "domcontentloaded",
  }).catch(async () => {
    await page.goto(`${ADMIN}/login`, { waitUntil: "domcontentloaded" });
  });
}

async function main() {
  fs.mkdirSync(OUT, { recursive: true });
  // clean stale blank mobile shots
  for (const f of fs.readdirSync(OUT)) {
    if (f.includes("-mobile") || f.startsWith("debug-")) {
      try {
        fs.unlinkSync(path.join(OUT, f));
      } catch {
        /* ignore */
      }
    }
  }

  const adminLogin = await api("POST", `${API}/auth/login`, {
    username: "admin",
    password: "Admin@2026!",
  });
  const adminToken = adminLogin.access_token;
  const meta = await createProcess(adminToken);

  const browser = await chromium.launch({ headless: true });
  const adminCtx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  await adminCtx.addInitScript((token) => localStorage.setItem("access_token", token), adminToken);
  const admin = await adminCtx.newPage();

  await admin.goto(`${ADMIN}/dashboard`, { waitUntil: "domcontentloaded" });
  await sleep(1500);
  if (admin.url().includes("/login")) throw new Error("Admin auth failed");

  // BPMN via dedicated UI login (designer password)
  const bpmnCtx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const bpmn = await bpmnCtx.newPage();
  await bpmn.goto(`${BPMN}/login?callbackUrl=%2Fmodelling%2Fdefinitions`, {
    waitUntil: "domcontentloaded",
  });
  await sleep(1000);
  await bpmn.getByPlaceholder(/admin@company.com|Email/i).first().fill("admin");
  await bpmn.locator("#password, input[type='password']").first().fill("#BPMNModel@2026");
  await bpmn.getByRole("button", { name: /^sign in$/i }).click();
  await sleep(2500);
  await bpmn.goto(`${BPMN}/modelling/definitions`, { waitUntil: "domcontentloaded" });
  await sleep(2000);
  const bpmnDefs = await shot(bpmn, "00-bpmn-definitions.png");
  // Prefer Edit on FSM row
  const row = bpmn.locator("tr", { hasText: /fsm_e2e_full|FSM End-to-End/i }).first();
  if (await row.count()) {
    const edit = row.getByRole("button", { name: /edit/i }).first();
    if (await edit.count()) {
      await edit.click();
      await sleep(3000);
    }
  } else {
    const anyEdit = bpmn.getByRole("button", { name: /edit/i }).first();
    if (await anyEdit.count()) {
      await anyEdit.click();
      await sleep(3000);
    }
  }
  const bpmnDiag = await shot(bpmn, "00-bpmn-diagram.png");

  const steps = [
    {
      n: 0,
      name: "BPMN catalogue / diagram",
      stage: "0 Setup",
      consoles: { bpmn_definitions: bpmnDefs, bpmn_diagram: bpmnDiag },
    },
  ];

  for (let i = 0; i < 20; i++) {
    const tasks = await api(
      "GET",
      `${API}/process-instances/${meta.process_instance_id}/task-instances`,
      null,
      adminToken
    );
    const open = (tasks || [])
      .filter((t) => !["completed", "cancelled", "failed", "closed"].includes(t.status))
      .sort((a, b) => String(a.created_at).localeCompare(String(b.created_at)));
    if (!open.length) break;

    const t = open[0];
    const info = STAGE_BY_TASK[t.name] || { n: i + 1, stage: "Task" };
    const prefix = `${String(info.n).padStart(2, "0")}-${slug(t.name)}`;
    const entry = {
      n: info.n,
      name: t.name,
      stage: info.stage,
      task_id: t._id,
      tech: t.technician_name || t.technician_email,
      consoles: {},
    };

    // 1) Work order console
    await admin.goto(meta.admin_url, { waitUntil: "domcontentloaded" });
    await sleep(1000);
    const refresh = admin.getByRole("button", { name: /refresh/i });
    if (await refresh.count()) {
      await refresh.click().catch(() => {});
      await sleep(800);
    }
    entry.consoles.admin_order = await shot(admin, `${prefix}-admin-order.png`);

    // 2) Tasks console (tech/dispatch queue)
    await admin.goto(`${ADMIN}/tasks`, { waitUntil: "domcontentloaded" });
    await sleep(1500);
    // highlight / scroll to task name if visible
    const taskHit = admin.getByText(t.name, { exact: false }).first();
    if (await taskHit.count()) {
      await taskHit.scrollIntoViewIfNeeded().catch(() => {});
      await sleep(300);
    }
    entry.consoles.admin_tasks = await shot(admin, `${prefix}-admin-tasks.png`);

    // 3) Dispatch console (every few steps + first/last)
    if (info.n === 1 || info.n === 2 || info.n === 7 || info.n === 10 || info.n === 12) {
      await admin.goto(`${ADMIN}/dispatch`, { waitUntil: "domcontentloaded" });
      await sleep(1500);
      entry.consoles.dispatch = await shot(admin, `${prefix}-dispatch.png`);
    }

    steps.push(entry);
    console.log(`captured ${info.n}: ${t.name} → ${Object.keys(entry.consoles).join(", ")}`);

    await api(
      "POST",
      `${API}/task-instances/${t._id}/complete`,
      { result: "PASS", notes: `Console capture step ${info.n}`, walkthrough: true },
      adminToken
    );
    await sleep(600);
  }

  await admin.goto(meta.admin_url, { waitUntil: "domcontentloaded" });
  await sleep(1000);
  const refresh2 = admin.getByRole("button", { name: /refresh/i });
  if (await refresh2.count()) {
    await refresh2.click().catch(() => {});
    await sleep(900);
  }
  const finalAdmin = await shot(admin, "99-admin-completed.png");
  steps.push({
    n: 99,
    name: "Process completed",
    stage: "6 Close",
    consoles: { admin_order: finalAdmin },
  });

  fs.writeFileSync(
    MANIFEST,
    JSON.stringify(
      {
        meta,
        captured_at: new Date().toISOString(),
        note:
          "Mobile Expo web crashes (codegenNativeComponent). Captured Admin Order + Tasks (+ Dispatch) per step. Use a device/simulator for native mobile shots.",
        steps,
      },
      null,
      2
    )
  );
  console.log(`Wrote ${MANIFEST}`);
  await browser.close();
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
