# Architecture overview

What each feature does is in [How the features work](features.md). This page is about how the code is arranged.

## Modules

```mermaid
flowchart LR
    android["androidApp<br/>Application, Activity"] --> shared
    ios["iosApp<br/>SwiftUI entry, Xcode project"] --> shared
    shared["shared<br/>all app code: UI, ViewModels,<br/>domain, data, DI"] --> firebase[("Firebase<br/>Auth · Firestore")]
    server["server<br/>assistant (Python, Docker)"] --> model[("Gemma 4 on Ollama")]
    server -. "checks ID tokens,<br/>reads membership" .-> firebase
    shared -. "POST /interview<br/>POST /quick-add<br/>POST /changes" .-> server
    server -. "FCM topic messages" .-> fcm[("Firebase Cloud Messaging")]
    fcm -. "item changes" .-> shared
```

| Module | Holds |
|---|---|
| `shared/` | Everything the app does, in Kotlin Multiplatform with Compose Multiplatform UI. `commonMain` by default; `androidMain`/`iosMain` only for what the platforms do differently. |
| `androidApp/` | The Android entry point: starts Koin with the Android context and shows `OrbitNavHost`. |
| `iosApp/` | The Xcode project and SwiftUI entry point, which hosts `MainViewController`. |
| `firebase/` | What is deployed to Firebase: `firestore.rules`, `firebase.json`, and the rules tests in `tests/`. |
| `server/` | The assistant's backend, in Docker on our own server next to its model. It also pushes item changes to members' phones. See [Assistant server](../backend/assistant-server.md), [ADR 0007](../adr/0007-assistant-on-our-own-server.md) and [ADR 0019](../adr/0019-item-changes-pushed-through-fcm-topics.md). |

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
        usecase["Use cases"]
    end
    subgraph data["data"]
        impl["Firestore repositories"]
        mapper["Document mappers"]
    end
    ui -- "one call per user action" --> vm
    vm -- "uiState" --> ui
    vm --> repo
    vm --> model
    vm --> usecase
    impl -. implements .-> repo
    impl --> mapper
    impl --> fs[("Firestore + offline cache")]
```

- **UI** only draws a `UiState` and forwards user actions to its ViewModel. It holds no state of its own ([State and ViewModels](state-and-viewmodels.md)).
- **ViewModels** combine repository flows with what the user typed into one `uiState`, and turn every failure into state.
- **Domain** is plain Kotlin: models, validation (`validateItem`, `validateSignIn`), the repository interfaces and use cases. A computation that is a pure function of stored data, such as balances ([ADR 0003](../adr/0003-balances-on-device.md)), is a use case here, not server code. It knows nothing of Compose, Firebase or Koin.
- **Data** implements the interfaces against Firestore and maps documents to models. The in-memory fakes that tests use live in `commonTest/…/testing/`, not here.

A dependency only points down: a ViewModel never sees a Firestore class, and the domain never sees a ViewModel.

## Package map

Everything is under `shared/src/commonMain/kotlin/com/orbit/app/`.

| Package | Contents |
|---|---|
| `core/` | What features share: `Load` and `attempt` (reading and writing from a ViewModel), `Money` (amounts in minor units), `PlanDraft` and `PendingInvitation` (hand-offs between screens), initials, the device language and date |
| `core/designsystem/` | `theme/` (colors, type, shapes, spacing, motion) and `component/` (every `Orbit…` composable). See [Design system](design-system.md). |
| `core/navigation/` | `Routes.kt` (type-safe routes), `OrbitNavHost` (the auth gate and the graph) and `PlannedCost` |
| `core/network/` | `Connectivity`, whether the phone can reach the internet (#63) |
| `core/notification/` | Local reminders (`NotificationScheduler`, `ReminderSync`, `RepeatQueue`), push (`PushTopics`, `SpaceTopicSync`, `ReceivedChanges`), and the permission flow (`permission/`, `NotificationAccess`) |
| `core/receipt/` | `ReceiptImagePicker` and `ReceiptTextRecognizer`: the receipt photo and the text read from it |
| `core/share/` | `TextSharer`, the system share sheet, and `JsonFileSharer` for the data export |
| `core/speech/` | `Dictation` and its permission prompt, for the assistant |
| `domain/model/` | `Space`, `Member`, `Role`, `Permissions`, `Item`, `ItemModules`, `Expense`, `Completion`, `Activity`, `Invitation`, `User`, `Plan` and `Interview` (the assistant's proposals), `Currency`, and validation |
| `domain/repository/` | One interface per aggregate: `AuthRepository`, `SpaceRepository`, `ItemRepository`, `ExpenseRepository`, `ActivityRepository`, `UndoRepository`, `InvitationRepository`, `PlanRepository`, `AssistantRepository`, `PersonalDataRepository`, `ContextualTipRepository`, `LastSpaceRepository` |
| `domain/usecase/` | Pure calculations: balances (`CalculateBalances`), splits (`SplitExpense`), fairness (`CalculateFairness`), expense and item filters, recurrence and turns (`NextOccurrence`, `NextTurn`, `NextReminder`, `NewAssignees`), `ItemCostExpense`, `ReceiptTotal`, `MatchBoughtEntries`, `Undo` and `CloseAccount` |
| `data/repository/` | `Firebase…`/`Firestore…` implementations, `ServerAssistantRepository`, `ItemChangePush` (calls the server's `/changes`), the `Settings` repositories, and `Firestore.kt` (collection names, field readers, `requireUser`), `WriteLocally.kt`, `RetryWhileRefused.kt` |
| `data/mapper/` | Document classes (`…Documents.kt`) and the functions that map them to and from models, including the assistant's replies |
| `data/auth/` | `GoogleAuthClient`, the platform account picker |
| `di/` | `Koin.kt`: `dataModule`, `featureModule`, and the `platformModule` each platform provides |
| `feature/<name>/` | One feature: `ui/`, `<Name>ViewModel.kt`, `<Name>UiState.kt`, and a subfolder per component with its own ViewModel |

### Features

Every folder in `feature/`. What they do, and the rules behind them, is in [How the features work](features.md).

| Feature | Holds |
|---|---|
| `auth` | Sign-in, create account and `SessionViewModel`, which decides where the app starts |
| `account` | The account screen, and `export/` for the personal data export |
| `space` | The list of spaces, with a `card/` per space |
| `newspace` | Create a space, or join one with a code |
| `spacetemplate` | The templates a new space can start from |
| `spacehome` | One space: header, bottom bar, and the `items/` (Tasks), `calendar/` (its month) and `expenses/` components |
| `spacesettings` | A space's settings, and `invite/` |
| `member` | A member's page, with `fairness/`, `away/` and `activity/` |
| `activity` | The space's activity history, with undo |
| `item` | One item: its modules as cards, the schedule, reminder, effort and checklist editors, and `history/` |
| `expense` | The expense form: payer, date, split, and receipt scan |
| `completed` | What is done in a space, by day |
| `assistant` | The chat and its plan, `consent/` and `dictation/` |
| `planreview` | The board where the user confirms a template's plan |
| `contextualtip` | The dismissible tips |

## Dependency injection

Koin wires everything in `di/Koin.kt`. `initKoin()` starts `platformModule`, `dataModule` (Firebase, the repositories bound to their interfaces, Multiplatform Settings, reminder sync and push) and `featureModule` (every ViewModel with `viewModelOf`). A ViewModel that needs an id gets it through `parametersOf` from its composable.

Each platform's `platformModule` provides what differs: the Google account picker, the share sheets, dictation, the notification scheduler, access and permission, the push topics, connectivity, and the receipt photo and text recognition. Android also keeps track of the current activity (`ActivityProvider`) for the account picker.

## Navigation

`OrbitNavHost` is the auth gate. `SessionViewModel.start` is `null` until it knows where to go, then one of:

```mermaid
stateDiagram-v2
    [*] --> Unknown
    Unknown --> SignIn: signed out
    Unknown --> SpaceHome: signed in, last space still theirs
    Unknown --> Spaces: signed in, otherwise
    SignIn --> CreateAccount
    CreateAccount --> SignIn: back
    Spaces --> SpaceHome: open a space
    Spaces --> Account
    Spaces --> NewSpace
    Spaces --> Templates
    Spaces --> NewSpacePlan: assistant
    NewSpace --> SpaceHome: created or joined
    NewSpace --> NewSpacePlan
    Templates --> PlanReview
    NewSpacePlan --> SpaceHome: saved
    PlanReview --> SpaceHome: saved
    PlanReview --> Item: open a proposal
    SpaceHome --> Item: open or add an item
    SpaceHome --> Expense: open or add an expense
    SpaceHome --> Completed
    Completed --> Item
    SpaceHome --> SpaceSettings
    SpaceHome --> Account
    SpaceHome --> Spaces: switch space
    SpaceSettings --> Member
    SpaceSettings --> Activity
    Member --> Item
    Item --> Expense: plan a cost
    Expense --> Item: a source item
```

Signing in or out rebuilds the graph with a fresh back stack, so there is never a way back across the gate. Routes are `@Serializable` classes in `Routes.kt`: a place the user goes is a route on the stack ([ADR 0010](../adr/0010-standard-navigation-and-one-item-form.md)).

Each route reaches the controller through a `Navigator` for its own entry, which acts only while that entry is on top: a double tap pushes one screen and pops one, and a tap on a screen sliding away does nothing. It is not `dropUnlessResumed`, which would also drop a back tap while the new screen still slides in. Going to the list of spaces is the exception, since a space that is gone sends any of its screens there.

A space's destinations are pages of a pager under its bars. `SpaceHomeUiState.tab` is the destination and the pager follows it; the pager reports a page only when a swipe settled it, so a slide cut short by the next tap never takes that tap back.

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

The write shows on Ana's screen at once from the cache, works offline, and reaches every other member through their listeners. The rules check it on the server ([security rules](../data/security-rules.md)). With the app closed, an Android phone hears of it through the server's push ([Notifications](features.md#notifications)).

## Platform code

`expect`/`actual` only where the platforms really differ:

| What | Android | iOS |
|---|---|---|
| Google sign-in | Credential Manager (`AndroidGoogleAuthClient`) | The Google Sign-In SDK in Swift (`GoogleSignInBridge.swift`), called through `IosGoogleAuthClient` |
| Local notifications | `AlarmManager`, with receivers that show them and restore them after a reboot | `UNUserNotificationCenter`, which keeps them across reboots, and a delegate that shows them with the app open |
| Notification permission | The runtime permission prompt | `requestAuthorization`, asked once per install |
| Push topics | Firebase Messaging: `FirebasePushTopics` follows each space's topic and `OrbitMessagingService` receives the messages | `IosPushTopics`: no push without an APNs key |
| Share sheet | `ACTION_SEND` chooser; `FileProvider` for the data export | `UIActivityViewController` |
| Dictation | The platform speech recogniser, and its permission | The platform speech recogniser (`IosDictation`), and its permission |
| Device language | `Locale.getDefault()` | `NSLocale.currentLocale` |
| Connectivity | `ConnectivityManager` default network callback (`AndroidConnectivity`) | `NWPathMonitor` (`IosConnectivity`) |
| Receipt photo | The system camera (`TakePicture`) and photo picker (`PickVisualMedia`): no camera permission, because the user takes or chooses the photo. It is written to the cache through the exports `FileProvider` and deleted once read (`rememberReceiptImagePicker`) | `UIImagePickerController` for the camera (asks once, `NSCameraUsageDescription`) and `PHPickerViewController` for the library (no permission). The photo is written upright to the temporary folder and deleted once read. The simulator has no camera, so only the library works there |
| Receipt text recognition | ML Kit Text Recognition with the model bundled in the app (`AndroidReceiptTextRecognizer`) | Vision's `VNRecognizeTextRequest`, accurate, on the phone (`IosReceiptTextRecognizer`). It reads nothing in the standalone simulator the tests run in, so the iOS test covers only how its lines are converted |

iOS is built and tested on the simulator only; see the README for why.
