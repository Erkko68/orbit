# ADR 0023: Repeat reminders after the deadline

- Status: Proposed
- Date: 2026-12-03
- Issue: #101

## Decision

Keep the existing list of offsets and add an optional `hourly` or `daily` repeat to the reminder module. The sheet edits a draft, like When and Effort: Save confirms all changes and closes it; closing without Save discards the draft. Adding a preset or a custom offset returns to the list without persisting it. A failed Save keeps the draft for retry; duplicate submissions are blocked. For a new item, Save updates its local form and Create still persists the item. A repeat starts strictly after the deadline: one elapsed hour, or one calendar day at the same local time. No burst of missed reminders is delivered. A repeat is independent of the offsets, and an empty offsets list may keep the repeat alone. Changing either preserves the other. Removing both removes the module.

Daily repeats follow local calendar time across daylight-saving changes. Completing a recurring occurrence cancels its repeats and follows the rolled-forward schedule; reopening an overdue item resumes at its next future slot.

Android persists the repeating specification and rearms a single inexact alarm on each delivery, also when notifications are disabled. Reboot and clock/time-zone changes restore the alarms. Existing FCM resync cancels or changes them when another Android phone edits the item. Offline phones cannot learn a remote completion immediately.

iOS cannot defer an indefinitely repeating local calendar trigger until an arbitrary future deadline. Without APNs or guaranteed background execution, prepare a finite queue of future one-shot requests and renew it on reminder sync, app launch and foreground entry. Use the earliest repeats in the slots remaining below 60 pending requests, reserving headroom below the system limit. The queue is shared across items and can run out while Orbit stays closed. The user accepted this limit; the reminder sheet explains it. Do not silently schedule repeats before the deadline or describe the iOS queue as unlimited.

## Consequences

Old documents omit the repeat and retain their current behaviour. No new backend, quiet-hours setting or notification preference is introduced. Schema, rules and tests cover the new field. Android/iOS device checks remain separate from host tests and CI compilation.
