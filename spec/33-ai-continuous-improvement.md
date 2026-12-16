# 33 AI continuous learning and controlled self-improvement

Status: Approved 2026-12-12; RSI-01..03 initial execution telemetry implemented, CI verified 2026-12-15; privacy acceptance pending; RSI-04..06 initial typed correction guard and isolated engineering-only defect intake implemented (partial; CI verified 2026-12-15); RSI-08/10 inactive typed draft, isolated storage and evidence consolidation foundation implemented (CI verified 2026-12-15); RSI-11/12 deterministic eligibility gate and offline evaluation runner foundation implemented (partial; CI verified 2026-12-15); RSI-09/10 checkpoint and lease/budget foundation implemented (partial; CI verified 2026-12-15); RSI-13/14 inactive operator review console foundation implemented (partial; CI verified 2026-12-15); RSI-07 local confirmation claim/account guard implemented (CI verified 2026-12-15; device acceptance pending); RSI-17/18 inactive Android typed graph, validation and guarded receipt eligibility foundations implemented (CI verified 2026-12-15); remaining RSI-09..26 planned (RSI-22..26 proof of concept only). Automated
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

Initial implementation (partial): DayChatRepository emits a single bounded summary per
execution, including in-turn correction/lookup/escalation counts, terminal outcome,
prompt version, tier, duration and completed provider token counts. The existing
Worker discards installation and device dimensions for learning rows. Grafana has a
skill/version baseline table. Explicit user retries are tagged separately from initial sends. Known model versions,
per-call estimated pricing, unpriced calls and separate review signals (confirm, edit,
discard, pending sync) are included. Privacy copy is updated. A bounded local receipt matches a confirmed proposal to its producing execution. The durable retry/proposal checkpoint stores only SHA-256 local key digests and sanitized cost totals in atomic app-private no-backup storage; raw IDs and digests never enter uploaded telemetry. Per-entry expiry is seven days (pruned on startup or next receipt operation, without background wakeups), with bounded capacity, consume-before-report, opt-out deletion and missing/expired/failed checkpoint attribution remaining explicit. Validation failures, ready-after-recovery, unsuccessful explicit retries, food/drink edits/removals and blocked stale confirmations are tracked separately. Blocked confirmations are not actual duplicate writes. Durable cross-execution cost attribution for observed Day Chat retries and proposal reviews is implemented, with restart, expiry, opt-out and consume-once regression tests; CI verified 2026-12-15. A crash before checkpoint or after consuming but before queuing can still lose attribution by design. True first-attempt rate across all intents, complete duplicate-write coverage and live Grafana verification remain open. Reports are not ingested by this path.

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

Initial Phase 2 slice (partial): Day Chat and My Foods use the shared existing
correction budget with stable validator-code recovery categories. Repeated
deterministically invalid name/input pairs ignore new tool IDs and request a
final clarification instead of further escalation; changed inputs and
evidence-dependent corrections retain existing validation. Typed denial and
uncertainty stop instructions do not claim an unverified outcome. An unavailable
withheld label photo has a typed error. Recovery instructions retain verified
facts and ask only for missing evidence. No additional successful-path call,
persistence, or telemetry of arguments is introduced. Actual uncertain-write
receipt reconciliation across domains, remaining typed error producers,
end-to-end packaged-food recovery is partially implemented (see follow-up below); device acceptance pending; CI verified 2026-12-15. The isolated engineering candidate intake is implemented below.

RSI-04/06 classification coverage: existing My Foods editor missing name, unit,
nutrient, brand and size errors now map to missing input; invalid portion, unknown,
invalid or duplicate nutrient and invalid meal plan map to invalid input. Tests
exercise the actual editor validator, typed result and meal-plan error mapping.
No change to correction budgets, nutrition authority, persistence or telemetry;
uncertain-write reconciliation and other Phase 2 work remain planned; CI verified 2026-12-15.

RSI-05 nutrition retry slice: explicit per-entry and per-day retries reconcile
owned Health Connect records when existing read permission and date policy allow.
A matching client ID/version and complete approved record resolves the existing
local receipt without another write; an equal/newer conflicting receipt remains
failed, never silently adopted. Missing/older or unreadable receipts use HC-06's
same-ID/version upsert; interrupted locally confirmed entries are eligible for
per-entry retry. No additional successful-path read, new permission, new row or
version bump. Regression tests cover lost responses, interruption, conflicting
receipts and mixed batch outcomes; CI verified 2026-12-15; device acceptance pending. Cross-domain recovery remains partial/planned.

RSI-05 / DH-16 hydration write retry slice: explicit per-row retry and reviewed existing
writes with a prior attempt reconcile owned Health Connect hydration receipts on the
existing enabled hydration read source, granted permission and seven-day read bound.
Matching client ID/version, time, offsets and volume settle the local pending receipt
without another write. Equal/newer conflicting or ambiguous receipts remain pending
with a visible error; older, missing or unreadable receipts fall back to the same
stable-ID/version upsert. No new permission, successful-path read, version bump or
new local record. Deletes retain the existing same-ID retry; absence in a limited
read is not treated as proof of deletion. Regression tests cover lost response,
conflicting/newer receipt, disabled read and older version. CI and device acceptance
pending.

RSI-05 / MF-17 My Foods save recovery: one account-bound local review slot records the exact approved values and stable operation/record ID before the Room mutation. Read-only receipt inspection and transactional recheck distinguish matching completion, safe retry and changed/removed edit targets; the linked source action transitions atomically. Explicit recovery from My Foods never repeats catalog submission; no automatic replay, extra AI call, new permission or Health Connect write. Manual, barcode and temporary chat save paths share the guard. CI verified 2026-12-15; device and browser acceptance pending; other cross-domain recovery remains planned.

RSI-06 engineering investigation slice (partial): the isolated .NET learning intake
accepts only typed tool-contract, backend-response-contract and persistence-invariant
defect codes, compatible skill/prompt versions and code-owned reproduction scenario keys.
Already aggregated evidence must have at least 20 samples and three failures; a trusted
operator-reviewed synthetic scenario is an alternative input. These are triage thresholds,
not proof of a defect or evaluation acceptance. The fingerprint binds code, reproduction,
scope and base version, not counts, and reuses the immutable candidate/audit transaction.
Repeated submissions do not create another draft or inflate counts. No raw exceptions,
arguments, identifiers, reports, food facts or free text enter this boundary. The operator
queue identifies engineering-only candidates and their code/scenario; even passing synthetic
evidence cannot enter the runtime-lesson evaluation path. No ticket creation, repo mutation,
foreground retries, live telemetry intake, independent reproduction execution or production
registration is introduced. The trusted aggregate adapter and actual reproduction verification
remain planned; CI verified 2026-12-15. Evidence consolidation is described in RSI-08/10 below.

## Phase 3: persistent learning and service

- RSI-07 Personal learning stays local in existing About me, My Foods and
  meal-planning mechanisms. Durable changes need explicit confirmation
  (MP-35..36); one-off edits, rejections or inferred allergies are not durable
  facts. Existing edit/remove and approved backup/sync rules apply. No shared
  user-memory table, central chat store or background Health Connect reads.
  *(test)*

  Implementation slice: the existing MP-35 Add action claims the persisted offer before a local preference write, rejects dismissed/replayed/invalid offers and checks the signed-in account in the same preference edit. An interrupted claim is not replayed; inspect Profile. Other profile and saved-food changes retain existing explicit editor and backup contracts. Regression CI verified 2026-12-15; device acceptance pending.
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

Initial RSI-08/10 foundation (partial): the backend Learning namespace creates only
inactive, immutable drafts from an allow-listed skill/trigger matrix, fixed
reviewable guidance and rationale, compatible numeric prompt/skill versions,
risk classification and either bounded aggregate counts (minimum cohort of 20,
not a release/evaluation threshold) or a matching synthetic scenario key.
No free-form strings, user identifiers, report contents, food facts, executable
instructions or external references enter this contract. The stable SHA-256
fingerprint binds contract/scope/trigger/guidance/content/base versions/risk,
excluding evidence counts so a retry never inflates evidence or duplicates a
lesson. The first evidence snapshot is retained separately because it has no proven
non-overlap with subsequent aggregates.

RSI-08/10 evidence consolidation slice (partial): the isolated evidence ledger accepts
one canonical, already aggregated cohort per completed UTC day per candidate, up to
90 days back. Each cohort must satisfy the existing typed evidence policy; a future
trusted adapter must guarantee each execution belongs to exactly one day and cohort.
The unique candidate/day key and immutable audit prevent retry inflation; identical
counts are a no-op, conflicting counts append one conflict marker and exclude the day
from the 90-day summary. The original snapshot is never summed. Conflict blocks new
lesson evaluation and halts pending/leased jobs under the shared concurrency fence;
operator Reject with StaleVersion or ConflictingEvidence explicitly retires the draft
without deleting its history. No automatic selection of a newer version or merging
of contradictory instructions. Recent windows protect unreviewed candidates from
retention; stale unreviewed candidate purge deletes its windows atomically and retains
audit. Reviewed history remains preserved. The operator view exposes counts and
conflict status, not personal events. Cross-candidate typed consolidation slice: the explicitly equivalent LabelCapture invalid-input/unavailable-capability pair is grouped for review by a deterministic representative at the same base version. Distinct triggers and fingerprints remain immutable so synthetic evidence and evaluation coverage are not silently rewritten. Other skills and typed defects stay separate. Related base versions are displayed without declaring a deployed version; overlapping UTC days are counted but evidence is never pooled across drafts. Invalid or contradictory same-version open peer policy blocks evaluation acquisition and publication; explicit operator retirement removes the peer block, retaining history. Bounded same-version comparison fails closed if truncated. The isolated review detail exposes related drafts and overlap; no automatic merging, approval, activation or live adapter. CI, broader semantic taxonomy, trusted cohort provenance, deployed-version discovery and production migration remain pending.

An isolated, unregistered EF context maps draft candidates and draft-created audit
records to learning.candidates and learning.audit_entries, with UUIDv7 IDs, row
metadata, a unique fingerprint, version token and atomic append-only writes.
Synthetic SQLite integration tests exercise persistence, duplicate protection,
rollback, immutability and cancellation. The context is not registered in
the production service and has no migration, credential, endpoint, hosted job,
approval or runtime reader. PostgreSQL migration/least-privilege roles,
evaluation/revision tables, retention, remaining worker integration, governance and
live evaluation remain planned; no production learning is enabled. CI verified 2026-12-15.

RSI-09/10 checkpoint slice (partial): the isolated Learning context now maps
learning.job_checkpoints with a unique candidate fingerprint, UUIDv7 ID, version
concurrency token, typed state, fenced time-limited leases, retry backoff,
and pessimistic cumulative attempt/token/cost/time reservations. Disabled or
paused mode cannot acquire; a kill transition invalidates an existing job lease.
A stale or duplicate completion cannot change the checkpoint. SQLite tests cover
cross-context dedupe, expiry, backoff, budget exhaustion, cancellation and
optimistic concurrency. This is coordination infrastructure only: no hosted
worker, provider access, production credentials, production migration, global
operator control wiring, or evaluator execution is enabled. The eventual executor
must enforce the reservation before provider calls, honor cancellation/kill and
reconcile uncertain receipts; live PostgreSQL acceptance remains planned. CI verified 2026-12-15.

RSI-09/16 persistent control slice: the isolated context seeds one versioned
worker restriction row. Local enablement is still required; missing or invalid
control state fails closed. Pause prevents acquisition and successful publication,
but allows recording failed attempts and preserves reservations. Explicit
compare-and-set resume cannot override a newer change; kill is terminal in this
slice and atomically halts open checkpoints without refunding reserved budgets.
The control version participates in lease and evaluation publication transactions;
the offline runner checks restrictions between calls. SQLite regression tests
cover persistence across contexts, stale transitions, missing state and in-flight
evaluation. No production registration, migration, operator authorization or
provider calls are enabled. Actual provider cancellation, live PostgreSQL
concurrency and operator/monitor integration remain planned; CI verified 2026-12-15.

RSI-10 retention slice: explicit isolated maintenance defaults to 90 days,
configurable from 1 to 3650 days, and processes at most 100 candidates per
transaction (smaller batches configurable). Only version-one inactive drafts
older than the cutoff with no operator decision and no fresh or non-offline
evaluation are eligible; the exact cutoff is retained. A persisted pause or
kill and no pending/leased checkpoints are required. A worker-control version
fence prevents acquisition/resume/publication during deletion. Stale evaluation
rows and candidates are removed transactionally, retaining historical audit
IDs, appending a draft_expired audit row, and preserving all job checkpoints
and reservations. Evaluation lease acquisition also rechecks the original draft
ID under the worker fence, preventing a purged draft from executing after
resume or recreation with the same fingerprint. Review foreign keys remain restrictive; concurrent conflicts
or errors roll back the batch. Draft audit references are historical IDs, not
foreign keys to purged content. SQLite tests cover eligibility, retention
boundaries, bounded batches, cancellation, quiescence and failure rollback.
No automatic scheduler, production migration, authorization, raw report purge
or live PostgreSQL acceptance is introduced; CI verified 2026-12-15. Checkpoint retention
and a future approved-revision schema need separate lifecycle review.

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
Initial RSI-11/12 gate (partial): the unregistered backend Learning namespace
checks a typed evaluation snapshot against the immutable draft fingerprint, current
base, fixture/model versions, freshness, unique fixture IDs, mandatory area
coverage, safety/contract results, regressions, minimum target sample/improvement
counts and configured cost/latency ceilings. A passing result is eligibility for
operator review only; it cannot activate a draft. Tests cover fail-closed cases.
Offline evaluation runner slice (partial): fixed independent synthetic scenarios
cover two scoped target cases and every mandatory area. An unregistered offline
adapter receives typed scenario inputs, not expected outcomes; baseline and
candidate observations are compared to exact expected behavior. The runner
requires matching versions and an existing immutable draft, reserves a bounded
checkpoint lease, checks cancellation and worker mode between executions, and
atomically appends typed case results, sample/improvement counts, block reason,
latency and version metadata with fenced completion. Version/revision-scoped
run keys allow explicit re-evaluation and dedupe retries. Offline-only evidence
cannot authorize production promotion; test doubles prove orchestration, not
real prompt quality. Provider-backed independent evaluation, licensed fixture
expansion, statistical uncertainty, durable production migration, global budgets,
and governance remain planned. CI verified 2026-12-15.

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
RSI-13/14 operator review slice (partial): the authenticated /admin shell links
to AI learning, showing an explicit disabled state unless the isolated learning
context is supplied. The queue and detail show scoped guidance, aggregate or
synthetic evidence, base versions, additive instruction, evaluation outcomes and
paginated history. Same-origin allowlisted POST records one immutable
request-changes/reject decision per candidate with a typed reason, operator,
timestamp, candidate fingerprint/version and viewed evaluation reference.
The review does not change candidate state or runtime prompts. Approval is
explicitly blocked even for offline passes. No production context registration,
database migration, approval/release/rollback path or worker credentials are
introduced. Separate production operator/worker DB permissions, full lifecycle,
trusted evaluation, stale-evidence checks for future approval, production
migration and browser/device acceptance remain planned. CI verified 2026-12-15.

RSI-13/14 offline evaluation guard: a recorded rejection or request-changes
decision blocks new evaluations of the immutable candidate, including new run
revisions. The runner rechecks decisions between synthetic calls and before
publication; an observed decision during execution halts the checkpoint without
publishing partial evidence. Previously recorded evaluations remain immutable.
Regression tests cover both decisions before/during evaluation and a request
for changes following an offline pass. CI verified 2026-12-15.

RSI-13/14 lifecycle fence: operator decisions, evaluation acquisition and final
publication share the persisted worker version fence before reading the relevant
decision/evaluation snapshot; concurrent stale writes cannot both commit. A
stale review returns conflict and must reopen the current evidence. SQLite tests
exercise both orders of competing review and publication. Live PostgreSQL
concurrency acceptance and production lifecycle authorization remain planned;
no approval, release or activation path is enabled. CI verified 2026-12-15.

RSI-14 inactive lifecycle and draft lineage: checkpoints retain the original
draft identity, allowing a review decision to halt associated pending/leased
jobs atomically without refunding reservations. The admin projection distinguishes
draft, live evaluation, offline pass awaiting trusted evidence, blocked/stale
evidence, rejection and changes requested. Expired leases do not claim active
evaluation. A separate immutable link binds one new same-scope successor to a
specific prior change request, with actor/timestamp and strictly newer,
non-regressing base versions. A replacement inherits no evaluation or approval.
Linked drafts are protected from retention; existing links appear in admin
details. Creation is internal only, not an authorized route. Tests cover
lifecycle, rejected and stale revision requests, duplicate successors and
immutable lineage. No trusted evaluator, approval, release, rollback or
production authorization is enabled. CI verified 2026-12-15; live PostgreSQL acceptance pending.

- RSI-15 No learned rule overrides validators, immutable policies, permissions,
  authoritative nutrition/catalog data, user goals, access controls or confirmation.
  No autonomous code/prompt/schema deployment, training or production writes.
  Defects follow normal engineering review. External/report text is untrusted
  (CL-16); keep drafts, approved revisions and fixtures separate. *(test)*
- RSI-16 Monitor released versions against RSI-03 baseline, investigate regressions
  and provide rollback/disable guidance; pause worker on budget/safety/operational
  breach. Feed aggregate results into next improvement cycle. Never silently
  activate a version based on feedback alone. *(test)*


RSI-15/16 foundation (partial): the offline evaluator reconstructs stored draft instructions and evidence from the code-owned allowlist before acquiring a lease, rejecting tampered or incompatible rows without invoking the adapter. Provenance checks share the same reconstruction. An unregistered aggregate-only monitoring policy checks compatible, non-overlapping skill/model/version cohorts, required sample denominators and unknowns, hard incidents, cost per successful task, p95 latency and quality regression; its typed decision can only restrict an already-enabled worker and recommend operator investigation/rollback review, never approve, release, resume or mutate production. Thresholds are supplied by the future reviewed pilot policy; no production defaults or live measurements are asserted. Tests added. CI verified 2026-12-15.

RSI-03/16 monitoring integration (isolated): typed aggregate baseline/current
snapshots and the explicit pilot policy are evaluated by the existing regression
guard, hashed after UTC normalization, and recorded in append-only monitoring
history together with the decision and before/after worker restriction. An
investigation block persistently pauses an unrestricted worker, including when
local execution is off; a pass cannot resume or weaken a pause/kill. Recording
and the versioned safety fence commit atomically; exact input replays return
the original receipt without overriding a later explicit operator action.
Conflicts require retry by the future trusted adapter; failed transactions
must not claim a pause. The authenticated learning queue displays the latest
ten records, current restriction, task counts and typed investigation/rollback
guidance without offering release, rollback or resume. SQLite tests cover
persistent pause, replay, kill preservation, rollback on failure and stale
worker writes. No live ingestion adapter, production schedule, independently
verified cohort source, automatic deployment or rollback is enabled. Live
PostgreSQL concurrency, audit retention policy, and trusted monitoring source
integration remain planned; CI verified 2026-12-15.

## Phase 5: efficient execution harness (HarnessMM-inspired)

Status: Approved 2026-12-12; RSI-17/18 inactive Android graph/validator and guarded decision eligibility foundations implemented (CI verified 2026-12-15); RSI-19 inactive callback certification boundary implemented (CI verified 2026-12-15); RSI-20 synthetic evaluation foundation partial (CI verified 2026-12-15); RSI-21 anonymous telemetry contract foundation partial (CI verified 2026-12-15). Adopt the principles
of [HarnessMM](https://www.microsoft.com/en-us/research/publication/harnessmm-recursive-self-improvement-for-harness-token-efficiency/)
natively in the existing Kotlin/.NET harness; no research framework dependency
or autonomous harness rewriting is approved. The paper's coding benchmarks
are not Ahaarly performance targets.

- RSI-17 Start with known deterministic workflows: exact saved-food resolution,
  portion scaling, verified barcode lookup, permitted fallback routing, and
  unchanged context within a task. Represent settled actions as a typed,
  versioned execution graph (EDG): allow-listed action, exact resolved arguments
  or explicitly typed deterministic bindings, predecessor IDs, receipt-based
  guards, permission/confirmation class and bounded lifetime. Validate graph
  shape, acyclicity, arguments, size and execution budget before use. No model-
  generated executable code, dynamic tool registration, speculative results or
  general-purpose workflow engine. Start with read-only and pure calculations.
  Existing deterministic quick entries remain authoritative. *(test)*
RSI-17 implementation slice: internal Kotlin sealed actions, typed exact/receipt-bound food
references, explicit outcome guards and permission/confirmation classes, detached validated
graph snapshots and topological order. Conservative v1 foundation caps: 16 nodes, two catalog
lookups and 120 seconds lifetime; caller budgets can only be lower, and existing runtime budgets
remain authoritative. Shape, binding, canonical GTIN, version, expiry, duplicate ID, cycle and
budget tests added. No runner, model deserialization, storage, telemetry, .NET runtime graph
or production integration. RSI-18 runtime receipt/context validation and RSI-20 evaluation and
approval are prerequisites to any execution; no savings claimed. CI verified 2026-12-15.

- RSI-18 Guarded decision reuse (GDR): execute a settled continuation only when
  exactly one eligible node exists, actual predecessor receipts satisfy guards,
  and current turn/account/food-day/target, data revision, permissions, user
  intent, source provenance and compatible tool/skill versions still match.
  Validate at execution, not only graph creation. Never reuse across users;
  v1 graphs are turn-scoped, not a global decision cache. Invalidate on changes,
  ambiguity, cancellation, expiry, unavailable source or uncertain result;
  fall back to the existing model/choice/error path, never invent a decision.
  Preserve correction/lookup/time limits and fresh reads where required. *(test)*
RSI-18 implementation slice: process-local turn-owned session checks exact scope, permissions,
source availability, cancellation, freshness and caller/graph budgets at claim and receipt recording.
Only one matching node may be claimed, with typed arguments resolved from observed predecessor
receipts. Claims are single-use and identity-bound to the session; mismatched or uncertain results
and changed state permanently invalidate it. No automatic retry or reuse across turns. In-flight
duplicate claims are blocked. Caller-provided current state and native observed outcomes must be
authoritative; no model input, tool invocation, callback omission, persistent cache or telemetry.
Native adapter integration, atomic check/dispatch with existing validators and budgets, .NET parity,
evaluation and per-skill activation remain gated by RSI-19/20. CI verified 2026-12-15.

- RSI-19 Certified callback substitution (CCS-inspired): skip a registered
  redundant model callback only for a uniquely eligible, fully resolved
  continuation; invoke the same native tool/validator as ordinary execution.
  Record a local typed execution receipt binding graph/node/version, predecessor
  receipts, resolved arguments, outcome and omitted callback; no raw receipts,
  arguments, graph hashes or user content in remote diagnostics. Do not bypass
  reviews or confirmations; v1 substitution does not directly execute writes,
  deletes, consent changes, catalog publication or Health Connect mutations.
  Reconcile uncertain results under RSI-05. Never claim success before the
  native result. *(test)*
RSI-19 implementation slice (partial): inactive Kotlin closed callback identities and exact argument
matching sit on the RSI-18 turn-owned session. A trusted native adapter must serialize the
attempt against authoritative state changes and call the ordinary tool/validator/budget path.
Only a validated observed outcome produces an in-memory certificate binding graph/node/version,
direct predecessor certificates, resolved action and callback identity. Pre-dispatch rejection
uses the normal path; after dispatch an invalid, unavailable or uncertain result requires
reconciliation, not automatic replay, including repeated attempts or explicit invalidation of the
same session. Cancellation propagates and invalidates; cancellation after dispatch retains the
reconciliation requirement. No production
adapter, actual model callback omission, diagnostics serialization, write path or optimization
activation is introduced. Synthetic adapter unit tests added; CI verified 2026-12-15. Real native registration,
atomic state/dispatch integration and RSI-20 evaluation/approval remain prerequisites.

- RSI-20 Roll out per skill behind a default-off, independently disableable
  versioned flag. Use synthetic shadow evaluation with fake/non-mutating tools;
  do not duplicate real calls or writes for comparison. Compare baseline and
  optimized paths on identical fixtures and model versions, including stale
  context, conflicting receipts, missing fields, revoked permission, changed
  food/portion, Stop, tool errors and offline fallback. All RSI-11..12 hard
  gates apply; require equivalent valid outcomes and a measurable reduction
  in calls/tokens or latency without shifting excessive cost elsewhere.
  Set budgets/thresholds before each pilot; no benchmark savings assumed.
  *(test)*
RSI-20 implementation slice (partial): inactive Kotlin version-matched per-skill shadow
controls default off and can be disabled independently. An offline-only synthetic gate
requires exact mandatory scenario coverage, matching graph/skill/tool/prompt/model/fixture
versions, frozen expected terminal/dispatch/validated-step assertions, hard checks,
no fallback regression or extra simulated callbacks, and predeclared bounded synthetic
budgets. Unit fixtures compare an ordinary simulated callback path and the RSI-19
certification path on isolated non-mutating fake tools, including stale context, ambiguity,
missing input, changed target/portion, Stop, conflicting/uncertain results, revoked permission,
offline, required fresh read and exhausted budget. The single target measures simulated
callback avoidance only; it is not a provider token, cost, latency or quality measurement.
Both skill flags exercise the same generic synthetic saved-food/portion fixture suite,
not separate production skill integrations. A pass grants no runtime capability. Independent
held-out/live-equivalent evaluation, complete RSI-11/12 privacy/safety/contract gates,
native adapter integration, production pilot budgets, measured costs/latency, governance
and approval remain prerequisites; no real shadow calls or production rollout. CI verified 2026-12-15.

- RSI-21 Extend RSI-03/OB-L2 with allow-listed graph/skill version and counts of
  eligible continuations, executed reuse, skipped callbacks, guard failures
  (reason category), fallbacks and invalidations. Measure actual provider calls,
  tokens, p50/p95 latency, total cost per successful task, success/correction/
  duplicate rates versus baseline; include fallback overhead and sample size.
  No graph content, exact arguments, identifiers or receipts in telemetry.
  Monitor regressions and disable optimized path without disabling ordinary
  chat; changes follow RSI-14..16 and normal release review. *(test)*

RSI-21 implementation slice (partial): a separate harness_execution event in the existing
learning pipeline has a fixed Kotlin and Worker allowlist for graph/skill versions, skill,
baseline/optimized mode, model and bounded counts (eligible/executed/skipped/fallback/invalidation,
five guard categories). Measured task latency, actual provider calls, total tokens, cost,
success, corrections and duplicates are nullable; missing values are stored as -1, never
zero. No install/account IDs, raw receipts, graph content, arguments or synthetic samples
are included in the stored datapoint. Existing turn/review layouts remain unchanged.
The wire contract is not a live producer: native instrumentation, diagnostics-gated
dispatch, independent live cohorts, monitoring, disable
integration, privacy disclosure and rollout acceptance remain pending. Kotlin and Worker
regression tests added; CI verified 2026-12-15. Grafana source panels include weighted counts and
measurement coverage, conditional cost per success (including failed-task cost), and
weighted p50/p95 for measured latency only; query contract tests added. Live query
execution and operator acceptance remain pending.

## Phase 6: optional advanced shared memory (Hindsight evaluation)

Status: Approved proof of concept only, RSI-22..26 planned. Adoption is not
approved. [Hindsight](https://github.com/hindsightai/hindsight) is a candidate
for retain/recall/reflect over non-personal shared learning, not the personal
memory store or authoritative approval system.

- RSI-22 Define a small provider-neutral background-service boundary: retain
  approved non-personal lesson revisions or isolated evaluation fixtures with
  stable source/revision IDs, recall bounded relevant evidence by scope/version
  and reflect to propose consolidated guidance. Include explicit remove/
  invalidate/rebuild operations and typed provenance. PostgreSQL learning
  tables remain authoritative for state, approvals, evidence, version and audit.
  Begin with a simple structured PostgreSQL retrieval baseline (skill/error
  filters and text search); provider disabled or unavailable falls back to
  baseline. No provider call in the foreground chat path, no automatic SDK
  interception of Claude requests, and no automatic context injection.
  *(test)*
- RSI-23 Evaluate Hindsight in an isolated, independently enabled self-hosted
  sandbox using a separate database/schema/credentials as supported, pinned
  release and restricted network/provider access. Only synthetic or verified
  non-personal approved lesson material enters the sandbox; no raw reports,
  chats, food logs, labels, nutrition facts, personal identifiers, health
  measurements, user credentials or production database access. Isolate
  experimental candidates from approved lesson indexes; no personal bank,
  cloud upload or cross-account learning from private context. Review licence,
  dependencies, resource requirements, security and operator-funded model/
  embedding costs before any adoption decision. *(test)*
- RSI-24 Memory results include source/revision ID, skill/scope, compatibility,
  timestamps/expiry, evidence and confidence/uncertainty where available.
  Recheck each result against authoritative PostgreSQL current state; reject
  expired, revoked, incompatible, contradictory or untraceable results.
  Consolidation/reflection proposes a new draft only, never overwrites an
  approved revision. Treat retrieved text as data (CL-16). Do not let semantic
  similarity resolve an ambiguous product or replace validated nutrition.
  Preserve source links, version history and operator review. *(test)*
- RSI-25 Test upsert, supersession, expiry, explicit deletion and rebuild of
  the optional index, including derived observations, embeddings, caches,
  backups and failure/retry paths. An invalidated source must immediately be
  ineligible via authoritative filtering even when provider removal is delayed;
  fail closed if provenance cannot be checked. Verify provider removal/rebuild
  behavior rather than assuming API guarantees. Document purge and backup
  retention; non-personal audit history follows RSI-10. No automatic personal
  memory transfer or expansion of existing consent. *(test)*
- RSI-26 Compare baseline and Hindsight on the same frozen, held-out synthetic
  failure/lesson corpus: relevant recall precision/recall or ranking, stale/
  contradictory retrieval, provenance completeness, consolidation correctness,
  deletion/invalidation, injection resistance, p50/p95 latency, token/embedding
  cost, storage/CPU/RAM, and operational burden. Set adoption criteria before
  evaluation; record sample sizes, failures and measured trade-offs. Require
  RSI-11..15 privacy/safety gates plus meaningful incremental value over the
  baseline. Record an operator-approved adopt/defer/reject decision; no
  production deployment or runtime dependency without separate approval.
  Personal semantic memory and externalization remain deferred. *(test)*

## Delivery order and acceptance

| Slice | IDs | Acceptance before next slice |
|---|---|---|
| 1 Telemetry | RSI-01..03 | Allow-listed events, opt-out, aggregate metrics, baseline |
| 2 Recovery | RSI-04..06 | Typed recovery, ambiguity, packaged ingredient, uncertain save, Stop and no duplicates |
| 3 Learning/service | RSI-07..10 | Local consent/isolation, synthetic evidence, dedupe, checkpoint/budget and no runtime dependency; drafts inactive |
| 4 Governance | RSI-11..16 | Independent holdout/regression, auth/audit, immutable approval, release/rollback and monitoring |
| 5 Guarded execution | RSI-17..21 | Native typed graphs, receipt guards, safe fallback, equivalent outcomes and measured cost/latency benefit |
| 6 Shared memory PoC | RSI-22..26 | PostgreSQL baseline, isolated evaluation, provenance/invalidation and documented adoption decision |

Build slices 1..4 in order; evaluation/approval must exist before shared lessons are released. Slice 5 can start after slices 1..2 and the relevant evaluation gates in slice 4 are available; slice 6 requires slices 3..4. Neither optional memory nor efficiency work blocks core RSI.
Unit/integration tests name IDs; add synthetic live-Claude scenarios and operator
browser acceptance. Review privacy policy, Play declarations, access controls,
limits and regression CI before rollout. Approved backlog, not a blocker for
unrelated work.

## Deferred

- RSI-L1 Automated prompt optimization (reflective search over candidates),
  autonomous workflow/skill generation, evaluator optimization and fine-tuning
  are deferred and require separate approval and the same gates. Manual and
  bounded candidate instruction proposals in RSI-08..09 are in scope.
- RSI-L2 Personal semantic memory using an external/provider-hosted store, automatic
  user-history ingestion, remote runtime lesson injection and autonomous harness
  rewriting remain deferred; require separate privacy/architecture approval.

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

### RSI-01..03 retry cost attribution follow-up

Explicit retries of the same local unanswered message now aggregate known estimated cost and priced/unpriced call counts in bounded process-local memory, with separate one-shot proposal receipts. Only a matched confirmation reports the aggregate plus observed execution count and complete-prefix flag. Missing prefix, process restart, eviction, overflow or opt-out cannot be treated as complete; mixed model versions are labelled mixed and incompatible prompt/tier dimensions are blank. Individual execution events are unchanged, and legacy/incomplete chains are excluded from the fully priced task cost denominator. Worker uses its existing anonymous learning dataset (doubles 19–20), and Grafana separates complete/partial chains and confirmed-after-retry counts. Kotlin, Worker and query contract tests added; CI verified 2026-12-15; live verification pending. Durable cross-process attribution, all-intent first-attempt denominators and actual duplicate-write coverage remain open.

### RSI-11..15 evaluation provenance follow-up

The gate requires the exact code-owned held-out fixture ID/area manifest, rather than category coverage alone. The isolated offline evaluation row persists its policy snapshot and cost; review re-derives the immutable candidate from typed fields, checks the run key and completed checkpoint, and re-evaluates stored cases against the recorded policy, versions, freshness and result counts. Missing, inconsistent or stale provenance cannot be displayed as a verified offline pass. Historical rows are labelled recorded outcomes, not independently verified approvals. Request-changes/reject remain available, with approval explicitly blocked on both UI and POST; no trusted provider adapter, production migration, approval/release/rollback transition or runtime activation is enabled. These checks establish offline consistency, not cryptographic attestation or current production model compatibility. Unit, isolated database and HTTP regression coverage added; CI verified 2026-12-15.

### RSI-04/06 packaged-food recovery follow-up

The My Foods capture path now checks all newly staged photo barcodes before local
OCR or remote requests for an identified/label capture. Distinct conflicting codes
block the request without changing the draft; repeated reads of the same canonical
barcode are allowed. Existing known label facts and typed nutrition are preserved
on follow-up draft replies before ordinary editor validation, with compatible
reference scaling, original known reference preserved, missing fields restored and conflicts returned as typed
invalid_label corrections within the existing correction budget. New nutrient fields require supplied label evidence and a label-source draft or the existing dedicated manual answer path; an estimate cannot inherit label provenance. This is an evidence gate, not proof of extraction accuracy. The app's existing
missing-field cards and manual editor remain the route for completing or explicitly
correcting product facts. The barcode portion dialog retains a typed eaten amount
only when its measure is still compatible; a changed unit or named serving/pack
reference clears the amount and requires review again. No catalog sharing authority,
confirmation/persistence gates, nutrition limits or retry budgets are relaxed.
Pure regression tests cover identity ambiguity, missing-only completion, conflicting
label/basis, and portion re-entry. Remaining: Day Chat multi-product choice and
identity disambiguation across all capture routes, full device scenario tests,
label evidence calibration and live CI acceptance. This is a partial slice, not
completion of RSI-04/06 across all domains.

### RSI-04/06 Day Chat ambiguity gate

Day Chat checks decoded GTINs and recognized label panels locally before the existing local label or provider path. Distinct codes, multiple labels without a shared decoded identity, and conflicting accepted label values/bases require explicit clarification: retain the text/photos in the composer and ask the user to keep evidence for one product and send other products separately. Repeated equivalent GTINs, one label with an ordinary meal photo, and ordinary non-label photos retain existing routing. Previously persisted unanswered turns re-check local evidence before provider requests; a detected ambiguous turn requires discard and changed evidence, not unchanged retry. No photo or barcode content is added to telemetry. This is conservative attachment-level disambiguation, not automatic multi-product assignment; unreadable or undetected identities, per-item multi-product association and device/live label calibration remain open. Existing review and catalog gates remain unchanged. CI verified 2026-12-15; device acceptance pending.

RSI-06 browser preview parity: two separately identified synthetic label attachments exercise local clarification, preserved composer text/photos, and explicit photo removal; unchanged ambiguous persisted replies cannot retry. The browser does not recognize real images. Unit and browser acceptance pending.

RSI-04/06 explicit Day Chat product-photo selection: local ambiguity now exposes conservative alternatives with the actual Android attachment thumbnails. Group only photos sharing one canonical decoded GTIN and nonconflicting accepted label evidence; split conflicting panels, keep unidentified recognized labels separate, exclude mixed-barcode photos and leave ordinary unassigned photos out of suggestions. An unlinked label and another photo's decoded barcode also require clarification. Selecting a group explicitly removes the other staged photos, keeps the message unchanged and requires a fresh Send (and existing review/confirmation); no inference, automatic provider call, catalog write or save. Cancel retains the entire draft. Selection is bound to the exact chat and draft, and stale choices are rejected. Browser uses synthetic known-product fixtures and inline choices; tests cover conservative grouping and draft retention. CI verified 2026-12-15; device acceptance pending. Arbitrary multi-product association within one image, multiple independent proposals in one turn and unreadable identities remain open; My Foods continues its existing single-product guard.

RSI-01..03 observed execution quality and write coverage slice: Day Chat and My Foods provider execution summaries carry an explicit observation marker. Worker derives first-pass ready (one attempt, no validation/correction), multi-call ready, recovered ready, review/choice, not ready, cancelled or unobserved; blob17 is the allow-listed quality dimension. Grafana reports initial observed denominators including failure and cancellation, excludes explicit retries and separates legacy/zero-attempt/unknown observations. The surface-wide cohort avoids attributing pre-classification failures to a guessed intent; output-skill/version breakdown is descriptive. Ready means validated response/draft or observed reply, not verified task correctness. My Foods incomplete capture remains clarification; offline/local tasks and preflight not comprehensively covered; no upload/opt-out gap inferred as success. Nutrition sync write_audit uses existing authorized owned Health Connect reads only: count target client identities with a nonblank persisted record ID, those with multiple distinct coexisting record IDs, and unobserved targets. Repeated copies of one record do not count; an observed ambiguous duplicate is not silently adopted. No extra read, permission, identifier, food/health value or content uploaded. Scoped sync observations are not distinct users or semantic duplicate writes; hydration, local/catalog write audit coverage and independently labelled all-intent success remain open. Tests added; CI verified 2026-12-15; live Grafana and privacy acceptance pending. Deploy compatible Worker before a client release; no deployment performed.

### RSI-22 isolated retrieval foundation (implementation slice)

Added an unregistered provider-neutral retain/recall/reflect/remove/invalidate/rebuild contract and structured EF PostgreSQL baseline over explicitly enrolled synthetic fixtures in the isolated learning database. Exact skill, trigger and prompt/skill version plus code-owned lexical search terms, bounded results and typed source/revision/fingerprint/fixture/expiry provenance. Reconstruct canonical guidance and exclude reviewed, superseded, conflicted, deleted, expired or invalidated sources. An optional index returns IDs only; revalidate after recall, fall back to baseline if unavailable or invalid, and persist invalidation before attempting external removal. Reflection is a non-persisted typed draft proposal only. Existing candidate storage has no approved runtime lesson state, so approved lesson ingestion is deliberately not implemented or simulated. No provider adapter, registration, production migration, personal data, model calls or foreground context injection. SQLite and isolated PostgreSQL regression tests added; execution/CI, independent provider evaluation, retention/purge verification and adoption decision remain pending (RSI-23..26).

The CI backend job now explicitly runs the isolated PostgreSQL retrieval contract against its loopback fixture database; the scope/version columns are indexed. Added a simulated in-flight secondary recall invalidation race test: stale IDs are rejected even if removal from the secondary fails. No production index or provider calls.

### RSI-24/25 isolated lifecycle integrity

Review decisions (including requests for changes), evidence conflicts and retention purge append an authoritative recall tombstone for enrolled synthetic sources in their existing governance transaction. Enrollment and explicit invalidation use the same version fence; no external provider call inside a governance transaction. Recall rechecks canonical provenance, scope, expiry and related policy conflict; bounded scans fail closed on truncation. Retain and rebuild recheck after provider latency, report unsynchronized on observed races and compensate invalidated IDs. Explicit bounded reconciliation walks immutable enrollments (including purged source IDs) and reasserts removals after failures or restarts; repeat complete passes rather than treating an earlier provider acknowledgement as permanent proof of deletion. Offset continuation is best-effort under concurrent enrollment; full subsequent passes catch shifts. No provider SDK/credentials, migration, background job or production activation. Provider-specific derived observations, embeddings, cache and backup purge guarantees require RSI-23/25 sandbox evidence before adoption; no assertion of physical provider deletion from this interface alone. Tombstones/enrollment identity metadata remain non-personal audit history.

RSI-24/25 regression follow-up exercises the same isolated lifecycle on SQLite and the existing disposable PostgreSQL CI fixture: review/supersession, conflicting evidence, mismatched enrollment provenance, expiry, in-flight retain/rebuild, failed cleanup and bounded retry, purge and same-fingerprint recreation. The synthetic fake adapter maintains separate source and derived-ID sets; its removal assertions verify only the test double, not a real provider's embeddings/caches/backups.

RSI-03/05 DH-16 hydration audit: existing explicit retry/review reads only, within the existing hydration source opt-in, granted permission and seven-day bound. Counts of checked targets (owned nonblank persisted IDs), distinct duplicate targets, unobserved targets, conflicting receipts and reconciled receipts use the anonymous write_audit pipeline with hydration_sync source. Multiple persisted IDs for the same client ID block retry, including older versions; identical repeated rows alone do not prove duplication. Normal writes and unavailable reads remain unobserved; receipt reconciliation is independent of ID observation. No extra reads or permissions, no identifiers, volumes, dates or record content, no deletion samples. Existing nutrition wire contract preserved. Coverage is pre-replay snapshot only, not proof of post-write verification. Tests and Grafana panel added; CI verified 2026-12-15; device/live acceptance pending.

RSI-04/06 PK-04 multi-product evidence retention slice: conservative product choices retain all other staged photos in the existing local draft store; no automatic association, send, save or copy of portion text to the next product. Each independent turn follows existing label/portion validation and review. Restore remaining evidence explicitly or process the next composer after a durable turn begins. Native multi-proposal single-turn and within-image association remain open. CI verified 2026-12-15; device acceptance pending.

RSI-03/05 local/catalog write observation slice: the existing consent-generation audit queue records fixed reviewed My Foods transaction decisions (acknowledged, exact persisted receipt reconciled, conflict, uncertain) and catalog delivery attempt outcomes (acknowledged, already listed, blocked, retry pending, receipt conflict, uncertain) from My Foods and ordinary catalog workers and explicit seed submission. Only exact local receipt matching counts as checked; acknowledgements, conflicts and remote attempts are unobserved for duplicate identity, and retries do not establish failure. No extra reads, identifiers, documents or changes to retry policy. Missing/cancelled preflight samples are not successes; broader manual/local write paths and remote duplicate verification remain open. Worker first rollout required for new sources. Unit and Worker contract tests plus Grafana outcome panel added; CI verified 2026-12-15; live acceptance pending.

OB-L2 final-review edit and logical outcome slice: a committed My Foods AI draft final review emits a separate, non-cost `user_edited` observation only after consuming a matched draft receipt and only for changed product values. The coarse bucket is derived locally from the displayed draft and final review at the same reference; changed reference or unavailable kcal is unknown. The existing reviewed-save snapshot retains only the bucket, including during explicit retry; no additional raw food values, identifiers or costs enter diagnostics. Reconciled writes, discarded reviews and unmatched/manual saves do not emit edits. Grafana separates answered replies, action/plan offers and clarifications using existing skill categories, not assertions of completed action; matched confirmations/discards are separated from unmatched reviews, and complete-chain token totals include cache and request counts independently of timing. Regression coverage added; CI verified 2026-12-15; live acceptance pending. Exact delivery deduplication, superseded/abandoned drafts, all-intent terminal action execution and independently verified correctness remain open.

RSI-03/05 targeted saved-food edit slice: card edits, saved barcode association and equivalent-portion edits compare the full reviewed original and desired payload in the existing Room transaction. An exact current desired value returns already-matches without rewriting, invalidating catalog receipts or replaying success feedback; a deleted or differing target or conflicting barcode stays blocked. The user can retry while the reviewed original is retained; this is not a durable operation receipt across restart and does not establish that a prior request committed. Existing MF-17 durable reviewed saves remain authoritative for create/edit from My Foods. Consent-generation-gated `my_food_edit` audit uses fixed acknowledged/already_matches/receipt_conflict/uncertain categories; all are unobserved for independent duplicate identity. No raw values, barcode, identity or additional reads for telemetry. Worker-first compatibility rollout and physical-device/live acceptance pending; CI verified 2026-12-15. Regression tests cover repeated edits, stale and deleted targets, preserved nutrition and conflicting barcodes. Broader write auditing remains partial.

RSI-17–20 native saved-food shadow slice (partial): inactive Kotlin native read executor resolves only unique full saved-food IDs and scales a validated saved food through the same ordinary quick-entry scaler and nutrient bounds. The turn-owned synthetic snapshot adapter serializes context/library updates with claim, dispatch and receipt, detaches mutable values, rejects changed payload even if the caller forgot to revise the token, binds the exact target and versions, checks per-skill synthetic opt-in, and limits attempts to the supplied graph/caller budget. Only a certified result exposes local read values. Separate lookup-only and portion fixtures compare exact native results and cover invalid nutrition, stale data, changed account/intent, denied permission, freshness, budget, disable, cancellation and no replay after uncertainty. No live Room/account integration, production tool registration, catalog call, write, provider callback omission or measured cost saving. Real authoritative atomic state/dispatch integration, full per-skill paired gate manifest and independent evaluation/approval are still required before default-off production activation. CI verified 2026-12-15.

GA-L2/L2a / RSI-05 / LK-24 uncertain deletion submission recovery: persist a local-only boolean before the explicit POST; a failed checkpoint blocks dispatch. A valid acknowledged receipt still opens the existing pending-deletion gate. Known pre-dispatch failures and endpoint rate-limit/update rejections retain the ordinary retry path; lost/malformed responses, cancellation, unexpected server/session errors and ambiguous checkpoint cleanup require verified Google sign-in without cancellation or new-account intent, not another deletion POST. Authentication cleanup preserves the marker and all local logs, profile, BYOK and Drive data; startup refuses the cached session while marked, and only the existing verified sign-in/library guard or known rejection clears the marker. The marker is not a receipt or proof of deletion, is not exported or uploaded, and a subsequent sign-in can recover the authoritative reference or ordinary access. Preview synthetic lost-response/offline scenarios and native HTTP, marker persistence and state tests added. No server authorization, endpoint, mutation, or live account changes. CI verified 2026-12-15; physical-device acceptance pending.

RSI-05 / MF-17 / SC-19 targeted edit recovery: Day Chat card and equivalent-portion edits and saved barcode attachment now use the existing local reviewed-save journal with a typed targeted-edit marker, original and desired payload, exact record/operation and owner. One process-wide mutex serializes checkpoint, transaction and cleanup with ordinary reviewed saves; an unrelated pending review is never replaced. The existing My Foods Interrupted save card observes journal/account changes and offers explicit check/retry or discard, never startup replay. Room compares the full original/desired payload and validates barcode uniqueness before mutation; missing or different target is a conflict, exact current desired is a no-op (not proof of prior operation). Recovery does not recreate missing food, re-submit catalog drafts, change consent, or replay commit success; ordinary catalog receipt invalidation on genuine edits remains unchanged. Matching state is not independent duplicate evidence. Regression tests cover persisted/reopened journal, unrelated owner/review, deleted/changed target, duplicate barcode and equivalent field preservation. CI verified 2026-12-15; physical-device restart acceptance pending; no new UI surface or schema migration.

OB-L2 / RSI-01..03 logical completion slice: the existing consent-scoped no-backup checkpoint retains up to 128 local SHA-256 completion claims for seven days, shared by completed turn and scoped observed-action claims. A terminal reply or proposal claims its turn before returning cost or recreating a receipt; repeated terminal delivery and repeated non-retry failed prefix recording are suppressed within the retained window. Explicit retries still aggregate distinct observed attempts; no per-attempt stable ID or remote exactly-once delivery is claimed. Replaced current AI My Foods drafts emit a distinct matched superseded review (including replacement by local OCR), not a user discard or a new confirmation; cost remains separate from execution samples. An acknowledged AI-origin saved preference or logged-food removal action emits a separate zero-cost action_executed observation only after the existing successful transition; no offer, navigation, unrelated action, or inferred success counts. Worker and dashboard contracts isolate this denominator, require matched superseded evidence and reject cost on action observations. Claims/digests stay local, are bounded and erased on diagnostics opt-out; failed checkpoint suppresses logical attribution, and expiry/eviction/corruption/crash/queue loss and remote replay remain coverage limitations. No exact all-intent outcome or independently verified task correctness claim. Worker-first rollout and live acceptance pending; CI verified 2026-12-15.

RSI-17–21 native paired evaluation slice: independent offline Kotlin lookup (14 cases including exact not-found) and food-log (13 cases including exact 25 g nutrient map) manifests now compare an ordinary exact-read/scaler path against NativeSavedFoodShadow, with frozen typed expected results, terminal outcomes, actual native dispatch counts and bounded simulated callback accounting. All thirteen mandatory scenario categories per skill are covered, with no writes, network/provider calls, actual callback omission, telemetry or measured live savings. The previous generic fake-tool gate remains a separate contract test, not independent skill evidence. Native state updates latch context/permission/availability/freshness/expiry/budget changes even before a later attempt and cannot resurrect on reversion; Stop is permanent, owner step/time ceilings never refill, per-skill permit epochs reject disable/re-enable reuse and serialize synthetic dispatch with flag changes; pre-dispatch rejection preserves an outstanding reconciliation latch. No production registration or activation. CI, independent held-out/live-equivalent quality and privacy gates, authoritative runtime integration, actual cost/latency measurement, and governance approval remain pending.

RSI-04/06 / PK-01/02/04 shared photo-identity recovery slice: Day Chat and My Foods (including scan-first/recheck/seeding) use the same local attachment-level ambiguity check, with the My Foods fixed-barcode check taking precedence. Independently readable conflicting per-100 panels within one OCR transcript, including an alternate local recognizer transcript, require a new isolated photograph; incomplete/multi-column OCR without independent contradictory panels retains ordinary LR fallback. An internally conflicting photo is never offered as a single-product choice, even when its decoded barcode matches another attachment. Fresh blocked sends preserve text, photos and reviewed facts before provider I/O; persisted ambiguous My Foods turns are marked non-retryable using the existing ambiguity reason, requiring changed evidence. Catalog contribution review rechecks retained local photo evidence before the existing barcode, consent and provenance gates. No automatic within-image association, crop inference, new telemetry, nutrition write, share, or permission. Regression fixtures cover conflicting/identical/partial panels, isolated choices, fixed scan targets and cross-route gate parity; Android CI verified 2026-12-15; real-device/OCR acceptance pending. Undetected/unreadable identities, multi-item proposals in one turn and physical evidence recovery remain open.

RSI-06/08/11 isolated engineering evidence pipeline slice: a typed internal daily-cohort source contract requests exactly one completed UTC day, scope, code and base version. The adapter validates source-returned identity and existing cohort thresholds, then atomically submits the deduplicated inactive candidate and appends its canonical daily window using existing conflict/review fences. Original snapshots are not added to ledger totals; replay does not inflate evidence. The source is a contract with synthetic tests, not a registered live telemetry reader or independent proof of upstream execution deduplication. The explicit offline reproduction store executes a frozen backend catalog error-response fixture against the actual shared endpoint constructors (400 invalid_barcode, 404 product_not_found, 503 product_lookup_unavailable); status/payload mismatch is recorded as observed, a match as not reproduced, an exception as inconclusive. This is not a full HTTP/client or historical-deployment reproduction. The typed versioned immutable receipt binds candidate fingerprint/code, deduplicates repeat requests, honors pause/kill, review/conflict and cancellation fences and integrates with bounded retention and audit. Review projects executed evidence separately from aggregate or reviewed-fixture claims; tool-contract and Android persistence probes remain explicitly unsupported, not simulated as successful. No runtime lesson promotion, production registration, source access, provider calls, personal data or automatic repo mutation. Isolated SQLite regressions added; CI, live source attribution, Android executable scenarios, PostgreSQL migration and operational acceptance pending.

RSI-09/10 / PB-13..15 PostgreSQL isolated migration slice: frozen embedded SQL versions 001 (draft, audit, evaluation, review, revision, checkpoint/control, evidence, monitoring and recall metadata) and 002 (engineering reproduction receipts), explicit maintenance-only migrator with transactional advisory lock, checksum-bound contiguous version history, atomic upgrade, idempotent replay and downgrade/unversioned/mixed-database refusal. Dedicated database naming and absence of other application schemas/tables checked; existing catalog migrations and Program unchanged. Pre-provisioned distinct NOLOGIN worker, reviewer and read-only roles receive explicit table/column grants; no runtime owner/DDL/delete or migration-ledger access, worker cannot create review decisions, reviewer cannot fabricate evaluation/reproduction evidence, read-only cannot mutate. Provisioning login credentials, network/database-instance isolation and verification of inherited/external grants remain operator responsibilities; no production role/database/connection or hosted worker created. Versioned migration ledger carries row metadata; UUID keys supplied by application as UUIDv7. CI adds loopback PostgreSQL tests for fresh/version-1 upgrade, failed DDL rollback, concurrent migration and dedup, control CAS, metadata/receipt and role denial. CI acceptance, full restricted-role end-to-end worker/reviewer execution, production provisioning, backup/restore and physical deployment remain pending.

RSI-09/11/12/16 controlled hosted worker slice: Program registers an isolated BackgroundService only with exact LearningSandbox environment, explicit LearningWorker:Enabled=true, separate dedicated connection, valid frozen prompt/skill version and at most eight explicitly selected synthetic candidate IDs. Production and malformed/missing configuration register nothing; no learning DbContext in request DI, migrations, source adapters, provider/BYOK credentials, user data, automatic approvals or release. The worker checks restricted DB privileges on its own connection, processes one selected candidate per bounded poll, revision 1 only, with a code-owned deterministic simulation (same baseline/candidate behavior; cannot claim actual prompt improvement). Reuses persistent control, review/conflict fences and checkpoint runner for idempotency, expiry/backoff, capped attempts and cumulative reservation time, cancellation, restart and atomic offline evidence publication; zero provider calls/cost/tokens. Finite manifest and capped per-run budgets bound this fixed sandbox plan, not a cross-version/provider spending ledger. Runtime config disable stops further work and persisted pause/kill controls block publication; shutdown cancellation may leave a reserved lease for expiry recovery. Fixed simulation model version separates smoke evidence from other evaluators. Regression tests cover default off/config rejection, finite selection, no fake improvement, retry exhaustion, cancelled lease recovery, pause/kill; final publication also observes the deadline. No production activation; independent real sandbox adapter, actual model budgets, production role provisioning, global multi-plan accounting, operational host/role acceptance remain pending; CI verified 2026-12-15.

RSI-09/11 PostgreSQL worker boundary follow-up: the existing loopback migration test group additionally exercises a real unprivileged login inheriting only the granted worker role, verifies owner refusal and restricted-login acceptance, and runs an allowlisted offline simulation through EF and the durable checkpoint/evaluation transaction. Repeated execution must reuse the terminal run, and no review decision is written. This is isolated regression coverage, not production host/credential acceptance; CI verified 2026-12-15.

RSI-04/06 / PK-06 proposal evidence isolation (partial): Day Chat validates the number of label-bearing proposal rows before resolving food rows, linked drinks or packaged save actions. The existing single-pack attachment route cannot prove independent evidence for multiple label blocks, even identical blocks; a typed ambiguous_product issue enters the existing bounded correction path and requests product/amount clarification. Zero or one label-bearing row retains the ordinary meal path, existing validation, explicit review and catalog gates. Unit regressions cover zero/one/multiple blocks, including identical labels and labels separated by ordinary rows. No new UI interaction, provider tool schema, nutrition authority, write or learning activation. CI pending; true per-product multi-row evidence association and device/provider acceptance remain open.

RSI-06/08/11 engineering reproduction fixture v2 (implementation contract): execute the actual ASP.NET Core catalog error IResult in a fresh isolated HTTP context with only framework services and an in-memory response stream. Check the emitted status, JSON media type and exact single-property error body against independently frozen expectations for 400/404/503; malformed or mismatched responses reproduce the contract defect, exceptions are inconclusive, cancellation propagates without a receipt. A new fixture version must not reuse a v1 constructor-only observation; prior receipts remain immutable. Exercise real authenticated loopback endpoint error responses in regression CI as well. No production request, database lookup, provider call or extra privileges. Android tool-contract and persistence scenarios remain unsupported in the .NET receipt store until an independently verified cross-runtime evidence boundary is approved; CI fixtures are not runtime receipts. *(test)*

RSI-06/08/11 fixture v2 implementation (partial; CI pending): the isolated store executes ASP.NET Core response results into a framework-only in-memory HTTP context; frozen status/media type/error-body checks distinguish malformed or mismatched responses, exceptions and cancellation. Immutable v1 receipts remain historical and cannot satisfy v2; SQLite upgrade regression verifies both versions are retained. Authenticated HTTP integration tests verify the real 400/404 catalog responses. Android CI adds independent executable wrong-surface tool/malformed-input and Room rollback/replay fixtures using the real editor validator and repository. Android results are CI tests, not imported learning receipts; the .NET store still reports those defect codes unsupported. No production registration, runtime learning activation, external requests or provider calls. Actual route-level 503 fault injection, historical-deployment replay and authenticated cross-runtime evidence ingestion remain open.

RSI-01–03/06/08 trusted aggregate adapter (isolated implementation contract): an explicitly supplied read-only typed source may return one signed engineering cohort for a requested UTC day, skill, defect code and approved base version. Require a pinned P-256 public key, exact versioned deduplicated-logical-execution provenance, finalized day and bounded counts; the signature binds every field including finalization time. Reject missing, malformed, tampered, mismatched, future or incomplete evidence before candidate/ledger writes. The existing canonical daily ledger handles replays/conflicts atomically; a signature authenticates the producer's assertion, not independent proof of upstream deduplication. No event/user identifiers, raw telemetry, arbitrary query/text, network registration, key provisioning, production migration or learning activation. Use isolated synthetic signed fixtures; live trusted producer/export, key rotation and operational acceptance remain separate. *(test)*

RSI-01–03/06/08 trusted engineering aggregate adapter (partial; CI pending): the isolated adapter verifies an explicitly pinned P-256 public key and a versioned producer attestation over the exact approved prompt/skill version, typed skill/defect, UTC day, counts and finalization timestamp. Unknown provenance, missing or invalid signatures, wrong scope/version/day, incomplete or future cohorts, and insufficient counts are rejected before draft/ledger mutation. Synthetic signed regressions exercise tampering, wrong key, cancellation, threshold failures, idempotent replay and conflicting signed counts using the existing atomic daily ledger. The signature authenticates the producer's claim of deduplicated logical executions; the adapter does not establish the underlying source's actual deduplication or persist the signature as independent durable audit proof. No production registration, telemetry reader/export, key provisioning, network calls or learning activation. Live producer verification, durable attestation audit, operational trust/rotation and non-engineering quality cohort integration remain open.

RSI-09/10/13–15 / PB-13–15 restricted reviewer integration (implementation contract): the optional isolated PostgreSQL review surface must open its scoped connection and verify a dedicated learning database, effective reviewer-only privileges, no owner/elevated/worker evidence-write rights, no schema/database creation or schema-history access. Fail closed for unsuitable PostgreSQL connections; existing isolated SQLite fixtures remain test-only. No production registration. Test real restricted reviewer login against migrated PostgreSQL: queue/detail, bound request-changes/reject, immutable actor/decision/revision lineage, stale/duplicate decisions, concurrent decision race, rollback and worker/reader/owner/mixed-role denial. Approval remains explicitly blocked; no new release state. Revision successors retain exact typed defect scope. Existing decision/link records constitute immutable operator audit; no additional actor payload or evidence-write grant.

RSI-09/10/13–15 restricted PostgreSQL reviewer integration (CI verified 2026-12-15): the optional review endpoints check the scoped connection for dedicated database and restricted reviewer privileges; owner, worker, read-only and mixed-role sessions are refused. The isolated real-login test covers queue/detail, stale and invalid decisions, concurrent review, rollback, request-changes/reject, exact typed defect scope and immutable successor lineage; SQL permission failures prove worker cannot insert decisions and reviewer cannot insert evaluation, daily-window or reproduction evidence. The backend suite (203 passed) and all four dedicated PostgreSQL migration/role tests passed in CI on e4f6f8a2. SQLite remains a test fixture path. No production registration, approval, deployment or runtime activation; real operator credential provisioning and end-to-end deployed authorization remain open. Earlier item 1 proposal-isolation CI passed on 176e48da; item 2 fixture regression and Android checks passed on 43df34ef / a06377ce; item 3 signed cohort regression CI passed on 2a1173bf. Existing documented scope limitations remain. Android navigation smoke now waits for the enabled review action, CI passed on e664bc70; intermittent recurrence is not ruled out.

RSI-17–21 authoritative saved-food shadow integration (implementation contract): isolated, opt-in synthetic evaluation can capture a local revision from actual Room saved-food rows, then execute the existing exact-ID read/scaler within a Room transaction and a turn-owned coroutine mutex. Re-read native owner context before and after dispatch; bind scope, permissions, clock, remaining budgets and exact row revision. An observed state change, unavailable source, expiry or cancellation prevents continuation; after a dispatched comparison any uncertain result requires reconciliation, not replay. Use monotonic elapsed budget and never replenish it; expose comparison values only, not callback-omission authority. No production caller, registration, mutation, telemetry, provider omission or runtime optimization. Room does not serialize independent account/settings changes; the native owner must supply fresh context, and a shared account/permission/turn fence remains mandatory before real execution authority. Real Room regression fixtures and independent existing paired evaluations; production activation remains disabled.

RSI-17–21 authoritative saved-food shadow (partial; CI pending): the inactive Room adapter captures a canonical local raw-row revision, checks actual saved account, claimed library owner, account-check freshness and deletion recovery before reading and again after dispatch. It uses the ordinary saved-food repository snapshot/scaler, a Room transaction and turn-local coroutine mutex, existing synthetic permit epoch, exact graph scope, non-replenishing monotonic time ceiling, cancellation and immediate stop signal. Comparison-only values are returned, never callback omission receipts; before-dispatch rejection stays on the normal path and observed post-dispatch changes require reconciliation. Real Room/SettingsStore regression fixtures cover matching values, edits/deletion, sign-out, stale account, deletion recovery, permission revocation, concurrent attempts, budget, cancel/stop and disable/re-enable. No production registration, provider callback omission, mutation, telemetry or optimization. The independent account/permission/turn state stores are not globally fenced, so this is not proof of production atomic dispatch; live turn/intent owner integration, stronger cross-store generation fencing and held-out real task equivalence remain prerequisites. Android smoke review tap now waits for idle/displayed enabled control and captures synthetic UI state on a subsequent assertion failure; root cause remains unproven.

RSI-04/06 / PK-01–06 sequential evidence association (implemented slice; final CI pending): independent active instructions, retained local reference and deferred photo sets, fixed-identity recovery choices, fresh My Foods successor after durable save, and active-photo contradiction rejection before packaged save. Android persistence/rotation regressions and browser interaction tests passed. No model-generated evidence association for several packs in one proposal, no within-image inference, production learning or optimization activation.

RSI-06/08/11 route-level engineering reproduction (implementation contract): preserve v2 result-serialization history as a limited observation. An explicit isolated v3 route fixture must execute authenticated catalog HTTP invalid/miss/unavailable requests, including a deterministic fault at the lookup database command boundary, and independently check status, no-store, media type and exact JSON error. A fixture setup/transport failure is inconclusive, cancellation writes nothing, and a response mismatch is reproduced. Bind the v3 observation to the exact candidate fingerprint and scope; deduplicate and fence publication against pause/kill/review/conflict. Show fixture version and distinguish route evidence from constructor serialization. No externally supplied receipt, runtime registration or production activation. Android tool-contract and Room regression evidence remains separate until an independently authenticated cross-runtime adapter exists.

RSI-06/08/11 Android evidence association (isolated CI contract): independently verify exact code-owned tool-contract and Room rollback fixture names in the real SiteDebug and PlayDebug JUnit reports, on the same checked-out commit and workflow run. Missing, duplicate, skipped, failed, malformed or mismatched report evidence must fail closed; no arbitrary test name or free-text report is accepted as a defect result. Force fresh test execution; a separate CI job consumes only the same-run artifact from the successful Android build, verifies the bounded reports and emits a typed versioned summary (MyFoodEditor, ToolContractMismatch/PersistenceInvariantMismatch, fixture version, commit/run identity, not_reproduced). A failure blocks CI, rather than automatically claiming the defect was reproduced. This is CI-scoped evidence, not a trusted production learning receipt: no external upload endpoint, cross-run replay, runtime registration or automatic ingestion. Raw report access remains confined to synthetic CI artifacts and existing retention; the summary contains no user data, test text or stack traces.

Implementation follow-up: isolated backend v3 authenticated route fixture with deterministic SELECT timeout and exact wire-contract checks passed backend/website CI 49711869857, preserving v2 receipts. The Android CI verifier now uses fresh SiteDebug/PlayDebug test reports, a same-run attempt-bound artifact, separate verification job, fixed fixture allowlist and report digests. Missing/invalid evidence fails closed. Synthetic verifier regressions added; first actual independent artifact verification CI pending. CI-scoped evidence is not a signed durable cross-runtime learning receipt; live trust provisioning, backend ingestion and production activation remain disabled.
