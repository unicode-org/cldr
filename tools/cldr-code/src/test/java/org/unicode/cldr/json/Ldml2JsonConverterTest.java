package org.unicode.cldr.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.unicode.cldr.tool.GenerateProductionData;
import org.unicode.cldr.util.CLDRFile;
import org.unicode.cldr.util.CLDRFile.DraftStatus;
import org.unicode.cldr.util.CLDRPaths;
import org.unicode.cldr.util.DtdType;
import org.unicode.cldr.util.Factory;

class Ldml2JsonConverterTest {

    private static final String GREGORIAN_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"gregorian\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";
    private static final String GREGORIAN_Y_Y_VARIANT =
            "//ldml/dates/calendars/calendar[@type=\"gregorian\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"][@alt=\"variant\"]";
    private static final String GREGORIAN_FALLBACK =
            "//ldml/dates/calendars/calendar[@type=\"gregorian\"]/dateTimeFormats/intervalFormats/intervalFormatFallback";
    private static final String CHINESE_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"chinese\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";
    private static final String CHINESE_BH_H =
            "//ldml/dates/calendars/calendar[@type=\"chinese\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"Bh\"]/greatestDifference[@id=\"h\"]";
    private static final String CHINESE_FALLBACK =
            "//ldml/dates/calendars/calendar[@type=\"chinese\"]/dateTimeFormats/intervalFormats/intervalFormatFallback";
    private static final String CHINESE_RANGE_MIXED =
            "//ldml/dates/calendars/calendar[@type=\"chinese\"]/dateTimeFormats/intervalFormats/intervalFormatRanges/intervalFormatRange[@type=\"mixed\"]";
    private static final String DANGI_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"dangi\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";
    private static final String BUDDHIST_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"buddhist\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";
    private static final String BUDDHIST_H_H =
            "//ldml/dates/calendars/calendar[@type=\"buddhist\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"H\"]/greatestDifference[@id=\"H\"]";
    private static final String ISLAMIC_CIVIL_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"islamic-civil\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";

    private static Path createSkeletonCommonDir(Path rootDir) throws IOException {
        Path commonDir = rootDir.resolve("common");
        for (DtdType type : DtdType.values()) {
            for (String dir : type.directories) {
                Files.createDirectories(commonDir.resolve(dir));
            }
        }
        for (String dir : List.of("dtd", "pathCoverage", "properties", "testData", "uca")) {
            Files.createDirectories(commonDir.resolve(dir));
        }
        copyDirFiles(Path.of(CLDRPaths.COMMON_DIRECTORY, "dtd"), commonDir.resolve("dtd"));
        return commonDir;
    }

    private static void copyDirFiles(Path srcDir, Path dstDir) throws IOException {
        Files.createDirectories(dstDir);
        try (var stream = Files.walk(srcDir)) {
            for (Path src : stream.toList()) {
                Path target = dstDir.resolve(srcDir.relativize(src));
                if (Files.isDirectory(src)) {
                    Files.createDirectories(target);
                } else if (Files.isRegularFile(src)) {
                    Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void copySupportDirsForJson(Path commonDir) throws IOException {
        for (String subDir : List.of("validity", "supplemental", "bcp47")) {
            copyDirFiles(Path.of(CLDRPaths.COMMON_DIRECTORY, subDir), commonDir.resolve(subDir));
        }
    }

    private static void writeLdml(
            Path mainDir, String localeId, String identityXml, String calendarsXml)
            throws IOException {
        String xml =
                """
                <?xml version="1.0" encoding="UTF-8" ?>
                <!DOCTYPE ldml SYSTEM "../../common/dtd/ldml.dtd">
                <ldml>
                    <identity>
                        <version number="$Revision$"/>
                        %s
                    </identity>
                    <dates>
                        <calendars>
                            %s
                        </calendars>
                    </dates>
                </ldml>
                """
                        .formatted(identityXml, calendarsXml);
        Files.writeString(mainDir.resolve(localeId + ".xml"), xml, StandardCharsets.UTF_8);
    }

    @Test
    void testIsExcludedRootInheritanceSynthetic(@TempDir Path tempDir) throws IOException {
        Path commonDir = createSkeletonCommonDir(tempDir);
        Path mainDir = commonDir.resolve("main");
        Files.copy(Path.of(CLDRPaths.MAIN_DIRECTORY, "root.xml"), mainDir.resolve("root.xml"));

        writeLdml(
                mainDir,
                "fr",
                "<language type=\"fr\"/>",
                """
                <calendar type="chinese">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="Bh">
                                <greatestDifference id="h" draft="unconfirmed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="generic">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">y – y G</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">↑↑↑</greatestDifference>
                                <greatestDifference id="y" alt="variant">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(mainDir, "fr_CA", "<language type=\"fr\"/><territory type=\"CA\"/>", "");
        writeLdml(mainDir, "agq", "<language type=\"agq\"/>", "");
        writeLdml(
                mainDir,
                "zh",
                "<language type=\"zh\"/>",
                """
                <calendar type="chinese">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">U年–U年</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);

        Factory factory = Factory.make(mainDir.toString(), ".*");

        // root keeps its own intervalFormatItem entries.
        CLDRFile root = factory.make("root", true, DraftStatus.contributed);
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(root, GREGORIAN_Y_Y));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(root, CHINESE_Y_Y));

        // Unresolved CLDRFile never excludes paths.
        CLDRFile frUnresolved = factory.make("fr", false, DraftStatus.contributed);
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(frUnresolved, CHINESE_Y_Y));

        // fr: absent chinese/dangi items and unconfirmed-only chinese Bh/h are excluded;
        // intervalFormatFallback, intervalFormatRanges, explicit ↑↑↑ gregorian y/y (and alt),
        // and aliased buddhist/islamic-civil items from fr generic are kept.
        CLDRFile fr = factory.make("fr", true, DraftStatus.contributed);
        assertTrue(Ldml2JsonConverter.isExcludedRootInheritance(fr, CHINESE_Y_Y));
        assertTrue(Ldml2JsonConverter.isExcludedRootInheritance(fr, CHINESE_BH_H));
        assertTrue(Ldml2JsonConverter.isExcludedRootInheritance(fr, DANGI_Y_Y));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(fr, CHINESE_FALLBACK));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(fr, CHINESE_RANGE_MIXED));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(fr, GREGORIAN_Y_Y));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(fr, GREGORIAN_Y_Y_VARIANT));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(fr, BUDDHIST_Y_Y));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(fr, ISLAMIC_CIVIL_Y_Y));

        // fr_CA: inherits gregorian y/y from non-root parent fr.
        CLDRFile frCa = factory.make("fr_CA", true, DraftStatus.contributed);
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(frCa, GREGORIAN_Y_Y));
        assertTrue(Ldml2JsonConverter.isExcludedRootInheritance(frCa, CHINESE_Y_Y));

        // agq: unvetted gregorian y/y is excluded; intervalFormatFallback is kept.
        CLDRFile agq = factory.make("agq", true, DraftStatus.contributed);
        assertTrue(Ldml2JsonConverter.isExcludedRootInheritance(agq, GREGORIAN_Y_Y));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(agq, GREGORIAN_FALLBACK));

        // zh: has chinese intervalFormatItems, and dangi aliases to zh chinese.
        CLDRFile zh = factory.make("zh", true, DraftStatus.contributed);
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(zh, CHINESE_Y_Y));
        assertFalse(Ldml2JsonConverter.isExcludedRootInheritance(zh, DANGI_Y_Y));
    }

    @Test
    void testJsonOutputSyntheticRawAndProductionParity(@TempDir Path tempDir) throws Exception {
        Path rawCommon = createSkeletonCommonDir(tempDir.resolve("raw"));
        Path rawMain = rawCommon.resolve("main");
        Files.copy(Path.of(CLDRPaths.MAIN_DIRECTORY, "root.xml"), rawMain.resolve("root.xml"));

        // Synthetic locales exercising approved ↑↑↑, child dedup, unconfirmed ↑↑↑, absent items,
        // lateral alias, and descendant anti-shadowing (nl buddhist vs nl_BE generic).
        writeLdml(
                rawMain,
                "de",
                "<language type=\"de\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(
                rawMain,
                "de_AT",
                "<language type=\"de\"/><territory type=\"AT\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(
                rawMain,
                "fr",
                "<language type=\"fr\"/>",
                """
                <calendar type="chinese">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="Bh">
                                <greatestDifference id="h" draft="unconfirmed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="generic">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">y – y G</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(
                rawMain,
                "nl",
                "<language type=\"nl\"/>",
                """
                <calendar type="buddhist">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="generic">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H" draft="unconfirmed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(
                rawMain,
                "nl_BE",
                "<language type=\"nl\"/><territory type=\"BE\"/>",
                """
                <calendar type="generic">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H">H–H</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(rawMain, "agq", "<language type=\"agq\"/>", "");

        Path prodCommon = tempDir.resolve("prod").resolve("common");
        GenerateProductionData.main(
                new String[] {"-s", rawCommon.toString(), "-d", prodCommon.toString()});

        copySupportDirsForJson(rawCommon);
        copySupportDirsForJson(prodCommon);

        Path rawJsonDir = tempDir.resolve("json-raw");
        Path prodJsonDir = tempDir.resolve("json-prod");
        runJsonConverter(rawCommon, rawJsonDir);
        runJsonConverter(prodCommon, prodJsonDir);

        for (String bcp47Tag : List.of("und", "de", "de-AT", "fr", "nl", "nl-BE", "agq")) {
            for (String cal :
                    List.of(
                            "gregorian",
                            "generic",
                            "buddhist",
                            "chinese",
                            "dangi",
                            "islamic-civil")) {
                assertEquals(
                        readIntervalFormats(rawJsonDir, bcp47Tag, cal),
                        readIntervalFormats(prodJsonDir, bcp47Tag, cal),
                        "JSON intervalFormats differ between raw and production for "
                                + bcp47Tag
                                + " / "
                                + cal);
            }
        }

        // Exact assertions on synthetic fixtures.
        assertNotNull(readIntervalFormats(prodJsonDir, "und", "chinese").get("y"));

        JsonObject frChinese = readIntervalFormats(prodJsonDir, "fr", "chinese");
        assertNotNull(frChinese.get("intervalFormatFallback"));
        assertNull(frChinese.get("y"));
        assertNull(frChinese.get("Bh"));

        assertNull(readIntervalFormats(prodJsonDir, "fr", "dangi").get("y"));
        assertNotNull(readIntervalFormats(prodJsonDir, "fr", "buddhist").get("y"));
        assertNotNull(readIntervalFormats(prodJsonDir, "fr", "islamic-civil").get("y"));

        assertEquals(
                "y–y",
                readIntervalFormats(prodJsonDir, "de", "gregorian")
                        .getAsJsonObject("y")
                        .get("y")
                        .getAsString());
        assertEquals(
                "y–y",
                readIntervalFormats(prodJsonDir, "de-AT", "gregorian")
                        .getAsJsonObject("y")
                        .get("y")
                        .getAsString());

        // nl buddhist keeps approved root generic H/H, while nl generic (unconfirmed) omits it;
        // nl-BE buddhist keeps its generic override "H–H" (not shadowed by nl).
        assertNull(readIntervalFormats(prodJsonDir, "nl", "generic").get("H"));
        assertNotNull(readIntervalFormats(prodJsonDir, "nl", "buddhist").get("H"));
        assertEquals(
                "H–H",
                readIntervalFormats(prodJsonDir, "nl-BE", "buddhist")
                        .getAsJsonObject("H")
                        .get("H")
                        .getAsString());

        JsonObject agqGregorian = readIntervalFormats(prodJsonDir, "agq", "gregorian");
        assertNotNull(agqGregorian.get("intervalFormatFallback"));
        assertNull(agqGregorian.get("y"));
    }

    @Test
    void testJsonOutputMatchesBetweenRawAndProductionRealLocales(@TempDir Path tempDir)
            throws Exception {
        Path rawCommon = createSkeletonCommonDir(tempDir.resolve("raw"));
        String[] locales = {"root", "de", "es", "es_419", "fr", "nl", "agq"};
        Path realMainDir = Path.of(CLDRPaths.MAIN_DIRECTORY);
        for (String locale : locales) {
            Files.copy(
                    realMainDir.resolve(locale + ".xml"),
                    rawCommon.resolve("main").resolve(locale + ".xml"));
        }

        Path prodCommon = tempDir.resolve("prod").resolve("common");
        GenerateProductionData.main(
                new String[] {"-s", rawCommon.toString(), "-d", prodCommon.toString()});

        copySupportDirsForJson(rawCommon);
        copySupportDirsForJson(prodCommon);

        Path rawJsonDir = tempDir.resolve("json-raw");
        Path prodJsonDir = tempDir.resolve("json-prod");
        runJsonConverter(rawCommon, rawJsonDir);
        runJsonConverter(prodCommon, prodJsonDir);

        // Data-independent invariant: raw and production XML produce identical intervalFormats JSON
        // across all locales and calendars.
        for (String bcp47Tag : List.of("und", "de", "es", "es-419", "fr", "nl", "agq")) {
            for (String cal :
                    List.of(
                            "gregorian",
                            "generic",
                            "buddhist",
                            "chinese",
                            "dangi",
                            "islamic-civil")) {
                assertEquals(
                        readIntervalFormats(rawJsonDir, bcp47Tag, cal),
                        readIntervalFormats(prodJsonDir, bcp47Tag, cal),
                        "JSON intervalFormats differ between raw and production for "
                                + bcp47Tag
                                + " / "
                                + cal);
            }
        }
    }

    private static void runJsonConverter(Path commonDir, Path outDir) throws Exception {
        Ldml2JsonConverter converter =
                new Ldml2JsonConverter(
                        commonDir + "/",
                        outDir.toString(),
                        "main",
                        false,
                        true,
                        "optional",
                        ".*",
                        true,
                        null,
                        "0.0.0",
                        true,
                        true,
                        false,
                        false,
                        true,
                        Optional.empty());
        converter.processDirectory("main", DraftStatus.contributed);
    }

    private static JsonObject readIntervalFormats(Path jsonRoot, String localeTag, String cal)
            throws IOException {
        String pkg =
                switch (cal) {
                    case "gregorian", "generic" -> "cldr-dates-full";
                    case "islamic-civil" -> "cldr-cal-islamic-full";
                    default -> "cldr-cal-" + cal + "-full";
                };
        Path file =
                jsonRoot.resolve(pkg)
                        .resolve("main")
                        .resolve(localeTag)
                        .resolve("ca-" + cal + ".json");
        JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
        return parsed.getAsJsonObject()
                .getAsJsonObject("main")
                .getAsJsonObject(localeTag)
                .getAsJsonObject("dates")
                .getAsJsonObject("calendars")
                .getAsJsonObject(cal)
                .getAsJsonObject("dateTimeFormats")
                .getAsJsonObject("intervalFormats");
    }
}
