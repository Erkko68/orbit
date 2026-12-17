# Firestore schema

The database as it is today: every collection, field, query and write. Why it has this shape is in [ADR 0002](../adr/0002-firestore-data-model.md); who may read and write it is in [Security rules and roles](security-rules.md). A change to the schema updates this page in the same pull request.

## Entities

```mermaid
erDiagram
    USER ||--o{ MEMBER : "is, in each space"
    SPACE ||--|{ MEMBER : "has (memberIds mirrors them)"
    SPACE ||--o{ ITEM : contains
    SPACE ||--o{ EXPENSE : "keeps its ledger in"
    ITEM ||--o{ COMPLETION : "has been completed in"
    SPACE ||--o{ INVITATION : "invites through"
    USER ||--o{ INVITATION : creates
    MEMBER ||--o{ ITEM : "creates, completes, is assigned"
    SPACE ||--o{ ACTIVITY : "keeps its history in"

    USER {
        string uid PK "Firebase Auth uid"
        string displayName
        string photoUrl "optional"
        string language "es, ca, it or en"
        string timeZone "IANA id"
        timestamp createdAt
    }
    SPACE {
        string spaceId PK "auto id, made on the device"
        string name
        int accent "the badge, index into spaceAccents"
        string currency "ISO 4217, optional: EUR"
        array memberIds "uids"
        map formerMembers "uid to name, optional"
        map permissions "plan, expenses, invite, optional"
        string createdBy FK
        string ownerId FK "the member whose role is owner"
        timestamp createdAt
    }
    MEMBER {
        string uid PK "same as the user"
        string role "owner, admin or member"
        string displayName "copy of the profile"
        string photoUrl "copy, optional"
        timestamp joinedAt
    }
    ITEM {
        string itemId PK "auto id, made on the device"
        string spaceId FK "copy of the parent"
        string title
        string description "optional"
        string details "retired, read only"
        string status "open or done"
        string createdBy FK
        timestamp createdAt
        string completedBy FK "optional"
        timestamp completedAt "optional"
        bool effortRecorded "optional: this occurrence was completed"
        map modules
    }
    COMPLETION {
        string completionId PK "auto id, made on the device"
        string itemId FK
        string completedBy FK
        timestamp completedAt
        string action "optional: reopen"
        int effortMinutes "optional: snapshot, 1 to 6039"
        bool effortCredited "optional: false on repeat completion"
    }
    EXPENSE {
        string expenseId PK "auto id, made on the device"
        string spaceId FK "copy of the parent"
        string title
        string paidBy FK
        map split "uid to cents"
        string date "YYYY-MM-DD"
        string kind "expense or settlement"
        string itemId FK "optional"
        string createdBy FK
        timestamp createdAt
    }
    ACTIVITY {
        string entryId PK "auto id, made on the device"
        string actorId FK
        timestamp at
        string action "create, edit, complete, reopen or delete"
        string target "item or expense"
        string targetId FK
        string title
        map changes "optional: field path to previous value"
        string source "optional: assistant"
        string planId "optional"
    }
    INVITATION {
        string code PK "8 characters"
        string spaceId FK
        string createdBy FK
        timestamp createdAt
        timestamp expiresAt
        bool revoked
    }
```

## Paths

```
users/{uid}                          private profile
spaces/{spaceId}                     the space, with the list of member ids
spaces/{spaceId}/members/{uid}       one membership: role and public profile copy
spaces/{spaceId}/items/{itemId}      one item: core fields and its modules
spaces/{spaceId}/completions/{completionId}  one time an item was completed
spaces/{spaceId}/expenses/{expenseId}  one entry of the ledger
spaces/{spaceId}/activity/{entryId}  one change to an item or an expense
invitations/{code}                   an invitation to one space; the id is the code
```

The collection names are constants in `data/repository/Firestore.kt` (`USERS`, `SPACES`, `MEMBERS`, `ITEMS`, `COMPLETIONS`, `EXPENSES`, `INVITATIONS`, `ACTIVITY`).

## Conventions

- Field names are camelCase. Enum values are lowercase strings (`shopping_list`, `owner`).
- An optional field is left out, never stored as `null`. Documents are written with `encodeDefaults = false`.
- Ids: `users` and `members` use the Firebase Auth uid. Spaces and items use auto ids made on the device, so creating them works offline. An invitation's id is its code.
- Instants are Firestore timestamps set to the server time. While a write is pending offline the server time is missing, so the app reads timestamps with the *estimate* behaviour (`DocumentSnapshot.instant()`).
- Calendar dates and times of day are wall-clock strings (`2026-10-09`, `20:00`), read in the time zone of the phone showing them.
- A reference to another document is its id in a field (`spaceId`, `createdBy`). No `DocumentReference` fields.

## Collections

### `users/{uid}`

The signed-in user's private profile. Only its owner reads or writes it.

| Field | Type | Required | Notes |
|---|---|---|---|
| `displayName` | string | yes | At most 30 characters (`DISPLAY_NAME_MAX_LENGTH`). The app cuts a longer Google or email name to fit. |
| `photoUrl` | string | no | From Google sign-in |
| `language` | string | yes | `es`, `ca`, `it` or `en`, from the phone. Refreshed on every sign-in. For the server only: the app reads the phone's. |
| `timeZone` | string | yes | IANA id, from the phone. Same as `language`. |
| `createdAt` | timestamp | yes | Server time |
| `aiConsentAt` | timestamp | no | Server time when the user accepted what the assistant sends to our assistant server and its model (#71, #387). Missing until then, so the notice is asked once per account, on any device. It is also the assistant's switch (#112): while it is missing the assistant page shows the notice instead of the chat, and withdrawing it deletes the field. |
| `assistantEnabled` | boolean | no | No longer written or read: the switch it held is now `aiConsentAt` (#392). Profiles from before keep it, and nothing reads it. |

The email is not stored: it comes from the Firebase Auth account.

### `spaces/{spaceId}`

| Field | Type | Required | Notes |
|---|---|---|---|
| `name` | string | yes | Not blank |
| `accent` | integer | yes | The badge of a space with no one else in it: the index of its fill in `OrbitTheme.colors.spaceAccents` and of its shape. Taken automatically, the one after the user's other spaces ([ADR 0012](../adr/0012-three-colours-and-a-flat-page.md)) |
| `currency` | string | no | ISO 4217 code every amount in the space is in, in its minor unit. Missing means `EUR` (spaces from before #111). Set at creation from the phone's region, or picked. An owner or admin changes it only to a currency with the same decimals: nothing is converted ([ADR 0020](../adr/0020-one-currency-per-space.md)) |
| `memberIds` | array of uid | yes | Kept in step with the `members` subcollection, in the same batch. At most 8 (plan cap). |
| `archived` | boolean | no | A shared archive flag (#110). Missing means active. Only the owner can change it, by itself. Archived content is read-only until restored. |
| `formerMembers` | map of uid to string | no | The name of each member who left, written with the leave. Their member document is gone, but their balance still shows. A member who rejoins keeps an entry, and their member document wins. |
| `permissions` | map of string to boolean | no | What plain members may do, set by an owner or admin: `plan` (default `true`), `expenses` (default `true`) and `invite` (default `false`). A missing key is its default, so spaces from before #331 behave as they did ([ADR 0022](../adr/0022-what-members-may-do.md)) |
| `createdBy` | uid | yes | Never changes |
| `ownerId` | uid | yes | The member whose role is `owner`. The creator at first; changes only in the transfer batch, with the two roles (ADR 0004). Spaces made before #27 have none until their first transfer. |
| `createdAt` | timestamp | yes | Server time, never changes |

### `spaces/{spaceId}/members/{uid}`

| Field | Type | Required | Notes |
|---|---|---|---|
| `role` | string | yes | `owner`, `admin` or `member`. Exactly one `owner` per space. An unknown value reads as `member`. |
| `displayName` | string | yes | Copy of the user's profile, updated in the same batch as the profile |
| `photoUrl` | string | no | Copy of the user's profile |
| `joinedAt` | timestamp | yes | Server time |
| `invitationCode` | string | only for a member who joined | The invitation that let them in. Written with the join, which the rules check against it; never changed. |
| `awayFrom`, `awayUntil` | string (`yyyy-MM-dd`) | no, both or neither | The first and last day of the member's away period (#48), one period at a time. Only the member sets or clears them, on their own document; rotation skips them while the period runs (#49). `awayUntil` is not before `awayFrom`. A period already over is kept but not shown. Cleared by deleting both fields. |
| `notifyChanges`, `notifyAssignments` | boolean | no | Whether this member's phones show the push notices of the space (#103): what others complete (`notifyChanges`) and assignments: a new item, their turn, or a decline of an item they gave (`notifyAssignments`). Missing means on. Only the member sets them, on their own document, and the receiving phone applies them (ADR 0019): a notice turned off is not shown, while the silent reminder resync still runs and local reminders are never silenced. Included in the member's own data export. |

### `spaces/{spaceId}/items/{itemId}`

| Field | Type | Required | Notes |
|---|---|---|---|
| `spaceId` | string | yes | Copy of the parent id, so a collection-group query stays possible. Never changes. |
| `title` | string | yes | 1 to 120 characters after trimming |
| `description` | string | no | The item's one text ([ADR 0010](../adr/0010-standard-navigation-and-one-item-form.md)) |
| `details` | string | no | Retired by ADR 0010, never written. Reads as the end of `description`, after a blank line; the next save of the description deletes it |
| `status` | string | yes | `open` or `done`. New items are `open`. |
| `createdBy` | uid | yes | Never changes |
| `createdAt` | timestamp | yes | Server time, never changes |
| `completedBy` | uid | with `done` | Set with `status: done` to the member who completed it, removed on reopen |
| `completedAt` | timestamp | with `done` | Server time, same lifecycle as `completedBy` |
| `modules` | map | yes | One key per module present. Unknown keys are kept and skipped. |
| `costExpenseId` | string | once this occurrence's cost is charged | The expense its completion added ([ADR 0014](../adr/0014-item-cost-per-occurrence.md)). Reopening keeps it, so completing again adds none; rolling forward to the next occurrence deletes it. |
| `effortRecorded` | boolean | after completing this occurrence | `true` even when completed without effort. Reopening keeps it (or sets it on an older done item); rolling forward clears it. Prevents repeat effort credit ([ADR 0016](../adr/0016-effort-per-occurrence.md)). |

#### `modules.schedule`

| Field | Type | Required | Notes |
|---|---|---|---|
| `date` | string | yes | `YYYY-MM-DD`: the due date, or the first day of a window |
| `time` | string | no | `HH:mm`. Absent means all day. Not with `endDate`. |
| `endDate` | string | no | `YYYY-MM-DD`, after `date`: due any time in the window |
| `durationMinutes` | integer | no | Greater than 0 |

The *deadline* is `endDate`, or `date` without one: an open item is overdue once it is before today. The *due moment*, for reminders, is the deadline at `time`, or at 09:00 without one.

#### `modules.recurrence`

Repeats the schedule, so it needs `modules.schedule`: completing the item moves the schedule to the next occurrence and the item stays open ([ADR 0011](../adr/0011-a-recurring-item-rolls-forward.md)).

| Field | Type | Required | Notes |
|---|---|---|---|
| `unit` | string | yes | `day`, `week` or `month`. Unknown skips the module. |
| `every` | integer | yes | 1 or more: every how many days, weeks or months |
| `weekdays` | array of integer | for `week` | ISO day numbers, Monday is 1. Not empty. Weeks count from the week of `schedule.date`, starting on Monday. |
| `dayOfMonth` | integer | for `month` | 1 to 31. A shorter month uses its last day. |
| `until` | string | no | `YYYY-MM-DD`, not before `schedule.date`: the last day an occurrence may fall on |

The next occurrence is the first date after both the schedule's date and the completion day that matches the rule. The time, the duration and the length of a window move with it.

#### `modules.assignment`

| Field | Type | Required | Notes |
|---|---|---|---|
| `mode` | string | yes | `member`, `anyone`, `rotation` or `claim` (read only). Unknown skips the module. |
| `assigneeIds` | array of uid | for `member` and `rotation` | The members who have it by name. Never for `anyone`. For `rotation`, exactly one: the member whose turn it is. Must be in `memberIds` (the app checks it). Older items have a single `assigneeId`, still read. |
| `rotation` | array of uid | for `rotation` | The order of the turns (ADR 0015): two or more different members, the one in `assigneeIds` among them. Members who left stay in it and are skipped. Completing a recurring item rewrites `assigneeIds` in the same batch that moves the schedule (ADR 0011). |
| `fair` | boolean | no, only for `rotation` | Missing or false means round-robin. When true (#51) and the item has `effort`, the next turn goes to the available member in the order with the lowest load: credited effort over the last 30 days, including the completion being saved, plus the effort of the open items assigned to them alone, but this one. Without `effort` it is round-robin. Equal shares follow the order starting after the current turn. A decline excludes the current member and records no effort. |
| `assignedBy` | uid | no | Who wrote the assignment, stamped by the app when a write adds an assignee (ADR 0026). Absent on older items, which never ask for acceptance. |
| `acceptedBy` | array of uid | no | The assignees who accepted an assignment made by someone else. Only the assignee adds themselves; a reassignment keeps the replies of those who still have the item. |
| `declinedBy` | array of uid | no | Who declined and has not been given the item again. Only the decliner adds themselves. Declining a `member` assignment removes them from `assigneeIds` (the module becomes `anyone` when no one is left, with an empty `assigneeIds`); declining a rotation only passes the turn, and records nothing. |

#### `modules.checklist`

| Field | Type | Required | Notes |
|---|---|---|---|
| `entries` | map of entry id to entry | yes | A map, so two members ticking different entries both keep their tick |
| `entries.{id}.text` | string | yes | Not blank. An entry without text (left by a tick on an entry removed elsewhere) is skipped. |
| `entries.{id}.checked` | boolean | yes | |
| `entries.{id}.quantity` | integer | no | Greater than 0 |
| `entries.{id}.order` | integer | yes | Position in the list |

#### `modules.reminder`

| Field | Type | Required | Notes |
|---|---|---|---|
| `offsetsMinutes` | array of integer | yes | Minutes before the due moment, each 0 or more. Needs `modules.schedule`. Each phone schedules its own local notifications from it while the item is open and not assigned to another member. |
| `repeat` | string | no | `hourly` or `daily`: repeat after the deadline until this occurrence is completed. Missing means no repeat. Daily keeps the deadline's local clock time, including daylight-saving changes; hourly uses elapsed hours. Offsets may be empty for repeat-only reminders. |

The first repeat is one hour or one calendar day after the due moment (09:00 for an all-day deadline), never before it. Missed repetitions are skipped. Completing, deleting, removing the reminder or leaving the space cancels it; a recurring item rolls forward and schedules the next occurrence instead. Reopening an overdue item schedules only its next future repeat. Android rearms the next local alarm after delivery and restores it after reboot or a clock/time-zone change; delivery remains inexact under system power restrictions. Other Android phones catch up through #102, subject to network/push delivery. iOS prepares a bounded queue on each reminder sync: at most 60 pending requests across repeat reminders and existing one-shot notifications, with the earliest repeats filling remaining slots. Opening Orbit renews this queue; it can run out while the app stays closed, and remote changes are picked up when the app opens. No APNs or background-execution guarantee is added.

#### `modules.cost`

What completing the item adds to the ledger: an expense planned on the expense screen, in the expense's own shape ([ADR 0014](../adr/0014-item-cost-per-occurrence.md)).

| Field | Type | Required | Notes |
|---|---|---|---|
| `paidBy` | uid | yes | A current member when written. Independent of the assignees. |
| `split` | map of uid to integer | yes | Cents each member owes, as an expense's `split`. The total is its sum. |
| `customAllocation` | map of uid to boolean | no | As an expense's (ADR 0013) |

A new item plans it before Create and writes it with the item. Completing copies it into a new expense (the item's title, the day it was completed, `itemId`) in the completion's batch, unless `costExpenseId` says this occurrence was charged already. A cost that names someone who left blocks completing until it is changed. Changing or removing it never touches expenses already added.

#### `modules.effort`

| Field | Type | Required | Notes |
|---|---|---|---|
| `minutes` | integer | yes | The time the item takes, 1 to 6039 (99 h 99 min, the time wheel's most) ([ADR 0029](../adr/0029-effort-as-time.md)). The module is optional; the sheet opens on the item's duration. Items without it earn no effort. |

Completing snapshots the minutes to the history, in the item's batch. Editing or removing effort does not rewrite
past contributions. A repeat completion records its current snapshot but does not earn another contribution for
that occurrence ([ADR 0016](../adr/0016-effort-per-occurrence.md)).

### `spaces/{spaceId}/completions/{completionId}`

The history of an item: who completed it or reopened it and when, one document each, written in the batch that marks the item done or open again, or that moves a recurring item to its next date. Append-only: reopening the item keeps its completions, and nobody edits or deletes one. One collection per space, so rotation and fairness (#49 to #51) read every completion of a space in one query, skipping reopenings.

| Field | Type | Required | Notes |
|---|---|---|---|
| `itemId` | string | yes | The item completed or reopened |
| `completedBy` | uid | yes | The caller: who completed or reopened it |
| `completedAt` | timestamp | yes | Server time |
| `action` | string | for a reopening | `reopen`. Absent on a completion, which is what every entry was before it |
| `effortMinutes` | integer | when completing with effort | Snapshot of the item's minutes (1 to 6039). Missing on reopenings, old history and completions without effort. |
| `effortCredited` | boolean | on repeat completions | `false` when this occurrence already recorded its effort decision. Omitted means `true`; entries without minutes still earn none. The original credited event keeps its timestamp and actual completer. |

`calculateFairness(completions, memberIds, now)` computes current members' minutes and the total in the inclusive
last-30-days window on the device. Reopenings and uncredited or missing snapshots are excluded. Former members'
minutes are excluded from both their rows and the current total, without deleting history; rejoining restores
still-recent contributions. Current members with no contributions remain at zero. No effort means no measured
share. Exact totals stay integer; the UI rounds percentages only, comparing against `1 / memberCount`.

### `spaces/{spaceId}/activity/{entryId}`

The history of a space (#83, [ADR 0019](../adr/0018-activity-history.md)): one document per write to an item or an expense, added in the same batch as the write, so the history never misses a change nor records one that did not happen. Append-only, like the completions. The completion history of an item and a member's "Lately" keep reading `completions`.

| Field | Type | Required | Notes |
|---|---|---|---|
| `actorId` | uid | yes | The caller: who made the change |
| `at` | timestamp | yes | Server time |
| `action` | string | yes | `create`, `edit`, `complete`, `reopen` or `delete` |
| `target` | string | yes | `item` or `expense` |
| `targetId` | string | yes | The item or expense changed |
| `title` | string | yes | Its title as the write left it, so a deleted one still reads |
| `changes` | map | for an edit or a delete | Each stored field path the write changed (`title`, `modules.schedule`, `modules.checklist.entries.<id>.checked`) to its previous value as JSON text, `null` when it was not there. A delete keeps every field it took away but `createdAt`. A completion that rolls a recurring item forward keeps the schedule and turn it moved |
| `source` | string | for the assistant | `assistant` on what a confirmed assistant plan or proposal wrote |
| `planId` | string | for the assistant | Shared by the entries of one confirmation, so the whole plan can be undone (#84). A plan that created its space takes the space's id, and is not undone whole (ADR 0021) |

A completion that charges a cost adds two entries: the item's `complete` and the expense's `create`.

Undo (#84, [ADR 0021](../adr/0021-undo-from-the-history.md)) reads these entries and writes the opposite change plus an entry of its own, in one batch, so it adds no field, and the rules of every write apply to it ([ADR 0022](../adr/0022-what-members-may-do.md)): the undo of a creation is a `delete`, of a deletion a `create` (the item returns `open` and the expense with the undoer as `createdBy`, as the create rules require), of an edit an `edit` that puts the kept `changes` back, and of a plain completion a `reopen`. A recurring completion that moved on is not undone. An entry is undoable for 24 hours and only while no later entry names the same `target` and `targetId`. All the entries of a `planId` are undone together. An undo of an item is pushed like the write it reverses.

### `spaces/{spaceId}/expenses/{expenseId}`

An entry of the ledger. Balances are derived from these on the device and never stored ([ADR 0003](../adr/0003-balances-on-device.md)). Amounts are `Long`s in the minor unit of the space's `currency` (cents for EUR, yen for JPY, fils for KWD).

| Field | Type | Required | Notes |
|---|---|---|---|
| `spaceId` | string | yes | Copy of the parent id. Never changes. |
| `title` | string | yes | 1 to 120 characters after trimming |
| `paidBy` | uid | yes | Who paid. For a settlement, the debtor. |
| `split` | map of uid to integer | yes | Cents each member owes, each above 0: the only amount stored, and the total is its sum. Replaced whole on an edit. For a settlement, one entry: the creditor. |
| `customAllocation` | map of uid to boolean | no | Editing intent for Custom amounts/Percentages (#283): keys are selected participants, including zero shares; `true` is automatic, `false` manual. Covers every `split` key. No amounts or percentages. Removed when saving Equal, Weights or By line. |
| `date` | string | yes | `YYYY-MM-DD`, chosen by the user |
| `kind` | string | yes | `expense` or `settlement`. Never changes. Unknown reads as `expense`, because it still moves money. |
| `itemId` | string | no | The source item: its cost added it (ADR 0014), or a member added its checklist as an expense (#60). Never changes. |
| `createdBy` | uid | yes | Never changes |
| `createdAt` | timestamp | yes | Server time, never changes |

A document without a required field, with an empty `split` or with a malformed `date` is skipped when read.

A missing or malformed `customAllocation` reads as every saved share manual; it never drops the expense (ADR 0013).

`domain/usecase/CalculateBalances.kt` derives `Balances` from the ledger and the current member ids (#56).
Each stored share credits its payer and debits the member who owes it; the payer's own share cancels out.
Settlements use exactly the same calculation. Amounts remain `Long` cents, with no new rounding or stored
total. An accumulation outside the `Long` range fails explicitly rather than wrapping the balance.

Current members remain in the result at zero; other ledger participants remain only while their balance is
non-zero. Results use uid order, and names are resolved from member documents or `Space.formerMembers`.
The use case also returns a minimum-count list of direct debtor-to-creditor `SuggestedPayment`s. An exact,
memoised search tries transfers that close at least one endpoint, so the plan has at most n - 1 payments for
n non-zero balances (zero for an empty or settled ledger). Equal amounts are interchangeable for the count;
uid order makes ties deterministic. Worst-case search time and memory grow exponentially with the number
of non-zero balances; this targets small shared spaces, not large financial networks.

These are proposals only. The Expenses UI and confirmation that records one as a settlement belong to #57.
The split that distributes leftover cents in uid order is created before saving an expense (#54); balance
calculation consumes those exact stored shares and never splits them again.

`domain/usecase/SplitExpense.kt` supplies #54's equal and exact splits. Equal shares distribute leftover
cents to distinct selected uids in sorted order. When cents are fewer than people, zero shares are omitted,
as the schema requires positive stored shares. Exact input permits zero, omits it from storage, and must
sum to the typed amount without overflowing Long. Weights and percentages (#55, a percentage is a weight
out of 10 000 hundredths) take each share's floor and give the leftover cents, one each, to positive weights
in uid order. With automatic shares (#283), Custom amounts splits only what the manual cents leave among the
automatic people, and Percentages splits the exact remaining percentage and gives the leftover cents by uid to parts
with a fraction. By line (#99) splits each receipt line equally between who had it and adds the parts up; the lines must add up to the amount. Only cents are stored, so reopening one shows Custom amounts. The expense form parses regional
decimal/grouping separators without floating point and saves only after the user chooses Save. Editing starts with
the stored exact shares; deleting an entry uses the existing creator-or-manager permission.

### `invitations/{code}`

| Field | Type | Required | Notes |
|---|---|---|---|
| `spaceId` | string | yes | The space it invites to |
| `createdBy` | uid | yes | An owner or admin of that space |
| `createdAt` | timestamp | yes | Server time |
| `expiresAt` | timestamp | yes | Seven days after creation (`INVITATION_VALIDITY`); the rules accept up to 30 |
| `revoked` | boolean | yes | `false` on creation. Revoking sets it to `true` for good. |

The code is eight characters from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789` (no `I`, `O`, `0` or `1`), derived from a Firestore auto id. The link a share carries is `https://orbit-app-dev-ee2d7.web.app/join/<code>`, a page that opens `orbit://join/<code>` in the app ([the page](../process/builds-and-deployment.md#the-invitation-page)). The app reads the code from either form of the link, or typed alone.

## Access API

Every read and write the app makes, by repository. Reads are live listeners unless marked otherwise. Writes return once applied locally ([offline and sync](../architecture/offline-and-sync.md#writes-apply-locally-first)).

### `FirebaseAuthRepository`

| Method | Path | Operation |
|---|---|---|
| `session` | `users/{uid}` | Listener on the signed-in user's document, shared by every collector |
| `register` | `users/{uid}` | `set(merge)`: `displayName`, `language`, `timeZone`, `createdAt` |
| `signIn` | `users/{uid}` | `set(merge)`: `language`, `timeZone` |
| `signInWithGoogle` | `users/{uid}` | `get`, then `set(merge)` of the full profile if it does not exist, or of `language`, `timeZone` if it does. A failed `get` writes nothing. |
| `updateDisplayName` | `spaces` where `memberIds` array-contains uid | One-off `get` |
| | `users/{uid}`, `spaces/{id}/members/{uid}` for each | One batch: `set(merge)` of `displayName` |
| `acceptAiConsent` | `users/{uid}` | `set(merge)`: `aiConsentAt` (server time), which turns the assistant on (#112) |
| `withdrawAiConsent` | `users/{uid}` | `set(merge)`: `aiConsentAt` deleted, which turns the assistant off (#112) |

### `FirestoreSpaceRepository`

| Method | Path | Operation |
|---|---|---|
| `observeSpaces` | `spaces` where `memberIds` array-contains uid | Listener, restarted when the signed-in user changes |
| `setArchived` | `spaces/{id}` | Updates only `archived` as the owner. |
| `observeMembers` | `spaces/{id}/members` | Listener, retried for a few seconds while refused |
| `createSpace` | `spaces/{id}` and `spaces/{id}/members/{uid}` | One batch: the space (`ownerId` the creator) and the owner's membership |
| `joinSpace` | `invitations/{code}`, then `spaces/{id}` and `spaces/{id}/members/{uid}` | A `get` of the invitation from the server, a check of the user's spaces, then one batch: `memberIds` gets the user (`arrayUnion`) and the member document names the invitation. Awaited, never queued offline. |
| `renameSpace` | `spaces/{id}` | `update` of `name` |
| `setPermissions` | `spaces/{id}` | `update` of `permissions.plan`, `permissions.expenses` and `permissions.invite`, all three |
| `setNotification` | `spaces/{id}/members/{uid}` | `update` of the one field, `notifyChanges` or `notifyAssignments`, on the caller's own document (#103) |
| `changeRole` | `spaces/{id}/members/{uid}` | `update` of `role` |
| `transferOwnership` | `spaces/{id}`, `spaces/{id}/members/{new owner}`, `spaces/{id}/members/{uid}` | One batch: `ownerId`, the new owner's `role: owner`, the caller's `role: admin` |
| `leaveSpace` | `spaces/{id}` and `spaces/{id}/members/{uid}` | One batch: `memberIds` loses the user (`arrayRemove`), `formerMembers.<uid>` keeps their name and their member document is deleted. Not for the owner. |
| `removeMember` | `spaces/{id}` and `spaces/{id}/members/{uid}` | One batch, as `leaveSpace` but by an owner or admin for someone else: `memberIds` loses them, `formerMembers.<uid>` keeps their name and their member document is deleted. Who may remove whom is `Role.removes`, and the rules enforce the same (#264). |
| `deleteSpace` | `spaces/{id}` | `delete` of the space document only: its members and items stay, unreadable (ADR 0004) |

### `FirestoreItemRepository`

| Method | Path | Operation |
|---|---|---|
| `observeItems` | `spaces/{id}/items` ordered by `createdAt` | Listener, retried for a few seconds while refused |
| `create` | `spaces/{id}/items/{itemId}` | `set` of the whole new item |
| `delete` | same | `delete`. The rules allow its creator, an admin or the owner. Reads the item from the cache for its entry in the history |
| `deleteProposed` | same, for each item | One batch: `delete` of every item of a confirmed removal (#89) or tidy-up (#96), each with its history entry marked `source: assistant` under one `planId`. The app offers only items the rules let the user delete |
| `rename` | same | `update` of `title` |
| `setDescription` | same | `update` of `description` (deleted when empty) and delete of the retired `details` |
| `setModule` | same | `update` of `modules.<type>` (the whole module) |
| `removeModule` | same | `update`: delete `modules.<type>` |
| `setEntryChecked` | same | `update` of `modules.checklist.entries.<id>.checked` |
| `addEntry` | same | `update` of `modules.checklist.entries.<new id>` with text, checked, optional quantity and order |
| `updateEntry` | same | `update` of `modules.checklist.entries.<id>.text` and `.quantity` only |
| `removeEntry` | same | `update`: delete `modules.checklist.entries.<id>` |
| `observeCompletions` | `spaces/{id}/completions` where `itemId ==` id, ordered by `completedAt` desc, the latest 10 | Listener, retried the same way. Completions and reopenings |
| `observeMemberCompletions` | `spaces/{id}/completions` where `completedBy ==` uid, ordered by `completedAt` desc, the latest 10 | Listener, retried the same way. Completions and reopenings: "Lately" skips the reopenings |
| `observeRecentCompletions` | `spaces/{id}/completions` where `completedAt >=` the window start | Unlimited listener for fairness, for a past day of the month and for what is completed, retried the same way. The use case filters the current time window and credited snapshots. |
| `complete` | same item, a new `spaces/{id}/completions/{completionId}` and, with a cost not yet charged, a new `spaces/{id}/expenses/{expenseId}` | Reads the item and `memberIds` from the cache. One batch: `update` of `status: done`, `completedBy`, `completedAt`, `effortRecorded: true` and `costExpenseId`, `set` of the completion (with effort snapshot/credit) and of the expense. A recurring item with a next occurrence gets an `update` of `modules.schedule` instead, deletes `costExpenseId` and `effortRecorded`, and stays open (ADR 0011, ADR 0014, ADR 0016) |
| `reopen` | same item, and a new `spaces/{id}/completions/{completionId}` with `action: reopen` | One batch: `update` of `status: open` and `effortRecorded: true`, delete `completedBy` and `completedAt`, and `set` of the reopening without points |

No method saves a whole existing item: every update writes only its field paths, so concurrent edits merge.

Every write above but the reads also adds an entry to `spaces/{id}/activity` in the same batch. An edit, delete or reopening first reads the item from the cache the screen keeps, for the previous values and the title.

Once Firestore has a `create`, `delete`, `rename`, `setModule`, `removeModule`, `complete` or `reopen`, the repository asks the assistant server to push it to the other members (`ItemChangePush`, [ADR 0019](../adr/0019-item-changes-pushed-through-fcm-topics.md)). A description or a checklist entry moves no reminder and is not pushed.

Assignment notifications (#90) add no stored fields or collections. The writer compares previous and next assignments and includes only newly responsible member ids in the post-commit push, including a rotation's next current member, confirmed plan items and restored assignments from undo. A batch that changes the schedule and assignment sends one envelope per item. The receiving phone reads the item under the existing rules; assignment notices exclude the actor and take precedence over a completion notice for the same recipient. Its bounded duplicate cache (`shown_item_changes`, last 128 displayed identities scoped by account, space, item and actor) lives in Multiplatform Settings. The per-space switches that turn these notices off are `notifyAssignments` and `notifyChanges` on the member document (#103).

### `FirestorePlanRepository`

| Method | Path | Operation |
|---|---|---|
| `confirm` | `spaces/{id}/items/{itemId}` for each accepted proposal and, for a new space, `spaces/{id}` and `spaces/{id}/members/{uid}` | One batch: the new space and the owner's membership as `createSpace` writes them, and a `set` of each item as `create` writes it, with its activity entry marked `source: assistant` and one `planId`. Saved whole or not at all, and queued offline like any write (#76) |

### `FirestoreExpenseRepository`

| Method | Path | Operation |
|---|---|---|
| `observeExpenses` | `spaces/{id}/expenses` | Listener on the whole ledger, sorted in the app (latest `date`, then latest `createdAt`), retried for a few seconds while refused |
| `add` | `spaces/{id}/expenses/{expenseId}` | `set` of the whole new expense |
| `edit` | same | One `update` of only the fields that differ from the copy in the cache: any of `title`, `paidBy`, `split`, `date` and `customAllocation` (deleted when absent). An edit that changes nothing writes nothing. Two members editing different fields offline both keep their change (#85); `split` and `customAllocation` are one unit and always written together, because the rules need the allocation to cover the split (one alone could meet the other phone's change to its partner and be refused); on two phones the later write replaces both |
| `delete` | same | `delete`. Deleting a settlement undoes it. |

Each write also adds an entry to `spaces/{id}/activity` in the same batch. An edit keeps the previous value of each field that differs, and a delete every field, both read from the cache.

### `FirestoreActivityRepository`

| Method | Path | Operation |
|---|---|---|
| `observeActivity` | `spaces/{id}/activity` where `at >=` 30 days ago, ordered by `at` desc | Listener, retried for a few seconds while refused. The Activity screen groups it by day |

### `FirestoreInvitationRepository`

| Method | Path | Operation |
|---|---|---|
| `observeInvitations` | `invitations` where `spaceId ==` id | Listener, newest first in the app, retried while refused |
| `createInvitation` | `invitations/{code}` | `set` of the new invitation |
| `revokeInvitation` | `invitations/{code}` | `update` of `revoked: true` |

### On the device only

| What | Where |
|---|---|
| The space opened last | Multiplatform Settings, key `last_space_id` (`SettingsLastSpaceRepository`) |
| Scheduled local notifications | Android `SharedPreferences` file `notifications` |
| The push topics this phone follows, one per space (`space-<spaceId>`, ADR 0019) | Multiplatform Settings, key `push_topics` (`SpaceTopicSync`). FCM keeps the subscriptions; no push token is stored in Firestore |

## Queries and indexes

| Screen | Query | Index |
|---|---|---|
| Spaces list | `spaces` where `memberIds` array-contains uid | automatic |
| Members | `spaces/{id}/members` | automatic |
| Items | `spaces/{id}/items` ordered by `createdAt` | automatic |
| Ledger | `spaces/{id}/expenses` | automatic |
| Invitations (owner, admin) | `invitations` where `spaceId ==` id | automatic |
| Member page | `spaces/{id}/completions` where `completedBy ==` uid ordered by `completedAt` desc | composite: `completedBy` asc, `completedAt` desc, in `firebase/firestore.indexes.json` |
| Fairness in settings and member page | `spaces/{id}/completions` where `completedAt >=` the window start | automatic single-field timestamp index |
| Item history | `spaces/{id}/completions` where `itemId ==` id ordered by `completedAt` desc | composite: `itemId` asc, `completedAt` desc, in `firebase/firestore.indexes.json` |
| Activity | `spaces/{id}/activity` where `at >=` the window start ordered by `at` desc | automatic single-field timestamp index |
| Undo (from the cache) | `spaces/{id}/activity` where `at >` an entry's time, and where `planId ==` id | automatic single-field indexes |
| Agenda, only in builds from before [ADR 0027](../adr/0027-calendar-and-tasks-in-one-and-the-assistant-as-a-chat.md) | `spaces/{id}/items` where `status == open` and `modules.schedule.date <=` a date | composite: `status` asc, `modules.schedule.date` asc, in `firebase/firestore.indexes.json` |
