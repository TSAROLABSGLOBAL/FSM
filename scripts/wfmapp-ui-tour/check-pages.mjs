#!/usr/bin/env node
import { chromium } from "playwright";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const BASE_URL = process.env.WFMAPP_URL ?? "http://localhost:3000";
const segments = JSON.parse(fs.readFileSync(path.join(__dirname, "narration.json"), "utf8"));

const ERROR_PATTERNS = [
  /\b500\b/,
  /internal server error/i,
  /something went wrong/i,
  /application error/i,
  /failed to fetch/i,
  /reports api failed/i,
  /could not load/i,
  /backend unreachable/i,
  /is the scheduling service running/i,
];

async function login(page) {
  await page.goto(`${BASE_URL}/login`);
  await page.waitForSelector("#email", { timeout: 60000 });
  await page.fill("#email", "admin");
  await page.fill("#password", "Admin@2026!");
  await page.click('button[type="submit"]:has-text("Sign In")');
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30000 });
}

const browser = await chromium.launch({ headless: true });
const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } });
const page = await context.newPage();
await login(page);

for (const seg of segments) {
  await page.goto(`${BASE_URL}${seg.path}`, { waitUntil: "networkidle", timeout: 60000 });
  await page.waitForTimeout(3000);
  const text = await page.locator("body").innerText();
  const hits = ERROR_PATTERNS.filter((p) => p.test(text)).map((p) => p.toString());
  console.log(`${seg.path}: ${hits.length ? "ERRORS " + hits.join(", ") : "OK"}`);
  if (hits.length) {
    const snippet = text.split("\n").filter((l) => ERROR_PATTERNS.some((p) => p.test(l))).slice(0, 5);
    snippet.forEach((l) => console.log("  >", l.trim()));
  }
}

await browser.close();
