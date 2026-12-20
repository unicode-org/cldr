package org.unicode.cldr.tool;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.text.ConstrainedFieldPosition;
import com.ibm.icu.text.NumberFormat;
import com.ibm.icu.util.ULocale;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.unicode.cldr.tool.FeatureRegistry.Feature;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.SupplementalDataInfo;

/**
 * Generates the feature-based decimal test data in {@code common/testData/decimal/features}: for
 * each feature in {@code features.tsv}, the file {@code core_<feature_id>.tsv} with every
 * combination of the feature's core set and the value that ICU4J formats for it.
 *
 * <p>The generator only has the dimensions and values that some feature needs. Comments name the
 * features and clauses (such as S1.3a) that need them.
 */
public class GenerateDecimalFeatureTestData {
    /** The test data category, which is also the name of its directory. */
    public static final String CATEGORY = "decimal";

    /** A dimension or dimension value, with its label in the TSV files. */
    interface Labeled {
        String label();
    }

    /** The dimensions, in column order. An empty cell means the default value of the dimension. */
    public enum Dimension implements Labeled {
        /** CLDR locale ID. Required. */
        LOCALE("locale"),
        /** A {@link NumberingSystemKeyword}. The default is a locale without the keyword. */
        NUMBERING_SYSTEM("numbering_system"),
        /** The number to format. Required. */
        INPUT("input");

        private final String label;

        Dimension(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /**
     * A value of the {@code -u-nu-} locale keyword. The default is a locale without the keyword.
     */
    public enum NumberingSystemKeyword implements Labeled {
        // decimal_numbering_system_latn (S1.5)
        LATN("latn"),
        // decimal_numbering_system_native (S1.3a, S1.8)
        // decimal_numbering_system_native_is_default (S1.3b)
        NATIVE("native"),
        // decimal_numbering_system_traditional_fallback (S1.6b)
        TRADITIO("traditio"),
        // decimal_numbering_system_finance_fallback (S1.7b)
        FINANCE("finance");

        private final String label;

        NumberingSystemKeyword(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** The columns of every core TSV file: the dimensions, then the expected value and features. */
    public static final List<String> COLUMNS =
            ImmutableList.<String>builder()
                    .addAll(Arrays.stream(Dimension.values()).map(Dimension::label).iterator())
                    .add("expected", "main_feature", "other_features")
                    .build();

    private static final List<Dimension> REQUIRED =
            ImmutableList.of(Dimension.LOCALE, Dimension.INPUT);

    /** One test case: the value of each dimension, in column order, or "" for the default. */
    record TestCase(List<String> values) {
        String get(Dimension dimension) {
            return values.get(dimension.ordinal());
        }
    }

    public static void main(String[] args) throws IOException {
        List<Feature> features = FeatureRegistry.read(CATEGORY);
        Path directory = FeatureRegistry.directory(CATEGORY);
        for (Feature feature : features) {
            Files.write(
                    directory.resolve(FeatureRegistry.coreFileName(feature.id())),
                    coreFileLines(feature));
        }
        System.out.println("Wrote " + features.size() + " core files to " + directory);
    }

    /**
     * Returns the lines of the core TSV file of a feature, starting with the header.
     *
     * @throws IllegalArgumentException if a combination doesn't exercise the feature
     */
    public static List<String> coreFileLines(Feature feature) {
        List<String> lines = new ArrayList<>();
        lines.add("# " + String.join("\t", COLUMNS));
        for (TestCase testCase : testCases(feature)) {
            FormattedNumber value = format(testCase);
            List<String> cells = new ArrayList<>(testCase.values());
            cells.add(value.toString());
            cells.add(feature.id());
            cells.add(String.join(",", otherFeatures(testCase, value, feature.id())));
            lines.add(String.join("\t", cells));
        }
        return lines;
    }

    /** Returns every combination of the values in the feature's core set. */
    static List<TestCase> testCases(Feature feature) {
        Map<Dimension, List<String>> values = new EnumMap<>(Dimension.class);
        for (Dimension dimension : Dimension.values()) {
            values.put(dimension, List.of(""));
        }
        feature.coreSet()
                .forEach((label, list) -> values.put(fromLabel(Dimension.class, label), list));
        for (Dimension dimension : REQUIRED) {
            if (values.get(dimension).equals(List.of(""))) {
                throw new IllegalArgumentException(
                        feature.id() + ": the core set has no " + dimension.label());
            }
        }
        for (String locale : values.get(Dimension.LOCALE)) {
            if (!CLDRConfig.getInstance().getCldrFactory().getAvailable().contains(locale)) {
                throw new IllegalArgumentException(feature.id() + ": unknown locale " + locale);
            }
        }
        List<TestCase> testCases = new ArrayList<>();
        for (List<String> combination : Lists.cartesianProduct(List.copyOf(values.values()))) {
            testCases.add(new TestCase(combination));
        }
        return testCases;
    }

    /** Formats a test case with ICU4J, which provides the expected values for now. */
    static FormattedNumber format(TestCase testCase) {
        ULocale locale = new ULocale(testCase.get(Dimension.LOCALE));
        String keyword = testCase.get(Dimension.NUMBERING_SYSTEM);
        if (!keyword.isEmpty()) {
            locale =
                    new ULocale.Builder()
                            .setLocale(locale)
                            .setUnicodeLocaleKeyword(
                                    "nu", fromLabel(NumberingSystemKeyword.class, keyword).label())
                            .build();
        }
        return NumberFormatter.withLocale(locale)
                .format(Double.parseDouble(testCase.get(Dimension.INPUT)));
    }

    /**
     * Checks the value against the CLDR data of the locale, and returns the features that it
     * exercises other than the main feature.
     *
     * @throws IllegalArgumentException if the value disagrees with the CLDR data or doesn't
     *     exercise the main feature
     */
    static List<String> otherFeatures(
            TestCase testCase, FormattedNumber value, String mainFeature) {
        String locale = testCase.get(Dimension.LOCALE);
        String keyword = testCase.get(Dimension.NUMBERING_SYSTEM);
        String system = numberingSystem(locale, keyword);
        Set<String> features = new LinkedHashSet<>();
        if (showsDigits(testCase, value, system)) {
            String feature = numberingSystemFeature(locale, keyword);
            if (feature != null) {
                features.add(feature);
            }
        }
        if (showsDecimalSeparator(testCase, value, system)) {
            features.add("decimal_decimal_separator"); // S2.2
        }
        if (!features.remove(mainFeature)) {
            throw new IllegalArgumentException(
                    mainFeature
                            + ": "
                            + testCase.values()
                            + " formats as "
                            + value
                            + " and does not exercise the main feature");
        }
        return ImmutableList.copyOf(features);
    }

    /**
     * Returns whether the value shows digits, after checking them against the numbering system.
     *
     * @throws IllegalArgumentException if the numbering system is algorithmic, which has no digits
     *     in CLDR, or if a digit of the value isn't one that CLDR has for the numbering system
     */
    private static boolean showsDigits(TestCase testCase, FormattedNumber value, String system) {
        int[] shown =
                value.toString()
                        .codePoints()
                        .filter(GenerateDecimalFeatureTestData::isDigit)
                        .toArray();
        if (shown.length == 0) {
            return false;
        }
        String digits = SupplementalDataInfo.getInstance().getDigits(system);
        if (digits == null) {
            throw new IllegalArgumentException(
                    testCase.values()
                            + ": "
                            + value
                            + " has digits, but the numbering system "
                            + system
                            + " is algorithmic");
        }
        for (int digit : shown) {
            if (digits.indexOf(digit) < 0) {
                throw new IllegalArgumentException(
                        testCase.values()
                                + ": "
                                + value
                                + " has a digit that isn't one of the numbering system "
                                + system);
            }
        }
        return true;
    }

    /**
     * Returns whether the code point is a digit of a numeric numbering system in CLDR. Not all of
     * them are decimal numbers (Nd) in Unicode: hanidec has 〇.
     */
    private static boolean isDigit(int codePoint) {
        SupplementalDataInfo data = SupplementalDataInfo.getInstance();
        return data.getNumericNumberingSystems().stream()
                .anyMatch(system -> data.getDigits(system).indexOf(codePoint) >= 0);
    }

    /**
     * Returns whether the value shows a decimal separator, after checking it against the decimal
     * symbol that CLDR has for the locale and the numbering system.
     *
     * @throws IllegalArgumentException if the separator isn't that symbol
     */
    private static boolean showsDecimalSeparator(
            TestCase testCase, FormattedNumber value, String system) {
        ConstrainedFieldPosition separator = field(value, NumberFormat.Field.DECIMAL_SEPARATOR);
        if (separator == null) {
            return false;
        }
        String actual = value.subSequence(separator.getStart(), separator.getLimit()).toString();
        String expected = symbol(testCase.get(Dimension.LOCALE), system, "decimal");
        if (!actual.equals(expected)) {
            throw new IllegalArgumentException(
                    testCase.values()
                            + ": expected decimal separator '"
                            + expected
                            + "', got '"
                            + actual
                            + "'");
        }
        return true;
    }

    /** Returns the first position of the field in the value, or null if the value has none. */
    private static ConstrainedFieldPosition field(FormattedNumber value, NumberFormat.Field field) {
        ConstrainedFieldPosition position = new ConstrainedFieldPosition();
        position.constrainField(field);
        return value.nextPosition(position) ? position : null;
    }

    /**
     * Returns the numbering system that the locale and a value of the {@code -u-nu-} keyword select
     * in CLDR, such as {@code arab}. A locale without a traditional numbering system uses its
     * native one, and a locale without a finance numbering system uses its default one.
     *
     * @param keyword the label of a {@link NumberingSystemKeyword}, or "" for no keyword
     */
    public static String numberingSystem(String locale, String keyword) {
        if (keyword.isEmpty()) {
            return defaultNumberingSystem(locale);
        }
        switch (fromLabel(NumberingSystemKeyword.class, keyword)) {
            case LATN:
                return "latn";
            case NATIVE:
                return otherNumberingSystem(locale, "native");
            case TRADITIO:
                return Objects.requireNonNullElseGet(
                        otherNumberingSystem(locale, "traditional"),
                        () -> otherNumberingSystem(locale, "native"));
            case FINANCE:
                return Objects.requireNonNullElseGet(
                        otherNumberingSystem(locale, "finance"),
                        () -> defaultNumberingSystem(locale));
            default:
                throw new AssertionError(keyword);
        }
    }

    /**
     * Returns the numbering system feature that the locale and the keyword exercise in CLDR, or
     * null if they exercise none. The comment of each keyword says when its feature counts.
     *
     * @param keyword the label of a {@link NumberingSystemKeyword}, or "" for no keyword
     */
    static String numberingSystemFeature(String locale, String keyword) {
        String defaultSystem = defaultNumberingSystem(locale);
        if (keyword.isEmpty()) {
            return defaultSystem.equals("latn")
                    ? "decimal_numbering_system_default_latn" // S1.1a
                    : "decimal_numbering_system_default_other"; // S1.1b
        }
        boolean nativeIsDefault = defaultSystem.equals(otherNumberingSystem(locale, "native"));
        switch (fromLabel(NumberingSystemKeyword.class, keyword)) {
            case NATIVE:
                return nativeIsDefault
                        ? "decimal_numbering_system_native_is_default" // S1.3b
                        : "decimal_numbering_system_native"; // S1.3a, S1.8
            case LATN:
                // S1.5 is about a locale whose native numbering system is the default. The keyword
                // only shows if that isn't latn.
                return nativeIsDefault && !defaultSystem.equals("latn")
                        ? "decimal_numbering_system_latn"
                        : null;
            case TRADITIO:
                // S1.6b. The fallback to the native numbering system only shows if the default
                // is another one. A locale that has a traditional numbering system doesn't get
                // here with a value that shows digits: CLDR only has algorithmic ones.
                return otherNumberingSystem(locale, "traditional") == null && !nativeIsDefault
                        ? "decimal_numbering_system_traditional_fallback"
                        : null;
            case FINANCE:
                // S1.7b. The fallback to the default numbering system only shows if the native
                // one is another one. As for traditional, CLDR only has algorithmic finance
                // numbering systems.
                return otherNumberingSystem(locale, "finance") == null && !nativeIsDefault
                        ? "decimal_numbering_system_finance_fallback"
                        : null;
            default:
                throw new AssertionError(keyword);
        }
    }

    /** Returns the default numbering system of the locale in CLDR, such as {@code arab}. */
    public static String defaultNumberingSystem(String locale) {
        return CLDRConfig.getInstance()
                .getCLDRFile(locale, true)
                .getStringValue("//ldml/numbers/defaultNumberingSystem");
    }

    /**
     * Returns the numbering system that the locale has in CLDR for a category of
     * otherNumberingSystems, or null if it has none.
     *
     * @param category {@code native}, {@code traditional} or {@code finance}
     */
    public static String otherNumberingSystem(String locale, String category) {
        return CLDRConfig.getInstance()
                .getCLDRFile(locale, true)
                .getStringValue("//ldml/numbers/otherNumberingSystems/" + category);
    }

    /**
     * Returns a number symbol that the locale has in CLDR for a numbering system, such as {@code
     * decimal} for {@code arab}, or null if it has none.
     */
    public static String symbol(String locale, String numberingSystem, String symbol) {
        return CLDRConfig.getInstance()
                .getCLDRFile(locale, true)
                .getStringValue(
                        "//ldml/numbers/symbols[@numberSystem=\""
                                + numberingSystem
                                + "\"]/"
                                + symbol);
    }

    static <E extends Enum<E> & Labeled> E fromLabel(Class<E> type, String label) {
        for (E value : type.getEnumConstants()) {
            if (value.label().equals(label)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + label);
    }
}
