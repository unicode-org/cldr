# Feature-Based Decimal Test Data (`common/testData/decimal/features`)

Test data for number formatting ([UTS #35 Part 3: Numbers](../../../../docs/ldml/tr35-numbers.md)), organized by feature. A feature is one behavior that the spec requires. The files have the same layout as the [feature-based currency test data](../../currency/features/README.md), which describes their columns.

## Files

- `features.tsv`: one row per feature, with the core set that exercises it.
- [coverage.tsv](coverage.tsv): one row per spec clause and feature. A `clause` is an ID from the decimal TR35 coverage doc (CLDR-19466). The snippets were checked against [CLDR 50 (UTS #35, draft revision 80)](https://github.com/unicode-org/cldr/blob/f1c65e7a6904a06a75490f98aa7e6da1dbd97a50/docs/ldml/tr35-numbers.md).
- `core_<feature_id>.tsv`: one test case per combination of the feature's core set. The generator rejects combinations that don't exercise the feature. Fix the core set in `features.tsv`, not the generated file.

## Core TSV Columns

Find columns by their header name: a new dimension adds a column before `expected`.

| Column | Meaning |
|---|---|
| `locale` | CLDR locale ID |
| `numbering_system` | The value of the `-u-nu-` locale keyword: `latn`, `native`, `traditio` or `finance`. `ar_EG` with `latn` is the locale `ar-EG-u-nu-latn`. Empty means a locale without the keyword |
| `input` | The number to format |
| `expected` | The expected result, from ICU4J |
| `main_feature` | The feature the row was made for, as in the file name |
| `other_features` | Other features the row exercises, comma-separated |

## Regenerating and Testing

From the root of the repository:

```sh
mvn compile exec:java -pl tools/cldr-code -DCLDR_DIR=$(pwd) -Dexec.mainClass=org.unicode.cldr.tool.GenerateDecimalFeatureTestData
mvn test -pl tools/cldr-code -Dtest=TestDecimalFeatureData,TestDecimalFeatureFormat
```
