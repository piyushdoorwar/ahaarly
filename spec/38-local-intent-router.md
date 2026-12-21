# 38 Local intent router: answer plain chat entries without AI

Status: Draft 2026-12-17 (research and design only; nothing built). Stage A (lexical) is
proposed first; Stage B (on-device embeddings) is optional and gated on measurement.

[14 Chat interaction](14-chat-interaction.md) QE-01..QE-07 already log exact phrases
("250 ml water", "add 250 ml water", "2 roti") with fixed rules and no AI call. Everything
else goes to Claude, a cold call of about 17,000 to 21,000 tokens (about 0.25 credits,
[06](06-claude.md) CL-20). Many short messages are loose paraphrases of food or drink the
user already logs: "add some paani", "had my usual poha", "milk again", "one more glass".
This spec adds a local router in front of Claude for those, and keeps Claude for the rest.

## Principles

- Local first, Claude last, review always. A local decision only ever produces the same
  review card as a Claude proposal (CF-11); nothing reaches Health Connect without it.
  A wrong local guess costs one tap to fix; a wrong silent write is not possible.
- Never reduce behaviour: any message the router is not sure about goes to Claude exactly
  as today. The router can only remove calls, never block one.
- Everything stays on the phone. No message text, vector or match leaves the device for
  this feature (CL-15, RSI-02).
- Build the cheap, explainable layer first; add a model only if measured misses show the
  need.

## Tiers

| Tier | What | Cost | Needs |
|---|---|---|---|
| 0 | Fixed rules (QE-01..QE-03, QE-02a) | none | built |
| 1 | Lexical match against the user's own foods and history (Stage A) | none | no model |
| 2 | Semantic match with an on-device embedding model (Stage B) | none | model download |
| 3 | Ask the user with choice chips, locally | none | none |
| 4 | Claude | credits | hosted AI |

## Requirements

- IR-01 **Order and fall-through.** Each chat send tries tier 0, then 1, then 2, then 3
  and finally 4, stopping at the first tier that gives a safe answer. Photos, questions,
  corrections ("actually 3", FU), planning, day summaries, new unsaved foods, and any
  message with a part no tier understands go to Claude, as QE-03 (all or nothing per
  message). *(test)*
- IR-02 **Candidates are the user's own data, never a global food list.** Sources: My
  Foods names, labels and aliases (MF), and a bounded personal history built locally from
  confirmed entries of the last 90 days: normalised name, the user's usual quantity and
  unit (most frequent, ties to latest), usual meal and the hydration drinks. Water and the
  QE vocabulary stay in `QuickEntryVocabulary`. The history index is derived, rebuilt from
  Room, excluded from backup (BK), and wiped with the account (GA-L1..L5). *(test)*
- IR-03 **Stage A, lexical.** Normalise (case, punctuation, Devanagari and common
  Hinglish transliteration variants listed in a pure-Kotlin catalog beside
  `QuickEntryVocabulary`, so adding a word is a catalog and test change only), strip
  command and filler words (QE-02a), then compare token sets and edit distance to candidate
  names, aliases and past phrases. Output a ranked list with a score and a margin over the
  runner-up. No model, no network, runs in under 20 ms. Ships first. *(test)*
- IR-04 **Stage B, embeddings (optional, default off).** An on-device sentence-embedding
  model turns the message and each candidate phrase into a vector; cosine similarity
  ranks them like Stage A. It runs only when Stage A is inconclusive. Candidate vectors
  are computed once per candidate, cached in a local table and recomputed when a name or
  alias changes or the model version changes. The model is not in the APK or AAB: it is
  downloaded after install (IR-09), and its absence disables Stage B only. Built only if
  the IR-11 measurement shows lexical misses worth the cost. *(test)*
- IR-05 **Decision bands.** Per tier, two thresholds and a margin are set from the held-out
  fixtures (IR-10), never guessed in code:
  - **Hit:** score at least `hit` and margin over the second candidate at least `margin`:
    show the review card for that food, marked **Matched on device**, with an
    **Ask Claude instead** action that sends the original message unchanged.
  - **Ask:** score between `ask` and `hit`, or a small margin: show up to three choice
    chips of the candidate foods plus **Something else** (goes to Claude). Choosing one
    shows the review card.
  - **Miss:** below `ask`: Claude.
  Starting values are conservative (a wrong hit is worse than an extra AI call). *(test)*
- IR-06 **Quantity.** Use an amount stated in the message (QE grammar). If none, use the
  user's usual amount for that food (IR-02) and show it on the card as editable with a note
  "usual amount". If neither exists, ask with chips of common amounts, or send to Claude.
  Never invent an amount. Drinks keep DH-10 volume validation; nutrients come only from
  the saved food through `NutrientCatalog` and the existing scaler (MF-14), unchanged.
  *(test)*
- IR-07 **Scope.** Adding food or a drink that matches a saved food or a past entry,
  repeat ("again", "same as yesterday" for an entry the user can see), and choosing among
  their own foods. Not in scope: estimating a food that is not saved, nutrition
  questions, dates other than today or an explicit QE time, multiple unknown parts.
- IR-08 **Cost to the user.** Local routing is free of credits (operator decision
  2026-12-17); whether to charge for it later is open (IR-Q4). No Usage row, no AI call.
- IR-09 **Model delivery (Stage B only).** Candidates and verified facts (2026-12-17 web
  research, sizes to be confirmed from the model files before any decision):
  - Universal Sentence Encoder through MediaPipe Text Embedder: the guide's default
    example; float32; size and language coverage not confirmed, likely English-centred.
  - EmbeddingGemma 300M (MediaPipe supports it): about 308M parameters, over 100
    languages, quantised RAM under 200 MB, task prefix template required; file size,
    Gemma terms of use and Android packaging to verify. Heaviest.
  - `paraphrase-multilingual-MiniLM-L12-v2` int8 ONNX: about 118 MB model plus a 17 MB
    tokenizer in a community port; Hindi/Hinglish quality unmeasured.
  Delivery: on demand after install, Wi-Fi only by default, with a SHA-256 pinned in the
  app, a size limit, resumable download and delete from Settings. `site`: from the
  Ahaarly host or the GitHub release; `play`: a Play on-demand asset pack or Google's model
  delivery if one fits. Versions, sizes and licences are checked against the official
  pages before pinning (CLAUDE.md: no versions from memory). Third-party model licence
  text goes into the open-source notices. *(test: hash mismatch and partial file are
  rejected and Stage B stays off)*
- IR-10 **Held-out fixtures and metrics.** A fixture set of invented phrases with labels
  (food to match, quantity, or "must go to Claude"), covering English, Hindi in Roman and
  Devanagari script, Hinglish, typos, brand words, ambiguity, negations ("no water", "not
  yet"), corrections, questions and the QE edge cases. Report per tier: auto-hit
  precision (target of at least 99% on non-ambiguous fixtures, and every wrong hit listed),
  ask rate, miss rate, estimated tokens avoided per 100 messages, p95 latency and, for
  Stage B, download size, RAM and per-embedding time on a mid-range phone. No real user
  text in the repo. *(test)*
- IR-11 **Shadow mode first.** Before any routing changes behaviour, a default-off shadow
  mode lets the router decide for each sent message on the phone and records only counts
  (tier it would have answered, band, whether Claude's proposal then matched the same food
  after confirm). Messages still go to Claude. The operator reads the counts in Usage
  detail to size the real saving before enabling routing. Counts only, no text (CL-15).
  *(test)*
- IR-12 **Rollout and safety.** Independent default-off flags for shadow, Stage A routing
  and Stage B, each disableable without a release (like RSI-20 flags). Failure of the index,
  model, download or memory pressure falls through to the next tier silently. Stop, Retry
  and Discard behave as for QE (FR). Local answers are stored with the local-help API
  representation and never replayed to Claude (QE-05). The route taken is stored locally
  with the message so a later correction in the same chat is understood by Claude.
- IR-13 **Telemetry.** Allow-listed counts per tier and band, latency buckets, Stage B
  availability and download outcome (OB-L2), diagnostics settings respected; no text,
  vectors, food names or amounts (RSI-02).
- IR-14 **Accessibility and UI.** Choice chips follow LK-27 reasons and the existing
  choice-question component; **Matched on device** uses the existing badge style; no new
  colours (DESIGN.md); no emojis.

- IR-15 **Fluids in local cards (Approved 2026-12-21 with DH-38; the router itself stays Draft).**
  When a matched saved food is On (MF-19) and has a volume portion, the review card
  carries the linked drink row and the **Count in hydration** switch exactly as DH-36
  with the scaled volume. A usual amount from history (IR-06) gives the drink its volume
  and is marked "usual amount" like the food. A Not set food follows DH-39. No drink row
  is ever added from the phrase alone ("sparkling" in the text does not count; only the
  saved attribute does), because the local path has no model to classify. A food that
  matches nothing goes to Claude (DH-35). Terms impact: none. Architecture impact: none.
  *(test: On with mL portion yields the drink; On weight-only, Off and Not set yield none
  or the DH-39 switch Off.)*

## Terms and privacy impact

- Stage A and shadow mode: none (no new data flow; on-device).
- Stage B: a one-time model file download (no user data sent); privacy page states that
  food phrases are matched on the device; open-source notices list the model licence;
  `site/terms/` reviewed for third-party model terms before release (TM gate).
- Account deletion (GA-L1..L5): the local history index and vectors are removed.

## Open questions

Recorded in [open-questions.md](open-questions.md): IR-Q1 (build Stage B at all, and which
model), IR-Q2 (thresholds, after fixtures), IR-Q3 (delivery path per flavor), IR-Q4
(charging for local routing later), IR-Q5 (how much history: 90 days or the whole log).

## Release checks

- With flags off, behaviour is identical to the previous release (fixtures and a manual
  QE pass).
- Shadow counts over a week of real use before enabling Stage A.
- Stage B: install, wait for the model, go offline, send paraphrases; delete the model
  and check fall-through to Claude.
