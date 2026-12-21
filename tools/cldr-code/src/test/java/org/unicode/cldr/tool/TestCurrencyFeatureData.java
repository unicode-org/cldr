package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.unicode.cldr.tool.FeatureRegistry.CoverageRow;
import org.unicode.cldr.tool.FeatureRegistry.Feature;
import org.unicode.cldr.tool.FeatureRegistry.Status;
import org.unicode.cldr.util.CLDRConfig;

/**
 * Checks the CLDR data that the feature-based currency test data relies on (the data guards), and
 * that every clause and feature has what it needs (the coverage check).
 *
 * <p>A data guard fails when CLDR data changes so that a feature's core set no longer exercises the
 * feature. To fix it, put a new core set in {@code features.tsv} and run {@link
 * GenerateCurrencyFeatureTestData}; the feature ID stays the same.
 */
public class TestCurrencyFeatureData {

    private static final String CATEGORY = GenerateCurrencyFeatureTestData.CATEGORY;
    private static final Splitter TAB = Splitter.on('\t');
    private static final Splitter COMMA = Splitter.on(',').omitEmptyStrings();

    /** The data guard of each feature: the CLDR facts that make its core set exercise it. */
    private final Map<String, Consumer<Feature>> guards =
            ImmutableMap.<String, Consumer<Feature>>builder()
                    .put(
                            "currency_decimal_separator_locale",
                            f -> assertOwnSymbol(f, "currencyDecimal", "decimal"))
                    .put(
                            "currency_decimal_separator_locale_compact",
                            f -> {
                                assertOwnSymbol(f, "currencyDecimal", "decimal");
                                assertCompactPatterns(f);
                            })
                    .put(
                            "currency_decimal_separator_locale_name",
                            f -> assertOwnSymbol(f, "currencyDecimal", "decimal"))
                    .put(
                            "currency_decimal_separator_regular",
                            f -> assertNoSymbol(f, "currencyDecimal"))
                    .put(
                            "currency_group_separator_locale",
                            f -> assertOwnSymbol(f, "currencyGroup", "group"))
                    .put(
                            "currency_group_separator_locale_compact",
                            f -> {
                                assertOwnSymbol(f, "currencyGroup", "group");
                                assertZeroPatterns(f);
                            })
                    .put(
                            "currency_group_separator_regular",
                            f -> assertNoSymbol(f, "currencyGroup"))
                    .put("currency_alpha_next_to_number_compact", this::assertCurrencyNextToZero)
                    .put(
                            "currency_alpha_next_to_number_compact_currency_sign",
                            f -> {
                                assertCurrencyNextToZero(f);
                                assertSymbolsEndWithCurrencySign(f);
                            })
                    .put(
                            "currency_alpha_next_to_number_compact_combining_mark",
                            f -> {
                                assertCurrencyNextToZero(f);
                                assertNarrowSymbolsEndWithCombiningMark(f);
                            })
                    .put(
                            "currency_alpha_next_to_number_compact_abbreviation",
                            this::assertCurrencyNextToAbbreviation)
                    .put("currency_compact_zero_pattern", this::assertZeroPatterns)
                    .put("currency_compact_zero_pattern_default", this::assertNoCompactPatterns)
                    .put(
                            "currency_format_standard_negative",
                            f -> assertNegativeSubpattern(f, "standard", false))
                    .put(
                            "currency_format_standard_negative_subpattern",
                            f -> assertNegativeSubpattern(f, "standard", true))
                    .put(
                            "currency_format_accounting_negative",
                            f -> {
                                assertAccountingDiffers(f);
                                assertNegativeSubpattern(f, "accounting", true);
                            })
                    .put("currency_format_accounting_non_negative", this::assertAccountingDiffers)
                    .put(
                            "currency_format_accounting_without_pattern",
                            this::assertNoAccountingPattern)
                    .put("currency_format_cf_account", this::assertAccountingDiffers)
                    .put("currency_format_cf_standard", this::assertAccountingDiffers)
                    .build();

    @Test
    public void testDataGuards() throws IOException {
        for (Feature feature : FeatureRegistry.read(CATEGORY)) {
            Consumer<Feature> guard = guards.get(feature.id());
            if (guard != null) { // A missing guard is reported by testCoverage.
                guard.accept(feature);
            }
        }
    }

    /**
     * The coverage check: a row of {@code coverage.tsv} names a feature in the registry only if it
     * is {@code covered}, and every feature is in a {@code covered} row, has a data guard, and has
     * a core TSV file with at least one row. The core TSV files only name features in the registry
     * and have no {@code "}.
     */
    @Test
    public void testCoverage() throws IOException {
        Path directory = FeatureRegistry.directory(CATEGORY);
        Set<String> ids =
                FeatureRegistry.read(CATEGORY).stream()
                        .map(Feature::id)
                        .collect(Collectors.toSet());
        Set<String> covered = new HashSet<>();
        for (CoverageRow row : FeatureRegistry.readCoverage(CATEGORY)) {
            if (row.status() == Status.COVERED) {
                String where = row.clause() + ": the covered feature " + row.featureId();
                assertTrue(ids.contains(row.featureId()), where + " is in features.tsv");
                covered.add(row.featureId());
            } else {
                String where = row.clause() + ": a " + row.status().label() + " row";
                assertFalse(
                        ids.contains(row.featureId()), where + " names no feature in features.tsv");
            }
        }
        for (String id : ids) {
            assertTrue(covered.contains(id), id + " is in a covered row of coverage.tsv");
            assertTrue(guards.containsKey(id), id + " has a data guard");
            Path file = directory.resolve(FeatureRegistry.coreFileName(id));
            assertTrue(
                    Files.exists(file) && Files.readAllLines(file).size() > 1,
                    id + " has a core TSV file with at least one row");
        }
        for (String id : guards.keySet()) {
            assertTrue(ids.contains(id), "The data guard " + id + " has a feature in features.tsv");
        }

        String header = "# " + String.join("\t", GenerateCurrencyFeatureTestData.COLUMNS);
        int columns = GenerateCurrencyFeatureTestData.COLUMNS.size();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "core_*.tsv")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                String id = name.substring("core_".length(), name.length() - ".tsv".length());
                assertTrue(ids.contains(id), name + " belongs to a feature in features.tsv");
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                assertEquals(header, lines.isEmpty() ? "" : lines.get(0), name + ": header");
                for (int i = 1; i < lines.size(); i++) {
                    String where = name + ":" + (i + 1);
                    // GitHub's table view reads " as a quote and shows an error instead.
                    assertFalse(lines.get(i).contains("\""), where + ": no cell contains \"");
                    List<String> cells = TAB.splitToList(lines.get(i));
                    assertEquals(columns, cells.size(), where + ": number of columns");
                    assertEquals(id, cells.get(columns - 2), where + ": main_feature");
                    for (String other : COMMA.split(cells.get(columns - 1))) {
                        assertTrue(
                                ids.contains(other), where + ": " + other + " is in features.tsv");
                    }
                }
            }
        }
    }

    /** Each locale of the core set has its own monetary symbol, different from the general one. */
    private void assertOwnSymbol(Feature feature, String monetary, String general) {
        for (String locale : feature.coreSet().get("locale")) {
            String own = GenerateCurrencyFeatureTestData.localeSymbol(locale, monetary);
            String regular = GenerateCurrencyFeatureTestData.localeSymbol(locale, general);
            String prefix = feature.id() + ": " + locale + " ";
            assertNotNull(own, prefix + "has " + monetary);
            assertNotEquals(regular, own, prefix + monetary + " differs from " + general);
        }
    }

    /** No locale of the core set has the monetary symbol. */
    private void assertNoSymbol(Feature feature, String monetary) {
        for (String locale : feature.coreSet().get("locale")) {
            assertNull(
                    GenerateCurrencyFeatureTestData.localeSymbol(locale, monetary),
                    feature.id() + ": " + locale + " has no " + monetary);
        }
    }

    /** Each locale of the core set has a compact currency pattern, not "0", for each input. */
    private void assertCompactPatterns(Feature feature) {
        for (CompactPattern compact : compactPatterns(feature)) {
            assertNotNull(compact.pattern(), compact.where());
            assertNotEquals("0", compact.pattern(), compact.where());
        }
    }

    /** Each locale of the core set has the compact currency pattern 0 for each input. */
    private void assertZeroPatterns(Feature feature) {
        for (CompactPattern compact : compactPatterns(feature)) {
            assertEquals("0", compact.pattern(), compact.where());
        }
    }

    /**
     * No locale of the core set has a compact currency pattern for an input, so that the default
     * pattern 0 applies.
     */
    private void assertNoCompactPatterns(Feature feature) {
        for (CompactPattern compact : compactPatterns(feature)) {
            assertNull(compact.pattern(), compact.where());
        }
    }

    /**
     * For each input, the compact pattern of each locale of the core set has ¤ right before a 0,
     * and the locale has a different alt="alphaNextToNumber" pattern.
     */
    private void assertCurrencyNextToZero(Feature feature) {
        for (CompactPattern compact : compactPatterns(feature)) {
            assertNotNull(compact.pattern(), compact.where());
            assertTrue(compact.pattern().contains("¤0"), compact.where() + " has ¤ before a 0");
            assertEquals(compact.pattern().replace("¤0", "¤ 0"), compact.alt(), compact.where());
        }
    }

    /**
     * For each input, the compact pattern of each locale of the core set has ¤ next to an
     * abbreviation rather than a 0, and the locale has a different alt="alphaNextToNumber" pattern.
     */
    private void assertCurrencyNextToAbbreviation(Feature feature) {
        for (CompactPattern compact : compactPatterns(feature)) {
            String pattern = compact.pattern();
            assertNotNull(pattern, compact.where());
            assertTrue(
                    pattern.matches(".*(¤\\p{L}|[\\p{L}\\p{M}]¤).*"),
                    compact.where() + " has ¤ next to an abbreviation");
            assertTrue(compact.hasAlt(), compact.where() + " has a distinct alt pattern");
        }
    }

    /** In each locale of the core set, each currency's symbol ends with a currency sign, like $. */
    private void assertSymbolsEndWithCurrencySign(Feature feature) {
        for (String locale : feature.coreSet().get("locale")) {
            for (String currency : feature.coreSet().get("currency")) {
                String symbol = currencySymbol(locale, currency, false);
                String where = feature.id() + ": " + locale + " " + currency + " symbol " + symbol;
                assertNotNull(symbol, where);
                assertTrue(symbol.matches(".*\\p{Sc}"), where + " ends with a currency sign");
            }
        }
    }

    /**
     * In each locale of the core set, each currency's narrow symbol ends with a letter and a
     * combining mark, like ಲೀ.
     */
    private void assertNarrowSymbolsEndWithCombiningMark(Feature feature) {
        for (String locale : feature.coreSet().get("locale")) {
            for (String currency : feature.coreSet().get("currency")) {
                String symbol = currencySymbol(locale, currency, true);
                String where = feature.id() + ": " + locale + " " + currency + " narrow " + symbol;
                assertNotNull(symbol, where);
                assertTrue(
                        symbol.matches(".*\\p{L}\\p{M}+"),
                        where + " ends with a letter and combining marks");
            }
        }
    }

    /**
     * The standard or accounting pattern of each locale of the core set has a negative subpattern,
     * or has none.
     */
    private void assertNegativeSubpattern(Feature feature, String type, boolean expected) {
        for (String locale : feature.coreSet().get("locale")) {
            String pattern = pattern(locale, type);
            String where = feature.id() + ": the " + type + " pattern of " + locale + ", ";
            assertEquals(
                    expected,
                    pattern.contains(";"),
                    where + pattern + ", has a negative subpattern");
        }
    }

    /**
     * For each locale and input of the core set, the accounting pattern gives another subpattern
     * than the standard pattern, so that the choice between the two formats shows.
     */
    private void assertAccountingDiffers(Feature feature) {
        for (String locale : feature.coreSet().get("locale")) {
            String standard = pattern(locale, "standard");
            String accounting = pattern(locale, "accounting");
            for (String input : feature.coreSet().get("input")) {
                boolean negative = Double.parseDouble(input) < 0;
                assertNotEquals(
                        GenerateCurrencyFeatureTestData.subpattern(standard, negative),
                        GenerateCurrencyFeatureTestData.subpattern(accounting, negative),
                        feature.id() + ": the accounting format of " + locale + " for " + input);
            }
        }
    }

    /**
     * No locale of the core set has a distinct accounting pattern: CLDR returns the standard
     * pattern for it.
     */
    private void assertNoAccountingPattern(Feature feature) {
        for (String locale : feature.coreSet().get("locale")) {
            assertEquals(
                    pattern(locale, "standard"),
                    pattern(locale, "accounting"),
                    feature.id() + ": the accounting pattern of " + locale);
        }
    }

    /**
     * A short currency pattern (count "other") of a core set locale, for the compact type of a core
     * set input, with its alt="alphaNextToNumber" variant.
     */
    private record CompactPattern(String where, String pattern, String alt) {
        /**
         * CLDR returns the pattern itself for the alt when neither the locale nor a parent has an
         * alt pattern.
         */
        boolean hasAlt() {
            return alt != null && !alt.equals(pattern);
        }
    }

    private static List<CompactPattern> compactPatterns(Feature feature) {
        List<CompactPattern> result = new ArrayList<>();
        for (String locale : feature.coreSet().get("locale")) {
            for (String type : compactTypes(feature)) {
                result.add(
                        new CompactPattern(
                                feature.id() + ": " + locale + " " + type,
                                GenerateCurrencyFeatureTestData.compactPattern(locale, type, false),
                                GenerateCurrencyFeatureTestData.compactPattern(
                                        locale, type, true)));
            }
        }
        return result;
    }

    /** Returns the compact types of the core set inputs, such as 1000 for -1230.05. */
    private static List<String> compactTypes(Feature feature) {
        return feature.coreSet().get("input").stream()
                .map(GenerateCurrencyFeatureTestData::compactType)
                .distinct()
                .toList();
    }

    /** Returns the non-compact currency pattern of the locale, not its alt variant. */
    private static String pattern(String locale, String type) {
        return GenerateCurrencyFeatureTestData.currencyPattern(locale, type, false);
    }

    private static String currencySymbol(String locale, String currency, boolean narrow) {
        return CLDRConfig.getInstance()
                .getCLDRFile(locale, true)
                .getStringValue(
                        "//ldml/numbers/currencies/currency[@type=\""
                                + currency
                                + "\"]/symbol"
                                + (narrow ? "[@alt=\"narrow\"]" : ""));
    }
}
