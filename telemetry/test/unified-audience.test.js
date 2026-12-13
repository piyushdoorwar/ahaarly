import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
const load = name => JSON.parse(readFileSync(new URL("../grafana/" + name + ".json", import.meta.url)));
const d = load("ahaarly-audience");
const panel = id => d.panels.find(p => p.id === id);
const query = id => panel(id).targets[0].query;

test("OB-L17 independent acquisition stages and production download aggregates", () => {
  assert.equal(d.uid, "ahaarly-audience");
  assert.equal(d.refresh, "");
  assert.equal(d.time.from, "now-7d");
  assert.match(JSON.parse(panel(101).targets[0].url_options.data).query, /rumPageloadEventsAdaptiveGroups/);
  for (const id of [102,107,108]) {
    assert.match(query(id), /SUM\(_sample_interval \* double1\)/);
    assert.match(query(id), /index1 = 'apk_download' AND blob1 = 'production' AND \$timeFilter/);
    assert.doesNotMatch(query(id), /JOIN/i);
  }
  assert.equal(panel(106).type, "table");
  assert.match(panel(106).title, /Global accounts/);
  assert.match(query(106), /index1 = 'account_totals' AND blob1 = 'production' AND \$timeFilter ORDER BY timestamp DESC LIMIT 1/);
  assert.doesNotMatch(query(106), /JOIN|SUM\(|blob[2-9]/i);
  assert.equal(new Set(d.panels.map(p => p.id)).size, d.panels.length);
});

test("OB-L17 install dimensions never expose individual IDs or named small cohorts", () => {
  assert.match(query(103), /blob10 != '' GROUP BY country HAVING installs >= 5/);
  assert.match(query(104), /^SELECT SUM\(installs\) AS installs FROM \(SELECT COUNT\(DISTINCT index1\) AS installs/);
  assert.match(query(104), /GROUP BY blob10 HAVING installs < 5 OR blob10 = ''\)$/);
  assert.match(query(105), /^SELECT COUNT\(DISTINCT index1\) AS installs FROM ahaarly_android WHERE \$timeFilter AND index1 != 'learning'$/);
  const dimensions = ["blob3","blob4","blob11","blob12","blob13","blob14"];
  for (let i = 0; i < dimensions.length; i++) {
    const q = query(110+i);
    assert.ok(q.startsWith("SELECT " + dimensions[i] + " AS "));
    assert.match(q, /COUNT\(DISTINCT index1\) AS installs/);
    assert.match(q, /HAVING installs >= 5/);
    assert.doesNotMatch(q, /JOIN|SELECT index1/i);
    if (i >= 2) assert.match(q, /blob1 = 'lifecycle' AND blob2 = 'app_open'/);
  }
});

test("OB-L17 reuses website query contracts and links existing dashboards", () => {
  const web = load("ahaarly-website-audience");
  for (const p of web.panels) {
    const reused = panel(p.id === 3 ? 101 : 200+p.id);
    assert.deepEqual(reused.targets, p.targets);
  }
  for (const name of ["ahaarly-android","ahaarly-backend","ahaarly-website-audience"]) {
    assert.ok(load(name).links.some(l => l.url === "/d/ahaarly-audience"));
  }
  for (const v of ["CF_WEB_ANALYTICS","CF_ACCOUNT_ID","CF_ZONE_ID","datasource"]) {
    assert.ok(d.templating.list.some(t => t.name === v));
  }
});

test("OB-L1 account gauges are never summed, joined to installs or made into fake zeroes", () => {
  const android = load("ahaarly-android");
  for (let i = 0; i < 5; i++) {
    const p = android.panels.find(p => p.id === 60+i);
    assert.ok(p);
    assert.match(p.targets[0].query, new RegExp("^SELECT double" + (i+1) + " AS "));
    assert.match(p.targets[0].query, /index1 = 'account_totals' AND blob1 = 'production' AND \$timeFilter ORDER BY timestamp DESC LIMIT 1/);
    assert.doesNotMatch(p.targets[0].query, /SUM\(|JOIN|COALESCE/i);
  }
});
