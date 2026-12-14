# State and ViewModels

How a screen gets its data, shows it, and changes it. The rules are in AGENTS.md ("State and ViewModels"); this page shows how they fit together, with the code that follows them.

## The shape of a feature

```mermaid
flowchart LR
    subgraph screen["SpaceHomeScreen"]
        header["header, tabs<br/>(screen state)"]
        settings["SpaceSettings(spaceId)"]
        members["SpaceMembersRow(spaceId)"]
        items["SpaceItemsTab(spaceId)"]
    end
    header --> svm["SpaceHomeViewModel"]
    settings --> setvm["SpaceSettingsViewModel"]
    members --> mvm["SpaceMembersViewModel"]
    members --> invm["InviteViewModel"]
    items --> ivm["SpaceItemsViewModel"]
    svm & setvm & ivm & mvm & invm --> repos[("repository interfaces")]
```

- A **screen ViewModel** holds what belongs to the whole screen (the selected tab, a dialog) and the **ids** of what it lists, never the loaded entities.
- A **component ViewModel** belongs to a part of the screen that reads or writes one entity (a space card, the items tab, the member row and its invitation dialog). The component gets the id and its ViewModel loads that entity.
- **Plain components** (avatar, pill, list row) take values and callbacks and have no ViewModel.

## UiState

Each ViewModel exposes one `uiState: StateFlow<XUiState>`, an immutable data class. It holds everything the screen shows: field text, the open dialog, loading and failure flags. Values worked out from it are properties of the state, so the composable only reads:

```kotlin
data class SpaceUiState(
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    // … the user's avatar
    val spaceIds: List<String> = emptyList(),
    val createOpen: Boolean = false,
    val newSpaceName: String = "",
    val creating: Boolean = false,
    val createFailed: Boolean = false,
) {
    val canCreate: Boolean get() = newSpaceName.isNotBlank() && !creating
}
```

The ViewModel combines its repository flows with a private `MutableStateFlow` for what the user typed:

```kotlin
val uiState = combine(spaceIds, auth.session, form) { ids, user, form ->
    form.copy(loading = ids == Load.Loading, loadFailed = ids == Load.Failed, spaceIds = ids.valueOrNull.orEmpty())
}.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceUiState(loading = true))
```

The UI calls one function per user action (`onNewSpaceNameChange`, `createSpace`) and passes nothing back: the ViewModel reads its own state.

## Reading: `asLoad` and `orOnFailure`

Every read can fail, and a failed read must never crash the app. `core/Load.kt` gives two ways to read, depending on whether the screen can do without the data:

| The data is | Use | On failure |
|---|---|---|
| What the screen or component is about (the list of spaces, an item, a tab's list) | `flow.asLoad("what", retries)` | `Load.Failed`: the screen shows an error with "Try again", which calls the ViewModel's `retry()` |
| Decoration (a space name in a header, avatars) | `flow.orOnFailure("what", fallback)` | The fallback (empty), logged |

```kotlin
private val retries = Channel<Unit>(Channel.CONFLATED)

private val item = items.observeItems(spaceId)
    .map { all -> all.firstOrNull { it.id == itemId } }
    .asLoad("Loading item $itemId", retries)

fun retry() {
    if (uiState.value.loadFailed) retries.trySend(Unit)
}
```

`Load` is `Loading`, `Failed` or `Loaded(value)`, and the `UiState` turns it into `loading` and `loadFailed` flags.

## Writing: `attempt`

Repository writes throw on failure. A ViewModel runs them through `attempt` (`core/Attempt.kt`), which logs a failure and returns it as a `Result` instead of throwing:

```kotlin
fun createSpace() {
    val current = form.value
    if (!current.canCreate) return
    form.update { it.copy(creating = true, createFailed = false) }
    viewModelScope.launch {
        attempt("Creating a space") { repository.createSpace(current.newSpaceName.trim(), accent = 0) }
            .onSuccess { form.value = SpaceUiState() }
            .onFailure { form.update { it.copy(creating = false, createFailed = true) } }
    }
}
```

- The write in progress is a flag (`creating`, `submitting`) that disables its button, so it cannot run twice.
- The failure is a flag (`createFailed`, `failed`) that the next edit or attempt clears.
- Auth calls go through `executeAuth`, which is `attempt` plus the `AuthError` that explains the failure to the user.

## Component ViewModels and their keys

A component gets its ViewModel from Koin, keyed so that the ViewModel lives as long as the screen's navigation entry:

```kotlin
@Composable
internal fun SpaceItemsTab(
    spaceId: String,
    onOpenItem: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SpaceItemsViewModel = koinViewModel(key = "items-$spaceId") { parametersOf(spaceId) },
)
```

The key names the component as well as the id. All the components of one screen share one ViewModel store, and Koin uses the key as it is: two components keyed by the same `spaceId` would take the same slot and replace each other. With its own key, the items tab keeps its filter when the user switches tabs and comes back.

In a list, wrap each component in `key(id) { … }`.

## A form with several editors

A form that edits one entity through several sheets, such as the item screen (schedule, reminders, who has it, checklist, effort), keeps **one** screen ViewModel. It loads the entity, knows its three modes (a new one kept in a draft, a proposal edited in the plan, a written one saved with the repository), writes through `attempt` and holds the `failed` and `submitting` flags.

An editor is not a ViewModel. Its state and its transitions are a plain immutable class in `feature/<name>/<editor>/` (`feature/item/schedule/ScheduleDraft.kt`, `feature/item/assignment/AssignmentDraft.kt`):

- The draft holds what the editor shows: its open or page flags, the typed values and the derived values (`canSave`) as properties. Its transitions are functions that return a new copy (`draft.withTime(9, 0)`), and it converts to and from the module (`ScheduleDraft.of(schedule, recurrence, today)`, `ReminderDraft.toReminder()`).
- It has no coroutines, no repository and no Compose, so it is tested on its own (`ScheduleDraftTest`), without a ViewModel.
- The `UiState` holds the draft as a field, `null` while its sheet is closed. The ViewModel function for an action is one line, `fun onScheduleTimePicked(hour: Int, minute: Int) = updateSchedule { it.withTime(hour, minute) }`, and the screen still calls one function per action.

The expense form works the same way with two drafts: `feature/expense/split/SharesDraft.kt` (who shares it and what was typed for each) and `feature/expense/receipt/ReceiptDraft.kt` (the receipt's lines and its scan). Both are on the page and not only in a sheet, so they are never `null`. A draft holds no copy of what belongs to the form, such as the amount, the currency or the members: it takes them as parameters (`withMode(mode, split, locale, decimals)`), and what needs both, such as each person's cents, is a property of `ExpenseUiState`.

The editors edit one entity, and the parts of a new entity live in its draft until Create, so a ViewModel each would split what has to be saved together. This follows the Android guidance on [state holders](https://developer.android.com/topic/architecture/ui-layer/stateholders): business logic and repository writes in the screen-level ViewModel, UI logic in plain state holders.

### Confirming and cancelling task details

Every editor sheet (Who, When, Reminder, Effort, a checklist entry) edits a draft and ends in one Save, `OrbitSheet`'s `confirmText`. Save confirms the draft: on a new item into the form, until Create writes it; on a written item through `submit`, closing only after the write succeeds. X, a tap outside, a swipe and system Back discard the draft, and reopening starts from the confirmed value. On a nested page (a date, a time, a custom repeat) Back returns to the editor without confirming it. While a write is pending (`submitting`) the editor cannot be changed or closed, and a failure keeps it open with its draft for a retry.

## Things that happen once

Navigating after a write is state that the screen consumes: the ViewModel sets it, the screen acts on it and tells the ViewModel. Creating an item works this way:

```kotlin
state.createdItemId?.let { itemId ->
    LaunchedEffect(itemId) {
        onOpenItem(itemId)
        viewModel.onCreatedItemOpened()
    }
}
```

## Testing a ViewModel

Every ViewModel has a unit test, including the failure path of each read and write. The fakes live in `commonTest/…/testing/`:

| Fake | For |
|---|---|
| `InMemoryAuthRepository`, `InMemorySpaceRepository`, `InMemoryItemRepository`, `InMemoryInvitationRepository`, `InMemoryLastSpaceRepository` | Working repositories in memory |
| `FlakySpaceRepository` | Spaces or members that fail to load a set number of times |
| `ControlledItemRepository` | Wraps an item repository to fail, delay or record reads and writes |
| `FailingAuthRepository`, `FailingItemRepository`, `FailingInvitationRepository` | Writes that always fail |
| `FakeSpaceRepository` | One space with members in any role |
| `startTestKoin` | Koin for a screen test whose components resolve their own ViewModels |

See [Testing](../process/testing.md) for the rest.
