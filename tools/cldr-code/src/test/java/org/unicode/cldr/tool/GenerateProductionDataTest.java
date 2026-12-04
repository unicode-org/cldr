package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.unicode.cldr.util.CLDRFile;
import org.unicode.cldr.util.CLDRFile.DraftStatus;
import org.unicode.cldr.util.CLDRPaths;
import org.unicode.cldr.util.CldrUtility;
import org.unicode.cldr.util.DtdType;
import org.unicode.cldr.util.Factory;
import org.unicode.cldr.util.XMLSource;

class GenerateProductionDataTest {

    private static final String GREGORIAN_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"gregorian\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";
    private static final String GREGORIAN_Y_Y_VARIANT =
            "//ldml/dates/calendars/calendar[@type=\"gregorian\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"][@alt=\"variant\"]";
    private static final String GREGORIAN_D_D =
            "//ldml/dates/calendars/calendar[@type=\"gregorian\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"d\"]/greatestDifference[@id=\"d\"]";
    private static final String GENERIC_H_H =
            "//ldml/dates/calendars/calendar[@type=\"generic\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"H\"]/greatestDifference[@id=\"H\"]";
    private static final String GENERIC_D_D =
            "//ldml/dates/calendars/calendar[@type=\"generic\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"d\"]/greatestDifference[@id=\"d\"]";
    private static final String BUDDHIST_H_H =
            "//ldml/dates/calendars/calendar[@type=\"buddhist\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"H\"]/greatestDifference[@id=\"H\"]";
    private static final String BUDDHIST_D_D =
            "//ldml/dates/calendars/calendar[@type=\"buddhist\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"d\"]/greatestDifference[@id=\"d\"]";
    private static final String ISLAMIC_H_H =
            "//ldml/dates/calendars/calendar[@type=\"islamic\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"H\"]/greatestDifference[@id=\"H\"]";
    private static final String ISLAMIC_CIVIL_H_H =
            "//ldml/dates/calendars/calendar[@type=\"islamic-civil\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"H\"]/greatestDifference[@id=\"H\"]";
    private static final String CHINESE_BH_H =
            "//ldml/dates/calendars/calendar[@type=\"chinese\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"Bh\"]/greatestDifference[@id=\"h\"]";
    private static final String CHINESE_Y_Y =
            "//ldml/dates/calendars/calendar[@type=\"chinese\"]/dateTimeFormats/intervalFormats/intervalFormatItem[@id=\"y\"]/greatestDifference[@id=\"y\"]";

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
        Path realDtdDir = Path.of(CLDRPaths.COMMON_DIRECTORY, "dtd");
        try (var stream = Files.list(realDtdDir)) {
            for (Path dtdFile : stream.toList()) {
                if (Files.isRegularFile(dtdFile)) {
                    Files.copy(dtdFile, commonDir.resolve("dtd").resolve(dtdFile.getFileName()));
                }
            }
        }
        return commonDir;
    }

    private static void copyRealMainLocales(Path destMainDir, String... locales)
            throws IOException {
        Path realMainDir = Path.of(CLDRPaths.MAIN_DIRECTORY);
        for (String locale : locales) {
            Files.copy(realMainDir.resolve(locale + ".xml"), destMainDir.resolve(locale + ".xml"));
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
    void testMaterializationAndDeduplicationSynthetic(@TempDir Path tempDir) throws IOException {
        Path srcCommon = createSkeletonCommonDir(tempDir.resolve("src"));
        Path dstCommon = tempDir.resolve("dst").resolve("common");
        Path srcMain = srcCommon.resolve("main");
        copyRealMainLocales(srcMain, "root");

        // es & es_419: both have approved ↑↑↑ on gregorian y/y -> es materializes, es_419
        // deduplicates.
        writeLdml(
                srcMain,
                "es",
                "<language type=\"es\"/>",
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
                srcMain,
                "es_419",
                "<language type=\"es\"/><territory type=\"419\"/>",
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

        // nl: generic H/H (contributed) & d/d (approved) materialize with original draft;
        // buddhist, islamic, and multi-hop islamic-civil H/H (contributed) deduplicate to generic.
        writeLdml(
                srcMain,
                "nl",
                "<language type=\"nl\"/>",
                """
                <calendar type="buddhist">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="d">
                                <greatestDifference id="d" draft="contributed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H" draft="contributed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="generic">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="d">
                                <greatestDifference id="d">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H" draft="contributed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="islamic">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H" draft="contributed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                <calendar type="islamic-civil">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H" draft="contributed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);

        // fr: chinese Bh/h has draft="unconfirmed" ↑↑↑ -> materialized with draft="unconfirmed";
        // chinese y/y is absent -> remains absent.
        // Also tests parent ∅∅∅ (NO_INHERITANCE_MARKER) on gregorian d/d with child ↑↑↑.
        writeLdml(
                srcMain,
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
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="d">
                                <greatestDifference id="d">∅∅∅</greatestDifference>
                            </intervalFormatItem>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y" draft="unconfirmed">y – y</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        // fr_CA: gregorian d/d is ↑↑↑ over parent ∅∅∅ -> NOT materialized;
        // gregorian y/y is approved ↑↑↑ over weaker-draft DIFFERENT parent "y – y" -> NOT
        // materialized to root's "y–y" (would break unconfirmed resolution).
        writeLdml(
                srcMain,
                "fr_CA",
                "<language type=\"fr\"/><territory type=\"CA\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="d">
                                <greatestDifference id="d">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);

        // 3-level chain: en (approved ↑↑↑) -> en_001 (unconfirmed ↑↑↑) -> en_GB (approved ↑↑↑).
        // en materializes; both en_001 and en_GB deduplicate against en!
        writeLdml(
                srcMain,
                "en",
                "<language type=\"en\"/>",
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
                srcMain,
                "en_001",
                "<language type=\"en\"/><territory type=\"001\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y" draft="unconfirmed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);
        writeLdml(
                srcMain,
                "en_GB",
                "<language type=\"en\"/><territory type=\"GB\"/>",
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
        // en_CA: alt="variant" with ↑↑↑ must NOT deduplicate across Reason.removedAttribute!
        writeLdml(
                srcMain,
                "en_CA",
                "<language type=\"en\"/><territory type=\"CA\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y" alt="variant">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);

        // agq: no intervalFormatItem entries -> remains absent.
        writeLdml(srcMain, "agq", "<language type=\"agq\"/>", "");

        GenerateProductionData.main(
                new String[] {"-s", srcCommon.toString(), "-d", dstCommon.toString()});

        Factory dstFactory = Factory.make(dstCommon.resolve("main").toString(), ".*");
        CLDRFile rootFile = dstFactory.make("root", false);
        String rootGregorianY = rootFile.getStringValue(GREGORIAN_Y_Y);
        String rootGenericH = rootFile.getStringValue(GENERIC_H_H);
        String rootGenericD = rootFile.getStringValue(GENERIC_D_D);
        String rootChineseBhH = rootFile.getStringValue(CHINESE_BH_H);

        // es / es_419
        assertEquals(rootGregorianY, dstFactory.make("es", false).getStringValue(GREGORIAN_Y_Y));
        assertEquals(
                DraftStatus.approved,
                DraftStatus.forXpath(dstFactory.make("es", false).getFullXPath(GREGORIAN_Y_Y)));
        assertNull(dstFactory.make("es_419", false).getStringValue(GREGORIAN_Y_Y));
        assertEquals("es", dstFactory.make("es_419", true).getSourceLocaleID(GREGORIAN_Y_Y, null));

        // nl: generic materialized with draft preserved; buddhist/islamic/islamic-civil
        // deduplicated.
        CLDRFile nlUnresolved = dstFactory.make("nl", false);
        CLDRFile nlResolved = dstFactory.make("nl", true);
        assertEquals(rootGenericH, nlUnresolved.getStringValue(GENERIC_H_H));
        assertEquals(
                DraftStatus.contributed,
                DraftStatus.forXpath(nlUnresolved.getFullXPath(GENERIC_H_H)));
        assertEquals(rootGenericD, nlUnresolved.getStringValue(GENERIC_D_D));
        assertEquals(
                DraftStatus.approved, DraftStatus.forXpath(nlUnresolved.getFullXPath(GENERIC_D_D)));
        assertNull(nlUnresolved.getStringValue(BUDDHIST_H_H));
        assertNull(nlUnresolved.getStringValue(BUDDHIST_D_D));
        assertNull(nlUnresolved.getStringValue(ISLAMIC_H_H));
        assertNull(nlUnresolved.getStringValue(ISLAMIC_CIVIL_H_H));
        assertEquals("nl", nlResolved.getSourceLocaleID(BUDDHIST_H_H, null));
        assertEquals("nl", nlResolved.getSourceLocaleID(ISLAMIC_CIVIL_H_H, null));

        // fr & fr_CA
        CLDRFile frUnresolved = dstFactory.make("fr", false);
        assertEquals(rootChineseBhH, frUnresolved.getStringValue(CHINESE_BH_H));
        assertEquals(
                DraftStatus.unconfirmed,
                DraftStatus.forXpath(frUnresolved.getFullXPath(CHINESE_BH_H)));
        assertNull(frUnresolved.getStringValue(CHINESE_Y_Y));
        assertNull(dstFactory.make("fr_CA", false).getStringValue(GREGORIAN_D_D));
        assertNull(dstFactory.make("fr_CA", false).getStringValue(GREGORIAN_Y_Y));
        assertEquals("y – y", dstFactory.make("fr_CA", true).getStringValue(GREGORIAN_Y_Y));

        // 3-level chain: en -> en_001 -> en_GB
        assertEquals(rootGregorianY, dstFactory.make("en", false).getStringValue(GREGORIAN_Y_Y));
        assertNull(dstFactory.make("en_001", false).getStringValue(GREGORIAN_Y_Y));
        assertNull(dstFactory.make("en_GB", false).getStringValue(GREGORIAN_Y_Y));
        assertEquals(
                "en",
                dstFactory
                        .make("en_GB", true, DraftStatus.approved)
                        .getSourceLocaleID(GREGORIAN_Y_Y, null));

        // en_CA alt="variant": preserved, NOT stripped across Reason.removedAttribute.
        CLDRFile enCaUnresolved = dstFactory.make("en_CA", false);
        assertEquals(rootGregorianY, enCaUnresolved.getStringValue(GREGORIAN_Y_Y_VARIANT));

        // agq: absent stays absent.
        assertNull(dstFactory.make("agq", false).getStringValue(GREGORIAN_Y_Y));
    }

    @Test
    void testDraftPrecedenceAndAntiShadowingEdgeCases(@TempDir Path tempDir) throws IOException {
        Path srcCommon = createSkeletonCommonDir(tempDir.resolve("src"));
        Path dstCommon = tempDir.resolve("dst").resolve("common");
        Path srcMain = srcCommon.resolve("main");
        copyRealMainLocales(srcMain, "root");

        CLDRFile srcRoot = Factory.make(srcMain.toString(), ".*").make("root", false);
        String rootGregorianY = srcRoot.getStringValue(GREGORIAN_Y_Y);
        String rootGregorianD = srcRoot.getStringValue(GREGORIAN_D_D);
        String rootGenericH = srcRoot.getStringValue(GENERIC_H_H);

        // 1. Parent de has draft="unconfirmed" ↑↑↑; child de_AT has approved ↑↑↑.
        // 2. Parent de also has explicit draft="unconfirmed" equal to root on d/d; de_AT has
        //    approved ↑↑↑ on d/d. In both cases de_AT must materialize its approved copy.
        writeLdml(
                srcMain,
                "de",
                "<language type=\"de\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="d">
                                <greatestDifference id="d" draft="unconfirmed">%s</greatestDifference>
                            </intervalFormatItem>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y" draft="unconfirmed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """
                        .formatted(rootGregorianD));
        writeLdml(
                srcMain,
                "de_AT",
                "<language type=\"de\"/><territory type=\"AT\"/>",
                """
                <calendar type="gregorian">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="d">
                                <greatestDifference id="d">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                            <intervalFormatItem id="y">
                                <greatestDifference id="y">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
                """);

        // 3. Parent nl has approved ↑↑↑ on buddhist H/H and unconfirmed ↑↑↑ on generic H/H,
        //    so nl materializes buddhist H/H as approved. Child nl_BE overrides generic H/H =
        //    "H–H" (approved) while also carrying a weaker draft="unconfirmed" ↑↑↑ on buddhist
        //    H/H. Anti-shadowing must emit buddhist H/H = "H–H" with approved status (clearing the
        //    stale draft="unconfirmed") so nl's materialized buddhist entry does not shadow nl_BE's
        //    generic override even under contributed filtering!
        writeLdml(
                srcMain,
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
                srcMain,
                "nl_BE",
                "<language type=\"nl\"/><territory type=\"BE\"/>",
                """
                <calendar type="buddhist">
                    <dateTimeFormats>
                        <intervalFormats>
                            <intervalFormatItem id="H">
                                <greatestDifference id="H" draft="unconfirmed">↑↑↑</greatestDifference>
                            </intervalFormatItem>
                        </intervalFormats>
                    </dateTimeFormats>
                </calendar>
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

        GenerateProductionData.main(
                new String[] {"-s", srcCommon.toString(), "-d", dstCommon.toString()});

        Factory dstFactory = Factory.make(dstCommon.resolve("main").toString(), ".*");

        // de & de_AT (both ↑↑↑ and explicit weaker-draft parent)
        CLDRFile deAtUnresolved = dstFactory.make("de_AT", false);
        assertEquals(rootGregorianY, deAtUnresolved.getStringValue(GREGORIAN_Y_Y));
        assertEquals(
                DraftStatus.approved,
                DraftStatus.forXpath(deAtUnresolved.getFullXPath(GREGORIAN_Y_Y)));
        assertEquals(rootGregorianD, deAtUnresolved.getStringValue(GREGORIAN_D_D));
        assertEquals(
                DraftStatus.approved,
                DraftStatus.forXpath(deAtUnresolved.getFullXPath(GREGORIAN_D_D)));
        CLDRFile deAtContributed = dstFactory.make("de_AT", true, DraftStatus.contributed);
        assertEquals("de_AT", deAtContributed.getSourceLocaleID(GREGORIAN_Y_Y, null));
        assertEquals("de_AT", deAtContributed.getSourceLocaleID(GREGORIAN_D_D, null));

        // nl: buddhist keeps its approved copy; generic stays unconfirmed.
        CLDRFile nlUnresolved = dstFactory.make("nl", false);
        assertEquals(rootGenericH, nlUnresolved.getStringValue(GENERIC_H_H));
        assertEquals(
                DraftStatus.unconfirmed,
                DraftStatus.forXpath(nlUnresolved.getFullXPath(GENERIC_H_H)));
        assertEquals(rootGenericH, nlUnresolved.getStringValue(BUDDHIST_H_H));
        assertEquals(
                DraftStatus.approved,
                DraftStatus.forXpath(nlUnresolved.getFullXPath(BUDDHIST_H_H)));
        CLDRFile nlContributed = dstFactory.make("nl", true, DraftStatus.contributed);
        assertEquals("nl", nlContributed.getSourceLocaleID(BUDDHIST_H_H, null));
        assertEquals(XMLSource.ROOT_ID, nlContributed.getSourceLocaleID(GENERIC_H_H, null));

        // nl_BE: anti-shadowing preserves "H–H" on buddhist H/H with approved status (not stale
        // draft="unconfirmed") instead of inheriting nl's materialized rootGenericH.
        CLDRFile nlBeUnresolved = dstFactory.make("nl_BE", false);
        assertEquals("H–H", nlBeUnresolved.getStringValue(BUDDHIST_H_H));
        assertEquals(
                DraftStatus.approved,
                DraftStatus.forXpath(nlBeUnresolved.getFullXPath(BUDDHIST_H_H)));
        CLDRFile nlBeResolved = dstFactory.make("nl_BE", true);
        assertEquals("H–H", nlBeResolved.getStringValue(BUDDHIST_H_H));
        assertEquals("nl_BE", nlBeResolved.getSourceLocaleID(BUDDHIST_H_H, null));
        CLDRFile nlBeContributed = dstFactory.make("nl_BE", true, DraftStatus.contributed);
        assertEquals("H–H", nlBeContributed.getStringValue(BUDDHIST_H_H));
        assertEquals("nl_BE", nlBeContributed.getSourceLocaleID(BUDDHIST_H_H, null));
    }

    @Test
    void testAddRootFalseDoesNotMaterialize(@TempDir Path tempDir) throws IOException {
        Path srcCommon = createSkeletonCommonDir(tempDir.resolve("src"));
        Path dstCommon = tempDir.resolve("dst").resolve("common");
        Path srcMain = srcCommon.resolve("main");
        copyRealMainLocales(srcMain, "root");
        writeLdml(
                srcMain,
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

        GenerateProductionData.main(
                new String[] {
                    "-s", srcCommon.toString(), "-d", dstCommon.toString(), "-r", "false"
                });

        Factory dstFactory = Factory.make(dstCommon.resolve("main").toString(), ".*");
        assertNull(dstFactory.make("de", false).getStringValue(GREGORIAN_Y_Y));
    }

    @Test
    void testRealLocalesResolvedEquivalence(@TempDir Path tempDir) throws IOException {
        Path srcCommon = createSkeletonCommonDir(tempDir.resolve("src"));
        Path dstCommon = tempDir.resolve("dst").resolve("common");
        String[] locales = {"root", "de", "es", "es_419", "fr", "nl", "agq"};
        copyRealMainLocales(srcCommon.resolve("main"), locales);

        GenerateProductionData.main(
                new String[] {"-s", srcCommon.toString(), "-d", dstCommon.toString()});

        Factory srcFactory = Factory.make(srcCommon.resolve("main").toString(), ".*");
        Factory dstFactory = Factory.make(dstCommon.resolve("main").toString(), ".*");

        for (String locale : locales) {
            CLDRFile dstUnresolved = dstFactory.make(locale, false);
            for (String xpath : dstUnresolved) {
                if (xpath.contains("/intervalFormatItem[")) {
                    String val = dstUnresolved.getStringValue(xpath);
                    assertNotNull(val, "Null value in " + locale + " for " + xpath);
                    assertNotEquals(
                            CldrUtility.INHERITANCE_MARKER,
                            val,
                            "Unresolved ↑↑↑ remaining in " + locale + " for " + xpath);
                }
            }
            CLDRFile srcResolved = srcFactory.make(locale, true);
            CLDRFile dstResolved = dstFactory.make(locale, true);
            Set<String> allPaths = new TreeSet<>();
            srcResolved.forEach(
                    p -> {
                        if (p.contains("/intervalFormatItem[")) allPaths.add(p);
                    });
            dstResolved.forEach(
                    p -> {
                        if (p.contains("/intervalFormatItem[")) allPaths.add(p);
                    });
            for (String xpath : allPaths) {
                assertEquals(
                        srcResolved.getStringValue(xpath),
                        dstResolved.getStringValue(xpath),
                        "Resolved mismatch in " + locale + " for " + xpath);
            }
        }
    }
}
