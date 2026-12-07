"use strict";
const assert = require("node:assert/strict");
const { execFileSync } = require("node:child_process");
const { mkdtempSync, rmSync } = require("node:fs");
const { tmpdir } = require("node:os");
const { join, resolve } = require("node:path");
const { chromium } = require("playwright");

(async () => {
  const fixture = mkdtempSync(join(tmpdir(), "trip-recorder-"));
  const root = resolve(__dirname, "..");
  const recorder = join(root, "android-recorder/app/src/main/java/jp/onsentrip/recorder");
  let browser;
  try {
    execFileSync("java", ["-m", "jdk.compiler/com.sun.tools.javac.Main", "-d", fixture,
      join(recorder, "PointJournal.java"), join(recorder, "GpxWriter.java"), join(__dirname, "fixtures/RecorderGpxFixture.java")], { stdio: "inherit" });
    browser = await chromium.launch({ ...(process.env.CHROMIUM_EXECUTABLE_PATH ? { executablePath: process.env.CHROMIUM_EXECUTABLE_PATH } : {}) });
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, timezoneId: "Asia/Tokyo", serviceWorkers: "block" });
    await page.goto(process.env.ONSEN_TEST_BASE_URL || "http://127.0.0.1:8765/");
    await page.waitForFunction(() => window.OnsenGpxImport?.ready() && document.getElementById("tripGpxInput"));
    const spot = await page.evaluate(() => {
      window.openTripView();
      const { lat, lng } = getCheckinZones(spots[0])[0];
      return { id: String(spots[0].id), lat, lng };
    });
    execFileSync("java", ["-cp", fixture, "RecorderGpxFixture", fixture, String(spot.lat), String(spot.lng)], { stdio: "inherit" });
    const input = page.locator("#tripGpxInput");
    const pendingAtSpot = () => page.evaluate(id => window.OnsenTravelDomainRecoveryV731.pending().filter(
      c => c.entityType === "onsen" && String(c.entityId) === id), spot.id);
    for (const idx of [0, 1, 1]) {
      await input.setInputFiles(join(fixture, `segment-${idx}.gpx`));
      await page.waitForFunction(() => document.getElementById("tripGpxStatus").textContent.includes("追加・") && !document.getElementById("tripGpxInput").disabled);
      const candidates = await pendingAtSpot();
      assert.equal(candidates.length, 1, "recording files on the same Japan day yield one pending visit");
      assert.equal(candidates[0].source, "gpx_import");
      assert.equal(candidates[0].accuracyM, null, "recorder's claimed accuracy does not grant strict GPS credit");
    }
    assert.deepEqual(await page.evaluate(() => loadCheckins()), [], "file import does not auto-register a visit");
    await page.locator("#settlementSelect").click();
    await page.locator("#settlementConfirm").click();
    await page.waitForFunction(() => !window.OnsenTripSettlement.diagnostics().busy);
    const records = await page.evaluate(id => loadCheckins().filter(c => String(c.spotId) === id), spot.id);
    assert.equal(records.length, 1);
    assert.equal(records[0].verificationType, "gpx_import");
    assert.equal(records[0].verificationLevel, "recorded");
    assert.equal((await pendingAtSpot()).length, 0);
    console.log("PASS Android journal + GPX writer → PWA file picker → one Japan-day candidate → confirmed ordinary visit");
  } finally {
    await browser?.close();
    rmSync(fixture, { recursive: true, force: true });
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
