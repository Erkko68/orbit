# ADR 0025: An assignment made by someone else is accepted or declined by its assignee

- Status: Proposed
- Date: 2026-12-11
- Issue: #91

## Context

A member can give an item to another member (#34, #90 notifies them). Until now the item was theirs the moment it was written: nothing told whoever assigned it whether the other person had seen it, wanted it or could not do it. #91 adds a reply.

What the item does not know yet is who assigned it. `modules.assignment` holds only who has it, and every member with `plan` may rewrite the whole module (ADR 0022). A reply also has to survive the rules: only the assignee may write it, and a member without `plan` still has to be able to give it, since declining is not planning.

## Decision

**`modules.assignment` gains three optional fields: `assignedBy`, `acceptedBy` and `declinedBy`. The app stamps `assignedBy`; the assignee writes the reply; the rules let only the assignee do so.**

| Field | Type | Meaning |
|---|---|---|
| `assignedBy` | uid | Who wrote the assignment. Stamped by the repository whenever a write adds an assignee. Absent on items from before this ADR, which never ask for acceptance. |
| `acceptedBy` | array of uid | The assignees who accepted. A write of the assignment keeps the replies of those who still have the item and drops the rest. A rotation's turn passing changes only `assigneeIds`, so an old entry may stay: a rotation never asks for a reply, so it is ignored. |
| `declinedBy` | array of uid | Who declined a `member` assignment and has not been given the item again. Shown on the item. Cleared for a member when someone assigns it to them again. |

- **Who is asked.** A member has a reply pending when the item is a `member` assignment that names them, `assignedBy` is someone else, and they are not in `acceptedBy`. Assigning yourself asks for nothing. The item shows **Accept** and **Decline** to them, in the item and from the assignment notice (#90).
- **Accepting** adds the caller to `acceptedBy`.
- **Declining a `member` assignment** removes the caller from `assigneeIds` and `acceptedBy` and adds them to `declinedBy`, with field operations (`arrayRemove`, `arrayUnion`) so that a reply another member wrote a moment ago is not erased, and, when no one is left, turns the module into `anyone`, which keeps `declinedBy` so the item still says who declined. Nobody is left holding an item they refused.
- **A rotation asks for no acceptance**: a turn that comes round is not an assignment someone made, and asking each time would turn every recurring chore into a notice. The member whose turn it is may **decline**: the turn passes to the next member in the order who is not away (`nextTurn`, ADR 0015), and nothing is recorded: the turn moves on, and `declinedBy` would only go stale. A rotation of only two members passes it to the other one, and when nobody else can take it the decline is refused. The write is the narrow one a completion already makes (`assigneeIds` only), so the rules need nothing new for it (`passesTurn`, ADR 0022).
- **`anyone` needs no reply.** There is no assignee.
- **The assigner is told.** A decline goes through the same push as an assignment (ADR 0019): the envelope gains `declinedTo`, the uid of `assignedBy`. The server validates it like `assignedIds` and removes the actor. Only a decline sends one; an acceptance is only shown on the item.
- **Rules.** The only members who write the reply are the assignees:
  - `acceptedBy` may gain only the caller, and only if they are an assignee; it may lose anyone (a reassignment).
  - `assignedBy`, when it changes, becomes the caller.
  - `declinedBy` may gain only the caller.
  - A member without `plan` may reply on an item that is theirs, even though the write changes the `assignment` module: `respondsToAssignment` allows exactly the accept and decline writes above, comparing whole sets so that only the caller's own entries change, like `passesTurn` does for a rotation.
- **Undoing a delete** writes the item as a new one: the stored replies are dropped and `assignedBy` becomes whoever undoes it, as the create rule requires.
- **A finished item** shows no Accept or Decline.

## Alternatives considered

- **Fields on the item, outside the module.** Easier for the rules, but the reply belongs to the assignment and has to go away with it. Removing the module would leave a stale `acceptedBy` behind.
- **A subcollection of replies.** One document per reply makes each write independent, but a screen would read two places to draw one row, and the rules would have to compare two documents. Replies are at most a few uids.
- **Asking acceptance for rotations too.** It makes a rotation's turn ask a question at every round, and a family's chores should not need to be accepted each week.
- **Declining only flags the item and keeps the assignee.** The issue says declining clears it, and an item held by someone who said no gives wrong "mine" filters and reminders.

## Consequences

- Items written before this ADR have no `assignedBy`, so they never show Accept or Decline.
- A repository write that replaces the assignment reads the item's current record from the cache to carry it over, so it keeps working offline, as any narrow write.
- `assignedBy` is one uid for the whole module, not one per assignee. If one member adds another to an item a third member had given themselves, the first becomes `assignedBy` and the third is asked to accept it. A per-assignee map would avoid that, and was left out for the size it adds to every write.
- Rules cannot tell a real reassignment from a forged `assignedBy` that names the caller, but the caller is who the field is stamped with: it can only name themselves.
- An older app build reads the module without the new fields and ignores them. Its writes of the whole module drop the replies, and the assignee is asked again.
- The server and the app need the new envelope field, as for #90: deploy the server first.
