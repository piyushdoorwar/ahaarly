import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

test("OB-L7 dashboard sums exit counts separately from uncaught crashes", () => {
  const dashboard = JSON.parse(readFileSync(new URL("../grafana/ahaarly-android.json", import.meta.url)));
  const panel = dashboard.panels.find(p => p.id === 65);
  assert.ok(panel);
  assert.match(panel.targets[0].query, /blob2 AS exit_reason, blob3 AS app_version, blob5 AS screen/);
  assert.match(panel.targets[0].query, /SUM\(_sample_interval \* double1\) AS exits/);
  assert.match(panel.targets[0].query, /blob1 = 'process_exit' AND \$timeFilter/);
  assert.doesNotMatch(panel.targets[0].query, /JOIN|index1|COALESCE/i);
  assert.equal(new Set(dashboard.panels.map(p => p.id)).size, dashboard.panels.length);
});
