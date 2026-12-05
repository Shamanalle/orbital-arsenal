package com.kasper.orbitalarsenal.common.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Platform-independent Survival crafting recipe model loaded from {@code recipes.yml}.
 */
public record RecipeDefinition(
        String id,
        String resultItemKey,
        String warheadClassId,
        int resultAmount,
        boolean enabled,
        boolean shaped,
        List<String> shape,
        Map<Character, String> ingredients,
        List<String> shapelessIngredients
) {

    public RecipeDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(resultItemKey, "resultItemKey");
        if (id.isBlank()) {
            throw new IllegalArgumentException("Recipe id must not be blank");
        }
        resultAmount = Math.max(1, Math.min(64, resultAmount));
        shape = shape != null ? List.copyOf(shape) : List.of();
        ingredients = ingredients != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(ingredients))
                : Map.of();
        shapelessIngredients = shapelessIngredients != null ? List.copyOf(shapelessIngredients) : List.of();
    }

    public static RecipeDefinition shaped(
            String id,
            String resultItemKey,
            String warheadClassId,
            int resultAmount,
            boolean enabled,
            List<String> shape,
            Map<Character, String> ingredients
    ) {
        return new RecipeDefinition(id, resultItemKey, warheadClassId, resultAmount, enabled, true, shape, ingredients, List.of());
    }

    public static RecipeDefinition shapeless(
            String id,
            String resultItemKey,
            String warheadClassId,
            int resultAmount,
            boolean enabled,
            List<String> shapelessIngredients
    ) {
        return new RecipeDefinition(id, resultItemKey, warheadClassId, resultAmount, enabled, false, List.of(), Map.of(), shapelessIngredients);
    }

    public boolean isValid() {
        if (!enabled || resultItemKey.isBlank()) {
            return false;
        }
        if (shaped) {
            if (shape.isEmpty() || shape.size() > 3 || ingredients.isEmpty()) {
                return false;
            }
            for (String row : shape) {
                if (row == null || row.isEmpty() || row.length() > 3) {
                    return false;
                }
                for (int i = 0; i < row.length(); i++) {
                    char c = row.charAt(i);
                    if (c != ' ' && !ingredients.containsKey(c)) {
                        return false;
                    }
                }
            }
            return true;
        }
        return !shapelessIngredients.isEmpty() && shapelessIngredients.size() <= 9;
    }
}
