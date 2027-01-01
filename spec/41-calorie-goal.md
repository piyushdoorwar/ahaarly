# 41 Automatic daily calorie goal

Status: Approved. The activity credit of 2027-01-01 (CG-07 shares and caps, the CG-14 sub-lines, CG-09c, Terms section 6)
is approved and built 2027-01-01 in the app, the preview, the Terms and the backend's voucher Terms version (device acceptance and deployment pending); it ships in the next release. The operator approved the Terms section 6 wording 2027-01-01 (CG-Q4). CG-29 (a line of care for a very low Fixed goal) approved 2026-12-25, built in the app and preview 2026-12-27. CG-23..CG-28 (Weight and Height show the Health Connect reading) approved 2026-12-22, built
2026-12-22 in the app and the preview (JVM and preview tests passed; device acceptance pending;
shipped in v0.27.0). One shared Automatic or Fixed choice (CG-11, CG-12), row breakdown (CG-14) and no
Dashboard Auto button (CG-16) built 2026-12-23. CG-01..CG-22 approved 2026-12-21. Android app Built 2026-12-21 for CG-01..CG-21 (JVM tests and CI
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
   figure alone: **50% for goal lose, 100% for maintain, 110% for gain** (item 7). With steps
   only, steps are converted to calories by body weight and the same share applies.
3. The credit adds at most **500 kcal for lose, 1,000 kcal for maintain and 1,100 kcal for
   gain** (item 7).
4. A manual Fixed goal stays available.
5. The app and the Terms say the number is an estimate.
6. Everything is computed on the phone.
7. Changed 2027-01-01. **Lose** takes 50% of the average up to 500 kcal, **maintain** (and an
   unset goal, CG-01) 100% up to 1,000, **gain** 110% up to 1,100. The shares and caps apply
   only to the activity credit; item 1 is unchanged. Why: at maintain, adding only half of what
   I burn would make me lose weight; with +10% on the base and 110% of activity, a gain goal is
   10% above both. The operator accepted that the 1.2 factor already covers some everyday
   movement, so 100% counts a little of it twice, and that wearables overstate burn (15% to
   48%, MacroFactor below), so some people may gain slowly on maintain; a Fixed goal remains
   available. (Before: 25% up to 250 kcal for lose and 50% up to 500 for maintain and gain,
   2026-12-21; at first 25% up to 250 for every goal.)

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
  day from completed days (CG-08), one activity source per day (CG-06), a capped share of the
  average that follows the goal (half for lose, all of it for maintain, 110% for gain, so people
  who want to keep or gain weight are not under-fed) (CG-07), and a visible breakdown (CG-14).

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
  completed food days before today (DC-03, the phone's current zone, whole days as DH-05a):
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
  in force for the food day (CG-01). With fewer than 3 days, `credit = 0`. Today is never in the
  average.

  | Goal | Share | Cap | The cap is reached from an average of |
  |---|---|---|---|
  | lose | 0.50 | 500 | 990 (495 becomes 500) |
  | maintain, or not set | 1.00 | 1,000 | 995 (995 becomes 1,000) |
  | gain | 1.10 | 1,100 | 995.46 (1.10 × 996 = 1,095.6 becomes 1,100; 1.10 × 995 = 1,094.5 becomes 1,090) |

  The average is not rounded before it is multiplied, the product is exact decimal arithmetic,
  and `round10` (CG-03) is applied to the product, halves up. Saving a different goal changes
  the share and the cap at once, with the goal adjustment (CG-09). *(test: averages just below,
  at and above the cap point: lose 989, 990, 1,020 give 490, 500, 500; maintain and unset 994,
  995, 1,020 give 990, 1,000, 1,000; gain 995, 996, 1,020 give 1,090, 1,100, 1,100; gain 950
  gives 1,050, a half rounded up)*
- CG-08 **Today's goal.** `goal = planned + credit`, a multiple of 10. *(test)*

### Worked examples *(test: each row is a unit test vector, and the UI preview fixtures use the same numbers)*

| # | Inputs | Activity, last 7 completed days | Maintenance | Goal adj. | Floor | Credit | **Goal** |
|---|---|---|---|---|---|---|---|
| E1 | male, 30, 75 kg, 175 cm, lose | 400 active kcal every day | resting 1,698.75 × 1.2 = 2,038.5 → 2,040 | −200 | no | 0.50 × 400 = 200 | **2,040** |
| E2 | female, 35, 60 kg, 160 cm, maintain | steps only, 8,000 every day | resting 1,264 × 1.2 = 1,516.8 → 1,520 | 0 | no | 8,000 × 60 ÷ 3,000 = 160; 1.00 × 160 = 160 | **1,680** |
| E3 | female, 70, 45 kg, 150 cm, lose | steps only, 2,000 every day | resting 876.5 × 1.2 = 1,051.8 → 1,050 | −110 (940) | raised to 1,200 (+260) | 2,000 × 45 ÷ 3,000 = 30; 0.50 × 30 = 15 → 20 | **1,220** |
| E4 | male, 25, 90 kg, 185 cm, gain | 1,200 active kcal every day | resting 1,936.25 × 1.2 = 2,323.5 → 2,320 | +230 | no | 1.10 × 1,200 = 1,320, capped at 1,100 | **3,650** (2,550 + 1,100) |
| E5 | as E1 | 600 active kcal on 2 days, nothing on 5 | 2,040 | −200 | no | 2 of 7 days: 0 | **1,840** |
| E6 | as E1 | day 1: 500 active; day 2: 300 active and 12,000 steps; day 3: 9,000 steps; day 4: 6,000 steps; days 5-6: nothing; day 7: active 0 | 2,040 | −200 | no | values 500, 300, 225, 150 (day 2 uses active only; day 7 is no data); mean 293.75; 0.50 × 293.75 = 146.875 → 150 | **1,990** |
| E7 | male, 30, 75 kg, 175 cm, goal not set | no Health Connect access | 2,040 | 0 (maintain) | no | 0 | **2,040** |
| E8 | female, 40, 70 kg, 165 cm, lose | none | resting 1,370.25 × 1.2 = 1,644.3 → 1,640 | −160 | no | 0 | **1,480** |
| E9 | male, 60, 55 kg, 160 cm, lose | 300 active kcal every day | resting 1,255 × 1.2 = 1,506 → 1,510 | −150 (1,360) | raised to 1,500 (+140) | 0.50 × 300 = 150 | **1,650** |
| E10 | as E1, maintain | 1,200 active kcal every day | 2,040 | 0 | no | 1.00 × 1,200 = 1,200, capped at 1,000 | **3,040** |
| E11 | female, 28, 55 kg, 162 cm, gain | 700, 500, 650 and 550 active kcal on 4 days, nothing on 3 | resting 1,261.5 × 1.2 = 1,513.8 → 1,510 | +150 | no | 4 of 7 days; mean 600; 1.10 × 600 = 660 (below the cap) | **2,320** |
| E12 | as E1, goal not set | 400 active kcal every day | 2,040 | 0 (maintain) | no | 1.00 × 400 = 400 (maintain share, CG-01) | **2,440** |

Rows E1, E3, E5, E6, E8 and E9 are goal lose (50% up to 500 kcal); E2, E10 and E12 are
maintain or unset (100% up to 1,000); E4 and E11 are gain (110% up to 1,100); E7 has no
activity. E1 and E12 differ only in the goal: the same 400 kcal average gives +200 to lose and
+400 to an unset (maintain) goal.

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
  foreground after the food day starts (00:00, DC-03) and is stored in target history (DH-09) for that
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
- CG-09c **The new shares apply on the day the update arrives** (**Default**). If the goal
  already stored for the current food day was worked out with the earlier shares, the first time
  the updated app is in the foreground it works today's goal out once more, with a fresh read,
  and stores it for today. It does this once. The Dashboard, Daily targets, the Claude line
  (CG-18) and the meal planner then show the same new number. **Earlier dates are never
  changed**, in target history or on screen, including days the app was not opened (CG-09b).
  If a read fails or no goal can be worked out at that moment, today's stored goal stays, and
  it is tried again after the next successful read that day. Fixed goals and the protein
  target are not affected. No message or prompt is shown. **Default** reason: holding the old
  number until tomorrow would leave Daily targets (which works from the values on screen,
  CG-13) showing a different number from the Dashboard. *(test: yesterday 1,940 and today
  1,940 stored by the old rule for E1: after the update today is 2,040 and yesterday stays
  1,940; a second foreground changes nothing; a failed read leaves 1,940)*
- CG-10 **Missing inputs.** Without birth year, sex, or a usable weight or height (CG-02), or
  with an age outside 18 to 100, there is no automatic goal for the day and none is recorded.
  The Dashboard calories card shows **Add your details** in place of **Set target** (PR-19),
  opening Daily targets, which lists what is missing (CG-13). Activity data is never required.
  **Default:** no guessed sex or average formula, because the two equations differ by 166 kcal
  of resting energy, and Profile already offers both values. *(test)*

## Choosing Automatic or Fixed

- CG-11 **The mode.** **Profile > Daily targets** (PR-17) has one choice at the top of the page,
  **Automatic** or **Fixed** (a two-option segmented control, each option a 48dp target, the
  selected one announced by TalkBack as "Calories and protein"). It covers calories and protein
  together (PT-12). Fixed shows the existing **Calories per day** and **Protein per day** fields
  and validation. The mode is part of the shared Profile draft and is saved by **Save changes**
  (PR-18). Fluids and steps targets are unchanged and stay typed. Calories and protein are no
  longer a side-by-side pair (PR-13); each takes the full width. *(test)*
- CG-12 **Defaults.** **Automatic** is the default wherever it can work. A user has chosen when
  the stored calorie and protein modes are both present and the same; that choice is kept.
  Otherwise (nothing chosen, or the two differ) the app uses **Fixed** if a calorie or protein
  number is typed and **Automatic** if neither is, and, as soon as both automatic targets can be
  worked out (Profile details and Health Connect readings together), it switches to
  **Automatic** by itself and stores that choice. A new install therefore starts Automatic.
  Typed numbers are kept. No prompt. Switching Automatic to Fixed fills each field with its
  last Fixed number if there is one, otherwise today's automatic value, or leaves it empty when
  there is neither; the values stay editable.
  *(test)*
- CG-13 **The Automatic section.** With Automatic selected, Daily targets shows, as plain
  read-only text (PR-13 convention), a summary card and, behind one button, the working. The
  card reads "Today's goal", the number large ("1,940 kcal") with no support line under it (UC-34; before 2026-12-30 it read "Worked out from
  your profile and recent activity".) Under it is an info-icon button **How it is worked out**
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

- CG-14 **Breakdown.** Laid out as rows with dividers, the name on the left and the calories on
  the right, any explanation below in small text; "From:" is a footnote (2026-12-23). The lines on Daily targets (inside the collapsed working, CG-13), each a whole
  number of kcal, adding up exactly to the goal:
  1. "Everyday needs 2,040 kcal" (maintenance, CG-03)
  2. "Goal: lose weight −200 kcal", "Goal: gain weight +230 kcal" or "Goal: maintain weight 0 kcal"
     ("Goal not set, so maintaining 0 kcal" when unset)
  3. Only when the floor applied: "Raised to the 1,200 kcal minimum +260 kcal"
  4. "Recent activity +200 kcal" (E1) with a sub-line that names the share for the goal:
     - lose: "Half of your 400 kcal daily average of active calories over 7 of the last 7 days"
       (+200 kcal);
     - maintain or goal not set: "All of your 400 kcal daily average of active calories over 7
       of the last 7 days" (E12, +400 kcal);
     - gain: "110% of your 600 kcal daily average of active calories over 4 of the last 7
       days" (E11, +660 kcal).
     Steps and mixed days keep their wording ("of steps, as calories", "from active calories
     and steps"). A second sub-line shows when the rounded share is more than the cap, not when
     it equals it: "Capped at 500 kcal" for lose, "Capped at 1,000 kcal" for maintain or unset
     (E10), "Capped at 1,100 kcal" for gain (E4). With fewer than 3 days: "Not enough activity
     data in the last 7 days (2 of 7 days)" with 0 kcal
  5. "From: 30 years, male, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)". When the
     weight used is more than 30 days old, a line "Weighed more than a month ago. A newer weight
     gives a better estimate." (**Default** 30 days.)
  Wording is neutral: never "earned", "burn it off", "cheat" or similar; activity is described,
  not rewarded (DH-02, MP-30). Signs are spoken as "minus" and "plus" by TalkBack; each line is
  one focusable item; large text wraps without truncating numbers. *(test: lines sum to the
  goal for E1 to E12; the sub-line says "Half" for E1, "All" for E2 and E12 and "110%" for E11;
  E4 says "Capped at 1,100 kcal" and E10 "Capped at 1,000 kcal"; TalkBack reads "110%" as "110
  percent")*
- CG-29 **A very low Fixed goal gets a word of care** (approved 2026-12-25, built 2026-12-27). A Fixed
  goal may be anything from 500 kcal, and nothing is said when it is below what the Automatic
  goal would ever give. When it is below the CG-05 floor for the profile's sex (1,200 kcal when
  sex is not set), one line under the field reads "This is low for most adults. Check with a
  doctor or dietitian before eating this little." in `muted` with the info glyph. It never
  blocks Save, shows on Daily targets only, and is not sent to Claude. The Dashboard and
  Claude never praise a day for being under the goal. *(test: at, below and above each floor;
  Save stays on)* Terms and architecture impact: none.
- CG-15 **Estimate wording.** Under the breakdown (on Daily targets once the working is open,
  with the short note "An estimate, not medical advice." shown while it is closed): "An estimate from a
  standard formula and your recent activity. It is not medical or dietary advice. If you are
  pregnant or breastfeeding, have a medical condition, or are on a supervised diet, use a Fixed
  goal agreed with your doctor or dietitian." This is a health disclaimer, exempt from the copy
  diet (UC-22). *(test: the text is present)*
- CG-16 **Dashboard.** On Today, with Automatic on and a goal for today, the calories target
  line reads as now (DH-22, for example "of 1,940 kcal · 885 kcal left") and nothing after it.
  There is no **Auto** button or breakdown sheet on the Dashboard (2026-12-23): the working is in
  Daily targets, opened from the header (PR-19). The progress, remaining
  and over-target behaviour is unchanged. Last 7 days shows each day's recorded target as today
  (DH-03, DH-09); in **Daily values** a target that was automatic reads "1,940 kcal target
  (automatic)", so target history remembers per date whether the calorie target was automatic.
  The automatic goal changes no weekly insight (calories have no target-met count, DH-04; they
  show the weekly balance, DH-54). *(test)*
- CG-16a **Personal information fields.** **Weight (kg)** (one decimal, 30 to 250) and
  **Height (cm)** (whole or one decimal, 120 to 230), both optional, after Sex, with the helper
  "Used for the automatic calorie goal when Health Connect has no newer reading. Stays on this
  phone." The PR-16 Personal information summary does not show them. Invalid values use the
  existing field-reason pattern (LK-27). *(test)*
  Amended 2026-12-22 by CG-23..CG-27 (built 2026-12-22).

## Weight and Height show what Health Connect already has (approved and built 2026-12-22)

Today the fields of CG-16a stay blank when the goal is already using a Health Connect reading,
so the app seems to ask for something it knows. The user outcome: "If Ahaarly can read my
weight and height, I see them and need not type them; if they are wrong, I type over them."
These requirements amend CG-16a and CG-17. They also serve the automatic protein target
([44](44-protein-target.md)). Ships in v0.27.0.

**Feasibility: yes, no new permission.** `READ_WEIGHT` and `READ_HEIGHT` are already declared
and the app already reads the newest readings for CG-02 (CG-17). One platform limit applies:
without the history permission, which Ahaarly does not request (PL-Q7), an app can read other
apps' data only from **30 days before its first Health Connect permission grant** onward, and
a reinstall resets that date.
[Health Connect, read data](https://developer.android.com/health-and-fitness/health-connect/read-data)
So a height or weight recorded long before is not visible, the field stays blank, and the
user types it once. CG-02's "newest record the app can read" means exactly this (HC-Q1).

- CG-23 **What each field shows.** For Weight (kg) and Height (cm) separately, the field shows
  the value in force (CG-02) with its source and date under it:
  - Health Connect reading in force: the field holds "72.4" (unit suffix kg) and the line
    under it reads "From Health Connect, 18 Dec". Height is converted to cm, one decimal only
    when not zero. Weight always shows one decimal ("72.0"), in the field and in the lines under it.
  - Typed value in force: the field holds it, with "Entered by you, 15 Dec". When Health
    Connect also has an older usable reading that differs, a second line: "Health Connect has
    72.0 kg from 10 Dec. Your newer entry is used."
  - Neither: the field is empty.
  The year is added to a date outside the current year. The date is the reading's own day in
  the zone recorded with it, else the phone's zone. The helper under the pair is "Used for
  automatic targets. A value you type stays on this phone." TalkBack reads label, value, unit
  and source line as one field ("Weight, kilograms, 72.4, from Health Connect, 18 December"),
  and both lines wrap at 200% font. *(test)*
- CG-24 **A shown reading is not a typed value.** Only a number the user changes becomes a
  Profile value. If at Save the field holds the same number as the shown reading (compared at
  one decimal, whether untouched or retyped), nothing is stored for that field. A reading
  shown this way is never written to the Profile store, a draft that survives the visit,
  backup, Drive backup, the GA-02 profile sync, a Claude request or telemetry, and Save writes
  nothing to Health Connect. It does not by itself make Save changes active or raise the
  discard question (PR-18). *(test: open with a reading, change only the name, save: there is
  still no typed weight or height, and a later Health Connect reading replaces the one shown)*
- CG-25 **Typing over, newer wins, clearing.**
  - Focusing a field that shows a reading selects the whole value, so typing replaces it.
  - A saved typed value is dated at Save and is used until Health Connect has a reading dated
    after it; then the field and every calculation use the reading again. The typed value
    stays stored, hidden, and returns if that reading is no longer available.
  - Emptying a field that holds a typed value and saving removes the typed value. The field
    then shows the Health Connect reading if there is one, else it is empty. Before Save the
    line under the emptied field reads "Saving will use Health Connect: 72.4 kg, 18 Dec" or,
    with no reading, "Saving will remove your entry".
  - Emptying a field that shows a reading stores and removes nothing; the reading returns when
    the field loses focus.
  - A typed value outside 30 to 250 kg or 120 to 230 cm shows the existing field reason
    (LK-27) and is not saved.
  - Automatic sections on screen use the typed draft value at once (CG-13). *(test)*
- CG-26 **When there is no reading to show.** In each case the field behaves as an ordinary
  optional field holding any typed value, and the user can type.
  - **No permission** (never asked, refused or revoked): a **Read from Health Connect** button
    under the pair asks for the missing weight and height reads, under CG-27's condition.
    When Android no longer shows the request, it opens the app's Health Connect permissions.
    A refusal shows no error. One kind granted and not the other works per field.
  - **Health Connect unavailable** (HC-04): no button, no line.
  - **No record** visible: the field is empty, with no line.
  - **Out of range:** the newest in-range reading is shown (CG-02). If every visible reading is
    out of range and nothing is typed: "Health Connect's reading is outside 30 to 250 kg.
    Enter your weight." (height: 120 to 230 cm).
  - **Read failed:** "Couldn't read Health Connect." with **Retry**. A typed value still
    shows. No reading is cached from an earlier visit.
  - **Still reading:** the field is usable; a result that arrives after the user has started
    typing never replaces what they typed. Offline changes nothing, since the read is local.
  *(test)*
- CG-27 **When the page reads, and Fixed mode.** Weight and height are read, in the foreground,
  each time Personal information opens or the app returns to it, whenever that read permission
  is granted, **including when calories and protein are both Fixed**. **Default** reason: the
  user opened the page that asks for these values, the read is local and only for display,
  and a blank field would ask for something already known. It works out no target and writes
  no history. The CG-26 button, which asks for permission, appears only when calories or
  protein is Automatic; with both Fixed the app never asks. This narrows CG-17's "choosing
  Fixed does" stop the reads: Fixed still stops every read for working out that target.
  *(test: both Fixed with permission: the reading shows; both Fixed without permission: no
  button and no request)*
- CG-28 **Preview.** The browser UI preview shows invented fixtures for a Health Connect
  reading, a newer typed value over an older reading, clearing a typed value, no permission
  and a read failure. *(test)*

Impact of CG-23..CG-28. **Terms:** none beyond one Privacy Policy line in `site/privacy/`, in
the release that ships it, saying the Personal information page reads and shows your weight
and height from Health Connect on this phone when you have allowed it, also when targets are
Fixed. **Data safety:** no change (shown on the phone only). **Health Connect declaration:**
no new permission; the weight and height text should also say they are shown in Profile.
**Architecture (ARCH-01): none.**

Acceptance (tester): (1) with a reading of 72.4 kg on 18 Dec and nothing typed, the field
shows it with its source line; save without touching it and back up: the backup has no
weight. (2) Type 75 and save: "Entered by you" with today's date; add a later reading of 71:
the field shows 71. (3) Clear a typed value and save: the reading returns. (4) Refuse the
permission: empty field, button present only while a target is Automatic.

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
- CG-18 **What Claude receives.** *(Meal planning is an exception: 25 MP-10b.)* The HX-05 profile block keeps "Daily calorie target: N kcal"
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
  fields, the Dashboard target line and the Daily values marker, with invented
  fixtures for E1, E3 (floor), E4 (cap at 1,100 for gain), E5 (too few days) and M1 (missing sex), and the same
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
  adds a health-related output; see CG-Q1.
- **Terms impact of the 2027-01-01 activity credit (TM-04).** Section 6 says "only part of your
  recent activity is counted", which is no longer true for maintain or gain. It changes in the
  same release. Wording approved by the operator 2027-01-01, replacing that sentence: "Activity readings from phones and
  wearables can be inaccurate and often overstate what was burned. The automatic calorie goal
  adds a share of your recent average activity, up to a limit: half if your goal is to lose
  weight, all of it to maintain weight or with no goal set, and 110% to gain weight. A goal
  that relies on those readings can be too high or too low." "You decide whether to use them."
  stays. **Default:** material (CG-Q4): a new Terms version and "What changed" line. The "What
  changed" line is written (Terms version 1 January 2027); the TM-05 review before the tag is still to come. The Privacy Policy and the in-app privacy text state no
  share: no change. The CG-15 estimate wording stays.
- **Architecture impact of the 2027-01-01 change (ARCH-01): none.** The same calculation, reads
  and stores; CG-09c rewrites one day's entry in the existing target history.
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
   shows "of 2,040 kcal"; Daily targets lists 2,040, −200, +200 and adds up.
3. Repeat for E2 to E12 and M1 to M7 and compare with the tables. E4 shows 3,650 with "Capped
   at 1,100 kcal"; E10 shows 3,040 with "Capped at 1,000 kcal"; E2 and E12 show "All of your
   ..." and E11 "110% of your ..." on the activity sub-line.
3a. With E1's details and activity, change the goal to **Maintain weight** and save: today's goal
   changes at once from 2,040 to 2,440 (2,040, 0, +400), and the activity sub-line changes from
   "Half of your 400 kcal ..." to "All of your 400 kcal ...". The same details with no goal set
   give 2,440 too (E12). **Gain weight** gives 2,680 (2,040, +200, +440) with "110% of your 400
   kcal ...".
4. Add a 2,000 active kcal record for today: today's goal does not change; tomorrow's does.
5. Save a new Profile weight of 80.0 kg today: the goal changes at once and the Last 7 days
   Daily values for today shows the new number "(automatic)"; yesterday keeps its own.
6. Switch to Fixed with no earlier Fixed number: the field shows today's automatic goal; save
   2,100: Dashboard shows 2,100; no Health Connect reads happen for the goal.
7. Upgrade a build with a 2,000 kcal target typed and no mode chosen: it is Fixed at 2,000 until
   both automatic targets can be worked out, then Automatic, with 2,000 kept for Fixed (CG-12).
   With Fixed stored for both calories and protein it stays Fixed. Upgrade one with no typed
   target: it is Automatic.
8. With weight sharing for Claude off and weight from Health Connect, start a chat: the request's
   profile block has no calorie target line. Turn weight sharing on: the line reads "Daily
   calorie target: 2040 kcal (automatic estimate for today)" (plain digits, as the Fixed line,
   so the prompt does not depend on the phone's number format).
9. Back up, reinstall, restore: mode, weight, height and per-date markers return; permissions
   are asked again only when Automatic is chosen or by onboarding.
10. TalkBack and 200% font: the mode control, each breakdown line and the
    estimate wording are read in order and nothing is cut off.
11. Upgrade a released build that has E1 on Automatic, with yesterday and today both recorded
    at 1,940. Open the new build: today shows 2,040 on the Dashboard and in Daily targets;
    yesterday in Last 7 days Daily values still reads 1,940 (CG-09c).
