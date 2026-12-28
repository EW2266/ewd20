package io.github.ew2266.d20;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Every translation has exactly the English file's keys, with the same placeholders. */
class LangFilesTest {
    private static final Path DIR = Path.of("src/main/resources/assets/ewd20/lang");
    private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?[^ ]");

    @ParameterizedTest
    @ValueSource(strings = {"zh_cn", "zh_tw", "ja_jp"})
    void matchesEnglish(String lang) throws Exception {
        JsonObject en = read("en_us");
        JsonObject other = read(lang);
        assertEquals(en.keySet(), other.keySet());
        for (String key : en.keySet()) {
            assertEquals(placeholders(en.get(key).getAsString()), placeholders(other.get(key).getAsString()), key);
        }
    }

    /** A stat block's attack is shown through ewd20.attack.<slug> (AttackNames). */
    @Test
    void everyStatBlockAttackHasAName() throws Exception {
        JsonObject en = read("en_us");
        List<Path> files;
        try (Stream<Path> walk = Files.walk(Path.of("src/main/resources/data"))) {
            files = walk.filter(p -> p.toString().contains("stat_block") && p.toString().endsWith(".json")).toList();
        }
        int seen = 0;
        for (Path file : files) {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (!json.has("attacks")) continue;
            for (JsonElement attack : json.getAsJsonArray("attacks")) {
                String name = attack.getAsJsonObject().get("name").getAsString();
                String key = "ewd20.attack." + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
                assertTrue(en.has(key), file + ": " + key);
                assertEquals(name, en.get(key).getAsString());
                seen++;
            }
        }
        assertTrue(seen > 50, "attacks found: " + seen);
    }

    private static JsonObject read(String lang) throws Exception {
        return JsonParser.parseString(Files.readString(DIR.resolve(lang + ".json"))).getAsJsonObject();
    }

    private static List<String> placeholders(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(text);
        while (m.find()) out.add(m.group());
        out.sort(null);
        return out;
    }
}
