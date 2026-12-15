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

test("RSI-21 separates compatible harness cohorts and preserves measurement coverage", () => {
  const summary = dashboard.panels.find(p => p.id === 52).targets[0].query;
  const latency = dashboard.panels.find(p => p.id === 53).targets[0].query;
  for (const q of [summary, latency]) {
    assert.match(q, /blob2 = 'harness_execution'/);
    assert.match(q, /GROUP BY skill, app_version, graph_version, skill_version, model_version, mode/);
    assert.ok(!q.includes("DISTINCT index1"));
  }
  assert.match(summary, /provider_calls_samples/);
  assert.match(summary, /incomplete_cost_or_outcome_samples/);
  assert.match(summary, /double15 < 0 OR double16 < 0/);
  assert.match(summary, /NULLIF\(SUM\(_sample_interval \* if\(double16 = 1, 1, 0\)\), 0\)/);
  assert.match(summary, /estimated_micros_per_success_including_failures/);
  assert.match(latency, /AND double2 >= 0/);
  assert.match(latency, /quantileExactWeighted\(0\.50\)\(double2, _sample_interval\)/);
  assert.match(latency, /quantileExactWeighted\(0\.95\)\(double2, _sample_interval\)/);
  assert.match(latency, /measured_latency_samples/);
});

test("RSI-03 first pass denominator includes failed observations and excludes unknown and retries", () => {
  const surface = dashboard.panels.find(p => p.id === 66).targets[0].query;
  assert.match(surface, /blob2 = 'turn_execution' AND double12 = 0/);
  assert.match(surface, /GROUP BY surface, app_version/);
  assert.match(surface, /unobserved_initial_executions/);
  assert.match(surface, /'first_pass_ready','multi_call_ready','recovered_ready','review_or_choice','not_ready','cancelled'/);
  assert.match(surface, /NULLIF\(SUM/);
  const audit = dashboard.panels.find(p => p.id === 67).targets[0].query;
  assert.match(audit, /blob2 = 'write_audit'/);
  assert.match(audit, /observed_duplicate_targets/);
  assert.match(audit, /unobserved_targets/);
  assert.match(audit, /NULLIF\(SUM\(_sample_interval \* double2\), 0\)/);
  assert.match(audit, /observation_coverage/);
});

test("OB-L3 counts distinct observed install IDs instead of retry rows", () => {
  const milestones = dashboard.panels.find(p => p.id === 68);
  const reference = dashboard.panels.find(p => p.id === 69);
  assert.match(milestones.targets[0].query, /COUNT\(DISTINCT index1\)/);
  for (const panel of [milestones, reference]) {
    assert.match(panel.targets[0].query, /blob1 = 'onboarding'/);
    assert.ok(!panel.targets[0].query.includes("SUM("));
    assert.match(panel.description, /not /i);
  }
  for (const name of ["signed_in", "key_saved", "first_message", "first_log_confirmed",
    "hc_permission_granted", "first_drink", "first_my_food"]) {
    assert.ok(reference.targets[0].query.includes("'" + name + "'"));
  }
});

test("OB-L4 cohort retention uses exact markers, distinct installs, coverage and mature windows", () => {
  const panel = dashboard.panels.find(p => p.id === 70);
  const q = panel.targets[0].query;
  assert.match(q, /COUNT\(DISTINCT index1\) AS observed_installs/);
  assert.match(q, /day_zero_observed/);
  assert.match(q, /INTERVAL '90' DAY/);
  assert.match(q, /INTERVAL '56' DAY/);
  assert.ok(!q.includes("$timeFilter"));
  for (const [day, lag] of [[1,8],[7,14],[30,37]]) {
    assert.ok(q.includes("blob17 = '" + day + "'"));
    assert.ok(q.includes("INTERVAL '" + lag + "' DAY"));
    assert.ok(q.includes("NULLIF(COUNT(DISTINCT index1), 0), NULL) AS d" + day + "_pct"));
  }
  const buckets = dashboard.panels.find(p => p.id === 71).targets[0].query;
  assert.ok(buckets.includes("('0','1','2-6','7-13','14-29','30+')"));
});


test("OB-L2 routing timing excludes unknown and legacy samples", () => {
  const panel = dashboard.panels.find(p => p.id === 72);
  const query = panel.targets[0].query;
  assert.match(query, /blob2 = 'turn_execution'/);
  assert.match(query, /blob10 IN \('text','photo','escalation'\)/);
  assert.match(query, /if\(double3 >= 0, 1, 0\)/);
  assert.match(query, /NULLIF/);
});


test("OB-L2 logical outcomes and edit buckets do not mix execution denominators", () => {
  const q = dashboard.panels.find(p => p.id === 73).targets[0].query;
  assert.match(q, /blob2 = 'message_outcome'/);
  assert.match(q, /blob2 = 'proposal_review'/);
  assert.ok(!q.includes("'turn_execution'"));
  assert.match(q, /double20 = 1 AND double15 = 0/);
  const edit = dashboard.panels.find(p => p.id === 74).targets[0].query;
  assert.match(edit, /blob8 = 'user_edited'/);
  assert.match(edit, /blob12 IN/);
  assert.match(edit, /GROUP BY surface, edit_bucket/);
  assert.match(edit, /'unknown'/);
  assert.match(q, /'action_offered'/);
  assert.match(q, /'clarification'/);
  assert.match(q, /'answered'/);
  assert.match(q, /double17 = 1/);
  assert.match(q, /measured_cache_write_tokens/);
  assert.match(q, /measured_cache_read_tokens/);
  assert.match(q, /GROUP BY surface, skill, outcome, initial_route/);
});


test("RSI-03 hydration write audit has separate coverage and receipt decisions", () => {
  const q = dashboard.panels.find(p => p.id === 75).targets[0].query;
  assert.match(q, /blob6 = 'hydration_sync'/);
  assert.match(q, /observed_duplicate_targets/);
  assert.match(q, /unobserved_targets/);
  assert.match(q, /double5\) AS receipt_conflicts/);
  assert.match(q, /double6\) AS reconciled_receipts/);
  assert.match(q, /NULLIF\(SUM\(_sample_interval \* double2\), 0\)/);
  assert.match(dashboard.panels.find(p=>p.id===67).targets[0].query,/blob6 = 'nutrition_sync'/);
});

test("RSI-03 local and catalog write decisions retain separate attempt denominators", () => {
  const q = dashboard.panels.find(p => p.id === 77).targets[0].query;
  assert.match(q, /blob6 IN \('my_food_save','my_food_edit','catalog_delivery'\)/);
  assert.match(q, /blob7 AS outcome/);
  assert.match(q, /unobserved_targets/);
  assert.match(q, /GROUP BY app_version, source, outcome/);
  assert.ok(!q.includes("duplicate_fraction"));
});

test("OB-L2 superseded reviews retain cost while observed actions stay outside logical outcomes", () => {
  const logical = dashboard.panels.find(p => p.id === 73).targets[0].query;
  assert.match(logical, /'confirmed','discarded','superseded'/);
  assert.ok(!logical.includes("'action_executed'"));
  const executed = dashboard.panels.find(p => p.title === "Observed executed AI actions (scoped)").targets[0].query;
  assert.match(executed, /blob8 = 'action_executed'/);
  assert.ok(!executed.includes("double13"));
});
