# 44 Automatic daily protein target

Status: Built 2026-12-22 (PT-01..PT-22) in the app and the preview (JVM and preview tests passed; device
acceptance pending). Terms and Privacy wording written, awaiting the operator's approval (checklist item 25).
The operator approved the design on 2026-12-22; every default marked **Default** below is his
to overrule.

Today the protein target is a number the user types in **Profile > Daily targets** (PR-17).
This spec adds an **Automatic** target, worked out on the phone each food day from body weight,
height, age, goal, one strength training question and recent activity. It follows the automatic
calorie goal ([41](41-calorie-goal.md)) and keeps the typed **Fixed** target.

The user outcome: "Ahaarly tells me how much protein to aim for today, shows how it got there,
and I can still use my own number."

## Fixed by the operator (2026-12-22)

1. One **Automatic** or **Fixed** choice shared with calories (2026-12-23). Worked out on
   the phone once per food day. Automatic by default once it can be worked out (PT-13). Adults 18 and
   over only. Labelled an estimate, with the advice to use Fixed for kidney disease or
   pregnancy.
2. One optional Profile question: strength training none, 1 day, or 2 or more days a week.
3. Grams per kg of body weight:

   | Goal | Sedentary | Active, little strength work | Strength training 2+ days |
   |---|---|---|---|
   | Maintain | 1.0 | 1.2 | 1.4 (range up to 1.6) |
   | Lose | 1.2 | 1.4 | 1.6 (range up to 2.4) |
   | Gain | 1.2 | 1.4 | 1.6 (range up to 2.2) |

4. The strength column shows a range and the target is its **low** end.
5. 1 day of strength work counts as the middle column.
6. **Active** means a 7-day average of at least 300 active kcal a day, using the same daily
   activity value as CG-06 and CG-07.
7. Age 65 and over: never below 1.2 g per kg.
8. The weight used is capped at the weight that gives BMI 25 for the user's height.
9. Round to 5 g. No separate multiplier for sex. Goal not set counts as maintain.

## Research

Read on 2026-12-22.

- **Morton et al. 2018** (meta-analysis, 49 trials, resistance training of 6 weeks or more,
  healthy adults who were **not** energy restricted). Protein above 1.62 g/kg a day gave no
  further gain in fat-free mass; the 95% interval of that break point is 1.03 to 2.20, the
  break point model was not statistically significant (p = 0.079), and the authors say about
  2.2 may be prudent for people who want the most muscle. Supplements helped less with age.
  [Br J Sports Med, PMC5867436](https://pmc.ncbi.nlm.nih.gov/articles/PMC5867436/)
- **ISSN position stand 2017.** "1.4-2.0 g protein/kg body weight/day" is sufficient for most
  exercising individuals; 2.3 to 3.1 may be needed to keep lean mass in resistance-trained
  people eating less than they burn.
  [JISSN, PMC5477153](https://pmc.ncbi.nlm.nih.gov/articles/PMC5477153/)
- **Longland et al. 2016.** 40 young men, 4 weeks, about 40% energy deficit, resistance and
  interval training 6 days a week: 2.4 g/kg gained more lean mass and lost more fat than 1.2.
  [Am J Clin Nutr](https://ajcn.nutrition.org/article/S0002-9165(22)06559-5/fulltext)
  (abstract, PubMed 26817506). It supports the top of the lose range only under conditions
  much harder than most users'.
- **PROT-AGE 2013.** Over 65: at least 1.0 to 1.2 g/kg a day; 1.2 or more for those who
  exercise; 1.2 to 1.5 for most with acute or chronic disease; people with severe kidney
  disease (eGFR under 30, not on dialysis) may need to limit protein.
  [JAMDA](https://www.jamda.com/article/s1525-8610(13)00326-5/fulltext) (abstract, PubMed
  23867520)
- **ICMR-NIN 2020.** Healthy Indian adults: estimated average requirement 0.66 and recommended
  allowance 0.83 g/kg a day; for a cereal-based diet with low quality protein, 1 g/kg.
  [ICMR-NIN brief note](https://www.nin.res.in/rdabook/brief_note.pdf). The 1.0 in the table
  is at or above this.
- **Energy of protein.** 4.0 kcal per gram (Atwater general factor).
  [FAO, Food energy](https://www.fao.org/4/y5022e/y5022e04.htm)
- **Comparable apps.** MacroFactor's advised range is 1.2 to 2.2 g/kg, lower for less active
  people and higher when losing weight or training more.
  [MacroFactor help](https://help.macrofactorapp.com/en/articles/142-protein). MyFitnessPal
  users report that its default, a share of calories, is too low for people who lift and takes
  no account of strength training (user posts, not MyFitnessPal statements:
  [community thread](https://community.myfitnesspal.com/en/discussion/1219067/protein-needs-increase-with-exercise)).
  Grams per kg with one strength question answers that.

Where the sources do not fully agree with the operator's table, the table stands and the point
is recorded in [open-questions.md](open-questions.md) (PT-Q1 to PT-Q4).

## The question

- PT-01 **Strength training.** **Profile > Personal information** gets **Strength training**
  after **Goal**: **None**, **1 day a week**, **2 or more days a week**. It is optional,
  starts unanswered, and tapping the selected option clears it. Helper: "Exercises that work
  your muscles against weight or resistance, such as weights, bands or push-ups. Used for the
  automatic protein target." It is part of the shared Profile draft and Save (PR-18), is not
  in the PR-16 summary, and each option is a 48dp target announced with its selected state.
  **Default:** unanswered counts as **None**, so nobody gets a higher target by silence.
  *(test: unanswered gives the same number as None)*

## The calculation

- PT-02 **Inputs.** Weight and height exactly as CG-02 (newer of Health Connect and Profile,
  same accepted ranges), age as CG-01, goal (unset counts as maintain) and the strength
  answer. **Sex is not an input**, so a target is shown when sex is not set. *(test)*
- PT-03 **Who gets a target.** Birth year, a usable weight and a usable height are required,
  and age 18 to 100. Otherwise there is no automatic target for the day and none is recorded.
  **Default:** height is required because the weight cap (PT-04) cannot be applied without
  it. *(test)*
- PT-04 **Weight used.** `reference = 25 x (height in m)^2`;
  `weight used = min(weight, reference)`. Neither is rounded before multiplying. A 90.0 kg
  person of 160 cm uses 64 kg; a lighter person uses their own weight. **Default:** no lower
  bound on the weight used. *(test)*
- PT-05 **Which column.**
  - Strength **2 or more days**: the strength column, whatever the activity.
  - Strength **1 day**: the middle column, whatever the activity.
  - Strength **None** or unanswered: the middle column when active (PT-06), otherwise
    sedentary. *(test)*
- PT-06 **Active.** The daily activity value is CG-06's (active calories, else steps x weight
  / 3,000, never both; a zero total is no data), over the 7 completed food days before today,
  with the actual weight, not the capped one. With at least **3 days** with data, the user is
  active when the mean over those days is **300.0 kcal or more**. With fewer than 3 days, or
  no permission, the user counts as **not active**. With steps only, 300 kcal means 900,000 /
  weight steps a day: 12,000 at 75 kg, 15,000 at 60 kg, 10,000 at 90 kg. *(test: a mean of
  299.975 is not active and 300 is)*
- PT-07 **Age 65 and over** (age as CG-01): the grams per kg is at least **1.2**. In the table
  this changes only sedentary maintain (1.0 to 1.2). *(test)*
- PT-08 **Target.** `target = round5(grams per kg x weight used)`, where `round5` rounds to
  the nearest 5 g, halves up, in exact decimal arithmetic. *(test)*
- PT-09 **Range.** Only in the strength column: **from** the target **to**
  `round5(upper x weight used)`, upper 1.6 maintain, 2.4 lose, 2.2 gain. **Default:** every
  other cell is a single number with no range. The **target** is the low end everywhere it is
  compared, stored or sent. *(test)*
- PT-10 **No cap against calories.** **Default:** the target is never lowered because of the
  calorie target, Automatic or Fixed, and no warning is shown. The weight cap already bounds
  it: on the cases checked, the target's energy at 4 kcal a gram stays at or under about 35%
  of the automatic calorie goal (the top of a lose range can be near half, and is shown only
  as a range). A very low Fixed calorie target can make the share larger; that is the user's
  own number.

### Worked examples *(test: each row is a unit test vector; the UI preview uses the same numbers)*

Unless a row says otherwise: age 30, 75.0 kg, 175 cm (reference 76.6 kg), no activity data.

| # | Inputs | Column | g/kg x weight used | **Target** | Range |
|---|---|---|---|---|---|
| P1 | gain, 2+ days | strength | 1.6 x 75 = 120 | **120 g** | 120 to 165 g |
| P2 | age 40, 90 kg, 160 cm, maintain, None | sedentary | 1.0 x 64 = 64 | **65 g** | none |
| P3 | 90 kg, 160 cm, lose, 2+ days | strength | 1.6 x 64 = 102.4 | **100 g** | 100 to 155 g (153.6) |
| P4 | 90 kg, 160 cm, lose, None | sedentary | 1.2 x 64 = 76.8 | **75 g** | none |
| P5 | lose, None, 400 active kcal on 7 days | middle | 1.4 x 75 = 105 | **105 g** | none |
| P6 | lose, None, 600 active kcal on 2 days only | sedentary | 1.2 x 75 = 90 | **90 g** | none |
| P7 | maintain, 1 day, no activity | middle | 1.2 x 75 = 90 | **90 g** | none |
| P8 | maintain, None, 299 active kcal on 7 days | sedentary | 1.0 x 75 = 75 | **75 g** | none |
| P9 | maintain, None, 300 active kcal on 7 days | middle | 1.2 x 75 = 90 | **90 g** | none |
| P10 | maintain, None, steps only, 12,000 a day | middle (300 kcal) | 1.2 x 75 = 90 | **90 g** | none |
| P11 | maintain, None, steps only, 11,999 a day | sedentary (299.975) | 1.0 x 75 = 75 | **75 g** | none |
| P12 | age 70, 55 kg, 155 cm, maintain, None | sedentary, age floor | 1.2 x 55 = 66 | **65 g** | none |
| P13 | as P12, age 64 | sedentary | 1.0 x 55 = 55 | **55 g** | none |
| P14 | 62.5 kg, 170 cm, maintain, 2+ days | strength | 1.4 x 62.5 = 87.5 | **90 g** (half rounds up) | 90 to 100 g |
| P15 | 80 kg, 180 cm, lose, 2+ days | strength | 1.6 x 80 = 128 | **130 g** | 130 to 190 g (192) |
| P16 | goal not set, unanswered, sex not set | sedentary | 1.0 x 75 = 75 | **75 g** | none |

Missing data *(test)*: no birth year, no usable height or no usable weight: no target. Age 17:
no target, "Automatic targets are for adults 18 and over." Age above 100: "Check your birth
year in Personal information."

## When it is worked out

- PT-11 **Once per food day**, under the rules of CG-09, CG-09a and CG-09b: worked out the
  first time the app is in the foreground after 04:00, stored in target history, unchanged by
  new readings that day, changed at once by a saved edit (birth year, goal, weight, height,
  strength answer, or the protein mode), worked out once more after a read that failed is
  recovered, and never recomputed for past days. If the activity read failed, that attempt
  treats the user as not active. Both automatic numbers use one set of reads. **Default:** no
  smoothing around 300 kcal; a week whose average crosses it moves the target from one day to
  the next (PT-Q5). *(test)*

## Choosing Automatic or Fixed

- PT-12 **The mode.** Protein has no control of its own: the one **Automatic** or **Fixed** choice
  at the top of **Daily targets** (CG-11) covers calories and protein together. Fixed shows the
  existing field and validation. Saved by **Save changes**. *(test: both modes)*
- PT-13 **Defaults and upgrade.** As CG-12: one choice for both, Automatic whenever both targets
  can be worked out and the user has not chosen. Switching to Fixed fills the field with the last
  Fixed number, otherwise today's automatic target (the low end), otherwise empty. *(test)*
- PT-14 **The Automatic section**, under the pattern of CG-13. Card: "Today's protein target",
  the number large ("120 g"), "Range 120 to 165 g" only when there is one, "Worked out from
  your profile and recent activity". Below it the info button **How it is worked out**
  (TalkBack: "How the protein target is worked out"), collapsed on every visit, and, while it
  is closed, the short note "An estimate. With kidney disease or in pregnancy, use Fixed."
  The working follows unsaved edits. Missing inputs replace the card with one row each ("Add
  your birth year", "Add your weight", "Add your height"), opening Personal information, with
  the PT-16 wording below; a missing sex is never listed here. When the strength question is
  unanswered, a row "Add your strength training" sits under the card; it does not block the
  target. Health Connect **Connect** appears as in CG-13, once for the page even when both
  modes are Automatic. *(test)*

## Explaining the number

- PT-15 **Breakdown** (in the working and in the sheet), one focusable item per line, laid out as
  rows with dividers: the name on the left, the value on the right ("Protein for each kg" |
  "1.4 g"), any explanation below in small text; "From:" and the stale-weight line are a
  footnote, not a row. TalkBack reads the sentences below (2026-12-23):
  1. "Weight used 75.0 kg". When capped: "Weight used 64.0 kg" with the sub-line "Your weight
     is 90.0 kg. For 160 cm, protein is worked out on 64.0 kg."
  2. The rate and why: "1.6 g for each kg: strength training 2 or more days, gaining weight";
     "1.2 g for each kg: strength training 1 day, maintaining weight"; "1.4 g for each kg:
     active, losing weight"; "1.0 g for each kg: mostly sitting, maintaining weight". With no
     goal set: "goal not set, so maintaining".
  3. Only when PT-07 raised it: "At least 1.2 g for each kg from age 65".
  4. Only when activity decides the column (None or unanswered): "Recent activity: 420 kcal a
     day on average. 300 or more counts as active." or "Not enough activity data in the last 7
     days (2 of 7 days), so counted as not active."
  5. "Today's target 120 g (rounded to 5 g)", and when there is a range "Range 120 to 165 g.
     The target is the low end; more, up to the top, is also reasonable with strength
     training."
  6. "From: 30 years, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)", and the CG-14
     stale-weight line.
  Wording never mentions BMI, overweight or an ideal weight. TalkBack reads "g" as "grams"
  and large text wraps without cutting numbers. *(test: P1, P2, P12, P8 and P6 show the right
  lines)*
- PT-16 **Estimate wording**, on both surfaces: "An estimate from your weight, height, age,
  goal and training. It is not medical or dietary advice. If you have kidney disease, are
  pregnant or breastfeeding, have another medical condition or are on a supervised diet, use
  a Fixed target agreed with your doctor or dietitian." A health disclaimer, exempt from
  UC-22. *(test)*
- PT-17 **Dashboard.** With Automatic on and a target for today, the protein line reads as now
  ("of 120 g · 45 g left"; "Target reached" from 120 g) followed by **Auto**, a 48dp text
  button labelled "Automatic protein target, 120 grams. Show how it is worked out". It opens
  **How today's protein target is set** with the PT-15 lines, the PT-16 wording and **Change
  in Daily targets**. **Default:** the range is not on the Dashboard card. With inputs missing
  the card shows **Add your details** (PR-19). Calories and protein each have their own
  **Auto** and either can be present alone. In Last 7 days the day's target is the recorded
  low end, "target met" (DH-04) means at or above it, and Daily values says "120 g target
  (automatic)". *(test)*

## History, Claude, planner, backup

- PT-18 **Target history** (DH-09) records per date the protein target and whether it was
  automatic, separately from the calorie marker. The range is not stored; past days show the
  target only. *(test)*
- PT-19 **What Claude receives.** Fixed: the HX-05 line as today. Automatic: "Daily protein
  target: N g (automatic estimate for today)", sent only when every Health Connect kind that
  today's number used is switched on for Claude (HX-01): weight and height when they came
  from Health Connect, and active calories or steps when activity decided the column (rule 3
  of PT-05 with at least 3 days of data, whether the answer was active or not). Otherwise no
  protein line. The strength answer, the range, the breakdown and the column are **never
  sent** (**Default**: the number is enough for food suggestions). *(test)*
- PT-20 **Meal planner and digest.** "My protein target" (spec 25) means today's target in
  Automatic mode (the low end), a plan for a later day uses today's, and the week digest
  compares each day with its recorded target. No planner rule changes. *(test)*
- PT-21 **Stays on the phone, backup and restore.** The strength answer, protein mode and
  automatic numbers are never sent to Ahaarly's server or telemetry; the GA-02 profile sync
  carries only the last Fixed protein target. The strength answer and mode are in About me in
  the backup and Drive backup (BK-08) and history keeps the marker. Older backups restore with
  the question unanswered and the mode by PT-13. **Onboarding** asks nothing new (ON-05). All
  of it works offline. *(test)*
- PT-22 **Permissions and preview.** No new Health Connect permission: the reads are CG-17's
  (weight, height, steps, active calories). Choosing Automatic for protein asks for the missing
  ones as CG-17 does; Fixed for both targets makes no computation reads (CG-27 covers the
  Profile page). Settings > Health Connect's entry becomes "Automatic targets: weight,
  height, steps and active calories, read on this phone", On while either mode is Automatic.
  Revoked or refused permissions leave Profile values and "not active". The browser preview
  mirrors the question, mode control, section, missing rows, **Auto** and sheet, Daily values
  marker, with P1, P2, P6, P12 and a missing height, using the same calculation. *(test)*

## Terms, privacy, architecture, Play

- **Terms impact (TM-04), at build time.** `site/terms/` sections 5 and 6 must
  cover an automatic daily protein target beside the calorie goal: worked out on the phone
  from weight, height, age, goal, a strength training answer and activity readings; an
  estimate, not medical or dietary advice; not for anyone under 18, pregnant or
  breastfeeding, with kidney disease or another medical condition, or on a supervised diet,
  who should use a Fixed target from a professional. Sections 18 and 19 name "protein
  targets" beside calorie goals. The Privacy Policy's Health Connect section names the
  protein target as a use of weight, height, steps and active calories, and says the strength
  answer is kept on the phone and in the user's backups and is not sent to Ahaarly or Claude.
  **Default:** a material change (new version, "What changed" line), as CG-Q1.
- **Data safety.** No new data type. The strength answer is processed on the phone (and in the
  user's own Drive backup, DS-23). At build, PL-16's health row should say "daily calorie and
  protein targets in the profile context".
- **Health Connect declaration** (HX-04, PL-19): no new permission; add the automatic protein
  target as a use of weight, height, steps and active calories, and update it before that
  release is submitted. The Play health apps declaration wording should be checked then.
- **Architecture impact (ARCH-01): none.** Pure Kotlin in `core/` inside the app, from
  existing Health Connect types and existing local stores; no new service, store, dependency,
  trust boundary or server flow.

## Acceptance (tester, black box)

1. P1 to P16 and the missing data cases give the numbers and ranges in the table.
2. Fresh install with no details: the protein card says **Add your details**; Daily targets
   lists birth year, weight and height, not sex.
3. Upgrade with a 90 g protein target and no calorie target: protein stays Fixed at 90,
   calories is Automatic. The reverse case gives the reverse.
4. P1: change strength to 1 day and save: the target changes at once from 120 to 105
   (1.4 x 75, gain, middle) and the range disappears; yesterday keeps its own target.
5. Add activity for today: today's target does not change.
6. With weight sharing for Claude off and weight from Health Connect, no protein target line
   is in the request's profile block; the request never contains the strength answer.
7. Fixed for both: no computation reads. Back up, reinstall, restore: answer, modes and
   markers return.
8. TalkBack and 200% font: the question, both mode controls, both **Auto** buttons, every
   breakdown line and the wording are read in order and nothing is cut off.
