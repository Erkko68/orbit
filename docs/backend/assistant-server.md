# The assistant server

Firebase is the backend for everything but the assistant: Authentication, and Firestore with its rules. The assistant runs on our own server: a small Python HTTP server in Docker, next to the model it asks ([ADR 0007](../adr/0007-assistant-on-our-own-server.md)). The app never calls an AI provider directly. The same server pushes item changes to the other members' phones ([ADR 0019](../adr/0019-item-changes-pushed-through-fcm-topics.md)).

## Where it is

```
server/
├── assistant/           the code, one package (`python -m assistant` runs it)
│   ├── __init__.py      where the prompts and schemas are
│   ├── __main__.py      the entry point: serves with the environment's configuration
│   ├── api.py           the HTTP server (http.server): answers in the callable shape
│   ├── auth.py          the check of the caller's Firebase ID token
│   ├── interview.py     the interview and the check of what the model answers, testable without the server
│   ├── quickadd.py      quick add: one line of text turned into checked item proposals (#93)
│   ├── adjust.py        plan adjustments: the chat's plan changed as the user asks (#88)
│   ├── providers.py     the model it asks: Gemma 4 on Ollama, its size by configuration
│   ├── quota.py         each user's calls a day and a month, counted in SQLite
│   ├── net.py           JSON over HTTP
│   ├── push.py          item changes sent to a space's FCM topic, and the OAuth token that sends them
│   └── proposals.py     the catalogue's schemas, loaded whole for the model
├── prompts/             the prompts, as versioned files: question.v4.md, plan.v5.md, removal.v1.md, quickadd.v3.md, adjust.v3.md
├── schemas/             what the assistant may propose, as JSON Schemas, and samples/ of each (the app reads them too)
├── tests/               pytest, one file per module, with a fake model and a fake token check
├── Dockerfile           the server's image (port 8080); installs requirements.txt, hashes required
├── compose.yaml         the server and Ollama, side by side
├── requirements.txt     cryptography and what it needs, locked with hashes (ADR 0019)
└── requirements-dev.txt pytest, pytest-cov, jsonschema for the tests

The server is Python's standard library and `cryptography`, which signs the OAuth token FCM asks for: no web framework, no Firebase or Google SDK. The image installs only that pinned wheel, nothing built from source.
```

## What runs here, and what does not

The server is worth it only for what the phone cannot or must not do. Everything else stays in the app, where it works offline and is covered by the Kotlin tests.

| Runs on the server | Why |
|---|---|
| The assistant (#43, #64–#76) | Provider keys must stay on the server, and quotas and the kill switch must be enforced there (#67, #68) |
| Pushing item changes (#102) | Sending through FCM needs a service account's key, which must not reach the app |

| Stays on the device | Why |
|---|---|
| Validation of items and proposals | `validateItem` runs before every write and on every proposal; the server checks proposals first (#65) |
| Balances and debt simplification | A pure function of the ledger, offline ([ADR 0003](../adr/0003-balances-on-device.md)) |
| Joining a space | A security rule checks the invitation ([ADR 0002](../adr/0002-firestore-data-model.md)) |
| Local reminders | Each phone schedules its own |

Entitlements (#117, #120) need a server too; where they run is decided when they land.

## Rules for the server

- Every request carries the caller's Firebase ID token (`Authorization: Bearer <token>`). The server asks Firebase Authentication whether it is valid (Identity Toolkit's `accounts:lookup`, with `FIREBASE_API_KEY`), and rejects the call before the model without a valid one.
- Provider keys live in the server's environment (a `.env` next to `compose.yaml`), never in the repo or the app.
- The assistant takes the model as a plain function (`generate(prompt, schema)`), and the model is configuration, so #70 can change it without touching the assistant.
- What the model answers is checked before it reaches the app. An answer that is not valid is an `UNAVAILABLE` error, never passed on.
- What the assistant returns is a proposal. The server never writes it to Firestore; the app saves it only after the user confirms.
- Every assistant flow has a manual path in the app.
- Every answer carries `X-Content-Type-Options: nosniff`, `Cache-Control: no-store` and `Strict-Transport-Security` (`SECURITY_HEADERS` in `api.py`, #324, from the OWASP ZAP scan).

## The interview

`POST /interview` speaks the shape of a Firebase callable: `{"data": …}` in, `{"result": …}` or `{"error": {status, message, details}}` out. It runs the whole interview (#66), one step per call.

The server keeps no state between calls (#64), so each call brings everything the next step needs:

```json
{"data": {
  "answers": [{"questionId": "q1", "question": "Who lives there?", "selected": ["Family"], "text": "two kids"}],
  "language": "es", "today": "2026-11-16", "newSpace": false,
  "members": [{"name": "Ana"}, {"name": "Ben"}],
  "items": ["Groceries"],
  "removable": [{"title": "Groceries", "kind": "list", "lastDone": "2026-11-15"}]
}}
```

- **Members go by name only**, never uid or email. The server gives each a handle by its place in the list (`m1`, `m2`), and the app maps a plan's handles back to uids in the same order. The user comes first, so `m1` is always the one talking to the assistant. The model never sees a handle: it reads the members by name, the user marked as the one talking, and writes a name wherever the schemas want a member (`by_name` in `proposals.py` turns each handle in the schema it is given into an enum of this request's names, so it cannot invent one). The server turns the names back into handles (`with_handles`) before it checks anything. A small model picks "Ana" for "give it to Ana" far more reliably than a handle it has to look up. Two members with the same name are numbered ("Ana (1)", "Ana (2)"). A new space (`newSpace`) lists only the user; an existing one also sends its name (`space`), the first clue to what it is about. The assistant keeps nothing between conversations: each starts from the space's name, members and items.
- **`removable`** lists the items the user may delete, as `firestore.rules` decides (their own, or any when they manage the space), for a removal request (#89). Each has its title, `kind` (`task`, `list` or `event`) and the day it was last done, if it is done. The server gives each a handle by its place (`i1`, `i2`), as it does members: the model never sees an item's id, and the app maps the handles back.
- **`language`** is the phone's (`es`, `ca`, `it`, `en`; anything else is English), and `today` its date, from which the plan's dates start.
- **The steps.** The first question is always the same, asked without the model: a hello and "What do you want to organise?", in the user's words. The model is then asked with `prompts/question.v4.md` whether it needs to ask anything. It decides `remove` first: the user asks to remove things the space has ("we don't do the plants anymore") rather than add. Then `ready`, before it writes a question: a clear request ("a list with bread, tomatoes and eggs") is proposed straight away, and it asks only what changes the plan and cannot be guessed (for a trip: where and when), and how to share chores that repeat. How many questions it asks is its own call: it never sees a budget. Once `ready`, or past `MAX_QUESTIONS` (10, from the environment, only a safety net), it writes the plan with `prompts/plan.v5.md` and `PLAN_SCHEMA`, which `checked_plan` checks before it leaves. A new space's plan must name the space, and assigns only to the user or anyone; an existing space's never proposes one.
- **Removal requests (#89).** In an existing space, once the model sets `remove`, it is asked with `prompts/removal.v1.md` and `REMOVAL_SCHEMA` which of the `removable` items to delete, by handle, each with a short reason in the user's language. `checked_removal` keeps only handles that were sent, each once, and cuts the reason to 120 characters. With nothing removable the server answers an empty removal without asking the model. A new space never gets one. The app shows the proposal in a sheet, all ticked, and deletes what stays ticked in one batch, each delete in the history as the assistant's under one plan id. The manual path is deleting the items from Tasks.
- **The prompts** explain every module with examples, and walk through an example conversation and example items. The plan covers only what the user asked to organise, never the rest of their life, and shares the work as they said. The plan's prompt lays out the next 14 days with their weekday numbers, and its examples' dates are filled in from `today`, so a small model reads dates instead of working them out and never copies one in the past. Each prompt puts its fixed text first and what changes between calls last (the language, today, the space, then the conversation), so Ollama reuses its cache of the fixed part instead of reading it again on every call: on a CPU, reading the prompt is most of the wait.
- **Skip, Decide for me and Back (#74).** Each question carries a `suggestion`: what the model would answer, one of its options or a few words. "Decide for me" answers with it in the app and marks the answer `decided`, which the next prompt shows as "(chosen by the assistant)". A skipped answer has nothing selected nor written, and reads "(skipped)". Back happens in the app alone: the server keeps no state, so the next call simply sends fewer answers.
- **The prompts are files** in `server/prompts/`, versioned in their names: a change that changes what the model is asked for gets a new version.

| Call | HTTP | Body |
|---|---|---|
| Signed in, the next question | 200 | `{"result": {id, text, options, multiSelect, freeText, position, suggestion}}`; `suggestion` only when there is one |
| Signed in, the plan | 200 | `{"result": {"plan": …}}`, in the shape of [the catalogue](#the-catalogue) |
| Signed in, a removal | 200 | `{"result": {"removal": {"items": [{"item": "i2", "reason": "Not used since March"}]}}}`; `items` may be empty |
| `data` is not an interview | 400 | `{"error": {"status": "INVALID_ARGUMENT", …}}`, before the model |
| No token, or not a valid one | 401 | `{"error": {"status": "UNAUTHENTICATED", …}}` |
| The caller's quota is spent ([the quota](#the-quota)) | 429 | `{"error": {"status": "RESOURCE_EXHAUSTED", …, "details": {"reason": "quota", "resetsAt": "2026-11-18T00:00:00Z"}}}`, before the model |
| The assistant is switched off ([the kill switch](#the-kill-switch)) | 412 | `{"error": {"status": "FAILED_PRECONDITION", …, "details": {"reason": "disabled"}}}`, before the model, whoever calls |
| The model failed or answered something invalid | 503 | `{"error": {"status": "UNAVAILABLE", …, "details": {"reason": "unavailable"}}}` |

`GET /health` answers `{"ok": true}`, with no token. Any other path answers 404 `NOT_FOUND`. Every answer carries the security headers above.

| Endpoint | Auth | Quota | Kill switch | Model |
|---|---|---|---|---|
| `GET /health` | None | No | Still answers | No |
| `POST /interview` | ID token | Counts | `FAILED_PRECONDITION` | Yes |
| `POST /quick-add` | ID token | Counts | `FAILED_PRECONDITION` | Yes |
| `POST /adjust-plan` | ID token | Counts | `FAILED_PRECONDITION` | Yes |
| `POST /changes` | ID token, and membership of the space | No | Not affected | No |

The refusals use these statuses, which the app reads (`InterviewMapper`):

| Status | The app shows |
|---|---|
| `RESOURCE_EXHAUSTED` | The quota is spent (#67): the day it is back (`resetsAt`, on the phone's calendar) and the manual path only |
| `FAILED_PRECONDITION` | The assistant is switched off (#68): the manual path only |
| `UNAVAILABLE` | Not answering: try again, or the manual path |

### The kill switch

`ASSISTANT_ENABLED=false` in the server's `.env` (or the Portainer stack's variables) turns the assistant off for everyone (#68). `POST /interview`, `POST /quick-add` and `POST /adjust-plan` then answer `FAILED_PRECONDITION` before the model is asked, and the app's assistant says it is switched off and leaves the manual path, which is `AssistantError.DISABLED` (not retryable: asking again changes nothing). `GET /health` still answers, so the server is seen to be up. Unset, or anything but `false`, `0`, `no` or `off`, leaves it on.

The server reads the environment when it starts, so after changing it recreate the container (`docker compose up -d`, or redeploy the stack); a restart alone keeps the old value. It logs a warning at start while it is off.

### The quota

Each signed-in call to `POST /interview`, `POST /quick-add` or `POST /adjust-plan` counts against the caller's quota (#67): `ASSISTANT_DAILY_QUOTA` calls a UTC day and `ASSISTANT_MONTHLY_QUOTA` a UTC month. One interview takes a call per question plus one for the plan, so at most `MAX_QUESTIONS` + 1. A quick add or a plan adjustment takes one. The server keeps the counts itself, in SQLite (`QUOTA_DB`, on the `quota` volume in compose), out of every client's reach: it cannot sign in to Firestore, and a count the app could write is no limit.

The count is checked after the token and before the model. A caller over either limit gets `RESOURCE_EXHAUSTED` with `resetsAt`, the start of the next UTC day or month, and the refused call does not count. A call the model then fails still counts: it reached the model. A caller without a valid token is never counted. Limits per plan come with #120.

### The app's side

`ServerAssistantRepository` (`shared/…/data/repository/`) posts to `ASSISTANT_SERVER_URL` with the user's ID token, through Ktor, and waits up to three minutes for a small model. It reads the space's members and item titles from the repositories for each call (the user alone for a new space), and a failed read is a network error. No connection reads as a network error, and a reply that is not the callable shape (a proxy's error page) as `UNAVAILABLE`. `ASSISTANT_SERVER_URL` is `https://orbit.biri.es`, the Cloudflare tunnel to our server.

## Quick add

`POST /quick-add` turns one line the user typed into items (#93): "pay the rent on the 1st every month, 650 €", "buy milk and eggs". It speaks the same callable shape as the interview, and its call brings the line and the same context as an existing space's interview, without answers:

```json
{"data": {
  "text": "paga el alquiler el día 1 cada mes, 650 €",
  "language": "es", "today": "2026-11-16", "space": "Piso",
  "members": [{"name": "Ana"}, {"name": "Ben"}],
  "items": ["Groceries"],
  "conversation": [{"mine": true, "text": "añade la luz"}]
}}
```

- **The conversation** is what was said before, oldest first: at most 30 messages of 300 characters, so a line can lean on an earlier one ("and the same for the water"). It is optional, and the server keeps none of it ([ADR 0027](../adr/0027-calendar-and-tasks-in-one-and-the-assistant-as-a-chat.md)).
- **One call, one answer.** The model is asked once, with `prompts/quickadd.v3.md` and `schemas/quickadd.v1.json`, and the line is at most 300 characters. Members are names for the model and handles in the answer, as in the interview, the user `m1`: `paidBy` too.
- **The answer** is `{"version": 1, "items": [{"item": …, "cost"?: {"amountCents", "paidBy"?}}]}`. Each `item` is an [item proposal](#the-catalogue), checked by `item_errors` like a plan's; a proposal that breaks a rule is dropped and logged, the rest go back. `cost` comes only when the line gives an amount, in cents, and `paidBy` only when it says who pays: the app splits the amount equally between the members, and without `paidBy` the user pays. A cost is quick add's alone: the interview's plans have none.
- **Nothing to add** is an empty `items`, not an error: the app says it found nothing to add.
- **The app** shows them as a plan in the chat. Nothing is saved until the user saves it.

| Call | HTTP | Body |
|---|---|---|
| Signed in | 200 | `{"result": {"version": 1, "items": […]}}`; `items` may be empty |
| `data` is not a quick add (no text, too long) | 400 | `INVALID_ARGUMENT`, before the model |
| No token, or not a valid one | 401 | `UNAUTHENTICATED` |
| Quota spent / switched off | 429 / 412 | as the interview's, before the model |
| The model failed or answered something invalid | 503 | `UNAVAILABLE` |

## Plan adjustments

`POST /adjust-plan` changes the plan in the chat as the user asks, in their own words (#88): "Ana is away on Fridays, and make dinner a rotation". It speaks the same callable shape, and its call brings the request, the plan's proposals, the conversation (as a quick add's) and the interview's context:

```json
{"data": {
  "text": "Ben does the bins, and forget the bathroom",
  "language": "en", "today": "2026-11-16", "newSpace": false, "space": "Flat",
  "members": [{"name": "Ana"}, {"name": "Ben"}],
  "items": [],
  "proposals": [{"title": "Take out the bins", "modules": {"assignment": {"mode": "member", "assignees": ["m1"]}}}]
}}
```

- **The proposals** are what the plan holds now, without what the user left out, as `item.v1.json` with members as handles. The server gives each a handle by its place (`p1`, `p2`) and shows them to the model with members by name. What the schema has no field for (a cost, a repeating reminder) stays on the phone.
- **The model** is asked once, with `prompts/adjust.v3.md` and `schemas/adjustment.v1.json`, whose `from` may only be a handle that was sent. It lists the plan after the change: a proposal it keeps is `{"from": "p1"}` alone, one it changes `{"from": "p2", "item": …}`, a new one `{"item": …}`, and one it leaves out is removed. `reply` is one sentence for the user, in their language.
- **The answer** is `{"version": 1, "items": [{"from"?, "item"}], "reply"?}`, every entry with its item. `checked_adjustment` fills in the item of a kept proposal as it was sent, counts a handle named twice once, and checks each new item like a plan's (`item_errors`). A change that breaks a rule keeps the proposal as it was, because a change that cannot be made is not a removal; a new item that breaks one is dropped.
- **The app** (`adjustedOf` in `ProposalMapper.kt`) reads each item with `validateItem`, and a proposal whose item comes back as it was sent keeps its own (its checklist ids, its cost). `PlanReview.adjust` then marks each proposal that is new or changed, and the new plan replaces the older one in the chat. Nothing is saved until the user saves it, and the manual path is adding by hand in Tasks.

| Call | HTTP | Body |
|---|---|---|
| Signed in | 200 | `{"result": {"version": 1, "items": […]}}`; `items` may be empty, which removes every proposal |
| `data` is not an adjustment (no text, too long, no proposals) | 400 | `INVALID_ARGUMENT`, before the model |
| No token, or not a valid one | 401 | `UNAUTHENTICATED` |
| Quota spent / switched off | 429 / 412 | as the interview's, before the model |
| The model failed or answered something invalid | 503 | `UNAVAILABLE` |

## Pushing item changes

When a member changes an item, the other members' Android phones hear about it with the app closed (#102, [ADR 0019](../adr/0019-item-changes-pushed-through-fcm-topics.md)): their reminders follow, and a relevant completion or new assignment shows a notice. iOS has no push without an APNs key, so iPhones send changes but receive none.

- **Topics, not tokens.** Each phone follows `space-<spaceId>` for every space it belongs to (`SpaceTopicSync` in the app), drops a space it left, and deletes its FCM token on sign-out. No token is stored anywhere of ours.
- **The app calls `POST /changes` after the write reaches Firestore** (`ItemChangePush`, from `FirestoreItemRepository`), with `{"data": {"spaceId", "itemId", "event"}}`, `event` being `completed` or `changed`. Only writes that can move a reminder or show a notice call it: not a description, not a checklist entry. A call that fails is logged; the other phones then catch up when they open the app.
- **The server checks the caller is a member** by reading `spaces/{spaceId}` through Firestore's REST API with the caller's own ID token, so the rules decide, and the caller's uid must be in `memberIds`. Then it sends a data message to the topic: `{spaceId, itemId, event, actor}`, `actor` being the uid it verified. A completion or an assignment to someone other than the actor goes as high priority; other changes stay normal.
- **Ids only.** The phone that receives it (`OrbitMessagingService`, then `ReceivedChanges`) reads the item itself, shows "Ana completed Dinner" when someone else completed an item the user created or is assigned, and resyncs its reminders for a few seconds. The author's own phone gets the message too and shows nothing.
- **Not the assistant.** The kill switch and the quota do not apply: pushing a change asks no model.

Assignment notices (#90) extend the same endpoint, without a new service or token collection. Updated callers add `changeId` (a random UUID per item change) and optionally `assignedIds` (an array of newly responsible member ids) and `turn` (boolean). A completion that advances a rotation carries both facts in one call. The server validates the optional metadata, excludes the verified actor from its recipients, and forwards `changeId`, JSON-encoded `assignedIds` and string-encoded `turn`. Completion or assignment notices use high priority; a self-assignment alone remains normal priority. Legacy callers and receivers retain their existing completion/resync behavior.

The receiving app checks the readable space and item and chooses one notice per user: a new assignment/turn takes precedence over completion. Duplicate suppression stores the last 128 displayed change identities locally. Confirmed plans and undo writes also feed this path. This adds no Firestore fields or rules. Preferences remain the separate #103; assignment acceptance remains #91. Deploy this server update before testing assignment delivery with updated Android apps. FCM and offline delivery remain best effort; a refused oversized payload or send failure is logged by the sender without failing the saved item.

| Call | HTTP | Body |
|---|---|---|
| A member's change, sent | 200 | `{"result": {}}` |
| `data` is not a change | 400 | `INVALID_ARGUMENT` |
| No token, or not a valid one | 401 | `UNAUTHENTICATED` |
| Not a member of the space | 403 | `PERMISSION_DENIED`, nothing sent |
| No `FCM_SERVICE_ACCOUNT`, or Firestore or FCM failed | 503 | `UNAVAILABLE` |

The OAuth token comes from the service account: `push.access_tokens` signs a JWT with RS256 (`cryptography`) and trades it at Google's token endpoint, then keeps the token until a minute before it expires.

## The catalogue

What the assistant may propose, and nothing else (#64). Each proposal is a JSON Schema in `server/schemas/`, and each maps to something the app already does by hand, so every proposal has its manual path:

| Proposal | Schema | What confirming it does in the app |
|---|---|---|
| A new space | `space.v1.json`: `name`, `accent` (0 to 5, which of the six space colours) | `SpaceRepository.createSpace(name, accent)` |
| An item | `item.v1.json`: `title`, `description`, `modules` | `ItemRepository.create(spaceId, item)` with a `NewItem`, checked by `validateItem` |
| The plan | `plan.v1.json`: `version`, `space` (only for a new space), `items` | The chat shows each proposal, and only what the user saves is written (#76) |
| A quick add | `quickadd.v1.json`: `version`, `items`, each an `item` (`item.v1.json`) and an optional `cost` (`amountCents`, `paidBy`) | A plan in the chat (#93); the cost is split equally between the members |
| A plan adjustment | `adjustment.v1.json`: `version`, `reply`, `items`, each the proposal it keeps or changes (`from`, `p1`) and its `item` (`item.v1.json`) | The new plan in the chat, with what is new or changed marked (#88) |

An item's modules are the ones the app has today, each at most once, in the shape the item stores them ([schema](../data/firestore-schema.md#spacesspaceiditemsitemid)) except for two things the app fills in when it saves:

| Module | Fields | Differs from what is stored |
|---|---|---|
| `schedule` | `date`, `time`, `endDate`, `durationMinutes` | Nothing |
| `recurrence` | `unit` (`day`, `week`, `month`), `every`, `weekdays` for `week`, `dayOfMonth` for `month`, `until` | Nothing. Only with a schedule |
| `assignment` | `mode`: `member` with `assignees`, `rotation` with the `order` they take turns in (at least two; the first has it now), or `anyone` | `assignees` and `order` are the members' handles in the request (`m1`, `m2`), never uids: the app maps them back ([#238](https://github.com/Erkko68/orbit/issues/238)). The model writes names, which the server turns into handles (#88). A new space has only the user, so its plan assigns to the user or to anyone |
| `checklist` | `entries`: a list of `text` and `quantity` | A list in order, without ids or ticks: the app gives each entry its id and order |
| `reminder` | `offsetsMinutes` | Nothing. Only with a schedule |
| `effort` | `minutes`, 1 to 6039 | Nothing. Credited to whoever completes it (#50, ADR 0029) |

The schemas say the shape: the fields, their types, the date and time formats, the handles. What depends on more than one field (no `time` with an `endDate`, an `endDate` after the `date`, a reminder or a recurrence only with a schedule, an `until` not before the `date`, assignees who are in the request) the schemas cannot say to every model, so both sides check it, as described under [Checking proposals](#checking-proposals).

`proposals.py` loads the plan's schema with the space and item schemas written out in place (`PLAN_SCHEMA`), because a model is given one schema and cannot open the others. #66 hands it to the model at the end of the interview.

### Checking proposals

A model can still break a schema, or follow it and propose something the app would refuse by hand. So every proposal is checked twice, and one that fails is dropped, never shown (#65):

- **The server**, before it answers: `checked_plan(plan, handles)` in `proposals.py` checks each item against the item schema and then against the rules across its fields above, with `handles` the members the request names. It drops an item that fails and logs why (`Dropped proposal 2 of the plan: modules.cost is not allowed`). The runtime has no JSON Schema library, so `schema_errors` checks the part of JSON Schema that `schemas/` uses, and the pytest checks it agrees with the `jsonschema` package on every sample and every invalid plan. A quick add is checked the same way, proposal by proposal, by `checked_quick_add` in `quickadd.py`, which also checks that `paidBy` is in the request.
- **The app**, when it reads the reply: `planOf` (`ProposalMapper.kt`) reads each item on its own, with the strict `Json` so a field it does not know (an unknown module) makes that item unreadable. It maps each handle to its member's uid and checks the item with `validateItem`, as manual input is. `InterviewStep.PlanReady` carries only the items that pass, as `NewItem`s for the review board (#75). A dropped item is logged with Kermit. `quickAddOf` reads a quick add's items the same way, with the cost on the item before `validateItem` checks it.

A plan that is not one is not used at all, on either side: another version, no `items`, or a `space` without a name or with an accent outside the six colours. `checked_plan` raises a `ValueError`, which the interview (#66, which calls it on the model's plan) answers as `UNAVAILABLE`, and the app reads it the same way, with the manual path.

### Versions

The plan says which version it follows (`"version": 1`), and `PLAN_VERSION` is that number on both sides: in `proposals.py` and in the app's `ProposalDocuments.kt`. A plan in a version the app does not read is not used: the interview shows it as `UNAVAILABLE`, with the manual path. Until the assistant ships, version 1 changes in place: a new module (recurrence joined this way) goes into `item.v1.json`, its samples and the app's types in the same change. Once apps that read plans are released, a change an older app could misread, such as a new module, is a new version: new `*.v2.json` files next to the old ones, and the app's types with them.

### Samples

`server/schemas/samples/` holds sample plans in Spanish, Catalan and English. Both sides parse the same files: `tests/test_proposals.py` checks them against the schemas, and the app's `ProposalSamplesTest` reads them into its `@Serializable` types and writes them back unchanged, so a field one side does not know fails a test. A change to a schema updates its samples, and the app's types, in the same PR.

## Configuration

| Variable | Default | |
|---|---|---|
| `FIREBASE_API_KEY` | | An `orbit-app-dev` API key allowed to call the Identity Toolkit API, to check ID tokens. Make one for the server in Google Cloud (Credentials → API key → restrict to Identity Toolkit API): the apps' keys are restricted to the apps. In `.env`, never committed |
| `PUBLIC_URL` | | The server's public address (`https://…`). Sent as `Referer` on the token check, so the key can be restricted to that website |
| `HOST`, `PORT` | `0.0.0.0`, `8080` | Where the server listens |
| `ASSISTANT_MODEL` | `gemma4:e4b` | The Gemma tag in Ollama. The stack pulls it when it starts. `gemma4:e4b` (4B effective parameters) still runs on a CPU, and follows the prompts much better than `gemma4:e2b`, Gemma 4's smallest, which kept asking questions it did not need |
| `ASSISTANT_REASONING_EFFORT` | `none` | How long the model thinks before it answers, sent as `reasoning_effort`. `none` turns thinking off, so a question takes seconds instead of minutes on a CPU; `low`, `medium` or `high` turn it back on |
| `ASSISTANT_ENABLED` | `true` | The kill switch: `false` (or `0`, `no`, `off`) turns the assistant off for everyone, and the app shows the manual path. See [the kill switch](#the-kill-switch) |
| `ASSISTANT_DAILY_QUOTA`, `ASSISTANT_MONTHLY_QUOTA` | `50`, `500` | Each user's calls a UTC day and a UTC month. `0` refuses every call. See [the quota](#the-quota) |
| `QUOTA_DB` | `quota.sqlite3` | The SQLite file with the counts. Compose sets `/data/quota.sqlite3`, on the `quota` volume, so they survive a redeploy |
| `MODEL_URL` | `http://ollama:11434/v1` | Ollama's OpenAI-compatible endpoint |
| `FCM_SERVICE_ACCOUNT` | | The JSON key of a service account that may send FCM messages, on one line in single quotes in `.env`. Make it in the Firebase console (Project settings → Service accounts → Generate new private key). Its project is the one the pushes and the membership check go to. Unset, `POST /changes` answers `UNAVAILABLE` and the assistant still works. See [Pushing item changes](#pushing-item-changes) |
| `ASSISTANT_PORT` | `8080` | The host port compose publishes the server on |

## Deploying

On the server, from `server/`:

```sh
docker compose up -d --build
```

The `model` service pulls `ASSISTANT_MODEL` into Ollama and exits, and the assistant starts only after it. The first start downloads the model, so it takes a few minutes; later ones only check it.

On our server it runs as a Portainer stack from this repository (compose path `server/compose.yaml`, `FIREBASE_API_KEY`, `FCM_SERVICE_ACCOUNT` and `ASSISTANT_PORT` as the stack's variables), behind a Cloudflare tunnel. The published port needs HTTPS in front of it (a reverse proxy or a tunnel): the app only talks HTTPS. Ollama is not published, so only the server reaches the model.

The Firestore rules and indexes still deploy from `firebase/`: `npx firebase deploy --only firestore:rules,firestore:indexes`.

## Tests and coverage

pytest covers the server with a fake model, a fake token check and fake Firestore and FCM calls, so the tests never call an AI, Firebase or Google. CI runs them in the `Assistant server tests` job, and `sonarqube.yml` sends their coverage to SonarCloud, which needs 80% on new code like the Kotlin side.

```sh
cd server
python3 -m venv .venv && source .venv/bin/activate   # .venv\Scripts\activate on Windows
pip install --require-hashes -r requirements.txt
pip install -r requirements-dev.txt
pytest --cov
```

To run it on your machine against Ollama there (`ollama pull gemma4:e4b` first):

```sh
FIREBASE_API_KEY=… MODEL_URL=http://localhost:11434/v1 python -m assistant
```
