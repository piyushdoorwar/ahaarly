import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import worker, { AndroidDailyBudget, resetErrorLogDedupeForTests } from "../src/index.js";
import { sanitizeExceptionClass, sanitizeStackFrames, scrubString } from "../src/scrubber.js";

function createTestEnv(overrides = {}) {
  const androidPoints = [];
  const backendPoints = [];
  let allowRate = true;
  return {
    androidPoints,
    backendPoints,
    setRateAllowed(allowed) {
      allowRate = allowed;
    },
    env: {
      TELEMETRY_BACKEND_SECRET: "test-backend-auth-value-0123456789abcdef",
      ANDROID_TELEMETRY: {
        writeDataPoint(point) {
          androidPoints.push(point);
        },
      },
      BACKEND_METRICS: {
        writeDataPoint(point) {
          backendPoints.push(point);
        },
      },
      ANDROID_RATE_LIMITER: {
        async limit() {
          return { success: allowRate };
        },
      },
      ...overrides,
    },
  };
}

function jsonRequest(path, body, headers = {}) {
  return new Request(`https://ahaarly.com${path}`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "CF-Connecting-IP": "203.0.113.10",
      ...headers,
    },
    body: typeof body === "string" ? body : JSON.stringify(body),
  });
}

describe("Cloudflare telemetry Worker", () => {
  it("OB-L4 validates coarse week and exact-day checkpoints while accepting legacy app opens", async () => {
    const ctx = createTestEnv();
    const installId = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    const send = events => worker.fetch(jsonRequest("/telemetry/v1/android", { installId, appVersion: "0.4.0", sdkInt: 35, events }), ctx.env);
    const legacy = { category: "lifecycle", name: "app_open" };
    assert.equal((await send([legacy])).status, 202);
    assert.equal(ctx.androidPoints[0].blobs.length, 14);
    for (const [age, day] of [["0",""],["1","1"],["2-6",""],["7-13","7"],["7-13",""],["14-29",""],["30+","30"],["30+",""]]) {
      const e = { ...legacy, installAgeBucket: age, installCohortWeek: "2026-12-14", returnDay: day };
      assert.equal((await send([e])).status, 202);
      assert.deepEqual(ctx.androidPoints.at(-1).blobs.slice(14), [age, "2026-12-14", day]);
    }
    const valid = { ...legacy, installAgeBucket: "7-13", installCohortWeek: "2026-12-14", returnDay: "7" };
    for (const invalid of [{ returnDay: "30" }, { installCohortWeek: "2026-12-15" },
      { installCohortWeek: "2026-02-30" }, { installCohortWeek: "private@example.com" },
      { installAgeBucket: "8" }, { count: 2 }]) {
      assert.equal((await send([{ ...valid, ...invalid }])).status, 400);
    }
    const before = ctx.androidPoints.length;
    assert.equal((await send([{ ...valid, category: "feature", name: "dashboard_opened" }])).status, 202);
    assert.equal(ctx.androidPoints.length, before + 1);
    assert.equal(ctx.androidPoints.at(-1).blobs.length, 14);
  });

  it("OB-L3 accepts only fixed milestone names and one-count payloads, never private fields", async () => {
    const ctx = createTestEnv();
    const installId = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    const names = ["signed_in", "key_saved", "first_message", "first_log_confirmed", "hc_permission_granted", "first_drink", "first_my_food"];
    const send = events => worker.fetch(jsonRequest("/telemetry/v1/android", { installId, appVersion: "0.4.0", sdkInt: 35, events }), ctx.env);
    assert.equal((await send(names.map(name => ({ category: "onboarding", name, detail: "private@example.com", manufacturer: "secret", screen: "auth", secondary: 12 })))).status, 202);
    assert.equal(ctx.androidPoints.length, 7);
    for (const [i, point] of ctx.androidPoints.entries()) assert.deepEqual(point, {
      indexes: [installId], blobs: ["onboarding", names[i], "0.4.0", "", "app", "", "", "", "", "", "", "", "", ""], doubles: [1, 0, 0],
    });
    assert.equal((await send([{ category: "onboarding", name: "private@example.com" }])).status, 400);
    assert.equal((await send([{ category: "onboarding", name: "signed_in", count: 2 }])).status, 400);
    assert.equal(ctx.androidPoints.length, 7);
  });
  it("OB-L18 logs only the Worker's error code when an Android batch is rejected", async () => {
    const ctx = createTestEnv();
    const installId = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
    const lines = [];
    const warn = console.warn;
    console.warn = line => lines.push(line);
    try {
      const rejected = await worker.fetch(jsonRequest("/telemetry/v1/android", {
        installId, appVersion: "0.4.0", sdkInt: 35,
        events: [{ category: "feature", name: "dashboard_opened", detail: "private@example.com" }],
      }), ctx.env);
      assert.equal(rejected.status, 400);
      const accepted = await worker.fetch(jsonRequest("/telemetry/v1/android", {
        installId, appVersion: "0.4.0", sdkInt: 35, events: [{ category: "lifecycle", name: "app_open" }],
      }), ctx.env);
      assert.equal(accepted.status, 202);
    } finally {
      console.warn = warn;
    }
    assert.deepEqual(lines.map(line => JSON.parse(line)), [
      { type: "android_telemetry_rejected", status: 400, error: "invalid_event_detail" },
    ]);
    assert.ok(!lines.join("").includes("private@example.com") && !lines.join("").includes(installId));
  });
  it("OB-L7 stores only bounded process-exit counts with prior build and screen", async () => {
    const ctx = createTestEnv();
    const payload = { installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7", appVersion: "0.4.0", sdkInt: 35,
      events: [{ category: "process_exit", name: "anr_exit", exitVersion: "0.3.3", count: 2,
        screen: "dashboard", pid: 12345, timestamp: 123456, detail: "private description",
        frames: [{ className: "private" }], manufacturer: "private" }] };
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android", payload), ctx.env);
    assert.equal((await send()).status, 202);
    assert.deepEqual(ctx.androidPoints[0], { indexes: [payload.installId],
      blobs: ["process_exit", "anr_exit", "0.3.3", "", "dashboard", "", "", "", "", "", "", "", "", ""],
      doubles: [2, 0, 0] });
    payload.events = [{ category: "process_exit", name: "low_memory_exit", exitVersion: "unknown",
      screen: "unlisted-private-screen" }];
    assert.equal((await send()).status, 202);
    assert.equal(ctx.androidPoints[1].blobs[4], "app");
    assert.equal(ctx.androidPoints[1].blobs[2], "unknown");
    assert.deepEqual(ctx.androidPoints[1].doubles, [1, 0, 0]);
    for (const bad of [{ count: 0 }, { count: 65 }, { count: 1.5 }, { exitVersion: "secret" },
      { name: "uncaught_exception" }, { exitVersion: "" }]) {
      const original = payload.events[0];
      payload.events[0] = { ...original, ...bad };
      assert.equal((await send()).status, 400);
      payload.events[0] = original;
    }
    payload.sdkInt = 29;
    assert.equal((await send()).status, 400);
    assert.equal(ctx.androidPoints.length, 2);
  });

  it("RSI-21 stores anonymous harness measurements and preserves missing denominators", async () => {
    const ctx = createTestEnv();
    const harness = {skill: "food_log", graphVersion: 1, skillVersion: 1, mode: "optimized",
      modelVersion: "claude-sonnet-5", eligible: 2, executed: 1, skipped: 1, fallbacks: 1, invalidations: 1,
      guardContext: 0, guardAccess: 0, guardBudget: 0, guardAmbiguity: 1, guardResult: 0,
      providerCalls: 2, totalTokens: 300, costMicros: 123, latencyMs: 100, successful: true,
      corrections: 0, duplicates: 0, graphId: "private-id", receipts: ["private-receipt"]};
    const payload = {installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7", appVersion: "0.3.3", sdkInt: 35,
      events: [{category: "learning", name: "harness_execution", detail: "private-detail", harness}]};
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android", payload), ctx.env);
    assert.equal((await send()).status, 202);
    const point = ctx.androidPoints[0];
    assert.deepEqual(point.indexes, ["learning"]);
    assert.deepEqual(point.doubles, [1, 100, 2, 1, 1, 1, 1, 0, 0, 0, 1, 0, 2, 300, 123, 1, 0, 0]);
    assert.ok(!JSON.stringify(point).includes("private"));
    assert.ok(!JSON.stringify(point).includes(payload.installId));
    for (const key of ["providerCalls", "totalTokens", "costMicros", "latencyMs", "successful", "corrections", "duplicates"]) harness[key] = null;
    assert.equal((await send()).status, 202);
    assert.equal(ctx.androidPoints[1].doubles[1], -1);
    assert.deepEqual(ctx.androidPoints[1].doubles.slice(12), [-1, -1, -1, -1, -1, -1]);
    for (const [key, invalid] of [["skill", "private"], ["graphVersion", 2], ["mode", "synthetic"],
      ["skipped", 2], ["executed", 3], ["guardContext", 32], ["modelVersion", "private"], ["costMicros", -1]]) {
      const original = harness[key];
      harness[key] = invalid;
      assert.equal((await send()).status, 400);
      harness[key] = original;
    }
    assert.equal(ctx.androidPoints.length, 2);
  });

  it("RSI-03 stores matched confirmation cost and rejects invalid attribution", async () => {
    const ctx = createTestEnv();
    const payload = {installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7", appVersion: "0.3.3", sdkInt: 35,
      events: [{category: "learning", name: "proposal_review", learning: {skill: "food_proposal",
        outcome: "confirmed", costMatched: true, knownCostMicros: 123, pricedCalls: 2, unknownCostCalls: 1}}]};
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android", payload), ctx.env);
    assert.equal((await send()).status, 202);
    assert.deepEqual(ctx.androidPoints[0].doubles.slice(12), [123, 2, 1, 0, 1, 0, 0, 0]);
    payload.events[0].learning.outcome = "user_edited";
    assert.equal((await send()).status, 400);
    payload.events[0].learning.costMatched = false;
    payload.events[0].learning.validationFailures = 33;
    assert.equal((await send()).status, 400);
    assert.equal(ctx.androidPoints.length, 1);
  });

  it("RSI-03 stores bounded task coverage without local identifiers", async () => {
    const ctx = createTestEnv();
    const learning = {skill: "food_proposal", outcome: "confirmed", costMatched: true,
      taskExecutions: 2, taskComplete: true, pricedCalls: 2, knownCostMicros: 500, turnId: "local-private"};
    const payload = {installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7", appVersion: "0.3.3", sdkInt: 35,
      events: [{category: "learning", name: "proposal_review", learning}]};
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android", payload), ctx.env);
    assert.equal((await send()).status, 202);
    assert.deepEqual(ctx.androidPoints[0].doubles.slice(18), [2, 1]);
    assert.ok(!JSON.stringify(ctx.androidPoints[0]).includes("local-private"));
    learning.taskExecutions = 0;
    assert.equal((await send()).status, 400);
    learning.taskExecutions = 33;
    assert.equal((await send()).status, 400);
    learning.taskExecutions = 2;
    learning.costMatched = false;
    assert.equal((await send()).status, 400);
  });

  it("RSI-02 persists only bounded anonymous learning metrics", async () => {
    const ctx = createTestEnv();
    const payload = {installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7", appVersion: "0.3.3", sdkInt: 35,
      events: [{category: "learning", name: "turn_execution", durationMs: 100, count: 999,
        detail: "private example", model: "private example", learning: {skill: "food_proposal", outcome: "proposal_ready",
          promptVersion: "2026-12-12.1", tier: "fast", attempts: 2, corrections: 1, inputTokens: 200,
          chat: "private example", accountId: "private example"}}]};
    const res = await worker.fetch(jsonRequest("/telemetry/v1/android", payload), ctx.env);
    assert.equal(res.status, 202);
    const point = ctx.androidPoints[0];
    assert.deepEqual(point.indexes, ["learning"]);
    assert.deepEqual(point.doubles, [1, 100, -1, 2, 0, 1, 0, 200, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]);
    assert.ok(!JSON.stringify(point).includes("private example"));
    assert.ok(!JSON.stringify(point).includes(payload.installId));
    assert.equal(point.blobs[5], "food_proposal");
    payload.events[0].learning.skill = "private example";
    const invalid = await worker.fetch(jsonRequest("/telemetry/v1/android", payload), ctx.env);
    assert.equal(invalid.status, 400);
    assert.equal(ctx.androidPoints.length, 1);
  });

  it("OB-L2 stores bounded logical reply and edit metrics separately", async () => {
    const ctx = createTestEnv();
    const learning = {skill:"reply", outcome:"reply_ready", taskExecutions:2, taskComplete:true,
      attempts:2, inputTokens:40, photoCount:2, activeMs:180, initialRouteReason:"photo", firstTextMs:130};
    const payload = {installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"message_outcome",learning}]};
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.deepEqual(ctx.androidPoints[0].blobs.slice(9,13),["photo","2","","active_measured"]);
    assert.equal(ctx.androidPoints[0].doubles[1],180);
    assert.equal(ctx.androidPoints[0].doubles[2],130);
    learning.photoCount=33;
    assert.equal((await send()).status,400);
    payload.events[0]={category:"learning",name:"proposal_review",learning:{outcome:"user_edited",editBucket:">30%"}};
    assert.equal((await send()).status,202);
    assert.equal(ctx.androidPoints[1].blobs[11],">30%");
    payload.events[0].learning.editBucket="private";
    assert.equal((await send()).status,400);
  });

  it("OB-L2 accepts only matched superseded drafts and zero-cost action observations", async () => {
    const ctx = createTestEnv();
    const payload = {installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"proposal_review",learning:{skill:"my_food_draft",
        outcome:"superseded",costMatched:true,taskExecutions:1,taskComplete:true,attempts:1,inputTokens:40}}]};
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.equal(ctx.androidPoints[0].blobs[7],"superseded");
    payload.events[0].learning.costMatched=false;
    assert.equal((await send()).status,400);
    payload.events[0].learning={skill:"app_action",outcome:"action_executed"};
    assert.equal((await send()).status,202);
    assert.equal(ctx.androidPoints[1].blobs[7],"action_executed");
    assert.equal(ctx.androidPoints[1].doubles[12],0);
    payload.events[0].learning.inputTokens=1;
    assert.equal((await send()).status,400);
    delete payload.events[0].learning.inputTokens;
    payload.events[0].name="message_outcome";
    assert.equal((await send()).status,400);
    assert.equal(ctx.androidPoints.length,2);
  });

  it("OB-L2 stores only initial route and measured first text, not legacy zero", async () => {
    const ctx = createTestEnv();
    const learning = {skill:"reply",outcome:"reply_ready",attempts:1,initialRouteReason:"text",firstTextMs:0};
    const payload = {installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"turn_execution",durationMs:100,learning}]};
    const send = () => worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.equal(ctx.androidPoints[0].blobs[9],"text");
    assert.equal(ctx.androidPoints[0].doubles[2],0);
    delete learning.firstTextMs;
    assert.equal((await send()).status,202);
    assert.equal(ctx.androidPoints[1].doubles[2],-1);
    learning.initialRouteReason = "private";
    assert.equal((await send()).status,400);
    learning.initialRouteReason = "photo";
    learning.firstTextMs = -1;
    assert.equal((await send()).status,400);
    assert.equal(ctx.androidPoints.length,2);
  });

  it("RSI-03 separates readiness, recovery, choices, failures and unknown coverage", async () => {
    const ctx = createTestEnv();
    const base = {skill:"food_proposal",outcome:"proposal_ready",attempts:1,qualityObserved:true};
    const cases = [
      [base,"first_pass_ready"],
      [{...base,attempts:2},"multi_call_ready"],
      [{...base,attempts:2,validationFailures:1},"recovered_ready"],
      [{...base,skill:"my_food_choice",outcome:"reply_ready"},"review_or_choice"],
      [{...base,skill:"unknown",outcome:"provider_failure"},"not_ready"],
      [{...base,outcome:"cancelled"},"cancelled"],
      [{...base,attempts:0},"unobserved"],
      [{...base,qualityObserved:false},"unobserved"],
    ];
    const payload = {installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:cases.map(([learning])=>({category:"learning",name:"turn_execution",learning}))};
    const res = await worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal(res.status,202);
    assert.deepEqual(ctx.androidPoints.map(p=>p.blobs[16]),cases.map(([,quality])=>quality));
    assert.equal(ctx.androidPoints[3].blobs[4],"my_foods");
  });

  it("RSI-03 hydration observations isolate conflicts and reconciliation without identities", async () => {
    const ctx=createTestEnv();
    const audit={source:"hydration_sync",checked:1,duplicates:1,unobserved:0,conflicts:1,reconciled:0,recordId:"private-record"};
    const payload={installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"write_audit",writeAudit:audit}]};
    const send=()=>worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.equal(ctx.androidPoints[0].blobs[5],"hydration_sync");
    assert.deepEqual(ctx.androidPoints[0].doubles,[1,1,1,0,1,0]);
    assert.ok(!JSON.stringify(ctx.androidPoints[0]).includes("private-record"));
    assert.ok(!JSON.stringify(ctx.androidPoints[0]).includes(payload.installId));
    audit.reconciled=1;
    assert.equal((await send()).status,400);
    audit.reconciled=0;
    audit.conflicts=0;
    assert.equal((await send()).status,400);
    Object.assign(audit,{checked:0,duplicates:0,unobserved:1,reconciled:1});
    assert.equal((await send()).status,202);
    assert.deepEqual(ctx.androidPoints[1].doubles,[1,0,0,1,0,1]);
    audit.source="private";
    assert.equal((await send()).status,400);
  });

  it("RSI-03 targeted edits report matching state without claiming a verified receipt", async () => {
    const ctx=createTestEnv();
    const audit={source:"my_food_edit",outcome:"already_matches",checked:0,duplicates:0,unobserved:1,conflicts:0,reconciled:0,recordId:"private-edit"};
    const payload={installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"write_audit",writeAudit:audit}]};
    const send=()=>worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.deepEqual(ctx.androidPoints[0].blobs.slice(4),["my_foods","my_food_edit","already_matches"]);
    assert.deepEqual(ctx.androidPoints[0].doubles,[1,0,0,1,0,0]);
    assert.ok(!JSON.stringify(ctx.androidPoints).includes("private-edit"));
    Object.assign(audit,{checked:1,unobserved:0,reconciled:1,outcome:"reconciled"});
    assert.equal((await send()).status,400);
  });

  it("RSI-03 local and catalog attempts separate receipt matches from remote acknowledgements", async () => {
    const ctx=createTestEnv();
    const audit={source:"my_food_save",outcome:"reconciled",checked:1,duplicates:0,unobserved:0,conflicts:0,reconciled:1,recordId:"private-record"};
    const payload={installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"write_audit",writeAudit:audit}]};
    const send=()=>worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.deepEqual(ctx.androidPoints[0].blobs.slice(4),["my_foods","my_food_save","reconciled"]);
    assert.deepEqual(ctx.androidPoints[0].doubles,[1,1,0,0,0,1]);
    Object.assign(audit,{source:"catalog_delivery",outcome:"acknowledged",checked:0,unobserved:1,reconciled:0});
    assert.equal((await send()).status,202);
    assert.deepEqual(ctx.androidPoints[1].doubles,[1,0,0,1,0,0]);
    assert.ok(!JSON.stringify(ctx.androidPoints).includes("private-record"));
    audit.checked=1; audit.unobserved=0;
    assert.equal((await send()).status,400);
    Object.assign(audit,{checked:0,unobserved:1,outcome:"private"});
    assert.equal((await send()).status,400);
    Object.assign(audit,{outcome:"reconciled",checked:1,unobserved:0,reconciled:1});
    assert.equal((await send()).status,400);
  });

  it("RSI-03 stores only bounded duplicate observations and rejects impossible counts", async () => {
    const ctx=createTestEnv();
    const payload={installId:"7c9e6679-7425-40de-944b-e07fc1f90ae7",appVersion:"0.3.3",sdkInt:35,
      events:[{category:"learning",name:"write_audit",writeAudit:{checked:3,duplicates:1,unobserved:2,recordId:"private-record"}}]};
    const send=()=>worker.fetch(jsonRequest("/telemetry/v1/android",payload),ctx.env);
    assert.equal((await send()).status,202);
    assert.deepEqual(ctx.androidPoints[0].doubles,[1,3,1,2]);
    assert.ok(!JSON.stringify(ctx.androidPoints[0]).includes("private-record"));
    assert.ok(!JSON.stringify(ctx.androidPoints[0]).includes(payload.installId));
    payload.events[0].writeAudit.duplicates=4;
    assert.equal((await send()).status,400);
  });

  it("OB-01 accepts valid Android usage and Health Connect batches without embedded credentials", async () => {
    const ctx = createTestEnv();
    // RL-27: Kotlin serializes the same invented fixture, Worker accepts it.
    const contract = JSON.parse(readFileSync(new URL("../../app/src/test/resources/contracts/telemetry.json", import.meta.url), "utf8"));
    const installId = contract.request.installId;
    const res = await worker.fetch(jsonRequest("/telemetry/v1/android", contract.request), ctx.env);
    assert.equal(res.status, 202);
    assert.deepEqual(await res.json(), contract.response);
    assert.equal(ctx.androidPoints.length, 3);
    assert.deepEqual(ctx.androidPoints[0], {
      indexes: [installId],
      blobs: ["feature", "chat_message_sent", "0.3.3", "35", "day_chat", "with_photo", "", "", "", "", "", "", "", ""],
      doubles: [1, 0, 0],
    });
    assert.deepEqual(ctx.androidPoints[2].doubles, [1, 0, 3]);
  });

  it("OB-L14 stores only the edge country in blob10 for every Android event", async () => {
    for (const [edgeCountry, expected] of [
      ["IN", "IN"], ["GB", "GB"], ["XX", ""], ["T1", ""],
      ["in", ""], ["IND", ""], ["US\n", ""], [null, ""], [undefined, ""],
    ]) {
      const ctx = createTestEnv();
      const request = jsonRequest("/telemetry/v1/android", {
        installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        appVersion: "0.3.3",
        sdkInt: 35,
        country: "US",
        events: [
          { category: "lifecycle", name: "app_open", country: "CA" },
          { category: "feature", name: "chat_message_sent", detail: "text_only", country: "FR" },
        ],
      }, { "CF-IPCountry": "DE" });
      if (edgeCountry !== undefined) {
        Object.defineProperty(request, "cf", {
          value: { country: edgeCountry, city: "Example City", region: "Example Region", latitude: "1.23" },
        });
      }
      const res = await worker.fetch(request, ctx.env);
      assert.equal(res.status, 202);
      assert.equal(ctx.androidPoints.length, 2);
      for (const point of ctx.androidPoints) {
        assert.equal(point.blobs.length, 14);
        assert.equal(point.blobs[9], expected);
        assert.ok(!JSON.stringify(point).includes("Example City"));
        assert.ok(!JSON.stringify(point).includes("Example Region"));
        assert.ok(!JSON.stringify(point).includes("203.0.113.10"));
      }
    }
  });

  it("OB-L15 accepts device metadata only on app open and scrubs before truncation", async () => {
    const ctx = createTestEnv();
    const device = { manufacturer: " Example Maker ", model: "M".repeat(45), language: "en", formFactor: "tablet" };
    const request = jsonRequest("/telemetry/v1/android", {
      installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
      appVersion: "0.3.3", sdkInt: 35,
      events: [
        { category: "lifecycle", name: "app_open", ...device },
        { category: "feature", name: "dashboard_opened", ...device },
        { category: "health_connect", name: "hc_read", detail: "steps", ...device },
        { category: "lifecycle", name: "app_open" },
        { category: "lifecycle", name: "app_open", manufacturer: "X".repeat(45) + " person@example.org",
          model: "8901234567890", language: "en-US", formFactor: "desktop" },
        { category: "lifecycle", name: "app_open", manufacturer: "A\nB", model: "A\u0000B",
          language: "en\n", formFactor: "phone" },
      ],
    });
    Object.defineProperty(request, "cf", { value: { country: "IN" } });
    const res = await worker.fetch(request, ctx.env);
    assert.equal(res.status, 202);
    assert.equal(ctx.androidPoints.length, 6);
    assert.deepEqual(ctx.androidPoints[0].blobs.slice(9), ["IN", "Example Maker", "M".repeat(40), "en", "tablet"]);
    for (const point of ctx.androidPoints.slice(1, 5)) {
      assert.deepEqual(point.blobs.slice(9), ["IN", "", "", "", ""]);
    }
    assert.deepEqual(ctx.androidPoints[5].blobs.slice(9), ["IN", "", "", "", "phone"]);
  });

  it("OB-01 enforces body size <= 32 KB (413), per-IP rate limiting (429), and batch caps (400)", async () => {
    const ctx = createTestEnv();
    const oversized = "x".repeat(33 * 1024);
    const tooLarge = await worker.fetch(
      jsonRequest("/telemetry/v1/android", `{"pad":"${oversized}"}`),
      ctx.env,
    );
    assert.equal(tooLarge.status, 413);

    const tooManyEvents = Array.from({ length: 26 }, () => ({
      category: "lifecycle",
      name: "app_open",
      screen: "app",
      detail: "",
    }));
    const batchRejected = await worker.fetch(
      jsonRequest("/telemetry/v1/android", {
        installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        appVersion: "0.3.3",
        sdkInt: 35,
        events: tooManyEvents,
      }),
      ctx.env,
    );
    assert.equal(batchRejected.status, 400);

    ctx.setRateAllowed(false);
    const rateLimited = await worker.fetch(
      jsonRequest("/telemetry/v1/android", {
        installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        appVersion: "0.3.3",
        sdkInt: 35,
        events: [{ category: "lifecycle", name: "app_open", screen: "app", detail: "" }],
      }),
      ctx.env,
    );
    assert.equal(rateLimited.status, 429);
  });

  it("OB-01 and OB-02 verify backend bearer credential and write fixed catalog heartbeat columns", async () => {
    const ctx = createTestEnv();
    const unauth = await worker.fetch(
      jsonRequest("/telemetry/v1/backend", { kind: "heartbeat" }),
      ctx.env,
    );
    assert.equal(unauth.status, 401);

    const wrongBearer = await worker.fetch(
      jsonRequest(
        "/telemetry/v1/backend",
        { kind: "heartbeat" },
        { Authorization: "Bearer wrong-credential" },
      ),
      ctx.env,
    );
    assert.equal(wrongBearer.status, 401);

    const ok = await worker.fetch(
      jsonRequest(
        "/telemetry/v1/backend",
        {
          kind: "heartbeat",
          environment: "production",
          version: "0.3.3",
          route: "system",
          status: "ok",
          metrics: {
            processCpuPct: 4.5,
            vmMemoryUsedPct: 42.1,
            workingSetMb: 96.4,
            gcHeapMb: 31.2,
            gen2GcDelta: 1,
            threadCount: 14,
            threadPoolPending: 0,
            vmDiskUsedPct: 28.0,
            postgresReady: true,
            postgresLatencyMs: 1.8,
            postgresConnections: 3,
            postgresSizeMb: 18.5,
            httpRequests: 24,
            http5xx: 0,
            http429: 2,
            httpP95Ms: 19.4,
            catalogHits: 12,
            catalogMisses: 2,
            catalogUnavailable: 0,
            localFoodHits: 6,
          },
        },
        { Authorization: `Bearer ${ctx.env.TELEMETRY_BACKEND_SECRET}` },
      ),
      ctx.env,
    );

    assert.equal(ok.status, 202);
    assert.equal(ctx.backendPoints.length, 1);
    assert.deepEqual(ctx.backendPoints[0], {
      indexes: ["heartbeat"],
      blobs: ["production", "0.3.3", "system", "ok", "catalog_v2"],
      doubles: [4.5, 42.1, 96.4, 31.2, 1, 14, 0, 28.0, 1, 1.8, 3, 18.5, 24, 0, 2, 19.4, 12, 2, 0, 6],
    });
  });

  it("OB-L10 accepts only consistent authenticated business snapshots and preserves legacy points", async () => {
    const ctx = createTestEnv();
    const business = { accountCap: 1, admitted: 2, waitlisted: 3, draftsSubmitted: 10,
      draftsPending: 4, draftsApproved: 5, approvedProducts: 8, reportsSubmitted: 9,
      reportsPending: 2, deletionsPending: 1, email: "private@example.invalid" };
    const send = body => worker.fetch(jsonRequest("/telemetry/v1/backend", body,
      { Authorization: `Bearer ${ctx.env.TELEMETRY_BACKEND_SECRET}` }), ctx.env);
    assert.equal((await worker.fetch(jsonRequest("/telemetry/v1/backend", {kind:"heartbeat",business}),ctx.env)).status,401);
    assert.equal((await send({kind:"heartbeat",business})).status,202);
    assert.deepEqual(ctx.backendPoints[1],{indexes:["business_totals"],blobs:["production"],doubles:[1,2,3,10,4,5,8,9,2,1]});
    for (const bad of [null,{}, {...business,draftsApproved:7}, {...business,reportsPending:10}, {...business,accountCap:-1}, {...business,admitted:"2"}]) {
      assert.equal((await send({kind:"heartbeat",business:bad})).status,202);
    }
    assert.equal(ctx.backendPoints.filter(p=>p.indexes[0]==="business_totals").length,1);
    const before=ctx.backendPoints.length;
    const downloads=Array.from({length:257},(_,i)=>({version:`1.0.${i}`,country:"IN",count:1}));
    await send({kind:"heartbeat",business,accounts:{total:9,newToday:2,active1d:3,active7d:5,active30d:8},downloads});
    assert.equal(ctx.backendPoints.length-before,250);
  });

  it("AV-22 accepts only consistent counts-only admin AI check totals", async () => {
    const ctx = createTestEnv();
    const aiChecks = { checks: 4, failed: 1, suggestionsShown: 6, applied: 2, dropped: 1,
      inputTokens: 12000, outputTokens: 3000, costMicroUsd: 54321, barcode: "00000096385074" };
    const send = body => worker.fetch(jsonRequest("/telemetry/v1/backend", body,
      { Authorization: `Bearer ${ctx.env.TELEMETRY_BACKEND_SECRET}` }), ctx.env);
    assert.equal((await worker.fetch(jsonRequest("/telemetry/v1/backend", {kind:"heartbeat",aiChecks}),ctx.env)).status,401);
    assert.equal((await send({kind:"heartbeat",aiChecks})).status,202);
    assert.deepEqual(ctx.backendPoints.find(p=>p.indexes[0]==="ai_check_totals"),
      {indexes:["ai_check_totals"],blobs:["production"],doubles:[4,1,6,2,1,12000,3000,54321]});
    for (const bad of [null,{}, [], {...aiChecks,failed:5}, {...aiChecks,checks:-1}, {...aiChecks,applied:"2"}, {...aiChecks,costMicroUsd:1.5}]) {
      assert.equal((await send({kind:"heartbeat",aiChecks:bad})).status,202);
    }
    assert.equal(ctx.backendPoints.filter(p=>p.indexes[0]==="ai_check_totals").length,1);
    assert.ok(!JSON.stringify(ctx.backendPoints).includes("00000096385074"));
    const before=ctx.backendPoints.length;
    const downloads=Array.from({length:257},(_,i)=>({version:`1.0.${i}`,country:"IN",count:1}));
    await send({kind:"heartbeat",aiChecks,accounts:{total:9,newToday:2,active1d:3,active7d:5,active30d:8},downloads});
    assert.equal(ctx.backendPoints.length-before,250);
  });

  it("OB-L1 accepts only fixed account gauges on authenticated heartbeats without leaking extra fields", async () => {
    const ctx = createTestEnv();
    const accounts = { total: 9, newToday: 2, active1d: 3, active7d: 5, active30d: 8,
      email: "private@example.invalid", accountId: "private" };
    const send = body => worker.fetch(jsonRequest("/telemetry/v1/backend", body,
      { Authorization: `Bearer ${ctx.env.TELEMETRY_BACKEND_SECRET}` }), ctx.env);
    const denied = await worker.fetch(jsonRequest("/telemetry/v1/backend", { kind: "heartbeat", accounts }), ctx.env);
    assert.equal(denied.status, 401);
    assert.equal(ctx.backendPoints.length, 0);
    assert.equal((await send({ kind: "heartbeat", environment: "production", accounts })).status, 202);
    assert.deepEqual(ctx.backendPoints[1], { indexes: ["account_totals"], blobs: ["production"], doubles: [9, 2, 3, 5, 8] });
    for (const bad of [null, {}, { ...accounts, active1d: 6 }, { ...accounts, total: "9" },
      { ...accounts, newToday: -1 }, { ...accounts, active30d: 10 }]) {
      assert.equal((await send({ kind: "heartbeat", accounts: bad })).status, 202);
    }
    assert.equal(ctx.backendPoints.filter(p => p.indexes[0] === "account_totals").length, 1);
    await send({ kind: "heartbeat", accounts: { total: 0, newToday: 0, active1d: 0, active7d: 0, active30d: 0 } });
    assert.deepEqual(ctx.backendPoints.at(-1).doubles, [0, 0, 0, 0, 0]);
    const before = ctx.backendPoints.length;
    const downloads = Array.from({ length: 257 }, (_, i) => ({ version: `1.0.${i}`, country: "IN", count: 1 }));
    await send({ kind: "heartbeat", accounts, downloads });
    const points = ctx.backendPoints.slice(before);
    assert.equal(points.length, 250);
    assert.equal(points.filter(p => p.indexes[0] === "apk_download").reduce((sum, p) => sum + p.doubles[0], 0), 257);
  });

  it("OB-L16 writes only valid authenticated download aggregates and preserves heartbeat", async () => {
    const ctx = createTestEnv();
    const payload = {
      kind: "heartbeat", environment: "production", version: "0.3.4",
      downloads: [
        { version: "0.3.3", country: "IN", count: 7, ip: "203.0.113.10", userAgent: "private-agent" },
        { version: "0.3.3", country: "", count: 2 },
        { version: "other", country: "", count: 4 },
        { version: "0.3.3", country: "IN", count: 7 },
        { version: "0.3.3", country: "XX", count: 1 },
        { version: "0.3.3", country: "US\n", count: 1 },
        { version: "0.3.3\n", country: "IN", count: 1 },
        { version: "person@example.org", country: "IN", count: 1 },
        { version: "other", country: "IN", count: 1 },
        { version: "0.3.4", country: "IN", count: 0 },
        { version: "0.3.4", country: "IN", count: 1.5 },
      ],
    };
    const unauthorized = await worker.fetch(jsonRequest("/telemetry/v1/backend", payload), ctx.env);
    assert.equal(unauthorized.status, 401);
    assert.equal(ctx.backendPoints.length, 0);
    const res = await worker.fetch(jsonRequest("/telemetry/v1/backend", payload,
      { Authorization: `Bearer ${ctx.env.TELEMETRY_BACKEND_SECRET}` }), ctx.env);
    assert.equal(res.status, 202);
    assert.deepEqual(ctx.backendPoints[0].indexes, ["heartbeat"]);
    assert.deepEqual(ctx.backendPoints.slice(1), [
      { indexes: ["apk_download"], blobs: ["production", "0.3.3", "IN"], doubles: [7] },
      { indexes: ["apk_download"], blobs: ["production", "0.3.3", ""], doubles: [2] },
      { indexes: ["apk_download"], blobs: ["production", "other", ""], doubles: [4] },
    ]);
  });

  it("keeps the heartbeat and download totals within the Analytics Engine write limit", async () => {
    const ctx = createTestEnv();
    const downloads = Array.from({ length: 256 }, (_, index) => ({
      version: `0.13.${index}`, country: "IN", count: 1,
    }));
    downloads.push({ version: "other", country: "", count: 12 });
    const response = await worker.fetch(jsonRequest("/telemetry/v1/backend", { kind: "heartbeat", downloads },
      { Authorization: `Bearer ${ctx.env.TELEMETRY_BACKEND_SECRET}` }), ctx.env);

    assert.equal(response.status, 202);
    assert.equal(ctx.backendPoints.length, 250);
    assert.deepEqual(ctx.backendPoints[0].indexes, ["heartbeat"]);
    assert.deepEqual(ctx.backendPoints.at(-1), {
      indexes: ["apk_download"], blobs: ["production", "other", ""], doubles: [20],
    });
    assert.equal(ctx.backendPoints.slice(1).reduce((sum, point) => sum + point.doubles[0], 0), 268);
  });

  it("reports backend telemetry unavailable when its secret or metrics binding is missing", async () => {
    const { env } = createTestEnv();
    const health = () => new Request("https://example.test/telemetry/health");
    assert.equal((await worker.fetch(health(), env)).status, 200);

    for (const overrides of [{ TELEMETRY_BACKEND_SECRET: " " }, { BACKEND_METRICS: undefined }]) {
      const response = await worker.fetch(health(), { ...env, ...overrides });
      assert.equal(response.status, 503);
      assert.deepEqual(await response.json(), { status: "unavailable" });
    }
    const heartbeat = await worker.fetch(jsonRequest("/telemetry/v1/backend", { kind: "heartbeat" },
      { Authorization: `Bearer ${env.TELEMETRY_BACKEND_SECRET}` }), { ...env, BACKEND_METRICS: undefined });
    assert.equal(heartbeat.status, 503);
  });

  it("OB-02, OB-04, OB-07 scrub secrets, emails, barcodes, and Throwable messages from crash logs", async () => {
    const ctx = createTestEnv();
    const capturedLogs = [];
    const originalError = console.error;
    console.error = (msg) => capturedLogs.push(msg);
    try {
      const fakeAnthropicKey = ["sk", "ant", "fixture0123456789abcdef"].join("-");
      const res = await worker.fetch(
        jsonRequest("/telemetry/v1/android", {
          installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
          appVersion: "0.3.3",
          sdkInt: 35,
          events: [
            {
              category: "crash",
              name: "uncaught_exception",
              screen: "barcode",
              errorCode: "unexpected",
              exceptionClass:
                "java.lang.IllegalStateException: user@example.com scanned 8901030865275 with Bearer abc123xyz",
              message: `ate masala dosa with key ${fakeAnthropicKey}`,
              frames: [
                {
                  className: "java.util.Objects",
                  methodName: "requireNonNull",
                  fileName: "Objects.java",
                  lineNumber: 233,
                },
                {
                  className: "com.piyushdoorwar.ahaarly.ui.barcode.BarcodeLookupKt",
                  methodName: "submitBarcode",
                  fileName: "BarcodeLookup.kt",
                  lineNumber: 98,
                },
              ],
            },
          ],
        }),
        ctx.env,
      );

      assert.equal(res.status, 202);
      assert.equal(ctx.androidPoints.length, 1);
      const point = ctx.androidPoints[0];
      assert.equal(point.blobs[5], "unexpected:java.lang.IllegalStateException");
      assert.equal(point.blobs[6], "BarcodeLookupKt.submitBarcode:98");
      assert.equal(point.doubles[2], 1);

      assert.equal(capturedLogs.length, 1);
      const serialized = String(capturedLogs[0]);
      assert.ok(!serialized.includes("masala dosa"));
      assert.ok(!serialized.includes("user@example.com"));
      assert.ok(!serialized.includes("8901030865275"));
      assert.ok(!serialized.includes("sk-ant-"));
      assert.ok(!serialized.includes("abc123xyz"));
    } finally {
      console.error = originalError;
    }
  });

  it("OB-06a stores listed Claude error reasons and tiers, and drops anything else", async () => {
    const ctx = createTestEnv();
    const capturedLogs = [];
    const originalError = console.error;
    console.error = (msg) => capturedLogs.push(msg);
    try {
      const res = await worker.fetch(
        jsonRequest("/telemetry/v1/android", {
          installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
          appVersion: "0.5.5",
          sdkInt: 37,
          events: [
            {
              category: "error",
              name: "claude_error",
              screen: "day_chat",
              errorCode: "http_400",
              reason: "grammar_too_large",
              tier: "fast",
              exceptionClass: "com.anthropic.errors.BadRequestException",
              frames: [],
            },
            {
              category: "error",
              name: "claude_error",
              screen: "my_foods",
              errorCode: "http_400",
              reason: "The compiled grammar is too large for an invented meal",
              tier: "claude-haiku-5-5",
              frames: [],
            },
          ],
        }),
        ctx.env,
      );
      assert.equal(res.status, 202);
      assert.equal(ctx.androidPoints.length, 2);
      assert.equal(ctx.androidPoints[0].blobs[5], "http_400:com.anthropic.errors.BadRequestException");
      assert.equal(ctx.androidPoints[0].blobs[7], "grammar_too_large");
      assert.equal(ctx.androidPoints[0].blobs[8], "fast");
      assert.equal(ctx.androidPoints[1].blobs[7], "");
      assert.equal(ctx.androidPoints[1].blobs[8], "");
      assert.ok(String(capturedLogs[0]).includes('"reason":"grammar_too_large"'));
      assert.ok(!capturedLogs.join("\n").includes("invented meal"));
    } finally {
      console.error = originalError;
    }
  });

  it("OB-07 rejects unknown event names and scrubs PII patterns directly", async () => {
    const ctx = createTestEnv();
    const invalid = await worker.fetch(
      jsonRequest("/telemetry/v1/android", {
        installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        appVersion: "0.3.3",
        sdkInt: 35,
        events: [
          {
            category: "feature",
            name: "raw_chat_prompt",
            screen: "day_chat",
            detail: "Paneer tikka 250g",
          },
        ],
      }),
      ctx.env,
    );
    assert.equal(invalid.status, 400);
    assert.equal(ctx.androidPoints.length, 0);

    const scrubbed = scrubString(
      "mail person@domain.org uri content://media/external/images/42 code 8901234567890 path /data/user/0/com.piyushdoorwar.ahaarly/files/x",
      300,
    );
    assert.ok(!scrubbed.includes("person@domain.org"));
    assert.ok(!scrubbed.includes("content://"));
    assert.ok(!scrubbed.includes("8901234567890"));
    assert.ok(!scrubbed.includes("/data/user/0"));
    assert.equal(sanitizeExceptionClass("Npgsql.PostgresException: select * from users"), "Npgsql.PostgresException");
    const stack = sanitizeStackFrames([
      { className: "Ahaarly.Api.Catalog.ProductCatalog", methodName: "LookupAsync", fileName: "ProductCatalog.cs", lineNumber: 72 },
    ], "Ahaarly.Api");
    assert.equal(stack.topFrame, "ProductCatalog.LookupAsync:72");
  });

  it("TEL-1 caps error/crash events per batch and deduplicates console.error per signature", async () => {
    resetErrorLogDedupeForTests();
    const ctx = createTestEnv();
    const captured = [];
    const originalError = console.error;
    console.error = (msg) => captured.push(msg);
    try {
      const events = [
        ...Array.from({ length: 8 }, () => ({
          category: "crash",
          name: "uncaught_exception",
          screen: "day_chat",
          exceptionClass: "java.lang.IllegalStateException",
          frames: [{ className: "com.piyushdoorwar.ahaarly.ui.day.DayViewModel", methodName: "send", fileName: "DayViewModel.kt", lineNumber: 42 }],
        })),
        { category: "feature", name: "dashboard_opened" },
      ];
      const res = await worker.fetch(
        jsonRequest("/telemetry/v1/android", {
          installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
          appVersion: "0.4.0",
          sdkInt: 35,
          events,
        }),
        ctx.env,
      );
      assert.equal(res.status, 202);
      const body = await res.json();
      // 5 capped crash events + 1 feature event = 6 written.
      assert.equal(body.written, 6);
      assert.equal(ctx.androidPoints.length, 6);
      // Identical crash signature logged only once within the dedupe window.
      assert.equal(captured.length, 1);
    } finally {
      console.error = originalError;
    }
  });

  it("TEL-1 enforces the daily global Android budget and resets on UTC day rollover", async () => {
    const store = new Map();
    const budgetDo = new AndroidDailyBudget(
      {
        storage: {
          async get(k) { return store.get(k); },
          async put(k, v) { store.set(k, v); },
        },
      },
      {},
    );

    // Direct DO rollover & cap check.
    const callBudget = (body) => budgetDo.fetch(new Request("https://budget.internal/consume", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    })).then((r) => r.json());

    assert.deepEqual(await callBudget({ count: 3, limit: 5, day: "2026-12-17" }), { allowed: true, used: 3, limit: 5 });
    assert.deepEqual(await callBudget({ count: 3, limit: 5, day: "2026-12-17" }), { allowed: false, used: 3, limit: 5 });
    assert.deepEqual(await callBudget({ count: 3, limit: 5, day: "2026-12-18" }), { allowed: true, used: 3, limit: 5 });

    // Worker integration: rejects with 429 daily_budget_exceeded and writes zero points when DO denies.
    const ctx = createTestEnv({
      ANDROID_DAILY_BUDGET: {
        idFromName(name) { return name; },
        get() {
          return {
            async fetch() {
              return Response.json({ allowed: false, used: 80000, limit: 80000 });
            },
          };
        },
      },
    });
    const res = await worker.fetch(
      jsonRequest("/telemetry/v1/android", {
        installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        appVersion: "0.4.0",
        sdkInt: 35,
        events: [{ category: "lifecycle", name: "app_open" }],
      }),
      ctx.env,
    );
    assert.equal(res.status, 429);
    assert.deepEqual(await res.json(), { error: "daily_budget_exceeded" });
    assert.equal(ctx.androidPoints.length, 0);
  });

  it("TEL-2 fallback top frame never carries free text from the class name", () => {
    const stack = sanitizeStackFrames([
      { className: "Jane Doe lives at 12 Main Street", methodName: "run", fileName: "X.kt", lineNumber: 3 },
    ], "com.piyushdoorwar.ahaarly");
    assert.match(stack.topFrame, /^[A-Za-z0-9_$<>.:-]+$/);
    assert.ok(!stack.topFrame.includes(" "));
  });

  it("TEL-8 only accepts SemVer-like app versions", async () => {
    const { VERSION_RE } = await import("../src/scrubber.js");
    for (const ok of ["1.2.3", "0.0.0-dev", "1.2.3-rc.1"]) assert.ok(VERSION_RE.test(ok), ok);
    for (const bad of ["abcdefghijklmnopqrstuvwxyz012345", "1.2", "1.2.3 x", "x".repeat(40)]) assert.ok(!VERSION_RE.test(bad), bad);
  });

  it("X-11 accepts valid events in a batch and returns indexes of rejected events", async () => {
    const ctx = createTestEnv();
    const res = await worker.fetch(
      jsonRequest("/telemetry/v1/android", {
        installId: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        appVersion: "0.4.0",
        sdkInt: 35,
        events: [
          { category: "lifecycle", name: "app_open" },
          { category: "feature", name: "brand_new_future_event" },
          { category: "feature", name: "dashboard_opened" },
        ],
      }),
      ctx.env,
    );
    assert.equal(res.status, 202);
    assert.deepEqual(await res.json(), {
      status: "accepted",
      written: 2,
      rejected: [{ index: 1, error: "invalid_event_name" }],
    });
    assert.equal(ctx.androidPoints.length, 2);
  });
});
