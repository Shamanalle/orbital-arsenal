package com.kasper.orbitalarsenal.bukkit.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.logging.Logger;
import org.bukkit.GameRule;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;

/**
 * Cross-version safe GameRule helper supporting Paper/Purpur 1.21.4 through 26.3+
 * without compile-time deprecation warnings or hard linkage to 26.x {@code GameRules}.
 */
public final class CompatGameRules {

    private static final Class<?> MODERN_GAME_RULES_CLASS = findClass("org.bukkit.GameRules");
    private static final Object GAME_RULE_REGISTRY = findGameRuleRegistry();
    private static final Method REGISTRY_GET_METHOD = findRegistryGetMethod();
    private static final Method LEGACY_GET_BY_NAME_METHOD = findLegacyGetByNameMethod();
    private static final Method SET_GAME_RULE_METHOD = findSetGameRuleMethod();
    private static final Method SET_PVP_METHOD = findSetPvpMethod();

    private CompatGameRules() {
    }

    public static void applySpaceOrbitGameRules(World world, Logger logger) {
        if (world == null) {
            return;
        }
        setBooleanRule(world, false, "PVP", "pvp");
        setPvpFallback(world, false);
        setBooleanRule(world, false, "ADVANCE_TIME", "doDaylightCycle", "advance_time");
        setBooleanRule(world, false, "ADVANCE_WEATHER", "doWeatherCycle", "advance_weather");
        setBooleanRule(world, false, "SPAWN_MOBS", "doMobSpawning", "spawn_mobs");
        setBooleanRule(world, false, "SPAWN_PHANTOMS", "doInsomnia", "spawn_phantoms");
        setBooleanRule(world, false, "LOCATOR_BAR", "locatorBar", "locator_bar");
        setBooleanRule(world, false, "SHOW_ADVANCEMENT_MESSAGES", "announceAdvancements", "show_advancement_messages");
        setBooleanRule(world, false, "FALL_DAMAGE", "fallDamage", "fall_damage");
        if (logger != null) {
            logger.fine("[CompatGameRules] Applied orbital rules to world '" + world.getName() + "'.");
        }
    }

    public static boolean setBooleanRule(World world, boolean value, String... candidateNames) {
        return setTypedRule(world, Boolean.class, Boolean.valueOf(value), candidateNames);
    }

    public static boolean setIntRule(World world, int value, String... candidateNames) {
        return setTypedRule(world, Integer.class, Integer.valueOf(value), candidateNames);
    }

    private static boolean setTypedRule(World world, Class<?> expectedType, Object value, String... candidateNames) {
        if (world == null || candidateNames == null || candidateNames.length == 0 || SET_GAME_RULE_METHOD == null) {
            return false;
        }
        for (String name : candidateNames) {
            if (name == null || name.isBlank()) {
                continue;
            }
            GameRule<?> rule = resolveGameRule(name);
            if (rule != null && rule.getType() == expectedType) {
                try {
                    SET_GAME_RULE_METHOD.invoke(world, rule, value);
                    return true;
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    private static GameRule<?> resolveGameRule(String name) {
        // 1. Modern Paper 1.21.11 / 26.x org.bukkit.GameRules static constants
        if (MODERN_GAME_RULES_CLASS != null) {
            try {
                Field field = MODERN_GAME_RULES_CLASS.getField(name);
                Object ruleObj = field.get(null);
                if (ruleObj instanceof GameRule<?> rule) {
                    return rule;
                }
            } catch (Throwable ignored) {
            }
        }
        // 2. Modern Paper 26.x Registry.GAME_RULE keyed lookup (snake_case minecraft keys)
        if (GAME_RULE_REGISTRY != null && REGISTRY_GET_METHOD != null) {
            String keyPath = name.toLowerCase(Locale.ROOT);
            if (isValidKeyPath(keyPath)) {
                try {
                    Object ruleObj = REGISTRY_GET_METHOD.invoke(GAME_RULE_REGISTRY, NamespacedKey.minecraft(keyPath));
                    if (ruleObj instanceof GameRule<?> rule) {
                        return rule;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        // 3. Legacy Bukkit GameRule.getByName(String) fallback (Paper 1.21.4 - 1.21.10)
        if (LEGACY_GET_BY_NAME_METHOD != null) {
            try {
                Object ruleObj = LEGACY_GET_BY_NAME_METHOD.invoke(null, name);
                if (ruleObj instanceof GameRule<?> rule) {
                    return rule;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean isValidKeyPath(String path) {
        if (path.isEmpty()) {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '/')) {
                return false;
            }
        }
        return true;
    }

    private static void setPvpFallback(World world, boolean pvp) {
        if (SET_PVP_METHOD != null) {
            try {
                SET_PVP_METHOD.invoke(world, Boolean.valueOf(pvp));
            } catch (Throwable ignored) {
            }
        }
    }

    private static Class<?> findClass(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object findGameRuleRegistry() {
        try {
            return Registry.class.getField("GAME_RULE").get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findRegistryGetMethod() {
        try {
            return Registry.class.getMethod("get", NamespacedKey.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findLegacyGetByNameMethod() {
        try {
            return GameRule.class.getMethod("getByName", String.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findSetGameRuleMethod() {
        try {
            return World.class.getMethod("setGameRule", GameRule.class, Object.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findSetPvpMethod() {
        try {
            return World.class.getMethod("setPVP", boolean.class);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
