package org.unicode.cldr.tool;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.ImmutableSortedSet;
import com.google.common.collect.Multimap;
import com.google.common.collect.Sets;
import com.ibm.icu.util.ICUUncheckedIOException;
import com.ibm.icu.util.Output;
import com.ibm.icu.util.ULocale;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.unicode.cldr.tool.Option.Options;
import org.unicode.cldr.tool.Option.Params;
import org.unicode.cldr.util.AnnotationUtil;
import org.unicode.cldr.util.CLDRConfig;
import org.unicode.cldr.util.CLDRFile;
import org.unicode.cldr.util.CLDRPaths;
import org.unicode.cldr.util.CLDRTool;
import org.unicode.cldr.util.CalculatedCoverageLevels;
import org.unicode.cldr.util.CldrNumberingSystem;
import org.unicode.cldr.util.CldrUtility;
import org.unicode.cldr.util.DtdType;
import org.unicode.cldr.util.Factory;
import org.unicode.cldr.util.GlossonymConstructor;
import org.unicode.cldr.util.InternalCldrException;
import org.unicode.cldr.util.Level;
import org.unicode.cldr.util.LocaleIDParser;
import org.unicode.cldr.util.LocaleInheritanceInfo;
import org.unicode.cldr.util.LocaleNames;
import org.unicode.cldr.util.LogicalGrouping;
import org.unicode.cldr.util.ProgressTracker;
import org.unicode.cldr.util.SimpleFactory;
import org.unicode.cldr.util.SupplementalDataInfo;
import org.unicode.cldr.util.SupplementalDataInfo.ParentLocaleComponent;
import org.unicode.cldr.util.XMLSource;
import org.unicode.cldr.util.XPathParts;

@CLDRTool(
        alias = "production",
        description = "Produces the final output .xml for release",
        url = "https://cldr.unicode.org/tool/GenerateProductionData")
public class GenerateProductionData {
    private static boolean DEBUG = false;
    private static boolean VERBOSE = false;
    private static Matcher FILE_MATCH = null;

    private static String SOURCE_COMMON_DIR = null;
    private static String DEST_COMMON_DIR = null;

    private static boolean ADD_LOGICAL_GROUPS = false;
    private static boolean ADD_DATETIME = false;
    private static boolean ADD_SIDEWAYS = false;
    private static boolean ADD_ROOT = false;
    private static boolean MINIMIZE_PLURALS = false;
    private static boolean INCLUDE_COMPREHENSIVE = false;
    private static boolean KEEP_PRE_BASIC = false;
    private static boolean CONSTRAINED_RESTORATION = false;

    private static final Set<String> NON_XML =
            ImmutableSet.of("dtd", "pathCoverage", "properties", "testData", "uca");
    private static final Set<String> COPY_ANYWAY =
            ImmutableSet.of(
                    "casing",
                    "collation"); // don't want to "clean up", makes format difficult to use
    private static final SupplementalDataInfo SDI =
            CLDRConfig.getInstance().getSupplementalDataInfo();
    private static Map<String, String> skippedPreBasicLocales = new ConcurrentHashMap<>();
    private static boolean INCLUDE_EXEMPLAR_TREE = false;

    enum MyOptions {
        sourceDirectory(
                new Params()
                        .setHelp("source common directory")
                        .setDefault(CLDRPaths.COMMON_DIRECTORY)
                        .setMatch(".*")),
        destinationDirectory(
                new Params()
                        .setHelp("destination common directory")
                        .setDefault(CLDRPaths.STAGING_DIRECTORY + "production/common")
                        .setMatch(".*")),
        logicalGroups(new Params().setHelp("add path/values for logical groups").setBoolean(true)),
        time(new Params().setHelp("add path/values for stock date/time/datetime").setBoolean(true)),
        Sideways(new Params().setHelp("add path/values for sideways inheritance").setBoolean(true)),
        root(new Params().setHelp("add path/values for root and code-fallback").setBoolean(true)),
        minimizePlurals(
                new Params()
                        .setHelp(
                                "remove plural forms whose values are the same as the count=\"other\" form they fall back to")
                        .setBoolean(true)),
        constrainedRestoration(
                new Params()
                        .setHelp("only add inherited paths that were in original file")
                        .setBoolean(true)),
        includeComprehensive(
                new Params()
                        .setHelp(
                                "if true, modern level only (exclude comprehensive). false for all.")
                        .setBoolean(true)),
        keepPreBasic(
                new Params()
                        .setHelp(
                                "keep non-ICU locales below Basic coverage — otherwise they are skipped")
                        .setBoolean(false)),
        includeExemplarTree(
                new Params().setHelp("include the exemplar tree").setBoolean(false).setFlag('x')),
        verbose(new Params().setHelp("verbose debugging messages")),
        Debug(new Params().setHelp("debug")),
        fileMatch(new Params().setHelp("regex to match patterns").setMatch(".*")),
        delta(
                new Params()
                        .setHelp("delete files not present in this directory")
                        .setMatch(".*")
                        .setFlag('∂'));

        // BOILERPLATE TO COPY
        final Option option;

        MyOptions(Params params) {
            option = new Option(this, params);
        }

        private static final Options myOptions = new Options();

        static {
            for (MyOptions option : MyOptions.values()) {
                myOptions.add(option, option.option);
            }
        }

        private static void parse(String[] args) {
            myOptions.parse(MyOptions.values()[0], args, true);
        }
    }

    public static void main(String[] args) throws IOException {
        // TODO rbnf and segments don't have modern coverage; fix there.

        MyOptions.parse(args);
        SOURCE_COMMON_DIR = MyOptions.sourceDirectory.option.getValue();
        DEST_COMMON_DIR = MyOptions.destinationDirectory.option.getValue();

        // debugging
        VERBOSE = MyOptions.verbose.option.doesOccur();
        DEBUG = MyOptions.Debug.option.doesOccur();
        String fileMatch = MyOptions.fileMatch.option.getValue();
        FILE_MATCH = (fileMatch != null) ? Pattern.compile(fileMatch).matcher("") : null;
        skippedPreBasicLocales.clear();

        // controls for minimization
        ADD_LOGICAL_GROUPS = MyOptions.logicalGroups.option.getBooleanValue();
        ADD_DATETIME = MyOptions.time.option.getBooleanValue();
        ADD_SIDEWAYS = MyOptions.Sideways.option.getBooleanValue();
        ADD_ROOT = MyOptions.root.option.getBooleanValue();
        MINIMIZE_PLURALS = MyOptions.minimizePlurals.option.getBooleanValue();

        // constraints
        INCLUDE_COMPREHENSIVE = MyOptions.includeComprehensive.option.getBooleanValue();
        KEEP_PRE_BASIC = MyOptions.keepPreBasic.option.getBooleanValue();
        CONSTRAINED_RESTORATION = MyOptions.constrainedRestoration.option.getBooleanValue();
        INCLUDE_EXEMPLAR_TREE = MyOptions.includeExemplarTree.option.getBooleanValue();
        // get directories

        Map<File, File> specialDirectories = new TreeMap<>();
        Arrays.asList(DtdType.values())
                // .unordered()
                .forEach(
                        type -> {
                            boolean isLdmlDtdType = type == DtdType.ldml;

                            // bit of a hack, using the ldmlICU — otherwise unused! — to get the
                            // nonXML files.
                            Set<String> directories =
                                    (type == DtdType.ldmlICU) ? NON_XML : type.directories;

                            for (String dir : directories) {
                                File sourceDir = new File(SOURCE_COMMON_DIR, dir);
                                File destinationDir = new File(DEST_COMMON_DIR, dir);
                                Stats stats = new Stats();
                                copyFilesAndReturnIsEmpty(
                                        sourceDir, destinationDir, null, isLdmlDtdType, stats);
                                if (directoryIsSpecial(sourceDir.getAbsolutePath())) {
                                    specialDirectories.put(sourceDir, destinationDir);
                                }
                            }
                        });

        for (File source : specialDirectories.keySet()) {
            File dest = specialDirectories.get(source);
            doubleCheckSpecialPaths(source, dest);
        }
        if (!skippedPreBasicLocales.isEmpty()) {
            System.out.println(
                    "The following non-ICU pre-Basic locales were skipped: "
                            + skippedPreBasicLocales.keySet());
        }
        // remove delta files
        if (MyOptions.delta.option.doesOccur()) {
            processDelta(DEST_COMMON_DIR, MyOptions.delta.option.getValue());
        }
    }

    private static void processDelta(String destCommon, String deltaCommon) throws IOException {
        System.out.println("------ removing delta from " + deltaCommon);
        Path destParent = Path.of(destCommon).getParent();
        Path deltaParent = Path.of(deltaCommon).getParent();
        final ConcurrentHashMap<Path, Throwable> errs = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Path, Path> removed = new ConcurrentHashMap<>();
        java.nio.file.Files.walk(destParent)
                .filter(path -> Files.isRegularFile(path))
                .forEach(
                        path -> {
                            /** path from static prefix */
                            final String rel =
                                    path.toFile()
                                            .getAbsolutePath()
                                            .substring(
                                                    destParent
                                                            .toFile()
                                                            .getAbsolutePath()
                                                            .toString()
                                                            .length());
                            final Path pathInDelta = new File(deltaParent.toFile(), rel).toPath();

                            if (Files.isRegularFile(pathInDelta)) {
                                // already exists in delta
                                try {
                                    Files.delete(path);
                                    removed.put(path, pathInDelta);
                                } catch (IOException e) {
                                    errs.put(path, e);
                                }
                            }
                        });
        // now, delete empty directories
        java.nio.file.Files.walk(destParent)
                .filter(path -> Files.isDirectory(path))
                .sorted(Comparator.reverseOrder()) // deeper dirs first (a/b before a/)
                .forEachOrdered(
                        path -> {
                            // depth first traversal.
                            // deleting a subdir will allow a parent dir to be empty.
                            if (isEmptyDirectory(path)) {
                                try {
                                    Files.delete(path);
                                } catch (IOException e) {
                                    errs.put(path, e);
                                }
                            } else {
                                System.out.println(" Remaining Delta: " + path);
                            }
                        });

        System.out.println(" removed " + removed.size() + " files from the delta");
        if (!errs.isEmpty()) {
            // print the first error.
            Entry<Path, Throwable> e = errs.entrySet().iterator().next();
            throw new IOException(
                    "Errors: " + errs.size() + ", including: " + e.getKey(), e.getValue());
        }
    }

    private static boolean isEmptyDirectory(Path path) {
        try {
            return Files.isDirectory(path) && Files.list(path).findAny().isEmpty();
        } catch (IOException e) {
            throw new ICUUncheckedIOException(path.toString(), e);
        }
    }

    private static class Stats {
        long files;
        long removed;
        long retained;
        long remaining;

        @Override
        public String toString() {
            return "files="
                    + files
                    + (removed + retained + remaining == 0
                            ? ""
                            : "; removed="
                                    + removed
                                    + "; retained="
                                    + retained
                                    + "; remaining="
                                    + remaining);
        }

        public void showNonZero(String label) {
            if (removed + retained + remaining != 0) {
                System.out.println(label + this);
            }
        }
    }

    /**
     * Copy files in directories, recursively.
     *
     * @param sourceFile
     * @param destinationFile
     * @param factory
     * @param isLdmlDtdType
     * @param stats
     * @return true if the file is an ldml file with empty content.
     */
    private static boolean copyFilesAndReturnIsEmpty(
            File sourceFile,
            File destinationFile,
            Factory factory,
            boolean isLdmlDtdType,
            final Stats stats) {
        if (sourceFile.isDirectory()) {
            copyDirectory(sourceFile, destinationFile, isLdmlDtdType);
            return false;
        } else if (factory != null) {
            String file = sourceFile.getName();
            if (!file.endsWith(".xml")) {
                return false;
            }
            String localeId = getLocaleIdFromFileName(file);
            if (FILE_MATCH != null) {
                synchronized (GenerateProductionData.class) {
                    if (!FILE_MATCH.reset(localeId).matches()) {
                        return false;
                    }
                }
            }
            if (!KEEP_PRE_BASIC && localeIsPreBasicNonIcu(localeId)) {
                skippedPreBasicLocales.put(localeId, file);
                return false;
            }
            return copyOneFileAndReturnIsEmpty(
                    localeId, sourceFile, destinationFile, factory, stats);
        } else {
            if (FILE_MATCH != null) {
                String file = sourceFile.getName();
                int dotPos = file.lastIndexOf('.');
                String baseName = dotPos >= 0 ? file.substring(0, file.length() - dotPos) : file;
                synchronized (GenerateProductionData.class) {
                    if (!FILE_MATCH.reset(baseName).matches()) {
                        return false;
                    }
                }
            }
            // for now, just copy
            synchronized (stats) {
                ++stats.files;
            }
            copyFiles(sourceFile, destinationFile);
            return false;
        }
    }

    private static final Set<ULocale> ICU_Locales =
            ImmutableSet.copyOf(ULocale.getAvailableLocales());

    private static boolean localeIsPreBasicNonIcu(String localeId) {
        return !localeId.equals(LocaleNames.ROOT)
                && !ICU_Locales.contains(new ULocale(localeId))
                && !CalculatedCoverageLevels.getInstance().isLocaleReallyAtLeastBasic(localeId);
    }

    private static void copyDirectory(
            File sourceFile, File destinationFile, boolean isLdmlDtdType) {
        System.out.println(sourceFile + " => " + destinationFile);
        if (!destinationFile.mkdirs()) {
            // if created, remove old contents
            System.out.println(" .. deleting previous contents");
            File[] list = destinationFile.listFiles();
            if (list != null) {
                for (File file : list) {
                    if (!file.delete()) {
                        System.out.println("Warning: could not delete " + file);
                    }
                }
            }
        }
        Set<String> sorted = null;
        if (COPY_ANYWAY.contains(sourceFile.getName())) { // special cases
            isLdmlDtdType = false;
        }
        Factory factory = null;
        if (isLdmlDtdType) {
            // if the factory is empty, then we just copy files
            // Simple case: not including exemplars, OR, it's not the main tree.
            // We don't pull in exemplars for annotations, etc.
            if (!INCLUDE_EXEMPLAR_TREE || !sourceFile.getName().equals("main")) {
                factory = Factory.make(sourceFile.toString(), ".*");
            } else {
                final File exemplarsFile = new File(CLDRPaths.EXEMPLARS_DIRECTORY);
                if (!exemplarsFile.isDirectory()) {
                    throw new ICUUncheckedIOException(
                            "Could not read exemplars directory: " + exemplarsFile);
                }
                // For more on this pattern:
                // See: CLDRConfig.CommonAndSeedAndMainAndAnnotationsFactoryHelper
                // See: SurveyMain.getDiskFactory()
                final File[] paths = {
                    sourceFile, // we'll call this 'common/main'
                    exemplarsFile
                };
                System.out.println("# Including examplar tree. Using sources:");
                for (File f : paths) {
                    System.out.println("# Source dir: " + f);
                }
                factory = SimpleFactory.make(paths, ".*");

                // Calculate the list of 'files' from the factory
                sorted =
                        new TreeSet<>(
                                factory.getAvailable().stream()
                                        .map(s -> s + ".xml")
                                        .collect(Collectors.toSet()));
            }
        }
        if (sorted == null) {
            // calculate the list from sourceFile.
            // this is the old behavior.
            String[] list = sourceFile.list();
            sorted = (list == null) ? null : new TreeSet<>(Arrays.asList(list));
        }

        boolean isMainDir = factory != null && sourceFile.getName().contentEquals("main");
        boolean isRbnfDir = factory != null && sourceFile.getName().contentEquals("rbnf");
        boolean isAnnotationsDir =
                factory != null && sourceFile.getName().startsWith("annotations");
        Set<String> emptyLocales = new HashSet<>();
        final Stats stats2 = new Stats();
        final Factory theFactory = factory;
        final boolean isLdmlDtdType2 = isLdmlDtdType;
        if (sorted != null)
            try (final ProgressTracker progress =
                    new ProgressTracker(sourceFile.getName(), sorted.size()); ) {
                sorted.parallelStream()
                        .forEach(
                                file -> {
                                    progress.decrement();
                                    File sourceFile2 = new File(sourceFile, file);
                                    File destinationFile2 = new File(destinationFile, file);
                                    if (VERBOSE) System.out.println("\t" + file);

                                    // special step to just copy certain files like main/root.xml
                                    // file
                                    Factory currFactory = theFactory;
                                    if (isMainDir) {
                                        if (file.equals("root.xml")) {
                                            currFactory = null;
                                        }
                                    } else if (isRbnfDir) {
                                        currFactory = null;
                                    }

                                    // when the currFactory is null, we just copy files as-is
                                    boolean isEmpty =
                                            copyFilesAndReturnIsEmpty(
                                                    sourceFile2,
                                                    destinationFile2,
                                                    currFactory,
                                                    isLdmlDtdType2,
                                                    stats2);
                                    if (isEmpty) { // only happens for ldml
                                        emptyLocales.add(getLocaleIdFromFileName(file));
                                    }
                                });
            } catch (Exception e) {
                throw new ICUUncheckedIOException(
                        "Progress failed copying " + sourceFile.getName(), e);
            }

        stats2.showNonZero("\tTOTAL:\t");
        // if there are empty ldml files, AND we aren't in /main/,
        // then remove any without children
        if (!emptyLocales.isEmpty() && !isMainDir) {
            handleChildless(destinationFile, emptyLocales, factory, isAnnotationsDir);
        }
    }

    private static boolean copyOneFileAndReturnIsEmpty(
            String localeId, File sourceFile, File destinationFile, Factory factory, Stats stats) {
        CLDRFile cldrFileUnresolved = factory.make(localeId, false);
        CLDRFile cldrFileResolved = factory.make(localeId, true);
        Set<String> toRemove = new TreeSet<>(); // TreeSet just makes debugging easier
        Set<String> toRetain = new TreeSet<>();
        Set<String> toRetainSpecial = new TreeSet<>();
        Map<String, String> toMaterialize = new TreeMap<>();
        Output<String> pathWhereFound = new Output<>();
        Output<String> localeWhereFound = new Output<>();
        RedundantPluralChecker redundantPlurals =
                new RedundantPluralChecker(localeId, factory, cldrFileResolved);

        final boolean specialPathsAreRequired =
                areSpecialPathsRequired(localeId, sourceFile.toString());

        ImmutableSet<String> sortedPaths =
                ImmutableSortedSet.copyOf(cldrFileUnresolved); // sort for debugging

        boolean gotOne = false;
        boolean hasIntervalFormatItem = false;
        for (String xpath : sortedPaths) {
            if (isIntervalFormatItemPath(xpath)) {
                hasIntervalFormatItem = true;
            }
            if (!pathShouldBeSkipped(
                    localeId,
                    xpath,
                    factory,
                    cldrFileUnresolved,
                    cldrFileResolved,
                    toRemove,
                    toRetain,
                    toRetainSpecial,
                    toMaterialize,
                    specialPathsAreRequired,
                    pathWhereFound,
                    localeWhereFound,
                    redundantPlurals)) {
                gotOne = true; // past the gauntlet
            }
        }
        if (hasIntervalFormatItem
                && addAntiShadowingAliasOverrides(
                        localeId,
                        factory,
                        cldrFileUnresolved,
                        cldrFileResolved,
                        toRemove,
                        toMaterialize)) {
            gotOne = true;
        }
        if (specialPathsAreRequired) {
            addSpecialPathsIfMissing(toRetainSpecial);
        }

        // we even add empty files, but can delete them back on the directory level.
        try (PrintWriter pw = new PrintWriter(destinationFile, StandardCharsets.UTF_8)) {
            int count =
                    writeFileCountPaths(
                            localeId,
                            cldrFileUnresolved,
                            toRemove,
                            toRetain,
                            toRetainSpecial,
                            toMaterialize,
                            cldrFileResolved,
                            redundantPlurals,
                            pw);
            synchronized (stats) {
                ++stats.files;
                stats.removed += toRemove.size();
                stats.retained += toRetain.size();
                stats.remaining += count;
            }
        } catch (FileNotFoundException e) {
            throw new ICUUncheckedIOException(
                    "Can't copy " + sourceFile + " to " + destinationFile + " — ", e);
        } catch (IOException e) {
            throw new ICUUncheckedIOException("Error opening file " + destinationFile + " — ", e);
        }
        // return true if empty, else false (opposite of gotOne)
        return !gotOne;
    }

    private static boolean pathShouldBeSkipped(
            String localeId,
            String xpath,
            Factory factory,
            CLDRFile cldrFileUnresolved,
            CLDRFile cldrFileResolved,
            Set<String> toRemove,
            Set<String> toRetain,
            Set<String> toRetainSpecial,
            Map<String, String> toMaterialize,
            boolean specialPathsAreRequired,
            Output<String> pathWhereFound,
            Output<String> localeWhereFound,
            RedundantPluralChecker redundantPlurals) {
        if (xpath.startsWith("//ldml/identity")) {
            return true;
        }
        String value = cldrFileUnresolved.getStringValue(xpath);
        if (value == null) {
            toRemove.add(xpath);
            return true;
        }
        if (CldrUtility.INHERITANCE_MARKER.equals(value)) {
            if (shouldMaterializeRootIntervalFormat(
                    localeId,
                    xpath,
                    factory,
                    cldrFileUnresolved,
                    cldrFileResolved,
                    pathWhereFound,
                    localeWhereFound,
                    toMaterialize)) {
                return false;
            }
            toRemove.add(xpath);
            return true;
        }

        // special-case the root values that are only for Survey Tool use
        boolean isRoot = localeId.equals(LocaleNames.ROOT);
        if (isRoot && AnnotationUtil.pathIsAnnotation(xpath)) {
            toRemove.add(xpath);
            return true;
        }

        if (specialPathsAreRequired && pathIsSpecial(xpath)) {
            toRetainSpecial.add(xpath);
        }

        // Remove items that are the same as their bailey values.
        // However, two optional parameters change what happens
        // if ADD_SIDEWAYS is true, then we check for paths equal (condidtionally, see the
        // method doc)
        // if ADD_ROOT is true, then we check for the found locale being root

        String bailey = cldrFileResolved.getBaileyValue(xpath, pathWhereFound, localeWhereFound);
        if (value.equals(bailey)
                && (!ADD_SIDEWAYS
                        || pathEqualsOrIsOkAltVariantOf(
                                xpath, pathWhereFound.value,
                                localeId, localeWhereFound.value))
                && (!ADD_ROOT
                        || (!Objects.equals(XMLSource.ROOT_ID, localeWhereFound.value)
                                && !Objects.equals(
                                        XMLSource.CODE_FALLBACK_ID, localeWhereFound.value)))) {
            toRemove.add(xpath);
            return true;
        }

        // Remove plural forms that are the same as the count="other" form they fall back to.
        if (redundantPlurals.isRedundant(xpath)) {
            toRemove.add(xpath);
            return true;
        }

        // remove level=comprehensive (under setting)
        if (!INCLUDE_COMPREHENSIVE) {
            Level coverage = SDI.getCoverageLevel(xpath, localeId);
            if (coverage == Level.COMPREHENSIVE) {
                toRemove.add(xpath);
                return true;
            }
        }

        // if we got all the way to here, we have a non-empty result

        // check to see if we might need to flesh out logical groups
        // TODO Should be done in the converter tool!!
        if (ADD_LOGICAL_GROUPS && !LogicalGrouping.isOptional(cldrFileResolved, xpath)) {
            Set<String> paths = LogicalGrouping.getPaths(cldrFileResolved, xpath);
            if (paths != null && paths.size() > 1) {
                for (String possiblePath : paths) {
                    // Unclear from API whether we need to do this filtering
                    if (!LogicalGrouping.isOptional(cldrFileResolved, possiblePath)) {
                        toRetain.add(possiblePath);
                    }
                }
            }
        }

        // check to see if we might need to flesh out datetime.
        // TODO Should be done in the converter tool!!
        if (ADD_DATETIME && isDateTimePath(xpath)) {
            toRetain.addAll(dateTimePaths(xpath));
        }
        return false;
    }

    private static int writeFileCountPaths(
            String localeId,
            CLDRFile cldrFileUnresolved,
            Set<String> toRemove,
            Set<String> toRetain,
            Set<String> toRetainSpecial,
            Map<String, String> toMaterialize,
            CLDRFile cldrFileResolved,
            RedundantPluralChecker redundantPlurals,
            PrintWriter pw) {
        CLDRFile outCldrFile = cldrFileUnresolved.cloneAsThawed();

        // Remove paths, but pull out the ones to retain
        // example:
        // toRemove == {a b c} // c may have ^^^ value
        // toRetain == {b c d} // d may have ^^^ value

        if (DEBUG) {
            showIfNonZero(localeId, "removing", toRemove);
            showIfNonZero(localeId, "retaining", toRetain);
            showIfNonZero(localeId, "retaining for special paths", toRetainSpecial);
            showIfNonZero(localeId, "materializing", toMaterialize.keySet());
        }
        if (CONSTRAINED_RESTORATION) {
            toRetain.retainAll(toRemove); // only add paths that were there already
            // toRetain == {b c}
            if (DEBUG) {
                showIfNonZero(localeId, "constrained retaining", toRetain);
            }
        }
        // add "special" paths even if CONSTRAINED_RESTORATION
        toRetain.addAll(toRetainSpecial);

        // Don't restore plural forms that would fall back to the same value anyway.
        toRetain.removeIf(redundantPlurals::isRedundant);

        boolean changed0 = toRemove.removeAll(toRetain);
        // toRemove == {a}
        if (DEBUG && changed0) {
            showIfNonZero(localeId, "final removing", toRemove);
        }

        boolean changed = toRetain.removeAll(toRemove);
        // toRetain = {b c d} or if constrained, {b c}
        if (DEBUG && changed) {
            showIfNonZero(localeId, "final retaining", toRetain);
        }

        outCldrFile.removeAll(toRemove, false);
        if (DEBUG) {
            for (String xpath : toRemove) {
                System.out.println(
                        localeId
                                + ": removing: «"
                                + cldrFileUnresolved.getStringValue(xpath)
                                + "», "
                                + xpath);
            }
        }

        // now set any null values to bailey values if not present
        for (String xpath : toRetain) {
            String value = cldrFileResolved.getStringValue(xpath);
            if (value == null || value.equals(CldrUtility.INHERITANCE_MARKER)) {
                throw new IllegalArgumentException(
                        localeId + ": " + value + " in value for " + xpath);
            } else {
                if (DEBUG) {
                    String oldValue = cldrFileUnresolved.getStringValue(xpath);
                    System.out.println("Restoring: «" + oldValue + "» ⇒ «" + value + "»\t" + xpath);
                }
                outCldrFile.add(xpath, value);
            }
        }

        // Materialize explicitly vetted ↑↑↑ intervalFormatItem paths whose Bailey value comes
        // from root (and any descendant anti-shadowing overrides), preserving full XPath attributes
        // such as draft.
        for (Entry<String, String> entry : toMaterialize.entrySet()) {
            String fullPath = entry.getKey();
            String value = entry.getValue();
            if (DEBUG) {
                System.out.println(
                        "Materializing root intervalFormatItem: ⇒ «" + value + "»\t" + fullPath);
            }
            outCldrFile.add(fullPath, value);
        }

        // double-check results
        int count = 0;
        for (String xpath : outCldrFile) {
            String value = outCldrFile.getStringValue(xpath);
            if (value == null || value.equals(CldrUtility.INHERITANCE_MARKER)) {
                throw new IllegalArgumentException(
                        localeId + ": " + value + " in value for " + xpath);
            }
        }

        outCldrFile.write(pw);
        return count;
    }

    private static void handleChildless(
            File destinationFile,
            Set<String> emptyLocales,
            Factory factory,
            boolean isAnnotationsDir) {
        Set<String> childless =
                getChildless(emptyLocales, factory.getAvailable(), isAnnotationsDir);
        if (!childless.isEmpty()) {
            if (VERBOSE)
                System.out.println(
                        "\t" + destinationFile + "\tRemoving empty locales:" + childless);
            for (String locale : childless) {
                File file = new File(destinationFile, locale + ".xml");
                if (!file.delete()) {
                    System.out.println("Warning: could not delete " + file);
                }
            }
        }
    }

    private static String getLocaleIdFromFileName(String file) {
        return file.substring(0, file.length() - 4); // drop ".xml"
    }

    /**
     * Are any "special paths" required to be explicitly included for this locale, in this
     * directory?
     *
     * <p>Currently this requirement applies only to Arabic defaultNumberingSystem, only in
     * common/main
     *
     * @param localeId the locale ID such as "ar_KM"
     * @param directory the string describing the source directory; currently only "common/main" has
     *     special paths
     * @return true if required, else false
     */
    private static boolean areSpecialPathsRequired(String localeId, String directory) {

        return localeIsSpecial(localeId) && directoryIsSpecial(directory);
    }

    private static boolean directoryIsSpecial(String directory) {
        return directory.contains("common/main");
    }

    private static boolean localeIsSpecial(String localeId) {
        return localeId.equals("ar") || (localeId.startsWith("ar_") && !"ar_001".equals(localeId));
    }

    private static final String[] SPECIAL_PATHS =
            new String[] {
                CldrNumberingSystem.defaultSystem.path,
                "//ldml/numbers/defaultNumberingSystem[@alt=\"latn\"]"
            };
    private static final Set<String> SPECIAL_PATH_SET = new TreeSet<>(Arrays.asList(SPECIAL_PATHS));

    /**
     * Is the given path a "special path" required to be explicitly included?
     *
     * @param xpath the path
     * @return true if this particular path is required, else false
     */
    private static boolean pathIsSpecial(String xpath) {
        return SPECIAL_PATH_SET.contains(xpath);
    }

    private static void addSpecialPathsIfMissing(Set<String> toRetainSpecial) {
        toRetainSpecial.addAll(SPECIAL_PATH_SET);
    }

    /**
     * Confirm that a file (in the destination) is present for each "special" locale (in the
     * source(), and that each such destination file contains all the required "special" paths
     *
     * @param sourceDir a directory like ".../common/main"
     * @param destDir a directory
     */
    private static void doubleCheckSpecialPaths(File sourceDir, File destDir) {
        String[] list = sourceDir.list();
        if (list == null) {
            return;
        }
        Set<String> sorted = new TreeSet<>(Arrays.asList(list));
        Factory factory = Factory.make(destDir.toString(), ".*");
        synchronized (GenerateProductionData.class) {
            sorted.stream()
                    .filter(
                            localeId ->
                                    (FILE_MATCH == null || FILE_MATCH.reset(localeId).matches()))
                    .forEach(file -> doubleCheckLocale(destDir, file, factory));
        }
    }

    private static void doubleCheckLocale(File destDir, String file, Factory factory) {
        if (!file.endsWith(".xml")) {
            return;
        }
        String localeId = getLocaleIdFromFileName(file);
        if (!localeIsSpecial(localeId)) {
            return;
        }
        File destFile = new File(destDir, file);
        if (!destFile.exists()) {
            throw new InternalCldrException("doubleCheckLocale FILE NOT FOUND: " + destFile);
        }
        // Note: factory.make will fail here unless ../common/dtd/ldml.dtd exists in relation to the
        // destination folder
        CLDRFile cldrFileUnresolved = factory.make(localeId, false);
        for (String xpath : SPECIAL_PATH_SET) {
            String value = cldrFileUnresolved.getStringValue(xpath);
            if (value == null) {
                throw new InternalCldrException(
                        "Locale " + localeId + " missing required special path " + xpath);
            }
            if (CldrUtility.INHERITANCE_MARKER.equals(value)) {
                throw new InternalCldrException(
                        "Locale "
                                + localeId
                                + " has INHERITANCE_MARKER for required special path "
                                + xpath);
            }
        }
    }

    private static void showIfNonZero(String localeId, String title, Set<String> toRemove) {
        if (!toRemove.isEmpty()) {
            System.out.println(localeId + ": " + title + ": " + toRemove.size());
        }
    }

    /**
     * Exceptions for generating production data, because the results would not pass
     * CompareResolved.
     */
    static final Multimap<String, String> LOCALE_TO_PATH_EXCEPTIONS =
            ImmutableListMultimap.<String, String>builder()
                    .put(
                            "oc_ES",
                            "//ldml/localeDisplayNames/territories/territory[@type=\"HK\"][@alt=\"short\"]")
                    .put(
                            "zh_Hant_MO",
                            "//ldml/localeDisplayNames/languages/language[@type=\"yue\"][@alt=\"menu\"]")
                    .put(
                            "zh_Hant_MO",
                            "//ldml/localeDisplayNames/territories/territory[@type=\"CI\"][@alt=\"variant\"]")
                    .put(
                            "zh_Hant_HK",
                            "//ldml/localeDisplayNames/languages/language[@type=\"yue\"][@alt=\"menu\"]")
                    .put(
                            "zh_Hant_HK",
                            "//ldml/localeDisplayNames/territories/territory[@type=\"CI\"][@alt=\"variant\"]")
                    .put(
                            "ru_BY",
                            "//ldml/numbers/currencies/currency[@type=\"RUR\"]/symbol[@alt=\"narrow\"]")
                    .put(
                            "oc_ES",
                            "//ldml/localeDisplayNames/territories/territory[@type=\"HK\"][@alt=\"short\"]")
                    .put(
                            "el_POLYTON",
                            "//ldml/localeDisplayNames/territories/territory[@type=\"CI\"][@alt=\"variant\"]")
                    .put(
                            "be_TARASK",
                            "//ldml/localeDisplayNames/languages/language[@type=\"az\"][@alt=\"short\"]")
                    .build();

    private static final Pattern COUNT_ATTRIBUTE = Pattern.compile("\\[@count=\"[^\"]*\"]");
    // Explicit counts such as count="1" are excluded: at runtime they take precedence over the
    // plural keyword, so removing one could change the result even if it equals "other".
    private static final Pattern PLURAL_KEYWORD_COUNT =
            Pattern.compile("\\[@count=\"(zero|one|two|few|many)\"]");

    /**
     * Determines whether a plural form (a path with a count other than "other") is redundant, that
     * is, whether it can be dropped from a locale without changing any resolved value.
     *
     * <p>When no locale in the inheritance chain has a value for a plural form, it falls back to
     * the count="other" form (starting again from the original locale). So a plural form is
     * redundant in locale L if:
     *
     * <ul>
     *   <li>its value equals its bailey value, and that bailey value comes from the count="other"
     *       path (so no ancestor of L has an explicit value for this plural form), and
     *   <li>in every descendant D of L, the resolved value of the plural form equals the resolved
     *       value of count="other" in D. Otherwise a descendant that inherits this plural form from
     *       L would instead fall back to its own (different) count="other" value.
     * </ul>
     *
     * Not thread-safe; create one per locale.
     */
    private static class RedundantPluralChecker {
        private final String localeId;
        private final Factory factory;
        private final CLDRFile cldrFileResolved;
        private final Map<String, Boolean> cache = new HashMap<>();
        private List<CLDRFile> descendants = null; // computed lazily

        RedundantPluralChecker(String localeId, Factory factory, CLDRFile cldrFileResolved) {
            this.localeId = localeId;
            this.factory = factory;
            this.cldrFileResolved = cldrFileResolved;
        }

        boolean isRedundant(String xpath) {
            if (!MINIMIZE_PLURALS || !PLURAL_KEYWORD_COUNT.matcher(xpath).find()) {
                return false;
            }
            return cache.computeIfAbsent(xpath, this::computeIsRedundant);
        }

        private boolean computeIsRedundant(String xpath) {
            String otherPath = COUNT_ATTRIBUTE.matcher(xpath).replaceAll("[@count=\"other\"]");
            if (otherPath.equals(xpath)) {
                return false;
            }
            String value = cldrFileResolved.getStringValue(xpath);
            if (value == null || CldrUtility.INHERITANCE_MARKER.equals(value)) {
                return false;
            }
            Output<String> pathWhereFound = new Output<>();
            String bailey = cldrFileResolved.getBaileyValue(xpath, pathWhereFound, null);
            if (!value.equals(bailey) || !otherPath.equals(pathWhereFound.value)) {
                return false;
            }
            for (CLDRFile descendant : getDescendants()) {
                if (!Objects.equals(
                        descendant.getStringValue(xpath), descendant.getStringValue(otherPath))) {
                    return false;
                }
            }
            return true;
        }

        private List<CLDRFile> getDescendants() {
            if (descendants == null) {
                descendants = new ArrayList<>();
                for (String candidate : factory.getAvailable()) {
                    for (String parent = LocaleIDParser.getParent(candidate);
                            parent != null;
                            parent = LocaleIDParser.getParent(parent)) {
                        if (parent.equals(localeId)) {
                            descendants.add(factory.make(candidate, true));
                            break;
                        }
                    }
                }
            }
            return descendants;
        }
    }

    /**
     * Check if a path is equal, or if it is a suitable alt variant If it returns true, the value
     * will be removed; false will retain it.
     */
    private static boolean pathEqualsOrIsOkAltVariantOf(
            String desiredPath, String foundPath, String localeId, String foundLocaleId) {
        if (LOCALE_TO_PATH_EXCEPTIONS.containsEntry(localeId, desiredPath)) {
            return false;
        }
        /*
         * Protect against bad case, such as:
         *
         * pt      //ldml/localeDisplayNames/languages/language[@type="en_US"]                  ↑↑↑ (= inglês americano)
         * pt      //ldml/localeDisplayNames/languages/language[@type="en_US"][@alt="short"]    inglês (EUA)
         *
         * pt_AO   //ldml/localeDisplayNames/languages/language[@type="en_US"][@alt="short"]    inglês (EUA)
         *
         * When processing pt, its short value disappears, because its value = lateral inherited (constructed) value from pt
         * When processing pt_AO, its short value is also removed, because it is the same as the pt
         * But then when it is constructed, its value =
         *
         */
        if (desiredPath.equals(foundPath)) {
            // TODO for a full fix, we need to check that the foundLocaleId/foundPath will not
            // disappear when it is processed.
            // For now, we are using the LOCALE_TO_PATH_EXCEPTIONS.
            return true;
        }
        if (!foundLocaleId.equals(
                localeId)) { // extra condition on alt values; has to be found in the same locale
            return false;
        }
        if (foundPath == null || foundPath.equals(GlossonymConstructor.PSEUDO_PATH)) {
            return !LocaleIDParser.isL1(localeId);
            // We can do this, because the bailey value has already been checked.
            // Since it isn't null, a null or PSEUDO_PATH indicates a constructed alt value.
        }
        XPathParts desiredPathParts = XPathParts.getFrozenInstance(desiredPath);
        XPathParts foundPathParts = XPathParts.getFrozenInstance(foundPath);
        if (desiredPathParts.size() != foundPathParts.size()) {
            return false;
        }
        for (int e = 0; e < desiredPathParts.size(); ++e) {
            String element1 = desiredPathParts.getElement(e);
            String element2 = foundPathParts.getElement(e);
            if (!element1.equals(element2)) {
                return false;
            }
            Map<String, String> attr1 = desiredPathParts.getAttributes(e);
            Map<String, String> attr2 = foundPathParts.getAttributes(e);
            if (attr1.equals(attr2)) {
                continue;
            }
            Set<String> keys1 = attr1.keySet();
            Set<String> keys2 = attr2.keySet();
            for (String attr : Sets.union(keys1, keys2)) {
                if (attr.equals("alt")) {
                    continue;
                }
                if (!Objects.equals(attr1.get(attr), attr2.get(attr))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isDateTimePath(String xpath) {
        return xpath.startsWith("//ldml/dates/calendars/calendar")
                && xpath.contains("FormatLength[@type=");
    }

    private static final Pattern INTERVAL_FORMAT_ITEM_PATTERN =
            Pattern.compile(
                    "//ldml/dates/calendars/calendar\\[@type=\"[^\"]+\"\\](?:\\[[^\\]]+\\])*/dateTimeFormats/intervalFormats(?:\\[[^\\]]+\\])*/intervalFormatItem\\[[^\\]]+\\](?:\\[[^\\]]+\\])*/greatestDifference(?:\\[[^\\]]+\\])+");

    private static boolean isIntervalFormatItemPath(String xpath) {
        return xpath.contains("/intervalFormatItem[")
                && INTERVAL_FORMAT_ITEM_PATTERN.matcher(xpath).matches();
    }

    /**
     * Checks whether an explicit {@code ↑↑↑} ({@link CldrUtility#INHERITANCE_MARKER}) on an {@code
     * intervalFormatItem} path should be materialized to its root Bailey value in production XML.
     *
     * <p>Per UTS #35 Part 4, {@code intervalFormatItem} entries do not inherit from {@code root}
     * for non-root locales, so stripping an explicitly vetted {@code ↑↑↑} whose Bailey value comes
     * from {@code root} would make it indistinguishable from an absent (unvetted) path. To avoid
     * redundant copies across child locales and aliased calendars, materialization is skipped when
     * a non-root ancestor or lateral alias target in the inheritance chain already provides a
     * surviving value (explicit or {@code ↑↑↑}) with at least the same draft status and coverage
     * inclusion.
     */
    private static boolean shouldMaterializeRootIntervalFormat(
            String localeId,
            String xpath,
            Factory factory,
            CLDRFile cldrFileUnresolved,
            CLDRFile cldrFileResolved,
            Output<String> pathWhereFound,
            Output<String> localeWhereFound,
            Map<String, String> toMaterialize) {
        String bailey =
                getMaterializedRootIntervalFormatValue(
                        localeId,
                        xpath,
                        factory,
                        cldrFileUnresolved,
                        cldrFileResolved,
                        pathWhereFound,
                        localeWhereFound);
        if (bailey == null) {
            return false;
        }
        toMaterialize.put(cldrFileUnresolved.getFullXPath(xpath), bailey);
        return true;
    }

    private static String getMaterializedRootIntervalFormatValue(
            String localeId,
            String xpath,
            Factory factory,
            CLDRFile cldrFileUnresolved,
            CLDRFile cldrFileResolved,
            Output<String> pathWhereFound,
            Output<String> localeWhereFound) {
        if (!ADD_ROOT || localeId.equals(LocaleNames.ROOT) || !isIntervalFormatItemPath(xpath)) {
            return null;
        }
        if (!INCLUDE_COMPREHENSIVE
                && SDI.getCoverageLevel(xpath, localeId) == Level.COMPREHENSIVE) {
            return null;
        }
        String bailey = cldrFileResolved.getBaileyValue(xpath, pathWhereFound, localeWhereFound);
        if (bailey == null
                || CldrUtility.INHERITANCE_MARKER.equals(bailey)
                || CldrUtility.NO_INHERITANCE_MARKER.equals(bailey)) {
            return null;
        }
        CLDRFile.DraftStatus currentDraft =
                CLDRFile.DraftStatus.forXpath(cldrFileUnresolved.getFullXPath(xpath));
        if (Objects.equals(XMLSource.ROOT_ID, localeWhereFound.value)) {
            if (isCoveredByNonRootInheritanceMarker(
                    localeId, xpath, currentDraft, factory, cldrFileUnresolved, cldrFileResolved)) {
                return null;
            }
            return bailey;
        }
        // Bailey came from a non-root explicit value: if that cover survives production filtering
        // at >= currentDraft, no materialization is needed.
        String coverLocale = localeWhereFound.value;
        String coverPath = pathWhereFound.value;
        if (coverLocale == null
                || coverPath == null
                || XMLSource.CODE_FALLBACK_ID.equals(coverLocale)
                || isSurvivingCover(
                        coverLocale, coverPath, currentDraft, factory, cldrFileUnresolved)) {
            return null;
        }
        // The explicit cover is weaker-draft (or dropped by pre-basic/comprehensive filtering).
        // Resolve at currentDraft to check whether the entry falls back to root at that draft
        // threshold without altering unconfirmed resolution.
        CLDRFile atCurrentDraft = factory.make(localeId, true, currentDraft);
        Output<String> draftPathWhereFound = new Output<>();
        Output<String> draftLocaleWhereFound = new Output<>();
        String draftBailey =
                atCurrentDraft.getBaileyValue(xpath, draftPathWhereFound, draftLocaleWhereFound);
        if (draftBailey == null
                || CldrUtility.INHERITANCE_MARKER.equals(draftBailey)
                || CldrUtility.NO_INHERITANCE_MARKER.equals(draftBailey)
                || !Objects.equals(XMLSource.ROOT_ID, draftLocaleWhereFound.value)
                || !bailey.equals(draftBailey)) {
            return null;
        }
        if (isCoveredByNonRootInheritanceMarker(
                localeId, xpath, currentDraft, factory, cldrFileUnresolved, atCurrentDraft)) {
            return null;
        }
        pathWhereFound.value = draftPathWhereFound.value;
        localeWhereFound.value = draftLocaleWhereFound.value;
        return draftBailey;
    }

    private static boolean isSurvivingCover(
            String coverLocale,
            String coverPath,
            CLDRFile.DraftStatus currentDraft,
            Factory factory,
            CLDRFile cldrFileUnresolved) {
        if (!KEEP_PRE_BASIC && localeIsPreBasicNonIcu(coverLocale)) {
            return false;
        }
        if (!INCLUDE_COMPREHENSIVE
                && SDI.getCoverageLevel(coverPath, coverLocale) == Level.COMPREHENSIVE) {
            return false;
        }
        CLDRFile coverUnresolved =
                cldrFileUnresolved.getLocaleID().equals(coverLocale)
                        ? cldrFileUnresolved
                        : factory.make(coverLocale, false);
        if (coverUnresolved.getStringValue(coverPath) == null) {
            return false;
        }
        CLDRFile.DraftStatus coverDraft =
                CLDRFile.DraftStatus.forXpath(coverUnresolved.getFullXPath(coverPath));
        return coverDraft.compareTo(currentDraft) >= 0;
    }

    private static boolean isCoveredByNonRootInheritanceMarker(
            String localeId,
            String xpath,
            CLDRFile.DraftStatus currentDraft,
            Factory factory,
            CLDRFile cldrFileUnresolved,
            CLDRFile cldrFileResolved) {
        List<LocaleInheritanceInfo> inheritanceChain = new ArrayList<>();
        cldrFileResolved.getSourceLocaleIdExtended(
                xpath, null, true /* skipInheritanceMarker */, inheritanceChain);
        for (LocaleInheritanceInfo info : inheritanceChain) {
            LocaleInheritanceInfo.Reason reason = info.getReason();
            if (reason == LocaleInheritanceInfo.Reason.none
                    || reason == LocaleInheritanceInfo.Reason.alias) {
                continue;
            }
            if (reason != LocaleInheritanceInfo.Reason.inheritanceMarker) {
                break;
            }
            String coverLocale = info.getLocale();
            String coverPath = info.getPath();
            if (coverLocale == null
                    || coverPath == null
                    || XMLSource.ROOT_ID.equals(coverLocale)
                    || !isIntervalFormatItemPath(coverPath)
                    || (localeId.equals(coverLocale) && xpath.equals(coverPath))) {
                continue;
            }
            CLDRFile coverUnresolved =
                    localeId.equals(coverLocale)
                            ? cldrFileUnresolved
                            : factory.make(coverLocale, false);
            if (!CldrUtility.INHERITANCE_MARKER.equals(coverUnresolved.getStringValue(coverPath))) {
                continue;
            }
            if (isSurvivingCover(
                    coverLocale, coverPath, currentDraft, factory, cldrFileUnresolved)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Prevents a materialized {@code intervalFormatItem} on an aliased calendar in an ancestor
     * locale (e.g., {@code buddhist} in {@code nl}) from shadowing a child locale's override on the
     * alias target (e.g., {@code generic} in {@code nl_BE}). Because vertical locale inheritance
     * precedes lateral alias resolution, materializing the aliased path in the parent would block
     * the child from reaching its own alias target unless the child's resolved override is also
     * emitted on the aliased path.
     */
    private static boolean addAntiShadowingAliasOverrides(
            String localeId,
            Factory factory,
            CLDRFile cldrFileUnresolved,
            CLDRFile cldrFileResolved,
            Set<String> toRemove,
            Map<String, String> toMaterialize) {
        if (!ADD_ROOT || localeId.equals(LocaleNames.ROOT)) {
            return false;
        }
        boolean addedAny = false;
        Set<String> available = factory.getAvailable();
        Output<String> ancPathWhereFound = new Output<>();
        Output<String> ancLocaleWhereFound = new Output<>();
        CLDRFile.Status status = new CLDRFile.Status();
        for (String ancestor = LocaleIDParser.getParent(localeId);
                ancestor != null && !XMLSource.ROOT_ID.equals(ancestor);
                ancestor = LocaleIDParser.getParent(ancestor)) {
            if (!available.contains(ancestor)
                    || (!KEEP_PRE_BASIC && localeIsPreBasicNonIcu(ancestor))) {
                continue;
            }
            CLDRFile ancUnresolved = factory.make(ancestor, false);
            CLDRFile ancResolved = factory.make(ancestor, true);
            for (String ancPath : ancUnresolved) {
                if (!isIntervalFormatItemPath(ancPath)
                        || !CldrUtility.INHERITANCE_MARKER.equals(
                                ancUnresolved.getStringValue(ancPath))) {
                    continue;
                }
                if (!INCLUDE_COMPREHENSIVE
                        && SDI.getCoverageLevel(ancPath, localeId) == Level.COMPREHENSIVE) {
                    continue;
                }
                String ancMaterialized =
                        getMaterializedRootIntervalFormatValue(
                                ancestor,
                                ancPath,
                                factory,
                                ancUnresolved,
                                ancResolved,
                                ancPathWhereFound,
                                ancLocaleWhereFound);
                if (ancMaterialized == null || ancPath.equals(ancPathWhereFound.value)) {
                    continue;
                }
                // Ancestor materializes an aliased intervalFormatItem path. Check whether this
                // child resolves ancPath to a different value via its own alias target.
                String existing = cldrFileUnresolved.getStringValue(ancPath);
                if (existing != null
                        && !CldrUtility.INHERITANCE_MARKER.equals(existing)
                        && !toRemove.contains(ancPath)) {
                    continue;
                }
                String srcLocale = cldrFileResolved.getSourceLocaleID(ancPath, status);
                if (!localeId.equals(srcLocale)
                        || status.pathWhereFound == null
                        || ancPath.equals(status.pathWhereFound)
                        || toRemove.contains(status.pathWhereFound)) {
                    continue;
                }
                String resolvedVal = cldrFileResolved.getStringValue(ancPath);
                if (resolvedVal == null
                        || CldrUtility.INHERITANCE_MARKER.equals(resolvedVal)
                        || CldrUtility.NO_INHERITANCE_MARKER.equals(resolvedVal)
                        || resolvedVal.equals(ancMaterialized)) {
                    continue;
                }
                CLDRFile.DraftStatus overrideDraft =
                        CLDRFile.DraftStatus.forXpath(
                                cldrFileUnresolved.getFullXPath(status.pathWhereFound));
                if (existing != null) {
                    // Ensure any pre-existing ↑↑↑ entry (and its stale fullPath/draft) is removed
                    // before toMaterialize writes the clean override path.
                    toRemove.add(ancPath);
                }
                toMaterialize.put(ancPath + overrideDraft.asXpath(), resolvedVal);
                addedAny = true;
            }
        }
        return addedAny;
    }

    /**
     * generate full dateTimePaths from any element
     * //ldml/dates/calendars/calendar[@type="gregorian"]/dateFormats/dateFormatLength[@type=".*"]/dateFormat[@type="standard"]/pattern[@type="standard"]
     * //ldml/dates/calendars/calendar[@type="gregorian"]/timeFormats/timeFormatLength[@type=".*"]/timeFormat[@type="standard"]/pattern[@type="standard"]
     * //ldml/dates/calendars/calendar[@type="gregorian"]/dateTimeFormats/dateTimeFormatLength[@type=".*"]/dateTimeFormat[@type="standard"]/pattern[@type="standard"]
     */
    private static Set<String> dateTimePaths(String xpath) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        String prefix = xpath.substring(0, xpath.indexOf(']') + 2); // get after ]/
        for (String type : Arrays.asList("date", "time", "dateTime")) {
            String pattern =
                    prefix
                            + "$XFormats/$XFormatLength[@type=\"$Y\"]/$XFormat[@type=\"standard\"]/pattern[@type=\"standard\"]"
                                    .replace("$X", type);
            for (String width : Arrays.asList("full", "long", "medium", "short")) {
                result.add(pattern.replace("$Y", width));
            }
        }
        return result;
    }

    private static Set<String> getChildless(
            Set<String> emptyLocales, Set<String> available, boolean isAnnotationsDir) {
        // first build the parent2child map
        Multimap<String, String> parent2child = HashMultimap.create();
        for (String locale : available) {
            String parent = LocaleIDParser.getParent(locale);
            if (parent != null) {
                parent2child.put(parent, locale);
            }
            if (isAnnotationsDir) {
                String simpleParent =
                        LocaleIDParser.getParent(locale, ParentLocaleComponent.collations);
                if (simpleParent != null && (!simpleParent.equals(parent))) {
                    parent2child.put(simpleParent, locale);
                }
            }
        }

        // now cycle through the empties
        Set<String> result = new HashSet<>();
        for (String empty : emptyLocales) {
            if (allChildrenAreEmpty(empty, emptyLocales, parent2child)) {
                result.add(empty);
            }
        }
        return result;
    }

    /**
     * Recursively checks that all children are empty (including that there are no children)
     *
     * @param locale
     * @param emptyLocales
     * @param parent2child
     * @return
     */
    private static boolean allChildrenAreEmpty(
            String locale, Set<String> emptyLocales, Multimap<String, String> parent2child) {

        Collection<String> children = parent2child.get(locale);
        for (String child : children) {
            if (!emptyLocales.contains(child)) {
                return false;
            }
            if (!allChildrenAreEmpty(child, emptyLocales, parent2child)) {
                return false;
            }
        }
        return true;
    }

    private static void copyFiles(File sourceFile, File destinationFile) {
        try {
            Files.copy(
                    sourceFile.toPath(),
                    destinationFile.toPath(),
                    StandardCopyOption.COPY_ATTRIBUTES,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("Can't copy " + sourceFile + " to " + destinationFile + " — " + e);
        }
    }
}
