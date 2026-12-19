package org.unicode.cldr.tool;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.ibm.icu.impl.LocaleIDParser;
import com.ibm.icu.impl.Row.R2;
import com.ibm.icu.util.ULocale;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.unicode.cldr.draft.XLikelySubtags;
import org.unicode.cldr.test.SubmissionLocales;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.CLDRFile;
import org.unicode.cldr.util.CLDRLocale;
import org.unicode.cldr.util.CLDRTool;
import org.unicode.cldr.util.CalculatedCoverageLevels;
import org.unicode.cldr.util.LanguageTagCanonicalizer;
import org.unicode.cldr.util.NameGetter;
import org.unicode.cldr.util.SpecialLocales;
import org.unicode.cldr.util.StandardCodes;
import org.unicode.cldr.util.SupplementalDataInfo;

@CLDRTool(
        alias = "check-locale-status",
        description = "check the status of one or more locale codes")
public class CheckLocaleStatus {
    private final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    enum Mode {
        tsv,
        json
    };

    Mode mode = Mode.tsv;

    /** Gathered data for a locale */
    public static final class LocaleInfo {
        /** original name given as input * */
        public final String original;

        LocaleInfo(String s) {
            this.original = s;
        }

        /** CLDR's locale name */
        public String cldrLocale;

        /** Maximized locale */
        public String maximalLocale;

        /** note on the locale id */
        public String localeNote;

        /** tree where data is found */
        public String haveData;

        /** bcp47 id */
        public String bcp47;

        /** Name, in English */
        public String englishName;

        public String autonym;

        /** CLDR coverage goal */
        public String coverage;

        /** TC or not, or org list */
        public String purview;

        /** orgs responsible */
        public List<String> orgs;
    }

    static void usage() {
        throw new RuntimeException(
                "Usage: " + CheckLocaleStatus.class.getSimpleName() + " [ --json ] locale code...");
    }

    public static void main(String args[]) {
        CheckLocaleStatus c = new CheckLocaleStatus();
        final Set<String> locs = new TreeSet<>();
        for (final String a : args) {
            if (a.equals("--json")) {
                c.mode = Mode.json;
            } else {
                locs.add(a);
            }
        }
        if (locs.isEmpty()) {
            usage();
        }

        c.write(c.analyze(locs));
    }

    private void write(Map<String, LocaleInfo> analyze) {
        if (mode == Mode.json) {
            System.out.println(gson.toJson(analyze.values().toArray()));
        } else {
            writeHeader();
            analyze.entrySet().forEach(e -> writeEntry(e));
            writeFooter();
        }
    }

    private void writeFooter() {
        switch (mode) {
            case tsv:
                break;
            default:
                throw new IllegalArgumentException(mode.name());
        }
    }

    private void writeEntry(Entry<String, LocaleInfo> e) {
        final LocaleInfo info = e.getValue();
        switch (mode) {
            case tsv:
                final String orgList =
                        (info.orgs == null)
                                ? ""
                                : ": " + info.orgs.stream().collect(Collectors.joining(", "));
                System.out.println(
                        notNullStr(info.original)
                                + "\t"
                                + notNullStr(info.cldrLocale)
                                + "\t"
                                + notNullStr(info.bcp47)
                                + "\t"
                                + notNullStr(info.englishName)
                                + "\t"
                                + notNullStr(info.autonym)
                                + "\t"
                                + notNullStr(info.haveData)
                                + "\t"
                                + notNullStr(info.coverage)
                                + "\t"
                                + notNullStr(info.purview)
                                + orgList
                                + "\t"
                                + notNullStr(info.localeNote));
                break;
            default:
                throw new IllegalArgumentException(mode.name());
        }
    }

    private static String notNullStr(String s) {
        if (s == null || s.isBlank()) return "-";
        return s;
    }

    private void writeHeader() {
        switch (mode) {
            case tsv:
                System.out.println(
                        "ORIGINAL\t"
                                + "CLDR\t"
                                + "BCP47\t"
                                + "English\t"
                                + "Autonym\t"
                                + "CLDRData\t"
                                + "CLDRCoverage\t"
                                + "CLDRPurview\t"
                                + "LocaleNote");
                break;
            default:
                throw new IllegalArgumentException(mode.name());
        }
    }

    public Map<String, LocaleInfo> analyze(Set<String> locs) {
        Map<String, LocaleInfo> out = new TreeMap<>();
        for (final String l : locs) {
            out.put(l, analyze(l));
        }
        return out;
    }

    final CLDRConfig config = CLDRConfig.getInstance();
    final SupplementalDataInfo sdi = config.getSupplementalDataInfo();
    final NameGetter nameGetter = new NameGetter(config.getEnglish());
    final CalculatedCoverageLevels ccl = CalculatedCoverageLevels.getInstance();

    private LocaleInfo analyze(String l) {
        LocaleInfo info = new LocaleInfo(l);

        analyzeCldrLocale(info);
        analyzeDataLocation(info);

        return info;
    }

    LanguageTagCanonicalizer canonicalizer = new LanguageTagCanonicalizer();

    /** Analyze whether there's data or not */
    private void analyzeCldrLocale(LocaleInfo info) {
        // first, canonicalize
        String check = canonicalizer.transform(info.original);
        Map<String, R2<List<String>, String>> languageAliases =
                sdi.getLocaleAliasInfo().get("language");
        if (config.getCommonSeedExemplarsFactory().getAvailable().contains(check)) {
            // short cut: original locale id works
            info.cldrLocale = check;
        } else {
            final String fromLsr =
                    XLikelySubtags.LSR.from(ULocale.forLanguageTag(check)).toString();
            if (!(fromLsr == null) && !fromLsr.equals(info.original) && !fromLsr.isBlank()) {
                info.localeNote = "aliased";

                info.cldrLocale = fromLsr;
            } else {
                info.localeNote = "not found";
            }
        }
        final LocaleIDParser updateParser = new LocaleIDParser(check);
        final String finalLanguage = updateParser.getLanguage();
        if (!check.equals(info.original) && info.localeNote == null) {
            // see if we can determine why this changed
            LocaleIDParser origParser = new LocaleIDParser(info.original, false);
            if (!origParser.getLanguage().equals(finalLanguage)) {
                // the language changed, let's see why.
                // example, cmn -> zh
                R2<List<String>, String> row = languageAliases.get(origParser.getLanguage());
                if (row != null) {
                    final String reason = row.get1();
                    if (reason != null) info.localeNote = reason;
                }
            }
        }
        if (info.localeNote == null) {
            // see if we are in an encompassed language
            String encompassed = sdi.getEncompassedMacrolanguage(finalLanguage);
            if (encompassed != null) {
                info.localeNote = "Encompassed: " + encompassed;
                try {
                    info.localeNote =
                            info.localeNote + " " + nameGetter.getNameFromIdentifier(encompassed);
                } catch (Throwable t) {
                    // ignored
                }
            }
        }
    }

    /** analyze which tree the CLDR data was found */
    private void analyzeDataLocation(LocaleInfo info) {
        if (info.cldrLocale != null && !info.cldrLocale.isBlank()) {
            if (config.getCldrFactory().getAvailable().contains(info.cldrLocale)) {
                info.haveData = "common";
            } else if (config.getCommonSeedExemplarsFactory()
                    .getAvailable()
                    .contains(info.cldrLocale)) {
                // double check
                info.haveData = "exemplars";
            }
            if (info.haveData != null) {
                try {
                    CLDRFile f =
                            config.getCommonSeedExemplarsFactory()
                                    .make(info.cldrLocale, true, false);
                    NameGetter autoGetter = new NameGetter(f);
                    info.autonym = autoGetter.getNameFromIdentifier(info.cldrLocale);
                } catch (Throwable t) {
                    // TODO CLDR-19940: NameGetter doesn't seem to have errors, but returns the code
                    // on error/missing.
                    info.autonym = "ERROR: " + t.getMessage();
                }
                if (info.autonym != null && info.autonym.equals(info.cldrLocale)) {
                    info.autonym = null;
                }
                info.coverage = ccl.getEffectiveCoverageLevel(info.cldrLocale).name().toLowerCase();
                if (info.coverage != null && info.coverage.equals("undetermined")) {
                    // not a helpful item
                    info.coverage = null;
                }
            }
            final CLDRLocale loc = CLDRLocale.getInstance(info.cldrLocale);
            info.bcp47 = loc.toLanguageTag();
            info.maximalLocale = loc.getMaximal().toLanguageTag();
            SpecialLocales.Type specialType = SpecialLocales.getType(loc);
            if (specialType != null) {
                info.purview = specialType.name();
            } else if (SubmissionLocales.isTcLocale(CLDRLocale.getInstance(info.cldrLocale))) {
                info.purview = "TC";
            } else {
                info.purview = "DDL";
                info.orgs =
                        StandardCodes.make().getOrganizationsForLocale(info.cldrLocale).stream()
                                .map(o -> o.getDisplayName())
                                .collect(Collectors.toList());
            }
            try {
                info.englishName = nameGetter.getNameFromIdentifier(info.cldrLocale);
            } catch (Throwable t) {
                // ignore, no english name.
            }
        } else {
            try {
                info.englishName = nameGetter.getNameFromIdentifier(info.original);
            } catch (Throwable t) {
                // ignore, no english name.
            }
        }
    }
}
