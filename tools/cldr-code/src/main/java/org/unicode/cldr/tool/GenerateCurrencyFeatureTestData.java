package org.unicode.cldr.tool;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.LocalizedNumberFormatter;
import com.ibm.icu.number.Notation;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.number.NumberFormatter.UnitWidth;
import com.ibm.icu.text.ConstrainedFieldPosition;
import com.ibm.icu.text.NumberFormat;
import com.ibm.icu.util.Currency;
import com.ibm.icu.util.ULocale;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.unicode.cldr.tool.FeatureRegistry.Feature;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.CLDRFile;

/**
 * Generates the feature-based currency test data in {@code common/testData/currency/features}: for
 * each feature in {@code features.tsv}, the file {@code core_<feature_id>.tsv} with every
 * combination of the feature's core set and the value that ICU4J formats for it.
 *
 * <p>The generator only has the dimensions and values that some feature needs. Comments name the
 * features and clauses (such as S1.1b) that need them.
 */
public class GenerateCurrencyFeatureTestData {
    /** The test data category, which is also the name of its directory. */
    public static final String CATEGORY = "currency";

    /** A dimension or dimension value, with its label in the TSV files. */
    interface Labeled {
        String label();
    }

    /** The dimensions, in column order. An empty cell means the default value of the dimension. */
    public enum Dimension implements Labeled {
        /** CLDR locale ID. Required. */
        LOCALE("locale"),
        /** ISO 4217 currency code. Required. */
        CURRENCY("currency"),
        /** A {@link CurrencyFormatLength}. The default is the non-compact format. */
        CURRENCY_FORMAT_LENGTH("currency_format_length"),
        /** A {@link CurrencyDisplay}. The default is {@code symbol}. */
        CURRENCY_DISPLAY("currency_display"),
        /** The amount to format. Required. */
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

    /** The type of {@code <currencyFormatLength>}. The default is the non-compact format. */
    public enum CurrencyFormatLength implements Labeled {
        // currency_decimal_separator_locale_compact (S1.1b)
        // currency_group_separator_locale_compact (S1.3b)
        // currency_alpha_next_to_number_compact (S2.1a, S2.2a, S2.4a)
        // currency_alpha_next_to_number_compact_currency_sign (S2.2b)
        // currency_alpha_next_to_number_compact_combining_mark (S2.2d)
        // currency_alpha_next_to_number_compact_abbreviation (S2.3b)
        // currency_compact_zero_pattern (S2.5a)
        // currency_compact_zero_pattern_default (S2.5c)
        SHORT("short", Notation.compactShort());

        private final String label;
        private final Notation notation;

        CurrencyFormatLength(String label, Notation notation) {
            this.label = label;
            this.notation = notation;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** How the currency is shown. The default is {@code symbol}. */
    public enum CurrencyDisplay implements Labeled {
        SYMBOL("symbol", UnitWidth.SHORT),
        // currency_decimal_separator_locale (S1.1a)
        // currency_group_separator_locale (S1.3a)
        // currency_alpha_next_to_number_compact_combining_mark (S2.2d)
        SYMBOL_NARROW("symbolNarrow", UnitWidth.NARROW),
        // currency_decimal_separator_locale (S1.1a)
        // currency_group_separator_locale (S1.3a)
        // currency_alpha_next_to_number_compact (S2.1a, S2.2a, S2.4a)
        // currency_alpha_next_to_number_compact_abbreviation (S2.3b)
        CODE("code", UnitWidth.ISO_CODE),
        // currency_decimal_separator_locale_name (S1.1c, S9.8c)
        NAME("name", UnitWidth.FULL_NAME);

        private final String label;
        private final UnitWidth width;

        CurrencyDisplay(String label, UnitWidth width) {
            this.label = label;
            this.width = width;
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
            ImmutableList.of(Dimension.LOCALE, Dimension.CURRENCY, Dimension.INPUT);

    /** One test case: the value of each dimension, in column order, or "" for the default. */
    record TestCase(List<String> values) {
        String get(Dimension dimension) {
            return values.get(dimension.ordinal());
        }
    }

    public static void main(String[] args) throws IOException {
        List<Feature> features = FeatureRegistry.read(CATEGORY);
        Set<String> registered = features.stream().map(Feature::id).collect(Collectors.toSet());
        Path directory = FeatureRegistry.directory(CATEGORY);
        for (Feature feature : features) {
            // Not TempPrintWriter: it keeps the old file if only the # header or trailing tabs
            // differ.
            Files.write(
                    directory.resolve(FeatureRegistry.coreFileName(feature.id())),
                    coreFileLines(feature, registered));
        }
        System.out.println("Wrote " + features.size() + " core files to " + directory);
    }

    /**
     * Returns the lines of the core TSV file of a feature, starting with the header.
     *
     * @param registered the IDs of all features in the registry
     * @throws IllegalArgumentException if a combination doesn't exercise the feature
     */
    public static List<String> coreFileLines(Feature feature, Set<String> registered) {
        List<String> lines = new ArrayList<>();
        lines.add("# " + String.join("\t", COLUMNS));
        for (TestCase testCase : testCases(feature)) {
            FormattedNumber value = format(testCase);
            List<String> cells = new ArrayList<>(testCase.values());
            cells.add(value.toString());
            cells.add(feature.id());
            cells.add(String.join(",", otherFeatures(testCase, value, feature.id(), registered)));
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
        LocalizedNumberFormatter formatter =
                NumberFormatter.withLocale(new ULocale(testCase.get(Dimension.LOCALE)))
                        .unit(Currency.getInstance(testCase.get(Dimension.CURRENCY)));
        String length = testCase.get(Dimension.CURRENCY_FORMAT_LENGTH);
        if (!length.isEmpty()) {
            // ICU4J 79.1 uses currencySpacing. Only include S2 cases where its output matches TR35.
            formatter = formatter.notation(fromLabel(CurrencyFormatLength.class, length).notation);
        }
        String display = testCase.get(Dimension.CURRENCY_DISPLAY);
        if (!display.isEmpty()) {
            formatter = formatter.unitWidth(fromLabel(CurrencyDisplay.class, display).width);
        }
        return formatter.format(Double.parseDouble(testCase.get(Dimension.INPUT)));
    }

    /** Checks the main feature and returns the other registered features in the formatted value. */
    static List<String> otherFeatures(
            TestCase testCase, FormattedNumber value, String mainFeature, Set<String> registered) {
        Set<String> features = new LinkedHashSet<>();
        ConstrainedFieldPosition compact = field(value, NumberFormat.Field.COMPACT);
        boolean shortFormat = !testCase.get(Dimension.CURRENCY_FORMAT_LENGTH).isEmpty();
        if (field(value, NumberFormat.Field.DECIMAL_SEPARATOR) != null) {
            features.add(decimalSeparatorFeature(testCase, compact != null));
        }
        ConstrainedFieldPosition grouping = new ConstrainedFieldPosition();
        grouping.constrainField(NumberFormat.Field.GROUPING_SEPARATOR);
        boolean grouped = false;
        while (value.nextPosition(grouping)) {
            String separator =
                    value.subSequence(grouping.getStart(), grouping.getLimit()).toString();
            features.add(groupSeparatorFeature(testCase, shortFormat, separator));
            grouped = true;
        }
        if (compact != null) {
            addCompactFeature(value, compact, features);
        } else if (shortFormat) {
            features.add(zeroPatternFeature(testCase, value, grouped));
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
        features.retainAll(registered);
        return ImmutableList.copyOf(features);
    }

    private static ConstrainedFieldPosition field(FormattedNumber value, NumberFormat.Field field) {
        ConstrainedFieldPosition position = new ConstrainedFieldPosition();
        position.constrainField(field);
        return value.nextPosition(position) ? position : null;
    }

    /**
     * TR35 compact step 4: check the currency text and its position, not just the requested width.
     */
    private static void addCompactFeature(
            FormattedNumber value, ConstrainedFieldPosition compact, Set<String> features) {
        ConstrainedFieldPosition currency = field(value, NumberFormat.Field.CURRENCY);
        if (currency == null) {
            return;
        }
        String symbol = value.subSequence(currency.getStart(), currency.getLimit()).toString();
        String abbreviation = value.subSequence(compact.getStart(), compact.getLimit()).toString();
        if ((currency.getLimit() == compact.getStart()
                        && symbol.matches(".*\\p{L}\\p{M}*")
                        && abbreviation.matches("\\p{L}.*"))
                || (compact.getLimit() == currency.getStart()
                        && abbreviation.matches(".*\\p{L}\\p{M}*")
                        && symbol.matches("\\p{L}.*"))) {
            features.add("currency_alpha_next_to_number_compact_abbreviation"); // S2.3b
            return;
        }

        ConstrainedFieldPosition integer = field(value, NumberFormat.Field.INTEGER);
        if (integer == null || currency.getLimit() > integer.getStart()) {
            return;
        }
        // In these core sets the regular pattern has ¤0 and the alt adds a no-break space.
        String gap = value.subSequence(currency.getLimit(), integer.getStart()).toString();
        if (gap.isEmpty() && symbol.matches(".*\\p{Sc}")) {
            features.add("currency_alpha_next_to_number_compact_currency_sign"); // S2.2b
        } else if (gap.equals(" ") && symbol.matches(".*\\p{L}\\p{M}+")) {
            features.add("currency_alpha_next_to_number_compact_combining_mark"); // S2.2d
        } else if (gap.equals(" ") && symbol.matches(".*\\p{L}")) {
            features.add("currency_alpha_next_to_number_compact"); // S2.2a
        }
    }

    /**
     * TR35 compact step 3: a short format without an abbreviation. The compact pattern of the
     * amount is 0, or the amount is below the smallest compact type, which has the default pattern
     * 0. Either gives the non-compact currency format, with the locale's grouping and without
     * fraction digits.
     *
     * @param grouped whether the value has a grouping separator
     * @throws IllegalArgumentException if the value is not what TR35 gives for a pattern of 0
     */
    private static String zeroPatternFeature(
            TestCase testCase, FormattedNumber value, boolean grouped) {
        String locale = testCase.get(Dimension.LOCALE);
        String input = testCase.get(Dimension.INPUT);
        String type = compactType(input);
        String pattern = compactPattern(locale, type, false);
        String where = testCase.values() + " formats as " + value;
        // CLDR has no compact type below 1000.
        boolean byDefault = pattern == null && type.length() <= 3;
        if (!byDefault && !"0".equals(pattern)) {
            throw new IllegalArgumentException(
                    where + " without an abbreviation, but the compact pattern is " + pattern);
        }
        if (field(value, NumberFormat.Field.DECIMAL_SEPARATOR) != null) {
            throw new IllegalArgumentException(where + ", with fraction digits");
        }
        // The spec rounds to "typically 2 or 3" significant digits. Only an amount that is the
        // same under both is accepted.
        BigDecimal amount = new BigDecimal(input).abs();
        String digits = rounded(amount, 2);
        if (!digits.equals(rounded(amount, 3))) {
            throw new IllegalArgumentException(
                    where + ": 2 and 3 significant digits give different amounts");
        }
        ConstrainedFieldPosition integer = field(value, NumberFormat.Field.INTEGER);
        if (!digits.equals(
                asciiDigits(value.subSequence(integer.getStart(), integer.getLimit())))) {
            throw new IllegalArgumentException(where + ": expected the amount " + digits);
        }
        // Every CLDR currency pattern has a group of three digits at the end.
        if (grouped != (digits.length() >= 3 + minimumGroupingDigits(locale))) {
            throw new IllegalArgumentException(
                    where
                            + (grouped
                                    ? ", with a grouping separator that minimumGroupingDigits rules out"
                                    : ", without the grouping separator of the locale"));
        }
        return byDefault
                ? "currency_compact_zero_pattern_default" // S2.5c
                : "currency_compact_zero_pattern"; // S2.5a
    }

    /**
     * Returns the digits of an amount that is rounded to a number of significant digits, or to an
     * integer if that takes fewer digits: a pattern of 0 has no fraction digits.
     */
    private static String rounded(BigDecimal amount, int significantDigits) {
        int integerDigits = amount.precision() - amount.scale();
        return amount.setScale(
                        Math.min(0, significantDigits - integerDigits), RoundingMode.HALF_EVEN)
                .toBigIntegerExact()
                .toString();
    }

    /** Returns the digits of a formatted integer as ASCII digits, without its separators. */
    private static String asciiDigits(CharSequence formatted) {
        StringBuilder digits = new StringBuilder();
        formatted
                .codePoints()
                .filter(Character::isDigit)
                .forEach(digit -> digits.append(Character.digit(digit, 10)));
        return digits.toString();
    }

    private static String decimalSeparatorFeature(TestCase testCase, boolean compact) {
        if (localeSymbol(testCase.get(Dimension.LOCALE), "currencyDecimal") == null) {
            return "currency_decimal_separator_regular"; // S1.2
        }
        if (compact) {
            return "currency_decimal_separator_locale_compact"; // S1.1b
        }
        if (testCase.get(Dimension.CURRENCY_DISPLAY).equals(CurrencyDisplay.NAME.label)) {
            return "currency_decimal_separator_locale_name"; // S1.1c, S9.8c
        }
        return "currency_decimal_separator_locale"; // S1.1a
    }

    /**
     * @param shortFormat whether the test case asks for a short format. The value may have no
     *     abbreviation: a compact pattern of 0 gives the non-compact format (TR35 compact step 3).
     */
    private static String groupSeparatorFeature(
            TestCase testCase, boolean shortFormat, String actual) {
        String locale = testCase.get(Dimension.LOCALE);
        String monetary = localeSymbol(locale, "currencyGroup");
        String expected = monetary == null ? localeSymbol(locale, "group") : monetary;
        if (!actual.equals(expected)) {
            throw new IllegalArgumentException(
                    testCase.values()
                            + ": expected grouping separator '"
                            + expected
                            + "', got '"
                            + actual
                            + "'");
        }
        if (monetary == null) {
            return "currency_group_separator_regular"; // S1.4
        }
        if (shortFormat) {
            return "currency_group_separator_locale_compact"; // S1.3b
        }
        if (testCase.get(Dimension.CURRENCY_DISPLAY).equals(CurrencyDisplay.NAME.label)) {
            return "currency_group_separator_locale_name"; // S1.3c, not a feature yet
        }
        return "currency_group_separator_locale"; // S1.3a
    }

    /** Returns the compact type of an amount, such as 10000 for -12000. */
    public static String compactType(String input) {
        int exponent = (int) Math.floor(Math.log10(Math.abs(Double.parseDouble(input))));
        return "1" + "0".repeat(Math.max(0, exponent));
    }

    /**
     * Returns the short currency pattern (count other) that the locale has in CLDR for a compact
     * type, in its default numbering system, or null if CLDR has none.
     *
     * @param alt whether to return the alt="alphaNextToNumber" pattern. CLDR looks for it in the
     *     locale and its parents, and returns the pattern without alt only if none of them has it.
     */
    public static String compactPattern(String locale, String type, boolean alt) {
        CLDRFile file = CLDRConfig.getInstance().getCLDRFile(locale, true);
        return file.getStringValue(
                "//ldml/numbers/currencyFormats[@numberSystem=\""
                        + numberingSystem(file)
                        + "\"]/currencyFormatLength[@type=\"short\"]"
                        + "/currencyFormat[@type=\"standard\"]/pattern[@type=\""
                        + type
                        + "\"][@count=\"other\"]"
                        + (alt ? "[@alt=\"alphaNextToNumber\"]" : ""));
    }

    /**
     * Returns a number symbol of the locale, such as {@code currencyDecimal}, for the locale's
     * default numbering system, or null if CLDR has none.
     */
    public static String localeSymbol(String locale, String symbol) {
        CLDRFile file = CLDRConfig.getInstance().getCLDRFile(locale, true);
        return file.getStringValue(
                "//ldml/numbers/symbols[@numberSystem=\""
                        + numberingSystem(file)
                        + "\"]/"
                        + symbol);
    }

    /** Returns the default numbering system of a locale, whose symbols and patterns it uses. */
    private static String numberingSystem(CLDRFile file) {
        return file.getStringValue("//ldml/numbers/defaultNumberingSystem");
    }

    /**
     * Returns the locale's minimumGroupingDigits: an amount is grouped if it has at least that many
     * digits before its last group.
     */
    private static int minimumGroupingDigits(String locale) {
        return Integer.parseInt(
                CLDRConfig.getInstance()
                        .getCLDRFile(locale, true)
                        .getStringValue("//ldml/numbers/minimumGroupingDigits"));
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
