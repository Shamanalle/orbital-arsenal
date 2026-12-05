package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.common.model.RecipeCatalog;
import com.kasper.orbitalarsenal.common.model.RecipeDefinition;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

/**
 * Registers configurable Survival crafting recipes from {@code recipes.yml} cleanly into Bukkit.
 */
public final class SurvivalRecipeRegistrar {

    private static final Method MODERN_EXACT_CHOICE_METHOD = findModernExactChoiceMethod();
    private static final Constructor<RecipeChoice.ExactChoice> LEGACY_EXACT_CHOICE_CTOR = findLegacyExactChoiceCtor();

    private final OrbitalArsenalPlugin plugin;
    private final Set<NamespacedKey> registeredKeys = new HashSet<>();

    public SurvivalRecipeRegistrar(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    public void registerAll() {
        unregisterAll();
        if (!plugin.getConfigService().isRecipesEnabled()) {
            return;
        }
        RecipeCatalog catalog = plugin.getConfigService().getRecipeCatalog();
        for (RecipeDefinition def : catalog.enabled()) {
            registerOne(def);
        }
    }

    public void unregisterAll() {
        for (NamespacedKey key : registeredKeys) {
            try {
                Bukkit.removeRecipe(key);
            } catch (Throwable ignored) {
            }
        }
        registeredKeys.clear();
    }

    public void reload() {
        registerAll();
    }

    private void registerOne(RecipeDefinition def) {
        ItemStack result = resolveResultItem(def);
        if (result == null || result.getType().isAir()) {
            return;
        }
        result.setAmount(def.resultAmount());
        NamespacedKey key = new NamespacedKey(plugin, "recipe_" + def.id().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_"));
        try {
            Bukkit.removeRecipe(key);
            if (def.shaped()) {
                ShapedRecipe recipe = new ShapedRecipe(key, result);
                recipe.shape(def.shape().toArray(new String[0]));
                for (Map.Entry<Character, String> entry : def.ingredients().entrySet()) {
                    RecipeChoice choice = resolveIngredientChoice(entry.getValue());
                    if (choice == null) {
                        return;
                    }
                    recipe.setIngredient(entry.getKey(), choice);
                }
                if (Bukkit.addRecipe(recipe)) {
                    registeredKeys.add(key);
                }
            } else {
                ShapelessRecipe recipe = new ShapelessRecipe(key, result);
                for (String ing : def.shapelessIngredients()) {
                    RecipeChoice choice = resolveIngredientChoice(ing);
                    if (choice == null) {
                        return;
                    }
                    recipe.addIngredient(choice);
                }
                if (Bukkit.addRecipe(recipe)) {
                    registeredKeys.add(key);
                }
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("[Recipes] Skipping invalid recipe '" + def.id() + "': " + ex.getMessage());
        }
    }

    private ItemStack resolveResultItem(RecipeDefinition def) {
        String key = def.resultItemKey().trim().toLowerCase(Locale.ROOT);
        RocketItemCatalog cat = plugin.getItemCatalog();
        if ("missile".equals(key)) {
            WarheadClass wc = WarheadClass.fromId(def.warheadClassId());
            if (wc == null || !plugin.getConfigService().getWarheadProfile(wc).craftable()
                    || !plugin.getConfigService().getWarheadCatalog().isEnabled(wc)) {
                return null;
            }
            return cat.createMissile(wc, plugin.getConfigService().getWarheadProfile(wc).defaultMode(), null);
        }
        return switch (key) {
            case "launch_pad", "pad" -> cat.createLaunchPad(null);
            case "designator", "laser" -> cat.createDesignator(null, null);
            case "tablet", "console" -> cat.createTablet(null);
            case "astro_scanner", "scanner" -> cat.createAstroScanner();
            case "evac_beacon", "evac" -> cat.createEvacBeacon(def.resultAmount());
            case "star_flare", "flare" -> cat.createStarFlare(def.resultAmount());
            case "jet_module", "jet" -> cat.createJetModule();
            case "chute_pack", "chute" -> cat.createChutePack();
            case "cargo_beacon", "beacon" -> cat.createCargoBeacon(null);
            case "gravity_grapple", "grapple" -> cat.createGravityGrapple();
            case "space_nectar", "nectar" -> cat.createSpaceNectar(def.resultAmount());
            case "meteor_shard", "shard" -> cat.createMeteorShard(def.resultAmount());
            default -> {
                WarheadClass wc = WarheadClass.fromId(key);
                if (wc != null && plugin.getConfigService().getWarheadProfile(wc).craftable()
                        && plugin.getConfigService().getWarheadCatalog().isEnabled(wc)) {
                    yield cat.createMissile(wc, plugin.getConfigService().getWarheadProfile(wc).defaultMode(), null);
                }
                Material mat = Material.matchMaterial(def.resultItemKey());
                yield mat != null ? new ItemStack(mat, def.resultAmount()) : null;
            }
        };
    }

    private RecipeChoice resolveIngredientChoice(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim();
        if (norm.startsWith("orbitalarsenal:")) {
            String custom = norm.substring("orbitalarsenal:".length()).toLowerCase(Locale.ROOT);
            ItemStack customStack = plugin.getItemCatalog().createByKey(custom, null, null);
            return customStack != null ? createExactChoice(customStack) : null;
        }
        if (norm.startsWith("minecraft:")) {
            norm = norm.substring("minecraft:".length());
        }
        Material mat = Material.matchMaterial(norm.toUpperCase(Locale.ROOT));
        return mat != null ? new RecipeChoice.MaterialChoice(mat) : null;
    }

    /**
     * Cross-version {@link RecipeChoice.ExactChoice} factory: uses Paper 26.x {@code RecipeChoice.exactChoice(List)}
     * when available and falls back to the 1.21.4 constructor otherwise.
     */
    private static RecipeChoice createExactChoice(ItemStack stack) {
        if (MODERN_EXACT_CHOICE_METHOD != null) {
            try {
                Object result = MODERN_EXACT_CHOICE_METHOD.invoke(null, List.of(stack));
                if (result instanceof RecipeChoice choice) {
                    return choice;
                }
            } catch (Throwable ignored) {
            }
        }
        if (LEGACY_EXACT_CHOICE_CTOR != null) {
            try {
                return LEGACY_EXACT_CHOICE_CTOR.newInstance(stack);
            } catch (Throwable ignored) {
            }
        }
        return new RecipeChoice.MaterialChoice(stack.getType());
    }

    private static Method findModernExactChoiceMethod() {
        try {
            return RecipeChoice.class.getMethod("exactChoice", List.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Constructor<RecipeChoice.ExactChoice> findLegacyExactChoiceCtor() {
        try {
            return RecipeChoice.ExactChoice.class.getConstructor(ItemStack.class);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
