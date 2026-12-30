---
spec_block: currencydecimal
spec: docs/ldml/tr35-numbers.md#currencydecimal
invariants:
  locale_override: {kind: instructional}
  default: {kind: instructional}
  parsing: {kind: instructional}
features:
  locale_override:
    invariants: [locale_override]
    status: covered
  compact:
    invariants: [locale_override]
    inputs: {currency_format_length: short}
    status: covered
  display_name:
    invariants: [locale_override]
    inputs: {currency_display: name}
    status: covered
  no_currency:
    invariants: [locale_override]
    inputs: {currency_display: noCurrency}
    status: waiting
    ticket: CLDR-19825
  default:
    invariants: [default]
    status: covered
  parsing:
    invariants: [parsing]
    status: out_of_scope
    reason: The test data covers formatting only.
---

# [currencyDecimal](../../../../docs/ldml/tr35-numbers.md#currencydecimal)

> Optional. If specified, then for currency formatting/parsing this is used as the decimal separator instead of using the regular decimal separator; otherwise, the regular decimal separator is used.

## locale_override

Currency formats use the locale's `currencyDecimal` as the decimal separator.

## default

Without `currencyDecimal`, currency formats use the regular decimal separator.

## parsing

`currencyDecimal` also applies to currency parsing.
