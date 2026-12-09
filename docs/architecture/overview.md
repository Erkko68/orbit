# Architecture overview

## Modules

```mermaid
flowchart LR
    android["androidApp<br/>Application, Activity"] --> shared
    ios["iosApp<br/>SwiftUI entry, Xcode project"] --> shared
    shared["shared<br/>all app code: UI, ViewModels,<br/>domain, data, DI"] --> firebase[("Firebase<br/>Auth · Firestore")]
    server["server<br/>assistant (Python, Docker)"] --> model[("Gemma 4 on Ollama")]
    server -. "checks ID tokens" .-> firebase
    shared -. "POST /interview (Sprint 2)" .-> server
```

| Module | Holds |
|---|---|
| `shared/` | Everything the app does, in Kotlin Multiplatform with Compose Multiplatform UI. `commonMain` by default; `androidMain`/`iosMain` only for what the platforms do differently. |
| `androidApp/` | The Android entry point: starts Koin with the Android context and shows `OrbitNavHost`. |
| `iosApp/` | The Xcode project and SwiftUI entry point, which hosts `MainViewController`. |
| `firebase/` | What is deployed to Firebase: `firestore.rules`, `firebase.json`, and the rules tests in `tests/`. |
| `server/` | The assistant's backend, in Docker on our own server next to its model ([Assistant server](../backend/assistant-server.md), [ADR 0007](../adr/0007-assistant-on-our-own-server.md)). |

## Layers

```mermaid
flowchart TB
    subgraph feature["feature/name"]
        ui["Screen and components<br/>(Compose, stateless)"]
        vm["ViewModel → UiState"]
    end
    subgraph domain["domain (pure Kotlin)"]
        model["Models, validation"]
        repo["Repository interfaces"]
    end
    subgraph data["data"]
        impl["Firestore repositories"]
        mapper["Document mappers"]
    end
    ui -- "one call per user action" --> vm
    vm -- "uiState" --> ui
    vm --> repo
    vm --> model
    impl -. implements .-> repo
    impl --> mapper
    impl --> fs[("Firestore + offline cache")]
```

- **UI** only draws a `UiState` and forwards user actions to its ViewModel. It holds no state of its own ([State and ViewModels](state-and-viewmodels.md)).
- **ViewModels** combine repository flows with what the user typed into one `uiState`, and turn every failure into state.
- **Domain** is plain Kotlin: models, validation (`validateItem`, `validateSignIn`) and the repository interfaces. It knows nothing of Compose, Firebase or Koin.
- `domain/usecase/CalculateBalances.kt` is a pure computation of member balances and minimum-count payment
  proposals from the ledger (#56, [ledger calculation](../data/firestore-schema.md#spacesspaceidexpensesexpenseid)).
  It neither loads nor saves expenses; the Expenses screen consumes it in #57.
- `domain/usecase/SplitExpense.kt` creates equal shares in uid order, validates exact shares against the
  typed total without overflow (#54), and turns weights (2 : 1 : 1) or percentages into cents (#55).
  `core/Money.kt` parses regional amounts directly into Long minor units of the space's currency (ADR 0020); platform formatters display them from exact decimal values, without a floating-point conversion.
- **Data** implements the interfaces against Firestore and maps documents to models. The in-memory fakes that tests use live in `commonTest/…/testing/`, not here.
- `domain/usecase/CalculateFairness.kt` derives current members' exact effort shares from the last 30 days of
  credited completion snapshots (#50, ADR 0016). `member/fairness/FairnessViewModel` supplies the comparison to
  settings and the member page, with loading, failed-read retry and a one-minute time refresh. Effort is an
  optional row on the existing item form, edited in its own sheet with explicit Save.

A dependency only points down: a ViewModel never sees a Firestore class, and the domain never sees a ViewModel.

## Package map

Everything is under `shared/src/commonMain/kotlin/com/orbit/app/`.

| Package | Contents |
|---|---|
| `core/` | What features share: `Load` and `attempt` (reading and writing from a ViewModel), initials, the device language |
| `core/designsystem/` | `theme/` (colors, type, shapes, spacing, motion) and `component/` (every `Orbit…` composable). See [Design system](design-system.md). |
| `core/navigation/` | `Routes.kt` (type-safe routes) and `OrbitNavHost` (the auth gate and the graph) |
| `core/network/` | `Connectivity`, whether the phone can reach the internet (#63) |
| `core/notification/` | Local notifications: the scheduler interface, permission access and the permission flow |
| `core/share/` | `TextSharer`, the system share sheet |
| `domain/model/` | `Space`, `Member`, `Role`, `Item`, `ItemModules` and the modules, `Invitation`, `User`, validation |
| `domain/repository/` | `AuthRepository`, `SpaceRepository`, `ItemRepository`, `InvitationRepository`, `LastSpaceRepository` |
| `domain/usecase/` | Pure calculations: `calculateBalances` derives balances and payment proposals from expenses and current member ids |
| `data/repository/` | `Firebase…`/`Firestore…` implementations, `Firestore.kt` (collection names, field readers, `requireUser`), `WriteLocally.kt`, `RetryWhileRefused.kt` |
| `data/mapper/` | Document classes (`…Documents.kt`) and the functions that map them to and from models |
| `data/auth/` | `GoogleAuthClient`, the platform account picker |
| `di/` | `Koin.kt`: `dataModule`, `featureModule`, and the `platformModule` each platform provides |
| `feature/<name>/` | One feature: `ui/`, `<Name>ViewModel.kt`, `<Name>UiState.kt`, and a subfolder per component with its own ViewModel |

### Features today

Calendar and Tasks share person and kind filters (#107): All, Mine or a member picked in a sheet,
combined with All kinds, Lists (a non-empty checklist), Chores (a rotation) or Bills (a cost module).
Mine and a chosen member match explicit assignees; anyone's or unassigned items appear under All.
Rotation matches its current assignee, including projected future occurrences; filters do not predict turns.
Kinds may overlap. Filtering changes no stored data or permissions. Calendar filters the month's markers,
the picked day's open and completed rows, and the agenda, without changing its selected day.
Tasks filters To do, Done and the candidates for the user's turn card. Completed rows use current item fields.
Calendar places a Filters chip, with the active group count, beside Month/List; its sheet contains both groups.
Tasks shows two labelled Person and Type chips with filter icons, each opening its own choice sheet.
Members are picked in the same sheet, without nesting. Calendar keeps the sheet open until Done or dismissal;
Tasks closes the sheet on selection. Each keyed tab ViewModel keeps its own choices and picker in its UiState when switching tabs;
this is not persistent storage. Names fall back to ids if the decorative member read fails.

Tasks also reads the existing completion history for recurring items. While a recurring item is open, Done shows
one checked, read-only row per completion, labelled with its completion date in the device's time zone. The next
occurrence remains in To do (or the turn card). Tapping a completed row opens the same item and its History.
Once the recurring item is done, Done shows only the item itself with the latest completion date; the individual
events remain in History. This grouping is only visual. Filters apply to the current item's fields, and historical
rows use its current title. Completion dates are not the original scheduled occurrence dates. Reopening a final
item keeps its history. Undoing an individual roll-forward is done from the activity history (#84, ADR 0021): it puts
the schedule and the turn back, and the completion record stays.

Calendar projects recurring scheduled windows into the displayed month and the agenda through the end of the
current week (#270). The projections exist only in memory; there is still one stored item (ADR 0011).
Overdue stored occurrences appear once each. Already completed occurrences are not reconstructed as history.
Rows are keyed by item id and occurrence start date, including overlapping windows. Only the stored occurrence
can be checked; later projections can still open the same item's detail. The ViewModel rechecks the stored date
before completing it. Projections show current item fields, without predicting future rotation or checklist state.

| Feature | Screens and components |
|---|---|
| `auth` | Sign-in and create account (shared `AuthLayout`), and `SessionViewModel`, which decides where the app starts |
| `account` | The account screen: rename, change the password, the assistant's switch and its AI consent, delete the account, sign out |
| `space` | The list of spaces, with one `card/` component per space, and the new-space dialog |
| `spacehome` | One space: its header and tabs, with `items/`, `members/` (the member chips, a member's header and activity, the handover and invitation dialogs) and `settings/` (edit, leave or delete the space) components |
| `item` | One item: its modules as cards, "Add detail", and the schedule editor |
| `expense` | A full-screen create/edit form: payer, date, equal or exact shares, explicit Save, and role-checked deletion |

Empty Calendar days and the Tasks and Expenses destinations offer the existing create flow when it is available. The member list uses the existing invitation flow for someone allowed to invite. Space activity explains what Orbit records automatically. Contextual tips for rotations, item costs, and settling up can be dismissed independently. `SettingsContextualTipRepository` stores each dismissal in local `Settings` by account and tip, so it applies to the account's spaces on that device.

`spacehome/expenses/` owns the space's Expenses destination, laid out as Tricount does: every member's balance, the
user's own first and the only vivid one, under a line that says what a balance is; the payments that settle up the ones
the signed-in user is in (`myPayments`; only who pays can record one, as the rules require); then the ledger, latest
date first. The ledger combines a month (the current device-local month initially), a person (all, the signed-in
user, or a member picked in a sheet), and the existing spending (`EXPENSES`) or reimbursement (`REIMBURSEMENTS`)
filter. The month is `OrbitMonthSelector`, the same head as Calendar's `OrbitMonth`; labelled Person and Type groups keep their chips distinct
when they wrap on narrow screens or with larger text. Person matching includes the payer, saved debt participants and selected zero shares in `customAllocation`;
reimbursements therefore belong to both payer and recipient. Former members remain available by their saved names.
`filterExpenses` uses the expense's `LocalDate`, not its creation timestamp, and preserves the ledger's order.
These selections and the member sheet live in `SpaceExpensesUiState`, backed by the keyed component ViewModel,
so switching tabs keeps them. Empty results keep the controls visible. Balances and Settle up always use the
complete ledger, independently of every filter; changing a filter writes nothing. A ledger
row (`OrbitAmountRow`) shows the title over who paid and the date, and the amount; a reimbursement reads "Bea paid Ana"
with both faces on a tinted row, so it is not mistaken for spending.
The shared add button opens `ExpenseRoute(spaceId)` there; selecting an entry opens the same form with its id.
The expense form has the item's colour header, with the title typed in place and Delete at its end. The body puts the
amount first, then Paid by and Date as rows that open a sheet (the members, the calendar), then Split between with how
much is assigned, and everyone in one vertical list with their share at the end, or an `OrbitAmountField` for it with
custom amounts, so tapping a member includes or excludes them. Save stays at the bottom. It defaults to the signed-in payer, today's date and all current members. An edit starts from
the saved exact shares, including former participants, so opening it never redistributes money. Inputs live
in `ExpenseUiState`; no write happens before Save. Reads expose retry, and writes expose failure and an
in-flight flag. The ledger and form use the existing offline-capable `ExpenseRepository`.

A new expense can start from a photo of its receipt (#78): a "Scan receipt" row above the amount opens a sheet with the camera and the
gallery. The text is recognised on the phone (`ReceiptTextRecognizer`) and `findReceiptTotal` / `findReceiptMerchant` read
the total and the merchant from its lines, in Spanish, Catalan and English. The total replaces the amount, the merchant becomes the title only
while there is none, and nothing is saved until Save. A photo with no text, no total or no camera app says so under the
row and the form works by hand as ever. An edit, a planned cost and a phone that cannot read text have no row.

An existing item with a checklist offers "Add as expense" below its entries (#60). It opens the same expense form
with the item's title, the signed-in payer, today's date and equal shares among all current members. The amount is
left empty and receives focus with the decimal keyboard on opening. Opening or leaving the form writes no expense; Save creates a ledger entry with the source `itemId`,
whose Source activity row links back to the item. `ExpenseRoute.sourceItemId` distinguishes this manual purchase
from planning a cost through `ExpenseRoute.itemId`; the item's checklist and planned cost are not changed.
Above the ledger, `SpaceExpensesViewModel` derives balances and suggested payments with the existing
`calculateBalances(ledger, memberIds)` use case. Current members remain visible at zero; former members
with an outstanding balance use the names in `Space.formerMembers`. Text states whether each person pays,
receives or is settled up, independently of colour. No balance is persisted.

`OrbitAmountRow` and `OrbitTransferRow` display plain values and callbacks; application state stays in the ViewModel.
A balance says in words whether the person gets money back or owes it, so it never depends on colour.

"Mark as paid" opens a confirmation sheet for one suggested payment. Nothing is written on opening or
dismissing it. Confirmation records a `NewExpense` of kind `SETTLEMENT` through `ExpenseRepository.add`,
paid by the debtor with a single share owed by the creditor, a translated title and today's device-local
date. It records a payment already made, not a money transfer. The ViewModel validates the entry and uses
`attempt`; an in-flight flag blocks repeat submissions and a failed write keeps the confirmation open for
retry. If the selected payment no longer belongs to the latest suggestions, confirmation is disabled and
the user must choose an updated payment. The ledger listener recalculates the result, including offline
cache updates. Deleting the settlement through the existing expense form restores its effect on the debt.

Tests cover reactive balances, confirmation/cancellation, failed writes, retries and duplicate submission protection.
UI tests exercise settling up, row alignment, large text and the four translated label sets. Android emulator tests
check real text bounds with fake values. The user reports correct Android operation with real Firebase; iOS CI remains pending.

The exact-share mode is labelled "Custom amounts" in the form. In it and in Percentages a share is manual or
automatic (#283): an automatic share shows its amount greyed in an empty field, typing fixes it, the undo icon in
the field releases it, and the automatic people divide what the fixed ones leave. `ExpenseUiState.splitProgress` says how much is assigned, missing or over, with no second stored
total. Someone left out keeps their draft and status until the mode changes.

Percentages and Weights (#55) are two more split modes beside them. Each row types a percentage or a whole weight
and shows the amount it comes to. The automatic percentage is the exact remainder, never its rounded label. Custom
amounts round only among automatic people; mixed percentages floor each part and give the leftover cents by uid to
parts that had a fraction. Weights and fully manual percentages keep #55's rounding. Everything is integer cents.

Switching between Custom amounts and Percentages converts what is on screen, so a round trip may move a cent, and
keeps who is automatic. Coming from Equal everyone is automatic, from Weights everyone is manual. A split that is not
valid yet cannot be converted: the mode stays, with an error. The optional `customAllocation` map stores who is
selected and automatic beside the cent split (ADR 0013). Reopening shows the saved cents in Custom amounts, and they
change only when the amount, the people or a share does.

### Personal data export (#114)

The account offers a JSON export, with all five categories selected initially: profile, current memberships,
items, completion/reopening events and expenses. At least one category must be selected. The sheet explains
before export that only currently accessible spaces are included: former memberships, inaccessible spaces and
deleted records cannot be recovered. Shared records can include other members' identifiers.

`ExportDataViewModel` owns the selection, progress, failure and retry. `PersonalDataRepository` reads from the
server, so an internet connection is required; any failed read aborts the export. Profile metadata and membership
metadata (including join time) are read directly rather than reconstructed from the UI models. Items
are selected by `createdBy`, completion and reopening events by `completedBy`, without the history screens'
ten-entry limit. At the user's request, expenses extend the issue's original creator-only criterion: an entry is
included when the user created it, paid it, or appears in `split` or `customAllocation`, including zero shares.
This also covers settlements involving the user. Other members' unrelated expenses are excluded. Unselected categories are
omitted; a selected category with no records is an empty array. Records include their space id, name and currency,
amounts remain integer minor units, and timestamps are UTC ISO strings. The file records its schema version,
generation time and scope; sequential reads are not an atomic snapshot. Data changing during an export can therefore
reflect different read times. The export is not a restorable backup or a historical archive of inaccessible data.

The platform `expect`/`actual` file sharer writes a temporary UTF-8 `.json` file and opens system sharing. Android
uses a non-exported `FileProvider`, limited to the export cache directory, and a temporary read grant; old exports
are expired on a later export. iOS shares a temporary file URL, with a popover anchor on iPad. Orbit never uploads
the file; the user chooses the destination. Opening sharing does not mean that the file was sent or saved.
Closing the export sheet cancels unfinished work and resets the selection.

## Dependency injection

Koin wires everything in `di/Koin.kt`. `initKoin()` starts `platformModule`, `dataModule` (Firebase, the repositories bound to their interfaces, Multiplatform Settings) and `featureModule` (every ViewModel with `viewModelOf`). A ViewModel that needs an id gets it through `parametersOf` from its composable.

Each platform's `platformModule` provides what differs: the Google account picker, the share sheet, the notification scheduler and the notification permission. Android also keeps track of the current activity (`ActivityProvider`) for the account picker.

## Navigation

`OrbitNavHost` is the auth gate. `SessionViewModel.start` is `null` until it knows where to go, then one of:

```mermaid
stateDiagram-v2
    [*] --> Unknown
    Unknown --> SignIn: signed out
    Unknown --> Space: signed in, last space still theirs
    Unknown --> Spaces: signed in, otherwise
    SignIn --> CreateAccount
    CreateAccount --> SignIn: back
    Spaces --> Space: open a space
    Spaces --> Account
    Space --> Item: open an item
    Space --> Expense: add or edit an expense
    Space --> Spaces: switch space
```

Signing in or out rebuilds the graph with a fresh back stack, so there is never a way back across the gate. Routes are `@Serializable` classes in `Routes.kt`.

## One change, end to end

Saving an item's schedule, from the tap to the other member's phone:

```mermaid
sequenceDiagram
    actor Ana
    participant UI as ItemScreen
    participant VM as ItemViewModel
    participant Repo as FirestoreItemRepository
    participant Cache as Firestore cache
    participant Server as Firestore
    participant Ben as Ben's phone
    Ana->>UI: taps Save in the schedule editor
    UI->>VM: saveSchedule()
    VM->>VM: submitting = true
    VM->>Repo: setModule(spaceId, itemId, schedule)
    Repo->>Cache: update modules.schedule only
    Cache-->>VM: listener emits the changed item
    Cache->>Server: sends the write (now, or once online)
    Repo-->>VM: returns (confirmed, or after 3 s offline)
    VM->>VM: submitting = false
    Server-->>Ben: listener emits the changed item
```

The write shows on Ana's screen at once from the cache, works offline, and reaches every other member through their listeners. The rules check it on the server ([security rules](../data/security-rules.md)).

## Platform code

`expect`/`actual` only where the platforms really differ:

| What | Android | iOS |
|---|---|---|
| Google sign-in | Credential Manager (`AndroidGoogleAuthClient`) | The Google Sign-In SDK in Swift (`GoogleSignInBridge.swift`), called through `IosGoogleAuthClient` |
| Local notifications | `AlarmManager`, with receivers that show them and restore them after a reboot | `UNUserNotificationCenter`, which keeps them across reboots, and a delegate that shows them with the app open |
| Notification permission | The runtime permission prompt | `requestAuthorization`, asked once per install |
| Share sheet | `ACTION_SEND` chooser | `UIActivityViewController` |
| Device language | `Locale.getDefault()` | `NSLocale.currentLocale` |
| Connectivity | `ConnectivityManager` default network callback (`AndroidConnectivity`) | `NWPathMonitor` (`IosConnectivity`) |
| Receipt photo | The system camera (`TakePicture`) and photo picker (`PickVisualMedia`): no camera permission, because the user takes or chooses the photo. It is written to the cache through the exports `FileProvider` and deleted once read (`rememberReceiptImagePicker`) | Not yet (#334): `isAvailable()` is false and the form does not offer it |
| Receipt text recognition | ML Kit Text Recognition with the model bundled in the app (`AndroidReceiptTextRecognizer`) | Vision, in #334 |

iOS is built and tested on the simulator only; see the README for why.

## Reminder repeats (#101)

Reminder follows the same confirmation pattern as When and Effort: its sheet edits a ViewModel draft. Add reminder returns to the list without writing; Save persists the complete reminder module and closes the sheet. Closing without Save discards the draft, a failed Save keeps it for retry, and an in-progress write disables another Save. On a new item, Save only updates the local form until Create. Only confirmed reminders reach notification sync.

The item form keeps the existing independently removable offsets and adds one optional repeat after the deadline: hourly or daily at the same local time. `NextReminder` calculates the next future slot, skipping missed ones; `ReminderSync` selects open items assigned to the signed-in user or to anyone. Completing/deleting an item, removing the reminder, leaving the space or signing out cancels its notifications. A completed recurring occurrence follows its new schedule instead.

Android persists and rearms a single alarm for each repeat, restores it after reboot or a clock/time-zone change, and uses the existing FCM resync for remote edits. iOS renews a bounded queue of one-shot notifications whenever reminder sync runs, including app launch and foreground entry: remaining slots below 60 pending requests go to the earliest repetitions. `OrbitNavHost` forwards resume to `SessionViewModel`, which refreshes the reminder reads even when the process stayed alive. This queue may run out while the app stays closed, and iOS learns remote changes when Orbit next opens. The sheet explains the limitation; [ADR 0023](../adr/0023-reminder-repeats-and-ios-queue.md) records the choice. System permissions and power restrictions still apply.
