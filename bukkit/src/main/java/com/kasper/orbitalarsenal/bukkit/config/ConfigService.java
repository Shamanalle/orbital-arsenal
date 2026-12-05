package com.kasper.orbitalarsenal.bukkit.config;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.RecipeCatalog;
import com.kasper.orbitalarsenal.common.model.RecipeDefinition;
import com.kasper.orbitalarsenal.common.model.WarheadCatalog;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.model.WarheadProfile;
import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Centralized configuration parser for {@code config.yml}, {@code warheads.yml}, and {@code recipes.yml}.
 */
public final class ConfigService {

    private final JavaPlugin plugin;

    private volatile String language = "auto";
    private volatile String stationName = "Vanguard-1";
    private volatile String craftName = "Vanguard-1";
    private volatile String currencySymbol = "$";
    private volatile String currencyFormat = "{symbol}{amount}";

    private volatile boolean resourcePackEnabled = false;
    private volatile boolean resourcePackRequired = false;
    private volatile String resourcePackUrl = "";
    private volatile String resourcePackFallbackUrl = "";
    private volatile String resourcePackSha1 = "";
    private volatile String resourcePackPrompt = "";

    private volatile int maxActiveRockets = 8;
    private volatile int designatorMaxRange = 350;
    private volatile int countdownSeconds = 8;
    private volatile int quickCountdownSeconds = 4;
    private volatile int rollbackDelaySeconds = 180;
    private volatile boolean checkWorldGuard = true;
    private volatile String mainSurvivalWorldName = "world";
    private volatile String orbitWorldName = "space_orbit";

    private volatile int abmDefenseRadius = 220;
    private volatile double abmInterceptProbability = 1.0;

    private volatile int forgeCostJetModule = 3;
    private volatile int forgeCostChutePack = 3;
    private volatile int forgeCostStarFlare = 2;
    private volatile int forgeStarFlareBundleAmount = 3;
    private volatile int forgeCostCargoBeacon = 4;
    private volatile int forgeCostEvacBeacon = 3;
    private volatile int forgeCostAstroScanner = 1;
    private volatile int forgeCostGrapple = 4;
    private volatile int forgeCostRecharge = 1;
    private volatile int jetModuleMaxCharges = 12;
    private volatile int chutePackMaxCharges = 8;
    private volatile int grappleMaxCharges = 12;
    private volatile int grappleMaxRange = 38;

    private volatile double orbitTransferToCost = 3000.0;
    private volatile double orbitTransferReturnCost = 1000.0;
    private volatile int frontierRadius = 10000;

    private volatile int cargoOwnerLockSeconds = 90;
    private volatile int cargoExpireSeconds = 600;

    private volatile int bridgeSaluteCooldownSeconds = 120;
    private volatile String bridgeSaluteWorldName = "world";

    private volatile int asteroidCooldownMinutes = 30;
    private volatile int drillCooldownMinutes = 10;
    private volatile int geodePuzzleCooldownMinutes = 20;
    private volatile int cometCooldownMinutes = 20;
    private volatile int edenCooldownMinutes = 20;
    private volatile int zaryaCooldownMinutes = 30;
    private volatile int monolithCooldownMinutes = 25;
    private volatile int observatoryShowerCooldownMinutes = 10;
    private volatile int scannerRange = 28;
    private volatile int raceRingCount = 10;
    private volatile int dropPodRandomRadius = 2500;
    private volatile int dropPodEntryY = 560;
    private volatile int dropPodChuteY = 220;

    private volatile Set<String> blockedPadWorlds = Set.of("spawn", "space_orbit", "events", "duel_arena", "pvp_arena", "ffa_arena");
    private volatile List<String> blockedWorldPrefixes = List.of("bw_", "bedwars_");
    private volatile Set<String> forcedSafeWorlds = Set.of("spawn", "space_orbit", "events", "duel_arena", "pvp_arena", "ffa_arena");

    private volatile boolean recipesEnabled = true;
    private volatile WarheadCatalog warheadCatalog = WarheadCatalog.defaults();
    private volatile RecipeCatalog recipeCatalog = RecipeCatalog.empty();

    public ConfigService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        plugin.saveDefaultConfig();
        saveBundledIfMissing("warheads.yml");
        saveBundledIfMissing("recipes.yml");
        reload();
    }

    public void reload() {
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();
        applyMainConfig(cfg);
        this.warheadCatalog = loadWarheadsCatalog(cfg);
        this.recipeCatalog = loadRecipesCatalog();
    }

    private void saveBundledIfMissing(String resourcePath) {
        File target = new File(plugin.getDataFolder(), resourcePath);
        if (!target.exists() && plugin.getResource(resourcePath) != null) {
            plugin.saveResource(resourcePath, false);
        }
    }

    private void applyMainConfig(FileConfiguration cfg) {
        this.language = cfg.getString("general.language", cfg.getString("language", "auto")).trim();
        this.stationName = nonBlankOrDefault(cfg.getString("general.station-name"), "Vanguard-1");
        this.craftName = nonBlankOrDefault(cfg.getString("general.craft-name"), stationName);
        this.currencySymbol = nonBlankOrDefault(cfg.getString("economy.currency-symbol"), "$");
        this.currencyFormat = nonBlankOrDefault(cfg.getString("economy.currency-format"), "{symbol}{amount}");

        ConfigurationSection rp = cfg.getConfigurationSection("resource-pack");
        if (rp != null) {
            this.resourcePackEnabled = rp.getBoolean("enabled", false);
            this.resourcePackRequired = rp.getBoolean("required", false);
            this.resourcePackUrl = rp.getString("url", "").trim();
            this.resourcePackFallbackUrl = rp.getString("fallback-url", "").trim();
            this.resourcePackSha1 = rp.getString("sha1", "").trim().toLowerCase(Locale.ROOT);
            this.resourcePackPrompt = rp.getString("prompt", "").trim();
        }

        ConfigurationSection r = cfg.getConfigurationSection("rockets");
        if (r != null) {
            this.maxActiveRockets = Math.max(1, Math.min(32, r.getInt("max-active-rockets", 8)));
            this.designatorMaxRange = Math.max(32, Math.min(800, r.getInt("designator-max-range", 350)));
            this.countdownSeconds = Math.max(2, Math.min(30, r.getInt("countdown-seconds", 8)));
            this.quickCountdownSeconds = Math.max(1, Math.min(15, r.getInt("quick-countdown-seconds", 4)));
            this.rollbackDelaySeconds = Math.max(15, Math.min(3600, r.getInt("rollback-delay-seconds", 180)));
            this.checkWorldGuard = r.getBoolean("check-worldguard", true);
            this.mainSurvivalWorldName = nonBlankOrDefault(r.getString("main-survival-world"), "world");
            this.blockedPadWorlds = lowerSet(r.getStringList("blocked-pad-worlds"),
                    Set.of("spawn", "space_orbit", "events", "duel_arena", "pvp_arena", "ffa_arena"));
            this.blockedWorldPrefixes = lowerList(r.getStringList("blocked-world-prefixes"), List.of("bw_", "bedwars_"));
            this.forcedSafeWorlds = lowerSet(r.getStringList("forced-safe-worlds"),
                    Set.of("spawn", "space_orbit", "events", "duel_arena", "pvp_arena", "ffa_arena"));
        }

        ConfigurationSection abm = cfg.getConfigurationSection("abm-defense");
        if (abm != null) {
            this.abmDefenseRadius = Math.max(32, Math.min(600, abm.getInt("radius", 220)));
            this.abmInterceptProbability = Math.max(0.0, Math.min(1.0, abm.getDouble("intercept-probability", 1.0)));
        }

        ConfigurationSection forge = cfg.getConfigurationSection("astro-forge");
        if (forge != null) {
            this.forgeCostJetModule = Math.max(1, forge.getInt("cost-jet-module", 3));
            this.forgeCostChutePack = Math.max(1, forge.getInt("cost-chute-pack", 3));
            this.forgeCostStarFlare = Math.max(1, forge.getInt("cost-star-flare", 2));
            this.forgeStarFlareBundleAmount = Math.max(1, Math.min(16, forge.getInt("star-flare-bundle-amount", 3)));
            this.forgeCostCargoBeacon = Math.max(1, forge.getInt("cost-cargo-beacon", 4));
            this.forgeCostEvacBeacon = Math.max(1, forge.getInt("cost-evac-beacon", 3));
            this.forgeCostAstroScanner = Math.max(1, forge.getInt("cost-astro-scanner", 1));
            this.forgeCostGrapple = Math.max(1, forge.getInt("cost-grapple", forge.getInt("forge-cost-grapple", 4)));
            this.forgeCostRecharge = Math.max(1, forge.getInt("cost-recharge", 1));
            this.jetModuleMaxCharges = Math.max(1, forge.getInt("jet-module-charges", 12));
            this.chutePackMaxCharges = Math.max(1, forge.getInt("chute-pack-charges", 8));
            this.grappleMaxCharges = Math.max(1, forge.getInt("grapple-max-charges", forge.getInt("grapple-charges", 12)));
            this.grappleMaxRange = Math.max(12, Math.min(80, forge.getInt("grapple-max-range", 38)));
        }

        ConfigurationSection transfer = cfg.getConfigurationSection("orbit-transfer");
        if (transfer != null) {
            this.orbitTransferToCost = Math.max(0.0, transfer.getDouble("to-orbit-cost", 3000.0));
            this.orbitTransferReturnCost = Math.max(0.0, transfer.getDouble("return-cost", 1000.0));
        }

        ConfigurationSection cargo = cfg.getConfigurationSection("cargo-pod");
        if (cargo != null) {
            this.cargoOwnerLockSeconds = Math.max(10, cargo.getInt("owner-lock-seconds", 90));
            this.cargoExpireSeconds = Math.max(60, cargo.getInt("expire-seconds", 600));
        }

        ConfigurationSection bridge = cfg.getConfigurationSection("station-bridge");
        if (bridge != null) {
            this.bridgeSaluteCooldownSeconds = Math.max(10, bridge.getInt("salute-cooldown-seconds", 120));
            this.bridgeSaluteWorldName = nonBlankOrDefault(bridge.getString("salute-world"), mainSurvivalWorldName);
        }

        ConfigurationSection sp = cfg.getConfigurationSection("space-orbit");
        if (sp != null) {
            this.orbitWorldName = nonBlankOrDefault(sp.getString("world-name"), "space_orbit");
            this.frontierRadius = Math.max(1000, Math.min(50000, sp.getInt("frontier-radius", 10000)));
            this.asteroidCooldownMinutes = Math.max(1, sp.getInt("asteroid-harvest-cooldown-minutes", 30));
            this.drillCooldownMinutes = Math.max(1, sp.getInt("drill-cooldown-minutes", 10));
            this.geodePuzzleCooldownMinutes = Math.max(1, sp.getInt("geode-puzzle-cooldown-minutes", 20));
            this.cometCooldownMinutes = Math.max(1, sp.getInt("comet-cooldown-minutes", 20));
            this.edenCooldownMinutes = Math.max(1, sp.getInt("eden-cooldown-minutes", 20));
            this.zaryaCooldownMinutes = Math.max(1, sp.getInt("zarya-cooldown-minutes", 30));
            this.monolithCooldownMinutes = Math.max(1, sp.getInt("monolith-cooldown-minutes", 25));
            this.observatoryShowerCooldownMinutes = Math.max(1, sp.getInt("observatory-shower-cooldown-minutes", 10));
            this.scannerRange = Math.max(12, Math.min(96, sp.getInt("scanner-range", 28)));
            this.raceRingCount = Math.max(4, Math.min(24, sp.getInt("race-ring-count", 10)));
            this.dropPodRandomRadius = Math.max(250, Math.min(20000, sp.getInt("drop-pod-random-radius", 2500)));
            this.dropPodEntryY = Math.max(200, Math.min(1200, sp.getInt("drop-pod-entry-y", 560)));
            this.dropPodChuteY = Math.max(90, Math.min(dropPodEntryY - 40, sp.getInt("drop-pod-chute-y", 220)));
        }
    }

    private WarheadCatalog loadWarheadsCatalog(FileConfiguration mainCfg) {
        File file = new File(plugin.getDataFolder(), "warheads.yml");
        YamlConfiguration yaml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        ConfigurationSection root = yaml.getConfigurationSection("warheads");
        if (root == null) {
            root = yaml;
        }
        ConfigurationSection fallbackRoot = mainCfg.getConfigurationSection("warheads");

        Map<WarheadClass, WarheadProfile> map = new EnumMap<>(WarheadClass.class);
        for (WarheadClass wc : WarheadClass.values()) {
            WarheadProfile def = WarheadProfile.defaults(wc);
            ConfigurationSection sec = root.getConfigurationSection(wc.id());
            if (sec == null && fallbackRoot != null) {
                sec = fallbackRoot.getConfigurationSection(wc.id());
            }
            if (sec == null) {
                map.put(wc, def);
                continue;
            }
            boolean enabled = sec.getBoolean("enabled", def.enabled());
            int radius = Math.max(0, sec.getInt("radius", def.radius()));
            double dmgMult = Math.max(0.0, sec.getDouble("damage-multiplier", def.damageMultiplier()));
            double power = Math.max(0.0, sec.getDouble("power", def.power()));
            int mushroomHeight = Math.max(0, sec.getInt("mushroom-height", def.mushroomHeight()));
            double flightSeconds = Math.max(2.0, sec.getDouble("flight-seconds", def.flightSeconds()));
            int submunitions = Math.max(0, sec.getInt("submunitions", def.submunitions()));
            double launchCost = Math.max(0.0, sec.getDouble("launch-cost", def.launchCost()));
            int cooldownSec = Math.max(0, sec.getInt("cooldown-seconds", def.cooldownSeconds()));
            ImpactMode defaultMode = ImpactMode.fromId(sec.getString("default-mode"), def.defaultMode());
            boolean craftable = sec.getBoolean("craftable", def.craftable());

            map.put(wc, new WarheadProfile(
                    wc, enabled, radius, dmgMult, power, mushroomHeight,
                    flightSeconds, submunitions, launchCost, cooldownSec, defaultMode, craftable
            ));
        }
        return WarheadCatalog.of(map);
    }

    private RecipeCatalog loadRecipesCatalog() {
        File file = new File(plugin.getDataFolder(), "recipes.yml");
        if (!file.exists()) {
            this.recipesEnabled = true;
            return RecipeCatalog.empty();
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.recipesEnabled = yaml.getBoolean("enabled", true);
        ConfigurationSection sec = yaml.getConfigurationSection("recipes");
        if (sec == null) {
            return RecipeCatalog.empty();
        }
        List<RecipeDefinition> defs = new ArrayList<>();
        for (String id : sec.getKeys(false)) {
            ConfigurationSection r = sec.getConfigurationSection(id);
            if (r == null) {
                continue;
            }
            String result = r.getString("result", "");
            if (result.isBlank()) {
                continue;
            }
            String warheadId = r.getString("warhead", "");
            int amount = Math.max(1, r.getInt("amount", 1));
            boolean enabled = r.getBoolean("enabled", true);
            String type = r.getString("type", "shaped").trim().toLowerCase(Locale.ROOT);
            if ("shapeless".equals(type)) {
                List<String> list = r.getStringList("ingredients");
                defs.add(RecipeDefinition.shapeless(id, result, warheadId, amount, enabled, list));
            } else {
                List<String> shape = r.getStringList("shape");
                Map<Character, String> ing = new LinkedHashMap<>();
                ConfigurationSection ingSec = r.getConfigurationSection("ingredients");
                if (ingSec != null) {
                    for (String k : ingSec.getKeys(false)) {
                        if (k.length() == 1) {
                            String mat = ingSec.getString(k, "");
                            if (!mat.isBlank()) {
                                ing.put(k.charAt(0), mat.trim());
                            }
                        }
                    }
                }
                defs.add(RecipeDefinition.shaped(id, result, warheadId, amount, enabled, shape, ing));
            }
        }
        return RecipeCatalog.of(defs);
    }

    public String formatCurrency(double amount) {
        double safe = (Double.isFinite(amount) && amount >= 0.0) ? amount : 0.0;
        double rounded = BigDecimal.valueOf(safe).setScale(2, RoundingMode.HALF_UP).doubleValue();
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.US);
        sym.setGroupingSeparator(' ');
        sym.setDecimalSeparator('.');
        String formattedNum = Math.abs(rounded - Math.rint(rounded)) <= 1.0e-6
                ? new DecimalFormat("#,##0", sym).format(Math.round(rounded))
                : new DecimalFormat("#,##0.##", sym).format(rounded);
        return currencyFormat
                .replace("{symbol}", currencySymbol)
                .replace("{amount}", formattedNum);
    }

    private static String nonBlankOrDefault(String raw, String fallback) {
        return (raw != null && !raw.isBlank()) ? raw.trim() : fallback;
    }

    private static Set<String> lowerSet(List<String> raw, Set<String> fallback) {
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        Set<String> out = new HashSet<>();
        for (String s : raw) {
            if (s != null && !s.isBlank()) {
                out.add(s.trim().toLowerCase(Locale.ROOT));
            }
        }
        return out.isEmpty() ? fallback : Set.copyOf(out);
    }

    private static List<String> lowerList(List<String> raw, List<String> fallback) {
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        return raw.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .toList();
    }

    // ─── Getters ───

    public String getLanguage() { return language; }
    public String getStationName() { return stationName; }
    public String getCraftName() { return craftName; }
    public String getCurrencySymbol() { return currencySymbol; }
    public String getCurrencyFormat() { return currencyFormat; }

    public boolean isResourcePackEnabled() { return resourcePackEnabled; }
    public boolean isResourcePackRequired() { return resourcePackRequired; }
    public String getResourcePackUrl() { return resourcePackUrl; }
    public String getResourcePackFallbackUrl() { return resourcePackFallbackUrl; }
    public String getResourcePackSha1() { return resourcePackSha1; }
    public String getResourcePackPrompt() { return resourcePackPrompt; }

    public int getMaxActiveRockets() { return maxActiveRockets; }
    public int getDesignatorMaxRange() { return designatorMaxRange; }
    public int getCountdownSeconds() { return countdownSeconds; }
    public int getQuickCountdownSeconds() { return quickCountdownSeconds; }
    public int getRollbackDelaySeconds() { return rollbackDelaySeconds; }
    public boolean isWorldGuardCheckEnabled() { return checkWorldGuard; }
    public String getMainSurvivalWorldName() { return mainSurvivalWorldName; }
    public String getOrbitWorldName() { return orbitWorldName; }

    public int getAbmDefenseRadius() { return abmDefenseRadius; }
    public double getAbmInterceptProbability() { return abmInterceptProbability; }

    public int getForgeCostJetModule() { return forgeCostJetModule; }
    public int getForgeCostChutePack() { return forgeCostChutePack; }
    public int getForgeCostStarFlare() { return forgeCostStarFlare; }
    public int getForgeStarFlareBundleAmount() { return forgeStarFlareBundleAmount; }
    public int getForgeCostCargoBeacon() { return forgeCostCargoBeacon; }
    public int getForgeCostEvacBeacon() { return forgeCostEvacBeacon; }
    public int getForgeCostAstroScanner() { return forgeCostAstroScanner; }
    public int getForgeCostGrapple() { return forgeCostGrapple; }
    public int getForgeCostRecharge() { return forgeCostRecharge; }
    public int getJetModuleMaxCharges() { return jetModuleMaxCharges; }
    public int getChutePackMaxCharges() { return chutePackMaxCharges; }
    public int getGrappleMaxCharges() { return grappleMaxCharges; }
    public int getGrappleMaxRange() { return grappleMaxRange; }

    public double getOrbitTransferToCost() { return orbitTransferToCost; }
    public double getOrbitTransferReturnCost() { return orbitTransferReturnCost; }
    public int getFrontierRadius() { return frontierRadius; }

    public int getCargoOwnerLockSeconds() { return cargoOwnerLockSeconds; }
    public int getCargoExpireSeconds() { return cargoExpireSeconds; }

    public int getBridgeSaluteCooldownSeconds() { return bridgeSaluteCooldownSeconds; }
    public String getBridgeSaluteWorldName() { return bridgeSaluteWorldName; }

    public int getAsteroidCooldownMinutes() { return asteroidCooldownMinutes; }
    public int getDrillCooldownMinutes() { return drillCooldownMinutes; }
    public int getGeodePuzzleCooldownMinutes() { return geodePuzzleCooldownMinutes; }
    public int getCometCooldownMinutes() { return cometCooldownMinutes; }
    public int getEdenCooldownMinutes() { return edenCooldownMinutes; }
    public int getZaryaCooldownMinutes() { return zaryaCooldownMinutes; }
    public int getMonolithCooldownMinutes() { return monolithCooldownMinutes; }
    public int getObservatoryShowerCooldownMinutes() { return observatoryShowerCooldownMinutes; }
    public int getScannerRange() { return scannerRange; }
    public int getRaceRingCount() { return raceRingCount; }
    public int getDropPodRandomRadius() { return dropPodRandomRadius; }
    public int getDropPodEntryY() { return dropPodEntryY; }
    public int getDropPodChuteY() { return dropPodChuteY; }

    public boolean isRecipesEnabled() { return recipesEnabled; }
    public WarheadCatalog getWarheadCatalog() { return warheadCatalog; }
    public RecipeCatalog getRecipeCatalog() { return recipeCatalog; }

    public WarheadProfile getWarheadProfile(WarheadClass wc) {
        return warheadCatalog.get(wc);
    }

    public int getWarheadRadius(WarheadClass wc) {
        return getWarheadProfile(wc).radius();
    }

    public double getWarheadPower(WarheadClass wc) {
        return getWarheadProfile(wc).power();
    }

    public int getWarheadMushroomHeight(WarheadClass wc) {
        return getWarheadProfile(wc).mushroomHeight();
    }

    public double getWarheadFlightSeconds(WarheadClass wc) {
        return getWarheadProfile(wc).flightSeconds();
    }

    public int getMirvSubmunitionCount() {
        return Math.max(4, Math.min(24, getWarheadProfile(WarheadClass.MIRV).submunitions()));
    }

    public int getClusterSubmunitionCount() {
        return Math.max(8, Math.min(64, getWarheadProfile(WarheadClass.CLUSTER).submunitions()));
    }

    public boolean isWorldBlockedForPads(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return true;
        }
        String lower = worldName.toLowerCase(Locale.ROOT);
        if (blockedPadWorlds.contains(lower)) {
            return true;
        }
        for (String prefix : blockedWorldPrefixes) {
            if (lower.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public boolean isWorldForcedSafe(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return true;
        }
        String lower = worldName.toLowerCase(Locale.ROOT);
        if (forcedSafeWorlds.contains(lower)) {
            return true;
        }
        for (String prefix : blockedWorldPrefixes) {
            if (lower.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
