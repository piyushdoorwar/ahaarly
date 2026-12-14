# Nutrition Insights release decision — 2026-12-14

**NO-GO for consumer enablement.** LI-21/22, LI-28 and stabilisation item 5. This is an acceptance decision, not a new nutrition rule, release tag, production deployment or approval of Terms.

## Gate register

| Gate | Evidence | Decision |
|---|---|---|
| Full CI on same candidate revision | Run 49300907397 passed backend/site and emulator; Android unit/build succeeded but generated Room v10 schema was missing. Run 49302206068 passed backend/site, but new Android smoke assertion did not compile. Corrections committed, retest required. | Blocked |
| Shared rules and integrity | Backend 168 passed/4 isolated-test skips, golden vectors and browser tests passed on earlier runs; repeat on final revision. | Supporting evidence |
| Search performance | Isolated 40k-row PostgreSQL benchmark passed, worst P95 57.11 ms, revision/retirement checks passed. Read-only live diagnostic not executed. | Live acceptance pending |
| Native phone, TalkBack, light/dark | [Device checklist](nutrition-insights-device-acceptance.md) remains pending; automated checks are not a substitute. | Blocked |
| Repository Terms | Section 8 contains experimental, non-FSSAI, missing-data, inaccuracy, no-reliance and opt-out wording. Version and review marker dated 2026-12-13, earlier than current commit date. | Operator review required |
| Live Terms | Public URL https://ahaarly.piyushdoorwar.com/terms/ could not be retrieved by the verification tool; publication unconfirmed. | Blocked |
| Legal acceptance | No operator approval of latest text or M11 lawyer-review evidence established in this task. | Blocked |
| Explicit enablement | Release build default false, debug true; no authorization to enable. New CI/preflight/release-prepare policy guard fails closed on changes to the current declaration layout. | Disabled as intended |

The policy guard is intentionally not a general Kotlin parser or an APK inspection; a separate reviewed change must update it when enablement is actually authorized. It does not certify device acceptance, Terms, or backend exposure. The API/MCP additive calculated fields and authenticated search/preview are not controlled by the native display flag. Do not describe it as a server-side kill switch.

## Before enabling

1. Obtain successful full CI for the candidate revision (manual CI dispatch runs all areas). Review Room migration comparison, both APK variants, Android lint, all shared vectors, emulator, PostgreSQL, admin/browser and container/restore checks. Retain evidence and review any skipped tests.
2. Complete the physical-device acceptance checklist using the reviewed debug candidate, with real phone and TalkBack evidence. Recheck if relevant code changes.
3. Run the read-only production diagnostic off peak with operator approval and a read-only role. Record aggregate cardinality, execution plans and latency. Measure authenticated staging/approved production synthetic search end-to-end; avoid writing production fixtures or using customer data. Decide performance acceptance and whether SQL-command batching is justified.
4. Operator reads Terms against all changes since last tag; record approval and M11 lawyer-review evidence separately. Update review marker only after actual human review, publish reviewed text via normal website pipeline, independently verify public URL/version/section 8 and in-app link. Do not update the marker automatically or claim legal approval from code.
5. Record approved evidence in the spec and make a dedicated reviewed enablement commit. Update LI-22 guard with equivalent evidence enforcement, rerun full CI and signed-build checks; confirm release APK/AAB feature availability intentionally and existing preference behavior. Run the existing release preflight, including pricing, secrets-by-name, Drive acceptance and live Claude check. Do not skip unrelated release requirements.
6. Confirm pre-release backup/restore readiness and known-good deployed revision, image digest, manifests and signed artifacts. Use existing tag/version workflow and GitHub production environment; no ad hoc production edits. Release backend first only if compatible with current installed app (additive fields); verify deployment, health/readiness, authenticated catalog/old-client compatibility, no-store, admin access, review isolation and Terms. Publish app only after explicit operator go decision. Observe error rates, query latency and user reports; keep an operator stop decision.

## Rollback / stop conditions

Stop promotion on any missing gate, incorrect label or provenance, draft leak, accessibility blocker, schema migration failure, broken old-client behavior, sustained latency/error regression or inaccurate Terms. Before app publication simply keep the release flag off and stop the release. Do not delete approved products, rewrite historical foods, clear user storage, or force-downgrade Android.

If a later enabled version has shipped, immediately stop further distribution/rollout and communicate the issue. The compile-time native flag cannot remotely remove badges in installed versions. Ask users to turn off Show label insights where appropriate while producing a higher-version signed hotfix with the same application ID/signing identity and feature flag false; verify migration compatibility and all gates applicable to the hotfix. Do not assume an older APK can install over a newer version. The server does not yet have a dedicated runtime Nutrition Insights kill switch; if remote emergency disablement is required, design and test a separate compatible capability before enablement.

If a backend regression is involved, use the existing operator-controlled deployment procedure and last known-good compatible image or forward fix. Check current database schema and migration compatibility first; only restore a backup if required and explicitly approved, after validating restoration in an isolated database and assessing data loss. Never blindly restore or roll back the database. Recheck health/readiness, catalog reads, auth, old clients, backup status and audit isolation. Retain versioned evidence and incident notes. Resume only after the failed gate is reaccepted.

## Current action

Keep production disabled. No release tag, release workflow, live mutation, production database query or legal review marker change was performed. The next task is to close the remaining acceptance gates, not add functionality.
