package org.unicode.cldr.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ibm.icu.impl.Relation;
import com.ibm.icu.text.PluralRules;
import com.ibm.icu.util.ULocale;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.unicode.cldr.util.SupplementalCalendarData.CalendarData;
import org.unicode.cldr.util.SupplementalDataInfo.ApprovalRequirementMatcher;
import org.unicode.cldr.util.SupplementalDataInfo.ParentLocaleComponent;

public class TestSupplementalDataInfo {
    @Test
    void TestApprovalRequirementMatcher() {
        {
            ApprovalRequirementMatcher arm =
                    new ApprovalRequirementMatcher(
                            "//supplementalData/coverageLevels/approvalRequirements/approvalRequirement[@votes=\"=HIGH_BAR\"][@locales=\"ssy hy\"][@paths=\"//ldml/identity\"]");
            assertNotNull(arm);
            assertEquals(VoteResolver.HIGH_BAR, arm.getRequiredVotes());
        }
        {
            ApprovalRequirementMatcher arm =
                    new ApprovalRequirementMatcher(
                            "//supplementalData/coverageLevels/approvalRequirements/approvalRequirement[@votes=\"=LOWER_BAR\"][@locales=\"ssy hy\"][@paths=\"//ldml/identity\"]");
            assertNotNull(arm);
            assertEquals(VoteResolver.LOWER_BAR, arm.getRequiredVotes());
        }
        {
            ApprovalRequirementMatcher arm =
                    new ApprovalRequirementMatcher(
                            "//supplementalData/coverageLevels/approvalRequirements/approvalRequirement[@votes=\"=tc\"][@locales=\"ssy hy\"][@paths=\"//ldml/identity\"]");
            assertNotNull(arm);
            assertEquals(
                    VoteResolver.Level.tc.getVotes(Organization.unaffiliated),
                    arm.getRequiredVotes());
        }
        {
            ApprovalRequirementMatcher arm =
                    new ApprovalRequirementMatcher(
                            "//supplementalData/coverageLevels/approvalRequirements/approvalRequirement[@votes=\"3\"][@locales=\"ssy hy\"][@paths=\"//ldml/identity\"]");
            assertNotNull(arm);
            assertEquals(3, arm.getRequiredVotes());
        }
    }

    @Test
    void TestArabicPlurals() {
        final SupplementalDataInfo sdi = CLDRConfig.getInstance().getSupplementalDataInfo();
        PluralRules arrules =
                sdi.getPluralRules(ULocale.forLanguageTag("ar"), PluralRules.PluralType.CARDINAL);
        assertNotNull(arrules, "ar rules");
        assertTrue(arrules.getKeywords().contains("two"), "ar did not have two");
        assertEquals(2.0, arrules.getUniqueKeywordValue("two"), "ar unique value for 'two'");
    }

    @Test
    void TestMaltesePlurals() {
        final SupplementalDataInfo sdi = CLDRConfig.getInstance().getSupplementalDataInfo();
        PluralRules mtrules =
                sdi.getPluralRules(ULocale.forLanguageTag("mt"), PluralRules.PluralType.CARDINAL);
        assertNotNull(mtrules, "mt rules");
        assertTrue(mtrules.getKeywords().contains("two"), "mt did not have two");
        assertEquals(2.0, mtrules.getUniqueKeywordValue("two"), "mt unique value for 'two'");
    }

    @Test
    void TestParentLocales() {
        final SupplementalDataInfo sdi = CLDRConfig.getInstance().getSupplementalDataInfo();
        String[][] tests = {
            {"main", "zh_Hant_MO", "zh_Hant_HK", "zh_Hant", "root"},
            {"main", "ru_Cyrl_RU", "ru_Cyrl", "ru", "root"},
            {"main", "ru_Latn_RU", "ru_Latn", "root"},
            {"main", "sr_Cyrl_ME", "sr_Cyrl", "sr", "root"},
            {"main", "hi_Latn", "en_IN", "en_001", "en", "root"},
            {"plurals", "ru_Cyrl_RU", "ru_Cyrl", "ru", "root"},
            {"plurals", "ru_Latn_RU", "ru_Latn", "ru", "root"},
            {"plurals", "zh_Hant_MO", "zh_Hant", "zh", "root"},
            {"collations", "sr_Cyrl_ME", "sr_Cyrl", "sr", "root"},
        };
        for (String[] test : tests) {
            ParentLocaleComponent component = ParentLocaleComponent.fromString(test[0]);
            String child = test[1];
            for (int i = 2; i < test.length; ++i) {
                final String expected = test[i];
                String parent = LocaleIDParser.getParent(child, component);
                assertEquals(expected, parent, component + "/" + child);
                child = parent;
            }
        }
    }

    @Test
    void TestCalendarData() {
        final SupplementalDataInfo sdi = CLDRConfig.getInstance().getSupplementalDataInfo();

        SupplementalCalendarData cal = sdi.getCalendarData();

        assertNotNull(cal);

        // dumpCalendarData(cal);
        assertNotNull(cal.get("gregorian"));
        assertNotNull(cal.get("japanese"));
        assertEquals("solar", cal.get("gregorian").getSystemType());
        assertEquals("1868-10-23", cal.get("japanese").get(232).getStart());

        // Check era code lengths
        for (final String calType : cal) {
            final CalendarData c = cal.get(calType);
            for (final Integer n : c) {
                if (c.get(n).getCode() != null) {
                    assertTrue(
                            c.get(n).getCode().length() <= 8,
                            () -> "code " + c.get(n).getCode() + " > 8");
                }
            }
        }

        // moved from TestExampleGenerator.TestEraMap
        Relation<String, String> keyToSubtypes = SupplementalDataInfo.getInstance().getBcp47Keys();
        Set<String> calendars = keyToSubtypes.get("ca"); // gets calendar codes
        Map<String, String> codeToType =
                new HashMap<>() {
                    { // calendars where code != type
                        put("gregory", "gregorian");
                        put("iso8601", "gregorian");
                        put("ethioaa", "ethiopic-amete-alem");
                        put("islamic-civil", "islamic");
                        put("islamic-rgsa", "islamic");
                        put("islamic-tbla", "islamic");
                        put("islamic-umalqura", "islamic");
                        put("islamicc", "islamic");
                    }
                };
        for (String id : calendars) {
            if (codeToType.containsKey(id)) {
                id = codeToType.get(id);
            }
            final String calId = id;
            assertNotNull(
                    cal.get(calId),
                    () -> "calendar supplemental data missing calendar type \"" + calId + "\"");
        }
    }

    // private void dumpCalendarData(SupplementalCalendarData cal) {
    //     for(final String calType : cal) {
    //         System.out.println("Calendar: " + calType);
    //         final CalendarData c = cal.get(calType);
    //         assertNotNull(c, calType);
    //         System.out.println("  system : " + c.getSystemType());
    //         System.out.println("  inherit: " + c.getInheritEras());
    //         for (final Integer n : c) {
    //             System.out.println("* " + n);
    //             final EraData e = c.get(n);
    //             System.out.println("   " + e);
    //         }
    //     }
    // }

    @Test
    void testBcp47SkipTypes() {
        final SupplementalDataInfo sdi = CLDRConfig.getInstance().getSupplementalDataInfo();
        final Set<String> SKIP_TYPES = sdi.getBcp47SkipTypes();
        final Set<String> badSkipTypes =
                SKIP_TYPES.stream()
                        .filter(
                                str -> {
                                    return (!str.matches("^[A-Z_]+$"));
                                })
                        .collect(Collectors.toSet());
        assertTrue(
                badSkipTypes.isEmpty(),
                () -> "getBcp47SkipTypes() has unexpected content:" + badSkipTypes.toString());
    }

    @ParameterizedTest
    @CsvSource({
        "zh, cmn", // zh -> cmn (encompassed)
        "syr, cld", // syr -> cld
        "csw, null", // not a macro
        "zh-CN, null", // not a language
    })
    void testGetEncompassedLanguage(final String macro, String expected) {
        final SupplementalDataInfo sdi = CLDRConfig.getInstance().getSupplementalDataInfo();
        final String actual = sdi.getEncompassedMacrolanguage(macro);
        if (expected.equals("null")) {
            assertNull(actual);
        } else {
            assertEquals(expected, actual);
        }
    }
}
