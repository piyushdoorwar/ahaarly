import assert from "node:assert/strict";
import { test } from "node:test";
import { readFileSync } from "node:fs";
import { renderGroup } from "../grafana/render-operational-alerts.mjs";

const config = JSON.parse(readFileSync(new URL("../grafana/operational-alerts.json", import.meta.url)));
const rules = new Map(config.rules.map(r => [r.uid, r]));
const args = { datasourceUid: "test-read-only", folderUid: "test-folder", receiver: "operator-email" };
const query = id => rules.get("ahaarly-" + id).query;

test("OB-L6 and PB-12 production alert policy thresholds, duration and scope", () => {
  assert.equal(config.evaluationIntervalSeconds, 60);
  assert.equal(rules.size, 5);
  const expected = [
    ["heartbeat-missing","lt",1,"0s",600,"Alerting"],
    ["postgres-unready","lt",1,"0s",180,"NoData"],
    ["api-5xx-share","gt",2,"10m",300,"NoData"],
    ["vm-memory-high","gt",85,"10m",180,"NoData"],
    ["crash-free-version","lt",99,"5m",86400,"OK"]
  ];
  for (const [id, op, threshold, pending, window, noData] of expected) {
    const r = rules.get("ahaarly-" + id);
    assert.deepEqual([r.operator,r.threshold,r.pending,r.windowSeconds,r.noDataState],[op,threshold,pending,window,noData]);
    assert.doesNotMatch(r.query, /\$timeFilter|\$\{|JOIN|SELECT index1\b|COALESCE/i);
    if (id !== "crash-free-version") assert.match(r.query, /index1 = 'heartbeat' AND blob1 = 'production'/);
    assert.ok(r.query.includes("timestamp > NOW()"));
  }
  assert.match(query("heartbeat-missing"), /COUNT\(\).*INTERVAL '10' MINUTE/);
  assert.match(query("postgres-unready"), /double9 AS value.*ORDER BY timestamp DESC LIMIT 1/);
  assert.match(query("vm-memory-high"), /double2 AS value.*ORDER BY timestamp DESC LIMIT 1/);
  assert.match(query("api-5xx-share"), /SUM\(_sample_interval \* double14\) \/ NULLIF\(SUM\(_sample_interval \* double13\), 0\)/);
  assert.match(query("api-5xx-share"), /HAVING COUNT\(\) > 0 AND SUM\(_sample_interval \* double13\) > 0/);
  assert.match(query("crash-free-version"), /blob1 != 'process_exit'/);
  assert.match(query("crash-free-version"), /index1 != 'learning'/);
  assert.match(query("crash-free-version"), /GROUP BY app_version HAVING COUNT\(DISTINCT index1\) >= 100/);
});

test("OB-L6 renderer creates stable isolated paused group, explicit routing and datasource", () => {
  const group = renderGroup(args);
  assert.equal(group.title, "ahaarly-operations");
  assert.equal(group.interval, 60);
  assert.equal(group.folderUid, args.folderUid);
  assert.equal(group.rules.length, 5);
  for (const r of group.rules) {
    assert.equal(r.folderUID, args.folderUid);
    assert.equal(r.ruleGroup, group.title);
    assert.equal(r.condition, "B");
    assert.equal(r.execErrState, "Error");
    assert.equal(r.isPaused, true);
    assert.equal(r.notification_settings.receiver, args.receiver);
    assert.equal(r.data[0].datasourceUid, args.datasourceUid);
    assert.equal(r.data[0].model.query, rules.get(r.uid).query);
    assert.equal(r.data[1].model.expression, "A");
    assert.equal(r.data[1].model.conditions[0].evaluator.params[0], rules.get(r.uid).threshold);
    const dashboard = JSON.parse(readFileSync(new URL("../grafana/" +
      (r.annotations.__dashboardUid__ === "ahaarly-android-obs" ? "ahaarly-android" : "ahaarly-backend") + ".json", import.meta.url)));
    assert.equal(dashboard.uid, r.annotations.__dashboardUid__);
    assert.ok(dashboard.panels.some(p => String(p.id) === r.annotations.__panelId__));
  }
  assert.deepEqual(renderGroup(args), group);
  assert.ok(renderGroup({...args, activate:true}).rules.every(r => !r.isPaused));
  for (const key of Object.keys(args)) assert.throws(() => renderGroup({...args,[key]:"REPLACE_ME"}));
  assert.throws(() => renderGroup({...args,activate:"yes"}));
  assert.throws(() => renderGroup({...args,orgID:0}));
});

test("PB-L1 and hosted AI dependencies are explicit, not fabricated rules", () => {
  assert.equal(config.deferred.length, 3);
  assert.ok(config.deferred.some(r => r.requirement === "PB-L1" && /Native Cloudflare/.test(r.reason)));
  assert.ok(config.deferred.some(r => /time to first byte/.test(r.metric) && /PB-11/.test(r.reason)));
  assert.ok(config.deferred.some(r => /5%/.test(r.metric) && /spec 24/.test(r.reason)));
});
