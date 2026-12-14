# How the features work

The [architecture overview](overview.md) says where code lives; this page says what each feature does and the rules behind it. The stored shape is in the [Firestore schema](../data/firestore-schema.md), who may do what in [Security rules and roles](../data/security-rules.md), and why in the [ADRs](../adr/README.md).

## Tasks and Calendar

**Filters (#107).** Calendar and Tasks share a person filter and a kind filter. Filtering changes no stored data or permission.

| Filter | Choices | Matches |
|---|---|---|
| Person | All, Mine, or a member picked in a sheet | Mine and a member match explicit assignees. Anyone's and unassigned items appear under All. A rotation matches its current assignee, projections included; filters never predict turns |
| Type | All kinds, Lists, Chores, Bills | Lists have a non-empty checklist, Chores a rotation, Bills a cost module. Kinds may overlap |

- Calendar filters the month's markers, the picked day's open and completed rows and the agenda, and keeps its selected day. The filter button beside Month | List counts the active filters; its sheet holds both groups and stays open until Done.
- Tasks filters To do, Done and the candidates for the user's turn card. Mine | All is a switch on the page; the filter button opens the same sheet for a member or a kind and counts only what the switch does not show. Completed rows use the item's current fields.
- Expenses filters the ledger only, never the balances or the payments, through the same kind of button and sheet: whose entries, which kind, or one member's.
- Each keyed tab ViewModel keeps its choices in its `UiState` when the user switches tabs. They are not stored. Names fall back to ids if the decorative member read fails.

**Recurring history.** While a recurring item is open, Done shows one checked, read-only row per completion, labelled with its completion date in the device's time zone. The next occurrence stays in To do (or the turn card). Tapping a row opens the item and its History. Once the item is done, Done shows only the item with its latest completion date; the events remain in History. The grouping is visual only, rows use the current title, and a completion date is not the scheduled date. Reopening a final item keeps its history. Undoing one roll-forward is done from the activity history (#84, [ADR 0021](../adr/0021-undo-from-the-history.md)): it puts the schedule and the turn back, and the completion record stays.

**Projections (#270).** Calendar projects recurring windows into the displayed month and the agenda through the end of the current week. They exist only in memory: there is still one stored item ([ADR 0011](../adr/0011-a-recurring-item-rolls-forward.md)). Overdue stored occurrences appear once each; completed ones are not rebuilt as history. Rows are keyed by item id and occurrence start date, so overlapping windows stay apart. A calendar row only opens the item, stored occurrence or projection alike: it is completed from the item. Projections show current fields and predict no rotation or checklist state.

**Fairness (#50, [ADR 0016](../adr/0016-effort-per-occurrence.md)).** `CalculateFairness` derives each current member's exact share of effort from the last 30 days of credited completions. `member/fairness/FairnessViewModel` supplies it to the settings and the member page, with loading, a retry on a failed read and a one-minute refresh. Effort is an optional row on the item form, edited in its own sheet with an explicit Save.

## Items and reminders

An item is one form ([ADR 0010](../adr/0010-standard-navigation-and-one-item-form.md)): modules shown as rows, "Add detail", and sheets with an explicit Save (When, Reminder, Effort, Who, checklist). Closing a sheet without Save discards its draft; on a new item Save only updates the local form until Create. Who stages assignment and rotation together until Save. An item someone else gave you opens with a card that says who, with Accept and Decline (`ItemReplyCard`, #91, [ADR 0026](../adr/0026-assignment-acceptance.md)); declining a rotation's turn only passes it on, and the Who row says who declined an item left with no one by name. During a save, changes and dismissal are blocked; failure retains the editor for retry. Nested Back returns to the parent editor without confirming it ([confirmation contract](state-and-viewmodels.md#confirming-and-cancelling-task-details)).

**Reminders and repeats (#101, [ADR 0023](../adr/0023-reminder-repeats-and-ios-queue.md)).** The item keeps independently removable offsets before its deadline and adds one optional repeat after it, hourly or daily at the same local time. A failed Save keeps the draft; a write in progress disables another Save. Only confirmed reminders reach notification sync.

- `NextReminder` finds the next future slot and skips missed ones. `ReminderSync` selects open items assigned to the signed-in user or to anyone.
- Completing or deleting an item, removing the reminder, leaving the space or signing out cancels its notifications. A completed recurring occurrence follows its new schedule.
- Android persists and rearms one alarm per repeat, restores it after a reboot or a clock or time-zone change, and learns remote edits from the FCM resync.
- iOS renews a bounded queue of one-shot notifications whenever reminder sync runs (launch, foreground, edits), giving the earliest repeats the slots left below 60 pending requests. The queue can run out while the app stays closed, and iOS learns remote changes when Orbit next opens. The sheet says so. `OrbitNavHost` forwards resume to `SessionViewModel`, which refreshes the reminder reads even when the process stayed alive.

## Expenses

The Expenses destination (`spacehome/expenses/`) is laid out as Tricount is. From the top:

1. Every member's balance, the signed-in user's first and the only vivid one, under a line that says what a balance is.
2. The payments that settle up the ones the user is in (`myPayments`; only who pays can record one, as the rules require).
3. The ledger, latest date first.

The shared add button opens `ExpenseRoute(spaceId)`; selecting an entry opens the same form with its id.

**Balances.** `SpaceExpensesViewModel` derives balances and suggested payments with `calculateBalances(ledger, memberIds)` ([ADR 0003](../adr/0003-balances-on-device.md), #56). Current members stay visible at zero; former members with a balance use the names in `Space.formerMembers`. Text says whether each person pays, receives or is settled up, so colour never carries the meaning. Nothing is persisted. `OrbitAmountRow` and `OrbitTransferRow` take plain values and callbacks.

**Ledger filters.** A month (the device-local current month first), a person (all, the user, or a member picked in a sheet) and a type (`EXPENSES` or `REIMBURSEMENTS`).

- The month is an `OrbitMonthSelector`, the same head as Calendar's `OrbitMonth`.
- A person matches the payer, saved debt participants and selected zero shares in `customAllocation`, so a reimbursement belongs to both payer and recipient. Former members stay available by their saved names.
- `filterExpenses` uses the expense's `LocalDate`, not its creation time, and keeps the ledger's order.
- The choices live in `SpaceExpensesUiState`, so switching tabs keeps them. Empty results keep the controls. Balances and Settle up always use the complete ledger; a filter writes nothing.
- A ledger row (`OrbitAmountRow`) shows the title over who paid and the date, and the amount. A reimbursement reads "Bea paid Ana" with both faces on a tinted row.

**The form.** It has the item's colour header, with the title typed in place and Delete at its end. Then the amount, Paid by and Date (rows that open a sheet), and Split between with how much is assigned. Everyone is one vertical list with their share at the end, or an `OrbitAmountField` with custom amounts; tapping a member includes or excludes them. Save stays at the bottom. It defaults to the signed-in payer, today and all current members. Editing starts from the saved exact shares, former participants included, so opening it never redistributes money. Inputs live in `ExpenseUiState` and nothing is written before Save. Reads offer retry; writes expose failure and an in-flight flag. `core/Money.kt` parses regional amounts into `Long` minor units of the space's currency ([ADR 0020](../adr/0020-one-currency-per-space.md)).

**Split modes (#54, #55, #283, #99).** `domain/usecase/SplitExpense.kt` does the maths, in integer cents.

| Mode | Each row | Rounding |
|---|---|---|
| Equal | Nothing to type | Equal shares in uid order |
| Custom amounts | An amount | Rounds only among automatic people. Exact shares are checked against the total without overflow |
| Percentages | A percentage, with the amount it comes to | The automatic one is the exact remainder. With mixed ones each part floors and the leftover cents go by uid to parts that had a fraction |
| Weights | A whole weight | Fully manual percentages and weights share one rounding rule (#55) |
| By line | No list of people: each receipt line shows who had it | Each line is split equally between who had it (everyone in the split unless the line says), leftover cents by uid. Valid only when the lines add up to the amount |

- In Custom amounts and Percentages a share is manual or automatic: an automatic share shows its amount greyed in an empty field, typing fixes it, the undo icon releases it, and the automatic people divide what the fixed ones leave. `ExpenseUiState.splitProgress` (from the domain `SplitDraft`, which turns what `SharesDraft` holds as typed into cents) says how much is assigned, missing or over; there is no second stored total.
- Switching between Custom amounts and Percentages converts what is on screen, so a round trip may move a cent, and keeps who is automatic. From Equal everyone is automatic; from Weights everyone is manual. A split that is not valid yet cannot be converted: the mode stays, with an error. Someone left out keeps their draft until the mode changes.
- The optional `customAllocation` map stores who is selected and automatic beside the cents ([ADR 0013](../adr/0013-expense-allocation-intent.md)). Reopening shows the saved cents in Custom amounts; they change only when the amount, the people or a share does.

**Settle up.** "Mark as paid" opens a confirmation sheet for one suggested payment; opening or dismissing it writes nothing. Confirming records a `SETTLEMENT` through `ExpenseRepository.add`: paid by the debtor, one share owed by the creditor, a translated title and today's device-local date. It records a payment already made, not a transfer. The ViewModel validates and uses `attempt`; an in-flight flag blocks repeats and a failed write keeps the sheet open. If the payment is no longer among the latest suggestions, confirming is disabled until the user picks an updated one. The ledger listener recalculates, offline cache included. Deleting the settlement in the form restores the debt.

**Add as expense (#60).** An item with a checklist offers "Add as expense" below its entries. It opens the form with the item's title, the signed-in payer, today and equal shares among all current members. The amount is empty and focused. Leaving writes nothing; Save creates a ledger entry with the source `itemId`, whose Source activity row links back. `ExpenseRoute.sourceItemId` marks this manual purchase, apart from planning a cost through `ExpenseRoute.itemId`; the item's checklist and planned cost do not change.

**Scanning a receipt (#78, #98, [ADR 0024](../adr/0024-receipt-lines-read-on-the-phone.md)).** A new expense can start from a photo: a "Scan receipt" row above the amount opens a sheet with the camera and the gallery. An edit, a planned cost and a phone that cannot read text have no row.

- Text is recognised on the phone (`ReceiptTextRecognizer`): ML Kit on Android, Vision on iOS. The image never leaves the phone, and there is no network call and no assistant quota.
- The recogniser returns each line with its bounding box and angle. `readReceipt` (`domain/usecase/ReadReceipt.kt`) rebuilds the printed rows from the boxes, because a names column and a prices column come back as separate blocks. On a tilted photo the lines are turned back by their median angle first, so a row stays a row. Rules then read the receipt, in Spanish, Catalan and English:
  - The **merchant** is the first of the top five rows with more letters than digits.
  - The **total** is the largest row with a total word, never a subtotal, change or paid row.
  - The **items** are the rows above the total that end in an amount, minus sums, tax and payments. A leading count or "x2" is the quantity. A weighed row takes its name from the row above. A discount row is a line below zero.
- The total replaces the amount, and the merchant becomes the title only while there is none. The form lists the lines in an "On the receipt" group for review: tap a line to edit or remove it in a sheet, "Add a line" adds one, and a "To check" row shows any difference between the lines and the amount.
- Lines can also be typed by hand with no scan: the section always shows its add row. A line has a name, how many and a price, and while the split is By line, who had it.
- The lines are never saved. They check the total, and By line turns them into each person's share, saved as exact cents. Nothing is saved until Save. A photo with no text, no total or no camera app says so under the row and the form works by hand.

**Ticking what a receipt bought (#100).** After Save writes a new expense that has receipt lines, `ExpenseViewModel` looks for the open entries of the space's lists that the lines seem to have bought, and opens a sheet with them all ticked instead of closing. Nothing on the lists changes until the user confirms.

- `matchBoughtEntries` (`domain/usecase/MatchBoughtEntries.kt`) matches by whole words: every word of the entry must be a word of one line, ignoring case and accents (`ñ` and `ç` fold too). "leche" is on "LECHE ENTERA 1L"; "sal" is not on "salmón". Discount lines are not purchases. Only open items and unticked entries count, and only lists the member can tick (`doableBy`).
- Confirm ticks the entries still ticked in the sheet, through `ItemRepository.setEntryChecked`. A list whose open entries are all ticked is completed, as ticking the last entry does in the item (ADR 0008). A list with a planned cost is ticked but not completed, because completing it would add its expense again (ADR 0014).
- The expense is already saved when the sheet opens: closing it leaves the lists as they were. Looking for entries only decorates the saved expense, so a failed read closes the screen as before. A tick or a completion that fails stays in the sheet with an error, to try again.
- Lines typed by hand offer the same as scanned ones.

Tests cover reactive balances, confirmation and cancellation, failed writes, retries and duplicate submissions. UI tests exercise settling up, row alignment, large text and the four translated label sets.

## Assistant

The assistant interviews the user and proposes a plan; nothing is saved until the user confirms, and every flow has a manual path ([ADR 0007](../adr/0007-assistant-on-our-own-server.md), [server](../backend/assistant-server.md)).

| Flow | Where | What happens |
|---|---|---|
| Interview (#44, #77) | `InterviewRoute(spaceId)` | One question per `POST /interview` call, typed or dictated ([ADR 0006](../adr/0006-dictation-through-the-platform-recognisers.md)), then a plan. Without a space id it sets up a new space |
| Review (#75, #76) | `PlanReviewRoute(spaceId)` | A board of the proposals; only what the user confirms is saved |
| Ask for a change (#88) | `planreview/` | A typed or dictated request under the proposals, through `POST /adjust-plan`. The board marks each proposal new, changed or removed; a removed one stays until the next change, and its check keeps it |
| Quick add (#93) | `spacehome/quickadd/` | One typed line through `POST /quick-add`. One item opens in the item form, filled in; several go to the review board |
| Tidy up (#96) | `tidyup/`, from quick add and the space's settings | Proposes deleting open items that look forgotten or repeated, in the review sheet of a removal the assistant proposes (#89). `suggestRemovals` in the domain finds them on the phone, so it needs no model, quota or consent |
| Templates (#105) | `TemplatesRoute` | The templates a new space can start from |
| Consent | `assistant/consent/`, the account | The AI consent sheet and the assistant's switch. A spent quota or the kill switch leaves the manual path |

`ServerAssistantRepository` calls the server with the user's ID token. `ProposalMapper` checks each item again with `validateItem` before it reaches the board.

**Plan sanity checks (#86).** `checkPlan` in the domain compares the current proposals with the space's open items.
Each proposal row shows its own advisory warnings: a duplicate title and schedule, unusually high weekly planned
effort, a reminder advance after the deadline, or a rotation whose remaining participants are all away at the
deadline. They never disable acceptance or confirmation. Checks recalculate after edits, removals, adjustments,
accepting a removed proposal again, and live changes in the space. A failed items/members read says the checks
are unavailable and offers retry; it never silently treats missing context as an empty space. Confirmation remains
available during loading or failure. A new space uses its prospective owner and reads no nonexistent items collection.

The manual item's form and Who/When/Reminder drafts use `scheduleWarnings` too, showing scheduling problems before
Save without changing validation, permissions, the rotation fallback or persistence. Closing the editor discards its
preview with the draft. Repeating reminders after the deadline (#101) are valid; only a negative advance is flagged.
The weekly estimate, duplicate matching and limitations are specified in [ADR 0025](../adr/0025-advisory-plan-checks.md).

**Tidy up (#96).** `suggestRemovals` proposes, among the open items the user may delete: an item whose deadline is more
than four weeks past; all but one of the items that share a title and schedule (the same key as `checkPlan`), keeping
the one used last; and a list without a date. The first and the last only when the item is older than four weeks and the
space's history has no change to it since. Everything starts ticked, and nothing is deleted before the user confirms.

## Notifications

- **Local reminders** are scheduled by each phone (`core/notification/`: `NotificationScheduler`, `ReminderSync`, `RepeatQueue`). See Items and reminders for repeats.
- **Push (#102, #90, [ADR 0019](../adr/0019-item-changes-pushed-through-fcm-topics.md)).** Each Android phone follows `space-<spaceId>` for its spaces (`SpaceTopicSync`, `PushTopics`). After an item write reaches Firestore, `ItemChangePush` calls the server's `POST /changes`; the server sends an ids-only data message to the topic. `OrbitMessagingService` hands it to `ReceivedChanges`, which reads the item, resyncs reminders and shows one notice at most: "Ana completed Dinner", or a new assignment or rotation turn, which wins over a completion. A decline carries `declinedTo`, the uid of whoever assigned the item, who gets "Ben declined Dinner" (#91). The last 128 shown changes are remembered to suppress duplicates. iOS sends changes but receives none until there is an APNs key.
- **Permission.** `core/notification/permission/` asks for notification permission in context; each platform's `NotificationPermissionPrompt` shows the system prompt, once per install on iOS.

## Space and members

- **Spaces** (`space/`, `newspace/`): the list, one `card/` ViewModel per space, and the new-space screen, which also joins with a code or link.
- **A space** (`spacehome/`): the bottom bar ([ADR 0005](../adr/0005-bottom-bar-inside-a-space.md)) with Calendar (`calendar/`), Tasks (`items/`) and Expenses (`expenses/`).
- **Settings** (`spacesettings/`): name, colour, currency ([ADR 0020](../adr/0020-one-currency-per-space.md)), the "Members can" switches, invitations (`invite/`), leaving, handing over and deleting ([ADR 0004](../adr/0004-leaving-and-handing-over-a-space.md)).
- **Permissions (#80, [ADR 0022](../adr/0022-what-members-may-do.md)).** The owner and admins decide what members may do (`plan`, `expenses`, `invite`). `Permissions.forRole` answers in the app, `Item.editableBy` and `Item.doableBy` for one item, and `firestore.rules` enforces the same table. Screens read `can…` properties of their `UiState`.
- **Members** (`member/`): a member's page with their role, fairness, away status and activity.
- **Activity and undo (#83, #84, [ADR 0018](../adr/0018-activity-history.md), [ADR 0021](../adr/0021-undo-from-the-history.md)).** The space's last 30 days, from its settings (`ActivityRoute`). Each change writes its entry in the same batch; Undo writes the opposite change while nothing has changed its target since.

## Account and data export

`account/` holds rename, password change, connecting Google, the assistant switch and consent, sign-out and account deletion. See [Authentication](authentication.md).

**Personal data export (#114).** The account offers a JSON export of five categories, all selected at first and at least one required: profile, current memberships, items, completion and reopening events, and expenses. Before exporting, the sheet says that only currently accessible spaces are included and that shared records can include other members' identifiers.

- `ExportDataViewModel` owns the selection, progress, failure and retry. `PersonalDataRepository` reads from the server, so a connection is required, and any failed read aborts the export.
- Items are selected by `createdBy`, events by `completedBy`, without the history screens' ten-entry limit. An expense is included when the user created it, paid it or appears in `split` or `customAllocation`, including zero shares and settlements. This extends the issue's original creator-only rule at the user's request.
- Unselected categories are omitted; a selected one with no records is an empty array. Records carry their space id, name and currency, amounts stay integer minor units and timestamps are UTC ISO strings. The file records its schema version, generation time and scope. Reads are sequential, not one snapshot, and the file is not a restorable backup.
- A platform `expect`/`actual` writes a temporary UTF-8 `.json` file and opens system sharing. Android uses a non-exported `FileProvider` limited to the export cache and a temporary read grant; old exports expire on the next export. iOS shares a file URL, with a popover anchor on iPad. Orbit never uploads the file, and opening sharing does not mean it was saved. Closing the sheet cancels unfinished work and resets the selection.

## Tips and empty states

Empty Calendar days and the Tasks and Expenses destinations offer the existing create flow when it is available. The member list uses the invitation flow for someone allowed to invite, and space activity explains what Orbit records automatically. Contextual tips for rotations, item costs and settling up can be dismissed independently: `SettingsContextualTipRepository` stores each dismissal in local `Settings` by account and tip, so it holds for the account's spaces on that device.
