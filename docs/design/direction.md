# Visual direction

Status: applied by #242, simplified by #241 ([ADR 0010](../adr/0010-standard-navigation-and-one-item-form.md)); colour replaced by #293 ([ADR 0012](../adr/0012-three-colours-and-a-flat-page.md)). Where this page and an ADR differ, the ADR wins. The [prototype](https://claude.ai/artifact/1XjocjcaXPPbmwpz3Zxoma) shows every screen below in light and dark, and you can tap through it.

**In one line:** three colours on a flat page, soft panels on it inside a screen gutter, and type is big and bold.

## References

Screens from each app's App Store listing, viewed on 2026-11-02.

| App | What to take from it |
|---|---|
| [Flighty](https://apps.apple.com/us/app/flighty-live-flight-tracker/id1358823008) | Big numbers as the voice of the app. A row of people that filters the list |
| [Things 3](https://apps.apple.com/us/app/things-3/id904237743) | Quiet rows, not a card per entry. Calendar and to-dos together in Today |
| [Structured](https://apps.apple.com/us/app/structured-daily-planner-todo/id1499198946) | The day as one thing to read, with a check on every row |
| [Copilot](https://apps.apple.com/us/app/copilot-track-budget-money/id1447330651) | "You just approve": suggestions you confirm in a batch. The model for the review board |
| [Tricount](https://apps.apple.com/us/app/tricount-split-settle-bills/id349866256) | A balance as a sentence: person, then amount |
| [Splitwise](https://apps.apple.com/us/app/splitwise/id458023433) | Amount first in the expense form |
| [Co-Star](https://apps.apple.com/us/app/co-star-personalized-astrology/id1264782561), [CHANI](https://apps.apple.com/us/app/chani-your-astrology-guide/id1532791252) | Space without neon or stars: a space theme can be light and grown-up |
| [Tody](https://apps.apple.com/us/app/tody/id595339588), [Sweepy](https://apps.apple.com/us/app/sweepy-home-cleaning-schedule/id1498897320) | What a recurring chore needs to say: how it stands and whose it is |
| [OurHome](https://apps.apple.com/us/app/ourhome-by-elusios/id6753957205) | What to avoid: the same app with a default look, one bar per screen |

Lists and chores also follow Material 3 Expressive: the [launch post](https://m3.material.io/blog/building-with-m3-expressive) with its seven tactics, the [research](https://design.google/library/expressive-material-design-google-research) behind it, and the promos [Introducing: Material 3 Expressive](https://www.youtube.com/watch?v=n17dnMChX14) and the [September 2025 Pixel Drop](https://www.youtube.com/watch?v=yPG0LCQF87s).

## The direction

**Colour.** Three key colours, each used as tones: a cool neutral for the page, panels and text, the brand blue for the accent (the add button, colour headers, the selected tab, the assistant) and a warm coral beside it (warnings). The page is one flat neutral. A space has no colour of its own: its people tell it apart. Outside the three there is only error, a crimson kept well away from the coral so an owed balance never reads as a failure, and the balance pair, teal to get back and coral owed. When the phone asks for more contrast (Android's contrast level, iOS's Increase Contrast) the app takes a high-contrast variant of the same tones: every text pair 7:1 and the page, a panel and a field further apart. Ink is navy (`#0E1230`), the primary action is ink on light and paper on dark ([ADR 0012](../adr/0012-three-colours-and-a-flat-page.md)).

**Type.** Big and bold. [Jost](https://fonts.google.com/specimen/Jost) for everything, a Futura descendant, the family [used on the Apollo 11 plaque](https://www.typeroom.eu/articlehow-apollo-11-launched-futura-moon). Martian Mono for amounts, times and dates. Headlines at 42, section heads at 19, rows at 18. Both are open licence and render Catalan and Spanish correctly. Space Mono was rejected: its `€` is undersized.

**Depth.** Tones of the neutral, no outlines. A panel is white on the grey page in light, one step up in dark, with a shadow you only just see; a field in it is one step deeper, and a tonal button is a blue container. Panels keep a gutter to the screen edges on every screen (edge-to-edge panels looked wrong on a real device) and stack with 8dp gaps.

**Shape.** Panels 24, controls 14, avatars and the add button full circles. Lists and chores mix bigger shapes: see below.

**Space.** A little: the Orbit mark, and a chore's rotation drawn as members around a disc. Words stay plain: the glossary still says space and member.

**Motion.** A ring closes when something is done. `OrbitMotion` springs as today.

### Rules this adds

- **One add.** A floating pill in the accent, in the same place everywhere, that says what it adds: "New task", "Add on Wed 9" on a picked day, "New expense". One tap always adds, it never opens a menu. On Expenses a small tonal button above it starts from a receipt.
- **One row of controls.** A destination opens with the number that matters ("6 to do", a balance) and its icon buttons on the same line, the most used first: the other view, the filters, what is completed. No row of chips, and no section header repeats it.
- **Labels stay quiet.** Days and groups are a small label with a line beside it, so the rows are what is read first. A row never repeats its day.
- **Read, then complete.** A task opens in place before it can be marked as done, so a stray tap completes nothing.
- **Dashed means proposed.** What the assistant suggests has a dashed ring until someone confirms it.
- **One check.** A circle that morphs into a cookie when done, the same on a checklist and on the plan of a template.
- **Fills are decorative on the page** (under 3:1 there). A selected tab or a done row also changes ink or shows a tick, and a balance has its sign and words, so colour never carries the meaning alone.

### Rules from #241

The look stays; these keep the structure plain, the way phone apps people already know work.

- **Standard navigation.** A place the user goes is a screen on the stack, with a back arrow, and system back and swipe-back do the same. Sheets are only for a short task (who, when, the reminder, an invitation, a role) and dialogs for what cannot be undone.
- **Edit in the body.** A colour header shows. The one exception is the title of an item or an expense, typed in place with a pencil beside it. Everything else that changes is a labelled row or field in the body.
- **One text per idea.** An item has a title and a description.
- **Lists are lists.** Things of the same kind are rows in one vertical list. No tiles, carousels or sideways scrollers for content.
- **One layout per screen.** A screen does not change shape with what it holds. Sections keep their order, and an empty one shows its add row.
- **Still, not animated.** Motion only for feedback: a press, a check, a page change (a pushed screen slides in from the end, a swipe moves between a space's destinations). Faces and shapes never drift on their own.

## Layout

```
Spaces (from the title)
  └── New space  create one or join with an invite
Last space opened
  ├── Assistant  one chat: add a line, plan something
  ├── Tasks      what is to do, by day or on the month (members + settings in the top bar)
  └── Expenses   what you owe, who owes what, ledger

Floating add → says what it adds: a new task (on the picked day in the month), a new expense.
  On Expenses, a small button above it → a receipt
Over the bar: item, list, expense form, completed tasks
```

| Screen | How it works |
|---|---|
| Opening | The last space, not the list. The list is one tap away on the title |
| Spaces | A panel per space led by the faces of the people in it, or its initials on a shape while it is only yours: the name, what matters ("2 for you today") |
| New space | A page of its own: the mark, a big title, then the assistant, creating by hand and joining with a code or link, separated by "or". The assistant opens its chat on a page of its own, which ends in the new space; the manual paths land in the space. The empty spaces list offers the same three choices, plus "Start from a template": a page of Flat, Family, Trip and Team (#105). A template is a fixed plan in `SpaceTemplate` that opens on the review board, where it is confirmed. It assigns nobody by name, rotates nothing and puts no amount on a bill: a new space has only its owner, and only the user knows the amounts |
| Calendar | The other view of Tasks. The month is a panel like the date picker: up to three bars below each date show how much is on it, with outlined bars for completed days and thicker coral bars for late work (#394). A light border separates days, and stronger borders distinguish today and the selected date. The day picked lists its items under the month. Swiping the month, or its arrows, changes month, and the labeled Today button in the month's header brings back the current month and day (#332). It uses the accent when another date is shown. A day in the past also lists, tinted, what was completed on it. The add button says "Add on <day>" and creates its task on the day picked, so an empty day only says so |
| Add button | One pill that says what it adds, one tap. On Expenses the pill is "New expense" and a small button above it starts from a receipt, where the phone can read one |
| Empty space | The assistant is the first thing, "Add something yourself" is one tap away |
| Tasks | How much there is to do, and in red how much is late, beside three icon buttons: the calendar or the list, the filters, and what is completed. Then the items by day: the late days first and in red, "Today", "Tue 15", and "Any time" last. A row is the title, a time or how far along a list is, and the faces. A tap opens it in place, one at a time, with its description, its repeat and the two things to do with it: Mark as done and Details. A list opens instead of being marked. Marking one as done says so, with Undo |
| Completed | A screen of its own, by the day they were completed, each with who did it and when. A row opens to Reopen and Details |
| Item | The same form for every item: a colour block with the title typed in place (the pencil says so), then Who and When rows, and Reminder once it has a date, the description as tall as its text, the checklist with its add row last, and the history: "Ana marked it done", "You reopened it". One button at the bottom: Create, or Mark done on an item without entries; ticking the last entry finishes a list. On scroll the title shrinks away and the row with the back arrow stays; it comes back at the top |
| Add | Type a title and Create. Who, when and the checklist can be filled first or later; nothing is written before Create |
| Expenses | The user's own balance on top, in words and with a teal + or a coral − beside the amount, and two icon buttons: the filters, then the balances. The ledger is one long list by day, newest first; a row is the payer's face, the title over "You paid", "Your share €12" or "Paid by Ana", and the amount. A reimbursement reads "Bea paid Ana" with both faces on a tinted row. Balances is Settle up, every payment that would settle the group, the user's first: "You owe Ana" with Mark as paid, "Bea owes you" and "Bea owes Ana" with nothing to press, then everyone's balance |
| Expense form | The item's colour header, with the title typed in place. Amount first, then Paid by and Date as rows with a sheet. Split between says how much is assigned; everyone is a row with their share at the end, typed there for custom amounts: tap to leave someone out. An automatic share is its amount greyed in an empty field; typing fixes it, and the undo icon inside a fixed one makes it automatic again |
| Settings | A screen like the account: Edit name (a sheet) and Invite people (a sheet) for an owner or admin, then the members with their roles, then Leave or Delete space after a dialog, each group as rows |
| Member | A screen with a colour header: their face, name and role, then what they have and did lately. For the owner a Role row opens a sheet: Member or Admin, and "Make owner" for an admin, after a dialog |
| Assistant | One chat. It opens on what it can do, not on a message: a title, Plan something and the field at the bottom, where a line like "pay the rent on the 1st" adds. Planning asks one question at a time, with chips, Skip and Decide for me. Either way the plan is a message: its tasks open in place to be left out, and "Save to Flat 4B" saves the rest. Writing on changes the plan, which comes back with what is New or Changed, and the older one folds to a line. Nothing is saved before the button, and everything can be added by hand in Tasks |
| Review board | For the plan of a template. Under the space's name, each proposal as a row with a check that accepts it; a tap opens it in the item form to edit (Done) or remove, and Accept all, beside the count, accepts the rest. Continue opens a sheet that sums up what will be created; its Confirm saves it all in one go and opens the space (#76) |

## Confirming task details

Who, When, Reminder, Effort and a checklist entry end in one Save at the bottom of their sheet. Closing the sheet any other way discards what changed; Back on a nested page returns to the editor. See [state and ViewModels](../architecture/state-and-viewmodels.md#confirming-and-cancelling-task-details).

## Lists and chores

This is the part of the app that gets touched every day, so it is where the look is loudest. The rest of the app stays calm around it. Each choice comes from a tactic in the Expressive post.

| Tactic | What Orbit does |
|---|---|
| Rich colour | The item's and the expense's header are solid fills in the accent's vivid tone. Text on them is always navy, at least 4.5:1 |
| Containment | Rows of a group have 3dp gaps, tight corners (8) where they meet and big ones (28) at the ends. A ticked entry stays a tinted panel |
| Variety of shapes | A row's icon sits on a cookie, a clover or a sunny. Each member has a shape as well as a colour, so people can be told apart without relying on colour |
| Motion | A pressed row rounds off. The check goes circle, squircle while pressed, cookie when done. Springs, not fades |
| Typography | Section heads at 24, an item's name big in its header |

The list keeps a plain vertical list on purpose. The research behind Expressive found that replacing a familiar list with something more unusual hurt usability, so the personality goes around the rows and not into how they work.

## Tried and dropped

- **Printed, stamped look** (ink outlines, hard shadows, orange): strong but cartoonish.
- **Flat rows with hairlines only:** integrated but too flat, and it looked like any clean web app.
- **A curved horizon** between header and list, and thin orbit lines in the header: dropped, the disc does the job.
- **Deep Field** (always dark, glow) and **Star Chart** (one blue ink, serif): both narrower than what the app needs.
- **Faces that float with physics**, lists as staggered tiles and settings as a sheet with pages (#242 to #262): distinctive, but each taught its own rule. Replaced by #241.
