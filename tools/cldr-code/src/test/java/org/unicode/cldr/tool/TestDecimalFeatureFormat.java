package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    public void testLatnDefaultInsteadOfAnotherSystem() {
        assertRejected("decimal_numbering_system_default_other", "locale=en; input=1234567890.0");
    }

    @Test
    public void testAnotherDefaultInsteadOfLatn() {
        assertRejected("decimal_numbering_system_default_latn", "locale=bn; input=1234567890.0");
    }

    @Test
    public void testValueWithoutDigits() {
        assertRejected("decimal_numbering_system_default_latn", "locale=en; input=NaN");
    }

    @Test
    public void testDigitsOfAnotherNumberingSystem() {
        String id = "decimal_numbering_system_default_other";
        Feature feature = feature(id, "locale=ar_EG; input=1234567890.0");
        var input = GenerateDecimalFeatureTestData.testCases(feature).get(0);
        FormattedNumber latn =
                NumberFormatter.withLocale(new ULocale("ar_EG@numbers=latn")).format(1234567890);
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateDecimalFeatureTestData.otherFeatures(input, latn, id));
        assertTrue(error.getMessage().contains("arab"), error.getMessage());
    }

    /** The core set is valid, but its formatted value doesn't exercise the feature. */
    private static void assertRejected(String id, String coreSet) {
        Feature feature = feature(id, coreSet);
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> GenerateDecimalFeatureTestData.coreFileLines(feature));
        assertTrue(
                error.getMessage().startsWith(id)
                        && error.getMessage().endsWith("does not exercise the main feature"),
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
