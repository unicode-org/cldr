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

## When a Test Fails

The tests fail on purpose when the files no longer test what they say.

- `TestDecimalFeatureData` fails when CLDR data changes so that a core set no longer exercises its feature, for example if the default numbering system of `ar_EG` becomes `latn`. The message names the feature and the locale. Put a core set that exercises the feature in `features.tsv` and regenerate. The feature ID stays the same.
- `TestDecimalFeatureFormat` fails when a core file differs from what the generator writes, for example after an ICU4J update. Regenerate.
- `TestDecimalFeatureFormat` also fails when CLDR data of a locale changes so that the generator rejects a core set, or accepts a case that a test expects it to reject. Use another locale in `features.tsv` or in the test.

`GenerateTestData` runs the generator. A core set that the generator rejects therefore also makes the CLDR Modify workflow (`.github/workflows/cldr-modify.yml`) fail, until `features.tsv` is fixed.
