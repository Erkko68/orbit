# Architecture decision records

An ADR records one decision that shapes the code: the context, what was decided, what was rejected and what follows from it. The current state of things (the schema, the rules) lives in the reference pages; an ADR keeps the *why*.

| ADR | Decision | Status |
|---|---|---|
| [0001](0001-local-persistence.md) | Firestore's offline cache is the only local store: no local database | Accepted |
| [0002](0002-firestore-data-model.md) | The Firestore data model for users, spaces, memberships, items and invitations, and the roles | Accepted, `ownerId` superseded by 0004 |
| [0003](0003-balances-on-device.md) | Balances are derived on the device, in the domain, never stored | Accepted |
| [0004](0004-leaving-and-handing-over-a-space.md) | The space names its owner in `ownerId`; the owner hands over or deletes, never leaves | Accepted, who receives it narrowed by 0009 |
| [0005](0005-bottom-bar-inside-a-space.md) | Only a space has a bottom bar, and its title switches spaces | Accepted, destinations superseded by 0027 |
| [0006](0006-dictation-through-the-platform-recognisers.md) | Voice dictation uses each platform's own speech recogniser, not ML Kit | Accepted |
| [0007](0007-assistant-on-our-own-server.md) | The assistant runs on our own server in Docker, next to its model (Gemma 4) | Accepted, Gemini fallback dropped by #297, `cryptography` added by 0019 |
| [0007](0007-one-item.md) | There is one item, and it can have several people | Accepted |
| [0008](0008-summary-details-and-checklists.md) | An item has a summary and details, and a checklist finishes it | Accepted, two texts superseded by 0010 |
| [0009](0009-only-the-owner-changes-roles.md) | Only the owner changes roles, and the space goes only to an admin | Accepted |
| [0010](0010-standard-navigation-and-one-item-form.md) | Places are screens on the stack, and an item is one fixed form | Accepted |
| [0011](0011-a-recurring-item-rolls-forward.md) | Completing a recurring item rolls the same item forward, and the completion goes to the history | Accepted |
| [0012](0012-three-colours-and-a-flat-page.md) | Three colours on a flat page, and a space is told apart by its people | Accepted |
| [0013](0013-expense-allocation-intent.md) | Expense allocation intent is optional metadata beside authoritative cents | Proposed |
| [0014](0014-item-cost-per-occurrence.md) | An item's cost is a planned expense, added to the ledger once per occurrence | Proposed |
| [0015](0015-rotation-in-the-assignment.md) | A rotation is an assignment whose current turn is the one assignee | Proposed |
| [0016](0016-effort-per-occurrence.md) | Optional effort is credited once per occurrence; fairness uses recent snapshots and current members (in minutes since 0029) | Proposed |
| [0017](0017-monetisation-spike-revenuecat-and-admob.md) | RevenueCat and AdMob fit the stack; billing stays simulated until the team wants real stores | Proposed |
| [0018](0018-activity-history.md) | The activity history is an append-only collection written in the batch of each change | Proposed |
| [0019](0019-item-changes-pushed-through-fcm-topics.md) | Item changes are pushed through an FCM topic per space, by the assistant server | Proposed |
| [0020](0020-one-currency-per-space.md) | A space has one currency, and changing it converts nothing | Proposed |
| [0021](0021-undo-from-the-history.md) | Undo is the opposite write, offered while nothing changed its target after the entry | Proposed |
| [0022](0022-what-members-may-do.md) | The owner and admins decide what members may do | Proposed |
| [0023](0023-reminder-repeats-and-ios-queue.md) | Repeat after the deadline, keeping daily local time and a bounded iOS queue | Proposed |
| [0024](0024-receipt-lines-read-on-the-phone.md) | Receipt lines are read on the phone from the line geometry; a difference is a line to check | Proposed |
| [0025](0025-advisory-plan-checks.md) | Advisory plan checks, weekly effort thresholds and shared manual-editor warnings | Proposed |
| [0026](0026-assignment-acceptance.md) | An assignment made by someone else is accepted or declined by its assignee | Proposed |
| [0027](0027-calendar-and-tasks-in-one-and-the-assistant-as-a-chat.md) | Calendar and Tasks are one destination, and the assistant is a chat with its plan inside | Proposed |
| [0028](0028-shared-space-archive.md) | Archived spaces are read-only for all members | Proposed |
| [0029](0029-effort-as-time.md) | Effort is the time an item takes, in minutes on the time wheel | Proposed |
| [0030](0030-monetisation-plan.md) | Free, Plus and Home differ only in the assistant and the ads; monetisation waits in the backlog in a fixed order | Proposed |

## Writing one

Write an ADR when a choice is hard to undo, affects more than one feature, or keeps coming up in review. Number it after the last one and open it with:

```markdown
# ADR 000N: <the decision, as a statement>

- Status: Proposed | Accepted | Superseded by ADR 000M
- Date: YYYY-MM-DD
- Issue: #<issue>

## Context
What forces the decision, and what is already fixed.

## Decision
What we do, and why, in the terms the code uses.

## Alternatives considered
Each option with the reason it lost.

## Consequences
What becomes easier, harder or necessary because of it.
```

An accepted ADR is not rewritten to say something else. When a decision changes, a new ADR supersedes it and the old one's status links to the new one. Small corrections (a revised date, a renamed class) are fine.
