package com.kasper.orbitalarsenal.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField.FrontierBiome;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Release hygiene & invariant verification across the OrbitalArsenal repository:
 * zero brand leakage, zero platform imports in {@code :common}, standalone {@code plugin.yml},
 * complete {@code warheads.yml} & {@code recipes.yml}, bilingual i18n parity, and player-facing {@code CHANGELOG.md}.
 */
final class BrandLeakAndI18nTest {

    private static final Set<String> EXCLUDED_DIRS = Set.of(
            "reference", "build", ".gradle", ".git", "__pycache__"
    );

    private static final Set<String> EXCLUDED_ROOT_FILES = Set.of(
            "AGENTS.md", "PROMPT.md", "CLAUDE.md"
    );

    private static final Set<String> BINARY_EXTENSIONS = Set.of(
            ".png", ".jpg", ".jpeg", ".gif", ".ico", ".ogg", ".wav",
            ".jar", ".zip", ".gz", ".bin", ".pyc", ".class", ".webp"
    );

    // Assembled dynamically so this test source itself contains zero raw forbidden brand strings
    private static final List<String> FORBIDDEN_TERMS = List.of(
            String.join("", "ad", "resteya"),
            String.join("", "ad", "rasteya"),
            String.join("", "ад", "растея"),
            String.join("", "ad", "rasteya", ".lol"),
            String.join("", "discord.gg/", "ZbuNnSx7TM"),
            String.join("", "шек", "ел"),
            "\u20AA",
            String.join("", "кар", "ат"),
            "\u25C6",
            String.join("", "икр", "ян"),
            String.join("", "ru.", "ad", "resteya"),
            String.join("", "Kasper", "IsQuasar"),
            String.join("", "Co-Authored", "-By"),
            String.join("", "Claude", "-Session"),
            String.join("", "Generated", " with")
    );

    private static Path locateRepoRoot() {
        Path cur = Path.of("").toAbsolutePath().normalize();
        while (cur != null) {
            if (Files.isRegularFile(cur.resolve("settings.gradle"))
                    && Files.isDirectory(cur.resolve("common"))
                    && Files.isDirectory(cur.resolve("bukkit"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        throw new IllegalStateException("Could not locate OrbitalArsenal repository root from " + Path.of("").toAbsolutePath());
    }

    @Test
    void zeroBrandLeaksAcrossRepository() throws IOException {
        Path root = locateRepoRoot();
        List<String> violations = new ArrayList<>();
        int scannedFiles = 0;

        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> files = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> !isExcluded(root, p))
                    .toList();

            for (Path file : files) {
                if (hasBinaryExtension(file)) {
                    continue;
                }
                String content = Files.readString(file, StandardCharsets.UTF_8);
                String lower = content.toLowerCase(Locale.ROOT);
                scannedFiles++;
                for (String term : FORBIDDEN_TERMS) {
                    if (lower.contains(term.toLowerCase(Locale.ROOT))) {
                        violations.add(root.relativize(file) + " contains forbidden token [" + term + "]");
                    }
                }
            }
        }

        assertTrue(scannedFiles >= 50, "Expected to scan at least 50 repository text files, got " + scannedFiles);
        assertTrue(violations.isEmpty(), "Brand/trailer leak violations found:\n" + String.join("\n", violations));
    }

    @Test
    void commonModuleHasZeroBukkitPaperOrKyoriImports() throws IOException {
        Path commonMain = locateRepoRoot().resolve("common/src/main/java");
        assertTrue(Files.isDirectory(commonMain));

        List<String> forbiddenPrefixes = List.of("org.bukkit", "io.papermc", "net.kyori");
        List<String> violations = new ArrayList<>();
        int javaCount = 0;

        try (Stream<Path> walk = Files.walk(commonMain)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                javaCount++;
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    for (String pkg : forbiddenPrefixes) {
                        if (line.contains(pkg)) {
                            violations.add(commonMain.relativize(file) + ":" + (i + 1) + " -> " + line.trim());
                        }
                    }
                }
            }
        }

        assertTrue(javaCount >= 10, "Expected >= 10 Java sources in :common");
        assertTrue(violations.isEmpty(), "Forbidden platform imports in :common:\n" + String.join("\n", violations));
    }

    @Test
    void pluginYmlEnforcesStartupLoadZeroHardDependsAndValidSoftDepend() throws IOException {
        Path pluginYml = locateRepoRoot().resolve("bukkit/src/main/resources/plugin.yml");
        assertTrue(Files.isRegularFile(pluginYml));

        String raw = Files.readString(pluginYml, StandardCharsets.UTF_8);
        Map<String, String> flat = parseSimpleYamlMap(raw);

        assertEquals("OrbitalArsenal", flat.get("name"));
        assertEquals("STARTUP", flat.get("load"), "plugin.yml must declare load: STARTUP for built-in ChunkGenerator");
        assertEquals("com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin", flat.get("main"));

        // Ensure NO top-level depend: key exists
        for (String line : raw.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            assertFalse(line.startsWith("depend:"), "plugin.yml must NEVER declare hard depend:");
        }

        String softDepend = flat.get("softdepend");
        assertNotNull(softDepend, "plugin.yml must declare softdepend");
        for (String expectedSoft : List.of("Vault", "WorldGuard", "Multiverse-Core", "ViaVersion", "PlaceholderAPI", "Essentials")) {
            assertTrue(softDepend.contains(expectedSoft),
                    "plugin.yml softdepend must include optional integration: " + expectedSoft);
        }
    }

    @Test
    void warheadsYmlDefinesAll15WarheadsAndRecipesYmlIsValidNonEmptyYaml() throws IOException {
        Path root = locateRepoRoot();

        // warheads.yml
        Path warheadsFile = root.resolve("bukkit/src/main/resources/warheads.yml");
        assertTrue(Files.isRegularFile(warheadsFile));
        Map<String, String> warheads = parseSimpleYamlMap(Files.readString(warheadsFile, StandardCharsets.UTF_8));
        assertEquals(15, WarheadClass.values().length);
        for (WarheadClass wc : WarheadClass.values()) {
            String prefix = "warheads." + wc.id() + ".";
            assertNotNull(warheads.get(prefix + "enabled"), "Missing enabled for warhead " + wc.id());
            assertNotNull(warheads.get(prefix + "radius"), "Missing radius for warhead " + wc.id());
            assertNotNull(warheads.get(prefix + "power"), "Missing power for warhead " + wc.id());
            assertNotNull(warheads.get(prefix + "flight-seconds"), "Missing flight-seconds for warhead " + wc.id());
            assertNotNull(warheads.get(prefix + "default-mode"), "Missing default-mode for warhead " + wc.id());
        }

        // recipes.yml
        Path recipesFile = root.resolve("bukkit/src/main/resources/recipes.yml");
        assertTrue(Files.isRegularFile(recipesFile));
        String recipesRaw = Files.readString(recipesFile, StandardCharsets.UTF_8);
        assertFalse(recipesRaw.isBlank());
        Map<String, String> recipes = parseSimpleYamlMap(recipesRaw);
        assertEquals("true", recipes.get("enabled"), "recipes.yml should be enabled by default");
        long recipeResults = recipes.keySet().stream()
                .filter(k -> k.startsWith("recipes.") && k.endsWith(".result"))
                .count();
        assertTrue(recipeResults >= 5, "recipes.yml must define multiple Survival crafting recipes, found " + recipeResults);
    }

    @Test
    void englishAndRussianLocalizationBundlesHaveExactMatchingNonEmptyKeys() throws IOException {
        Path root = locateRepoRoot();
        Map<String, String> en = parseSimpleYamlMap(
                Files.readString(root.resolve("bukkit/src/main/resources/lang/en_US.yml"), StandardCharsets.UTF_8));
        Map<String, String> ru = parseSimpleYamlMap(
                Files.readString(root.resolve("bukkit/src/main/resources/lang/ru_RU.yml"), StandardCharsets.UTF_8));

        assertTrue(en.size() >= 100, "en_US.yml must have comprehensive localization keys, got " + en.size());
        assertEquals(en.keySet(), ru.keySet(), "en_US.yml and ru_RU.yml must define identical key sets");

        for (Map.Entry<String, String> entry : en.entrySet()) {
            assertFalse(entry.getValue().isBlank(), "en_US.yml key must not be blank: " + entry.getKey());
        }
        for (Map.Entry<String, String> entry : ru.entrySet()) {
            assertFalse(entry.getValue().isBlank(), "ru_RU.yml key must not be blank: " + entry.getKey());
        }

        // Verify all domain enums have localized keys
        for (WarheadClass wc : WarheadClass.values()) {
            for (String field : List.of("name", "short", "category", "description")) {
                assertTrue(en.containsKey("warheads." + wc.id() + "." + field),
                        "Missing warhead i18n key: warheads." + wc.id() + "." + field);
            }
        }
        for (ImpactMode mode : ImpactMode.values()) {
            assertTrue(en.containsKey("modes." + mode.id() + ".name"));
            assertTrue(en.containsKey("modes." + mode.id() + ".description"));
        }
        assertTrue(en.containsKey("frontier.biomes.hub"));
        for (FrontierBiome biome : FrontierBiome.values()) {
            assertTrue(en.containsKey("frontier.biomes." + biome.id()));
        }
    }

    @Test
    void changelogIsStrictlyPlayerFacingWithNoInternalTechnicalTerms() throws IOException {
        Path changelog = locateRepoRoot().resolve("CHANGELOG.md");
        assertTrue(Files.isRegularFile(changelog));
        String content = Files.readString(changelog, StandardCharsets.UTF_8);
        assertFalse(content.isBlank());

        List<String> forbiddenSubstrings = List.of(
                "JUnit", "Gradle", "shadowJar", "workflow",
                "CraterSnapshotCodec", "OverlappingRollbackOwnership"
        );
        String lower = content.toLowerCase(Locale.ROOT);
        for (String term : forbiddenSubstrings) {
            assertFalse(lower.contains(term.toLowerCase(Locale.ROOT)),
                    "CHANGELOG.md must remain strictly player-facing; found forbidden term: " + term);
        }

        // Word-boundary check for standalone "CI" (so normal words like "cinematic" are allowed)
        Pattern ciPattern = Pattern.compile("\\bCI\\b", Pattern.CASE_INSENSITIVE);
        assertFalse(ciPattern.matcher(content).find(),
                "CHANGELOG.md must not mention internal CI details");
    }

    private static boolean isExcluded(Path root, Path file) {
        Path rel = root.relativize(file);
        if (rel.getNameCount() == 1 && EXCLUDED_ROOT_FILES.contains(rel.getFileName().toString())) {
            return true;
        }
        if (rel.getNameCount() >= 2
                && "docs".equals(rel.getName(0).toString())
                && "images".equals(rel.getName(1).toString())) {
            return true;
        }
        for (Path part : rel) {
            if (EXCLUDED_DIRS.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasBinaryExtension(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String ext : BINARY_EXTENSIONS) {
            if (name.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Minimal zero-dependency indentation-aware YAML flattener for verifying plugin/config/lang YAML files.
     */
    private static Map<String, String> parseSimpleYamlMap(String yaml) {
        Map<String, String> out = new LinkedHashMap<>();
        Deque<int[]> indentStack = new ArrayDeque<>();
        Deque<String> keyStack = new ArrayDeque<>();

        for (String rawLine : yaml.split("\\R")) {
            if (rawLine.isBlank()) {
                continue;
            }
            int indent = 0;
            while (indent < rawLine.length() && rawLine.charAt(indent) == ' ') {
                indent++;
            }
            String trimmed = rawLine.substring(indent).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("-")) {
                continue;
            }

            int colon = findKeyValueColon(trimmed);
            if (colon <= 0) {
                continue;
            }
            String key = stripQuotes(trimmed.substring(0, colon).trim());
            String val = stripInlineComment(trimmed.substring(colon + 1).trim());

            while (!indentStack.isEmpty() && indentStack.peek()[0] >= indent) {
                indentStack.pop();
                keyStack.pop();
            }

            String fullKey = keyStack.isEmpty() ? key : keyStack.peek() + "." + key;
            if (val.isEmpty()) {
                indentStack.push(new int[]{indent});
                keyStack.push(fullKey);
            } else {
                out.put(fullKey, stripQuotes(val));
            }
        }
        return out;
    }

    private static int findKeyValueColon(String line) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            } else if (c == ':' && !inSingle && !inDouble) {
                if (i + 1 == line.length() || line.charAt(i + 1) == ' ') {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String stripInlineComment(String val) {
        if (val.isEmpty()) {
            return "";
        }
        if (val.startsWith("\"") || val.startsWith("'")) {
            return val;
        }
        int hash = val.indexOf(" #");
        return hash >= 0 ? val.substring(0, hash).trim() : val;
    }

    private static String stripQuotes(String s) {
        if (s.length() >= 2) {
            if ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'"))) {
                return s.substring(1, s.length() - 1);
            }
        }
        return s;
    }
}
