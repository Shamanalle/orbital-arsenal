package com.kasper.orbitalarsenal.bukkit.compat;

import java.lang.reflect.Method;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Pure-reflection client protocol version resolver supporting optional ViaVersion
 * with clean fallback to Paper's {@link Player#getProtocolVersion()}.
 */
public final class ProtocolVersionAdapter {

    private static volatile boolean viaLookupAttempted = false;
    private static volatile Method viaGetApiMethod;

    public int getClientProtocol(Player player) {
        if (player == null) {
            return 0;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("ViaVersion")) {
            try {
                Object viaApi = resolveViaApi();
                if (viaApi != null) {
                    Method getProto = viaApi.getClass().getMethod("getPlayerProtocolVersion", UUID.class);
                    Object versionObj = getProto.invoke(viaApi, player.getUniqueId());
                    if (versionObj instanceof Number n) {
                        return n.intValue();
                    }
                    if (versionObj != null) {
                        Object v = versionObj.getClass().getMethod("getVersion").invoke(versionObj);
                        if (v instanceof Number n) {
                            return n.intValue();
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return player.getProtocolVersion();
    }

    private static Object resolveViaApi() throws Exception {
        if (!viaLookupAttempted) {
            viaLookupAttempted = true;
            try {
                Class<?> viaClass = Class.forName("com.viaversion.viaversion.api.Via");
                viaGetApiMethod = viaClass.getMethod("getAPI");
            } catch (Throwable ignored) {
                viaGetApiMethod = null;
            }
        }
        return viaGetApiMethod != null ? viaGetApiMethod.invoke(null) : null;
    }
}
