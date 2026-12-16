#!/usr/bin/env node
/**
 * Records a narrated smart-scheduling demo (Playwright + macOS say + ffmpeg).
 */
import { chromium } from "playwright";
import { execSync, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "../..");
const OUT_DIR = path.join(ROOT, "docs/recordings/smart-scheduling-demo");
const SEGMENTS_DIR = path.join(OUT_DIR, "segments");
const NARRATION_FILE = path.join(__dirname, "smart-scheduling-demo.json");

const BASE_URL = process.env.WFMAPP_URL ?? "http://localhost:3000";
const USERNAME = process.env.WFMAPP_TOUR_USER ?? "admin";
const PASSWORD = process.env.WFMAPP_TOUR_PASSWORD ?? "Admin@2026!";
const VOICE = process.env.WFMAPP_TOUR_VOICE ?? "Samantha";
const SPEECH_RATE = Number(process.env.WFMAPP_TOUR_RATE ?? "165");

function requireTool(name) {
  if (spawnSync("which", [name], { encoding: "utf8" }).status !== 0) {
    throw new Error(`Required tool not found: ${name}`);
  }
}

function audioDurationSeconds(filePath) {
  const info = execSync(`afinfo "${filePath}"`, { encoding: "utf8" });
  const match = info.match(/estimated duration:\s*([\d.]+)/i);
  if (!match) throw new Error(`Could not read duration for ${filePath}`);
  return parseFloat(match[1]);
}

function generateNarrationAudio(text, outM4a) {
  const aiff = outM4a.replace(/\.m4a$/, ".aiff");
  execSync(`say -v ${VOICE} -r ${SPEECH_RATE} -o ${JSON.stringify(aiff)} ${JSON.stringify(text)}`);
  execSync(`afconvert -f m4af -d aac ${JSON.stringify(aiff)} ${JSON.stringify(outM4a)}`);
  fs.unlinkSync(aiff);
  return audioDurationSeconds(outM4a);
}

function mergeSegment(videoPath, audioPath, outPath) {
  execSync(
    [
      "ffmpeg", "-y", "-i", JSON.stringify(videoPath), "-i", JSON.stringify(audioPath),
      "-c:v", "libx264", "-preset", "fast", "-crf", "23", "-c:a", "aac", "-b:a", "192k",
      "-shortest", "-movflags", "+faststart", JSON.stringify(outPath),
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

async function runActions(page, actions = []) {
  for (const action of actions) {
    if (action.type === "wait") {
      await page.waitForTimeout(action.ms ?? 1000);
    } else if (action.type === "click") {
      await page.getByRole("button", { name: action.text }).click({ timeout: 15000 });
      await page.waitForTimeout(800);
    } else if (action.type === "fill") {
      const selector = action.selector
        ?? (action.placeholder ? `input[placeholder*="${action.placeholder}"]` : "input");
      await page.locator(selector).first().fill(action.text ?? "");
      await page.waitForTimeout(400);
    } else if (action.type === "scroll") {
      const loc = page.locator(action.selector).first();
      if (await loc.count()) {
        await loc.scrollIntoViewIfNeeded();
      }
      await page.waitForTimeout(600);
    }
  }
}

async function preparePage(page, segment) {
  await page.goto(`${BASE_URL}${segment.path}`, { waitUntil: "domcontentloaded", timeout: 60000 });
  try {
    await page.waitForLoadState("networkidle", { timeout: 20000 });
  } catch {
    /* ignore */
  }
  await page.waitForTimeout(2000);
  await page.evaluate(({ title }) => {
    document.title = `WFM Smart Scheduling — ${title}`;
  }, segment);
}

async function recordSegment(browser, storageState, segment, index) {
  const slug = String(index + 1).padStart(2, "0") + "-" + segment.title.toLowerCase().replace(/[^a-z0-9]+/g, "-");
  const audioPath = path.join(SEGMENTS_DIR, `${slug}.m4a`);
  const mergedPath = path.join(SEGMENTS_DIR, `${slug}.mp4`);
  const isLoginPage = segment.path === "/login" && segment.type === "intro";

  const duration = generateNarrationAudio(segment.narration, audioPath);
  const actionMs = (segment.actions ?? []).reduce((sum, a) => sum + (a.ms ?? (a.type === "click" ? 1200 : 800)), 0);
  const dwellMs = Math.ceil(duration * 1000) + actionMs + 2000;

  const context = await browser.newContext({
    viewport: { width: 1920, height: 1080 },
    storageState: isLoginPage ? undefined : storageState,
    recordVideo: { dir: SEGMENTS_DIR, size: { width: 1920, height: 1080 } },
  });

  const page = await context.newPage();
  await preparePage(page, segment);
  await runActions(page, segment.actions ?? []);
  const remaining = dwellMs - actionMs - 2000;
  if (remaining > 0) await page.waitForTimeout(remaining);

  const videoPath = await page.video().path();
  await context.close();

  const webmPath = path.join(SEGMENTS_DIR, `${slug}.webm`);
  fs.renameSync(videoPath, webmPath);
  mergeSegment(webmPath, audioPath, mergedPath);
  fs.unlinkSync(webmPath);
  return mergedPath;
}

async function concatSegments(segmentPaths, finalPath) {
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

async function main() {
  requireTool("say");
  requireTool("afconvert");
  requireTool("afinfo");
  requireTool("ffmpeg");

  const demoMetaPath = path.join(OUT_DIR, "demo-order.json");
  let demoOrderId = process.env.DEMO_ORDER_ID ?? null;
  if (!demoOrderId && fs.existsSync(demoMetaPath)) {
    demoOrderId = JSON.parse(fs.readFileSync(demoMetaPath, "utf8")).orderId ?? null;
  }
  if (!demoOrderId) {
    throw new Error(`Missing demo order id. Run ./scripts/seed-smart-scheduling-demo.sh first.`);
  }

  const segments = JSON.parse(fs.readFileSync(NARRATION_FILE, "utf8")).map((segment) => ({
    ...segment,
    path: segment.path.replace("__DEMO_ORDER_ID__", demoOrderId),
  }));
  fs.mkdirSync(SEGMENTS_DIR, { recursive: true });

  console.log(`Recording ${segments.length} smart-scheduling demo segments...`);

  const browser = await chromium.launch({ headless: true });
  const authContext = await browser.newContext({ viewport: { width: 1920, height: 1080 } });
  const authPage = await authContext.newPage();
  await login(authPage);
  const storageState = await authContext.storageState();
  await authContext.close();

  const mergedSegments = [];
  for (let i = 0; i < segments.length; i++) {
    const segment = segments[i];
    console.log(`[${i + 1}/${segments.length}] ${segment.title}`);
    mergedSegments.push(await recordSegment(browser, storageState, segment, i));
  }
  await browser.close();

  const finalPath = path.join(OUT_DIR, "smart-scheduling-demo.mp4");
  await concatSegments(mergedSegments, finalPath);
  console.log(`\nDone: ${finalPath}`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
