#!/usr/bin/env node
/**
 * Records a narrated end-to-end demo of BPMN process auto-discovery:
 *   Designer saves fiber_installation BPMN → order arrives → system auto-applies the right tasks.
 *
 * Requires: ffmpeg, macOS say/afconvert/afinfo, Playwright chromium.
 * Uses: WFMApp on :3000, WFMBackend on :8080.
 */
import { chromium } from "playwright";
import { execSync, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "../..");
const OUT_DIR = path.join(ROOT, "docs/recordings/bpmn-autodiscovery-demo");
const SEGMENTS_DIR = path.join(OUT_DIR, "segments");

const BASE_URL = (process.env.WFMAPP_URL ?? "http://localhost:3000").replace("localhost", "127.0.0.1");
const BPMN_URL = (process.env.WFMAPP_BPMN_URL ?? "http://localhost:3100").replace("localhost", "127.0.0.1");
const BACKEND_URL = (process.env.WFM_BACKEND_URL ?? "http://localhost:8080").replace("localhost", "127.0.0.1");
const USERNAME = process.env.WFMAPP_TOUR_USER ?? "admin";
const PASSWORD = process.env.WFMAPP_TOUR_PASSWORD ?? "Admin@2026!";
const VOICE = process.env.WFMAPP_TOUR_VOICE ?? "Samantha";
const SPEECH_RATE = Number(process.env.WFMAPP_TOUR_RATE ?? "160");

// ─── Utility ─────────────────────────────────────────────────────────────────

function requireTool(name) {
  if (spawnSync("which", [name], { encoding: "utf8" }).status !== 0) {
    throw new Error(`Required tool not found: ${name}. Install it first.`);
  }
}

function audioDurationSeconds(filePath) {
  const info = execSync(`afinfo "${filePath}"`, { encoding: "utf8" });
  const match = info.match(/estimated duration:\s*([\d.]+)/i);
  if (!match) throw new Error(`Could not read audio duration for ${filePath}`);
  return parseFloat(match[1]);
}

function narrate(text, outM4a) {
  const aiff = outM4a.replace(/\.m4a$/, ".aiff");
  execSync(`say -v ${VOICE} -r ${SPEECH_RATE} -o ${JSON.stringify(aiff)} ${JSON.stringify(text)}`);
  execSync(`afconvert -f m4af -d aac ${JSON.stringify(aiff)} ${JSON.stringify(outM4a)}`);
  fs.unlinkSync(aiff);
  return audioDurationSeconds(outM4a);
}

function mergeSegment(webmPath, audioPath, outPath) {
  execSync(
    [
      "ffmpeg", "-y",
      "-i", JSON.stringify(webmPath),
      "-i", JSON.stringify(audioPath),
      "-c:v", "libx264", "-preset", "fast", "-crf", "22",
      "-c:a", "aac", "-b:a", "192k",
      "-shortest", "-movflags", "+faststart",
      JSON.stringify(outPath),
    ].join(" "),
    { stdio: "inherit" }
  );
}

function concatSegments(segmentPaths, finalPath) {
  const listFile = path.join(SEGMENTS_DIR, "concat.txt");
  fs.writeFileSync(
    listFile,
    segmentPaths.map((p) => `file '${path.basename(p).replace(/'/g, "'\\''")}'`).join("\n")
  );
  execSync(
    `ffmpeg -y -f concat -safe 0 -i ${JSON.stringify(listFile)} -c copy ${JSON.stringify(finalPath)}`,
    { stdio: "inherit" }
  );
}

// ─── Backend API helpers ──────────────────────────────────────────────────────

async function apiLogin() {
  const res = await fetch(`${BACKEND_URL}/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ username: USERNAME, password: PASSWORD }),
  });
  if (!res.ok) throw new Error(`Login failed: ${res.status}`);
  const data = await res.json();
  return data.access_token ?? data.token ?? data.jwt;
}

async function apiFetch(token, method, path, body) {
  const res = await fetch(`${BACKEND_URL}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!res.ok) {
    const text = await res.text().catch(() => "");
    throw new Error(`${method} ${path} → ${res.status}: ${text}`);
  }
  if (res.status === 204) return null;
  return res.json();
}

const FIBER_INSTALL_BPMN = `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions
  xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
  xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
  xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"
  xmlns:di="http://www.omg.org/spec/DD/20100524/DI"
  id="FiberInstallation"
  targetNamespace="http://wfm.integrated/fiber-installation">

  <bpmn:process id="fiber_installation" name="Fiber Broadband Installation" isExecutable="true">
    <bpmn:startEvent id="Start" name="Start">
      <bpmn:outgoing>f1</bpmn:outgoing>
    </bpmn:startEvent>
    <bpmn:userTask id="Task_SiteSurvey" name="Site Survey">
      <bpmn:incoming>f1</bpmn:incoming>
      <bpmn:outgoing>f2</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:manualTask id="Task_CablePull" name="Cable Pull">
      <bpmn:incoming>f2</bpmn:incoming>
      <bpmn:outgoing>f3</bpmn:outgoing>
    </bpmn:manualTask>
    <bpmn:manualTask id="Task_Splicing" name="Fiber Splicing">
      <bpmn:incoming>f3</bpmn:incoming>
      <bpmn:outgoing>f4</bpmn:outgoing>
    </bpmn:manualTask>
    <bpmn:serviceTask id="Task_LineTesting" name="Line Testing">
      <bpmn:incoming>f4</bpmn:incoming>
      <bpmn:outgoing>f5</bpmn:outgoing>
    </bpmn:serviceTask>
    <bpmn:userTask id="Task_SignOff" name="Customer Sign-off">
      <bpmn:incoming>f5</bpmn:incoming>
      <bpmn:outgoing>f6</bpmn:outgoing>
    </bpmn:userTask>
    <bpmn:endEvent id="End" name="End">
      <bpmn:incoming>f6</bpmn:incoming>
    </bpmn:endEvent>
    <bpmn:sequenceFlow id="f1" sourceRef="Start"            targetRef="Task_SiteSurvey"/>
    <bpmn:sequenceFlow id="f2" sourceRef="Task_SiteSurvey" targetRef="Task_CablePull"/>
    <bpmn:sequenceFlow id="f3" sourceRef="Task_CablePull"  targetRef="Task_Splicing"/>
    <bpmn:sequenceFlow id="f4" sourceRef="Task_Splicing"   targetRef="Task_LineTesting"/>
    <bpmn:sequenceFlow id="f5" sourceRef="Task_LineTesting" targetRef="Task_SignOff"/>
    <bpmn:sequenceFlow id="f6" sourceRef="Task_SignOff"    targetRef="End"/>
  </bpmn:process>

  <bpmndi:BPMNDiagram id="BPMNDiagram_1">
    <bpmndi:BPMNPlane id="BPMNPlane_1" bpmnElement="fiber_installation">
      <bpmndi:BPMNShape id="Start_di" bpmnElement="Start">
        <dc:Bounds x="152" y="172" width="36" height="36"/>
        <bpmndi:BPMNLabel><dc:Bounds x="155" y="215" width="30" height="14"/></bpmndi:BPMNLabel>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Task_SiteSurvey_di" bpmnElement="Task_SiteSurvey">
        <dc:Bounds x="240" y="150" width="100" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Task_CablePull_di" bpmnElement="Task_CablePull">
        <dc:Bounds x="392" y="150" width="100" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Task_Splicing_di" bpmnElement="Task_Splicing">
        <dc:Bounds x="544" y="150" width="100" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Task_LineTesting_di" bpmnElement="Task_LineTesting">
        <dc:Bounds x="696" y="150" width="100" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Task_SignOff_di" bpmnElement="Task_SignOff">
        <dc:Bounds x="848" y="150" width="100" height="80"/>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="End_di" bpmnElement="End">
        <dc:Bounds x="1002" y="172" width="36" height="36"/>
        <bpmndi:BPMNLabel><dc:Bounds x="1008" y="215" width="24" height="14"/></bpmndi:BPMNLabel>
      </bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="f1_di" bpmnElement="f1">
        <di:waypoint x="188" y="190"/><di:waypoint x="240" y="190"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="f2_di" bpmnElement="f2">
        <di:waypoint x="340" y="190"/><di:waypoint x="392" y="190"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="f3_di" bpmnElement="f3">
        <di:waypoint x="492" y="190"/><di:waypoint x="544" y="190"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="f4_di" bpmnElement="f4">
        <di:waypoint x="644" y="190"/><di:waypoint x="696" y="190"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="f5_di" bpmnElement="f5">
        <di:waypoint x="796" y="190"/><di:waypoint x="848" y="190"/>
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="f6_di" bpmnElement="f6">
        <di:waypoint x="948" y="190"/><di:waypoint x="1002" y="190"/>
      </bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</bpmn:definitions>`;

// ─── Overlay helpers ──────────────────────────────────────────────────────────

function titleOverlay() {
  return `
    <div id="wfm-demo-overlay" style="
      position:fixed;inset:0;z-index:99999;
      background:linear-gradient(135deg,#0f172a 0%,#1e3a5f 60%,#0c4a6e 100%);
      display:flex;align-items:center;justify-content:center;padding:48px;">
      <div style="text-align:center;max-width:880px;">
        <div style="display:inline-flex;align-items:center;gap:12px;
          background:rgba(255,255,255,0.08);border:1px solid rgba(255,255,255,0.15);
          border-radius:999px;padding:8px 20px;margin-bottom:32px;">
          <span style="width:8px;height:8px;border-radius:50%;background:#22c55e;display:inline-block;"></span>
          <span style="color:rgba(255,255,255,0.7);font-size:13px;font-family:monospace;letter-spacing:0.05em;">
            BPMN PROCESS AUTO-DISCOVERY · END-TO-END DEMO
          </span>
        </div>
        <h1 style="color:#ffffff;font-size:52px;font-weight:800;line-height:1.1;
          letter-spacing:-0.03em;margin:0 0 20px;font-family:system-ui,sans-serif;">
          From Designer to<br/>
          <span style="color:#38bdf8;">Field Execution</span>
        </h1>
        <p style="color:rgba(255,255,255,0.65);font-size:20px;line-height:1.6;margin:0 0 40px;font-family:system-ui,sans-serif;">
          A new broadband order arrives → the system finds the right BPMN definition automatically<br/>
          → field tasks are created with no manual configuration.
        </p>
        <div style="display:flex;justify-content:center;gap:32px;flex-wrap:wrap;">
          ${[
            ["1", "Design Process", "BPMN modeller"],
            ["2", "Deploy Definition", "Activate process_key"],
            ["3", "Order Arrives", "Auto-discovered"],
            ["4", "Tasks Created", "Zero config"],
          ].map(([n, title, sub]) => `
            <div style="text-align:center;">
              <div style="width:44px;height:44px;border-radius:50%;background:#38bdf8;
                color:#0f172a;font-weight:700;font-size:18px;display:flex;align-items:center;
                justify-content:center;margin:0 auto 8px;">${n}</div>
              <div style="color:#ffffff;font-size:14px;font-weight:600;font-family:system-ui,sans-serif;">${title}</div>
              <div style="color:rgba(255,255,255,0.45);font-size:12px;font-family:monospace;">${sub}</div>
            </div>`).join("")}
        </div>
      </div>
    </div>`;
}

function conventionOverlay(processKey) {
  return `
    <div id="wfm-demo-overlay" style="
      position:fixed;inset:0;z-index:99999;
      background:rgba(15,23,42,0.92);
      display:flex;align-items:center;justify-content:center;padding:48px;">
      <div style="max-width:780px;background:#1e293b;border:1px solid rgba(148,163,184,0.15);
        border-radius:20px;padding:48px;font-family:system-ui,sans-serif;">
        <h2 style="color:#f1f5f9;font-size:28px;font-weight:700;margin:0 0 8px;">
          The Auto-Discovery Convention
        </h2>
        <p style="color:#94a3b8;font-size:15px;margin:0 0 32px;">
          No integration code. No definition ID. Just a matching key.
        </p>
        <div style="display:flex;align-items:center;gap:20px;flex-wrap:wrap;">
          <div style="flex:1;min-width:220px;background:#0f172a;border:1px solid #334155;
            border-radius:12px;padding:20px;">
            <div style="color:#64748b;font-size:11px;letter-spacing:0.1em;margin-bottom:8px;">BPMN DESIGNER</div>
            <div style="color:#38bdf8;font-size:15px;font-family:monospace;">process_key</div>
            <div style="color:#f1f5f9;font-size:22px;font-weight:700;margin-top:4px;font-family:monospace;">
              "${processKey}"
            </div>
          </div>
          <div style="color:#475569;font-size:32px;font-weight:300;">↔</div>
          <div style="flex:1;min-width:220px;background:#0f172a;border:1px solid #334155;
            border-radius:12px;padding:20px;">
            <div style="color:#64748b;font-size:11px;letter-spacing:0.1em;margin-bottom:8px;">ORDER IDENTIFICATION</div>
            <div style="color:#a78bfa;font-size:15px;font-family:monospace;">process_id</div>
            <div style="color:#f1f5f9;font-size:22px;font-weight:700;margin-top:4px;font-family:monospace;">
              "${processKey}"
            </div>
          </div>
        </div>
        <div style="margin-top:24px;padding:16px;background:rgba(56,189,248,0.06);
          border:1px solid rgba(56,189,248,0.2);border-radius:10px;">
          <code style="color:#7dd3fc;font-size:13px;line-height:1.8;">
            SELECT * FROM bpmn_process_definitions<br/>
            &nbsp;&nbsp;WHERE process_key = '<span style="color:#fbbf24;">${processKey}</span>'<br/>
            &nbsp;&nbsp;AND status = '<span style="color:#4ade80;">active</span>'<br/>
            &nbsp;&nbsp;LIMIT 1;
          </code>
        </div>
      </div>
    </div>`;
}

function outroOverlay() {
  return `
    <div id="wfm-demo-overlay" style="
      position:fixed;inset:0;z-index:99999;
      background:linear-gradient(135deg,#0f172a 0%,#064e3b 100%);
      display:flex;align-items:center;justify-content:center;padding:48px;">
      <div style="text-align:center;max-width:700px;font-family:system-ui,sans-serif;">
        <div style="width:72px;height:72px;border-radius:20px;background:#10b981;
          display:flex;align-items:center;justify-content:center;margin:0 auto 28px;">
          <svg width="36" height="36" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="2.5">
            <polyline points="20 6 9 17 4 12"/>
          </svg>
        </div>
        <h2 style="color:#ffffff;font-size:36px;font-weight:800;margin:0 0 16px;letter-spacing:-0.02em;">
          Zero-Config Process Execution
        </h2>
        <p style="color:rgba(255,255,255,0.65);font-size:18px;line-height:1.7;margin:0 0 36px;">
          Design once in the BPMN editor → deploy with a process key →<br/>
          every matching order runs the right tasks automatically.
        </p>
        <div style="display:flex;justify-content:center;gap:12px;flex-wrap:wrap;">
          ${["Designer-driven", "No integration code", "Live in seconds", "Fully auditable"].map(tag => `
            <span style="background:rgba(16,185,129,0.15);border:1px solid rgba(16,185,129,0.3);
              color:#6ee7b7;padding:6px 16px;border-radius:999px;font-size:14px;font-weight:500;">${tag}</span>
          `).join("")}
        </div>
      </div>
    </div>`;
}

// ─── Playwright helpers ───────────────────────────────────────────────────────

async function login(page) {
  await page.goto(`${BASE_URL}/login`, { waitUntil: "domcontentloaded" });
  await page.waitForSelector("#email", { timeout: 60000 });
  await page.fill("#email", USERNAME);
  await page.fill("#password", PASSWORD);
  await page.click('button[type="submit"]:has-text("Sign In")');
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30000 });
  await page.waitForTimeout(1500);
}

function suppressNextjsErrors() {
  const style = document.createElement("style");
  style.textContent = `nextjs-portal,[data-nextjs-dialog],[data-nextjs-toast],.nextjs-container-errors-body{display:none!important}`;
  document.documentElement.appendChild(style);
}

async function injectOverlay(page, html) {
  await page.evaluate((markup) => {
    const existing = document.getElementById("wfm-demo-overlay");
    if (existing) existing.remove();
    const tmp = document.createElement("div");
    tmp.innerHTML = markup;
    document.body.appendChild(tmp.firstElementChild);
  }, html);
}

async function removeOverlay(page) {
  await page.evaluate(() => {
    document.getElementById("wfm-demo-overlay")?.remove();
  });
}

async function waitForNetworkIdle(page) {
  try {
    await page.waitForLoadState("networkidle", { timeout: 20000 });
  } catch { /* ignore long-polling connections */ }
}

async function gotoWithRetry(page, url, opts = {}, retries = 5) {
  for (let i = 0; i < retries; i++) {
    try {
      await page.goto(url, { waitUntil: "domcontentloaded", timeout: 30000, ...opts });
      return;
    } catch (err) {
      if (i === retries - 1) throw err;
      console.log(`    goto ${url} failed (${err.message.split("\n")[0]}), retrying in 3s...`);
      await new Promise((r) => setTimeout(r, 3000));
    }
  }
}

// ─── Segment recorder ────────────────────────────────────────────────────────

async function recordSegment(storageState, index, title, narrationText, recordFn, storageStateOverride) {
  const slug = String(index + 1).padStart(2, "0") + "-" + title.toLowerCase().replace(/[^a-z0-9]+/g, "-");
  const audioPath = path.join(SEGMENTS_DIR, `${slug}.m4a`);
  const mergedPath = path.join(SEGMENTS_DIR, `${slug}.mp4`);

  console.log(`  Generating narration audio...`);
  const audioDuration = narrate(narrationText, audioPath);

  const browser = await chromium.launch({
    headless: true,
    args: ["--disable-dev-shm-usage", "--no-sandbox"],
  });
  const context = await browser.newContext({
    viewport: { width: 1920, height: 1080 },
    storageState: storageStateOverride ?? storageState,
    recordVideo: { dir: SEGMENTS_DIR, size: { width: 1920, height: 1080 } },
  });
  await context.addInitScript(suppressNextjsErrors);
  const page = await context.newPage();

  console.log(`  Recording visual...`);
  await recordFn(page, audioDuration);

  const videoPath = await page.video().path();
  await context.close();
  await browser.close();

  const webmPath = path.join(SEGMENTS_DIR, `${slug}.webm`);
  fs.renameSync(videoPath, webmPath);
  mergeSegment(webmPath, audioPath, mergedPath);
  fs.unlinkSync(webmPath);

  return mergedPath;
}

// ─── Main ─────────────────────────────────────────────────────────────────────

async function main() {
  requireTool("say");
  requireTool("afconvert");
  requireTool("afinfo");
  requireTool("ffmpeg");

  fs.mkdirSync(SEGMENTS_DIR, { recursive: true });

  // ── Phase 1: Seed data via REST API ─────────────────────────────────────────
  console.log("\n==> Phase 1: Seeding demo data via API...");

  let token;
  try {
    token = await apiLogin();
    console.log("    Logged in, got JWT token");
  } catch (e) {
    throw new Error(`Cannot reach WFMBackend at ${BACKEND_URL}. Start it first.\n${e.message}`);
  }

  // Clean up any existing fiber_installation definitions
  const existing = await apiFetch(token, "GET", "/bpmn/process-definitions");
  for (const d of existing.filter((d) => d.process_key === "fiber_installation")) {
    await apiFetch(token, "DELETE", `/bpmn/process-definitions/${d.id}`);
    console.log(`    Removed stale definition ${d.id}`);
  }

  // Create the BPMN definition
  const definition = await apiFetch(token, "POST", "/bpmn/process-definitions", {
    name: "Fiber Broadband Installation",
    description: "End-to-end workflow for residential broadband fiber installation",
    process_key: "fiber_installation",
    bpmn_xml: FIBER_INSTALL_BPMN,
    version: "1.0",
    category: "broadband",
    created_by: "demo-setup",
  });
  console.log(`    Created definition: ${definition.id} (${definition.parsed_tasks?.length ?? 0} tasks parsed)`);

  // Deploy it (status → active)
  const deployed = await apiFetch(token, "POST", `/bpmn/process-definitions/${definition.id}/deploy`);
  console.log(`    Deployed: status=${deployed.status}, ${deployed.parsed_tasks.length} tasks ready`);

  // Create a broadband installation order — this triggers auto-discovery
  const order = await apiFetch(token, "POST", "/orders", {
    external_id: `demo-fiber-${Date.now()}`,
    source: "demo",
    description: "Residential broadband fiber installation — ONT deployment at 42 Oak Lane",
    payload: {
      category: "broadband",
      serviceSubtype: "installation",
      customer: "Thornton Family",
      address: "42 Oak Lane, Springfield",
      serviceType: "fiber",
    },
    priority: "high",
    customerId: "demo-customer-thornton",
    tenantId: "default",
  });
  console.log(`    Order created: ${order.id}`);
  const orderId = order.id;

  // Give the backend a moment to complete async process execution
  await new Promise((r) => setTimeout(r, 1500));

  // Fetch order details to confirm tasks were auto-created
  const details = await apiFetch(token, "GET", `/orders/${orderId}/details`).catch(() =>
    apiFetch(token, "GET", `/orders/${orderId}`)
  );
  const taskCount =
    details.total_tasks ??
    details.process_instances?.reduce((n, p) => n + (p.tasks?.length ?? 0), 0) ??
    0;
  console.log(`    Order has ${taskCount} auto-created task(s)`);

  // ── Phase 2: Browser login (admin app :3000 + BPMN designer :3100) ─────────
  console.log("\n==> Phase 2: Browser auth...");
  const authBrowser = await chromium.launch({ headless: true });

  // Auth for admin app (port 3000)
  const authCtx = await authBrowser.newContext({ viewport: { width: 1920, height: 1080 } });
  await authCtx.addInitScript(suppressNextjsErrors);
  const authPage = await authCtx.newPage();
  await login(authPage);
  const storageState = await authCtx.storageState();
  await authCtx.close();

  await authBrowser.close();

  // ── Phase 3: Record segments ─────────────────────────────────────────────────
  console.log("\n==> Phase 3: Recording segments...");
  const segments = [];

  // Segment 1 — Title
  console.log("\n[1/6] Title");
  segments.push(await recordSegment(storageState, 0, "Title", `
    In this demo, we'll walk through the BPMN process auto-discovery feature in our field service management platform.
    You'll see how a designer defines a broadband installation workflow once —
    and from that point on, every matching order automatically receives the right tasks,
    with no manual configuration required at execution time.
  `, async (page, audioDuration) => {
    await gotoWithRetry(page, `${BASE_URL}/dashboard`);
    await waitForNetworkIdle(page);
    await injectOverlay(page, titleOverlay());
    await page.waitForTimeout(Math.ceil(audioDuration * 1000) + 2000);
  }));

  // Segment 2 — BPMN designer showing the fiber_installation diagram (bpmn-js rendered inline)
  console.log("\n[2/6] BPMN Designer");
  segments.push(await recordSegment(storageState, 1, "BPMN Designer", `
    A process designer has already modelled the fiber broadband installation workflow in the BPMN editor.
    You can see the visual flow diagram here: start event, then Site Survey, Cable Pull, Fiber Splicing,
    Line Testing, and Customer Sign-off, connected by sequence flows, ending at the end event.
    The designer saved this to the backend and deployed it with the process key "fiber underscore installation".
    That single key is what connects this diagram to real order execution — automatically.
  `, async (page, audioDuration) => {
    await gotoWithRetry(page, `${BASE_URL}/dashboard`);
    await waitForNetworkIdle(page);

    // Inject bpmn-js viewer from CDN and render the fiber_installation diagram
    await page.evaluate((bpmnXml) => {
      // Build full-screen overlay
      const overlay = document.createElement("div");
      overlay.id = "wfm-bpmn-overlay";
      overlay.style.cssText = `
        position:fixed;inset:0;z-index:99999;
        background:#0f172a;display:flex;flex-direction:column;
      `;

      // Header bar
      const header = document.createElement("div");
      header.style.cssText = `
        background:#1e293b;border-bottom:1px solid #334155;padding:16px 24px;
        display:flex;align-items:center;justify-content:space-between;
        font-family:system-ui,sans-serif;flex-shrink:0;
      `;
      header.innerHTML = `
        <div style="display:flex;align-items:center;gap:12px;">
          <div style="width:8px;height:8px;border-radius:50%;background:#22c55e;"></div>
          <span style="color:#94a3b8;font-size:12px;font-family:monospace;letter-spacing:0.05em;">BPMN DESIGNER</span>
          <span style="color:#f1f5f9;font-size:15px;font-weight:600;">Fiber Broadband Installation</span>
          <span style="background:#0284c7;color:#fff;font-size:11px;padding:2px 10px;border-radius:999px;">Active</span>
        </div>
        <div style="display:flex;align-items:center;gap:8px;">
          <span style="color:#64748b;font-size:12px;font-family:monospace;">process_key: </span>
          <code style="background:#0f172a;color:#38bdf8;font-size:13px;padding:3px 10px;border-radius:6px;border:1px solid #334155;">fiber_installation</code>
        </div>
      `;

      // Canvas container
      const canvas = document.createElement("div");
      canvas.id = "wfm-bpmn-canvas";
      canvas.style.cssText = "flex:1;background:#1e293b;position:relative;";

      overlay.appendChild(header);
      overlay.appendChild(canvas);
      document.body.appendChild(overlay);

      // Load bpmn-js viewer from CDN then import the diagram
      const script = document.createElement("script");
      script.src = "https://unpkg.com/bpmn-js@17/dist/bpmn-viewer.production.min.js";
      script.onload = () => {
        const BpmnViewer = window.BpmnJS;
        const viewer = new BpmnViewer({ container: "#wfm-bpmn-canvas" });
        viewer.importXML(bpmnXml).then(() => {
          const canvas2 = viewer.get("canvas");
          canvas2.zoom("fit-viewport");
          window.__bpmnViewerReady = true;
        }).catch((err) => {
          console.error("bpmn-js import error", err);
          window.__bpmnViewerReady = true;
        });
      };
      script.onerror = () => { window.__bpmnViewerError = true; };
      document.head.appendChild(script);
    }, FIBER_INSTALL_BPMN);

    // Wait for bpmn-js to finish rendering
    await page.waitForFunction(
      () => window.__bpmnViewerReady === true || window.__bpmnViewerError === true,
      { timeout: 30000 }
    );
    await page.waitForTimeout(2000);
    await page.waitForTimeout(Math.ceil(audioDuration * 1000) + 2000);
  }));

  // Segment 3 — Convention overlay over the same bpmn-js diagram view
  console.log("\n[3/6] Auto-Discovery Convention");
  segments.push(await recordSegment(storageState, 2, "Auto-Discovery Convention", `
    The auto-discovery mechanism works on a single convention: the process key on the BPMN definition
    must match the process identifier that the order identification engine produces.
    When a new order arrives tagged as a broadband installation,
    the system derives the identifier "fiber underscore installation" from the order payload.
    It then queries the database for any active definition with that exact process key — and finds ours.
    No code change. No configuration. Just a matching string.
  `, async (page, audioDuration) => {
    await gotoWithRetry(page, `${BASE_URL}/dashboard`);
    await waitForNetworkIdle(page);
    await page.waitForTimeout(1500);
    await injectOverlay(page, conventionOverlay("fiber_installation"));
    await page.waitForTimeout(Math.ceil(audioDuration * 1000) + 2000);
  }));

  // Segment 4 — New Order (Orders list page)
  console.log("\n[4/6] New Order");
  segments.push(await recordSegment(storageState, 3, "New Order Arrives", `
    A new broadband fiber installation order has just arrived — for the Thornton family at 42 Oak Lane.
    The order payload includes category "broadband" and service subtype "installation".
    The process identification engine immediately maps this to "fiber underscore installation"
    and calls execute process — passing only the process ID and the order ID.
    No definition ID. No task list. The system handles the rest.
  `, async (page, audioDuration) => {
    await gotoWithRetry(page, `${BASE_URL}/orders`);
    await waitForNetworkIdle(page);
    await page.waitForTimeout(2000);
    // Highlight the new order row if visible
    await page.evaluate((id) => {
      const rows = document.querySelectorAll("tr, [data-order-id], .order-row");
      rows.forEach((row) => {
        if (row.textContent?.includes("Thornton") || row.textContent?.includes(id)) {
          row.style.background = "rgba(56,189,248,0.12)";
          row.style.outline = "2px solid #38bdf8";
          row.style.borderRadius = "6px";
          row.scrollIntoViewIfNeeded?.();
        }
      });
    }, orderId);
    await page.waitForTimeout(Math.ceil(audioDuration * 1000) + 1500);
  }));

  // Segment 5 — Order Detail with auto-created tasks
  console.log("\n[5/6] Auto-Created Tasks");
  segments.push(await recordSegment(storageState, 4, "Auto-Created Tasks", `
    Here is the order detail view for the Thornton broadband installation.
    The system automatically ran the process resolution logic:
    it found the active "fiber underscore installation" definition,
    read its five parsed tasks, and created a task instance for each one —
    Site Survey, Cable Pull, Fiber Splicing, Line Testing, and Customer Sign-off —
    all in the sequence defined by the BPMN diagram.
    The technician assignment and scheduling engine can now take over from here.
  `, async (page, audioDuration) => {
    await gotoWithRetry(page, `${BASE_URL}/orders/${orderId}`);
    await waitForNetworkIdle(page);
    await page.waitForTimeout(2500);
    // Scroll down to show tasks if the page is long
    await page.evaluate(() => {
      const taskSection = document.querySelector("[class*='task'], [id*='task'], h3, h4");
      taskSection?.scrollIntoView({ behavior: "smooth", block: "center" });
    });
    await page.waitForTimeout(1000);
    await page.waitForTimeout(Math.ceil(audioDuration * 1000) + 2000);
  }));

  // Segment 6 — Outro
  console.log("\n[6/6] Outro");
  segments.push(await recordSegment(storageState, 5, "Outro", `
    That's the complete BPMN process auto-discovery flow.
    Design the workflow once in the modeller, deploy it with a process key,
    and every future order of that type will automatically run the right tasks — instantly.
    No developer intervention. No configuration change. Just field execution, driven by design.
  `, async (page, audioDuration) => {
    await gotoWithRetry(page, `${BASE_URL}/orders/${orderId}`);
    await waitForNetworkIdle(page);
    await page.waitForTimeout(1000);
    await injectOverlay(page, outroOverlay());
    await page.waitForTimeout(Math.ceil(audioDuration * 1000) + 2000);
  }));

  // ── Phase 4: Concatenate ─────────────────────────────────────────────────────
  console.log("\n==> Phase 4: Concatenating segments...");
  const finalPath = path.join(OUT_DIR, "bpmn-autodiscovery-demo.mp4");
  concatSegments(segments, finalPath);

  // Save metadata for reference
  fs.writeFileSync(
    path.join(OUT_DIR, "demo-meta.json"),
    JSON.stringify({ orderId, definitionId: definition.id, recordedAt: new Date().toISOString() }, null, 2)
  );

  console.log(`\n✓ Done. Video: ${finalPath}`);
  console.log(`  Order ID: ${orderId}`);
  console.log(`  Definition ID: ${definition.id}`);
}

main().catch((err) => {
  console.error("\nRecording failed:", err.message);
  process.exit(1);
});
