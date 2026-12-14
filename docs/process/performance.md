# Performance pass

How the numbers for #124 are taken, so another person can repeat them, and where they are written down. Measure on the same device and build each time, and note both next to the result.

## Data: a space of 1,000 items

`firebase/seed/seed.mjs` writes one space and 1,000 open items into the **dev** project, as an ordinary test account (email and password), so the real rules apply and no admin key is involved. The items are deterministic ([generate.mjs](../../firebase/seed/generate.mjs)): 80% have a date from 30 days before the day it runs to 150 after, and some have a time, a repeat, a reminder, effort, an assignee or a checklist. `firebase/tests/seed.test.js` checks that `firestore.rules` accepts these documents (written through the SDK, not the REST path), that their dates and times have the schema's format, and how they are encoded for REST. A rules change that rejects them fails there.

```powershell
$env:FIREBASE_API_KEY = "<the dev project's web API key>"
$env:SEED_EMAIL = "<a test account of the dev project>"
$env:SEED_PASSWORD = "<its password>"
node firebase/seed/seed.mjs            # --dry-run prints what it would write
```

Sign in to the app with that account to see the space `perf-124`. Run the seed **once and keep the space**: deleting a space only deletes its document, and its items stay behind, unreadable and out of reach of the rules ([schema](../data/firestore-schema.md)), so a second space would leave 1,000 orphans. A second run fails because `perf-124` exists. All items are open: the rules refuse to create one already done.

The REST sign-in uses the web API key. If the key is restricted to Android apps, or Firestore requires App Check, the seed is refused: use a key for the dev project that allows the Identity Toolkit and Firestore REST calls. The batches of 100 items passed in the emulator; the live project is not checked until the first run.

## What is measured

| Measure | How | Notes |
|---|---|---|
| Cold start | `adb shell am force-stop <package>`, wait 5 s, then `adb shell am start -W -n <package>/<activity>`; at least ten runs, median `TotalTime` | Signed out (done) and signed in with the 1,000-item space in the account (not done). Check each run says `LaunchState: COLD` |
| Assistant, first question | Time from sending the first message to the first question on screen | The first question is asked without the model ([assistant server](../backend/assistant-server.md)), so this is mostly the network |
| Assistant, plan | Time from the last answer to the proposed plan | Depends on the server's model and hardware: write down `ASSISTANT_MODEL` and where it runs |
| Scrolling Tasks and Calendar | Frames slower than 16 ms in `adb shell dumpsys gfxinfo <package> framestats` over a fling from top to bottom | In the 1,000-item space, Tasks and Calendar (month and list) |

## Results

Only the cold start is measured so far; the assistant and the 1,000-item space are not.

| Date | Device and build | Measure | Result | Verdict |
|---|---|---|---|---|
| 2026-12-14 | Emulator `Medium_Phone_API_37.0` (x86_64, Android 17, 4 GB), debug build, signed out | Cold start, 12 runs, `am start -W` | `TotalTime` median 3,025 ms, min 2,674, max 4,737; all `LaunchState: COLD` | Not judged: a debug build on an emulator says little about a phone |

Before these 12 runs, ten others are discarded: they were taken soon after the emulator booted, with 3 s between `force-stop` and `start`; one gave no `TotalTime` and the other nine ranged from 2.8 s to 16.4 s. The 12 runs used 5 s between them and came later. Why the first ten were so much slower and more variable is not established (the emulator showed about 129 MB of free RAM afterwards, which may or may not be related), so check that the runs of a set agree before trusting them. The 12 runs come from one session on one emulator and are spread out (the slowest, 4,737 ms, is 57% above the median). `TotalTime` ends at the first frame of `MainActivity`, which signed out is the sign-in screen (checked on a screenshot after the last run), so it does not include loading a space. Repeat on a release build and on a real phone, signed in with the seeded space, before calling the start-up fast or slow.

What is slow is fixed in the same pull request, or gets its own issue linked here.
