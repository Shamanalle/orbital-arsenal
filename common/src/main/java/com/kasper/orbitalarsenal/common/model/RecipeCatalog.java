package com.kasper.orbitalarsenal.common.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable catalog of Survival crafting recipes configured via {@code recipes.yml}.
 */
public final class RecipeCatalog {

    private static final RecipeCatalog EMPTY = new RecipeCatalog(Map.of());

    private final Map<String, RecipeDefinition> recipes;

    private RecipeCatalog(Map<String, RecipeDefinition> recipes) {
        this.recipes = Collections.unmodifiableMap(recipes);
    }

    public static RecipeCatalog empty() {
        return EMPTY;
    }

    public static RecipeCatalog of(Collection<RecipeDefinition> defs) {
        if (defs == null || defs.isEmpty()) {
            return EMPTY;
        }
        Map<String, RecipeDefinition> map = new LinkedHashMap<>();
        for (RecipeDefinition def : defs) {
            if (def != null) {
                map.put(def.id().toLowerCase(Locale.ROOT), def);
            }
        }
        return new RecipeCatalog(map);
    }

    public RecipeDefinition get(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return recipes.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public Collection<RecipeDefinition> all() {
        return recipes.values();
    }

    public List<RecipeDefinition> enabled() {
        return recipes.values().stream()
                .filter(RecipeDefinition::isValid)
                .toList();
    }

    public List<RecipeDefinition> findByResult(String itemKey) {
        if (itemKey == null || itemKey.isBlank()) {
            return List.of();
        }
        String norm = itemKey.trim().toLowerCase(Locale.ROOT);
        return recipes.values().stream()
                .filter(def -> def.resultItemKey().toLowerCase(Locale.ROOT).equals(norm))
                .toList();
    }

    public int size() {
        return recipes.size();
    }
}
