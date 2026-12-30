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
import org.unicode.cldr.tool.ParallelSpec.Spec;
import org.unicode.cldr.tool.ParallelSpec.SpecFeature;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.CLDRFile;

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
                            "currencydecimal__locale_override",
                            f -> assertOwnSymbol(f, "currencyDecimal", "decimal"))
                    .put(
                            "currencydecimal__compact",
                            f -> {
                                assertOwnSymbol(f, "currencyDecimal", "decimal");
                                assertCompactPatterns(f);
                            })
                    .put(
                            "currencydecimal__display_name",
                            f -> assertOwnSymbol(f, "currencyDecimal", "decimal"))
                    .put("currencydecimal__default", f -> assertNoSymbol(f, "currencyDecimal"))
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
     * The coverage check. A feature of a parallel spec is in {@code features.tsv} only if it is
     * {@code covered}, and then its core set has the inputs of the feature. The same holds for a
     * row of {@code coverage.tsv}, which has the clauses of the TR35 headings that have no parallel
     * spec yet. Every feature in {@code features.tsv} is covered in one of the two, has a data
     * guard, and has a core TSV file with at least one row. The core TSV files only name features
     * in the registry and have no {@code "}.
     */
    @Test
    public void testCoverage() throws IOException {
        Path directory = FeatureRegistry.directory(CATEGORY);
        Map<String, Feature> registry =
                FeatureRegistry.read(CATEGORY).stream()
                        .collect(Collectors.toMap(Feature::id, feature -> feature));
        Set<String> ids = registry.keySet();
        Set<String> covered = new HashSet<>();
        Set<String> headings = new HashSet<>();
        for (Spec spec : ParallelSpec.readAll(CATEGORY)) {
            headings.add(spec.coverageSpec());
            for (Map.Entry<String, SpecFeature> entry : spec.features().entrySet()) {
                String id = spec.featureId(entry.getKey());
                SpecFeature feature = entry.getValue();
                if (feature.status() != Status.COVERED) {
                    String where = id + ": a " + feature.status().label() + " feature";
                    assertFalse(ids.contains(id), where + " is not in features.tsv");
                    continue;
                }
                assertTrue(ids.contains(id), id + ": the covered feature is in features.tsv");
                Map<String, List<String>> coreSet = registry.get(id).coreSet();
                for (Map.Entry<String, String> input : feature.inputs().entrySet()) {
                    String pair = input.getKey() + "=" + input.getValue();
                    assertEquals(
                            List.of(input.getValue()),
                            coreSet.get(input.getKey()),
                            id + ": the core set has " + pair);
                }
                covered.add(id);
            }
        }
        for (CoverageRow row : FeatureRegistry.readCoverage(CATEGORY)) {
            assertFalse(
                    headings.contains(row.spec()),
                    row.clause() + ": the parallel spec of " + row.spec() + " replaces its rows");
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
            assertTrue(covered.contains(id), id + " is covered in a parallel spec or coverage.tsv");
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

    /**
     * Each locale of the core set has a compact currency pattern, not "0", for the compact type of
     * each input of the core set.
     */
    private void assertCompactPatterns(Feature feature) {
        for (String locale : feature.coreSet().get("locale")) {
            CLDRFile file = CLDRConfig.getInstance().getCLDRFile(locale, true);
            String numberingSystem = file.getStringValue("//ldml/numbers/defaultNumberingSystem");
            for (String type : compactTypes(feature)) {
                String pattern =
                        file.getStringValue(
                                "//ldml/numbers/currencyFormats[@numberSystem=\""
                                        + numberingSystem
                                        + "\"]/currencyFormatLength[@type=\"short\"]"
                                        + "/currencyFormat[@type=\"standard\"]/pattern[@type=\""
                                        + type
                                        + "\"][@count=\"other\"]");
                String message =
                        feature.id() + ": " + locale + " has a compact pattern for " + type;
                assertNotNull(pattern, message);
                assertNotEquals("0", pattern, message + " that isn't \"0\"");
            }
        }
    }

    /** Returns the compact types of the core set inputs, such as 1000 for -1230.05. */
    private static List<String> compactTypes(Feature feature) {
        return feature.coreSet().get("input").stream()
                .map(input -> (int) Math.floor(Math.log10(Math.abs(Double.parseDouble(input)))))
                .distinct()
                .map(exponent -> "1" + "0".repeat(Math.max(0, exponent)))
                .toList();
    }
}
