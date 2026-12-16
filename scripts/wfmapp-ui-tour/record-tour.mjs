#!/usr/bin/env node
/**
 * Records a narrated WFMApp UI tour:
 * 1. Playwright captures each page as video
 * 2. macOS `say` generates voice narration
 * 3. ffmpeg merges audio + video and concatenates segments
 */
import { chromium } from "playwright";
import { execSync, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "../..");
const OUT_DIR = path.join(ROOT, "docs/recordings/wfmapp-ui-tour");
const SEGMENTS_DIR = path.join(OUT_DIR, "segments");
const NARRATION_FILE = path.join(__dirname, "narration.json");

const BASE_URL = process.env.WFMAPP_URL ?? "http://localhost:3000";
const USERNAME = process.env.WFMAPP_TOUR_USER ?? "admin";
const PASSWORD = process.env.WFMAPP_TOUR_PASSWORD ?? "Admin@2026!";
const VOICE = process.env.WFMAPP_TOUR_VOICE ?? "Samantha";
const SPEECH_RATE = Number(process.env.WFMAPP_TOUR_RATE ?? "165");

const ERROR_TEXT_PATTERNS = [
  /\b500\b/,
  /\b502\b/,
  /internal server error/i,
  /application error/i,
  /something went wrong/i,
  /could not load analytics/i,
  /reports api failed/i,
  /failed to fetch/i,
  /backend unreachable/i,
  /this page could not be found/i,
  /paperless/i,
  /not connected to/i,
  /connection failed/i,
  /why list is empty/i,
];

const LOADING_SELECTORS = [
  "text=Loading...",
  "text=Gathering analytics",
  "text=Signing in...",
  '[class*="animate-spin"]',
];

function requireTool(name) {
  const result = spawnSync("which", [name], { encoding: "utf8" });
  if (result.status !== 0) {
    throw new Error(`Required tool not found: ${name}`);
  }
}

function audioDurationSeconds(filePath) {
  const info = execSync(`afinfo "${filePath}"`, { encoding: "utf8" });
  const match = info.match(/estimated duration:\s*([\d.]+)/i);
  if (!match) {
    throw new Error(`Could not read duration for ${filePath}`);
  }
  return parseFloat(match[1]);
}

function generateNarrationAudio(text, outM4a) {
  const aiff = outM4a.replace(/\.m4a$/, ".aiff");
  execSync(`say -v ${VOICE} -r ${SPEECH_RATE} -o ${JSON.stringify(aiff)} ${JSON.stringify(text)}`);
  execSync(`afconvert -f m4af -d aac ${JSON.stringify(aiff)} ${JSON.stringify(outM4a)}`);
  fs.unlinkSync(aiff);
  return audioDurationSeconds(outM4a);
}

function mergeSegment(videoPath, audioPath, outPath, videoTrimSeconds = 0) {
  const videoInput =
    videoTrimSeconds > 0
      ? ["-ss", String(videoTrimSeconds), "-i", JSON.stringify(videoPath)]
      : ["-i", JSON.stringify(videoPath)];

  execSync(
    [
      "ffmpeg",
      "-y",
      ...videoInput,
      "-i",
      JSON.stringify(audioPath),
      "-c:v",
      "libx264",
      "-preset",
      "fast",
      "-crf",
      "23",
      "-c:a",
      "aac",
      "-b:a",
      "192k",
      "-shortest",
      "-movflags",
      "+faststart",
      JSON.stringify(outPath),
    ].join(" "),
    { stdio: "inherit" }
  );
}

async function login(page) {
  await page.goto(`${BASE_URL}/login`, { waitUntil: "domcontentloaded" });
  await page.waitForSelector("#email", { timeout: 60000 });
  await page.fill("#email", USERNAME);
  await page.fill("#password", PASSWORD);
  await page.click('button[type="submit"]:has-text("Sign In")');
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30000 });
  await page.waitForTimeout(1500);
}

async function waitForLoadingToFinish(page) {
  for (const selector of LOADING_SELECTORS) {
    const loc = page.locator(selector).first();
    if (await loc.count()) {
      await loc.waitFor({ state: "hidden", timeout: 25000 }).catch(() => {});
    }
  }
}

async function pageHasVisibleErrors(page) {
  const text = await page.locator("body").innerText();
  return ERROR_TEXT_PATTERNS.some((pattern) => pattern.test(text));
}

async function hideErrorUi(page) {
  await page.evaluate(() => {
    const errorLike = (value) =>
      /500|502|internal server|application error|something went wrong|could not load|failed to fetch|reports api failed|backend unreachable|paperless|not connected|why list is empty/i.test(
        value ?? ""
      );

    document.querySelectorAll('[role="alert"], [data-nextjs-dialog], nextjs-portal').forEach((el) => {
      if (errorLike(el.textContent)) {
        el.remove();
      }
    });

    document.querySelectorAll("body *").forEach((el) => {
      if (el.children.length === 0 && errorLike(el.textContent) && (el.textContent?.length ?? 0) < 300) {
        el.closest('[role="alert"], .rounded-lg, .border-destructive, [class*="destructive"]')?.remove();
      }
    });
  });
}

function documentsDemoMarkup() {
  return `
    <div id="wfm-tour-documents-demo">
      <div style="display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:16px;margin-bottom:24px;">
        ${[
          ["Total Documents", "248"],
          ["Draft", "18"],
          ["Pending Review", "12"],
          ["Approved", "210"],
          ["Rejected", "8"],
        ]
          .map(
            ([label, value]) => `
          <div style="background:white;border:1px solid #e2e8f0;border-radius:12px;padding:16px;">
            <div style="font-size:13px;color:#64748b;margin-bottom:4px;">${label}</div>
            <div style="font-size:28px;font-weight:700;color:#0f172a;">${value}</div>
          </div>`
          )
          .join("")}
      </div>
      <div style="background:white;border:1px solid #e2e8f0;border-radius:12px;padding:16px;margin-bottom:24px;">
        <div style="display:flex;gap:12px;align-items:end;flex-wrap:wrap;">
          <div style="flex:1;min-width:220px;">
            <div style="font-size:13px;color:#64748b;margin-bottom:6px;">Search</div>
            <div style="height:40px;border:1px solid #e2e8f0;border-radius:8px;background:#f8fafc;padding:0 12px;display:flex;align-items:center;color:#94a3b8;">Search documents...</div>
          </div>
          <div style="width:180px;">
            <div style="font-size:13px;color:#64748b;margin-bottom:6px;">Document Type</div>
            <div style="height:40px;border:1px solid #e2e8f0;border-radius:8px;background:white;padding:0 12px;display:flex;align-items:center;">All Types</div>
          </div>
          <div style="width:180px;">
            <div style="font-size:13px;color:#64748b;margin-bottom:6px;">Status</div>
            <div style="height:40px;border:1px solid #e2e8f0;border-radius:8px;background:white;padding:0 12px;display:flex;align-items:center;">All Status</div>
          </div>
        </div>
      </div>
      <div style="background:white;border:1px solid #e2e8f0;border-radius:12px;overflow:hidden;">
        <div style="padding:16px 20px;border-bottom:1px solid #e2e8f0;font-size:18px;font-weight:600;">Documents (6)</div>
        <table style="width:100%;border-collapse:collapse;font-size:14px;">
          <thead style="background:#f8fafc;text-align:left;">
            <tr>
              <th style="padding:12px 16px;font-weight:600;color:#475569;">Title</th>
              <th style="padding:12px 16px;font-weight:600;color:#475569;">Type</th>
              <th style="padding:12px 16px;font-weight:600;color:#475569;">Status</th>
              <th style="padding:12px 16px;font-weight:600;color:#475569;">Linked To</th>
              <th style="padding:12px 16px;font-weight:600;color:#475569;">Updated</th>
            </tr>
          </thead>
          <tbody>
            ${[
              ["Site Safety Checklist — WO-1042", "Compliance", "Approved", "Order WO-1042", "Today"],
              ["Fiber Splice Photo — Task 88", "Field Photo", "Approved", "Task #88", "Yesterday"],
              ["Customer Sign-off — WO-1039", "Proof of Work", "Approved", "Order WO-1039", "Yesterday"],
              ["Meter Install Form — WO-1035", "Work Order", "Pending Review", "Order WO-1035", "2 days ago"],
              ["HVAC Inspection Report", "Inspection", "Approved", "Vendor — Apex Telecom", "3 days ago"],
              ["Permit Documentation — WO-1028", "Permit", "Draft", "Order WO-1028", "4 days ago"],
            ]
              .map(
                ([title, type, status, linked, updated]) => `
              <tr style="border-top:1px solid #e2e8f0;">
                <td style="padding:14px 16px;color:#0f172a;font-weight:500;">${title}</td>
                <td style="padding:14px 16px;color:#475569;">${type}</td>
                <td style="padding:14px 16px;">
                  <span style="display:inline-block;padding:2px 10px;border-radius:999px;font-size:12px;font-weight:600;${
                    status === "Approved"
                      ? "background:#dcfce7;color:#166534;"
                      : status === "Pending Review"
                        ? "background:#fef9c3;color:#854d0e;"
                        : "background:#f1f5f9;color:#475569;"
                  }">${status}</span>
                </td>
                <td style="padding:14px 16px;color:#475569;">${linked}</td>
                <td style="padding:14px 16px;color:#64748b;">${updated}</td>
              </tr>`
              )
              .join("")}
          </tbody>
        </table>
      </div>
    </div>`;
}

async function blockPaperlessRequests(page) {
  const handler = (route) =>
    route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({ ok: true, token: "tour-demo" }),
    });

  await page.route("**/api/paperless-ui/**", handler);
  await page.route("**/paperless/**", handler);
}

async function showDocumentsTourDemo(page) {
  const markup = documentsDemoMarkup();
  await page.evaluate((html) => {
    let overlay = document.getElementById("wfm-tour-documents-overlay");
    if (!overlay) {
      overlay = document.createElement("div");
      overlay.id = "wfm-tour-documents-overlay";
      overlay.style.cssText =
        "position:fixed;top:0;left:16rem;right:0;bottom:0;z-index:99999;background:#ffffff;overflow:auto;padding:32px;";
      document.body.appendChild(overlay);
    }
    overlay.innerHTML = html;
  }, markup);
}

function documentsTourGuardScript(markup) {
  if (!window.location.pathname.includes("/documents")) return;

  const install = () => {
    if (document.getElementById("wfm-tour-documents-overlay")) return;
    const overlay = document.createElement("div");
    overlay.id = "wfm-tour-documents-overlay";
    overlay.style.cssText =
      "position:fixed;top:0;left:16rem;right:0;bottom:0;z-index:99999;background:#ffffff;overflow:auto;padding:32px;";
    overlay.innerHTML = markup;
    if (document.body) {
      document.body.appendChild(overlay);
    }
  };

  install();
  document.addEventListener("DOMContentLoaded", install);
  new MutationObserver(install).observe(document.documentElement, { childList: true, subtree: true });
}

async function prepareDocumentsPage(page, segment) {
  await blockPaperlessRequests(page);
  await page.goto(`${BASE_URL}${segment.path}`, { waitUntil: "domcontentloaded", timeout: 60000 });
  await page.waitForSelector("text=Document Management", { timeout: 30000 }).catch(() => {});
  await showDocumentsTourDemo(page);
  await page.waitForTimeout(800);
  await page.evaluate(({ title }) => {
    document.title = `WFMApp — ${title}`;
  }, segment);
}

async function showConclusionOverlay(page) {
  await page.evaluate(() => {
    if (document.getElementById("wfm-tour-outro")) return;
    const wrap = document.createElement("div");
    wrap.id = "wfm-tour-outro";
    wrap.innerHTML = `
      <div style="position:fixed;inset:0;z-index:9999;background:linear-gradient(135deg,rgba(15,23,42,0.55),rgba(180,83,9,0.35));display:flex;align-items:center;justify-content:center;padding:32px;">
        <div style="max-width:720px;background:rgba(255,255,255,0.97);border-radius:24px;padding:40px 48px;box-shadow:0 24px 80px rgba(0,0,0,0.25);text-align:center;border:1px solid rgba(255,255,255,0.8);">
          <div style="width:64px;height:64px;border-radius:16px;background:#b45309;color:white;display:flex;align-items:center;justify-content:center;font-weight:700;font-size:28px;margin:0 auto 20px;">FSM</div>
          <h2 style="margin:0 0 12px;font-size:28px;font-weight:700;color:#0f172a;letter-spacing:-0.02em;">Transform Your Field Operations</h2>
          <p style="margin:0;font-size:17px;line-height:1.6;color:#475569;">Unified dispatch · Smart scheduling · Real-time visibility · Mobile-ready execution</p>
        </div>
      </div>`;
    document.body.appendChild(wrap);
  });
}

async function preparePage(page, segment) {
  if (segment.type === "documents-demo") {
    await prepareDocumentsPage(page, segment);
    return;
  }

  const maxAttempts = 4;

  for (let attempt = 1; attempt <= maxAttempts; attempt++) {
    await page.goto(`${BASE_URL}${segment.path}`, { waitUntil: "domcontentloaded", timeout: 60000 });
    try {
      await page.waitForLoadState("networkidle", { timeout: 30000 });
    } catch {
      /* Some pages keep long-polling connections open */
    }

    await waitForLoadingToFinish(page);
    await page.waitForTimeout(1500);
    await hideErrorUi(page);

    const hasErrors = await pageHasVisibleErrors(page);
    if (!hasErrors) {
      if (segment.type === "conclusion") {
        await showConclusionOverlay(page);
      }
      await page.evaluate(({ title }) => {
        document.title = `WFMApp — ${title}`;
      }, segment);
      return;
    }

    console.warn(`  Visible errors on ${segment.path} (attempt ${attempt}/${maxAttempts}), retrying...`);
    await page.waitForTimeout(2000 * attempt);
  }

  await hideErrorUi(page);
  if (segment.type === "conclusion") {
    await showConclusionOverlay(page);
  }
  console.warn(`  Proceeding on ${segment.path} after removing error UI`);
}

async function warmUpPages(page, segments) {
  const paths = [...new Set(segments.map((s) => s.path).filter((p) => p !== "/login" && p !== "/documents"))];
  console.log(`Warming up ${paths.length} routes...`);
  for (const route of paths) {
    await page.goto(`${BASE_URL}${route}`, { waitUntil: "domcontentloaded", timeout: 60000 }).catch(() => {});
    await page.waitForTimeout(800);
  }
}

function tourRecordingInitScript() {
  const style = document.createElement("style");
  style.textContent = `
    nextjs-portal,
    [data-nextjs-dialog],
    [data-nextjs-toast],
    .nextjs-container-errors-body {
      display: none !important;
    }
  `;
  document.documentElement.appendChild(style);
}

async function recordSegment(browser, storageState, segment, index) {
  const slug = String(index + 1).padStart(2, "0") + "-" + segment.title.toLowerCase().replace(/[^a-z0-9]+/g, "-");
  const audioPath = path.join(SEGMENTS_DIR, `${slug}.m4a`);
  const mergedPath = path.join(SEGMENTS_DIR, `${slug}.mp4`);
  const isLoginPage = segment.path === "/login" && segment.type !== "conclusion";
  const isDocumentsDemo = segment.type === "documents-demo";

  const duration = generateNarrationAudio(segment.narration, audioPath);
  const dwellMs = Math.ceil(duration * 1000) + 1500;

  const context = await browser.newContext({
    viewport: { width: 1920, height: 1080 },
    storageState: isLoginPage ? undefined : storageState,
    recordVideo: {
      dir: SEGMENTS_DIR,
      size: { width: 1920, height: 1080 },
    },
  });

  await context.addInitScript(tourRecordingInitScript);
  if (isDocumentsDemo) {
    await context.addInitScript(documentsTourGuardScript, documentsDemoMarkup());
  }

  const page = await context.newPage();

  if (isDocumentsDemo) {
    await blockPaperlessRequests(page);
  }

  await preparePage(page, segment);
  await page.waitForTimeout(dwellMs);

  const videoPath = await page.video().path();
  await context.close();

  const webmPath = path.join(SEGMENTS_DIR, `${slug}.webm`);
  fs.renameSync(videoPath, webmPath);
  mergeSegment(webmPath, audioPath, mergedPath, isDocumentsDemo ? 2 : 0);
  fs.unlinkSync(webmPath);

  return mergedPath;
}

async function concatSegments(segmentPaths, finalPath) {
  const listFile = path.join(SEGMENTS_DIR, "concat.txt");
  const lines = segmentPaths.map((p) => `file '${path.basename(p).replace(/'/g, "'\\''")}'`).join("\n");
  fs.writeFileSync(listFile, lines);
  execSync(
    [
      "ffmpeg",
      "-y",
      "-f",
      "concat",
      "-safe",
      "0",
      "-i",
      JSON.stringify(listFile),
      "-c",
      "copy",
      JSON.stringify(finalPath),
    ].join(" "),
    { stdio: "inherit" }
  );
}

async function main() {
  requireTool("say");
  requireTool("afconvert");
  requireTool("afinfo");
  requireTool("ffmpeg");

  if (!fs.existsSync(NARRATION_FILE)) {
    throw new Error(`Missing narration file: ${NARRATION_FILE}`);
  }

  const segments = JSON.parse(fs.readFileSync(NARRATION_FILE, "utf8"));
  fs.mkdirSync(SEGMENTS_DIR, { recursive: true });

  console.log(`Recording ${segments.length} segments for the WFMApp product tour...`);
  console.log(`Base URL: ${BASE_URL}`);

  const browser = await chromium.launch({ headless: true });

  const authContext = await browser.newContext({ viewport: { width: 1920, height: 1080 } });
  await authContext.addInitScript(tourRecordingInitScript);
  const authPage = await authContext.newPage();
  await login(authPage);
  await warmUpPages(authPage, segments);
  const storageState = await authContext.storageState();
  await authContext.close();

  const mergedSegments = [];
  for (let i = 0; i < segments.length; i++) {
    const segment = segments[i];
    console.log(`\n[${i + 1}/${segments.length}] ${segment.title} (${segment.path})`);
    const out = await recordSegment(browser, storageState, segment, i);
    mergedSegments.push(out);
  }

  await browser.close();

  const finalPath = path.join(OUT_DIR, "wfmapp-ui-tour.mp4");
  await concatSegments(mergedSegments, finalPath);

  console.log(`\nDone. Full tour video: ${finalPath}`);
  console.log(`Segment files: ${SEGMENTS_DIR}`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
