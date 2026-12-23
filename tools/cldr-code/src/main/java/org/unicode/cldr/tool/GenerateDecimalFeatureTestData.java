package org.unicode.cldr.tool;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.ibm.icu.lang.UCharacter;
import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.NumberFormatter;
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
import java.util.Set;
import org.unicode.cldr.tool.FeatureRegistry.Feature;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.SupplementalDataInfo;

/**
 * Generates the feature-based decimal test data in {@code common/testData/decimal/features}: for
 * each feature in {@code features.tsv}, the file {@code core_<feature_id>.tsv} with every
 * combination of the feature's core set and the value that ICU4J formats for it.
 *
 * <p>The generator only has the dimensions that some feature needs.
 */
public class GenerateDecimalFeatureTestData {
    /** The test data category, which is also the name of its directory. */
    public static final String CATEGORY = "decimal";

    /** The dimensions, in column order. A core set has values for each of them. */
    public enum Dimension {
        /** CLDR locale ID. */
        LOCALE("locale"),
        /** The number to format. */
        INPUT("input");

        private final String label;

        Dimension(String label) {
            this.label = label;
        }

        /** Returns the name of the dimension in the TSV files. */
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

    /** One test case: the value of each dimension, in column order. */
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
        feature.coreSet().forEach((label, list) -> values.put(dimension(label), list));
        for (Dimension dimension : Dimension.values()) {
            if (!values.containsKey(dimension)) {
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
        return NumberFormatter.withLocale(new ULocale(testCase.get(Dimension.LOCALE)))
                .format(Double.parseDouble(testCase.get(Dimension.INPUT)));
    }

    /**
     * Checks that the value exercises the main feature, and returns the other features that it
     * exercises.
     *
     * @throws IllegalArgumentException if the value doesn't exercise the main feature
     */
    static List<String> otherFeatures(
            TestCase testCase, FormattedNumber value, String mainFeature) {
        Set<String> features = new LinkedHashSet<>();
        String numberingSystem = numberingSystemFeature(testCase, value);
        if (numberingSystem != null) {
            features.add(numberingSystem);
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
     * Returns the default numbering system feature that the value exercises, or null if the value
     * shows no digit.
     *
     * @throws IllegalArgumentException if a digit of the value isn't a digit of the locale's
     *     default numbering system in CLDR
     */
    private static String numberingSystemFeature(TestCase testCase, FormattedNumber value) {
        int[] shown = value.toString().codePoints().filter(UCharacter::isDigit).toArray();
        if (shown.length == 0) {
            return null;
        }
        String system = defaultNumberingSystem(testCase.get(Dimension.LOCALE));
        String digits = SupplementalDataInfo.getInstance().getDigits(system);
        for (int digit : shown) {
            if (digits == null || digits.indexOf(digit) < 0) {
                throw new IllegalArgumentException(
                        testCase.values()
                                + ": "
                                + value
                                + " has a digit that isn't one of the default numbering system "
                                + system);
            }
        }
        return system.equals("latn")
                ? "decimal_numbering_system_default_latn" // S1.1a
                : "decimal_numbering_system_default_other"; // S1.1b
    }

    /** Returns the default numbering system of the locale in CLDR, such as {@code arab}. */
    public static String defaultNumberingSystem(String locale) {
        return CLDRConfig.getInstance()
                .getCLDRFile(locale, true)
                .getStringValue("//ldml/numbers/defaultNumberingSystem");
    }

    private static Dimension dimension(String label) {
        for (Dimension dimension : Dimension.values()) {
            if (dimension.label().equals(label)) {
                return dimension;
            }
        }
        throw new IllegalArgumentException("Unknown dimension: " + label);
    }
}
