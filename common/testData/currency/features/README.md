# Feature-Based Currency Test Data (`common/testData/currency/features`)

Test data for currency formatting ([UTS #35 Part 3: Numbers](../../../../docs/ldml/tr35-numbers.md)), organized by feature. A feature is one behavior that the spec requires.

## Files

- `features.tsv`: one row per feature. Its `core_set` has the `dimension=value` pairs that exercise the feature, separated by `; `, with `,` between the values of one dimension.
- [coverage.tsv](coverage.tsv): one row per spec clause and feature. The snippets were checked against [CLDR 50 (UTS #35, draft revision 80)](https://github.com/unicode-org/cldr/blob/f1c65e7a6904a06a75490f98aa7e6da1dbd97a50/docs/ldml/tr35-numbers.md).
    - `clause`: an ID from the TR35 coverage doc (CLDR-19466). S1.1a is section 1, sentence 1, case a.
    - `spec`: the UTS #35 link, relative to `docs/ldml`.
    - `snippet`: the UTS #35 text of the clause, with `<<` and `>>` in place of straight double quotes. `↑↑↑↑↑` means the same snippet as in the row above.
    - `summary`: what the clause requires, in our own words.
    - `feature_id`: empty if no feature tests the clause.
    - `status`: `covered`, `todo`, `waiting` (for a second source of expected values) or `out_of_scope`. `note` gives the ticket or the reason.
- `core_<feature_id>.tsv`: one test case per combination of the feature's core set. The generator rejects combinations that don't exercise the feature. Fix the core set in `features.tsv`, not the generated file.

All files are UTF-8 and tab-separated. Every line, including the `#` header, has the same number of tabs, and no cell contains `"`.

## Core TSV Columns

Find columns by their header name: a new dimension adds a column before `expected`.

| Column | Meaning |
|---|---|
| `locale` | CLDR locale ID |
| `currency` | ISO 4217 currency code |
| `currency_format_length` | `short` for the compact format; empty otherwise |
| `currency_format_type` | `accounting` for the accounting format. Empty means no format type: the standard format, unless `cf` selects another |
| `cf` | The value of the `-u-cf-` locale keyword, `account` or `standard`. `en` with `account` is the locale `en-u-cf-account`. Empty means a locale without the keyword |
| `currency_display` | `symbol`, `symbolNarrow`, `code` or `name`; empty means `symbol` |
| `input` | The amount to format |
| `expected` | The expected result, from ICU4J |
| `main_feature` | The feature the row was made for, as in the file name |
| `other_features` | Other features the row exercises, comma-separated |

## Regenerating and Testing

From the root of the repository:

```sh
mvn compile exec:java -pl tools/cldr-code -DCLDR_DIR=$(pwd) -Dexec.mainClass=org.unicode.cldr.tool.GenerateCurrencyFeatureTestData
mvn test -pl tools/cldr-code -Dtest=TestCurrencyFeatureData,TestCurrencyFeatureFormat
```

## When a Test Fails

The tests fail on purpose when the files no longer test what they say.

- `TestCurrencyFeatureData` fails when CLDR data changes so that a core set no longer exercises its feature, for example if `fr_CH` loses its `currencyDecimal`. The message names the feature and the locale. Put a core set that exercises the feature in `features.tsv` and regenerate. The feature ID stays the same.
- `TestCurrencyFeatureFormat` fails when a core file differs from what the generator writes, for example after an ICU4J update. Regenerate.
- `TestCurrencyFeatureFormat` also fails when CLDR data of a locale changes so that the generator rejects a core set, or accepts a case that a test expects it to reject. Use another locale in `features.tsv` or in the test.

`GenerateTestData` runs the generator. A core set that the generator rejects therefore also makes the CLDR Modify workflow (`.github/workflows/cldr-modify.yml`) fail, until `features.tsv` is fixed.
