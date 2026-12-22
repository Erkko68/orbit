# ADR 0029: Effort is the time an item takes

- Status: Proposed
- Date: 2026-12-17
- Issue: #51

## Context

Effort was a score from 1 to 5 points (ADR 0016). Nobody knows what "3 points" means until they read the scale,
two people score the same chore differently, and a fairness share of "8 of 20 points" says little. Groups already
think about chores in time ("the bathroom takes 45 minutes"), and the item form already had a time wheel for its
duration ("How long it takes" in the schedule).

## Decision

- `modules.effort` holds `minutes`, an integer from 1 to 6039 (99 h 99 min, the most the time wheel holds). Each
  completion snapshots it as `effortMinutes`. Everything else in ADR 0016 stands: credited once per occurrence,
  snapshots never rewritten, fairness from the last 30 days of current members.
- Effort replaces the schedule's duration: `modules.schedule.durationMinutes` is gone, and "How long it takes" is the
  item's effort alone. The effort sheet is the time wheel. It opens on the item's effort, else on nothing, and saves
  only a time above zero.
- The time a window spans is its `date` to `endDate`, so nothing else needs a duration.
- Fairness and the member page show time ("1 h 30 min of 6 h"), with the same rounded percentages.
- The advisory plan check (ADR 0025) flags a member with twice the others' average and at least an hour more.
- The assistant proposes `{"minutes": n}` and no duration: the prompts became `plan.v6` and `adjust.v4`, and
  `item.v1.json` was edited in place, as the app and the server ship together.
- No legacy reading: the data that existed with `points` is converted to minutes once, and the app reads only
  `minutes`.

## Alternatives considered

- **Keep points, label them with times** ("3 · about an hour"): still a scale to learn, and two items of 50 and 70
  minutes would score the same.
- **Keep a duration beside the effort**: a duration would be how long it occupies the calendar (a 3-day trip), not
  the work in it. But a window already says that, and two time wheels on one item ask nearly the same question.

## Consequences

- Time is not unpleasantness: ten minutes of cleaning the toilet count less than thirty of watering plants. The
  group can round an unpleasant chore up.
- Fair rotation (ADR 0015) weighs minutes the same way it weighed points.
- Items that stored a `durationMinutes` keep it until their schedule is next saved; the app ignores it. ADR 0011's
  "the duration moves with the date" no longer applies.
