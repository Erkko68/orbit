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

**Colour.** Three key colours, each used as tones: a cool neutral for the page, panels and text, the brand blue for the accent (the add button, colour headers, the selected tab, the assistant) and a warm coral beside it (the turn card's shape, warnings). The page is one flat neutral. A space has no colour of its own: its people tell it apart. Outside the three there is only error and the balance pair, teal to get back and coral owed. Ink is navy (`#0E1230`), the primary action is ink on light and paper on dark ([ADR 0012](../adr/0012-three-colours-and-a-flat-page.md)).

**Type.** Big and bold. [Jost](https://fonts.google.com/specimen/Jost) for everything, a Futura descendant, the family [used on the Apollo 11 plaque](https://www.typeroom.eu/articlehow-apollo-11-launched-futura-moon). Martian Mono for amounts, times and dates. Headlines at 42, section heads at 19, rows at 18. Both are open licence and render Catalan and Spanish correctly. Space Mono was rejected: its `€` is undersized.

**Depth.** Tones of the neutral, no outlines. A panel is white on the grey page in light, one step up in dark, with a shadow you only just see; a field in it is one step deeper, and a tonal button is a blue container. Panels keep a gutter to the screen edges on every screen (edge-to-edge panels looked wrong on a real device) and stack with 8dp gaps.

**Shape.** Panels 24, controls 14, avatars and the add button full circles. Lists and chores mix bigger shapes: see below.

**Space.** A little: the Orbit mark, and a chore's rotation drawn as members around a disc. Words stay plain: the glossary still says space and member.

**Motion.** A ring closes when something is done. `OrbitMotion` springs as today.

### Rules this adds

- **One add.** A floating pill in the accent, in the same place everywhere, that says what it adds: "New task", "Add on 9 Dec" on a picked day, "New expense". One tap always adds, it never opens a menu. A second way in is a small tonal button above it: Quick add (with the assistant under it) on Calendar and Tasks, a receipt on Expenses.
- **One row of controls.** A destination has one row on the page: a segmented switch for its views and a filter button with the count of what is on, which opens one sheet. No row of chips, and no section header repeats it.
- **Dashed means proposed.** What the assistant suggests has a dashed ring until someone confirms it.
- **One check.** A circle that morphs into a cookie when done, the same in Calendar, Tasks and lists.
- **Fills are decorative on the page** (under 3:1 there). A selected tab or a done row also changes ink or shows a tick, and a balance has its sign and words, so colour never carries the meaning alone.

### Rules from #241

The look stays; these keep the structure plain, the way phone apps people already know work.

- **Standard navigation.** A place the user goes is a screen on the stack, with a back arrow, and system back and swipe-back do the same. Sheets are only for a short task (who, when, the reminder, an invitation, a role) and dialogs for what cannot be undone.
- **Edit in the body.** A colour header shows. The one exception is the title of an item or an expense, typed in place with a pencil beside it. Everything else that changes is a labelled row or field in the body.
- **One text per idea.** An item has a title and a description.
- **Lists are lists.** Things of the same kind are rows in one vertical list. No tiles, carousels or sideways scrollers for content.
- **One layout per screen.** A screen does not change shape with what it holds. Sections keep their order, and an empty one shows its add row.
- **Still, not animated.** Motion only for feedback: a press, a check, a page change. Faces and shapes never drift on their own.

## Layout

```
Spaces (from the title)
  └── New space  create one or join with an invite
Last space opened
  ├── Calendar  headline, then the month or the list by day (members + settings in the top bar)
  ├── Tasks     filters, lists, chores, bills, events, tasks
  └── Expenses  what you owe, who owes what, ledger

Floating add → says what it adds: a new task (on the picked day in the month), a new expense.
  Small button above it → Quick add and the assistant; on Expenses, a receipt
Over the bar: item, list, expense form, interview, review board
```

| Screen | How it works |
|---|---|
| Opening | The last space, not the list. The list is one tap away on the title |
| Spaces | A panel per space led by the faces of the people in it, or its initials on a shape while it is only yours: the name, what matters ("2 for you today") |
| New space | A page of its own: the mark, a big title, then the assistant, creating by hand and joining with a code or link, separated by "or". The assistant opens the existing interview and its consent notice; the manual paths land in the space. The empty spaces list offers the same three choices, plus "Start from a template": a page of Flat, Family, Trip and Team (#105). A template is a fixed plan in `SpaceTemplate` that opens on the plan review board and is confirmed like the assistant's. It assigns nobody by name, rotates nothing and puts no amount on a bill: a new space has only its owner, and only the user knows the amounts |
| Calendar | Month \| List in a segmented switch, with the filter button beside it. The month is a panel like the date picker: days with open items are filled, today has a ring, and the day picked lists its items under it. Swiping the month, or its arrows, changes month, and today's number on a small rounded square in the month's header brings back the current month and day (#332): always there so the month's name never moves, and in the accent once what is shown is not today. Each row is an agenda row, as Google and Samsung Calendar list them: the time (or "All day") first, the title, a short label (overdue since, how far along a list is) and the faces. A tap opens the item: a calendar row has no check, so nothing is completed by a stray tap, and the item's own button completes it. A day in the past also lists, ticked, what was completed on it. The add button says "Add on <day>" and creates its task on the day picked in the month, so an empty day only says so, with no add row of its own. The list goes Overdue, then each day to the end of the week. The members' faces and a settings button in the top bar open the settings |
| Add button | One pill that says what it adds, one tap. On Calendar and Tasks a small tonal button above it opens Quick add (one line the assistant turns into items, in a sheet, #93), with "Plan with the assistant" under an "or"; it is not there when the assistant is turned off. On Expenses the pill is "New expense" and the small button starts from a receipt, where the phone can read one |
| Empty space | The assistant is the first thing, "Add something yourself" is one tap away |
| Tasks | Mine \| All in a segmented switch, and the filter button for a member or a kind. Your turn on top, then what is to do grouped by when, as Samsung and Google Tasks do: Overdue, Today, This week, Later, No date. Done is folded to its count. Every item is the same row: the check, the title, when and how far along, and the faces at the end. The description stays in the item. The check of a list opens it |
| Item | The same form for every item: a colour block with the title typed in place (the pencil says so), then Who and When rows, and Reminder once it has a date, the description as tall as its text, the checklist with its add row last, and the history: "Ana marked it done", "You reopened it". One button at the bottom: Create, or Mark done on an item without entries; ticking the last entry finishes a list. On scroll the title shrinks away and the row with the back arrow stays; it comes back at the top |
| Add | Type a title and Create. Who, when and the checklist can be filled first or later; nothing is written before Create |
| Expenses | As Tricount splits it: the user's own balance on top, the one vivid row (teal to get back, coral owed, with a + or −), and a tap on it opens Balances. Then Expenses \| Balances in a segmented switch. Expenses is the month's ledger by day, newest first, each day's header with what was spent; a row is the payer's face, the title over "You paid", "Your share €12" or "Paid by Ana", and the amount. A reimbursement reads "Bea paid Ana" with both faces on a tinted row. The month selector and the filter button sit above it. Balances is Settle up, every payment that would settle the group, the user's first: "You owe Ana" with Pay, "Bea owes you" and "Bea owes Ana" with nothing to press, then Everyone's balance, quiet |
| Expense form | The item's colour header, with the title typed in place. Amount first, then Paid by and Date as rows with a sheet. Split between says how much is assigned; everyone is a row with their share at the end, typed there for custom amounts: tap to leave someone out. An automatic share is its amount greyed in an empty field; typing fixes it, and the undo icon inside a fixed one makes it automatic again |
| Settings | A screen like the account: Edit name (a sheet) and Invite people (a sheet) for an owner or admin, then the members with their roles, then Leave or Delete space after a dialog, each group as rows |
| Member | A screen with a colour header: their face, name and role, then what they have and did lately. For the owner a Role row opens a sheet: Member or Admin, and "Make owner" for an admin, after a dialog |
| Interview | One question per screen, and "Do it by hand instead" is always there |
| Review board | Under the space's name, each proposal as the row it will get in Tasks. Its check accepts it, a tap opens it in the item form to edit (Done) or remove, and Accept all, beside the count, accepts the rest. Continue opens a sheet that sums up what will be created; its Confirm saves it all in one go and opens the space (#76). Under the rows, Ask for a change takes the user's words, typed or dictated, and a tonal Change the plan; the rows it touched say NEW, CHANGED or REMOVED before their date, and a changed one waits to be accepted again (#88) |

## Confirming task details

Who, When, Reminder, Effort and checklist entry editing share one contract: Save is the final action at the bottom of the sheet, confirms its draft and closes after success. X, tapping outside and swiping down cancel the draft; Android system Back does the same on the main editor page. Reopening shows the last confirmed values. During a save the editor cannot be changed or dismissed, and a failure leaves its values available for retry.

Nested pickers stay inside their editor: header Back and Android system Back return one step without confirming the entire draft. Closing the sheet from a nested page cancels that editor. A task's Cost uses the expense form's Save and Back, with the same confirmation/cancellation boundary; choosing a payer, date or split mode is only a step inside its unconfirmed form. Explicit Remove/Delete and inline checklist Add remain distinct labelled actions.

In When, the duration label sits above its wheels, and the due-date/window choices wrap onto another row when needed. The time wheels also size to their translated unit labels. This keeps those labels readable on narrow screens with enlarged text.

On a new task, Save confirms a section into the form; Create saves the complete task. In a plan proposal, Done returns the edited proposal to the plan. On an existing task, Save confirms a repository write. See [state and ViewModels](../architecture/state-and-viewmodels.md#confirming-and-cancelling-task-details).

## Lists and chores

This is the part of the app that gets touched every day, so it is where the look is loudest. The rest of the app stays calm around it. Each choice comes from a tactic in the Expressive post.

| Tactic | What Orbit does |
|---|---|
| Hero moment | "Your turn" is the one card that breaks the pattern: inverse colour, a burst in the partner colour, big type and one big Done button in the vivid one. Once done it moves on to the next turn. The post asks for one or two of these in a product, so nothing else gets this treatment |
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
