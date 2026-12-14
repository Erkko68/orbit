# ADR 0027: Calendar and Tasks are one destination, and the assistant is a chat with its plan inside

- Status: Proposed
- Date: 2026-12-14
- Issue: #385
- Supersedes: the destinations of [ADR 0005](0005-bottom-bar-inside-a-space.md). Its bar inside a space stays.

## Context

A space's bar had Calendar, Tasks and Expenses. The first two showed the same items twice, each with its own filters, and Tasks opened with a big card. A check on every row let a stray tap complete an item nobody had read. The assistant was behind a small button, and what it proposed was reviewed on another screen, where asking for a change was a form away from the conversation that made the plan.

## Decision

**The bar is Assistant, Tasks, Expenses. A space opens on Tasks, in the middle. A plan is a message of the assistant's chat: the user keeps writing to change it, and one button in it saves it.**

- **Tasks has two views**, the list by day and the month, with the same filters. A button switches them. What is completed has its own screen.
- **A row is opened before it is completed.** It has no check: a tap opens it in place, one at a time, with its details, "Mark as done" and "Details". Completing offers to undo it, except for a repeating item, which has already moved to its next date.
- **The assistant sends nothing until the user writes.** Consent is asked on the first message, and opening the tab spends no quota. The question that starts a plan is the app's own, in the user's language.
- **The conversation goes with each message.** `POST /quick-add` and `POST /adjust-plan` take the last 30 messages, of at most 300 characters each, and a changed plan comes back with a sentence. The server keeps nothing ([ADR 0007](0007-assistant-on-our-own-server.md)), and the app keeps the chat in memory only, for as long as the space is open.
- **Everything proposed is in unless it is left out**, and only the newest plan can be saved. Saving is the confirmation: nothing is written before it.
- **The review board stays for templates** (#105), which have no conversation. Asking the assistant for a change is gone from it.

## Alternatives considered

- **Four destinations, with the assistant as the fourth.** Keeps the two copies of the same list.
- **A check on the row, with an undo.** One tap less, but the undo is gone by the time someone notices an item they never meant to complete.
- **A button to edit the plan.** It asks the user to say they are about to change something. Writing it is enough, because the assistant has the plan and the conversation.
- **Conversations kept on the server or in Firestore.** They would survive a restart, but they are personal text to store, secure and delete, for a plan that is made in one sitting.

## Consequences

- Completing takes two taps.
- The calendar's markers and the list read the same listener, so the query for dated items is gone. Its index stays until no build that uses it is left.
- A chat left half way is lost when the app closes. What was saved is not.
- A longer prompt on each message makes the model a little slower to answer.
- The server takes calls without a conversation, so older builds keep working. The server is deployed before the app.
