# ADR 0024: Receipt lines are read on the phone

- Status: Proposed
- Date: 2026-12-09
- Issue: #98

## Context

A new expense can start from a photo of its receipt (#78): text is recognised on the phone, and `findReceiptTotal` and `findReceiptMerchant` read the total and the merchant. #98 asked for more: the receipt's lines, to check the total and, later, to split by them (#99). It first proposed that the assistant server turn the recognised text into lines, with the quota and the kill switch that every assistant call has ([ADR 0007](0007-assistant-on-our-own-server.md)).

The recogniser returns text blocks, and on a receipt a column of names and a column of prices come back as separate blocks, so reading the text alone loses which price belongs to which name. Each recognised line does carry its bounding box and the angle it runs at. ML Kit has no receipt mode to configure: its only option is the script.

## Decision

Read the lines on the phone, from the geometry, with rules. The recogniser returns each line with its box and angle. `readReceipt` (`domain/usecase/ReadReceipt.kt`, pure Kotlin) rebuilds the printed rows from the boxes, turned back by the lines' median angle so a tilted photo keeps its rows, then finds the merchant, the total (the largest row with a total word, never a subtotal, change or paid row) and the items above the total (a row ending in an amount, minus sums, tax and payments). A leading count or "x2" is the quantity, a weighed row takes its name from the row above, and a discount is a line below zero, so the lines can add up to the total.

The form shows the lines in an "On the receipt" group. The user taps one to edit or remove it, and "Add a line" adds a missing one. A line the rules got wrong is fixed by hand, and a difference between the lines and the amount is not hidden: a "To check" row shows it. The lines are never saved; they check the total, and splitting By line (#99) turns them into each person's exact share. Lines can be typed by hand with no scan too.

The image never leaves the phone, and no assistant call is made.

## Alternatives considered

- **The assistant server turns the text into lines on every scan.** It may read odd layouts better, but it costs a call of the user's quota for each receipt, needs a connection and sends what the user bought to a server. A scan would stop working when the quota is spent or the assistant is switched off.
- **The rules first, the server as a fallback.** Two paths to test and explain, a quota spent on the receipts the rules find hardest, and a receipt that works offline one day and not the next. A line to edit by hand is a simpler answer to the same failure.

## Consequences

- Scanning works offline, keeps the receipt private, costs no quota and answers at once.
- An unusual layout (columns far apart, a crumpled or rotated photo) can give wrong or missing lines. The user fixes them in the sheet; the "To check" row says something is off.
- A tilt is undone from the lines' angle, but a curled or folded receipt bends its rows and can still split a name from its price.
- ML Kit's Document Scanner, which crops a page before it is read, was left out: it adds a Play services screen and a download. Worth a look if capture quality turns out to be the problem.
- iOS uses Vision, which also gives each line's box and corners; they are turned into the same pixels, y down, and clockwise angle as ML Kit's (#334).
- Domain tests cover the rules from boxes, so a layout that fails becomes a test.
