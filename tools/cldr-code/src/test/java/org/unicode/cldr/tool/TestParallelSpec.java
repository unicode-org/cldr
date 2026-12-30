package org.unicode.cldr.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.unicode.cldr.tool.ParallelSpec.Spec;

/**
 * Checks the parallel spec files of the currency test data: each file follows the rules of its
 * format, and the Markdown and TOML file of a block hold the same data. The other tests put one
 * mistake into the currencydecimal files and expect a message about it.
 */
public class TestParallelSpec {
    private static final String BLOCK = "currencydecimal";

    @Test
    public void testCurrencySpecs() throws IOException {
        List<Spec> specs = ParallelSpec.readAll("currency");
        assertEquals(List.of(BLOCK), specs.stream().map(Spec::block).toList());
    }

    @Test
    public void testHeadingThatIsNotAnInvariant() throws IOException {
        assertMarkdownRejected("## default", "## regular", "are not the invariants");
    }

    @Test
    public void testUnquotedNumber() throws IOException {
        assertMarkdownRejected("{currency_format_length: short}", "{input: 1.0}", "quote \"1.0\"");
    }

    @Test
    public void testUnquotedNorwegianLocale() throws IOException {
        // PyYAML reads an unquoted no as false.
        assertMarkdownRejected("{currency_display: name}", "{locale: no}", "quote \"no\"");
    }

    @Test
    public void testUnknownKey() throws IOException {
        assertMarkdownRejected("    ticket: CLDR-19825", "    tiket: CLDR-19825", "unknown keys");
    }

    @Test
    public void testUnknownInvariant() throws IOException {
        assertMarkdownRejected(
                "invariants: [default]", "invariants: [regular]", "unknown invariant regular");
    }

    @Test
    public void testCombinedFeatureName() throws IOException {
        assertTomlRejected(
                "invariants = [\"parsing\"]",
                "invariants = [\"parsing\", \"default\"]",
                "the ID of a combined feature is default__parsing");
    }

    @Test
    public void testOutOfScopeWithoutReason() throws IOException {
        assertTomlRejected(
                "reason = \"The test data covers formatting only.\"\n",
                "",
                "out_of_scope needs a ticket or a reason");
    }

    @Test
    public void testUnquotedTomlValue() throws IOException {
        assertTomlRejected("status = \"waiting\"", "status = waiting", BLOCK + ".toml: [");
    }

    @Test
    public void testFilesWithDifferentData() throws IOException {
        assertTomlRejected(
                "currency_display = \"name\"",
                "currency_display = \"code\"",
                "hold different data");
    }

    private static void assertMarkdownRejected(String find, String replacement, String message)
            throws IOException {
        assertRejected(replace(file(".md"), find, replacement), file(".toml"), message);
    }

    private static void assertTomlRejected(String find, String replacement, String message)
            throws IOException {
        assertRejected(file(".md"), replace(file(".toml"), find, replacement), message);
    }

    private static void assertRejected(String markdown, String toml, String message) {
        IllegalArgumentException error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> ParallelSpec.read(BLOCK, markdown, toml));
        assertTrue(error.getMessage().contains(message), error.getMessage());
    }

    private static String file(String extension) throws IOException {
        return Files.readString(
                ParallelSpec.directory("currency").resolve(BLOCK + extension),
                StandardCharsets.UTF_8);
    }

    /** Replaces text that occurs exactly once in the file. */
    private static String replace(String text, String find, String replacement) {
        int index = text.indexOf(find);
        assertTrue(index >= 0 && text.indexOf(find, index + 1) < 0, "once in the file: " + find);
        return text.replace(find, replacement);
    }
}
