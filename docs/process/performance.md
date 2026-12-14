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
| Cold start | `adb shell am start -W -n <package>/<activity>` after `adb shell am force-stop <package>`, ten runs, median `TotalTime` | Signed in, with and without the 1,000-item space in the account |
| Assistant, first question | Time from sending the first message to the first question on screen | The first question is asked without the model ([assistant server](../backend/assistant-server.md)), so this is mostly the network |
| Assistant, plan | Time from the last answer to the proposed plan | Depends on the server's model and hardware: write down `ASSISTANT_MODEL` and where it runs |
| Scrolling Tasks and Calendar | Frames slower than 16 ms in `adb shell dumpsys gfxinfo <package> framestats` over a fling from top to bottom | In the 1,000-item space, Tasks and Calendar (month and list) |

## Results

Not measured yet.

| Date | Device and build | Measure | Result | Verdict |
|---|---|---|---|---|
| | | | | |

What is slow is fixed in the same pull request, or gets its own issue linked here.
