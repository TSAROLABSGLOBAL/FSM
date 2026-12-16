#!/usr/bin/env node
import { chromium } from "playwright";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const slidesHtml = path.join(__dirname, "slides.html");
const outPdf = path.join(__dirname, "../../docs/recordings/bpmn-autodiscovery-demo/bpmn-autodiscovery-slides.pdf");

const browser = await chromium.launch();
const page = await browser.newPage();

await page.goto(`file://${slidesHtml}`, { waitUntil: "networkidle" });
await page.waitForTimeout(1000); // let any last repaints settle

await page.pdf({
  path: outPdf,
  width: "1280px",
  height: "720px",
  printBackground: true,
  margin: { top: "0", bottom: "0", left: "0", right: "0" },
});

await browser.close();
console.log(`PDF saved: ${outPdf}`);
