import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const dashboard = JSON.parse(readFileSync(new URL("../grafana/ahaarly-android.json", import.meta.url)));

test("OB-L8 estimates written points rather than payload event counts", () => {
  const panel = dashboard.panels.find(p => p.id === 76);
  assert.ok(panel);
  const query = panel.targets[0].query;
  assert.match(query, /SUM\(_sample_interval\) AS estimated_points/);
  assert.match(query, /COUNT\(\*\) AS observed_rows/);
  assert.match(query, /100\.0 \* SUM\(_sample_interval\) \/ 100000/);
  assert.match(query, /SUM\(_sample_interval\) >= 70000/);
  assert.match(query, /FROM ahaarly_android WHERE timestamp/);
  assert.doesNotMatch(query, /double1|blob1|index1|\$timeFilter/);
});

test("OB-L8 keeps partial days and missing observations distinct from a full week", () => {
  const panel = dashboard.panels.find(p => p.id === 76);
  const query = panel.targets[0].query;
  assert.match(query, /formatDateTime\(timestamp, '%Y-%m-%d'\)/);
  assert.match(query, /NOW\(\) - INTERVAL '7' DAY/);
  assert.match(query, /'partial today', 'completed day'/);
  assert.match(query, /GROUP BY day_utc ORDER BY day_utc DESC LIMIT 8/);
  assert.match(panel.description, /Missing days are unknown, not zero/);
  assert.match(panel.description, /seven consecutive completed days/);
  assert.match(panel.description, /not the account-wide billable quota/);
  assert.match(panel.description, /never sample error, crash or ai_turn/);
  assert.equal(new Set(dashboard.panels.map(p => p.id)).size, dashboard.panels.length);
  for (const other of dashboard.panels.filter(p => p !== panel)) {
    const a = panel.gridPos, b = other.gridPos;
    assert.ok(a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y || b.y + b.h <= a.y, other.title);
  }
});
