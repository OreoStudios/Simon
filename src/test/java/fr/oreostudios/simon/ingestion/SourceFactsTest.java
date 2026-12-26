package fr.oreostudios.simon.ingestion;

import java.nio.file.*;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SourceFactsTest {
    private static final String JAVA = """
            /** Secret design notes. */
            final class SeatEngine {
                enum Mode { FAST(1), SLOW(2); }
                void load(Section s) { // private remark
                    double proprietaryFormula = s.getDouble("seat.height", 0.5) * 42;
                    boolean on = s.getBoolean("enabled");
                    int stay = intVal(map, "fade-stay", 40);
                    switch (kind) { case "sofa", "chair" -> run(); }
                    if (proprietaryFormula > 3) throw new IllegalArgumentException("Seat height must be 0 to 3");
                }
            }
            """;

    @Test void keepsFactsAndNeverCode() {
        String text = SourceFacts.extract("com/oreo/modulith/furniture/internal/SeatEngine.java", JAVA).stream()
                .map(p -> p.reference() + p.title() + p.text()).collect(Collectors.joining());
        for (String fact : List.of("seat.height (number, default 0.5)", "enabled (true/false)", "fade-stay (whole number, default 40)", "sofa", "chair",
                "mode: FAST, SLOW", "Seat height must be 0 to 3", "furniture: seat engine"))
            assertTrue(text.contains(fact), fact + " missing in " + text);
        for (String secret : List.of("proprietaryFormula", "42", "Secret design", "private remark", "void", "SeatEngine", "getDouble"))
            assertFalse(text.contains(secret), secret);
    }

    @Test void skipsLicenceCode() {
        for (String path : List.of("com/oreo/modulith/util/LicenseCheck.java", "com/oreo/modulith/licensing/Key.java"))
            assertTrue(SourceFacts.extract(path, JAVA).isEmpty(), path);
    }

    @Test void indexesPublishedFilesSourceFactsAndNoCredentials(@TempDir Path root) throws Exception {
        Path docs = Files.createDirectories(root.resolve("docs")), source = Files.createDirectories(root.resolve("src/modulith/furniture/internal"));
        Files.writeString(docs.resolve("guide.md"), "# Guide\nintro\n## Seats\nSet the height.\n```yaml\n# not a heading\n```\n## Old\nwrong command\n## Keys\ntoken: ghp_" + "a1".repeat(15));
        Files.writeString(docs.resolve("page.html"), "<title>Page</title><nav>menu noise</nav><h2>Chairs</h2><p>Sit <b>down</b></p><pre>a:\n  b: 1</pre>");
        Files.writeString(docs.resolve("page-fr.html"), "<title>Page</title><h2>Chaises</h2><p>Assis</p>");
        Files.writeString(docs.resolve("only-fr.html"), "<title>Seul</title><h2>Contents</h2><p>table</p><h2>Lit</h2><p>Dormir</p>");
        Files.writeString(docs.resolve("Leak.java"), JAVA);
        Files.writeString(source.resolve("SeatEngine.java"), JAVA);
        Files.createDirectories(docs.resolve("guis"));
        Files.writeString(docs.resolve("guis/good.yml"), "good_menu:\n  title: Good\n  rows: 1\n  items:\n    a: {slot: 0, material: STONE}");
        Files.writeString(docs.resolve("guis/bad.yml"), "bad_menu:\n  title: Broken\n  rows: 9\n  items: {}");
        Path single = Files.writeString(root.resolve("plugin.yml"), "commands: {z: {}}");
        var passages = BundleBuilder.collect(List.of(docs, single), List.of(root.resolve("src")), java.util.regex.Pattern.compile("Guide > Old"), "1");
        String text = passages.stream().map(p -> p.title() + "\n" + p.text()).collect(Collectors.joining("\n"));
        assertTrue(text.contains("Guide > Seats") && text.contains("# not a heading") && text.contains("commands: {z: {}}"), text);
        assertTrue(text.contains("Page > Chairs") && text.contains("Sit down") && text.contains("a:\n  b: 1"), text);
        assertTrue(text.contains("seat.height") && text.contains("good_menu") && text.contains("Dormir"));
        for (String forbidden : List.of("ghp_", "wrong command", "Broken", "menu noise", "Assis", "table", "proprietaryFormula")) assertFalse(text.contains(forbidden), forbidden);
    }

    @Test void longTextIsSplitWithoutLoss() {
        String line = "word ".repeat(1000);
        var parts = DocumentChunker.split("a.yml", line + "\nend: true");
        assertTrue(parts.size() > 2 && parts.stream().allMatch(p -> p.text().length() <= DocumentChunker.TARGET + 1));
        assertTrue(parts.getLast().text().endsWith("end: true"));
    }
}
