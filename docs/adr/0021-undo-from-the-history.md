# ADR 0021: Undo is the opposite write, offered while nothing changed its target after the entry

- Status: Proposed
- Date: 2026-12-01
- Issue: #84

## Context

The activity history (#83, [ADR 0018](0018-activity-history.md)) keeps, for every edit and delete, the previous value of each field it changed, and gives an assistant confirmation one `planId`. Undo (#84) uses that record: a member undoes a recent change, and a whole assistant setup can be undone within 24 hours.

Three things limit it. Item and expense writes are narrow and merge between phones ([ADR 0002](0002-firestore-data-model.md)), so putting an old value back can overwrite what someone did after. The rules already say who may create and delete: a new item or expense is `createdBy` the caller, an item starts `open`, and only the creator or a manager deletes. And `completions` is append-only, so a completion cannot be taken back, only a reopening added.

## Decision

**An undo is the opposite write, plus an entry of its own, in one batch.** A creation is deleted, a deletion made again, an edit (or the roll-forward of a recurring completion) put back field by field, and a plain completion reopened with the existing reopen. The entry the undo writes keeps the values it replaced, so an undo can itself be undone while it is recent.

- **"Still as the entry left it" means no later entry about the same item or expense.** It is stricter than the field-level merge on purpose: two edits of different fields still block the older one. A pure use case (`undoOf`) decides from the history alone, so the screen shows the reason (too old, changed since, not allowed, nothing kept) without reading the target. The repository checks it again from the cache before writing.
- **24 hours.** The window is `UndoWindow`. The history keeps 30 days; the window only decides what is offered.
- **A deleted thing comes back as the one who undoes it.** The rules require `createdBy == caller` and `open` on create, so an item deleted while done returns open, with the same title, description and modules but no completion, and an expense returns with the same split but the undoer as creator. Settlements can only be created by their payer, so undoing a settlement someone else deleted is refused by the rules and shows as a failed undo.
- **Undoing a creation is a delete, so the rules' delete rule applies**: the creator or a manager. The use case checks it first so the button is not offered in vain.
- **A whole assistant plan is all or nothing.** It is offered on one row, after a confirmation dialog, only when every entry with its `planId` can be undone, and written as one batch.
- **A recurring completion is put back by restoring the schedule and the turn it moved** (`changes` of that entry). Its completion document and the expense it charged stay: `completions` is append-only and the charge is its own entry, which can be undone separately.
- **A reopening offers nothing**: it is the way back from a completion.
- **Mostly not pushed.** Reopening a plain completion goes through `ItemRepository.reopen`, so it is pushed as any reopening ([ADR 0019](0019-item-changes-pushed-through-fcm-topics.md)). The other undos are not: other phones catch up when they open the app, as after a change made offline.

## Alternatives considered

- **Field-level undo that only blocks when the same field changed.** It allows more, but needs the history to compare per field and a rule for modules written as a whole; the stricter rule is simple to explain and cannot overwrite anyone.
- **A `undoes` field on the new entry.** It would let the screen say "undid". It needs a rules and schema change, and the opposite action already reads well ("You deleted…", "You added…").
- **Restoring the original creator and status on recreate.** The rules forbid it, and loosening them would let anyone forge a creator.

## Consequences

- No new field or rule: the entries written by #83 are enough, and the rules tests do not change.
- An undo reads the cache, so it needs the screen's listeners to have loaded the target and the history; an entry whose target is not cached fails and is flagged.
- Undoing a recurring completion can leave the occurrence's effort already credited; the completions are not touched. It also does not restore `costExpenseId` and `effortRecorded`, which the roll-forward cleared, so completing the occurrence again charges its cost again.
- Undoing the creation of an expense a completion charged leaves the item's `costExpenseId` pointing at the deleted expense, so completing it again does not charge.
- "Nothing changed after" is judged against the history this phone has. A change by another member that has not reached it yet (or is queued offline on theirs) is not seen, and the undo can overwrite it. The rules cannot check it either: the entry the undo writes is allowed regardless.
- The 24 hours and the role are checked when the screen state is computed, not again when writing, so a button offered at 23:59 can still be used a moment later.
- Undoing a plan that created a new space deletes its items, not the space or the owner's member document.
- A batch is limited in the documents the rules read. The entry of each item adds one, so a very large plan may fail to undo; it fails whole and is flagged. Not yet tried in the emulator with 15 to 20 items.
- A recreated item takes only the modules this build reads, and not `completedBy`, `costExpenseId` or `effortRecorded`.
