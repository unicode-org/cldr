package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.number.Precision;
import com.ibm.icu.text.DecimalFormatSymbols;
import com.ibm.icu.util.Currency;
import com.ibm.icu.util.ULocale;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.unicode.cldr.tool.FeatureRegistry.Feature;

/**
 * Checks that each core TSV file of the feature-based currency test data matches the output of
 * {@link GenerateCurrencyFeatureTestData}. If it fails after a generator or ICU4J change,
 * regenerate the files.
 */
public class TestCurrencyFeatureFormat {

    @Test
    public void testCompactAmountWithoutDecimalSeparator() {
        assertRejected(
                "currency_decimal_separator_locale_compact",
                "locale=fr_CH; currency=EUR; currency_format_length=short; input=1230,1000");
    }

    @Test
    public void testShortFormatWithoutCompactSuffix() {
        assertRejected(
                "currency_decimal_separator_locale_compact",
                "locale=fr_CH; currency=EUR; currency_format_length=short; input=1.2");
    }

    @Test
    public void testSymbolInsteadOfDisplayName() {
        assertRejected(
                "currency_decimal_separator_locale_name",
                "locale=fr_CH; currency=EUR; currency_display=symbol; input=1.2");
    }

    @Test
    public void testAmountWithoutGrouping() {
        assertRejected(
                "currency_group_separator_regular", "locale=en; currency=USD; input=1234,12");
    }

    @Test
    public void testWrongMonetaryGroupingCharacter() {
        String id = "currency_group_separator_locale";
        Feature feature =
                new Feature(
                        id,
                        FeatureRegistry.parseCoreSet("locale=de_AT; currency=EUR; input=12345", id),
                        "");
        var input = GenerateCurrencyFeatureTestData.testCases(feature).get(0);
        ULocale locale = new ULocale("de_AT");
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(locale);
        symbols.setMonetaryGroupingSeparatorString(symbols.getGroupingSeparatorString());
        FormattedNumber wrong =
                NumberFormatter.withLocale(locale)
                        .unit(Currency.getInstance("EUR"))
                        .symbols(symbols)
                        .format(12345);
        assertThrows(
                IllegalArgumentException.class,
                () -> GenerateCurrencyFeatureTestData.otherFeatures(input, wrong, id, Set.of(id)));
    }

    @Test
    public void testRegularGroupingInsteadOfCurrencyGrouping() {
        assertRejected("currency_group_separator_locale", "locale=de; currency=EUR; input=12345");
    }

    @Test
    public void testShortFormatInsteadOfCurrencyGrouping() {
        assertRejected(
                "currency_group_separator_locale",
                "locale=de_AT; currency=EUR; currency_format_length=short; input=12000.0");
    }

    @Test
    public void testCurrencyGroupingWithoutShortFormat() {
        assertRejected(
                "currency_group_separator_locale_compact",
                "locale=de_AT; currency=EUR; input=12000.0");
    }

    @Test
    public void testRegularGroupingInsteadOfCompactCurrencyGrouping() {
        assertRejected(
                "currency_group_separator_locale_compact",
                "locale=de; currency=EUR; currency_format_length=short; input=12000.0");
    }

    @Test
    public void testAbbreviationInsteadOfZeroPattern() {
        assertRejected(
                "currency_compact_zero_pattern",
                "locale=en; currency=USD; currency_format_length=short; input=12000.0");
    }

    @Test
    public void testZeroPatternWithoutGrouping() {
        // ICU4J doesn't group a four-digit amount in a short format.
        assertRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=1200.0");
    }

    @Test
    public void testZeroPatternWithThreeSignificantDigits() {
        assertRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=12300.0");
    }

    @Test
    public void testZeroPatternWithoutShortFormat() {
        assertRejected("currency_compact_zero_pattern", "locale=de; currency=EUR; input=12000.0");
    }

    @Test
    public void testZeroPatternWithFractionDigits() {
        // The non-compact format keeps the fraction digits that a compact pattern of 0 drops.
        assertValueRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=12000.0",
                NumberFormatter.withLocale(new ULocale("de"))
                        .unit(Currency.getInstance("EUR"))
                        .format(12000));
    }

    @Test
    public void testNoAbbreviationWhereCldrHasOne() {
        // en has the compact pattern ¤00K for this amount, so $12,000 is not a pattern of 0.
        assertValueRejected(
                "currency_compact_zero_pattern",
                "locale=en; currency=USD; currency_format_length=short; input=12000.0",
                NumberFormatter.withLocale(new ULocale("en"))
                        .unit(Currency.getInstance("USD"))
                        .precision(Precision.integer())
                        .format(12000));
    }

    /** The generator rejects a value that ICU4J would not give for the core set. */
    private static void assertValueRejected(String id, String coreSet, FormattedNumber value) {
        Feature feature = new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
        var input = GenerateCurrencyFeatureTestData.testCases(feature).get(0);
        assertThrows(
                IllegalArgumentException.class,
                () -> GenerateCurrencyFeatureTestData.otherFeatures(input, value, id, Set.of(id)));
    }

    @Test
    public void testCurrencySignInsteadOfLetter() {
        assertRejected(
                "currency_alpha_next_to_number_compact",
                "locale=en; currency=USD; currency_format_length=short; currency_display=symbol; input=1230");
    }

    @Test
    public void testCodeInsteadOfCurrencySign() {
        assertRejected(
                "currency_alpha_next_to_number_compact_currency_sign",
                "locale=en; currency=USD; currency_format_length=short; currency_display=code; input=1230");
    }

    @Test
    public void testCodeInsteadOfCombiningMark() {
        assertRejected(
                "currency_alpha_next_to_number_compact_combining_mark",
                "locale=kn; currency=RON; currency_format_length=short; currency_display=code; input=1230");
    }

    @Test
    public void testCodeSeparatedFromAbbreviation() {
        assertRejected(
                "currency_alpha_next_to_number_compact_abbreviation",
                "locale=fr_CH; currency=USD; currency_format_length=short; currency_display=code; input=1230");
    }

    @Test
    public void testCodeNextToNumberInsteadOfAbbreviation() {
        assertRejected(
                "currency_alpha_next_to_number_compact_abbreviation",
                "locale=en; currency=USD; currency_format_length=short; currency_display=code; input=1230");
    }

    private static void assertRejected(String id, String coreSet) {
        Feature feature = new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateCurrencyFeatureTestData.coreFileLines(feature, Set.of(id)));
        assertTrue(error.getMessage().contains(id), error.getMessage());
    }

    @Test
    public void testCoreFilesMatchGenerator() throws IOException {
        String category = GenerateCurrencyFeatureTestData.CATEGORY;
        List<Feature> features = FeatureRegistry.read(category);
        Set<String> registered = features.stream().map(Feature::id).collect(Collectors.toSet());
        for (Feature feature : features) {
            String name = FeatureRegistry.coreFileName(feature.id());
            Path file = FeatureRegistry.directory(category).resolve(name);
            assertTrue(
                    Files.exists(file), name + " is missing: run GenerateCurrencyFeatureTestData");
            List<String> actual = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> expected =
                    GenerateCurrencyFeatureTestData.coreFileLines(feature, registered);
            String hint = ": run GenerateCurrencyFeatureTestData";
            assertEquals(expected.size(), actual.size(), name + ": line count" + hint);
            for (int i = 0; i < expected.size(); i++) {
                assertEquals(expected.get(i), actual.get(i), name + ":" + (i + 1) + hint);
            }
        }
    }
}
