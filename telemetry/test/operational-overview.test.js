import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const load = name => JSON.parse(readFileSync(new URL("../grafana/" + name + ".json", import.meta.url)));
const d = load("ahaarly-overview");
const panel = title => {
  const p = d.panels.find(p => p.title === title);
  assert.ok(p, title);
  return p;
};
const query = title => panel(title).targets[0].query;

test("OB-L11 covers ordered operational sections with non-overlapping panels", () => {
  assert.equal(d.uid, "ahaarly-overview");
  assert.equal(d.time.from, "now-7d");
  assert.equal(d.refresh, "");
  assert.deepEqual(d.panels.filter(p => p.type === "row").map(p => p.title.split(" · ")[0]), ["01","02","03","04","05","06"]);
  assert.equal(new Set(d.panels.map(p => p.id)).size, d.panels.length);
  for (let i = 0; i < d.panels.length; i++) {
    const a = d.panels[i].gridPos;
    assert.ok(a.x >= 0 && a.y >= 0 && a.w > 0 && a.h > 0 && a.x + a.w <= 24);
    for (const p of d.panels.slice(i + 1)) {
      const b = p.gridPos;
      assert.ok(a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y || b.y + b.h <= a.y,
        d.panels[i].title + " overlaps " + p.title);
    }
  }
});

test("OB-L11 account gauges, reliability, AI review and edge reuse source contracts", () => {
  const android = load("ahaarly-android");
  const backend = load("ahaarly-backend");
  const website = load("ahaarly-website-audience");
  const audience = load("ahaarly-audience");
  for (const id of [60,61,62,63,64,14,65]) {
    const p = android.panels.find(p => p.id === id);
    assert.deepEqual(panel(p.title).targets, p.targets);
  }
  assert.deepEqual(panel("Latest global account snapshot · sample time").targets, audience.panels.find(p => p.id === 106).targets);
  assert.deepEqual(panel("Review signals and fully priced confirmed task costs").targets, android.panels.find(p => p.id === 51).targets);
  for (const id of [1,2,3,5,8,9]) {
    const p = backend.panels.find(p => p.id === id);
    assert.deepEqual(panel(p.title).targets, p.targets);
  }
  for (const id of [1,9]) {
    const p = website.panels.find(p => p.id === id);
    assert.deepEqual(panel(p.title).targets, p.targets);
  }
  for (const v of ["datasource", "CF_WEB_ANALYTICS", "CF_ACCOUNT_ID", "CF_ZONE_ID"]) {
    assert.ok(d.templating.list.some(x => x.name === v));
  }
  for (const detail of [android,backend,website,audience]) {
    assert.ok(d.links.some(l => l.url === "/d/" + detail.uid && l.keepTime));
    assert.ok(detail.links.some(l => l.url === "/d/" + d.uid && l.keepTime));
  }
  for (const p of d.panels.filter(p => p.type !== "row")) {
    assert.ok(p.links.some(l => l.url.startsWith("/d/") && l.url.includes("from=") && l.url.includes("to=")), p.title);
  }
});

test("OB-L11 missing dependencies are explicit and aggregate ratios fail closed", () => {
  for (const title of ["Hosted AI streams · unavailable", "WAF blocks and tunnel health · external verification"]) {
    const p = panel(title);
    assert.equal(p.type, "text");
    assert.ok(!p.targets);
  }
  for (const title of ["Observed active installs","Uncaught crashes","Non-fatal errors"]) {
    assert.match(query(title), /HAVING (count\(\)|COUNT\(DISTINCT index1\)) > 0/);
  }
  assert.match(query("HTTP 5xx share (%)"), /NULLIF\(SUM\(_sample_interval \* double13\), 0\)/);
  const ai = query("Observed AI execution tier, escalations and priced coverage");
  assert.match(ai, /index1 = 'learning' AND blob2 = 'turn_execution'/);
  assert.match(ai, /double7\) AS escalations/);
  assert.match(ai, /double15 = 0 AND double14 > 0/);
  assert.match(ai, /NULLIF\(SUM/);
  for (const p of d.panels.flatMap(p => p.targets ?? [])) {
    assert.doesNotMatch(p.query ?? "", /\bJOIN\b|COALESCE|SELECT index1\b/i);
  }
});


test("OB-L10 business snapshots are latest gauges, not summed events", () => {
  for (const title of ["Account capacity · latest daily snapshot","Catalog, reports and deletion queues · latest daily snapshot"]) {
    const p = panel(title);
    assert.match(p.targets[0].query, /index1 = 'business_totals'/);
    assert.match(p.targets[0].query, /ORDER BY timestamp DESC LIMIT 1/);
    assert.doesNotMatch(p.targets[0].query, /SUM\(/);
    assert.ok(p.links.some(l => l.url === "https://ahaarly.piyushdoorwar.com/admin"));
  }
  assert.match(panel("Account capacity · latest daily snapshot").description,/unavailable until spec 24/);
});

test("AV-22 admin AI check totals are a latest daily gauge on the backend dashboard", () => {
  const p = load("ahaarly-backend").panels.find(p => p.title === "Admin AI checks · previous UTC day");
  assert.ok(p);
  assert.match(p.targets[0].query, /index1 = 'ai_check_totals'/);
  assert.match(p.targets[0].query, /ORDER BY timestamp DESC LIMIT 1/);
  assert.doesNotMatch(p.targets[0].query, /SUM\(/);
});
