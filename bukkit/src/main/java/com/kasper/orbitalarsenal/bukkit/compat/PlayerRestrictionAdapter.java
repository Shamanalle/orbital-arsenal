package com.kasper.orbitalarsenal.bukkit.compat;

import com.kasper.orbitalarsenal.bukkit.i18n.MessageService;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import java.lang.reflect.Method;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/**
 * Standalone player restriction guard with zero hard dependencies.
 * Optionally integrates via pure reflection with nLogin (authentication check) and PvPManager (combat tag),
 * and honors {@link #BYPASS_PERMISSION}.
 */
public final class PlayerRestrictionAdapter {

    public static final String BYPASS_PERMISSION = "orbitalarsenal.bypass.restrictions";
    public static final String ADMIN_PERMISSION = "orbitalarsenal.admin";

    private final MessageService messages;

    public PlayerRestrictionAdapter(MessageService messages) {
        this.messages = messages;
    }

    public boolean isBypassed(Player player) {
        return player != null && (player.isOp()
                || player.hasPermission(BYPASS_PERMISSION)
                || player.hasPermission(ADMIN_PERMISSION));
    }

    public boolean isAuthenticated(Player player) {
        if (player == null) {
            return false;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("nLogin")) {
            return true;
        }
        try {
            Class<?> apiClass = Class.forName("com.nickuc.login.api.nLoginAPI");
            Object api = apiClass.getMethod("getApi").invoke(null);
            if (api == null) {
                return false;
            }
            boolean available = Boolean.TRUE.equals(api.getClass().getMethod("isAvailable").invoke(api));
            if (!available) {
                return false;
            }
            Class<?> identityClass = Class.forName("com.nickuc.login.api.types.Identity");
            Object identity = identityClass.getMethod("ofKnownName", String.class).invoke(null, player.getName());
            Method isAuth = api.getClass().getMethod("isAuthenticated", identityClass);
            return Boolean.TRUE.equals(isAuth.invoke(api, identity));
        } catch (Throwable ignored) {
            return true;
        }
    }

    public boolean isInPvpCombat(Player player) {
        if (player == null || !Bukkit.getPluginManager().isPluginEnabled("PvPManager")) {
            return false;
        }
        try {
            Class<?> pmClass = Class.forName("me.chancesd.pvpmanager.PvPManager");
            Object inst = pmClass.getMethod("getInstance").invoke(null);
            if (inst == null) {
                return false;
            }
            Object playerMgr = inst.getClass().getMethod("getPlayerManager").invoke(inst);
            if (playerMgr == null) {
                return false;
            }
            Object combatPlayer = playerMgr.getClass().getMethod("get", Player.class).invoke(playerMgr, player);
            if (combatPlayer == null) {
                return false;
            }
            return Boolean.TRUE.equals(combatPlayer.getClass().getMethod("isInCombat").invoke(combatPlayer));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isRestrictedCreative(Player player) {
        return player != null
                && player.getGameMode() == GameMode.CREATIVE
                && !isBypassed(player);
    }

    public boolean checkCanUseTeleport(Player player, boolean allowInCreative) {
        if (player == null) {
            return false;
        }
        if (!isAuthenticated(player)) {
            if (messages != null) {
                messages.send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            }
            return false;
        }
        if (isBypassed(player)) {
            return true;
        }
        if (isInPvpCombat(player)) {
            if (messages != null) {
                messages.send(player, "restrictions.in_combat", ChatUi.CORAL);
            }
            return false;
        }
        if (!allowInCreative && isRestrictedCreative(player)) {
            if (messages != null) {
                messages.send(player, "restrictions.creative_blocked", ChatUi.CORAL);
            }
            return false;
        }
        return true;
    }
}
