package org.unicode.cldr.tool;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.LocalizedNumberFormatter;
import com.ibm.icu.number.Notation;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.number.NumberFormatter.SignDisplay;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.unicode.cldr.tool.FeatureRegistry.Feature;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.CLDRFile;
import org.unicode.cldr.util.LocaleIDParser;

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
        /**
         * A {@link CurrencyFormatType}. The default is no format type: the standard format, unless
         * {@link #CF} selects another.
         */
        CURRENCY_FORMAT_TYPE("currency_format_type"),
        /**
         * A {@link CurrencyFormatKeyword}, the value of the {@code -u-cf-} locale keyword. The
         * default is a locale without the keyword.
         */
        CF("cf"),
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

    /**
     * The type of {@code <currencyFormat>} that the test case asks for. The default is to ask for
     * none, which gives {@code standard} unless a {@link CurrencyFormatKeyword} selects another.
     */
    public enum CurrencyFormatType implements Labeled {
        // currency_format_accounting_negative (S3.2a)
        // currency_format_accounting_non_negative (S3.2b)
        // currency_format_accounting_without_pattern (S3.2c)
        ACCOUNTING("accounting", SignDisplay.ACCOUNTING);

        private final String label;
        private final SignDisplay sign;

        CurrencyFormatType(String label, SignDisplay sign) {
            this.label = label;
            this.sign = sign;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /**
     * A value of the {@code -u-cf-} locale keyword, which selects the type of {@code
     * <currencyFormat>}. The default is a locale without the keyword.
     */
    public enum CurrencyFormatKeyword implements Labeled {
        // currency_format_cf_account (S3.3a)
        ACCOUNT("account"),
        // currency_format_cf_standard (S3.3b)
        STANDARD("standard");

        private final String label;

        CurrencyFormatKeyword(String label) {
            this.label = label;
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

    /** The parts of a currency pattern that a value replaces: ¤, number placeholders, minus. */
    private static final Pattern PATTERN_PART = Pattern.compile("¤+|[#0,.]+|-");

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
        ULocale locale = new ULocale(testCase.get(Dimension.LOCALE));
        String keyword = testCase.get(Dimension.CF);
        if (!keyword.isEmpty()) {
            locale =
                    new ULocale.Builder()
                            .setLocale(locale)
                            .setUnicodeLocaleKeyword(
                                    "cf", fromLabel(CurrencyFormatKeyword.class, keyword).label)
                            .build();
        }
        LocalizedNumberFormatter formatter =
                NumberFormatter.withLocale(locale)
                        .unit(Currency.getInstance(testCase.get(Dimension.CURRENCY)));
        String length = testCase.get(Dimension.CURRENCY_FORMAT_LENGTH);
        if (!length.isEmpty()) {
            // ICU4J 79.1 uses currencySpacing. Only include S2 cases where its output matches TR35.
            formatter = formatter.notation(fromLabel(CurrencyFormatLength.class, length).notation);
        }
        String type = testCase.get(Dimension.CURRENCY_FORMAT_TYPE);
        if (!type.isEmpty()) {
            formatter = formatter.sign(fromLabel(CurrencyFormatType.class, type).sign);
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
        features.addAll(formatTypeFeatures(testCase, value, compact != null));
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
     * amount is 0, or the amount is below 1000, where the default pattern 0 applies. Either gives
     * the non-compact currency format, with the locale's grouping and without fraction digits.
     *
     * @param grouped whether the value has a grouping separator
     * @throws IllegalArgumentException if the digits or the grouping of the value are not what TR35
     *     gives for a pattern of 0
     */
    private static String zeroPatternFeature(
            TestCase testCase, FormattedNumber value, boolean grouped) {
        String locale = testCase.get(Dimension.LOCALE);
        String input = testCase.get(Dimension.INPUT);
        BigDecimal amount = new BigDecimal(input).abs();
        String type = compactType(input);
        String pattern = compactPattern(locale, type, false);
        String where = testCase.values() + " formats as " + value;
        // Below 1000 CLDR has no compact type, so the default pattern 0 applies. From 1000 on, a
        // missing pattern is rejected: a smaller type may apply (step 1).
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
        // Assumes that the standard pattern groups by three, as in the locales of the core sets.
        int minimum = minimumGroupingDigits(locale);
        if (grouped != (digits.length() >= 3 + minimum)) {
            throw new IllegalArgumentException(
                    where + ": the grouping does not follow minimumGroupingDigits " + minimum);
        }
        return byDefault
                ? "currency_compact_zero_pattern_default" // S2.5c
                : "currency_compact_zero_pattern"; // S2.5a
    }

    /**
     * Returns the digits of a non-negative amount, rounded half-even to the given number of
     * significant digits, but never to fraction digits.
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

    /**
     * Returns the features of the standard and accounting format types that the value is a case of.
     * UTS #35 describes the two types with the non-compact patterns, and a compact pattern of 0
     * gives the standard one. A value with an abbreviation, a short format with a format type or a
     * cf keyword, and a display name are cases of none.
     *
     * @param abbreviated whether the value has a compact abbreviation
     * @throws IllegalArgumentException if the test case has a format type and a cf keyword, if CLDR
     *     has a pattern for the case that no feature covers yet, or if the value is not what the
     *     locale's pattern gives
     */
    private static List<String> formatTypeFeatures(
            TestCase testCase, FormattedNumber value, boolean abbreviated) {
        String type = testCase.get(Dimension.CURRENCY_FORMAT_TYPE);
        String keyword = testCase.get(Dimension.CF);
        if (!type.isEmpty() && !keyword.isEmpty()) {
            throw new IllegalArgumentException(
                    testCase.values()
                            + ": UTS #35 does not say which of currency_format_type and cf applies");
        }
        boolean selected = !type.isEmpty() || !keyword.isEmpty();
        boolean shortFormat = !testCase.get(Dimension.CURRENCY_FORMAT_LENGTH).isEmpty();
        // The sign bit: ICU4J formats -0.0 as a negative amount.
        boolean negative =
                Math.copySign(1.0, Double.parseDouble(testCase.get(Dimension.INPUT))) < 0;
        if (abbreviated
                || (shortFormat && selected)
                || testCase.get(Dimension.CURRENCY_DISPLAY).equals(CurrencyDisplay.NAME.label)
                // The standard format of a non-negative amount is a case of none.
                || (!selected && !negative)) {
            return List.of();
        }
        String locale = testCase.get(Dimension.LOCALE);
        String currencyCode = testCase.get(Dimension.CURRENCY);
        if (currencyOwnPattern(locale, currencyCode) != null) {
            // UTS #35, Lateral Inheritance: that pattern comes before the locale's currencyFormat.
            throw new IllegalArgumentException(
                    testCase.values()
                            + ": "
                            + locale
                            + " has a pattern for "
                            + currencyCode
                            + " itself, which no feature covers yet");
        }
        ConstrainedFieldPosition currency = field(value, NumberFormat.Field.CURRENCY);
        ConstrainedFieldPosition integer = field(value, NumberFormat.Field.INTEGER);
        ConstrainedFieldPosition fraction = field(value, NumberFormat.Field.FRACTION);
        if (currency == null || integer == null) {
            throw new IllegalArgumentException(
                    testCase.values()
                            + " formats as "
                            + value
                            + ", without a currency or without digits, which no feature covers yet");
        }
        String currencyText =
                value.subSequence(currency.getStart(), currency.getLimit()).toString();
        int digitsLimit = (fraction == null ? integer : fraction).getLimit();
        String digits = value.subSequence(integer.getStart(), digitsLimit).toString();
        String standard = patternFor(locale, "standard", negative, currencyText);
        // Without a format type or a cf keyword, the accounting pattern plays no part.
        String accounting =
                selected ? patternFor(locale, "accounting", negative, currencyText) : standard;
        List<String> features = formatTypeFeatures(type, keyword, negative, standard, accounting);
        if (!features.isEmpty()) {
            boolean useAccounting =
                    !type.isEmpty() || keyword.equals(CurrencyFormatKeyword.ACCOUNT.label);
            String pattern = useAccounting ? accounting : standard;
            String expected =
                    withSubpattern(
                            subpattern(pattern, negative),
                            currencyText,
                            digits,
                            localeSymbol(locale, "minusSign"));
            if (!expected.equals(value.toString())) {
                throw new IllegalArgumentException(
                        testCase.values()
                                + ": expected "
                                + expected
                                + " from the pattern "
                                + pattern
                                + ", got "
                                + value);
            }
        }
        return features;
    }

    /**
     * Returns the features that a format type, a cf keyword and the sign of the amount are a case
     * of with the patterns of a locale: first the one for how the format is selected (S3.3a, S3.3b,
     * S3.2c), then the one for what the selected format shows (S3.1a, S3.1b, S3.2a, S3.2b).
     *
     * @param standard the standard pattern that the locale has for the currency
     * @param accounting the accounting pattern that the locale has for the currency, which is the
     *     standard pattern for a locale without a distinct one
     */
    static List<String> formatTypeFeatures(
            String type, String keyword, boolean negative, String standard, String accounting) {
        List<String> features = new ArrayList<>();
        boolean useAccounting =
                !type.isEmpty() || keyword.equals(CurrencyFormatKeyword.ACCOUNT.label);
        // Whether the standard and accounting patterns give different text for this sign. If not,
        // the value cannot show which one was used.
        boolean differs = !subpattern(accounting, negative).equals(subpattern(standard, negative));
        if (differs && keyword.equals(CurrencyFormatKeyword.ACCOUNT.label)) {
            features.add("currency_format_cf_account"); // S3.3a
        }
        if (differs && keyword.equals(CurrencyFormatKeyword.STANDARD.label)) {
            features.add("currency_format_cf_standard"); // S3.3b
        }
        if (useAccounting && !accounting.equals(standard)) {
            if (!negative) {
                if (differs) {
                    features.add("currency_format_accounting_non_negative"); // S3.2b
                }
            } else if (differs && accounting.contains(";")) {
                // An accounting pattern without a negative subpattern is no case of S3.2a.
                features.add("currency_format_accounting_negative"); // S3.2a
            }
        } else if (negative) {
            if (useAccounting) {
                features.add("currency_format_accounting_without_pattern"); // S3.2c
            }
            features.add(
                    standard.contains(";")
                            ? "currency_format_standard_negative_subpattern" // S3.1b
                            : "currency_format_standard_negative"); // S3.1a
        }
        return features;
    }

    /**
     * Returns the subpattern of a pattern for a non-negative or a negative amount. A pattern
     * without a negative subpattern has an implicit one, a hyphen-minus before the positive
     * subpattern (UTS #35, Special Pattern Characters).
     */
    static String subpattern(String pattern, boolean negative) {
        int semicolon = pattern.indexOf(';');
        String positive = semicolon < 0 ? pattern : pattern.substring(0, semicolon);
        if (!negative) {
            return positive;
        }
        return semicolon < 0 ? "-" + positive : pattern.substring(semicolon + 1);
    }

    /**
     * Returns what a subpattern of a non-compact currency pattern gives: the currency text for ¤,
     * the formatted digits for the number placeholders, and the locale's minus sign for a
     * hyphen-minus. Assumes a pattern without quoted text, like the patterns of the core sets.
     */
    private static String withSubpattern(
            String subpattern, String currencyText, String digits, String minusSign) {
        StringBuilder result = new StringBuilder();
        Matcher part = PATTERN_PART.matcher(subpattern);
        while (part.find()) {
            String text = digits;
            if (part.group().startsWith("¤")) {
                text = currencyText;
            } else if (part.group().equals("-")) {
                text = minusSign;
            }
            part.appendReplacement(result, Matcher.quoteReplacement(text));
        }
        part.appendTail(result);
        return result.toString();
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
     * Returns the non-compact currency pattern that UTS #35 uses for a currency text: the
     * alt="alphaNextToNumber" variant of the pattern if the character of the text that is closest
     * to the number is a letter.
     *
     * @param type {@code standard} or {@code accounting}
     * @param negative whether the amount is negative. The subpattern for that sign says where the
     *     currency is.
     * @throws IllegalArgumentException if the variant comes from a parent of the locale that the
     *     pattern comes from
     */
    private static String patternFor(
            String locale, String type, boolean negative, String currencyText) {
        String pattern = currencyPattern(locale, type, false);
        String subpattern = subpattern(pattern, negative);
        // The number placeholders start with # or 0.
        boolean currencyFirst = subpattern.indexOf('¤') < subpattern.replace('0', '#').indexOf('#');
        int closest =
                currencyFirst
                        ? currencyText.codePointBefore(currencyText.length())
                        : currencyText.codePointAt(0);
        if (!Character.isLetter(closest)) {
            return pattern;
        }
        // For a locale with a pattern but no alt pattern, CLDRFile returns the alt pattern of a
        // parent, and UTS #35 (Lateral Inheritance) asks for the locale's pattern without alt.
        String source = patternSource(locale, type, false);
        String altSource = patternSource(locale, type, true);
        if (comesAfter(locale, altSource, source)) {
            throw new IllegalArgumentException(
                    locale
                            + ": the "
                            + type
                            + " pattern is from "
                            + source
                            + " and its alt pattern from "
                            + altSource
                            + ", which no feature covers yet");
        }
        return currencyPattern(locale, type, true);
    }

    /**
     * Returns whether a locale comes after another one on the way from a locale to root.
     *
     * @throws IllegalArgumentException if neither is on the way
     */
    private static boolean comesAfter(String locale, String later, String earlier) {
        for (String current = locale;
                current != null;
                current = LocaleIDParser.getParent(current)) {
            if (current.equals(later)) {
                return false;
            }
            if (current.equals(earlier)) {
                return true;
            }
        }
        throw new IllegalArgumentException(
                earlier + " is not " + locale + " or one of its parents");
    }

    /**
     * Returns the non-compact currency pattern that the locale has in CLDR for a format type, in
     * its default numbering system. For a locale without an accounting pattern, CLDR returns the
     * standard pattern.
     *
     * @param type {@code standard} or {@code accounting}
     * @param alt whether to return the alt="alphaNextToNumber" pattern. CLDR looks for it in the
     *     locale and its parents, and returns the pattern without alt only if none of them has it.
     */
    public static String currencyPattern(String locale, String type, boolean alt) {
        CLDRFile file = CLDRConfig.getInstance().getCLDRFile(locale, true);
        return file.getStringValue(currencyPatternPath(file, type, alt));
    }

    /** Returns the locale that CLDR takes {@link #currencyPattern} from. */
    private static String patternSource(String locale, String type, boolean alt) {
        CLDRFile file = CLDRConfig.getInstance().getCLDRFile(locale, true);
        return file.getSourceLocaleID(currencyPatternPath(file, type, alt), null);
    }

    private static String currencyPatternPath(CLDRFile file, String type, boolean alt) {
        return "//ldml/numbers/currencyFormats[@numberSystem=\""
                + numberingSystem(file)
                + "\"]/currencyFormatLength/currencyFormat[@type=\""
                + type
                + "\"]/pattern[@type=\"standard\"]"
                + (alt ? "[@alt=\"alphaNextToNumber\"]" : "");
    }

    /** Returns the pattern that the locale has for a currency itself, or null if it has none. */
    private static String currencyOwnPattern(String locale, String currency) {
        return CLDRConfig.getInstance()
                .getCLDRFile(locale, true)
                .getStringValue(
                        "//ldml/numbers/currencies/currency[@type=\""
                                + currency
                                + "\"]/pattern[@type=\"standard\"]");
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
