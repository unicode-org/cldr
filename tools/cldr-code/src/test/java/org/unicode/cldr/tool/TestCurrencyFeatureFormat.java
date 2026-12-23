package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.Notation;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.number.NumberFormatter.SignDisplay;
import com.ibm.icu.number.NumberFormatter.UnitWidth;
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
 * Checks {@link GenerateCurrencyFeatureTestData}: that it rejects core sets and values that don't
 * exercise a feature, and that each core TSV file of the feature-based currency test data matches
 * its output. If the last check fails after a generator or ICU4J change, regenerate the files.
 */
public class TestCurrencyFeatureFormat {

    @Test
    public void testCompactAmountWithoutDecimalSeparator() {
        assertRejected(
                "currency_decimal_separator_locale_compact",
                "locale=fr_CH; currency=EUR; currency_format_length=short; input=1230,1000");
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
                "locale=de; currency=EUR; currency_format_length=short; input=1200.0",
                "does not follow minimumGroupingDigits");
    }

    @Test
    public void testZeroPatternWithThreeSignificantDigits() {
        // 12000 with two significant digits, 12300 with three.
        assertRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=12300.0",
                "significant digits");
    }

    @Test
    public void testZeroPatternWithoutShortFormat() {
        // JPY has no fraction digits, so only the short format is missing.
        assertRejected("currency_compact_zero_pattern", "locale=de; currency=JPY; input=12000.0");
    }

    @Test
    public void testZeroPatternWithFractionDigits() {
        // The non-compact format keeps the fraction digits that a compact pattern of 0 drops.
        assertValueRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=12000.0",
                NumberFormatter.withLocale(new ULocale("de"))
                        .unit(Currency.getInstance("EUR"))
                        .format(12000),
                "with fraction digits");
    }

    @Test
    public void testZeroPatternWithAnotherAmount() {
        assertValueRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=12000.0",
                NumberFormatter.withLocale(new ULocale("de"))
                        .unit(Currency.getInstance("EUR"))
                        .notation(Notation.compactShort())
                        .format(13000),
                "expected the amount 12000");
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
                        .format(12000),
                "the compact pattern is");
    }

    @Test
    public void testNoAbbreviationWhereCldrHasNoCompactPatterns() {
        // ar_EG has no compact currency patterns in its numbering system. Only an amount below
        // 1000 counts as a default pattern of 0.
        assertValueRejected(
                "currency_compact_zero_pattern_default",
                "locale=ar_EG; currency=USD; currency_format_length=short; input=12000.0",
                NumberFormatter.withLocale(new ULocale("ar_EG"))
                        .unit(Currency.getInstance("USD"))
                        .precision(Precision.integer())
                        .format(12000),
                "the compact pattern is null");
    }

    @Test
    public void testDefaultPatternWithDigitsOfAnotherNumberingSystem() {
        assertValues(
                "currency_compact_zero_pattern_default",
                "locale=ar_EG; currency=USD; currency_format_length=short; input=12.01",
                "\u200F١٢ US$");
    }

    @Test
    public void testDefaultPatternWithFractionDigits() {
        // ICU4J keeps a fraction digit below 10.
        assertRejected(
                "currency_compact_zero_pattern_default",
                "locale=en; currency=USD; currency_format_length=short; input=1.2",
                "with fraction digits");
    }

    @Test
    public void testDefaultPatternWithThreeSignificantDigits() {
        // 130 with two significant digits, 126 with three.
        assertRejected(
                "currency_compact_zero_pattern_default",
                "locale=en; currency=USD; currency_format_length=short; input=125.5",
                "significant digits");
    }

    @Test
    public void testDefaultPatternDropsFractionDigits() {
        // 12.5 rounds to the even 12.
        assertValues(
                "currency_compact_zero_pattern_default",
                "locale=en; currency=USD; currency_format_length=short; input=12.34,-12.6,12.5",
                "$12",
                "-$13",
                "$12");
    }

    @Test
    public void testDefaultPatternInsteadOfZeroPattern() {
        assertRejected(
                "currency_compact_zero_pattern",
                "locale=de; currency=EUR; currency_format_length=short; input=990.0");
    }

    @Test
    public void testZeroPatternInsteadOfDefaultPattern() {
        assertRejected(
                "currency_compact_zero_pattern_default",
                "locale=de; currency=EUR; currency_format_length=short; input=12000.0");
    }

    @Test
    public void testAbbreviationInsteadOfDefaultPattern() {
        assertRejected(
                "currency_compact_zero_pattern_default",
                "locale=en; currency=USD; currency_format_length=short; input=1200.0");
    }

    /**
     * The generator rejects a value that ICU4J would not give for the core set, with a message that
     * has the fragment.
     */
    private static void assertValueRejected(
            String id, String coreSet, FormattedNumber value, String fragment) {
        Feature feature = new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
        var input = GenerateCurrencyFeatureTestData.testCases(feature).get(0);
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                GenerateCurrencyFeatureTestData.otherFeatures(
                                        input, value, id, Set.of(id)));
        assertTrue(error.getMessage().contains(fragment), error.getMessage());
    }

    /** The generator accepts the core set and gives the expected values, in row order. */
    private static void assertValues(String id, String coreSet, String... expected) {
        Feature feature = new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
        List<String> lines = GenerateCurrencyFeatureTestData.coreFileLines(feature, Set.of(id));
        int column = GenerateCurrencyFeatureTestData.COLUMNS.indexOf("expected");
        List<String> values =
                lines.stream().skip(1).map(line -> line.split("\t", -1)[column]).toList();
        assertEquals(List.of(expected), values, coreSet);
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

    @Test
    public void testNegativeSubpatternInsteadOfMinusSign() {
        assertRejected(
                "currency_format_standard_negative", "locale=de_CH; currency=EUR; input=-3.27");
    }

    @Test
    public void testMinusSignInsteadOfNegativeSubpattern() {
        assertRejected(
                "currency_format_standard_negative_subpattern",
                "locale=en; currency=USD; input=-3.27");
    }

    @Test
    public void testStandardFormatOfPositiveAmount() {
        assertRejected("currency_format_standard_negative", "locale=en; currency=USD; input=3.27");
    }

    @Test
    public void testStandardFormatOfNegativeAmountWithAbbreviation() {
        assertRejected(
                "currency_format_standard_negative",
                "locale=en; currency=USD; currency_format_length=short; input=-1230.05");
    }

    @Test
    public void testStandardFormatOfNegativeAmountWithZeroPattern() {
        // A compact pattern of 0 gives the standard pattern, here with its implicit minus sign.
        assertValues(
                "currency_format_standard_negative",
                "locale=de; currency=EUR; currency_format_length=short; input=-120000.0",
                "-120.000 €");
    }

    @Test
    public void testAccountingFormatWithZeroPattern() {
        // UTS #35 has the standard pattern for a compact pattern of 0, and no accounting one.
        assertRejected(
                "currency_format_accounting_without_pattern",
                "locale=de; currency=EUR; currency_format_length=short; currency_format_type=accounting; input=-120000.0");
    }

    @Test
    public void testCurrencyWithItsOwnPattern() {
        // en_150 has the pattern ¤#,##0.00 for EUR itself, and #,##0.00 ¤ for other currencies.
        assertRejected(
                "currency_format_standard_negative",
                "locale=en_150; currency=EUR; input=-3.27",
                "has a pattern for EUR itself");
    }

    @Test
    public void testCurrencyWithItsOwnPatternInAnotherFeature() {
        // The pattern doesn't matter for a non-negative amount in the standard format.
        assertValues(
                "currency_decimal_separator_regular",
                "locale=en_150; currency=EUR; input=1.2",
                "€1.20");
    }

    @Test
    public void testAltPatternOfAParentLocale() {
        // tyv has a standard pattern and no alt pattern. CLDR returns the alt pattern of root.
        assertRejected(
                "currency_format_standard_negative",
                "locale=tyv; currency=USD; currency_display=code; input=-3.27",
                "its alt pattern from root");
    }

    @Test
    public void testAltPatternForCodeBeforeNumber() {
        // USD ends with a letter next to the number, so the alt pattern adds a no-break space.
        assertValues(
                "currency_format_standard_negative",
                "locale=en; currency=USD; currency_display=code; input=-3.27",
                "-USD 3.27");
    }

    @Test
    public void testRegularPatternForSymbolThatStartsWithLetter() {
        // CA$ has a currency sign next to the number, so the letters at its start don't count.
        assertValues(
                "currency_format_standard_negative",
                "locale=en; currency=CAD; input=-3.27",
                "-CA$3.27");
    }

    @Test
    public void testCurrencyWithoutFractionDigits() {
        assertValues(
                "currency_format_standard_negative",
                "locale=en; currency=JPY; input=-1230.0",
                "-¥1,230");
    }

    @Test
    public void testAltPatternOfTheLocaleItself() {
        // en_ZA has its own alt pattern, without a space, and takes the pattern from en. That is
        // no case for testAltPatternOfAParentLocale. ICU4J adds a space, which the pattern rules
        // out.
        assertRejected(
                "currency_format_standard_negative",
                "locale=en_ZA; currency=USD; currency_display=code; input=-3.27",
                "from the pattern ¤#,##0.00");
    }

    @Test
    public void testStandardFormatWhereAccountingAltIsFromAParent() {
        // mg has its own accounting pattern and takes the alt pattern for it from root. That
        // doesn't matter for the standard format.
        assertValues(
                "currency_format_standard_negative",
                "locale=mg; currency=USD; currency_display=code; input=-3.27",
                "-USD 3.27");
    }

    @Test
    public void testNegativeZero() {
        assertValues(
                "currency_format_standard_negative",
                "locale=en; currency=USD; input=-0.0",
                "-$0.00");
    }

    @Test
    public void testValueWithoutCurrency() {
        assertValueRejected(
                "currency_format_standard_negative",
                "locale=en; currency=USD; input=-3.27",
                NumberFormatter.withLocale(new ULocale("en"))
                        .unit(Currency.getInstance("USD"))
                        .unitWidth(UnitWidth.HIDDEN)
                        .format(-3.27),
                "without a currency");
    }

    @Test
    public void testStandardFormatInsteadOfAccounting() {
        assertRejected(
                "currency_format_accounting_negative", "locale=en; currency=USD; input=-3.27");
    }

    @Test
    public void testAccountingFormatWithoutAccountingPattern() {
        assertRejected(
                "currency_format_accounting_negative",
                "locale=de; currency=EUR; currency_format_type=accounting; input=-3.27");
    }

    @Test
    public void testAccountingPatternsThatDoNotShowForNegativeAmounts() {
        // No negative subpattern: the minus sign goes before the accounting pattern.
        assertEquals(
                List.of(),
                GenerateCurrencyFeatureTestData.formatTypeFeatures(
                        "accounting", "", true, "¤ #,##0.00", "¤#,##0.00"));
        // The negative subpattern of the standard pattern.
        assertEquals(
                List.of(),
                GenerateCurrencyFeatureTestData.formatTypeFeatures(
                        "accounting", "", true, "¤#,##0.00;(¤#,##0.00)", "¤ #,##0.00;(¤#,##0.00)"));
    }

    @Test
    public void testFeaturesOfSelectedFormat() {
        String standard = "¤#,##0.00";
        String accounting = "¤#,##0.00;(¤#,##0.00)";
        // A cf keyword is one feature, and what the format that it selects shows is another.
        assertEquals(
                List.of("currency_format_cf_account", "currency_format_accounting_negative"),
                GenerateCurrencyFeatureTestData.formatTypeFeatures(
                        "", "account", true, standard, accounting));
        assertEquals(
                List.of("currency_format_cf_standard", "currency_format_standard_negative"),
                GenerateCurrencyFeatureTestData.formatTypeFeatures(
                        "", "standard", true, standard, accounting));
        // Without a distinct accounting pattern, cf=account doesn't show, and the accounting
        // format shows the standard pattern.
        List<String> withoutPattern =
                List.of(
                        "currency_format_accounting_without_pattern",
                        "currency_format_standard_negative");
        assertEquals(
                withoutPattern,
                GenerateCurrencyFeatureTestData.formatTypeFeatures(
                        "", "account", true, standard, standard));
        assertEquals(
                withoutPattern,
                GenerateCurrencyFeatureTestData.formatTypeFeatures(
                        "accounting", "", true, standard, standard));
    }

    @Test
    public void testAccountingFormatInShortFormat() {
        assertRejected(
                "currency_format_accounting_negative",
                "locale=en; currency=USD; currency_format_length=short; currency_format_type=accounting; input=-1230.05");
    }

    @Test
    public void testAccountingFormatWithDisplayName() {
        assertRejected(
                "currency_format_accounting_negative",
                "locale=en; currency=USD; currency_format_type=accounting; currency_display=name; input=-3.27");
    }

    @Test
    public void testAccountingFormatOfPositiveAmountAsInStandardFormat() {
        // The accounting and standard patterns of en have the same positive subpattern.
        assertRejected(
                "currency_format_accounting_non_negative",
                "locale=en; currency=USD; currency_format_type=accounting; input=3.27");
    }

    @Test
    public void testAccountingFormatOfNegativeAmountInsteadOfPositive() {
        assertRejected(
                "currency_format_accounting_non_negative",
                "locale=ar; currency=EUR; currency_format_type=accounting; input=-3.27");
    }

    @Test
    public void testAccountingPatternInsteadOfNone() {
        assertRejected(
                "currency_format_accounting_without_pattern",
                "locale=en; currency=USD; currency_format_type=accounting; input=-3.27");
    }

    @Test
    public void testCfAccountWithoutAccountingPattern() {
        assertRejected(
                "currency_format_cf_account", "locale=de; currency=EUR; cf=account; input=-3.27");
    }

    @Test
    public void testCfAccountOfPositiveAmountAsInStandardFormat() {
        assertRejected(
                "currency_format_cf_account", "locale=en; currency=USD; cf=account; input=3.27");
    }

    @Test
    public void testCfStandardWithoutAccountingPattern() {
        assertRejected(
                "currency_format_cf_standard", "locale=de; currency=EUR; cf=standard; input=-3.27");
    }

    @Test
    public void testCfKeywordWithFormatType() {
        // UTS #35 doesn't say which of the two applies.
        String id = "currency_format_cf_account";
        String coreSet =
                "locale=en; currency=USD; currency_format_type=accounting; cf=account; input=-3.27";
        Feature feature = new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
        assertThrows(
                IllegalArgumentException.class,
                () -> GenerateCurrencyFeatureTestData.coreFileLines(feature, Set.of(id)));
    }

    @Test
    public void testParenthesesInsteadOfMinusSign() {
        assertValueRejected(
                "currency_format_standard_negative",
                "locale=en; currency=USD; input=-3.27",
                formatted("en", "USD", true, -3.27),
                "from the pattern");
    }

    @Test
    public void testAsciiMinusInsteadOfMinusSignSymbol() {
        // The minus sign of ar_EG starts with U+061C ARABIC LETTER MARK.
        ULocale locale = new ULocale("ar_EG");
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(locale);
        symbols.setMinusSignString("-");
        assertValueRejected(
                "currency_format_standard_negative",
                "locale=ar_EG; currency=EUR; input=-3.27",
                NumberFormatter.withLocale(locale)
                        .unit(Currency.getInstance("EUR"))
                        .symbols(symbols)
                        .format(-3.27),
                "from the pattern");
    }

    @Test
    public void testAffixesOfAnotherNegativeSubpattern() {
        assertValueRejected(
                "currency_format_standard_negative_subpattern",
                "locale=de_CH; currency=EUR; input=-3.27",
                formatted("de", "EUR", false, -3.27),
                "from the pattern");
    }

    @Test
    public void testMinusSignInsteadOfParentheses() {
        assertValueRejected(
                "currency_format_accounting_negative",
                "locale=en; currency=USD; currency_format_type=accounting; input=-3.27",
                formatted("en", "USD", false, -3.27),
                "from the pattern");
    }

    @Test
    public void testStandardPatternInsteadOfAccountingForPositiveAmount() {
        assertValueRejected(
                "currency_format_accounting_non_negative",
                "locale=nb; currency=EUR; currency_format_type=accounting; input=1.2",
                formatted("nb", "EUR", false, 1.2),
                "from the pattern");
    }

    @Test
    public void testAccountingPatternWhereTheLocaleHasNone() {
        assertValueRejected(
                "currency_format_accounting_without_pattern",
                "locale=de; currency=EUR; currency_format_type=accounting; input=-3.27",
                formatted("en", "EUR", true, -3.27),
                "from the pattern");
    }

    @Test
    public void testCfAccountIgnored() {
        assertValueRejected(
                "currency_format_cf_account",
                "locale=en; currency=USD; cf=account; input=-3.27",
                formatted("en", "USD", false, -3.27),
                "from the pattern");
    }

    @Test
    public void testCfStandardTakenForAccounting() {
        assertValueRejected(
                "currency_format_cf_standard",
                "locale=en; currency=USD; cf=standard; input=-3.27",
                formatted("en", "USD", true, -3.27),
                "from the pattern");
    }

    /** Formats with ICU4J in the standard or the accounting format of a locale. */
    private static FormattedNumber formatted(
            String locale, String currency, boolean accounting, double amount) {
        return NumberFormatter.withLocale(new ULocale(locale))
                .unit(Currency.getInstance(currency))
                .sign(accounting ? SignDisplay.ACCOUNTING : SignDisplay.AUTO)
                .format(amount);
    }

    /** The generator formats the core set, but the value doesn't exercise the feature. */
    private static void assertRejected(String id, String coreSet) {
        assertRejected(id, coreSet, id + ": ");
        assertRejected(id, coreSet, "does not exercise the main feature");
    }

    /** The generator rejects the core set, with a message that has the fragment. */
    private static void assertRejected(String id, String coreSet, String fragment) {
        Feature feature = new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateCurrencyFeatureTestData.coreFileLines(feature, Set.of(id)));
        assertTrue(error.getMessage().contains(fragment), error.getMessage());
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
