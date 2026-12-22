---
name: release
description: Cut the next Ahaarly release. Reviews every change since the last tag, fixes what it finds (spec-first), works the release checklists, runs the RL-21 preflight with the CL-05f live Claude check, then tags the next version, pushes it and watches the run until Verify passes (RL-22). Use only when the operator types /release.
disable-model-invocation: true
argument-hint: "[patch|minor|major] [KEY_ENV_VAR]"
---

# Release

Follows [spec 11](../../../spec/11-release-and-repo.md) RL-21 to RL-25 and
[spec 12](../../../spec/12-site-and-updates.md) TM-01 to TM-05. If this skill and the spec
disagree, the spec wins: stop and tell the operator.

Arguments (both optional): a bump level (`patch`, `minor`, `major`) that overrides the one
worked out in step 1, and the name of the environment variable that holds the Anthropic key
for the live check (default `ANTHROPIC_API_KEY`). Never ask for, print, echo or log the key
value; only check that the variable is non-empty (`[[ -n "${!VAR:-}" ]]`).

The key lives in the git-ignored `.env.local` at the repo root (standing operator approval,
2026-12-17). If the variable is empty in the shell, load it from there and run the live check
without asking: `set -a; . ./.env.local; set +a` in the same command that runs the preflight.
Ask only if `.env.local` is missing or the variable is still empty after loading it.

Keep a task list with one step per section below. Stop and ask the operator at every point
marked **Ask**; never guess past one.

## 0. Ground state

```bash
git fetch --tags origin
git status --porcelain
git rev-parse HEAD origin/main
git tag --list 'v*.*.*' --sort=-v:refname | head -1
```

- Other sessions may be working in this checkout (RL-25). If the tree has changes you did not
  make, leave them alone: do not stash, reset or commit them. **Ask** the operator whether to
  wait for that session or continue; the preflight needs a clean tree.
- If `main` is behind `origin/main`, fast-forward (`git merge --ff-only origin/main`). If it
  is ahead with unpushed commits, list them and **Ask** before pushing.
- `LAST` = the newest `vX.Y.Z` tag.

## 1. What changed since `LAST`, and the next version

```bash
git log --oneline LAST..origin/main
git diff --stat LAST..origin/main
```

Bump level, unless the operator passed one:
- `major`: only if the operator asks.
- `minor`: any `feat:` commit, or any `spec:` commit that adds or changes behaviour.
- `patch`: otherwise (fixes, refactors, docs, tests, CI).

`NEXT` = `LAST` with that part bumped and the lower parts zeroed, always `vMAJOR.MINOR.PATCH`
(RL-05a: any other tag fails the workflow). Tell the operator `LAST`,
`NEXT`, the reason and the commit count in two lines, then go on.

## 2. Code checks over `LAST..HEAD`

Read the full diff (`git diff LAST..origin/main`), grouped by area (app, core, backend,
site, workflows, scripts, spec). For a large range, split the areas across Explore or
general-purpose subagents and have each report findings with file and line; you verify
each finding yourself before acting on it.

Look for:
- **Correctness bugs**: null handling, wrong conditions, races, error paths, migrations
  that break the previous app version (RL-24: API changes additive, new fields optional).
- **Spec drift**: code behaviour that no spec describes, or a spec requirement the change
  claims but does not implement. Tests for *(test)* criteria name their requirement ID.
- **CLAUDE.md hard rules**: no logged/printed request or response bodies, images or keys
  (CL-15); no hard-coded colours, type or shapes outside `ui/theme`; no emojis; nutrient
  lists only via `NutrientCatalog`; nothing reaches Health Connect without the review table
  (CF-11); tool schemas hand-written JSON; stored Claude turns append-only; no real personal
  data, keystores or secrets in the repo; dependencies pinned in `gradle/libs.versions.toml`.
- **ARCH-01**: any changed service, store, dependency, data flow, trust boundary or deploy
  path has its draw.io, SVG and README diagram text updated.
- **RL-07a**: a workflow that reads a new secret ships with the step that creates it, and
  `python3 scripts/release_secrets.py` reports it set.
- **Terms impact** (TM-01..TM-05): list every new feature, AI output, data flow,
  third-party service or user-content path in the range. Step 4 needs this list.

## 3. Fix what step 2 found

For each confirmed issue, smallest fix first:
- A fix that changes behaviour starts as a spec edit, committed alone (`spec: ...`), then
  the code in its own commit. If code and spec disagree and the right answer is not obvious,
  **Ask**, then fix the spec first and log why in `spec/decisions.md`.
- Unclear or product-level issues go to `spec/open-questions.md` and the operator, not into
  a guess. **Ask** whether an open issue blocks this release.
- Run the affected tests while fixing (`./gradlew testSiteDebugUnitTest`, the matching
  `scripts/test_*.py`). Export `JAVA_HOME=~/.local/share/jdk/jdk-21.0.13.1+2` if `java` is
  not on PATH.
- Commits: small, one change each, directly on `main`, the operator's name only (no
  co-author or "generated with" lines). Stage files by name, never `git add -A` or a
  directory, and run `git status` right before each commit (RL-25). The pre-commit hook runs
  `public_guard.py --staged`; never bypass it with `--no-verify`.
- Push the fixes to `origin/main` once they pass, so the preflight tests what CI tests.
  Never force-push.

If nothing needed fixing, say so in one line.

## 4. Checklists

Work these in order. Operator items go one at a time: say what is needed, wait for the
operator's answer, then the next.

1. **Terms review (TM-05), a human reading.** Show the operator the Terms-impact list from
   step 2 and the matching clauses of `site/terms/` (and the privacy page and in-app privacy
   text, RL-16, where data handling changed). Draft wording changes if needed (no clause
   Indian law voids; keep arbitration, the cap and severability). **Ask** the operator to
   read and approve. Only after their explicit yes, set the
   `<meta name="ahaarly-terms-reviewed" content="YYYY-MM-DD">` date to today in IST. Change
   the visible `Version:` date only if the Terms wording itself changed. Commit and push. Never set the date on your own.
2. **Operator checklist** (`spec/operator-checklist.md`): read its state line and tables.
   Report any item marked as a before-release check (for example that
   `AHAARLY_ADMIN_ALLOWED_EMAILS` holds the operator email) and any release-path row this
   release claims to ship but whose state is not done. **Ask** about each, one at a time.
   Update rows the operator confirms in a `spec:` commit.
3. **Acceptance gates**: `python3 scripts/check_drive_acceptance.py` and
   `python3 scripts/check_label_insights_release.py`. A warning that DS-24a allows is reported,
   not fixed; a failure blocks.
4. **Spec status lines**: for every spec touched in the range, its `Status:` line matches
   what is shipped (planned or default-off capabilities are not described as deployed).

## 5. Preflight and live check (RL-21)

Confirm the key variable is set (without printing it; load it from `.env.local` if not, see
the top of this skill), the tree is clean and `HEAD == origin/main`, then run in the
background (it takes several minutes). Export `JAVA_HOME` too if `java` is not on PATH:

```bash
set -a; . ./.env.local; set +a   # only if the variable is not already set
scripts/release_preflight.sh KEY_ENV_VAR
```

It runs, in order: clean tree, release secrets (names only), Terms date, unit tests for both
flavours, lint, `public_guard.py --history`, schema and generator tests, acceptance checks,
then the CL-05f live Claude check on this exact commit. It must end with
`Preflight passed for <sha>`.

On failure: fix it under step 3's rules, push, and run the whole preflight again from the
start. A live check that skipped or ran no tests is a failure. Never tag without a passing
preflight on the exact commit being tagged.

**Exception: the live check alone (operator approval, 2026-12-21).** If steps 1 to 4 of the
preflight passed and only the final CL-05f live Claude check failed because of an
Anthropic or network error (a connection failure, timeout, 429, 5xx or overloaded response,
not an assertion about Claude's output), rerun just that check instead of the whole
preflight:

```bash
set -a; . ./.env.local; set +a
scripts/live_claude_check.sh KEY_ENV_VAR
```

This is safe only while nothing changed. Before rerunning, confirm the tree is clean and
`HEAD` is the same sha the earlier steps passed for and equals `origin/main`. Read the
failure message in `app/build/test-results/testSiteDebugUnitTest/*LiveClaudeContractTest.xml`
first and tell the operator what it was. The rerun must end with
`CL-05f guard: live tests ran and passed.`; a run that skipped or ran no tests is still a
failure. A failed assertion about the output, a schema or tool-definition problem, or any
code, spec or Terms change means the whole preflight runs again from the start.

## 6. Tag and push

Before tagging, check `git rev-parse HEAD` equals the sha the preflight passed for and
equals `origin/main`, and that `NEXT` is not already a tag (locally or on `origin`).

```bash
git tag -a NEXT -m "NEXT"
git push origin NEXT
```

Push only that tag (never `--tags`). A pushed tag is never moved or deleted (RL-23).

## 7. Watch the run (RL-22)

```bash
gh run list --workflow release.yml --limit 3
gh run watch <run-id> --exit-status
```

Run the watch in the background and wait for its notification; do not poll in a loop.
The release is finished only when the `verify` job is green. If the run never starts (a
billing hold, a missing secret), report it at once.

On failure (RL-23):
- A missing secret or an outage: tell the operator; after it is fixed, re-run the failed
  jobs (`gh run rerun <run-id> --failed`).
- A check that reads the tagged commit (tests, schema, Terms date): fix on `main` under step
  3's rules, then release the next **patch** version from step 5. Leave the failed tag as it
  is.

## 8. Report

Finish with: the version released, the run link and its result, the issues fixed (commit
hashes), anything deferred to `spec/open-questions.md`, and operator checklist items still
open.
