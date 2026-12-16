#!/usr/bin/env node
/**
 * Re-capture each FSM step with the current task highlighted, plus:
 *  - Technician Accept phone UI
 *  - Technician Photo upload phone UI
 *  - Admin task detail modal (Accept + Photos steps)
 */
import { createRequire } from "node:module";
import fs from "node:fs";
import path from "node:path";
import http from "node:http";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "../..");
const require = createRequire(path.join(ROOT, "scripts/bpmn-spine-demo/package.json"));
const { chromium } = require("playwright");

const OUT = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough/screenshots/console");
const META_PATH = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough/meta-console.json");
const MANIFEST = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough/console-manifest.json");
const PRES = path.join(ROOT, "docs/presentations/fsm-e2e-walkthrough");

const ADMIN = "http://127.0.0.1:3000";
const API = "http://127.0.0.1:8080";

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

/** Different person per activity — shows activity-based assignment in the deck. */
const TECH_BY_TASK = {
  "Review / Override assignment": "Jordan Hayes",
  "Accept task (technician)": "Jordan Hayes",
  "Feasibility analysis": "Emily Foster",
  "Design and network plan": "Hannah Keller",
  "Generate BOM": "Tyler Anderson",
  "Fetch / review plan (mobile)": "Hannah Keller",
  "Reserve / block asset": "Luis Ramirez",
  "Suggest alternate location / ETA": "Luis Ramirez",
  "Collect asset (scan / confirm)": "Mei Lin",
  "Execute work / installation": "Jordan Hayes",
  "Capture photos and job details": "Luis Ramirez",
  "Manual audit": "Emily Foster",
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

async function highlight(page, taskName) {
  await page.evaluate((name) => {
    document.querySelectorAll("[data-demo-hl]").forEach((el) => {
      el.style.outline = "";
      el.style.outlineOffset = "";
      el.style.background = "";
      el.style.boxShadow = "";
      el.removeAttribute("data-demo-hl");
    });
    const tipOld = document.getElementById("demo-hl-tip");
    if (tipOld) tipOld.remove();

    const nodes = Array.from(
      document.querySelectorAll("h1,h2,h3,h4,h5,p,span,td,div,button,a,label")
    );
    const matches = nodes.filter((el) => {
      const t = (el.textContent || "").replace(/\s+/g, " ").trim();
      if (t !== name && !t.startsWith(name)) return false;
      // prefer leaf-ish nodes
      return el.children.length <= 2;
    });
    // Prefer shortest exact-ish match
    matches.sort((a, b) => (a.textContent || "").length - (b.textContent || "").length);
    const chosen = matches.slice(0, 4);
    chosen.forEach((el) => {
      el.setAttribute("data-demo-hl", "1");
      el.style.outline = "3px solid #F59E0B";
      el.style.outlineOffset = "4px";
      el.style.background = "rgba(245, 158, 11, 0.28)";
      el.style.boxShadow = "0 0 0 8px rgba(245, 158, 11, 0.25)";
      try {
        el.scrollIntoView({ block: "center", behavior: "instant" });
      } catch {
        el.scrollIntoView();
      }
    });
    const tip = document.createElement("div");
    tip.id = "demo-hl-tip";
    tip.textContent = `▶ Current BPMN task: ${name}`;
    tip.style.cssText =
      "position:fixed;top:14px;right:14px;z-index:2147483647;background:#F59E0B;color:#111;padding:10px 14px;border-radius:10px;font:700 14px/1.3 system-ui;box-shadow:0 10px 30px rgba(0,0,0,.3);max-width:360px";
    document.body.appendChild(tip);
  }, taskName);
  await sleep(250);
}

async function shot(page, file) {
  await page.screenshot({ path: path.join(OUT, file), fullPage: false });
  return file;
}

async function createProcess(token) {
  const defs = await api("GET", `${API}/bpmn/process-definitions`, null, token);
  const defn = defs.find((d) => d.process_key === "fsm_e2e_full");
  const ext = `fsm-hl-${Date.now()}`;
  const order = await api(
    "POST",
    `${API}/orders`,
    {
      external_id: ext,
      source: "presentation",
      description: "Highlighted console walkthrough",
      payload: {
        category: "demo",
        serviceType: "fsm",
        serviceSubtype: "highlight",
        customer: "Thornton Family",
        address: "42 Oak Lane, Springfield",
      },
      priority: "high",
      customer_id: "demo-customer-thornton",
      tenant_id: "default",
    },
    token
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
    token
  );
  const meta = {
    order_id: order.id,
    external_id: ext,
    process_instance_id: ex.process_instance_id,
    definition_id: defn.id,
    admin_url: `${ADMIN}/orders/${order.id}`,
  };
  fs.writeFileSync(META_PATH, JSON.stringify(meta, null, 2));
  return meta;
}

async function openTaskModal(page, taskName, orderId) {
  await page.goto(`${ADMIN}/tasks`, { waitUntil: "domcontentloaded" });
  await sleep(1500);
  const search = page.getByPlaceholder(/search tasks/i);
  if (await search.count()) {
    await search.fill(taskName);
    await sleep(800);
  }
  // Click eye on a row that mentions both task name and order id if possible
  const row = page.locator("tr", { hasText: taskName }).filter({ hasText: orderId.slice(0, 8) }).first();
  const rowAny = page.locator("tr", { hasText: taskName }).first();
  const target = (await row.count()) ? row : rowAny;
  if (await target.count()) {
    const eye = target.locator("button").last();
    await eye.click();
    await sleep(1500);
    return true;
  }
  return false;
}

async function listTechnicians(token) {
  const raw = await api("GET", `${API}/technicians?limit=50`, null, token);
  const list = Array.isArray(raw) ? raw : raw?.items || raw?.data || [];
  const byName = new Map();
  for (const t of list) {
    const name = t.name || t.full_name;
    if (name) byName.set(name, t);
  }
  return byName;
}

async function assignTech(token, taskId, techId) {
  await api(
    "PUT",
    `${API}/task-instances/${taskId}`,
    {
      assigned_technician_id: techId,
      assignment_source: "manual",
      assignment_reason: "presentation: different assignee per activity",
      assignment_actor: "walkthrough",
    },
    token
  );
}

async function main() {
  fs.mkdirSync(OUT, { recursive: true });
  const login = await api("POST", `${API}/auth/login`, {
    username: "admin",
    password: "Admin@2026!",
  });
  const token = login.access_token;
  const techsByName = await listTechnicians(token);
  const meta = await createProcess(token);

  const browser = await chromium.launch({ headless: true });
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  await ctx.addInitScript((t) => localStorage.setItem("access_token", t), token);
  const page = await ctx.newPage();
  await page.goto(`${ADMIN}/dashboard`, { waitUntil: "domcontentloaded" });
  await sleep(1000);

  // Static technician phone UIs (different people for Accept vs Photos)
  const staticServer = http.createServer((req, res) => {
    const file =
      req.url?.includes("photos")
        ? path.join(PRES, "tech-photos.html")
        : path.join(PRES, "tech-accept.html");
    res.writeHead(200, { "Content-Type": "text/html" });
    res.end(fs.readFileSync(file));
  });
  await new Promise((r) => staticServer.listen(8766, "127.0.0.1", r));
  const phone = await browser.newPage({ viewport: { width: 430, height: 860 } });
  await phone.goto(
    "http://127.0.0.1:8766/accept?tech=" + encodeURIComponent("Jordan Hayes"),
    { waitUntil: "domcontentloaded" }
  );
  await sleep(400);
  await phone.screenshot({ path: path.join(OUT, "special-tech-accept.png") });
  await phone.goto(
    "http://127.0.0.1:8766/photos?tech=" + encodeURIComponent("Luis Ramirez"),
    { waitUntil: "domcontentloaded" }
  );
  await sleep(400);
  await phone.screenshot({ path: path.join(OUT, "special-tech-photos.png") });
  console.log("captured technician Accept + Photos phone UIs (different assignees)");

  const steps = [
    {
      n: 0,
      name: "Technician consoles (Accept + Photos)",
      stage: "0 Setup",
      consoles: {
        tech_accept: "special-tech-accept.png",
        tech_photos: "special-tech-photos.png",
        bpmn_diagram: "00-bpmn-diagram.png",
        dispatch: "00-dispatch-console.png",
      },
    },
  ];

  for (let i = 0; i < 20; i++) {
    const tasks = await api(
      "GET",
      `${API}/process-instances/${meta.process_instance_id}/task-instances`,
      null,
      token
    );
    const open = (tasks || [])
      .filter((t) => !["completed", "cancelled", "failed", "closed"].includes(t.status))
      .sort((a, b) => String(a.created_at).localeCompare(String(b.created_at)));
    if (!open.length) break;
    const t = open[0];
    const info = STAGE_BY_TASK[t.name] || { n: i + 1, stage: "Task" };
    const desiredName = TECH_BY_TASK[t.name];
    const desired = desiredName ? techsByName.get(desiredName) : null;
    if (desired) {
      const techId = desired.id || desired.technician_id;
      try {
        await assignTech(token, t._id || t.id, techId);
        await sleep(300);
      } catch (err) {
        console.warn("assign failed for", t.name, err.message);
      }
    }
    // refresh task after assign
    const refreshed = await api(
      "GET",
      `${API}/task-instances/${t._id || t.id}`,
      null,
      token
    );
    const techLabel =
      refreshed?.technician_name ||
      refreshed?.assigned_technician_name ||
      desiredName ||
      t.technician_name ||
      t.technician_email;

    const prefix = `${String(info.n).padStart(2, "0")}-${slug(t.name)}`;
    const entry = {
      n: info.n,
      name: t.name,
      stage: info.stage,
      task_id: t._id || t.id,
      tech: techLabel,
      consoles: {},
    };

    // Order page + highlight
    await page.goto(meta.admin_url, { waitUntil: "domcontentloaded" });
    await sleep(1000);
    const refresh = page.getByRole("button", { name: /refresh/i });
    if (await refresh.count()) {
      await refresh.click().catch(() => {});
      await sleep(800);
    }
    await highlight(page, t.name);
    entry.consoles.admin_order = await shot(page, `${prefix}-admin-order.png`);

    // Tasks list + highlight
    await page.goto(`${ADMIN}/tasks`, { waitUntil: "domcontentloaded" });
    await sleep(1200);
    const search = page.getByPlaceholder(/search tasks/i);
    if (await search.count()) {
      await search.fill(t.name);
      await sleep(700);
    }
    await highlight(page, t.name);
    entry.consoles.admin_tasks = await shot(page, `${prefix}-admin-tasks.png`);

    // Special: open task detail modal for Accept + Photos
    if (t.name === "Accept task (technician)" || t.name === "Capture photos and job details") {
      const opened = await openTaskModal(page, t.name, meta.order_id);
      if (opened) {
        await highlight(page, t.name);
        if (t.name === "Capture photos and job details") {
          const photosTab = page.getByRole("tab", { name: /photos/i });
          if (await photosTab.count()) {
            await photosTab.click();
            await sleep(800);
          }
          const vision = page.getByText(/photo validation|vision/i).first();
          if (await vision.count()) {
            await vision.scrollIntoViewIfNeeded().catch(() => {});
            await sleep(400);
          }
          entry.consoles.admin_task_detail = await shot(
            page,
            `${prefix}-admin-task-detail-photos.png`
          );
        } else {
          const complete = page.getByText(/complete task|task completion|assigned/i).first();
          if (await complete.count()) {
            await complete.scrollIntoViewIfNeeded().catch(() => {});
            await sleep(300);
          }
          entry.consoles.admin_task_detail = await shot(
            page,
            `${prefix}-admin-task-detail-accept.png`
          );
        }
        const close = page.getByRole("button", { name: /close/i }).first();
        if (await close.count()) await close.click().catch(() => {});
      }
    }

    steps.push(entry);
    console.log(`highlighted ${info.n}: ${t.name} → ${techLabel}`);

    await api(
      "POST",
      `${API}/task-instances/${t._id || t.id}/complete`,
      { result: "PASS", notes: `Highlighted capture ${info.n}`, walkthrough: true },
      token
    );
    await sleep(500);
  }

  await page.goto(meta.admin_url, { waitUntil: "domcontentloaded" });
  await sleep(1000);
  const refresh2 = page.getByRole("button", { name: /refresh/i });
  if (await refresh2.count()) {
    await refresh2.click().catch(() => {});
    await sleep(900);
  }
  await page.evaluate(() => {
    const el = document.createElement("div");
    el.id = "demo-hl-tip";
    el.textContent = "✓ All 12 user tasks completed";
    el.style.cssText =
      "position:fixed;top:14px;right:14px;z-index:2147483647;background:#22C55E;color:#052e16;padding:10px 14px;border-radius:10px;font:700 14px system-ui";
    document.body.appendChild(el);
  });
  {
    const finalAdmin = await shot(page, "99-admin-completed.png");
    steps.push({
      n: 99,
      name: "Process completed",
      stage: "6 Close",
      consoles: { admin_order: finalAdmin },
    });
  }

  fs.writeFileSync(
    MANIFEST,
    JSON.stringify(
      {
        meta,
        captured_at: new Date().toISOString(),
        note:
          "Each step highlights the active task (amber) and uses a different technician assignee to show activity-based assignment.",
        steps,
      },
      null,
      2
    )
  );
  console.log("Wrote", MANIFEST);
  staticServer.close();
  await browser.close();
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
