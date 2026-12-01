# ADR 0019: A space has one currency; changing it preserves exact amounts

Status: Proposed (#111)

## Context

Previously every stored `Long` represented euro cents. ISO 4217 currencies have different minor units. Interpreting an unchanged integer using a different divisor would change its numeric value; rewriting the entire ledger would complicate offline writes and immutable history.

## Decision

The space stores one ISO currency code. Creation proposes the phone region's currency (EUR when unavailable); a manager can change it with an explicit Save. Old spaces without the field read as EUR.

Each expense and planned item cost optionally carries `amountDecimals`, defaulting to 2 for old documents. Its `split` remains the only source of monetary amounts. New money uses the selected currency's precision. Before displaying or calculating balances, shares are rescaled exactly in memory to the space currency's minor units. The integer arithmetic rejects loss of precision and overflow; percentages still use hundredths independently of monetary precision.

A currency change requires a connection and checks every stored share and planned cost against server data. If any needs rounding or exceeds the supported range, Save is refused with an explanation. The settings explain before saving that this changes no exchange value and rounds nothing. Only `spaces.currency` is written; ledger entries, costs and history are not rewritten. For example, 10.50 EUR can become 10.50 USD, while 10.50 cannot become an integer JPY amount. Checking only totals or balances would incorrectly accept fractional individual shares whose sum is integral.

The bundled catalog comes from SIX ISO 4217 List One, publication 2026-09-17. All codes with numeric minor-unit precision are included (165; 0, 2, 3 or 4 decimals). Metals and special codes without numeric precision are excluded. Native formatters receive exact decimal numbers, never floating point. Currency names fall back to their code if the OS database is older than the bundled catalog.

## Alternatives considered

- Always two decimals: cannot express the actual precision of every currency.
- Reinterpret stored integers: silently changes amounts when the divisor changes.
- Round or rewrite historical shares: changes debts and adds a financial migration outside #111.
- Exchange rates, foreign-currency expenses and assistant conversion: separate future work.

## Consequences

Native formatters, entry validation and allocation use the currency's minor unit. The UI keeps the existing theme and components. Writes queued before a change must not introduce a higher precision than the new currency allows; security rules refuse them. Unchanged legacy costs remain editable through unrelated item fields, and completing a cost writes a new expense normalized to the current currency's precision. Existing clients that always show EUR cannot correctly display another currency; shared-space testing requires updated clients.

The representability check is an application check, like split arithmetic (ADR 0003). It is not a server transaction over the entire ledger: concurrent managers and older clients remain a compatibility limit. The rules validate codes, roles and precision metadata. They cannot iterate every existing expense when a currency changes. A failed or incompatible monetary read must use the existing error/retry path, never round or silently omit money.
