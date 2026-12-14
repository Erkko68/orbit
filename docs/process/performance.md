# Performance pass

How the numbers for #124 are taken, so another person can repeat them, and where they are written down. Measure on the same device and build each time, and note both next to the result. Before measuring, check what is installed: `adb shell dumpsys package <package> | grep lastUpdateTime` must be the day of the build you mean to measure (see "Emulator").

## Data: a space of 1,000 items

`firebase/seed/seed.mjs` writes one space and 1,000 open items into the **dev** project, as an ordinary test account (email and password), so the real rules apply and no admin key is involved. The items are deterministic ([generate.mjs](../../firebase/seed/generate.mjs)): 80% have a date from 30 days before the day it runs to 150 after, and some have a time, a repeat, a reminder, effort, an assignee or a checklist. `firebase/tests/seed.test.js` checks that `firestore.rules` accepts these documents (written through the SDK, not the REST path), that their dates and times have the schema's format, and how they are encoded for REST. A rules change that rejects them fails there.

```powershell
$env:FIREBASE_API_KEY = "<the dev project's web API key>"
$env:SEED_EMAIL = "<a test account of the dev project>"
$env:SEED_PASSWORD = "<its password>"
node firebase/seed/seed.mjs            # --dry-run prints what it would write
```

Sign in to the app with that account to see the space `perf-124`. Run the seed **once and keep the space**: deleting a space only deletes its document, and its items stay behind, unreadable and out of reach of the rules ([schema](../data/firestore-schema.md)), so a second space would leave 1,000 orphans. A second run fails because `perf-124` exists. All items are open: the rules refuse to create one already done.

The REST sign-in uses the web API key. If the key is restricted to Android apps, or Firestore requires App Check, the seed is refused: use a key for the dev project that allows the Identity Toolkit and Firestore REST calls. The batches of 100 items passed in the emulator and then against the dev project, where the seed ran once.

## What is measured

| Measure | How | Notes |
|---|---|---|
| Cold start | `adb shell am force-stop <package>`, wait 5 s, then `adb shell am start -W -n <package>/<activity>`; ten runs, median `TotalTime` | Signed out and signed in with the 1,000-item space in the account. Check each run says `LaunchState: COLD` |
| Assistant, first question | Time from opening the assistant (from accepting the notice, the first time) to the first question on screen | The first question is asked without the model ([assistant server](../backend/assistant-server.md)), so this is mostly the network |
| Assistant, plan | Time from the last answer to the proposed plan | Depends on the server's model and hardware: write down `ASSISTANT_MODEL` and where it runs |
| Scrolling Tasks and Calendar | Frames slower than 16 ms in `adb shell dumpsys gfxinfo <package> framestats` over 12 swipes down and 12 up (`adb shell input swipe`), after one warm-up pass that is discarded; three passes. The janky share is the `Janky frames` line of `dumpsys gfxinfo` (frames that missed their deadline), the percentiles are its frame times. Calendar's month view is not scrolled: it is stepped 6 months forward and 6 back by tapping, 0.7 s apart, so it is a different load and its share is not comparable with the others | In the 1,000-item space, Tasks and Calendar (month and list). Check the screen before and after each pass: a swipe can end on an item, and a list still showing "Loading" measures the spinner |

## Results

Scrolling, the cold start and one run of the assistant are measured.

| Date | Device and build | Measure | Result | Verdict |
|---|---|---|---|---|
| 2026-12-14 | Emulator `Medium_Phone_API_37.0` (x86_64, Android 17, 4 GB), debug build, signed out | Cold start, 12 runs, `am start -W` | `TotalTime` median 3,025 ms, min 2,674, max 4,737; all `LaunchState: COLD` | Not judged: a debug build on an emulator says little about a phone |
| 2026-12-14 | Same emulator, debug build installed 2026-12-14 19:59, signed in, space `perf-124` | Cold start, 8 runs (the method asks for ten), `am start -W` | `TotalTime` median about 4.3 s (3,928 to 5,633); all `LaunchState: COLD` | Not judged. The screen of the first frame was not checked, so it is not known whether it includes loading data. Not comparable with the signed-out row: other build state and the emulator ran with the host GPU, headless |
| 2026-12-14 | Same | Scroll Calendar, list view | Median 17 to 18 ms, 99th percentile 34 to 44 ms, 19 to 20% of frames janky (3 passes) | Lowest median and 99th percentile of the three, but not the lowest janky share |
| 2026-12-14 | Same | Scroll Calendar, month view (6 months forward and 6 back by tapping, 0.7 s apart) | Median 25 to 26 ms, 99th percentile 200 to 350 ms, 11 to 16% janky | The 99th percentile frame is 200 to 350 ms, probably at a month change (not checked frame by frame) |
| 2026-12-14 | Same | Scroll Tasks | Median 46 to 48 ms, 99th percentile 73 to 150 ms, 75 to 85% janky (3 passes) | The slowest screen: median about 2.6 times Calendar's list and about 1.7 times the Settings reference, on the same emulator |
| 2026-12-14 | Same emulator and the build installed 2026-12-14 19:59, signed in, the assistant server the app calls (`https://orbit.biri.es`), a new-space interview in English | Assistant, first question | First seen on the first poll, 2.3 s after accepting the notice (a single run; polls are about 2.8 s apart, so it was there by then) | Not judged. No model is involved: the first question is fixed, and this time includes saving the consent |
| 2026-12-14 | Same | Assistant, next question with the model, one interview (answer 1 free text, answers 2 to 4 options) | After answer 1: 23.3 s at most (the first model call). After answers 2 and 3: 7.0 s at most each | Not judged. Single run; each figure is the poll that first saw the new question, so the real time is up to about 2.8 s less |
| 2026-12-14 | Same | Assistant, plan | 54 s at most after the last answer (4 proposed items, none accepted) | Not judged. Single run on a server whose model and hardware were not read, in English only: not measured in Spanish, Catalan or Italian ([ADR 0007](../adr/0007-assistant-on-our-own-server.md) warns a small model may plan worse in Spanish, Catalan and English) |

Reference taken in the same setup (same emulator, host GPU, headless, the same swipes): the Settings list gave a median of 26 to 29 ms, a 99th percentile of 65 to 200 ms and 16 to 23% janky over three passes. That is the floor of this emulator: Calendar's list is under it, Tasks is well above it. An earlier Settings run, in another GPU mode and not recorded with its setup, gave a median of 40 ms and is not used. These figures compare screens and let a fix be checked before and after; they are not a verdict against 16 ms, which needs a phone.

Likely cause of Tasks, read in the code and not shown: `SpaceHomeScreen` passes `scrollable = true`, so `OrbitScreen` wraps the content in `verticalScroll`, and `SpaceItemsTab` is a plain `Column` with a `for` over the groups whose `OrbitGroup` is not lazy, so every row is composed at once. Calendar's list has the same structure (`SpaceCalendarTab`, a `for` over the days in the same `verticalScroll`) and is fast, so composing everything at once does not explain the difference on its own: it may be the number of rows each shows, the cost of an `OrbitTaskRow`, or the Done section. Count the rows each screen composes, then change one thing and measure again.

Before these 12 runs, ten others are discarded: they were taken soon after the emulator booted, with 3 s between `force-stop` and `start`; one gave no `TotalTime` and the other nine ranged from 2.8 s to 16.4 s. The 12 runs used 5 s between them and came later. Why the first ten were so much slower and more variable is not established (the emulator showed about 129 MB of free RAM afterwards, which may or may not be related), so check that the runs of a set agree before trusting them. The 12 runs come from one session on one emulator and are spread out (the slowest, 4,737 ms, is 57% above the median). `TotalTime` ends at the first frame of `MainActivity`, which signed out is the sign-in screen (checked on a screenshot after the last run), so it does not include loading a space. Repeat on a release build and on a real phone before calling the start-up fast or slow. The 12 runs were taken before it was noticed that the emulator could hold an older install of the app than the one built: the install date was not checked then, so which build they ran is not established.

The assistant was timed by polling the screen with `adb shell uiautomator dump` right after tapping Send (for the first question, after accepting the notice) and noting when the question changed; "Thinking…" showed at the first poll after answer 1. Nothing was saved: the interview was closed on the plan, which saves nothing until it is accepted, and the list of spaces afterwards still held only `perf-124`. The slowest steps are the first model call and the plan, so repeat them on a warm and a cold model before setting a limit. While doing this, the notice before the first interview said the answers go "to an AI provider (Google Gemini)", whereas [ADR 0007](../adr/0007-assistant-on-our-own-server.md) puts the assistant on our own server; the text and the decision do not agree.

One run froze: after typing an answer in the interview, a screenshot showed the app's start screen for over a minute, the log had no error, and `top` showed the app idle, until it was stopped and started again. It was the build installed 2026-12-14 19:59, and it was not reproduced.

## Emulator

- A build installed earlier can come back: after restarting the emulator without a saved snapshot the app was the one from 2026-11-03, six weeks old, and a first set of Tasks figures and an ANR were taken on it and discarded. Reinstall with `adb install -r <apk>` (keeps the session) and check `lastUpdateTime`.
- The window of the emulator can stay black with `glReadPixels error 0x506` (two GPUs). Headless with the host GPU (`-no-window -gpu host`) gave valid screenshots and no errors, and `-gpu swiftshader_indirect` shows the window but is slower. Stop it with `adb shell reboot -p`, not `adb emu kill`, so the session is kept.
- If it cannot resolve names after a network change (`ping` to an IP works, to a host does not), start it with `-dns-server 8.8.8.8`.
- Signing in from a development PC needs that PC's debug-keystore SHA-1 in the Firebase app and in the Android restriction of the project's API key; otherwise the sign-in fails with `Permission denied on the service`.

What is slow is fixed in the same pull request, or gets its own issue linked here. Tasks and the month change: [#386](https://github.com/Erkko68/orbit/issues/386), to be done with or after #385, which rewrites that list. The consent text: [#387](https://github.com/Erkko68/orbit/issues/387).
