package io.github.ew2266.d20.rules;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Enforces the rules/ contract: no Minecraft, NeoForge or Mojang imports. */
class RulesPurityTest {
    private static final Path RULES = Path.of("src/main/java/io/github/ew2266/d20/rules");

    @Test
    void rulesHaveNoGameImports() throws IOException {
        // Files.walk throws if the directory is missing, and the count guards against an empty scan.
        try (Stream<Path> files = Files.walk(RULES)) {
            List<Path> sources = files.filter(p -> p.toString().endsWith(".java")).toList();
            assertTrue(sources.size() >= 20, "expected the rules/ sources under " + RULES + ", found " + sources.size());
            List<String> offenders = sources.stream()
                .filter(p -> {
                    try {
                        return Files.readAllLines(p).stream().anyMatch(l -> l.matches(
                            "\\s*import\\s+(static\\s+)?(net\\.minecraft|net\\.neoforged|com\\.mojang)\\..*"));
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                })
                .map(Path::toString).toList();
            assertTrue(offenders.isEmpty(), "rules/ must stay pure Java, offenders: " + offenders);
        }
    }
}
