#!/usr/bin/env node
/**
 * Records CRM → TMF697 → FSM demo with burned-in closed captions (no voice).
 */
import { chromium } from "playwright";
import { spawnSync } from "node:child_process";
import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "../..");
const TOUR_DIR = __dirname;
const OUT_DIR = path.join(ROOT, "docs/recordings/crm-tmf697-demo");
const SEGMENTS_DIR = path.join(OUT_DIR, "segments");
const SEGMENTS_JSON = path.join(TOUR_DIR, "crm-tmf697-demo.json");
const CONSOLE_HTML = path.join(TOUR_DIR, "demo-console.html");

const WFM_URL = process.env.WFM_URL ?? "http://localhost:8080";
const CRM_URL = process.env.CRM_URL ?? "http://localhost:9090";
const WFMAPP_URL = process.env.WFMAPP_URL ?? "http://localhost:3000";
const USERNAME = process.env.WFMAPP_TOUR_USER ?? "admin";
const PASSWORD = process.env.WFMAPP_TOUR_PASSWORD ?? "Admin@2026!";

function requireTool(name) {
  if (spawnSync("which", [name], { encoding: "utf8" }).status !== 0) {
    throw new Error(`Required tool not found: ${name} (brew install ffmpeg)`);
  }
}

async function parseJsonResponse(res, label) {
  const text = await res.text();
  if (!text || !text.trim()) {
    throw new Error(`${label}: empty response (HTTP ${res.status})`);
  }
  try {
    return JSON.parse(text);
  } catch {
    throw new Error(`${label}: invalid JSON (HTTP ${res.status}): ${text.slice(0, 200)}`);
  }
}

async function waitFor(url, label, tries = 60) {
  for (let i = 0; i < tries; i++) {
    try {
      const res = await fetch(url);
      if (res.ok) return;
    } catch {
      /* retry */
    }
    await sleep(1000);
  }
  throw new Error(`${label} not ready at ${url}`);
}

function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

function runFfmpeg(args, cwd) {
  const result = spawnSync("ffmpeg", args, { stdio: "inherit", cwd });
  if (result.status !== 0) {
    throw new Error(`ffmpeg failed: ${args.join(" ")}`);
  }
}

function convertToMp4(webmPath, outMp4, durationSec) {
  const cwd = path.dirname(webmPath);
  runFfmpeg(
    [
      "-y",
      "-i",
      path.basename(webmPath),
      "-t",
      String(durationSec),
      "-an",
      "-c:v",
      "libx264",
      "-preset",
      "fast",
      "-crf",
      "22",
      "-movflags",
      "+faststart",
      path.basename(outMp4),
    ],
    cwd
  );
}

function startStaticServer(port) {
  const html = fs.readFileSync(CONSOLE_HTML, "utf8");
  const server = http.createServer((_req, res) => {
    res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
    res.end(html);
  });
  return new Promise((resolve) => {
    server.listen(port, "127.0.0.1", () => resolve(server));
  });
}

async function login(page) {
  await page.goto(`${WFMAPP_URL}/login`, { waitUntil: "domcontentloaded" });
  await page.waitForSelector("#email", { timeout: 60000 });
  await page.fill("#email", USERNAME);
  await page.fill("#password", PASSWORD);
  await page.click('button[type="submit"]:has-text("Sign In")');
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30000 });
  await page.waitForTimeout(1500);
}

async function runActions(page, actions = []) {
  for (const action of actions) {
    if (action.type === "scroll") {
      const loc = page.locator(action.selector).first();
      if (await loc.count()) await loc.scrollIntoViewIfNeeded();
      await page.waitForTimeout(1200);
    } else if (action.type === "wait") {
      await page.waitForTimeout(action.ms ?? 1000);
    }
  }
}

async function recordConsoleSegment(browser, serverPort, segment, index, demoData) {
  const slug = `${String(index + 1).padStart(2, "0")}-${segment.id}`;
  const durationSec = segment.durationMs / 1000;
  const webmPath = path.join(SEGMENTS_DIR, `${slug}.webm`);
  const mp4Path = path.join(SEGMENTS_DIR, `${slug}.mp4`);

  const context = await browser.newContext({
    viewport: { width: 1920, height: 1080 },
    recordVideo: { dir: SEGMENTS_DIR, size: { width: 1920, height: 1080 } },
  });
  const page = await context.newPage();
  await page.goto(`http://127.0.0.1:${serverPort}/`);
  await page.evaluate(
    ({ view, caption, data }) => {
      window.__DEMO__ = { view, caption, data };
      window.renderDemo?.();
    },
    { view: segment.view, caption: segment.caption, data: demoData }
  );
  await page.waitForTimeout(segment.durationMs);
  const rawVideo = await page.video().path();
  await context.close();
  fs.renameSync(rawVideo, webmPath);
  convertToMp4(webmPath, mp4Path, durationSec);
  fs.unlinkSync(webmPath);
  return mp4Path;
}

async function recordWfmappSegment(browser, storageState, segment, index, workOrderId) {
  const slug = `${String(index + 1).padStart(2, "0")}-${segment.id}`;
  const durationSec = segment.durationMs / 1000;
  const webmPath = path.join(SEGMENTS_DIR, `${slug}.webm`);
  const mp4Path = path.join(SEGMENTS_DIR, `${slug}.mp4`);
  const routePath = segment.path.replace("__WORK_ORDER_ID__", workOrderId);

  const context = await browser.newContext({
    viewport: { width: 1920, height: 1080 },
    storageState,
    recordVideo: { dir: SEGMENTS_DIR, size: { width: 1920, height: 1080 } },
  });
  const page = await context.newPage();
  await page.addInitScript(
    ({ text }) => {
      const install = () => {
        if (document.getElementById("demo-caption-bar")) return;
        const style = document.createElement("style");
        style.textContent = `
          #demo-caption-bar {
            position: fixed;
            left: 0;
            right: 0;
            bottom: 0;
            background: rgba(0, 0, 0, 0.82);
            color: #fff;
            text-align: center;
            padding: 20px 48px;
            font-size: 24px;
            line-height: 1.4;
            font-family: ui-sans-serif, system-ui, -apple-system, sans-serif;
            font-weight: 500;
            z-index: 2147483647;
            border-top: 3px solid #38bdf8;
            pointer-events: none;
          }
        `;
        document.documentElement.appendChild(style);
        const bar = document.createElement("div");
        bar.id = "demo-caption-bar";
        bar.textContent = text;
        document.body.appendChild(bar);
      };
      if (document.body) install();
      else document.addEventListener("DOMContentLoaded", install);
    },
    { text: segment.caption }
  );
  await page.goto(`${WFMAPP_URL}${routePath}`, { waitUntil: "domcontentloaded", timeout: 60000 });
  try {
    await page.waitForLoadState("networkidle", { timeout: 20000 });
  } catch {
    /* ok */
  }
  await page.waitForTimeout(2000);
  await runActions(page, segment.actions ?? []);
  const actionMs = (segment.actions ?? []).reduce((s, a) => s + (a.type === "scroll" ? 1200 : 800), 0);
  const remaining = segment.durationMs - actionMs - 2000;
  if (remaining > 0) await page.waitForTimeout(remaining);

  const rawVideo = await page.video().path();
  await context.close();
  fs.renameSync(rawVideo, webmPath);
  convertToMp4(webmPath, mp4Path, durationSec);
  fs.unlinkSync(webmPath);
  return mp4Path;
}

function concatSegments(segmentPaths, finalPath) {
  const listFile = path.join(SEGMENTS_DIR, "concat.txt");
  fs.writeFileSync(
    listFile,
    segmentPaths.map((p) => `file '${path.basename(p).replace(/'/g, "'\\''")}'`).join("\n")
  );
  runFfmpeg(["-y", "-f", "concat", "-safe", "0", "-i", listFile, "-c", "copy", finalPath], SEGMENTS_DIR);
}

async function createDemoFlow() {
  const crmOrderId = process.env.CRM_ORDER_ID ?? `CRM-ORD-REC-${Date.now()}`;
  const correlationId = `corr-${crmOrderId}`;

  const crmRequest = {
    crmOrderId,
    product: "BroadbandInstallation",
    customerName: "Jane Doe",
    customerId: "CUST-DEMO-001",
    address: "233 S Wacker Dr, Chicago",
    latitude: 41.878876,
    longitude: -87.635915,
    priority: "2",
    correlationId,
  };

  let crmResponse = await fetch(`${CRM_URL}/crm/api/v1/customerOrders`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(crmRequest),
  }).then((r) => parseJsonResponse(r, "CRM create order"));

  await sleep(3500);

  let workOrder = null;
  let workOrderId = null;
  for (let attempt = 0; attempt < 8; attempt++) {
    try {
      workOrder = await parseJsonResponse(await fetch(`${WFM_URL}/orders/${crmOrderId}`), "FSM order lookup");
      workOrderId = workOrder.id;
      if (workOrderId) break;
    } catch {
      /* retry */
    }
    await sleep(1500);
  }

  if (!workOrderId) {
    const webhook = await parseJsonResponse(
      await fetch(`${WFM_URL}/integration/crm/orders`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Correlation-Id": correlationId },
        body: JSON.stringify({ eventType: "orderCreated", ...crmRequest }),
      }),
      "FSM CRM webhook"
    );
    workOrderId = webhook.workOrderId;
    workOrder = await parseJsonResponse(await fetch(`${WFM_URL}/orders/${workOrderId}`), "FSM order by id");
  }

  const events = await parseJsonResponse(
    await fetch(`${WFM_URL}/integration/crm/events?crmOrderId=${crmOrderId}`),
    "integration events"
  );
  const createEvent = events.find((e) => e.eventType === "workOrderCreateEvent" && e.direction === "outbound");

  const details = await parseJsonResponse(
    await fetch(`${WFM_URL}/orders/${workOrderId}/details`),
    "order details"
  );
  let taskId = null;
  for (const pi of details.process_instances ?? []) {
    for (const t of pi.tasks ?? []) {
      if (t.status !== "completed") {
        taskId = t.id ?? t._id;
        break;
      }
    }
    if (taskId) break;
  }

  return {
    crmOrderId,
    workOrderId,
    taskId,
    crmRequest,
    crmResponse,
    workOrder,
    createEvent: createEvent?.payload ?? null,
    details,
  };
}

async function getAuthToken() {
  const attempts = [
    { username: "admin", password: "Admin@2026!" },
    { username: "admin", password: "admin123" },
  ];
  for (const creds of attempts) {
    const res = await fetch(`${WFM_URL}/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(creds),
    });
    if (!res.ok) continue;
    const body = await parseJsonResponse(res, "auth login");
    const token = body.access_token ?? body.token;
    if (token) return token;
  }
  throw new Error("Could not authenticate to WFMBackend for task completion");
}

async function completeAllTasks(workOrderId, authToken) {
  const details = await parseJsonResponse(
    await fetch(`${WFM_URL}/orders/${workOrderId}/details`),
    "order details"
  );
  const completed = [];
  for (const pi of details.process_instances ?? []) {
    for (const t of pi.tasks ?? []) {
      if (t.status === "completed") continue;
      const taskId = t.id ?? t._id;
      const res = await fetch(`${WFM_URL}/task-instances/${taskId}/complete`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${authToken}`,
        },
        body: JSON.stringify({ output_data: { result: "installed" }, notes: "Demo recording" }),
      });
      if (!res.ok) {
        const errText = await res.text();
        throw new Error(`Task complete failed (${res.status}): ${errText.slice(0, 200)}`);
      }
      const text = await res.text();
      completed.push(text ? JSON.parse(text) : { id: t.id, status: "completed" });
      await sleep(800);
    }
  }
  return completed;
}

async function fetchCrmSync(crmOrderId) {
  const crmSync = await fetch(`${CRM_URL}/crm/api/v1/customerOrders/${crmOrderId}`).then((r) => r.json());
  const admin = await fetch(`${CRM_URL}/__admin/requests`).then((r) => r.json());
  const callbacks = (admin.requests ?? []).filter((r) =>
    (r.request?.url ?? "").includes("/workOrderStatusCallback")
  );
  const latestCallback = callbacks.length
    ? JSON.parse(callbacks[callbacks.length - 1].request?.body ?? "{}")
    : null;
  return { crmSync, callbackCount: callbacks.length, latestCallback, syncStatus: crmSync.syncStatus };
}

async function main() {
  requireTool("ffmpeg");

  fs.mkdirSync(SEGMENTS_DIR, { recursive: true });

  console.log("Waiting for WFMBackend, WireMock CRM, WFMApp…");
  await waitFor(`${WFM_URL}/actuator/health`, "WFMBackend");
  await waitFor(`${CRM_URL}/__admin/health`, "WireMock CRM");
  await waitFor(`${WFMAPP_URL}/login`, "WFMApp");

  console.log("Running live CRM → FSM demo flow…");
  const flow = await createDemoFlow();
  const authToken = await getAuthToken();
  console.log(`  CRM order: ${flow.crmOrderId}`);
  console.log(`  FSM work order: ${flow.workOrderId}`);

  const server = await startStaticServer(8765);

  const segments = JSON.parse(fs.readFileSync(SEGMENTS_JSON, "utf8"));
  const browser = await chromium.launch({ headless: true });

  const authContext = await browser.newContext({ viewport: { width: 1920, height: 1080 } });
  const authPage = await authContext.newPage();
  await login(authPage);
  const storageState = await authContext.storageState();
  await authContext.close();

  const merged = [];
  let taskCompleteResult = null;
  let crmSyncData = null;
  const resumeFrom = Number(process.env.RESUME_FROM ?? "1");

  for (let i = 0; i < segments.length; i++) {
    const seg = segments[i];
    const slug = `${String(i + 1).padStart(2, "0")}-${seg.id}`;
    const existingMp4 = path.join(SEGMENTS_DIR, `${slug}.mp4`);

    if (i + 1 < resumeFrom && fs.existsSync(existingMp4)) {
      console.log(`[${i + 1}/${segments.length}] ${seg.title} (reusing existing segment)`);
      merged.push(existingMp4);
      continue;
    }

    console.log(`[${i + 1}/${segments.length}] ${seg.title}`);

    if (seg.id === "complete") {
      taskCompleteResult = await completeAllTasks(flow.workOrderId, authToken);
      await sleep(2000);
      crmSyncData = await fetchCrmSync(flow.crmOrderId);
    }
    if (seg.id === "crm-callback" && !crmSyncData) {
      crmSyncData = await fetchCrmSync(flow.crmOrderId);
    }

    const consoleData = {
      crmRequest: flow.crmRequest,
      crmResponse: flow.crmResponse,
      workOrder: flow.workOrder,
      createEvent: flow.createEvent,
      taskComplete: taskCompleteResult,
      crmSync: crmSyncData?.crmSync,
      callbackCount: crmSyncData?.callbackCount,
      latestCallback: crmSyncData?.latestCallback,
      syncStatus: crmSyncData?.syncStatus,
    };

    if (seg.type === "console") {
      merged.push(await recordConsoleSegment(browser, 8765, seg, i, consoleData));
    } else if (seg.type === "wfmapp") {
      merged.push(await recordWfmappSegment(browser, storageState, seg, i, flow.workOrderId));
    }
  }

  await browser.close();
  server.close();

  const finalPath = path.join(OUT_DIR, "crm-tmf697-demo.mp4");
  concatSegments(merged, finalPath);

  const meta = {
    crmOrderId: flow.crmOrderId,
    workOrderId: flow.workOrderId,
    recordedAt: new Date().toISOString(),
    output: finalPath,
    captions: true,
    audio: false,
  };
  fs.writeFileSync(path.join(OUT_DIR, "demo-meta.json"), JSON.stringify(meta, null, 2));

  console.log(`\nDone: ${finalPath}`);
  console.log("(No voice — closed captions burned into video)");
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
