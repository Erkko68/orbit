# ADR 0019: Item changes are pushed through an FCM topic per space, by the assistant server

- Status: Proposed
- Date: 2026-11-30
- Issue: #102

## Context

When a member changes an item, the other members' phones should hear about it with the app closed: their reminders follow the change (#40 only catches up when the app opens), and a completion that matters to them shows a notice.

What is fixed: no Cloud Functions (they need the Blaze plan), and no server but the assistant's ([ADR 0007](0007-assistant-on-our-own-server.md)), so that server sends the message, called by the app after the write. Push is Android only: iOS needs an APNs key, and the project has no paid Apple Developer Program. FCM's only send API (HTTP v1) takes an OAuth token from a service account, signed with RS256, which Python's standard library cannot sign. Two questions follow: how the server finds the recipients, and what signs the token.

## Decision

**Each phone subscribes to an FCM topic per space it belongs to, `space-<spaceId>`. After an item write reaches Firestore, the app calls `POST /changes` on the assistant server, which checks that the caller is a member of the space and sends a data message to the topic. The message carries ids only.**

- **No tokens in Firestore.** The phone subscribes to its spaces' topics while the app runs, drops the topics of a space it left, and deletes its FCM token on sign-out, which drops every subscription at once. Nothing new is stored, and the server needs no admin access.
- **Membership is checked under the rules.** The server reads `spaces/{spaceId}` through Firestore's REST API with the caller's own ID token: the rules only let members read it, and the caller's uid must be in `memberIds`. A caller who is not a member is refused (`PERMISSION_DENIED`) and nothing is sent.
- **Ids, never content.** The message is `{spaceId, itemId, event, actor}`, with `actor` the uid the server verified and `event` `changed` or `completed`. The phone that receives it reads the item from Firestore itself, under the rules, so the server never sees an item, and a topic only tells a subscriber that something changed.
- **The phone decides what to show.** Every valid message resyncs the reminders (#40). A completion notice shows when `event` is `completed`, `actor` is someone else, and the user created the item or is assigned to it. Assignment notices extend this below (#90). #103's preferences are applied on the receiving phone (below); no preference UI or storage is added by #90.
- **The author's phone gets it too.** A topic has no "everyone but": the author's phone, and their other phones, resync and show nothing, because the actor is them. "Never sent to the member who made it" becomes "never shown to them".
- **`cryptography` signs the token.** The server takes its first dependency, PyCA's `cryptography`, locked with its dependencies and their hashes in `server/requirements.txt`, and signs the JWT for Google's token endpoint itself (a few lines). The service account's key is in the server's `.env` (`FCM_SERVICE_ACCOUNT`), like the other keys.
- **Only what moves a reminder or a notice is pushed**: creating, deleting, renaming, a module set or removed, completing and reopening. A description or a checklist tick changes no reminder and sends nothing.
- **Priority follows the notice.** A completion or an assignment to someone other than the actor goes as high priority, since it may show a notice. Every other change is normal priority: Android may hold it until the phone leaves Doze, which is soon enough for a reminder resync, and FCM lowers the priority of apps that send high-priority messages that show nothing.

### Assignment notices (#90)

The writing phone compares the assignment before and after the write. Only newly added assignee ids travel as `assignedIds`; for a rotation only its current member counts, not everyone in its order. Creation, a confirmed assistant plan, assignment edits, a recurring completion's new turn and an undo that restores an assignment use the same path. A removal or a reorder that keeps the same current member notifies nobody.

One item write sends one envelope even if it changes several fields. It keeps `event` as `changed` or `completed` for older clients, adds a random `changeId`, and optionally adds `assignedIds` and a boolean `turn`. The server validates these fields, removes the actor from the recipients and encodes the recipient list as JSON text and `turn` as `true`/`false` text for FCM's string-only data. Older callers without these fields still work. No names or item content are sent.

The receiver checks space membership and the readable item's current assignment before showing an assignment notice, allowing an older cache result to be followed by the new assignment within the notice-read budget. It shows either "Ana assigned you Dinner" or "It's your turn: Dinner". On Android it posts the notice immediately instead of scheduling an inexact reminder alarm; system notification permission still applies. If the same envelope also carries a completion, the new assignee sees the assignment notice only; other eligible users keep their completion notice. The actor sees neither. The last 128 displayed change identities (account, space, item, actor, change id) are kept on the device so an immediate duplicate, including after app restart, does not show again. This is bounded duplicate suppression, not exactly-once delivery.

The before/after comparison uses the cache already used for offline writes. Concurrent or later edits and stale receiver caches can supersede an assignment before a notice is read; push remains best effort, and the app's item state is authoritative. A failed push does not undo a successful Firestore write. Receiver notice reads have a four-second budget, followed by the existing eight-second reminder-sync window. Oversized recipient metadata is refused before calling FCM; failures are logged and app-open sync remains available. Deploy the updated server before expecting assignment notices from updated apps.

### Declines (#91)

A decline ([ADR 0026](0026-assignment-acceptance.md)) adds one optional field to the envelope: `declinedTo`, the uid of whoever assigned the item, taken from `assignedBy` on the item and never the actor. It needs a `changeId` like `assignedIds`, travels as a string, and sends the message as high priority, since it may show a notice. The receiver shows "Ben declined Dinner" only when `declinedTo` is the signed-in user and the readable item says they assigned it. A decline that passes a rotation's turn carries `assignedIds` and `turn` too, and the new turn's notice wins on the phone that is both.

### Notification choices (#103)

Each member chooses, per space, whether their phones show the two kinds of notice above: what others complete, and assignments (what is assigned to them, and declines of what they assigned). Two booleans on their own member document (`notifyChanges`, `notifyAssignments`, missing meaning on), set only by them. Nothing changes on the server: the topic still carries every message, and the receiving phone reads its member document, which it already reads for the actor's name, and shows nothing for a kind that is off. A notice turned off is not remembered as shown, so turning the switch back on does not lose a later push. The silent reminder resync after every push is untouched, and local reminders are never silenced: these switches only govern what other people's changes make a phone say. When an envelope carries a new assignment, only the assignment switch decides: the assignee never saw a completion notice for it. A decline (#91) follows the assignment switch too, since it answers an assignment the member made. Only Android receives push, so only Android shows the switches (`PushTopics.canReceive`).

## Alternatives considered

- **Tokens in Firestore** (`users/{uid}/devices/{token}`). Targets exactly the other members, but the server would need a service account with admin access to read other users' tokens past the rules, and the project would need a new collection, rules and the clean-up of stale tokens.
- **`google-auth` to sign the token.** Google's own library, with refresh built in, but more dependencies (`cachetools`, `pyasn1-modules`, `rsa`) for what `cryptography` does in a few lines.
- **RSA by hand with the standard library.** Keeps the server free of dependencies, but home-made cryptography (not constant time) is not worth the one dependency it saves.
- **The legacy FCM API with a server key.** Shut down in 2024.

## Consequences

- Anyone who knows a space's id could subscribe to its topic and learn change timing, event types and identifiers, including newly assigned member ids in #90. Names, titles and item content stay behind the rules. Space ids are random and only members see them.
- A member removed while their app is closed keeps the topic until the app next opens, and only gets ids they can no longer read.
- The server's image installs `cryptography` (and `cffi`, `pycparser`): ADR 0007's "nothing to install" no longer holds, and the dependency is pinned and updated like the app's.
- A write made offline is pushed when it reaches Firestore, as long as the app is still running; otherwise the other phones catch up when they open the app, as before.
- When a new FCM token replaces the old one, its subscriptions are made again the next time the app opens.
- iOS phones send changes but receive none until the project has an APNs key.
