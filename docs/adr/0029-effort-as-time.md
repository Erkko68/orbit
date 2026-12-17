# ADR 0029: Effort is the time an item takes

- Status: Proposed
- Date: 2026-12-17
- Issue: #51

## Context

Effort was a score from 1 to 5 points (ADR 0016). Nobody knows what "3 points" means until they read the scale,
two people score the same chore differently, and a fairness share of "8 of 20 points" says little. Groups already
think about chores in time ("the bathroom takes 45 minutes"), and the item form already has a time wheel for its
duration.

## Decision

- `modules.effort` holds `minutes`, an integer from 1 to 6039 (99 h 99 min, the most the time wheel holds). Each
  completion snapshots it as `effortMinutes`. Everything else in ADR 0016 stands: credited once per occurrence,
  snapshots never rewritten, fairness from the last 30 days of current members.
- The effort sheet is the time wheel, as for the duration. It opens on the item's effort, else on its duration,
  else on nothing, and saves only a time above zero.
- Fairness and the member page show time ("1 h 30 min of 6 h"), with the same rounded percentages.
- The advisory plan check (ADR 0025) flags a member with twice the others' average and at least an hour more.
- The assistant proposes `{"minutes": n}`: the prompts became `plan.v5` and `adjust.v3`, and `item.v1.json` was
  edited in place, as the app and the server ship together.
- No legacy reading: the data that existed with `points` is converted to minutes once, and the app reads only
  `minutes`.

## Alternatives considered

- **Keep points, label them with times** ("3 · about an hour"): still a scale to learn, and two items of 50 and 70
  minutes would score the same.
- **Use the item's duration as its effort**: a duration is how long it occupies the calendar (a 3-day trip), not
  the work in it, and many tasks have effort but no duration.

## Consequences

- Time is not unpleasantness: ten minutes of cleaning the toilet count less than thirty of watering plants. The
  group can round an unpleasant chore up.
- Fair rotation (ADR 0015) weighs minutes the same way it weighed points.
