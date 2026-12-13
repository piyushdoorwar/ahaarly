import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const dashboard = JSON.parse(readFileSync(new URL("../grafana/ahaarly-android.json", import.meta.url)));

test("RSI-03 execution and confirmation costs have distinct denominators", () => {
  const execution = dashboard.panels.find(p => p.id === 50).targets[0].query;
  const review = dashboard.panels.find(p => p.id === 51).targets[0].query;
  assert.match(execution, /blob2 = 'turn_execution'/);
  assert.match(review, /blob2 = 'proposal_review'/);
  assert.match(execution, /validation_affected_executions/);
  assert.match(execution, /recovered_ready_executions/);
  assert.match(review, /cost_unknown_or_partial/);
  assert.match(review, /double17 = 1 AND double14 > 0 AND double15 = 0/);
  assert.match(review, /NULLIF\(SUM/);
  assert.match(review, /double20 = 1/);
  assert.match(review, /incomplete_or_legacy_task_chains/);
  assert.match(review, /confirmed_after_retry/);
  assert.match(review, /estimated_micros_per_fully_priced_task/);
  assert.ok(!review.includes("DISTINCT index1"));
});
