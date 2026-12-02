# ADR 0022: The owner and admins decide what members may do

- Status: Proposed
- Date: 2026-12-01
- Issue: #331

## Context

Until now every member could do anything with items and expenses, and roles only decided who runs the space ([ADR 0009](0009-only-the-owner-changes-roles.md)). Flatmates want exactly that. A family or a club does not: one person plans, and the others do their part. A child should tick off their chores and add their own reminders, not move their sister's chores, give theirs away or add expenses.

Roles already say who plans: a partner becomes an admin and the children stay members. What is missing is what a plain member may do, and that differs per group, not per person.

## Decision

**A space holds a `permissions` map of three switches that the owner and admins set for its members. The owner and admins always have all three. A missing key is its default, and the defaults are the behaviour before this ADR, so no space changes until someone turns a switch.**

| Key | Default | Off, a plain member… |
|---|---|---|
| `plan` | on | creates and edits only items they created, given to no one or to themselves alone. On anyone else's item they only *do* it, when it is theirs or no one's: complete or reopen it, tick its checklist and add to it. Completing still rolls a recurring item forward, passes a rotation's turn and charges its cost. |
| `expenses` | on | adds and edits no expense, and plans no cost on an item, which is an expense to come. They still record a settlement they paid, and completing an item still charges its cost. |
| `invite` | off | (the default) does not invite. On, members create, see and revoke the space's invitations too. |

- Deleting keeps its rule: your own item or expense, or any as an owner or admin. Undoing a mistake is #84's job, not a switch.
- One domain function says what a member may do: `Permissions.forRole(role)` in `domain/model/Permissions.kt` gives everything to the owner and admins, the space's switches to a member and nothing to someone outside. `Item.editableBy` and `Item.doableBy` apply it to one item. Screens read the result through `can…` properties of their `UiState`, never through roles.
- `firestore.rules` enforces the same table, reading the space document the rules already read for `isMember`. The settings write the whole map, and the rules accept only the three keys with boolean values.
- The assistant drafts plans for everyone, so it is offered only to who may plan. A member without `plan` adds items by hand.

## Alternatives considered

- **Five switches: create items, edit and delete others' items, assign others, add expenses, invite** (the issue as planned). Creating, editing others' items and assigning others are one decision in practice: most of their eight combinations mean nothing ("may assign others, may not create"). And "edit and delete" had no default that kept today's behaviour, where members edit but do not delete others' items.
- **Permissions per member.** Roles already separate who plans from who does; a per-member table is more to set and more to read for the same families. The child profile (#109) can still become a per-member override with the same keys if a group needs one.
- **Presets ("everyone plans" / "admins plan").** Hides that expenses and invitations are separate questions: flatmates who plan together may still want only one of them inviting.

## Consequences

- No migration: a space without `permissions` reads as the defaults, in the app and in the rules.
- Rules cannot iterate a map, so on an item a member may only do, they check that no checklist entry disappears but not that an entry's text stayed the same. The app never offers that edit, and the history (ADR 0018) shows who made it.
- A member who loses `plan` keeps editing items they created, and anything they already assigned to others stays as it is until an owner or admin changes it.
- Invitations a member made stay valid after `invite` is turned off, until they expire or an owner or admin revokes them.
