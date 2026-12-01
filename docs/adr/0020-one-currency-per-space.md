# ADR 0020: A space has one currency, and changing it converts nothing

- Status: Proposed
- Date: 2026-12-01
- Issue: #111

## Context

Every amount was in euro cents. A space needs its own currency (ISO 4217), set at creation and changeable in the settings, without exchange rates. Amounts are `Long`s in a minor unit, and currencies differ in how many decimals that unit has: EUR 2, JPY 0, KWD 3. Changing EUR to JPY without converting leaves 1050 stored: either it reads as ¥1050 (the value changed a hundredfold) or every amount carries its own scale and the change fails when a share does not fit.

## Decision

**A space stores one `currency` code, and every amount in it is in that currency's minor unit. The settings only change it to a currency with the same decimals, so the stored numbers keep their meaning and nothing is rewritten.**

- A new space takes the currency of the phone's region, or any the user picks: it has no amounts yet. A space without the field counts in euros.
- The decimals come from one table in the app (`currencyDecimals`, `domain/model/Currency.kt`), not from the platform: Android and iOS take them from CLDR, which differs from ISO 4217 for some currencies (IQD) and can change with an OS update, and a stored amount must mean the same on every phone, forever. The rules hold the same table and refuse a change that alters the decimals.
- The platform does the rest: the symbol and its side, separators and the currency's name in the phone's language.

## Alternatives considered

- **A scale on every amount (`amountDecimals`), with a check of the whole ledger before a change.** Allows any change, but every read rescales, the check needs the server and still races concurrent writes, and an open form has to notice that its unit changed. Most of the code of the feature, for a change few spaces make.
- **Any currency while the space has no amounts.** Needs the same server check of the ledger, for a short window after creation, which the creation picker already covers.

## Consequences

A space in euros can move to dollars or pounds, not yen. A group that picked the wrong decimals starts a new space. No migration: existing spaces read as euros, and their amounts are already euro cents.
