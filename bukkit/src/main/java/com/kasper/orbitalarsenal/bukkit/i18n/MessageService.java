package com.kasper.orbitalarsenal.bukkit.i18n;

import com.kasper.orbitalarsenal.bukkit.config.ConfigService;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Bilingual localization service loading {@code lang/en_US.yml} and {@code lang/ru_RU.yml}
 * with {@code language: auto | en_US | ru_RU}, per-player locale resolution, and {@code {placeholder}} substitution.
 */
public final class MessageService {

    public static final String LOCALE_EN = "en_US";
    public static final String LOCALE_RU = "ru_RU";

    private final JavaPlugin plugin;
    private final ConfigService config;
    private volatile Map<String, String> enMessages = Map.of();
    private volatile Map<String, String> ruMessages = Map.of();

    public MessageService(JavaPlugin plugin, ConfigService config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void load() {
        saveLangIfMissing("lang/en_US.yml");
        saveLangIfMissing("lang/ru_RU.yml");
        reload();
    }

    public void reload() {
        this.enMessages = loadMergedLang("lang/en_US.yml");
        this.ruMessages = loadMergedLang("lang/ru_RU.yml");
    }

    private void saveLangIfMissing(String resourcePath) {
        File out = new File(plugin.getDataFolder(), resourcePath);
        if (!out.exists() && plugin.getResource(resourcePath) != null) {
            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            plugin.saveResource(resourcePath, false);
        }
    }

    private Map<String, String> loadMergedLang(String resourcePath) {
        Map<String, String> merged = new HashMap<>();
        try (InputStream bundled = plugin.getResource(resourcePath)) {
            if (bundled != null) {
                YamlConfiguration defYaml = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(bundled, StandardCharsets.UTF_8));
                flatten(defYaml, merged);
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("[i18n] Failed to load bundled " + resourcePath + ": " + ex.getMessage());
        }
        File diskFile = new File(plugin.getDataFolder(), resourcePath);
        if (diskFile.exists()) {
            YamlConfiguration diskYaml = YamlConfiguration.loadConfiguration(diskFile);
            flatten(diskYaml, merged);
        }
        return Map.copyOf(merged);
    }

    private static void flatten(YamlConfiguration yaml, Map<String, String> out) {
        for (String key : yaml.getKeys(true)) {
            if (yaml.isConfigurationSection(key)) {
                continue;
            }
            String val = yaml.getString(key);
            if (val != null) {
                out.put(key, val);
            }
        }
    }

    public String resolveLocale(CommandSender viewer) {
        String configured = config.getLanguage();
        if (configured != null) {
            String norm = configured.trim().toLowerCase(Locale.ROOT);
            if (norm.equals("ru") || norm.equals("ru_ru")) {
                return LOCALE_RU;
            }
            if (norm.equals("en") || norm.equals("en_us")) {
                return LOCALE_EN;
            }
        }
        if (viewer instanceof Player player) {
            Locale loc = player.locale();
            if (loc != null && "ru".equalsIgnoreCase(loc.getLanguage())) {
                return LOCALE_RU;
            }
        }
        return LOCALE_EN;
    }

    public boolean isRussian(CommandSender viewer) {
        return LOCALE_RU.equals(resolveLocale(viewer));
    }

    public String raw(CommandSender viewer, String key) {
        return rawForLocale(resolveLocale(viewer), key);
    }

    public String raw(CommandSender viewer, String key, Map<String, String> placeholders) {
        return applyPlaceholders(raw(viewer, key), placeholders);
    }

    public String raw(CommandSender viewer, String key, Object... kv) {
        return applyPlaceholders(raw(viewer, key), toMap(kv));
    }

    public String rawForLocale(String localeCode, String key) {
        if (key == null) {
            return "";
        }
        Map<String, String> primary = LOCALE_RU.equals(localeCode) ? ruMessages : enMessages;
        String value = primary.get(key);
        if (value == null) {
            value = enMessages.get(key);
        }
        if (value == null) {
            return key;
        }
        return value
                .replace("{station}", config.getStationName())
                .replace("{craft}", config.getCraftName());
    }

    public Component text(CommandSender viewer, String key, TextColor color, Object... kv) {
        return Component.text(raw(viewer, key, kv), color != null ? color : ChatUi.SAND);
    }

    public Component rail(CommandSender viewer, String labelKey, String value, TextColor valueColor) {
        return ChatUi.rail(raw(viewer, labelKey), value, valueColor);
    }

    public Component header(CommandSender viewer, String titleKey, String subtitleKey, Object... kv) {
        String title = raw(viewer, titleKey, kv);
        String sub = (subtitleKey != null && !subtitleKey.isBlank()) ? raw(viewer, subtitleKey, kv) : null;
        return ChatUi.header("", title, sub);
    }

    public void send(CommandSender viewer, String key, TextColor color, Object... kv) {
        if (viewer != null) {
            viewer.sendMessage(text(viewer, key, color, kv));
        }
    }

    public void sendRail(CommandSender viewer, String key, TextColor color, Object... kv) {
        if (viewer != null) {
            viewer.sendMessage(ChatUi.railText(raw(viewer, key, kv), color != null ? color : ChatUi.SAND));
        }
    }

    // ─── Localized domain catalog names ───

    public String warheadDisplayName(CommandSender viewer, WarheadClass wc) {
        if (wc == null) {
            return "";
        }
        return raw(viewer, "warheads." + wc.id() + ".name");
    }

    public String warheadShortTitle(CommandSender viewer, WarheadClass wc) {
        if (wc == null) {
            return "";
        }
        return raw(viewer, "warheads." + wc.id() + ".short");
    }

    public String warheadCategory(CommandSender viewer, WarheadClass wc) {
        if (wc == null) {
            return "";
        }
        return raw(viewer, "warheads." + wc.id() + ".category");
    }

    public String warheadDescription(CommandSender viewer, WarheadClass wc) {
        if (wc == null) {
            return "";
        }
        return raw(viewer, "warheads." + wc.id() + ".description");
    }

    public String impactModeName(CommandSender viewer, ImpactMode mode) {
        if (mode == null) {
            return "";
        }
        return raw(viewer, "modes." + mode.id() + ".name");
    }

    public String impactModeDescription(CommandSender viewer, ImpactMode mode) {
        if (mode == null) {
            return "";
        }
        return raw(viewer, "modes." + mode.id() + ".description");
    }

    public String biomeName(CommandSender viewer, SpaceFrontierField.FrontierBiome biome) {
        if (biome == null) {
            return raw(viewer, "frontier.biomes.hub");
        }
        return raw(viewer, "frontier.biomes." + biome.id());
    }

    public static String applyPlaceholders(String template, Map<String, String> placeholders) {
        if (template == null || placeholders == null || placeholders.isEmpty()) {
            return template != null ? template : "";
        }
        String out = template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String k = entry.getKey();
            if (k != null) {
                out = out.replace("{" + k + "}", entry.getValue() != null ? entry.getValue() : "");
            }
        }
        return out;
    }

    private static Map<String, String> toMap(Object... kv) {
        if (kv == null || kv.length < 2) {
            return Map.of();
        }
        Map<String, String> map = new HashMap<>(kv.length / 2);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i] != null) {
                map.put(String.valueOf(kv[i]), kv[i + 1] != null ? String.valueOf(kv[i + 1]) : "");
            }
        }
        return map;
    }
}
