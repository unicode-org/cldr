package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.unicode.cldr.util.SupplementalDataInfo;
import org.unicode.cldr.util.SupplementalDataInfo.NumberingSystemInfo.NumberingSystemType;

/**
 * Checks the CLDR data that the feature-based decimal test data relies on (the data guards), and
 * that every clause and feature has what it needs (the coverage check).
 *
 * <p>A data guard fails when CLDR data changes so that a feature's core set no longer exercises the
 * feature. To fix it, put a new core set in {@code features.tsv} and run {@link
 * GenerateDecimalFeatureTestData}; the feature ID stays the same.
 */
public class TestDecimalFeatureData {

    private static final String CATEGORY = GenerateDecimalFeatureTestData.CATEGORY;
    private static final Splitter TAB = Splitter.on('\t');
    private static final Splitter COMMA = Splitter.on(',').omitEmptyStrings();

    /** The data guard of each feature: the CLDR facts that make its core set exercise it. */
    private final Map<String, Consumer<Feature>> guards =
            ImmutableMap.of(
                    "decimal_numbering_system_default_latn",
                    f -> assertDefaultNumberingSystem(f, true),
                    "decimal_numbering_system_default_other",
                    f -> assertDefaultNumberingSystem(f, false));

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

        String header = "# " + String.join("\t", GenerateDecimalFeatureTestData.COLUMNS);
        int columns = GenerateDecimalFeatureTestData.COLUMNS.size();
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

    /**
     * The default numbering system of each locale of the core set is a numeric one, and it is latn
     * exactly if the feature is about latn.
     */
    private void assertDefaultNumberingSystem(Feature feature, boolean latn) {
        for (String locale : feature.coreSet().get("locale")) {
            String system = GenerateDecimalFeatureTestData.defaultNumberingSystem(locale);
            String where = feature.id() + ": " + locale + " has the default numbering system ";
            assertEquals(latn, "latn".equals(system), where + system);
            assertEquals(
                    NumberingSystemType.numeric,
                    SupplementalDataInfo.getInstance().getNumberingSystemType(system),
                    where + system + ", a numeric one");
        }
    }
}
