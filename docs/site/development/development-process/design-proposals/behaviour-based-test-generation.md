---
title: Behaviour-Based Test Generation for CLDR Conformance Tests
---

# Behaviour-Based Test Generation for CLDR Conformance Tests

|   |   |
|---|---|
| Author | Younies Mahmoud |
| Date | 2026-12-30 |
| Ticket | [CLDR-19925](https://unicode-org.atlassian.net/browse/CLDR-19925) |

## Problem

We want conformance test data for UTS #35 (TR35) that does three things:

1. **Covers the spec.** We can list the parts of the spec that have no test data yet.
2. **Shows what tests what.** For each behaviour of the spec, we can point to the test cases that test it.
3. **Stays accurate.** The test cases of a behaviour still test it after the CLDR data changes.

This design covers the first two. The third is an open question.

## Definitions

- **Scope**: what one run of the prompt covers, such as currency, decimal or unit formatting. Each scope has its own folder, such as `common/testData/currency/`.
- **Behaviour**: one rule of the spec, in plain English. It is the smallest part of the spec that needs its own test.
- **Smallest Linkable Spec Piece**: the smallest section of TR35 with its own heading anchor. Its ID is the file and the anchor, such as [`tr35-numbers.md#currencydecimal`](https://github.com/unicode-org/cldr/blob/main/docs/ldml/tr35-numbers.md#currencydecimal).
- **Input Enum**: a set of input values that cannot be used together. For example, the unit width is `long`, `short` or `narrow`, never two at once.
- **Test Case**: one value from each Input Enum, with the expected value.
- **Core Test Cases**: a minimal set of test cases that tests the behaviour.

## How It Works

1. An engineer sets the source and the scope in [the prompt](#the-prompt).
2. An LLM reads the spec piece by piece, and writes one TOML file for each behaviour.
3. A tool adds the expected value of each test case. It uses ICU4J for now, and our own implementation later.
4. People review the files.

## The Files

| File in the folder of the scope | Content |
|---|---|
| `behaviours/<behaviour_id>.toml` | One behaviour with its test cases |
| `scope.toml` | The spec pieces that the LLM read, and the Input Enums |

For example, `common/testData/currency/behaviours/currencydecimal__locale_override.toml`:

```toml
id = "currencydecimal__locale_override"
spec = "tr35-numbers.md#currencydecimal"
description = "If the locale has currencyDecimal, currency formatting uses it as the decimal separator."
quote = "If specified, then for currency formatting/parsing this is used as the decimal separator instead of using the regular decimal separator"
status = "testable"
reason = "In fr_CH, currencyDecimal is '.' and the regular decimal separator is ','."

[[core_test_cases]]
currency_display = "symbol"
locale = "fr_CH"
currency = "CHF"
format_length = "standard"
number = "12.5"
expected = "12.50 CHF"

[[core_test_cases]]
currency_display = "name"
locale = "fr_CH"
currency = "CHF"
format_length = "standard"
number = "12.5"
expected = "12.50 francs suisses"
```

| Field | Meaning |
|---|---|
| `id` | The anchor of the spec piece, two underscores, and a short name |
| `spec` | The spec piece |
| `description` | The behaviour, in plain English |
| `quote` | The exact spec text that states the behaviour |
| `status` | `testable`, `untestable`, `todo` if its test cases come later, or `needs_review` if the spec text is unclear |
| `reason` | Why it has this status: for `testable`, the CLDR data that the test cases use; for `todo`, what is missing |
| `core_test_cases` | The test cases. Only a testable behaviour has them |

If ICU4J does not give the right value, the test case has no `expected`. It has an `expected_status` (`not_implemented`, `implementation_issue` or `spec_unclear`) and an `ai_comment` that says why.

## Open Questions

- **Stays accurate.** How do we know that a test case still tests its behaviour? The LLM could also write a CLDR unit test for each behaviour. For the example above, it checks that the two decimal separators of `fr_CH` still differ.
- **`quote`.** Do we keep it? A script can check it against the spec, but it needs an update when the spec text changes.
- **Shared rules.** Some rules, such as the plus sign, apply to both decimal and currency formatting. Does each scope test them?

## The Prompt

The engineer fills in the three lines in brackets. The LLM needs the spec and the CLDR data of the same commit.

```text
You are an expert internationalization engineer. Read the part of UTS #35 (TR35) that is in the scope below. Write the behaviours that we can test, with their test cases, as TOML files.

Source: [the TR35 file, or some of its sections, such as docs/ldml/tr35-numbers.md] in https://github.com/unicode-org/cldr
Scope: [the operation, such as formatting a currency amount, a decimal number or a unit]
Output folder: [the folder of the scope, such as common/testData/currency]

# Definitions

- Behaviour: one rule of the spec, in plain English. It is the smallest part of the spec that needs its own test.
- Smallest Linkable Spec Piece: the smallest section of TR35 with its own heading anchor. Its ID is the file and the anchor, such as tr35-numbers.md#currencydecimal.
- Input Enum: a set of input values that cannot be used together. One formatting call uses exactly one of them. For example, the unit width is long, short or narrow, never two at once. An Input Enum has one of two types:
  - limited: 10 values or fewer.
  - long: more than 10 values, or no end to them, such as locales, currencies or the input number.
- Test Case: one value from each Input Enum of the spec piece. A tool adds the expected value later.
- Core Test Cases: a minimal set of Test Cases that tests the Behaviour.

# Tasks

1. Read the source one Smallest Linkable Spec Piece at a time. For each piece in the scope, find all the Behaviours, and all the Input Enums that they depend on. An Input Enum can come from another section of the spec.
2. Give each Behaviour one status:
   - testable: at least one Test Case shows whether an implementation follows it.
   - untestable: no Test Case can show it. For example, the output never shows it, the rule is about another operation such as parsing, or no CLDR data uses it today.
   - todo: it is testable, but its Core Test Cases come later, because something that they need is missing now.
   - needs_review: you cannot decide, because the spec text is unclear or contradicts another piece.
3. For each testable Behaviour, choose the Core Test Cases from the Cartesian product of the Input Enums of its piece.
4. Write scope.toml, and one file for each Behaviour.

# Rules

- Use only the spec text and the CLDR data. Do not fill gaps with what ICU or another library does.
- Read the prose, lists, tables and DTD rules of each piece.
- Write one rule per Behaviour. "If X is specified, use X; otherwise use Y" is two Behaviours. If the spec is unclear only for some input values, write a separate needs_review Behaviour for them.
- Test Cases test a Behaviour if an implementation that breaks the rule gives a different output for at least one of them.
- A set of Test Cases is minimal if removing any of them leaves a case untested. Add a Test Case for each input value that uses another pattern or other data.
- Check the CLDR data before you pick a value such as a locale, and name that data in "reason". If you cannot open the data, the Behaviour is todo.
- Do not write expected values.
- If the output folder already has these files, keep the IDs that they use.

# Output

Write the files in the output folder, and no other text. If you cannot write files, return each file in its own code block, with its path on the line before it. Write every value as a TOML string in double quotes, also numbers, so that "1.50" keeps its last zero. The examples only show the form: real files can have more Input Enums and Test Cases.

## scope.toml

- "commit" is the CLDR commit that you read.
- "spec_pieces" has the ID of every piece in the scope, also a piece without Behaviours, so that we can see that you read it.
- An Input Enum ID is a short name from the words of the spec, in lower case with underscores.
- A limited Input Enum has all its "values". A long one has a "description" instead.
- If a call can leave an option out, its Input Enum has a value for that: the word of the spec, such as "standard", or "none".

Example:

source = "docs/ldml/tr35-numbers.md"
scope = "formatting a currency amount"
commit = "10396d06ba"
spec_pieces = [
  "tr35-numbers.md#currencydecimal",
]

[[input_enums]]
id = "currency_display"
type = "limited"
values = ["symbol", "symbolNarrow", "code", "name"]

[[input_enums]]
id = "locale"
type = "long"
description = "CLDR locales"

[[input_enums]]
id = "currency"
type = "long"
description = "ISO 4217 currency codes"

[[input_enums]]
id = "format_length"
type = "limited"
values = ["standard", "short"]

[[input_enums]]
id = "number"
type = "long"
description = "The amount to format"

## behaviours/<id>.toml

- "id" is the anchor of the piece, two underscores, and a short name of 1 to 3 words. It is also the file name.
- "spec" is the ID of the piece.
- "description" is the Behaviour, in plain English.
- "quote" is the exact spec text that states the Behaviour.
- "status" is "testable", "untestable", "todo" or "needs_review".
- "reason" says why the Behaviour has this status. For todo, it says what is missing.
- Each "core_test_cases" entry has one value for every Input Enum of the piece. Only a testable Behaviour has entries. A todo Behaviour gets them later.

Example of a testable Behaviour, behaviours/currencydecimal__locale_override.toml:

id = "currencydecimal__locale_override"
spec = "tr35-numbers.md#currencydecimal"
description = "If the locale has currencyDecimal, currency formatting uses it as the decimal separator."
quote = "If specified, then for currency formatting/parsing this is used as the decimal separator instead of using the regular decimal separator"
status = "testable"
reason = "In fr_CH, currencyDecimal is '.' and the regular decimal separator is ','."

[[core_test_cases]]
currency_display = "symbol"
locale = "fr_CH"
currency = "CHF"
format_length = "standard"
number = "12.5"

[[core_test_cases]]
currency_display = "symbol"
locale = "fr_CH"
currency = "CHF"
format_length = "short"
number = "1200000"

[[core_test_cases]]
currency_display = "name"
locale = "fr_CH"
currency = "CHF"
format_length = "standard"
number = "12.5"

Example of an untestable Behaviour, behaviours/currencydecimal__parsing.toml. A todo or needs_review Behaviour has the same fields:

id = "currencydecimal__parsing"
spec = "tr35-numbers.md#currencydecimal"
description = "If the locale has currencyDecimal, currency parsing uses it as the decimal separator."
quote = "for currency formatting/parsing this is used as the decimal separator"
status = "untestable"
reason = "This is about parsing. No Test Case of a formatting call can show it."
```
