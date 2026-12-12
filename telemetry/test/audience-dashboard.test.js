import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const dashboard = JSON.parse(readFileSync(new URL("../grafana/ahaarly-website-audience.json", import.meta.url)));

test("OB-L13 queries only aggregate data for the Ahaarly hostname and chosen time range", () => {
  assert.equal(dashboard.uid, "ahaarly-website-audience");
  assert.equal(dashboard.refresh, "");
  assert.equal(dashboard.time.from, "now-7d");
  assert.equal(dashboard.timezone, "utc");
  assert.equal(dashboard.panels.length, 9);
  for (const panel of dashboard.panels) {
    const [target] = panel.targets;
    assert.equal(target.datasource.uid, "${CF_WEB_ANALYTICS}");
    assert.equal(target.url, "https://api.cloudflare.com/client/v4/graphql");
    assert.equal(target.parser, "backend");
    assert.equal(target.url_options.method, "POST");
    assert.deepEqual(target.url_options.headers, [{ key: "Content-Type", value: "application/json" }]);
    assert.match(target.root_selector, /\$assert\(\$count\(errors\) = 0/);
    const { query } = JSON.parse(target.url_options.data);
    assert.match(query, /ahaarly\.piyushdoorwar\.com/);
    assert.ok(query.includes('datetime_geq: "${__from:date:iso}"'));
    assert.ok(query.includes('datetime_lt: "${__to:date:iso}"'));
    assert.ok(Number(query.match(/limit: (\d+)/)[1]) <= 250);
    assert.doesNotMatch(query, /clientIP|userAgent\s|refererPath|requestQuery|queryString/);
    if (panel.id === 9) {
      assert.match(query, /httpRequestsAdaptiveGroups/);
      assert.match(query, /requestSource: "eyeball"/);
      assert.ok(query.includes('zoneTag: "${CF_ZONE_ID}"'));
      assert.doesNotMatch(query, /sum \{ visits/);
    } else {
      assert.match(query, /rumPageloadEventsAdaptiveGroups/);
      assert.ok(query.includes('accountTag: "${CF_ACCOUNT_ID}"'));
      assert.match(query, /sum \{ visits \}/);
    }
  }
});

test("OB-L13 covers website time series, map, and all approved audience dimensions", () => {
  const queries = dashboard.panels.map(p => JSON.parse(p.targets[0].url_options.data).query).join("\n");
  for (const dimension of ["date", "countryName", "userAgentBrowser", "userAgentOS", "deviceType", "refererHost", "requestPath"]) {
    assert.ok(queries.includes("dimensions { " + dimension + " }"));
  }
  const map = dashboard.panels.find(p => p.type === "geomap");
  assert.equal(map.options.layers[0].location.lookup, "Country");
  assert.equal(dashboard.templating.list.find(v => v.name === "CF_ACCOUNT_ID").query, "REPLACE_ACCOUNT_ID");
  assert.equal(dashboard.templating.list.find(v => v.name === "CF_ZONE_ID").query, "REPLACE_ZONE_ID");
});
