# 41 Automatic daily calorie goal

Status: Approved 2026-12-21 (CG-01..CG-22). Android app Built 2026-12-21 for CG-01..CG-21 (JVM tests and CI
build passed; device acceptance pending), including the activity credit by goal (CG-07, the CG-14 activity
sub-line, worked examples E2, E4, E10..E12) changed and built 2026-12-21 in the app and the preview; Terms and Privacy wording added and approved by the operator 2026-12-21, the Terms version moved to 2026-12-21
(CG-Q1 decided material, including the backend's voucher Terms version); CG-22 browser preview tracked separately. The operator agreed to the design on
2026-12-21; every default marked **Default** below is his to overrule.

Today the calorie target is a number the user types in **Profile > Daily targets** (PR-17) and
the Dashboard compares the day against it (DH-02). This spec adds an **Automatic** goal that the
phone works out each food day from the user's age, sex, height and weight, their Profile goal
(lose, maintain, gain) and their recent activity, while keeping the typed **Fixed** goal for
people who want one. Everything is computed on the phone; nothing new goes to Ahaarly's server
and no API call is made.

The user outcome: "Ahaarly tells me a sensible number for today without my having to look one
up, it moves a little when I have been more active, and it never swings wildly or drops to an
unsafe level."

## Fixed by the operator (2026-12-21)

1. Base: resting energy by Mifflin-St Jeor from weight, height, age (from Profile birth year)
   and sex (Profile female/male), times the sedentary activity factor 1.2; then minus 10% for
   goal **lose**, plus 10% for **gain**, nothing for **maintain**.
2. Activity credit: a share of active calories burned, as a rolling 7-day average, not today's
   figure alone: **25% for goal lose, 50% for maintain and gain** (item 7). With steps only,
   steps are converted to calories by body weight and the same share applies.
3. The credit adds at most **250 kcal for lose and 500 kcal for maintain and gain** (item 7).
4. A manual Fixed goal stays available.
5. The app and the Terms say the number is an estimate.
6. Everything is computed on the phone.
7. Changed 2026-12-21, after the first approval (which used 25% and about 250 kcal for every
   goal): the share and the cap depend on the goal. **Lose** keeps 25% up to 250 kcal, because
   wearables overstate burn (15% to 48%, MacroFactor below) and over-crediting stalls weight
   loss. **Maintain** and **gain**, and an unset goal (which counts as maintain, CG-01), use 50%
   up to 500 kcal, because for them under-crediting is the risk: at 25% an active person drifts
   several hundred kcal a day below what they burn, which works against a gain goal. 50% is
   MyNetDiary's default (below).

## Research

- **Formula.** Mifflin-St Jeor resting energy: men 10 × weight (kg) + 6.25 × height (cm) − 5 ×
  age (years) + 5; women the same with − 161 (Mifflin MD, St Jeor ST et al., *Am J Clin Nutr*
  1990;51(2):241-7, PubMed 2305711). [MSD Manual calculator](https://msdmanuals.com/medical-calculators/MifflinStJeor.htm)
- **Sedentary factor.** Total daily energy is commonly estimated as resting energy × 1.2 for a
  sedentary person (up to 1.9 for very active).
  [LibreTexts, Total Daily Energy Expenditure](https://med.libretexts.org/Courses/Irvine_Valley_College/Physiology_Labs_at_Home/04%3A_Metabolism_and_Calorie_Burn/4.03%3A_Part_C._Total_Daily_Energy_Expenditure_(TDEE)).
  Cronometer uses the same figure: its Sedentary baseline adds BMR × 0.2.
  [Cronometer, energy expenditure](https://support.cronometer.com/hc/en-us/articles/33132110153492)
- **Floor.** "Calorie intake should not fall below 1,200 a day in women or 1,500 a day in men"
  unless a health professional supervises the diet, because too few calories can deprive the
  body of needed nutrients. [Harvard Health, Calorie counting made easy](https://www.health.harvard.edu/staying-healthy/calorie-counting-made-easy)
- **Steps to calories.** About 100 steps a minute is about 3 METs for adults
  ([Tudor-Locke et al., CADENCE-Adults, IJBNPA 2019](https://pmc.ncbi.nlm.nih.gov/articles/PMC6337834)),
  and 1 MET is 1 kcal per kg per hour
  ([Compendium of Physical Activities, unit conversions](https://pacompendium.com/unite-conversions)).
  The energy above rest is (3 − 1) MET × weight × (1/100 min ÷ 60) per step, which is
  **weight (kg) ÷ 3,000 kcal per step**: 75 kg and 10,000 steps give 250 kcal. Only the energy
  above rest counts, because resting energy is already in the base.
- **Active calories.** Health Connect's `ActiveCaloriesBurnedRecord` holds energy burned by
  activity; Google's health data types define active energy as "excluding their basal energy
  expenditure". [Google health data types, calories](https://developers.google.com/health/data-types/calories) ·
  [Health Connect aggregation](https://developer.android.com/health-and-fitness/health-connect/aggregate-data)
- **Wearable calorie estimates are unreliable.** MacroFactor summarises reviews where wearable
  energy estimates were often off by more than 10% in free living and by 15% to 48% in a 2022
  three-device study, and notes that daily expenditure rises by only about 72 kcal per 100 kcal
  of exercise because of compensation. [MacroFactor, wearables](https://macrofactor.com/wearables/)
- **How comparable apps handle exercise.**
  - MyFitnessPal adds a tracker "calorie adjustment" during the day as the device syncs,
    positive only by default, with optional negative adjustments.
    [MyFitnessPal help](https://support.myfitnesspal.com/hc/en-us/articles/360032623871-What-is-the-Calorie-Adjustment-in-my-Exercise-Diary)
    Users are confused when steps lower the number or when logged exercise and steps overlap
    ("I log 10000 steps and my calorie target is decreased").
    [MyFitnessPal community](https://community.myfitnesspal.com/en/discussion/comment/48578378)
  - MyNetDiary adds only 50% of exercise calories by default because they are "estimates, not
    measurements", adjustable from 0% to 100%.
    [MyNetDiary help](https://www.mynetdiary.com/help/exercise/why-are-only-50-of-my-exercise-calories-added-to-my-calorie)
  - Lifesum adds burned calories to the goal by default, so the goal "increases over time each
    day"; users can switch it off.
    [Lifesum help](https://help.lifesum.com/en/article/my-calorie-goal-increases-over-time-each-day-why-18aa515/)
  - Lose It has a switch for whether exercise calories add to the budget (third-party guide:
    [Lose It exercise calories](https://www.thedonutwhole.com/how-do-i-turn-off-exercise-calories-on-lose-it/)).
  - Cronometer replaces its baseline activity with tracker data over time "so you don't
    double-count calories burned".
    [Cronometer](https://support.cronometer.com/hc/en-us/articles/33132110153492)
  - MacroFactor does not add exercise; it adjusts targets from the intake and weight trend.
    [MacroFactor help](https://help.macrofactorapp.com/en/articles/256-i-ve-started-exercising-more-why-isn-t-my-expenditure-increasing)
  - Fitbit sets a calorie target from the chosen intensity and compares calories eaten with
    calories burned. [Fitbit help](https://support.google.com/fitbit/answer/14237210?hl=en)
    Samsung Health's Galaxy guide describes a target the user sets by hand.
    [Samsung](https://www.samsung.com/ae/support/mobile-devices/how-to-record-and-manage-daily-calorie-intake-with-the-galaxy-fit3/)
- **What users complain about:** a goal that climbs through the day, crediting the same walk
  twice (steps plus logged exercise), over-generous wearable numbers that stall weight loss, and
  not knowing why the number changed. The design answers each: the number is set once per food
  day from completed days (CG-08), one activity source per day (CG-06), only a share of the
  average with a cap, smaller for lose (25%, up to 250 kcal) than for maintain and gain (50%, up
  to 500 kcal, so active people who want to keep or gain weight are not under-fed) (CG-07), and
  a visible breakdown (CG-14).

## The calculation

- CG-01 **Inputs.** Weight (kg), height (cm), age (years), sex (female or male) and goal (lose,
  maintain, gain). Age is the calendar year of the food day minus the Profile birth year (Profile
  stores the year only, so the age can read one year high before a birthday; the effect is 5
  kcal). Goal unset counts as **maintain** (**Default**: an unset goal should not cut calories).
  *(test)*
- CG-02 **Where weight and height come from.** For each of the two, the newer of:
  (a) the newest Health Connect record the app can read (`WeightRecord`, `HeightRecord`), when
  the read permission is granted, and (b) the optional **Weight (kg)** or **Height (cm)** field
  in **Profile > Personal information** (CG-16a), dated when it was saved. **Default:** newer wins,
  because a smart scale keeps Health Connect current while many users in India have no weight in
  Health Connect at all and need a typed value. A value outside **30 to 250 kg** or **120 to 230
  cm** is not used and the next source is tried (**Default** ranges; the Profile fields reject
  them). Weight is used to 0.1 kg and height to 0.1 cm as read. *(test)*
- CG-03 **Base (maintenance).** `resting = 10 × weight + 6.25 × height − 5 × age + s`, where `s`
  is +5 for male and −161 for female. `maintenance = round10(resting × 1.2)`. `round10` rounds
  to the nearest 10 kcal, halves up (2,035 becomes 2,040; 2,034.9 becomes 2,030). *(test)*
- CG-04 **Goal adjustment.** `adjustment = round10(maintenance × 0.10)`, subtracted for lose,
  added for gain, 0 for maintain. *(test)*
- CG-05 **Floor.** `planned = maintenance ± adjustment`. If `planned` is below the floor it is
  raised to the floor: **1,200 kcal for female, 1,500 kcal for male** (Harvard Health, above).
  **Default:** the floor applies to the base after the goal adjustment and before the activity
  credit, for every goal, so an active person at the floor still sees their activity credited
  and the final number can never be below the floor. *(test)*
- CG-06 **Daily activity value (one source per day, no double counting).** For each of the 7
  completed food days before today (DC-03 04:00 bounds, the phone's current zone, as DH-05):
  if Health Connect's aggregate active calories for that day is above 0, use it; otherwise, if
  the aggregate step count is above 0, use `steps × weight ÷ 3,000` with today's weight (CG-02);
  otherwise the day has **no data**. Active calories and steps are never added together, because
  phones and wearables count the same walking in both. A total of 0 counts as no data
  (**Default**: some apps write empty zero records). Aggregates use Health Connect's overlap
  handling across apps (DH-07). Ahaarly writes neither type, so no own-record exclusion is
  needed. *(test)*
- CG-07 **Activity credit.** With at least **3 of the 7 days** with data (**Default**: fewer
  days say too little about a usual week), `average` is the mean over the days with data and
  `credit = min(cap, round10(share × average))`, where the share and the cap come from the goal
  in force for the food day (CG-01): **lose** `share = 0.25`, `cap = 250`; **maintain**,
  **gain** and goal not set `share = 0.50`, `cap = 500` (operator, 2026-12-21, item 7 above).
  With fewer than 3 days, `credit = 0`. Today is never in the average. Because `round10` rounds
  halves up, the lose cap is reached from an average of 980 active kcal (245 becomes 250) and the
  maintain and gain cap from 990 (495 becomes 500). Saving a different goal changes the share
  and the cap at once, with the goal adjustment (CG-09). *(test: for each goal, averages just
  below, at and above the cap point: lose 960, 980, 1,020 give 240, 250, 250; maintain and gain
  960, 990, 1,020 give 480, 500, 500)*
- CG-08 **Today's goal.** `goal = planned + credit`, a multiple of 10. *(test)*

### Worked examples *(test: each row is a unit test vector, and the UI preview fixtures use the same numbers)*

| # | Inputs | Activity, last 7 completed days | Maintenance | Goal adj. | Floor | Credit | **Goal** |
|---|---|---|---|---|---|---|---|
| E1 | male, 30, 75 kg, 175 cm, lose | 400 active kcal every day | resting 1,698.75 × 1.2 = 2,038.5 → 2,040 | −200 | no | 0.25 × 400 = 100 | **1,940** |
| E2 | female, 35, 60 kg, 160 cm, maintain | steps only, 8,000 every day | resting 1,264 × 1.2 = 1,516.8 → 1,520 | 0 | no | 8,000 × 60 ÷ 3,000 = 160; 0.50 × 160 = 80 | **1,600** |
| E3 | female, 70, 45 kg, 150 cm, lose | steps only, 2,000 every day | resting 876.5 × 1.2 = 1,051.8 → 1,050 | −110 (940) | raised to 1,200 (+260) | 2,000 × 45 ÷ 3,000 = 30; 7.5 → 10 | **1,210** |
| E4 | male, 25, 90 kg, 185 cm, gain | 1,200 active kcal every day | resting 1,936.25 × 1.2 = 2,323.5 → 2,320 | +230 | no | 0.50 × 1,200 = 600, capped at 500 | **3,050** (2,550 + 500) |
| E5 | as E1 | 600 active kcal on 2 days, nothing on 5 | 2,040 | −200 | no | 2 of 7 days: 0 | **1,840** |
| E6 | as E1 | day 1: 500 active; day 2: 300 active and 12,000 steps; day 3: 9,000 steps; day 4: 6,000 steps; days 5-6: nothing; day 7: active 0 | 2,040 | −200 | no | values 500, 300, 225, 150 (day 2 uses active only; day 7 is no data); mean 293.75; 73.4 → 70 | **1,910** |
| E7 | male, 30, 75 kg, 175 cm, goal not set | no Health Connect access | 2,040 | 0 (maintain) | no | 0 | **2,040** |
| E8 | female, 40, 70 kg, 165 cm, lose | none | resting 1,370.25 × 1.2 = 1,644.3 → 1,640 | −160 | no | 0 | **1,480** |
| E9 | male, 60, 55 kg, 160 cm, lose | 300 active kcal every day | resting 1,255 × 1.2 = 1,506 → 1,510 | −150 (1,360) | raised to 1,500 (+140) | 0.25 × 300 = 75 → 80 | **1,580** |
| E10 | as E1, maintain | 1,200 active kcal every day | 2,040 | 0 | no | 0.50 × 1,200 = 600, capped at 500 | **2,540** |
| E11 | female, 28, 55 kg, 162 cm, gain | 700, 500, 650 and 550 active kcal on 4 days, nothing on 3 | resting 1,261.5 × 1.2 = 1,513.8 → 1,510 | +150 | no | 4 of 7 days; mean 600; 0.50 × 600 = 300 (below the cap) | **1,960** |
| E12 | as E1, goal not set | 400 active kcal every day | 2,040 | 0 (maintain) | no | 0.50 × 400 = 200 (maintain share, CG-01) | **2,240** |

Rows E1, E3, E5, E6, E8 and E9 are goal lose and use 25% up to 250 kcal; E2, E4, E10, E11 and
E12 use 50% up to 500 kcal; E7 has no activity. E1 and E12 differ only in the goal: the same
400 kcal average gives +100 to lose and +200 to an unset (maintain) goal.

Missing data examples *(test)*:
- M1: sex not set, everything else present: no automatic goal (CG-10).
- M2: birth year not set: no automatic goal (CG-10).
- M3: no Health Connect weight and no Profile weight: no automatic goal (CG-10).
- M4: Health Connect weight 72.0 kg dated 10 Dec and Profile weight 75.0 kg saved 15 Dec: uses
  75.0 kg (newer). With the Profile weight saved 5 Dec instead: uses 72.0 kg.
- M5: Health Connect weight record of 400 kg (newest) and an older 74.0 kg record: uses 74.0 kg.
- M6: activity read permission refused: credit 0, the goal is still shown (E7 shows the result).
- M7: birth year that makes the age 17: no automatic goal; the Daily targets page says
  "Automatic goals are for adults 18 and over." Age above 100 (for example birth year 1900):
  "Check your birth year in Personal information."

## When it is worked out and how it stays steady

- CG-09 **Once per food day.** Today's goal is worked out the first time the app is in the
  foreground after the food day starts (04:00) and is stored in target history (DH-09) for that
  date. It does not change later that day when new steps, active calories or weight records
  arrive; those count from the next food day. It changes the same day only when the user saves
  a change to an input (birth year, sex, goal, Profile weight or height) or the mode (CG-11),
  or after a recovered read (below); the last saved value applies to the day (DH-09). Health
  Connect is read only in the foreground (HC-17). **Default** reason: a number that holds still
  for the day is easier to plan around, matches the 7-day average of completed days, and keeps
  the cached Claude prompt stable (CG-18). *(test: a new steps record during the day leaves
  today's goal unchanged; saving a new Profile weight changes it at once)*
- CG-09a **Reads that fail.** If a Health Connect read fails with an error (not "no data"),
  the goal is worked out with what was read, the affected card shows the read-failed header icon
  (DH-17), and the goal is worked out once more after the next successful read that food day.
  Until the first attempt finishes, the calories target is a placeholder of the same size
  (DH-07a), never a flash of **Set target**. *(test)*
- CG-09b **Days the app was not opened** have no goal of their own; like any target history
  (DH-09), the latest goal recorded before that day applies to it. Past goals are never
  recomputed. *(test)*
- CG-10 **Missing inputs.** Without birth year, sex, or a usable weight or height (CG-02), or
  with an age outside 18 to 100, there is no automatic goal for the day and none is recorded.
  The Dashboard calories card shows **Add your details** in place of **Set target** (PR-19),
  opening Daily targets, which lists what is missing (CG-13). Activity data is never required.
  **Default:** no guessed sex or average formula, because the two equations differ by 166 kcal
  of resting energy, and Profile already offers both values. *(test)*

## Choosing Automatic or Fixed

- CG-11 **The mode.** **Profile > Daily targets** (PR-17) gets a single choice above the
  calories value: **Automatic** or **Fixed** (a two-option segmented control, each option a 48dp
  target, the selected one announced by TalkBack). Fixed shows the existing **Calories per day**
  field and validation. The mode is part of the shared Profile draft and is saved by **Save
  changes** (PR-18). Protein, fluids and steps targets are unchanged and stay typed. Calories
  and protein are no longer a side-by-side pair (PR-13); calories takes the full width. *(test)*
- CG-12 **Defaults.** A new install starts on **Automatic** (onboarding asks for no targets,
  ON-05). An existing install or a restored backup with a calorie target already set starts on
  **Fixed** with that number unchanged; one with no calorie target starts on Automatic. The app
  never switches an existing user's mode or changes their number by itself, and shows no prompt
  about it; the choice is visible in Daily targets. Switching Automatic to Fixed fills the
  field with the last Fixed number if there is one, otherwise today's automatic goal, or
  leaves it empty when there is neither; the value stays editable.
  *(test)*
- CG-13 **The Automatic section.** With Automatic selected, Daily targets shows, as plain
  read-only text (PR-13 convention), a summary card and, behind one button, the working. The
  card reads "Today's goal", the number large ("1,940 kcal") and one line, "Worked out from
  your profile and recent activity". Under it is an info-icon button **How it is worked out**
  (48dp, `aria-expanded`, a chevron that turns) and the short note "An estimate, not medical
  advice." **Default:** the working is collapsed each time Daily targets opens and is not
  remembered; opening it shows the breakdown, the "From:" line, any stale-weight line (CG-14)
  and the full estimate wording (CG-15), and hides the short note so no sentence repeats. The
  number follows the values on screen, including unsaved edits in the draft. When inputs are
  missing it shows, instead of the card, one row per missing item ("Add your birth year", "Add
  your sex", "Add your weight", "Add your height"), each opening **Personal information** in
  the same visit and draft (PR-18; from the Dashboard entry of PR-19, as a page of the
  Dashboard tab), with the full estimate wording below them. When a Health Connect read
  permission the goal uses is not granted, a **Connect** row asks for the missing ones (CG-17).
  *(test: collapsed on open; the button opens and closes the working; the full wording is
  visible only when open or when inputs are missing)*

## Explaining the number

- CG-14 **Breakdown.** The same lines on Daily targets (inside the collapsed working, CG-13) and
  in the Dashboard sheet (always shown, with "Today: 1,940 kcal" above them), each a whole
  number of kcal, adding up exactly to the goal:
  1. "Everyday needs 2,040 kcal" (maintenance, CG-03)
  2. "Goal: lose weight −200 kcal", "Goal: gain weight +230 kcal" or "Goal: maintain weight 0 kcal"
     ("Goal not set, so maintaining 0 kcal" when unset)
  3. Only when the floor applied: "Raised to the 1,200 kcal minimum +260 kcal"
  4. "Recent activity +100 kcal" with a sub-line that names the share for the goal: for lose
     "A quarter of your 400 kcal daily average of active calories over 7 of the last 7 days";
     for maintain, gain or goal not set "Half of your 400 kcal daily average of active calories
     over 7 of the last 7 days" (E12, +200 kcal) (either with "of steps, as calories", or "from
     active calories and steps" when days mixed); a second sub-line when capped, "Capped at 250
     kcal" for lose or "Capped at 500 kcal" for maintain and gain (E4, E10); or "Not enough
     activity data in the last 7 days (2 of 7 days)" with 0 kcal
  5. "From: 30 years, male, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)". When the
     weight used is more than 30 days old, a line "Weighed more than a month ago. A newer weight
     gives a better estimate." (**Default** 30 days.)
  Wording is neutral: never "earned", "burn it off", "cheat" or similar; activity is described,
  not rewarded (DH-02, MP-30). Signs are spoken as "minus" and "plus" by TalkBack; each line is
  one focusable item; large text wraps without truncating numbers. *(test: lines sum to the
  goal for E1 to E12; the sub-line says "A quarter" for E1 and "Half" for E2 and E12; E4 and
  E10 say "Capped at 500 kcal")*
- CG-15 **Estimate wording.** Under the breakdown (on Daily targets once the working is open,
  with the short note "An estimate, not medical advice." shown while it is closed), and on the
  sheet: "An estimate from a
  standard formula and your recent activity. It is not medical or dietary advice. If you are
  pregnant or breastfeeding, have a medical condition, or are on a supervised diet, use a Fixed
  goal agreed with your doctor or dietitian." This is a health disclaimer, exempt from the copy
  diet (UC-22). *(test: the text is present on both surfaces)*
- CG-16 **Dashboard.** On Today, with Automatic on and a goal for today, the calories target
  line reads as now (DH-22, for example "of 1,940 kcal · 885 kcal left") followed by **Auto**, a
  48dp text button with the TalkBack label "Automatic calorie goal, 1,940 kilocalories. Show
  how it is worked out". It opens a bottom sheet **How today's goal is set** with the CG-14
  breakdown, the CG-15 wording and **Change in Daily targets** (PR-19). The progress, remaining
  and over-target behaviour is unchanged. Last 7 days shows each day's recorded target as today
  (DH-03, DH-09); in **Daily values** a target that was automatic reads "1,940 kcal target
  (automatic)", so target history remembers per date whether the calorie target was automatic.
  Weekly insights are unchanged (calories have no target-met count, DH-04). *(test)*
- CG-16a **Personal information fields.** **Weight (kg)** (one decimal, 30 to 250) and
  **Height (cm)** (whole or one decimal, 120 to 230), both optional, after Sex, with the helper
  "Used for the automatic calorie goal when Health Connect has no newer reading. Stays on this
  phone." The PR-16 Personal information summary does not show them. Invalid values use the
  existing field-reason pattern (LK-27). *(test)*

## Health Connect, data and Claude

- CG-17 **Reads and permissions.** The goal reads `WeightRecord`, `HeightRecord`, the steps
  aggregate and the active calories aggregate, all already declared in the manifest
  (`READ_WEIGHT`, `READ_HEIGHT`, `READ_STEPS`, `READ_ACTIVE_CALORIES_BURNED`; HC-01, PL-Q7). No
  new permission. Choosing **Automatic** (on Daily targets) asks Health Connect, in one request,
  for those of the four that are not granted, with the line "Reads your weight, height, steps
  and active calories on this phone to work out your goal." Onboarding's Health Connect request
  (ON-06) already covers them. A refusal is fine: the goal uses Profile weight and height and no
  activity credit. Health Connect unavailable (HC-04) works the same way. These reads are local
  and independent of the Dashboard step source (DH-07) and of Claude sharing (HX-01): turning
  either off does not stop them, and choosing Fixed does. Settings > Health Connect lists
  "Automatic calorie goal: weight, height, steps and active calories, read on this phone" in its
  Dashboard data reads group, with its state (On while Automatic is selected) and a link to
  Daily targets. Revoking a permission in Health Connect makes that input no data from the next
  read. *(test: choosing Fixed makes no reads; refusing all four still gives a goal from Profile
  values)*
- CG-18 **What Claude receives.** The HX-05 profile block keeps "Daily calorie target: N kcal"
  for Fixed. With Automatic it sends "Daily calorie target: N kcal (automatic estimate for
  today)" with today's goal, and only when every Health Connect kind that today's number used is
  also switched on for Claude (HX-01): weight and height if they came from Health Connect, and
  active calories or steps if the credit came from them. Otherwise the line is left out. The
  breakdown, weight, height and activity figures are never sent; the new Profile weight and
  height fields are not sent to Claude. **Default** reason: the number is derived from Health
  Connect data, so it follows the user's existing sharing choices; onboarding turns those on
  together (ON-06), so most users get the line. The number changes at most once a food day
  plus on edits, so the cached prompt is rebuilt rarely. *(test: with weight from Health
  Connect and weight sharing off, no calorie target line is sent)*
- CG-19 **Meal planner and digest.** Where spec 25 uses "my calorie target" (MP-21, MP-30..32)
  it means today's goal in Automatic mode; a plan for a later day uses today's goal. The week
  digest compares each day with that day's recorded target (DH-09). *(test)*
- CG-20 **Stays on the phone.** The mode, the Profile weight and height and the automatic
  numbers are never sent to Ahaarly's server: the GA-02 basic profile sync carries only the
  last Fixed calorie target, as today, and never the automatic number, the mode, weight or
  height. No telemetry carries any of them. *(test: the profile sync payload has no weight,
  height, mode or automatic value)*
- CG-21 **Backup and restore.** The mode and the Profile weight and height (with their saved
  dates) are in About me in the backup and Drive backup (BK-08, spec 32); target history keeps
  the per-date automatic marker (DH-15). An older backup without a mode restores by CG-12 (Fixed
  when it has a calorie target). Permissions are never restored; restore makes no Health Connect
  reads beyond the normal next-foreground computation. *(test)*

## UI preview, Terms and architecture

- CG-22 **Preview parity.** The browser UI preview mirrors the mode control, the Automatic
  section with breakdown and estimate wording, the missing-input rows, the Personal information
  fields, the Dashboard **Auto** button and sheet and the Daily values marker, with invented
  fixtures for E1, E3 (floor), E4 (cap at 500 for gain), E5 (too few days) and M1 (missing sex), and the same
  calculation so its numbers match the table. *(test: preview tests for those fixtures)*
- **Terms impact (TM-04).** A new health-related output, so `site/terms/` changes in the same
  release: sections 5 and 6 must say that Ahaarly can suggest an automatic daily calorie goal
  worked out from a published formula, the user's own details and activity readings; that it is
  an estimate that can be wrong for any person and is not medical, dietary or weight-management
  advice; that it is not designed for anyone under 18, pregnant or breastfeeding, with a medical
  condition or eating disorder, or on a supervised diet, who should use a goal set by a
  professional; and that the user chooses whether to rely on it or set a Fixed goal. The
  existing reliance, warranty and liability clauses (sections 18 and 19) are kept and should name
  "calorie goals" alongside estimates. The Privacy Policy's Health Connect section
  (`site/privacy/`) must say that with the automatic goal on, Ahaarly reads weight, height, steps
  and active calories on the phone to work out the goal, that these readings and the Profile
  weight and height are not sent to Ahaarly, and that only the resulting number reaches Claude,
  and only when those kinds are shared with Claude. **Default:** treat this as a material Terms
  change (new version and "What changed" line, re-acceptance once GA-05d is built), because it
  adds a health-related output; see CG-Q1. The 2026-12-21 activity credit by goal (CG-07) needs
  no Terms change: section 6 says only part of recent activity is counted, which stays true at
  25% and 50%.
- **Architecture impact (ARCH-01): none.** The calculation runs inside the existing Android app
  from existing Health Connect read types and existing local stores (DataStore target history
  and About me). No new service, store, dependency, trust boundary or server flow; the diagram's
  phone and Health Connect boxes already cover it. The calculation belongs in `core/` as pure
  Kotlin so it is tested on the JVM.
- **Play impact.** No new permission and no new Data safety data type: on-device processing is
  not "collected" (PL-16), and the calorie target already reaches Claude in the profile block.
  The Health Connect permissions declaration text (HX-04, PL-19) should name the automatic
  calorie goal as a use of weight, height, steps and active calories. Operator steps are in
  [operator-checklist.md](operator-checklist.md) item 21.

## Acceptance (tester, black box)

1. Fresh install, finish onboarding allowing Health Connect, leave Profile empty: the Dashboard
   calories card shows **Add your details**; Daily targets shows Automatic selected and rows for
   birth year, sex, weight and height.
2. Enter E1's details (birth year giving age 30, male, 75.0 kg, 175 cm, Lose weight) with a fake
   Health Connect source holding 400 active kcal on each of the last 7 completed days: Today
   shows "of 1,940 kcal" and **Auto**; the sheet lists 2,040, −200, +100 and adds up.
3. Repeat for E2 to E12 and M1 to M7 and compare with the tables. E4 shows 3,050 with "Capped
   at 500 kcal"; E2 and E12 show "Half of your ..." on the activity sub-line.
3a. With E1's details and activity, change the goal to **Maintain weight** and save: today's goal
   changes at once from 1,940 to 2,240 (2,040, 0, +200), and the activity sub-line changes from
   "A quarter of your 400 kcal ..." to "Half of your 400 kcal ...". The same details with no goal
   set give 2,240 too (E12).
4. Add a 2,000 active kcal record for today: today's goal does not change; tomorrow's does.
5. Save a new Profile weight of 80.0 kg today: the goal changes at once and the Last 7 days
   Daily values for today shows the new number "(automatic)"; yesterday keeps its own.
6. Switch to Fixed with no earlier Fixed number: the field shows today's automatic goal; save
   2,100: Dashboard shows 2,100 without **Auto**; no Health Connect reads happen for the goal.
7. Upgrade a build with a 2,000 kcal target set: it stays Fixed at 2,000. Upgrade one with no
   calorie target: it becomes Automatic.
8. With weight sharing for Claude off and weight from Health Connect, start a chat: the request's
   profile block has no calorie target line. Turn weight sharing on: the line reads "Daily
   calorie target: 1940 kcal (automatic estimate for today)" (plain digits, as the Fixed line,
   so the prompt does not depend on the phone's number format).
9. Back up, reinstall, restore: mode, weight, height and per-date markers return; permissions
   are asked again only when Automatic is chosen or by onboarding.
10. TalkBack and 200% font: the mode control, **Auto** button, each breakdown line and the
    estimate wording are read in order and nothing is cut off.
</content>
</invoke>
