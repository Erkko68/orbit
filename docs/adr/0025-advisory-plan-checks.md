# ADR 0025: Plan consistency warnings are advisory domain calculations

- Status: Proposed
- Date: 2026-12-11
- Issue: #86

## Context

Structural validation cannot tell whether two valid tasks duplicate one another or a plan assigns much more work
to one member. The review board and manual item editors need the same deterministic scheduling checks, offline,
without asking the model or saving a second result. The estimate uses Monday-Sunday weeks and an overload threshold
of at least twice the other members' average, with a gap of at least an hour of effort (three points before [ADR 0029](0029-effort-as-time.md)).

## Decision

`checkPlan` and `scheduleWarnings` are pure domain functions. Their results are advisory, attached to the relevant
proposal or manual editor. They neither write nor disable confirmation. Existing structural validation still rejects
invalid data: an advisory does not make a malformed item valid.

- Compare the board's current proposals, including those not yet accepted, with existing open items. A removed
  proposal contributes only if the user explicitly accepts it again. Completed items do not contribute.
- Duplicate means the same title after trimming, collapsing whitespace and lowercasing, the same full Schedule
  and the same recurrence. Assignees, description and effort do not distinguish duplicates. Undated matches count.
- Each proposed deadline selects its calendar week (Monday-Sunday). Estimate all open work and current proposals
  in those weeks, including recurring deadlines, once per occurrence on its deadline. A window is counted on its
  last day, never on every day it overlaps. This is a bounded estimate, not an infinite forecast of a recurrence.
- Count only explicit effort minutes, divided equally among explicit current assignees. Missing effort,
  undated tasks, anyone and unassigned tasks add no guessed effort. Rotation estimates retain today's current
  assignee without predicting future turns, as Calendar's projections do. Departed members are excluded. Compare
  each member with all other current members, zero work included. A one-member space has no overload comparison.
- A rotation warns when every participant still in the space is away on its deadline. It leaves `nextTurn`'s
  fallback unchanged. A negative reminder advance warns; intentional hourly/daily repetitions after the deadline
  remain valid (#101). Absence data is local and can be stale offline.
- The board reads members and existing items through `asLoad` with retry. It explicitly reports checks that could
  not run, while retaining the proposal and its acceptance. Loading/failure do not block confirmation. A new space
  uses its prospective owner and never queries items under an empty space id.

## Alternatives considered

- Model-generated checks: inconsistent, network-dependent and unable to cover manual edits.
- Blocking confirmation: turns a useful estimate into a product constraint the issue does not request.
- Reusing the 30-day fairness indicator: it measures completed contributions, not planned weekly work.
- Guessing effort or simulating future turns: misleading precision and a separate scheduling feature.

## Consequences

There are no stored fields, rules, new dependencies or backend changes. The estimate can flag a rotation's current
member even if future turns will share its work; it is an invitation to review, not a claim about actual future
contributions. Recurrences beyond the weeks selected by the proposals' initial deadlines are not forecast. Warnings
recompute from the current local snapshot and may change after a sync. Unit, ViewModel and UI tests cover boundaries,
reactive updates, failures/retry and nonblocking confirmation; screenshot evidence and device checks stay separate.
