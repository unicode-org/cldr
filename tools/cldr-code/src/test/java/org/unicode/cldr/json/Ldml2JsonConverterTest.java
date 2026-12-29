package org.unicode.cldr.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.CLDRFile;
import org.unicode.cldr.util.CLDRFile.DraftStatus;
import org.unicode.cldr.util.CLDRPaths;
import org.unicode.cldr.util.Factory;
import org.unicode.cldr.util.XMLSource;

class Ldml2JsonConverterTest {

    @Test
    void testGetActiveNumberingSystemsRemainsPure() {
        Factory factory = CLDRConfig.getInstance().getCldrFactory();

        CLDRFile resolvedRoot = factory.make(XMLSource.ROOT_ID, true);
        assertEquals(Set.of("latn"), Ldml2JsonConverter.getActiveNumberingSystems(resolvedRoot));

        CLDRFile unresolvedRoot = factory.make(XMLSource.ROOT_ID, false);
        assertEquals(Set.of("latn"), Ldml2JsonConverter.getActiveNumberingSystems(unresolvedRoot));

        CLDRFile en = factory.make("en", true);
        assertEquals(Set.of("latn"), Ldml2JsonConverter.getActiveNumberingSystems(en));

        CLDRFile ar = factory.make("ar", true);
        assertEquals(Set.of("arab", "latn"), Ldml2JsonConverter.getActiveNumberingSystems(ar));

        CLDRFile am = factory.make("am", true);
        assertEquals(Set.of("ethi", "latn"), Ldml2JsonConverter.getActiveNumberingSystems(am));
    }

    @Test
    void testGetIncludedNumberingSystemsModes() {
        Factory factory = CLDRConfig.getInstance().getCldrFactory();

        CLDRFile resolvedRoot = factory.make(XMLSource.ROOT_ID, true);
        CLDRFile unresolvedRoot = factory.make(XMLSource.ROOT_ID, false);
        CLDRFile en = factory.make("en", true);
        CLDRFile am = factory.make("am", true);
        CLDRFile ar = factory.make("ar", true);
        CLDRFile arEg = factory.make("ar_EG", true);

        // fullNumbers=false: only active numbering systems regardless of skipNumberAliases
        assertEquals(
                Set.of("latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(resolvedRoot, false, true));
        assertEquals(
                Set.of("latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(resolvedRoot, false, false));
        assertEquals(
                Set.of("latn"), Ldml2JsonConverter.getIncludedNumberingSystems(en, false, true));
        assertEquals(
                Set.of("arab", "latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(ar, false, true));

        // fullNumbers=true, skipNumberAliases=false: null (no filtering)
        assertNull(Ldml2JsonConverter.getIncludedNumberingSystems(resolvedRoot, true, false));
        assertNull(Ldml2JsonConverter.getIncludedNumberingSystems(en, true, false));

        // fullNumbers=true, skipNumberAliases=true: active + explicit non-alias overrides
        assertEquals(
                Set.of("arab", "arabext", "latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(resolvedRoot, true, true));
        assertEquals(
                Set.of("arab", "arabext", "latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(unresolvedRoot, true, true));
        assertEquals(
                Set.of("latn"), Ldml2JsonConverter.getIncludedNumberingSystems(en, true, true));
        assertEquals(
                Set.of("ethi", "latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(am, true, true));
        assertEquals(
                Set.of("arab", "arabext", "latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(ar, true, true));
        assertEquals(
                Set.of("arab", "arabext", "latn"),
                Ldml2JsonConverter.getIncludedNumberingSystems(arEg, true, true));
    }

    @Test
    void testRootResolvedJsonWithFullNumbersAndSkipAliases(@TempDir Path tempDir) throws Exception {
        Ldml2JsonConverter converter =
                new Ldml2JsonConverter(
                        CLDRPaths.COMMON_DIRECTORY,
                        tempDir.toString(),
                        "main",
                        true, // fullNumbers
                        true, // skipNumberAliases
                        true, // resolve
                        "optional",
                        "root",
                        true, // packages
                        null,
                        "test",
                        true, // bcp47
                        true, // bcp47NoSubtags
                        false, // modern
                        false, // includeRedundant
                        true, // minimizePlurals
                        Optional.empty());
        converter.processDirectory("main", DraftStatus.unconfirmed);

        Path numbersJson = tempDir.resolve("cldr-numbers-full/main/und/numbers.json");
        assertTrue(Files.exists(numbersJson), "Expected " + numbersJson + " to be generated");

        try (Reader reader = Files.newBufferedReader(numbersJson, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject numbers =
                    root.getAsJsonObject("main").getAsJsonObject("und").getAsJsonObject("numbers");
            assertNotNull(numbers);

            // latn is always present
            assertTrue(numbers.has("symbols-numberSystem-latn"));
            assertTrue(numbers.has("decimalFormats-numberSystem-latn"));

            // arab has explicit non-alias elements in root.xml and resolves aliased formats
            JsonObject arabSymbols = numbers.getAsJsonObject("symbols-numberSystem-arab");
            assertNotNull(arabSymbols);
            assertEquals("٫", arabSymbols.get("decimal").getAsString());
            assertEquals("٬", arabSymbols.get("group").getAsString());
            assertTrue(numbers.has("decimalFormats-numberSystem-arab"));
            assertTrue(numbers.has("percentFormats-numberSystem-arab"));
            assertTrue(numbers.has("currencyFormats-numberSystem-arab"));

            // arabext has explicit non-alias symbols in root.xml and resolves aliased formats
            JsonObject arabextSymbols = numbers.getAsJsonObject("symbols-numberSystem-arabext");
            assertNotNull(arabextSymbols);
            assertEquals("٫", arabextSymbols.get("decimal").getAsString());
            assertEquals("٫", arabextSymbols.get("timeSeparator").getAsString());
            assertTrue(numbers.has("decimalFormats-numberSystem-arabext"));

            // Pure-alias numbering systems in root.xml remain omitted when skipNumberAliases=true
            assertFalse(numbers.has("symbols-numberSystem-adlm"));
            assertFalse(numbers.has("symbols-numberSystem-deva"));
        }
    }

    @Test
    void testRootResolvedJsonWithFullNumbersFalseOmitsArab(@TempDir Path tempDir) throws Exception {
        Ldml2JsonConverter converter =
                new Ldml2JsonConverter(
                        CLDRPaths.COMMON_DIRECTORY,
                        tempDir.toString(),
                        "main",
                        false, // fullNumbers
                        true, // skipNumberAliases
                        true, // resolve
                        "optional",
                        "root",
                        true, // packages
                        null,
                        "test",
                        true, // bcp47
                        true, // bcp47NoSubtags
                        false, // modern
                        false, // includeRedundant
                        true, // minimizePlurals
                        Optional.empty());
        converter.processDirectory("main", DraftStatus.unconfirmed);

        Path numbersJson = tempDir.resolve("cldr-numbers-full/main/und/numbers.json");
        assertTrue(Files.exists(numbersJson), "Expected " + numbersJson + " to be generated");

        try (Reader reader = Files.newBufferedReader(numbersJson, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject numbers =
                    root.getAsJsonObject("main").getAsJsonObject("und").getAsJsonObject("numbers");
            assertNotNull(numbers);

            assertTrue(numbers.has("symbols-numberSystem-latn"));
            assertFalse(numbers.has("symbols-numberSystem-arab"));
            assertFalse(numbers.has("symbols-numberSystem-arabext"));
        }
    }
}
