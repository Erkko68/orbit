# ADR 0030: Free, Plus and Home differ only in the assistant and the ads, and monetisation waits in the backlog in a fixed order

- Status: Proposed
- Date: 2026-12-19
- Issue: #399

## Context

Sprint 0 (section 4) planned a freemium model: a Free plan with ads, Orbit Plus for one person and Orbit Home for a whole space, sold through the stores with RevenueCat. Its limits and prices were set when the assistant was going to be a paid cloud model, billed per token.

Three things have changed since:

- **The assistant runs on our own server** ([ADR 0007](0007-assistant-on-our-own-server.md)). A call costs no tokens. What it costs is the machine's time: one server answers one model call at a time, so the quota protects capacity, not a bill.
- **Receipts are read on the phone** ([ADR 0024](0024-receipt-lines-read-on-the-phone.md)). A scan asks no model, so it costs us nothing.
- **Templates (#105) and the personal space (#108) shipped to everyone.** Sprint 0 had templates in Plus.

Monetisation itself went to the backlog in Sprint 3 planning (#330, ROADMAP.md), and [ADR 0017](0017-monetisation-spike-revenuecat-and-admob.md) proposed simulated billing behind a domain interface. #117 to #122 still say "to be refined". This ADR is that refinement: what each plan includes, at what price, where ads may show, and the order to build it.

## Decision

**Everything that is not the assistant is free, for everyone, forever. The plans differ only in how much of the assistant one gets and whether ads show. Prices stay at Sprint 0's. #117 to #122 stay in the backlog, built in the order below.**

### The plans

| | Free | Orbit Plus | Orbit Home |
|---|---|---|---|
| Price (VAT included) | €0 | €2.99 a month or €23.99 a year | €4.99 a month or €39.99 a year |
| Who it covers | The user | The subscriber, in every space | Every member, inside one space (up to 8) |
| Tasks, calendar, expenses, balances, receipts, templates, history, undo | All | All | All |
| Assistant calls | 10 a day, 60 a month | 50 a day, 500 a month | 50 a day, 500 a month, for each member in that space |
| Weekly review (#97, once built) | No | Yes | Yes, in that space |
| Ads | Yes, by the rules below | None | None inside that space |
| Extra assistant calls | A rewarded video: +10 calls, at most 3 a day | — | — |
| Free trial | — | 7 days | 7 days |

- **Why nothing else is paid.** Lists, chores, bills and balances are what a household needs every day. Holding them back would make the free app worse than Splitwise or Sweepy at their own job, and they cost us only Firestore reads. The assistant is the one thing that uses our machine, so it is the one thing that scales with the plan.
- **Why the quota is in calls.** The server already counts calls (#67): an interview takes one per question plus one for the plan (up to 11), a quick add or a plan change one. 60 calls a month are about four set-ups and a dozen small changes, more than an ordinary household needs. Plus and Home keep today's server defaults (`ASSISTANT_DAILY_QUOTA` 50, `ASSISTANT_MONTHLY_QUOTA` 500), which are there only to stop abuse.
- **Why Home exists.** A household shares one bill, not one per person. One member pays and the whole space gets Plus inside it, which costs less than two Plus plans.
- **Why these prices.** They are Sprint 0's, and the market has only moved up since: Orbit Plus is still under every leader, and Home covers a whole space for the price of one person elsewhere.

| Product | Price | What it covers | Source |
|---|---|---|---|
| Todoist Pro | US$7 a month, US$60 a year (since 10 December 2025) | One person's tasks | [Todoist: Plans and pricing](https://todoist.com/premium), [pricing update](https://www.todoist.com/help/articles/todoist-pro-pricing-update-in-2025-bxBvHZuJZ) |
| Splitwise Pro | US$4.99 a month, US$39.99 a year (lower in some regions) | One person's shared expenses | [App Store listing](https://apps.apple.com/us/app/splitwise/id458023433), [Money Crashers review](https://www.moneycrashers.com/splitwise-review/) |
| Sweepy Premium | US$3.99 a month, US$19.99 a year; €2.99 and €17.99 in the EU | Shared chores for a household | [App Store listing](https://apps.apple.com/us/app/id1498897320), [Lithuanian App Store](https://apps.apple.com/lt/app/id1498897320?l=en-gb) |
| **Orbit** | €2.99 / €4.99 a month; €23.99 / €39.99 a year | Tasks, chores, expenses and the assistant | This ADR |

Prices consulted on 19 December 2026. Both stores keep 15% of a subscription for a small developer: Google Play for every subscription, Apple through its Small Business Program ([Google Play service fees](https://support.google.com/googleplay/android-developer/answer/112622), [RevenueCat on the Small Business Program](https://www.revenuecat.com/blog/engineering/small-business-program)).

### Ads

Ads pay for the free assistant, so they show only where they cannot get in the way of planning or paying.

- **Where.** An adaptive banner at the bottom of Tasks, above the navigation bar. At most one native card in the activity history, never at its top. An opt-in rewarded video, offered only when the assistant's quota is spent, next to the manual path.
- **Never.** In the assistant's chat or its plan, in the item or expense forms, on a confirmation, in settings, on signed-out screens, in a notification, or as an interstitial (full screen). Never in a space a Home subscriber covers, or for a Plus subscriber.
- **How often.** The banner refreshes no faster than every 60 seconds. At most 3 rewarded videos a day.
- **Test IDs only.** Every ad uses Google's public test app and ad unit IDs, as in the spike (ADR 0017), until the team decides to publish.

### Consent

No ad is requested before consent is settled.

- **EU and UK: Google's User Messaging Platform (UMP)**, which shows a consent form registered with the IAB Transparency and Consent Framework (TCF v2.2). Google requires a TCF-certified consent platform for personalised ads in the EEA and the UK, and UMP is one.
- **Refused or not answered:** limited (non-personalised) ads only, and the app works the same.
- **Changing one's mind:** when UMP says privacy options are required, the account settings get a "Privacy and ads" row that reopens the form.
- **iOS:** App Tracking Transparency is asked after UMP, and only if the user agreed to personalised ads there. Without it, ads are not personalised.
- Consent is a device setting handled by the SDK, not stored in Firestore.

### The order to build it

All of it stays in the backlog: Sprint 3 closes on 22 December, and the final sprint is the presentation. When it is built, it goes in this order, each step usable on its own:

| Order | Issue | What it does | Estimate |
|---|---|---|---|
| 1 | #117 Entitlements | The server keeps each user's plan, and each space's Home, beside the quota it already keeps. A simulated purchase flips it (ADR 0017). The app reads it through a `BillingRepository` in `domain/` | 6 h |
| 2 | #120 Plan quotas | The quota reads the caller's plan: the limits above, from the server's environment, as today's are. Not Remote Config: the server holds the quota and needs no Firebase SDK for it | 3 h |
| 3 | #119 Paywall | The plans side by side, reached from account settings and from a spent quota; a simulated purchase and a restore | 6 h |
| 4 | #121 Consent | UMP and, on iOS, App Tracking Transparency, before any ad; the "Privacy and ads" row | 5 h |
| 5 | #122 Test ads | The banner, the history card and the rewarded video, behind an `expect`/`actual` per platform, with test IDs | 6 h |
| 6 | #97 Weekly review | The Plus feature, once the plan can be checked | as estimated |
| Last | #118 RevenueCat | Only if the team goes to real stores: it replaces the simulated purchase without touching a screen | 8 h |

That is 34 h before #97, about Sprint 0's 26 h for monetisation (F16) plus the consent work it did not count.

## Alternatives considered

- **Sprint 0's limits as they were:** receipt scans and templates in the plans, quick adds and guides counted apart. Scans and templates now cost us nothing, and quick add, guides and plan changes are one assistant with one counter, so separate limits would only confuse.
- **Paid only, no Free plan.** Shared apps grow through invitations, and an invited member will not pay before seeing the space.
- **Ads only, no subscription.** Ads alone do not pay for the machine the assistant needs, and they would show to people who would rather pay.
- **Lower prices to match Sweepy's EU price.** Sweepy covers chores only; Orbit Plus at €2.99 is already the same monthly price.
- **Quotas from Firebase Remote Config, as Sprint 0 planned.** The server would need a Firebase service account to read it. Its environment already holds the limits and is changed with a redeploy.
- **Build it in Sprint 3.** Sprint 3 chose to finish and stabilise what users touch every day (ROADMAP.md). A paywall in a university project that cannot take payment shows less than a working assistant.

## Consequences

- #117, #119, #120, #121 and #122 get their "Done when" items from the tables above, and their estimates, and stay unmilestoned in the backlog. #120 is renamed: the per-plan limits come from the server's environment, not Remote Config.
- #132 (business model) takes the tiers and prices from here, and works out revenue against the server's cost instead of Sprint 0's per-token AI cost.
- The server becomes the one place that knows a user's plan, as it is already the one place that counts their calls. The app only reads it.
- Free users keep the whole app without the assistant, as AGENTS.md already requires ("every assistant flow also has a manual path"): a spent quota never blocks anything.
- If the team publishes, the starting list is ADR 0017's (store and AdMob accounts, RevenueCat keys) plus real ad unit IDs and a check of these prices against the stores' current tiers.
