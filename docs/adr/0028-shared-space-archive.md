# ADR 0028: Archived spaces are read-only for all members

- Status: Proposed
- Date: 2026-12-14
- Issue: #110

## Context

A temporary group may finish its trip or project and still need to consult its tasks and expenses. Sprint 0
requirement F2.6 calls for archiving the shared space in that case.

## Decision

Only the owner can archive and restore the space, with confirmation in space settings. An optional boolean
`archived` on the space document stores the shared status. Existing spaces without it are active.

The space list puts archived spaces in their own section. All members can still open them. Orbit starts in
the list when the last space is archived. Items, expenses, balances and history remain readable. Changing
space settings or content, recording completions and settlements, joining by invitation, and applying
assistant proposals require an active space.

## Alternatives considered

- A personal setting would let each member tidy their own list, but could not mark a temporary space as finished for the group.
- Leaving archived spaces editable would let the group change the records of a finished trip or project.

## Consequences

Restoring only changes the archive flag and brings back the usual permissions. Firestore rejects writes
that reach it while the space is archived, including edits queued on a device with stale data. Reminders and
push preferences keep their existing behavior. Personal account maintenance can still update profile copies,
leave memberships, or remove a space the closing account owns alone.
