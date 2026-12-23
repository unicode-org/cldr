package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.util.ULocale;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.unicode.cldr.tool.FeatureRegistry.Feature;

/**
 * Checks that each core TSV file of the feature-based decimal test data matches the output of
 * {@link GenerateDecimalFeatureTestData}. If it fails after a generator or ICU4J change, regenerate
 * the files.
 */
public class TestDecimalFeatureFormat {

    private static final String INPUT = "; input=1234567890.0";

    @Test
    public void testLatnDefaultInsteadOfAnotherSystem() {
        assertRejected("decimal_numbering_system_default_other", "locale=en" + INPUT);
    }

    @Test
    public void testAnotherDefaultInsteadOfLatn() {
        assertRejected("decimal_numbering_system_default_latn", "locale=bn" + INPUT);
    }

    @Test
    public void testValueWithoutDigits() {
        assertRejected("decimal_numbering_system_default_latn", "locale=en; input=NaN");
    }

    @Test
    public void testDigitsOfAnotherNumberingSystem() {
        assertWrongDigits(
                "decimal_numbering_system_default_other",
                "locale=ar_EG" + INPUT,
                "ar_EG@numbers=latn",
                "arab");
        // The digits of hanidec, such as 〇, are not decimal numbers (Nd) in Unicode.
        assertWrongDigits(
                "decimal_numbering_system_default_latn",
                "locale=zh" + INPUT,
                "zh@numbers=hanidec",
                "latn");
    }

    @Test
    public void testNativeThatIsTheDefault() {
        String id = "decimal_numbering_system_native";
        assertRejected(id, "locale=en; numbering_system=native" + INPUT);
        assertRejected(id, "locale=ar_EG; numbering_system=native" + INPUT);
    }

    @Test
    public void testNativeThatIsNotTheDefault() {
        assertRejected(
                "decimal_numbering_system_native_is_default",
                "locale=ar; numbering_system=native" + INPUT);
    }

    @Test
    public void testLatnWithoutNativeDefault() {
        String id = "decimal_numbering_system_latn";
        // The default numbering system of en and ar is latn. The one of bho is deva, and its
        // native one is latn.
        assertRejected(id, "locale=en; numbering_system=latn" + INPUT);
        assertRejected(id, "locale=ar; numbering_system=latn" + INPUT);
        assertRejected(id, "locale=bho; numbering_system=latn" + INPUT);
    }

    @Test
    public void testFallbackThatDoesNotShow() {
        // The native numbering system of en (latn) and ar_EG (arab) is their default, so both
        // fallbacks give the same digits as no keyword.
        for (String locale : List.of("en", "ar_EG")) {
            assertRejected(
                    "decimal_numbering_system_traditional_fallback",
                    "locale=" + locale + "; numbering_system=traditio" + INPUT);
            assertRejected(
                    "decimal_numbering_system_finance_fallback",
                    "locale=" + locale + "; numbering_system=finance" + INPUT);
        }
    }

    @Test
    public void testWrongFallback() {
        // The value of a formatter that falls back to the default numbering system of ar (latn)
        // for traditional, and one that falls back to the native one (arab) for finance.
        assertWrongDigits(
                "decimal_numbering_system_traditional_fallback",
                "locale=ar; numbering_system=traditio" + INPUT,
                "ar",
                "arab");
        assertWrongDigits(
                "decimal_numbering_system_finance_fallback",
                "locale=ar; numbering_system=finance" + INPUT,
                "ar@numbers=arab",
                "latn");
    }

    @Test
    public void testCategoryThatTheLocaleHas() {
        // ta has the traditional numbering system taml, and zh the finance one hansfin, so they
        // have no fallback. Both are algorithmic: CLDR has no digits for them, and ICU4J formats
        // with latn digits.
        assertNull(GenerateDecimalFeatureTestData.numberingSystemFeature("ta", "traditio"));
        assertNull(GenerateDecimalFeatureTestData.numberingSystemFeature("zh", "finance"));
        String traditional =
                error(
                        "decimal_numbering_system_traditional_fallback",
                        "locale=ta; numbering_system=traditio" + INPUT);
        assertTrue(
                traditional.endsWith("has digits, but the numbering system taml is algorithmic"),
                traditional);
        String finance =
                error(
                        "decimal_numbering_system_finance_fallback",
                        "locale=zh; numbering_system=finance" + INPUT);
        assertTrue(
                finance.endsWith("has digits, but the numbering system hansfin is algorithmic"),
                finance);
    }

    @Test
    public void testKeywordOfAnotherFeature() {
        assertRejected(
                "decimal_numbering_system_default_latn",
                "locale=en; numbering_system=native" + INPUT);
        assertRejected("decimal_numbering_system_native", "locale=ar" + INPUT);
        assertRejected(
                "decimal_numbering_system_native", "locale=ar; numbering_system=traditio" + INPUT);
        assertRejected(
                "decimal_numbering_system_traditional_fallback",
                "locale=ar; numbering_system=finance" + INPUT);
        assertRejected(
                "decimal_numbering_system_finance_fallback",
                "locale=ar; numbering_system=traditio" + INPUT);
    }

    @Test
    public void testUnknownKeyword() {
        assertEquals(
                "Unknown NumberingSystemKeyword: arab",
                error(
                        "decimal_numbering_system_native",
                        "locale=ar; numbering_system=arab" + INPUT));
    }

    @Test
    public void testValueWithoutDecimalSeparator() {
        assertRejected("decimal_decimal_separator", "locale=en" + INPUT);
    }

    @Test
    public void testDecimalSeparatorOfAnotherLocale() {
        String id = "decimal_decimal_separator";
        var testCase =
                GenerateDecimalFeatureTestData.testCases(feature(id, "locale=de; input=1.2"))
                        .get(0);
        FormattedNumber value = NumberFormatter.withLocale(ULocale.ENGLISH).format(1.2);
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateDecimalFeatureTestData.otherFeatures(testCase, value, id));
        assertTrue(
                error.getMessage().endsWith("expected decimal separator ',', got '.'"),
                error.getMessage());
    }

    @Test
    public void testDecimalSeparatorWithoutNumberingSystemFeature() {
        // en with -u-nu-latn is not a case of a numbering system feature.
        Feature feature =
                feature("decimal_decimal_separator", "locale=en; numbering_system=latn; input=1.2");
        assertEquals(
                "en\tlatn\t1.2\t1.2\tdecimal_decimal_separator\t",
                GenerateDecimalFeatureTestData.coreFileLines(feature).get(1));
    }

    /** The core set is valid, but its formatted value doesn't exercise the feature. */
    private static void assertRejected(String id, String coreSet) {
        String message = error(id, coreSet);
        assertTrue(
                message.startsWith(id) && message.endsWith("does not exercise the main feature"),
                message);
    }

    /** Returns the message of the error that the generator has for the core set. */
    private static String error(String id, String coreSet) {
        Feature feature = feature(id, coreSet);
        return assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateDecimalFeatureTestData.coreFileLines(feature))
                .getMessage();
    }

    /**
     * A value that another locale formats has digits that aren't the ones of the numbering system
     * that the core set selects.
     */
    private static void assertWrongDigits(
            String id, String coreSet, String otherLocale, String system) {
        var testCase = GenerateDecimalFeatureTestData.testCases(feature(id, coreSet)).get(0);
        FormattedNumber value =
                NumberFormatter.withLocale(new ULocale(otherLocale)).format(1234567890);
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateDecimalFeatureTestData.otherFeatures(testCase, value, id));
        assertTrue(
                error.getMessage().endsWith("isn't one of the numbering system " + system),
                error.getMessage());
    }

    private static Feature feature(String id, String coreSet) {
        return new Feature(id, FeatureRegistry.parseCoreSet(coreSet, id), "");
    }

    @Test
    public void testCoreFilesMatchGenerator() throws IOException {
        String category = GenerateDecimalFeatureTestData.CATEGORY;
        for (Feature feature : FeatureRegistry.read(category)) {
            String name = FeatureRegistry.coreFileName(feature.id());
            Path file = FeatureRegistry.directory(category).resolve(name);
            assertTrue(
                    Files.exists(file), name + " is missing: run GenerateDecimalFeatureTestData");
            List<String> actual = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> expected = GenerateDecimalFeatureTestData.coreFileLines(feature);
            String hint = ": run GenerateDecimalFeatureTestData";
            assertEquals(expected.size(), actual.size(), name + ": line count" + hint);
            for (int i = 0; i < expected.size(); i++) {
                assertEquals(expected.get(i), actual.get(i), name + ":" + (i + 1) + hint);
            }
        }
    }
}
