package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
