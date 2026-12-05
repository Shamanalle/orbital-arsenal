package com.kasper.orbitalarsenal.bukkit.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.logging.Logger;
import org.bukkit.GameRule;
import org.bukkit.World;

/**
 * Cross-version safe GameRule helper supporting Paper/Purpur 1.21.4 through 26.3+
 * without compile-time deprecation warnings or hard linkage to 26.x {@code GameRules}.
 */
public final class CompatGameRules {

    private static final Class<?> MODERN_GAME_RULES_CLASS = findClass("org.bukkit.GameRules");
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
        if (world == null || candidateNames == null || candidateNames.length == 0) {
            return false;
        }
        // 1. Try modern Paper 1.21.11 / 26.x org.bukkit.GameRules constants via reflection
        if (MODERN_GAME_RULES_CLASS != null && SET_GAME_RULE_METHOD != null) {
            for (String name : candidateNames) {
                if (name == null || name.isBlank()) {
                    continue;
                }
                try {
                    Field field = MODERN_GAME_RULES_CLASS.getField(name);
                    Object ruleObj = field.get(null);
                    if (ruleObj instanceof GameRule<?> rule && rule.getType() == Boolean.class) {
                        SET_GAME_RULE_METHOD.invoke(world, rule, Boolean.valueOf(value));
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        // 2. Fallback to standard Bukkit GameRule.getByName(String) (1.21.4+)
        if (SET_GAME_RULE_METHOD != null) {
            for (String name : candidateNames) {
                if (name == null || name.isBlank()) {
                    continue;
                }
                try {
                    GameRule<?> rule = GameRule.getByName(name);
                    if (rule != null && rule.getType() == Boolean.class) {
                        SET_GAME_RULE_METHOD.invoke(world, rule, Boolean.valueOf(value));
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    public static boolean setIntRule(World world, int value, String... candidateNames) {
        if (world == null || candidateNames == null || candidateNames.length == 0 || SET_GAME_RULE_METHOD == null) {
            return false;
        }
        if (MODERN_GAME_RULES_CLASS != null) {
            for (String name : candidateNames) {
                if (name == null || name.isBlank()) {
                    continue;
                }
                try {
                    Field field = MODERN_GAME_RULES_CLASS.getField(name);
                    Object ruleObj = field.get(null);
                    if (ruleObj instanceof GameRule<?> rule && rule.getType() == Integer.class) {
                        SET_GAME_RULE_METHOD.invoke(world, rule, Integer.valueOf(value));
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        for (String name : candidateNames) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                GameRule<?> rule = GameRule.getByName(name);
                if (rule != null && rule.getType() == Integer.class) {
                    SET_GAME_RULE_METHOD.invoke(world, rule, Integer.valueOf(value));
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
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
