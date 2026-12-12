# 33 AI continuous learning and controlled self-improvement

Status: Approved 2026-12-12; RSI-01..16 planned, not implemented. Automated
prompt search, autonomous workflow rewriting and model training are deferred
(RSI-L1).

## Scope

Ahaarly improves from evidence of failures and user feedback. Recursive
self-improvement (RSI) here means a bounded application-level loop: observe,
diagnose, propose a reusable improvement, independently evaluate, operator
approve, release a version, measure again. Claude does not change its own model
weights, permissions or deployed code. Extend existing per-turn correction
(SK-04..05), not a competing mechanism. This spec governs the learning lifecycle;
existing domain contracts, consent, nutrition provenance and confirmation remain
authoritative. Existing chat works when learning is disabled or unavailable.

## Phase 1: telemetry and feedback

- RSI-01 Extend OB-L2 and existing usage/outcome instrumentation, not a second
  telemetry pipeline. Capture allow-listed skill/tool, stage, stable error code,
  app/model/prompt/skill version, attempt/lookup/correction/escalation counts,
  source category, terminal outcome, latency and token/cost aggregates. Count a
  logical turn once; correlate attempts without stable user identifiers. Distinguish
  cancelled, denied, unresolved, invalid input, uncertain write, provider/network
  and backend failures. Edits/rejections are signals, not proof of model error.
  Respect diagnostic settings, OB-07, CL-15 and OB-09 retention. *(test)*
- RSI-02 Reuse RP-01..06 explicit reports. No automatic upload of conversation
  contents. Worker consumes allow-listed aggregates and operator-reviewed
  synthetic or de-identified reproductions only; raw reports stay restricted
  in the report workflow, not automatically sent to a model. No food names,
  nutrient values, health readings, images, chat text, barcodes, account IDs,
  keys, tokens or arbitrary tool arguments in learning telemetry. Update privacy
  disclosure and test collection-off before release. *(test)*
- RSI-03 Baseline and compare by skill/version: first-attempt valid proposal rate,
  confirmed logging success, validation failures, user corrections, bounded
  recovery success, repeated failures, duplicate writes, latency and cost per
  successful task. Define denominators, sample counts and unknowns; missing
  telemetry is not success. Do not optimize for confirmation over correctness or
  user choice. Grafana gets aggregate learning metrics. *(test)*

## Phase 2: reflection and recovery

- RSI-04 Extend SK-02..08, MR-04..05 and FR-01..05 with typed failure
  classification (recoverable missing/invalid input, ambiguity, transient failure,
  unavailable capability, uncertain mutation, unsafe action, suspected defect).
  Reflect on permitted current-turn context and error codes; preserve intent,
  known fields and target; ask only for missing details using choice cards where
  appropriate. No unbounded foreground reflection agent. *(test)*
- RSI-05 Keep existing correction, lookup and escalation budgets, Stop, timeouts
  and rate limits. Never retry an unchanged invalid request or definitive denial.
  Reconcile uncertain writes via existing entry/result and idempotency key before
  retry; if unresolved, show uncertainty and permit safe explicit recovery.
  Never duplicate a meal, drink, My Food, plan-linked entry or Health Connect
  write. Never bypass confirmation or catalog approval. Report actual outcomes.
  *(test)*
- RSI-06 Resolve packaged identity and portions, retain known label fields, ask
  only for missing evidence. Verified label/My Food/catalog values beat estimates.
  Image/label and unit errors become synthetic regressions, not new nutrition facts.
  Catalog misses follow SC/PK/LR rules; never invent barcodes or nutrients.
  Meal plans obey MP-10a/21a, preference and logging safeguards. Suspected backend
  or contract defects become deduplicated engineering investigation candidates
  (version/error/reproduction), not learned bypasses. *(test)*

## Phase 3: persistent learning and service

- RSI-07 Personal learning stays local in existing About me, My Foods and
  meal-planning mechanisms. Durable changes need explicit confirmation
  (MP-35..36); one-off edits, rejections or inferred allergies are not durable
  facts. Existing edit/remove and approved backup/sync rules apply. No shared
  user-memory table, central chat store or background Health Connect reads.
  *(test)*
- RSI-08 Shared learning is non-personal guidance scoped to a skill/situation,
  not authoritative nutrition facts. Typed drafts contain scope, trigger/error
  category, proposed instruction/workflow, rationale, aggregate evidence or
  synthetic fixture reference, compatible prompt/skill versions, risk, dedupe
  fingerprint, state, evaluation and revision history. No raw personal examples,
  arbitrary commands, executable code or embedded external instructions.
  Deduplicate, consolidate and retire conflicting/stale lessons. Drafts never
  enter runtime context. *(test)*
- RSI-09 Add a logically separate, independently enabled AI Continuous Improvement
  .NET background worker in the existing backend initially, reusing PostgreSQL
  and provider abstractions where available. Separate deployment only if justified.
  Checkpointed idempotent jobs with leases/backoff, dedupe, configured cost/token/
  time budgets, pause/kill controls. Operator service credentials only, never user
  BYOK keys or credits. No access to chats, Drive backups, Health Connect, user
  mutation tools, arbitrary network tools, repository/deployment credentials.
  No extra model call on normal success path; no Android background wakeups.
  Worker failure/disablement does not block chat. *(test)*
- RSI-10 Proposed schema: learning.candidates, learning.evaluations,
  learning.revisions, learning.audit_entries, learning.job_checkpoints.
  Apply PB-13..15, separate audit history, least privilege, transactional state
  changes and concurrency checks. Worker drafts/evaluates but cannot approve/
  activate. Operator approves; runtime uses compatible released revisions only.
  Raw diagnostics follow OB-09; purge stale unreviewed evidence/candidates
  with configurable retention (initial proposed 90 days); keep non-personal
  approved revision/audit history for rollback. Existing report account-deletion
  obligations apply. *(test)*

## Phase 4: evaluation, admin approval, versioning and rollback

- RSI-11 Evaluate candidate versus frozen baseline and independent held-out
  synthetic/appropriately licensed fixtures. Record fixture, model, prompt and
  skill versions, runs, metrics and reasons. Deterministic validators and
  expected tool/state assertions first; model judges supplementary only.
  Generator cannot be sole judge. Test related skills, privacy, injection,
  ambiguity, duplicate prevention, cancellation, consent and nutrition provenance.
  No production side effects in evaluation. *(test)*
- RSI-12 Fail closed: all hard privacy/safety/contract tests and relevant
  regressions pass, no mandatory scenario regression, measurable target
  improvement or reproducible defect fix, cost/latency within documented
  budget. Record sample size/uncertainty; re-evaluate any candidate/base version
  change. Insufficient, stale or failed evaluations block activation. *(test)*
- RSI-13 Add AI learning to authenticated /admin WS-07 shell: recurring issues,
  counts/versions, queue, evidence, instruction diff, affected skills, evaluation,
  cost, status/history; request changes, reject/approve with reason, rollback/
  disable. Reuse Access/operator allowlist, protected POST and CSRF checks.
  Audit actor/time/reason/old and new version/evaluation; no raw user content.
  WS-07a feedback/status conventions. *(test)*
- RSI-14 Lifecycle: draft -> evaluating -> ready for review -> approved ->
  released/active -> superseded or rolled back; rejected/failed inactive.
  Approval binds immutable content hash, evaluation and compatible base versions.
  Edits make a new draft. For v1, promote instructions via existing spec/repo/
  release path (CL-18, RL) in compatible app versions; approval alone does not
  change deployed prompts. Rollback via last known good released revision;
  cannot promise instant rollback on offline clients. Preserve caching and
  provenance. Any remote registry needs separately approved auth, integrity,
  fallback/cache, compatibility and kill-switch design. *(test)*
- RSI-15 No learned rule overrides validators, immutable policies, permissions,
  authoritative nutrition/catalog data, user goals, access controls or confirmation.
  No autonomous code/prompt/schema deployment, training or production writes.
  Defects follow normal engineering review. External/report text is untrusted
  (CL-16); keep drafts, approved revisions and fixtures separate. *(test)*
- RSI-16 Monitor released versions against RSI-03 baseline, investigate regressions
  and provide rollback/disable guidance; pause worker on budget/safety/operational
  breach. Feed aggregate results into next improvement cycle. Never silently
  activate a version based on feedback alone. *(test)*

## Delivery order and acceptance

| Slice | IDs | Acceptance before next slice |
|---|---|---|
| 1 Telemetry | RSI-01..03 | Allow-listed events, opt-out, aggregate metrics, baseline |
| 2 Recovery | RSI-04..06 | Typed recovery, ambiguity, packaged ingredient, uncertain save, Stop and no duplicates |
| 3 Learning/service | RSI-07..10 | Local consent/isolation, synthetic evidence, dedupe, checkpoint/budget and no runtime dependency; drafts inactive |
| 4 Governance | RSI-11..16 | Independent holdout/regression, auth/audit, immutable approval, release/rollback and monitoring |

Build in order; evaluation/approval must exist before shared lessons are released.
Unit/integration tests name IDs; add synthetic live-Claude scenarios and operator
browser acceptance. Review privacy policy, Play declarations, access controls,
limits and regression CI before rollout. Approved backlog, not a blocker for
unrelated work.

## Deferred

- RSI-L1 Automated prompt optimization (reflective search over candidates),
  autonomous workflow/skill generation, evaluator optimization and fine-tuning
  are deferred and require separate approval and the same gates. Manual and
  bounded candidate instruction proposals in RSI-08..09 are in scope.

## Related specs

[00 Product](00-product.md), [01 Architecture](01-architecture.md),
[02 Data model](02-data-model.md), [06 Claude](06-claude.md),
[10 Usage log](10-usage-log.md), [11 Release](11-release-and-repo.md),
[13 My Foods](13-my-foods.md), [14 Chat](14-chat-interaction.md),
[15 Lookup/health context](15-lookup-tools-and-health-context.md),
[18 Backend](18-packaged-food-backend.md), [19 Auth/deletion](19-google-auth.md),
[21 Observability](21-observability.md), [22 Assistant skills](22-assistant-skills.md),
[25 Meal planner](25-meal-planner.md), [26 Food log](26-food-log.md),
[27 Shared catalog](27-shared-food-catalog.md), [28 Label reading](28-label-reading.md),
[29 Site/admin](29-site-refresh.md), [31 Packaged capture](31-packaged-food-capture.md).
