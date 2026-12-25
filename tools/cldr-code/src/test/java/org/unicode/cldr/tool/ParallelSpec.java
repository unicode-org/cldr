package org.unicode.cldr.tool;

import com.google.common.base.CharMatcher;
import com.google.common.base.Joiner;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Maps;
import com.google.common.collect.Ordering;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Compose;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.NodeTuple;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.nodes.Tag;
import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;
import org.unicode.cldr.tool.FeatureRegistry.Status;
import org.unicode.cldr.util.CLDRPaths;

/**
 * Reads the parallel spec of a TR35 heading (a spec block): its invariants and the features built
 * from them, in {@code common/testData/<category>/spec}. Until one format is chosen, each block has
 * the same data in two files: {@code <block>.md} (Markdown with YAML front matter) and {@code
 * <block>.toml}.
 */
final class ParallelSpec {

    /**
     * The invariants and features of a spec block.
     *
     * @param block the block ID, which is the anchor of the TR35 heading, such as {@code
     *     currencydecimal}
     * @param link the TR35 heading, such as {@code docs/ldml/tr35-numbers.md#currencydecimal}
     * @param quote the TR35 text of the heading
     * @param invariants the invariants by short ID
     * @param features the features by short ID
     */
    record Spec(
            String block,
            String link,
            String quote,
            Map<String, Invariant> invariants,
            Map<String, SpecFeature> features) {

        /** Returns the feature ID of a short ID, such as {@code currencydecimal__compact}. */
        String featureId(String shortId) {
            return block + "__" + shortId;
        }

        /** Returns the heading as in the {@code spec} column of {@code coverage.tsv}. */
        String coverageSpec() {
            return link.substring(LINK_PREFIX.length());
        }

        /** Returns the spec without backticks and with single spaces in its text. */
        Spec plain() {
            return new Spec(
                    block,
                    link,
                    plain(quote),
                    ImmutableMap.copyOf(
                            Maps.transformValues(
                                    invariants, i -> new Invariant(i.kind(), plain(i.rule())))),
                    features);
        }

        private static String plain(String text) {
            return CharMatcher.whitespace().trimAndCollapseFrom(text.replace("`", ""), ' ');
        }
    }

    /**
     * One rule of a spec block.
     *
     * @param kind {@code instructional} (what the operation must do) or {@code input} (what the
     *     caller can choose)
     * @param rule the rule in plain English
     */
    record Invariant(String kind, String rule) {}

    /**
     * The smallest part of the spec that needs its own test.
     *
     * @param invariants the one or two instructional invariants that the feature is built from
     * @param inputs the input values that the feature needs, by dimension
     * @param status whether test cases cover the feature
     * @param ticket the ticket of the status, or ""
     * @param reason the reason for the status, or ""
     */
    record SpecFeature(
            List<String> invariants,
            Map<String, String> inputs,
            Status status,
            String ticket,
            String reason) {}

    private static final String LINK_PREFIX = "docs/ldml/";
    private static final Pattern LINK =
            Pattern.compile(Pattern.quote(LINK_PREFIX) + "tr35(?:-[A-Za-z]+)?\\.md#(\\S+)");
    private static final Pattern SHORT_ID = Pattern.compile(FeatureRegistry.SHORT_ID);
    private static final Set<String> KINDS = ImmutableSet.of("instructional", "input");
    private static final String[] FEATURE_KEYS = {
        "invariants", "inputs", "status", "ticket", "reason"
    };
    private static final Pattern FRONT_MATTER =
            Pattern.compile("---\n(.*?\n)---\n(.*)", Pattern.DOTALL);
    private static final Pattern YAML_1_1_WORD =
            Pattern.compile("(?i)y|yes|n|no|true|false|on|off|null");

    private ParallelSpec() {}

    /** Returns the parallel spec directory of a category, such as {@code .../currency/spec}. */
    static Path directory(String category) {
        return Path.of(CLDRPaths.TEST_DATA, category, "spec");
    }

    /**
     * Reads the parallel specs of a category, in the order of their block IDs.
     *
     * @throws IllegalArgumentException if a file breaks a rule, or the two files of a block hold
     *     different data
     */
    static List<Spec> readAll(String category) throws IOException {
        Path directory = directory(category);
        if (!Files.isDirectory(directory)) {
            return ImmutableList.of();
        }
        Set<String> markdown = new TreeSet<>();
        Set<String> toml = new TreeSet<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.endsWith(".md")) {
                    markdown.add(name.substring(0, name.length() - ".md".length()));
                } else if (name.endsWith(".toml")) {
                    toml.add(name.substring(0, name.length() - ".toml".length()));
                } else {
                    throw new IllegalArgumentException(name + ": not a parallel spec file");
                }
            }
        }
        require(
                markdown.equals(toml),
                directory + ": each block needs a .md and a .toml file: " + markdown + toml);
        List<Spec> specs = new ArrayList<>();
        for (String block : markdown) {
            specs.add(
                    read(
                            block,
                            Files.readString(
                                    directory.resolve(block + ".md"), StandardCharsets.UTF_8),
                            Files.readString(
                                    directory.resolve(block + ".toml"), StandardCharsets.UTF_8)));
        }
        return specs;
    }

    /**
     * Reads both files of a block and returns its spec.
     *
     * @throws IllegalArgumentException if a file breaks a rule, or the files hold different data
     */
    static Spec read(String block, String markdownText, String tomlText) {
        Spec markdown = parseMarkdown(markdownText, block + ".md");
        Spec toml = parseToml(tomlText, block + ".toml");
        check(markdown, block, block + ".md");
        check(toml, block, block + ".toml");
        require(
                markdown.plain().equals(toml.plain()),
                block
                        + ".md and "
                        + block
                        + ".toml hold different data:\n"
                        + markdown.plain()
                        + "\n"
                        + toml.plain());
        return markdown;
    }

    /**
     * Parses Markdown with YAML front matter. The front matter has the data. The body has the TR35
     * text as a block quote, then a {@code ##} heading for each invariant, with its rule.
     */
    static Spec parseMarkdown(String text, String where) {
        Matcher parts = FRONT_MATTER.matcher(text);
        require(parts.matches(), where + ": no front matter between --- lines");
        Node root =
                new Compose(LoadSettings.builder().setLabel(where).build())
                        .composeString(parts.group(1))
                        .orElseThrow(() -> new IllegalArgumentException(where + ": empty"));
        Map<String, Object> front =
                map(yaml(root, where), where, "spec_block", "spec", "invariants", "features");

        String[] sections = ("\n" + parts.group(2)).split("\n## ", -1);
        Map<String, String> rules = new LinkedHashMap<>();
        for (int i = 1; i < sections.length; i++) {
            String[] lines = sections[i].split("\n", 2);
            String rule = lines.length > 1 ? lines[1] : "";
            require(rules.put(lines[0].trim(), rule) == null, where + ": two ## " + lines[0]);
        }
        Map<String, Object> invariantMaps = map(front.get("invariants"), where + "/invariants");
        require(
                ImmutableList.copyOf(invariantMaps.keySet())
                        .equals(ImmutableList.copyOf(rules.keySet())),
                where
                        + ": the ## headings "
                        + rules.keySet()
                        + " are not the invariants "
                        + invariantMaps.keySet());

        Map<String, Invariant> invariants = new LinkedHashMap<>();
        invariantMaps.forEach(
                (id, value) -> {
                    String at = where + "/invariants/" + id;
                    String kind = string(map(value, at, "kind"), "kind", at);
                    invariants.put(id, new Invariant(kind, rules.get(id)));
                });
        Map<String, SpecFeature> features = new LinkedHashMap<>();
        map(front.get("features"), where + "/features")
                .forEach(
                        (id, value) -> {
                            String at = where + "/features/" + id;
                            Map<String, Object> feature = map(value, at, FEATURE_KEYS);
                            Map<String, String> inputs = new LinkedHashMap<>();
                            if (feature.containsKey("inputs")) {
                                Map<String, Object> map = map(feature.get("inputs"), at);
                                map.keySet().forEach(k -> inputs.put(k, string(map, k, at)));
                            }
                            features.put(
                                    id,
                                    new SpecFeature(
                                            strings(feature.get("invariants"), at),
                                            ImmutableMap.copyOf(inputs),
                                            FeatureRegistry.status(
                                                    string(feature, "status", at), at),
                                            optional(feature, "ticket", at),
                                            optional(feature, "reason", at)));
                        });
        return new Spec(
                string(front, "spec_block", where),
                string(front, "spec", where),
                quote(sections[0]),
                ImmutableMap.copyOf(invariants),
                ImmutableMap.copyOf(features));
    }

    /** Parses TOML. */
    static Spec parseToml(String text, String where) {
        TomlParseResult toml = Toml.parse(text);
        require(!toml.hasErrors(), where + ": " + toml.errors());
        checkKeys(toml.keySet(), where, "spec_block", "invariants", "features");
        TomlTable block = table(toml, "spec_block", where, "id", "spec", "quote");

        Map<String, Invariant> invariants = new LinkedHashMap<>();
        TomlTable invariantTables = table(toml, "invariants", where);
        for (String id : invariantTables.keySet()) {
            String at = where + "/invariants/" + id;
            TomlTable invariant = table(invariantTables, id, at, "kind", "rule");
            invariants.put(
                    id,
                    new Invariant(string(invariant, "kind", at), string(invariant, "rule", at)));
        }
        Map<String, SpecFeature> features = new LinkedHashMap<>();
        TomlTable featureTables = table(toml, "features", where);
        for (String id : featureTables.keySet()) {
            String at = where + "/features/" + id;
            TomlTable feature = table(featureTables, id, at, FEATURE_KEYS);
            Object parents = feature.get(List.of("invariants"));
            require(parents instanceof TomlArray, at + ": invariants is missing or not a list");
            Map<String, String> inputs = new LinkedHashMap<>();
            if (feature.keySet().contains("inputs")) {
                TomlTable table = table(feature, "inputs", at);
                table.keySet().forEach(k -> inputs.put(k, string(table, k, at)));
            }
            features.put(
                    id,
                    new SpecFeature(
                            strings(((TomlArray) parents).toList(), at),
                            ImmutableMap.copyOf(inputs),
                            FeatureRegistry.status(string(feature, "status", at), at),
                            optional(feature, "ticket", at),
                            optional(feature, "reason", at)));
        }
        return new Spec(
                string(block, "id", where),
                string(block, "spec", where),
                string(block, "quote", where),
                ImmutableMap.copyOf(invariants),
                ImmutableMap.copyOf(features));
    }

    /**
     * Checks the rules that both formats share: the IDs and kinds, which invariants a feature is
     * built from, and the ticket or reason of a status.
     */
    static void check(Spec spec, String block, String where) {
        require(spec.block().equals(block), where + ": the block ID is not the file name");
        Matcher link = LINK.matcher(spec.link());
        require(
                link.matches() && link.group(1).equals(block),
                where + ": the spec link is not docs/ldml/tr35-<part>.md#" + block);
        require(!spec.quote().isBlank(), where + ": no TR35 text");
        Set<String> used = new HashSet<>();
        spec.features()
                .forEach(
                        (id, feature) -> {
                            String at = where + ": feature " + id;
                            List<String> parents = feature.invariants();
                            require(
                                    parents.size() == 1 || parents.size() == 2,
                                    at + ": not built from one or two invariants");
                            for (String parent : parents) {
                                Invariant invariant = spec.invariants().get(parent);
                                require(invariant != null, at + ": unknown invariant " + parent);
                                require(
                                        invariant.kind().equals("instructional"),
                                        at + ": " + parent + " is not instructional");
                            }
                            used.addAll(parents);
                            String name =
                                    Joiner.on("__").join(Ordering.natural().sortedCopy(parents));
                            require(
                                    parents.size() == 1
                                            ? SHORT_ID.matcher(id).matches()
                                            : id.equals(name),
                                    at + ": the ID of a combined feature is " + name);
                            require(
                                    !feature.ticket().isEmpty()
                                            || !feature.reason().isEmpty()
                                            || (feature.status() != Status.WAITING
                                                    && feature.status() != Status.OUT_OF_SCOPE),
                                    at
                                            + ": "
                                            + feature.status().label()
                                            + " needs a ticket or a reason");
                        });
        spec.invariants()
                .forEach(
                        (id, invariant) -> {
                            String at = where + ": invariant " + id;
                            require(SHORT_ID.matcher(id).matches(), at + ": invalid short ID");
                            require(KINDS.contains(invariant.kind()), at + ": unknown kind");
                            require(!invariant.rule().isBlank(), at + ": no rule");
                            require(
                                    used.contains(id) || !invariant.kind().equals("instructional"),
                                    at + ": an instructional invariant needs a feature");
                        });
    }

    /**
     * Converts a YAML node to strings, lists and maps. Each value must be a string, and a value
     * that a YAML 1.1 reader such as PyYAML reads as a boolean, a number or null must be quoted.
     */
    private static Object yaml(Node node, String where) {
        if (node instanceof ScalarNode scalar) {
            String value = scalar.getValue();
            require(!value.isEmpty(), where + ": no value");
            boolean safe =
                    !scalar.isPlain()
                            || (Character.isLetter(value.charAt(0))
                                    && !YAML_1_1_WORD.matcher(value).matches());
            require(
                    safe && scalar.getTag().equals(Tag.STR),
                    where
                            + ": quote \""
                            + value
                            + "\": some YAML readers do not read it as a string");
            return value;
        }
        if (node instanceof SequenceNode sequence) {
            List<Object> list = new ArrayList<>();
            sequence.getValue().forEach(item -> list.add(yaml(item, where)));
            return list;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (NodeTuple tuple : ((MappingNode) node).getValue()) {
            String key = (String) yaml(tuple.getKeyNode(), where);
            Object value = yaml(tuple.getValueNode(), where + "/" + key);
            require(map.put(key, value) == null, where + ": two keys " + key);
        }
        return map;
    }

    /** Returns a YAML mapping, and checks its keys if allowed keys are given. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value, String where, String... allowed) {
        require(value instanceof Map, where + ": not a mapping");
        Map<String, Object> map = (Map<String, Object>) value;
        if (allowed.length > 0) {
            checkKeys(map.keySet(), where, allowed);
        }
        return map;
    }

    private static List<String> strings(Object value, String where) {
        require(
                value instanceof List<?> list && list.stream().allMatch(String.class::isInstance),
                where + ": invariants is missing or not a list of strings");
        return ((List<?>) value)
                .stream().map(String.class::cast).collect(ImmutableList.toImmutableList());
    }

    private static String string(Map<String, Object> map, String key, String where) {
        require(map.get(key) instanceof String, where + ": " + key + " is missing or not a string");
        return (String) map.get(key);
    }

    private static String optional(Map<String, Object> map, String key, String where) {
        return map.containsKey(key) ? string(map, key, where) : "";
    }

    private static TomlTable table(TomlTable parent, String key, String where, String... allowed) {
        require(parent.isTable(List.of(key)), where + ": " + key + " is missing or not a table");
        TomlTable table = parent.getTable(List.of(key));
        if (allowed.length > 0) {
            checkKeys(table.keySet(), where + "/" + key, allowed);
        }
        return table;
    }

    private static String string(TomlTable table, String key, String where) {
        require(table.isString(List.of(key)), where + ": " + key + " is missing or not a string");
        return table.getString(List.of(key));
    }

    private static String optional(TomlTable table, String key, String where) {
        return table.keySet().contains(key) ? string(table, key, where) : "";
    }

    private static void checkKeys(Set<String> keys, String where, String... allowed) {
        Set<String> unknown = new TreeSet<>(keys);
        unknown.removeAll(ImmutableSet.copyOf(allowed));
        require(unknown.isEmpty(), where + ": unknown keys " + unknown);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    /** Returns the text of the first block quote, without its "> " marks. */
    private static String quote(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            if (line.startsWith(">")) {
                lines.add(line.substring(1).trim());
            } else if (!lines.isEmpty()) {
                break;
            }
        }
        return String.join(" ", lines);
    }
}
