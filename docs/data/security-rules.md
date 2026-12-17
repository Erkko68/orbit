# Security rules and roles

Who may read and write what. [`firebase/firestore.rules`](../../firebase/firestore.rules) enforces it on the server, and the tests in [`firebase/tests/`](../../firebase/tests/), a file per collection, check every rule against the emulator. The app hides what the rules would refuse, but never relies on that.

## Roles

A space is shared, so its items are too: by default every member creates, edits and completes any item, the way flatmates share one shopping list. Roles guard what changes the space itself, and the owner and admins decide with three switches what plain members may do ([ADR 0022](../adr/0022-what-members-may-do.md)): the rows marked *switch* below.

| | Owner | Admin | Member |
|---|:---:|:---:|:---:|
| Read the space, its members and items | ✓ | ✓ | ✓ |
| Create, edit, move and assign any item | ✓ | ✓ | *switch* `plan`, on by default |
| Create and edit their own items, given to no one else | ✓ | ✓ | ✓ |
| Complete or reopen an item that is theirs or no one's, tick and add to its checklist | ✓ | ✓ | ✓ |
| Delete an item | any | any | only their own |
| Read the ledger | ✓ | ✓ | ✓ |
| Add and edit expenses, plan an item's cost | ✓ | ✓ | *switch* `expenses`, on by default |
| Record and correct a settlement they paid, charge a cost by completing its item | ✓ | ✓ | ✓ |
| Delete an expense | any | any | only their own |
| Edit the space (name, colour, currency, what members may do) | ✓ | ✓ | |
| Create, list and revoke invitations | ✓ | ✓ | *switch* `invite`, off by default |
| Change a role between member and admin (never the owner's, never to owner) | ✓ | | |
| Join with an invitation (#25) | anyone signed in who has a valid invitation, as a plain member | | |
| Remove a member | anyone but the owner | plain members only | |
| Hand ownership to an admin (#27, ADR 0009) | ✓ (becoming an admin) | | |
| Delete the space | ✓ | | |
| Leave the space (#27) | never: deletes it, or hands it over first | ✓ | ✓ |
| Edit their own profile copy | ✓ | ✓ | ✓ |

In the app, `Role.managesSpace` (`domain/model/Member.kt`) is the owner-or-admin column: the name, colour, currency and "Members can" switches change only when it is true. What a member may do comes from one function, `Permissions.forRole` (`domain/model/Permissions.kt`), and for one item `Item.editableBy` and `Item.doableBy`; screens read them through `can…` properties of their `UiState`. Changing a role and handing the space over are the owner's alone: their buttons sit in a member's header, shown to the owner. "Manage space" in the settings lists the members and offers the owner "Delete space" and everyone else "Leave space". A child profile (#109) will be a fourth role with less than a member.

## How the rules are organised

```mermaid
flowchart TB
    auth{"signed in?"} -- no --> deny([denied])
    auth -- yes --> path{"path"}
    path -- "users/{uid}" --> own["only uid itself"]
    path -- "spaces/{id}" --> member{"uid in memberIds?"}
    member -- "read" --> ok([allowed])
    member -- "write" --> role["role from members/{uid}"]
    path -- "spaces/{id}/…" --> isMember["isMember(id):<br/>space exists and uid in memberIds"]
    isMember --> checks["role and field checks"]
    path -- "invitations/{code}" --> inv["get by code: anyone signed in<br/>list, create, revoke: owner or admin"]
    path -- "a join batch" --> join["valid invitation in the member document<br/>caller appended to memberIds"]
```

Firebase deploys one rules file and the language has no imports, so the file is organised by scope. The helpers every collection uses sit at the top; each collection keeps its own inside its `match` block, where they read the path variables (`spaceId`, `memberId`) directly.

| Function | Scope | True when |
|---|---|---|
| `spacePath`, `memberPath` | shared | The path of a space or a member document |
| `changedKeys()` | shared | The fields an update changes |
| `isMember(spaceId)` | shared | The space exists and the caller's uid is in its `memberIds` |
| `isMemberAfter(spaceId)` | shared | As `isMember`, but for the space as the write leaves it, so the batch that creates a space can add its first items (#76). `memberIds` changes only through the space's own rules, so it lets in no one `isMember` would not |
| `hasRole(spaceId, uid, roles)` | shared | That member's document has one of `roles` |
| `isOwner`, `isAdminOrOwner` | shared | The caller has that role in the space |
| `allows(spaceId, permission)` | shared | The caller is an owner or admin, or a member and the space's `permissions` allow it, a missing key being its default (ADR 0022) |
| `keepsCreation()` | shared | The write leaves `createdBy`, `createdAt` and `spaceId` alone |
| `isTitle(title)` | shared | A title of 1 to 120 characters after trimming |
| `validInvitation(spaceId, code)` | shared | The invitation exists, invites to this space, is not revoked and has not expired |
| `hasValidSpaceFields`, `keepsDecimals`, `keepsOwner`, `addsMembers` | spaces | The name, colour and currency are valid; a currency change keeps the decimals; `ownerId` is unchanged; `memberIds` grew |
| `joinsSpace`, `leavesSpace`, `transfersOwnership` | spaces | The space half of a join, a leave or a transfer |
| `isSpaceCreator`, `joinsAsMember`, `keepsJoin` | members | The creator's own owner document; the member half of a join; `invitationCode` and `joinedAt` unchanged |
| `hasValidAway`, `keepsAway` | members | The away period is both days or none, in order, and only its member writes it |
| `handsOwnership`, `leaves` | members | The member half of a transfer or a leave |
| `completesAsSelf` | items | `completedBy` set only to the caller |
| `keepsCost`, `isCost(cost)` | items | A new or changed `modules.cost` has an expense's shape among the current members (ADR 0014) |
| `matchesItem(entry)` | completions | A completion: the same batch leaves the item `done`, or rolls it forward (`rollsForward`). A reopening (`action: 'reopen'`): the item was `done` and the batch leaves it `open` |
| `rollsForward(itemId)` | completions | A recurring item stays `open` with `modules.recurrence`, and the batch moves `modules.schedule.date` later (ADR 0011) |
| `isExpense(data)` | expenses | The fields of an expense have the right types |
| `hasValidAllocation(data)` | expenses | Optional non-empty `customAllocation` map, boolean values, covers split keys; extra zero-share ids belong to current or former members |

## What each collection checks

### `users/{uid}`

Read and written by its owner only. A `displayName` written is at most 30 characters (`fitsName`, `DISPLAY_NAME_MAX_LENGTH` in the app); one written before the limit stays valid until it changes.

### `spaces/{spaceId}`

- **Archive and restore (#110):** a new space starts active (`archived` absent or false). Only the owner may change `archived`, to a boolean in a write that changes no other field. Existing members can read the space, but content, roles, settings and invitations cannot change until the space is restored. Personal account maintenance can still update the member's profile copy, leave a membership or delete an owned space with no other members.

- **Read:** a member.
- **Create:** `memberIds` is exactly `[caller]`, `createdBy` and `ownerId` are the caller, `createdAt` is the server time, `name` is a non-blank string, `accent` an integer, `currency` (if there) three capital letters. Others join through an invitation (#25), never by being written in.
- **Update:** an owner or admin, without changing `createdBy`, `createdAt` or `ownerId`, without adding to `memberIds`, and leaving `name` a non-blank string, `accent` an integer and `currency` three capital letters (`hasValidSpaceFields`), with as many decimals as before (`keepsDecimals`, the table of `currencyDecimals` in `domain/model/Currency.kt`), and `permissions` (if there) a map of only `plan`, `expenses` and `invite` to booleans: this is how the space settings change the name, the colour, the currency and what members may do. Or the space half of a join, a leave or a transfer (below).
- **Delete:** the owner. The members and items stay behind, and nobody can read them: `isMember` needs the space (ADR 0004).

### Joining a space

A join is one batch, and the rules accept it only whole (ADR 0002, decision 6). The space document gets the caller appended to `memberIds`, and the caller creates their own member document naming the invitation:

- **The invitation** (`validInvitation`) exists, invites to this space, is not revoked and has not expired. The code comes from the `invitationCode` of the member document.
- **The space update** (`joinsSpace`) is by someone not yet in `memberIds`, changes nothing but `memberIds`, and makes it exactly the old list plus the caller.
- **The member document** (`joinsAsMember`) is the caller's own, a plain `member`, has exactly `role`, `displayName`, an optional `photoUrl`, `joinedAt` (the server time) and `invitationCode`, and the same batch adds the caller to `memberIds`.
- **Joining twice changes nothing.** A member is in `memberIds` already, so the space half is refused and the whole batch fails. Nobody can change `invitationCode` or `joinedAt` afterwards, so an admin who joins again cannot reset their role either.

### Leaving a space

Also one batch, accepted only whole (ADR 0004). The caller takes themselves out of `memberIds` and deletes their member document:

- **The space update** (`leavesSpace`) is by someone in `memberIds`, changes nothing but `memberIds` and `formerMembers`, makes `memberIds` exactly the old list without the caller, records the caller's name in `formerMembers` and no one else's, and the caller's member document is gone after the batch.
- **The member delete** (`leaves`) is the caller's own document, not the owner's, and the caller is out of `memberIds` after the batch.
- **The owner never leaves.** Their member document cannot be deleted, so the batch fails: they delete the space, or hand it over first.

### Handing ownership over

One batch of three writes by the owner (ADR 0004), each refused on its own:

- **The space update** (`transfersOwnership`) changes only `ownerId`, to another uid in `memberIds` who is an `admin` before the batch, and after it that member is `owner` and the caller `admin`.
- **The member updates** (`handsOwnership`) change only `role`: the admin the space now names in `ownerId` becomes `owner`, and the caller becomes `admin`. Each checks the other through `getAfter`, so neither the promotion nor the demotion stands alone, and a space never has two owners or none.

### `spaces/{spaceId}/members/{uid}`

- **Read:** a member.
- **Create:** the space's creator making their own `owner` membership (in the batch that creates the space), or someone joining (below). An owner or admin cannot add a member directly.
- **Update:** a member changing their own document without changing their role; the owner changing anyone else between `admin` and `member`; or the member half of a transfer (above). Outside a transfer nobody sets `owner` and the role of the owner never changes. Never the `invitationCode` or `joinedAt`, which are set once with the join.
- **Away period (#48):** `awayFrom` and `awayUntil` change only on the caller's own document (`keepsAway`), so the owner changing someone's role cannot touch them and nobody sets another member's. A write that leaves them (`hasValidAway`) has both or neither, as `yyyy-MM-dd` strings, the last not before the first.
- **Notification choices (#103):** `notifyChanges` and `notifyAssignments` change only on the caller's own document (`keepsNotifications`), as the away days do, so the owner changing someone's role cannot touch them and nobody sets another member's. A write that leaves them (`hasValidNotifications`) holds booleans only; missing means on.
- **Delete:** a member leaving (above, not the owner); the owner removing anyone else; an admin removing a plain member.
- **Name:** a create or update that writes `displayName` keeps it to 30 characters, as for the profile.

### `spaces/{spaceId}/items/{itemId}`

- **Read:** a member.
- **Create:** a member once the write is done (`isMemberAfter`), with `createdBy` the caller, `createdAt` the server time, `spaceId` the path's, a valid title and `status: open`. So the assistant's plan creates a new space and its items in one batch (#76). A new item says it was assigned by its creator, or by no one, and has no replies (`startsWithoutReplies`, ADR 0026). Without `plan`, the item is given to no one or to the caller alone (`keepsToSelf`); without `expenses`, it has no cost. `allowsAfter` reads the role and the switches as the batch leaves them, for the batch that creates a space.
- **Fair rotation (#51):** `assignment.fair`, if present on creation or an assignment edit, must be a boolean on a `rotation`. A turn-only write still changes only `assigneeIds`; the app calculates the effort ranking.
- **Update:** a member, keeping the creation fields, a valid title and `status` `open` or `done`; `completedBy` can only become the caller. Without `plan`, one of: the caller created the item and gives it to no one else (`plansOwn`); or the item is theirs or no one's (`isMineOrNoOnes`) and the write only does it (`onlyDoes`): it changes only the status fields, `effortRecorded`, `costExpenseId` and the modules `schedule` (a recurring item rolled to a later date), `assignment` (a rotation's turn passed within its order) and `checklist` (no entry taken away). Without `expenses`, the cost does not change. Whatever the switches, the assignment's reply is the assignee's alone (ADR 0026): `acceptedBy` and `declinedBy` may gain only the caller (`acceptedBy` only if they have the item), and `assignedBy` can only become the caller or go. A member without `plan` may accept or decline an assignment that names them (`respondsToAssignment`): accepting adds only them to `acceptedBy`; declining takes only them off `assigneeIds` and `acceptedBy`, adds only them to `declinedBy`, and turns the module into `anyone` when no one is left. Nothing else in the module or the item changes.
- **Delete:** the item's creator, an admin or the owner.

A `modules.cost` written or changed (`keepsCost`) has an expense's shape: only `paidBy`, `split` and an optional `customAllocation` map, a payer among `memberIds` and a non-empty `split` whose keys are all in `memberIds`, as the write leaves them, so an item in the batch that creates its space can have one. Its amounts are the app's to check, as for an expense (ADR 0003). An unchanged cost is not checked again, so an item whose cost names someone who left can still be edited. The expense a completion adds goes through the expense rules, in the completion's batch; nothing more is enforced, since any member can edit an expense afterwards anyway ([ADR 0014](../adr/0014-item-cost-per-occurrence.md)).

Reminder writes (`keepsReminder`) require a schedule, an `offsetsMinutes` list and only the optional `repeat` value `hourly` or `daily`. A missing repeat keeps the previous one-shot behaviour. Removing the schedule requires removing its reminder too. Element types and nonnegative offsets remain domain validation, since rules cannot iterate the list. Reminder changes follow the same planning permissions as other item modules.

### `spaces/{spaceId}/completions/{completionId}`

Effort (#50, [ADR 0016](../adr/0016-effort-per-occurrence.md)) adds optional `effortMinutes` and `effortCredited` (minutes since [ADR 0029](../adr/0029-effort-as-time.md)).
`matchesEffort` requires the snapshot to equal the item's effort before completion; a reopening has none.
With minutes present, the credit flag must match whether the occurrence was open and not yet recorded. The
batch records `effortRecorded: true` or advances the recurring item. A changed `modules.effort` must contain
only integer `minutes` from 1 to 6039 (`keepsEffort`). `keepsEffortRecord` prevents edits or reopenings from clearing
an already recorded occurrence; only advancing recurrence clears it. These checks do not change who may reopen.

- **Read:** a member.
- **Create:** a member, with `itemId`, `completedBy` the caller, `completedAt` the server time, optional effort snapshot/credit fields and, for a reopening, `action: 'reopen'`, in the batch that changes the item to match (`matchesItem`, `matchesEffort`).
- **Update, delete:** nobody, the owner included. The history is append-only.

### `spaces/{spaceId}/activity/{entryId}`

- **Read:** a member.
- **Create:** a member once the batch is done (so a new space's plan can log its items), with only the fields of the schema, `actorId` the caller, `at` the server time, a known `action` and `target`, a string `title` of at most 120 characters, `changes` a map when present, `source` only `assistant`, and a target that exists after the batch, or no longer does for a `delete` (`matchesTarget`).
- **Update, delete:** nobody, the owner included. The history is append-only.

The rules cannot make a write carry its entry: the entry's id is random, so nothing ties an item write to it. The repositories always add one in the same batch, and an entry without its write is refused.

### `spaces/{spaceId}/expenses/{expenseId}`

- **Read:** a member.
- **Create:** a member, with `createdBy` the caller, `createdAt` the server time, `spaceId` the path's and valid fields (`isExpense`): a valid title, a non-empty `split` map, a string `paidBy` and `date`, `kind` `expense` or `settlement`, and a string `itemId` if there is one. A settlement's `paidBy` is the caller: who owes says they paid, nobody records a payment in someone else's name, and the one who gets it confirms nothing. Without `expenses`, only a settlement, or the charge of an item's cost: the item names the expense in `costExpenseId` once the batch is done (`chargesItemCost`).
- **Update:** a member, keeping the creation fields, `kind` and `itemId`, a settlement's `paidBy`, and valid fields. Without `expenses`, only a settlement the caller made.
- **Delete:** the expense's creator, an admin or the owner.

Optional `customAllocation` (#283, ADR 0013) records who is selected and automatic, never amounts. When present it
is a non-empty map of booleans that covers every `split` key, and its keys are current or former members or in the
`split`.

### `invitations/{code}`

- **Get by code:** anyone signed in. The code is the capability.
- **List:** an owner or admin, or a member when the space allows `invite`, for their own space only.
- **Create:** an owner or admin of the space, or a member when it allows `invite`, with a code of the right shape, exactly the five fields, `createdBy` the caller, `createdAt` the server time, `expiresAt` in the next 30 days, `revoked: false`.
- **Update:** an owner or admin, or a member when the space allows `invite`, changing only `revoked`, and only to `true`.
- **Delete:** nobody, so a revoked link can say it was revoked.

## What the rules do not check

Rules cannot loop, and some checks cost a document read per write. These are left to the app, where the domain validates before writing (`validateItem`, `validateExpense`):

- The shape of the other modules (dates, modes, entries), apart from the cost, effort and reminder checks. An unknown or malformed module is skipped when read, never trusted.
- That `assignment.assigneeIds` are members, and that a `rotation` holds two or more different members with the current one among them.
- That a member without `plan` keeps the text of a checklist entry on an item they only do: rules cannot iterate the entries, so they only check that none disappears (ADR 0022).
- That an expense's payer and shares belong to members, and that each share is above zero. Rules cannot loop over a split, and members who left keep their shares. Balances credit the payer with the sum of the shares, so a bad document cannot create money (ADR 0003).
- The `users/{uid}` fields, apart from the length of `displayName`.
- The size of a space: the plan cap of 8 members is not enforced, so a valid invitation fills a space past it.
- That every item or expense write has its activity entry, and that an entry's `changes` hold the real previous values.

## Running the tests

From `firebase/`, with Node and a Java runtime (11 or later) installed:

```sh
npm ci
npx firebase emulators:exec --only firestore "npm test"
```

CI runs the same in the `Firestore rules` job. A change to `firestore.rules` changes the tests, and this page, in the same PR.
