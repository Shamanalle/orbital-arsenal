package com.kasper.orbitalarsenal.bukkit.compat;

import com.kasper.orbitalarsenal.api.OrbitalArsenalAPI;
import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import java.util.Locale;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Optional PlaceholderAPI expansion registering:
 * <ul>
 *   <li>{@code %orbitalarsenal_in_orbit%}</li>
 *   <li>{@code %orbitalarsenal_gravity%}</li>
 *   <li>{@code %orbitalarsenal_belt%}</li>
 *   <li>{@code %orbitalarsenal_active_missiles%}</li>
 *   <li>{@code %orbitalarsenal_active_craters%}</li>
 * </ul>
 */
public final class PlaceholderApiExpansion extends PlaceholderExpansion {

    private final OrbitalArsenalPlugin plugin;

    public PlaceholderApiExpansion(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "orbitalarsenal";
    }

    @Override
    public String getAuthor() {
        return "Shamanalle";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer offlinePlayer, String params) {
        if (params == null) {
            return "";
        }
        OrbitalArsenalAPI api = plugin.getApi();
        Player online = offlinePlayer != null ? offlinePlayer.getPlayer() : null;
        return switch (params.toLowerCase(Locale.ROOT)) {
            case "in_orbit" -> String.valueOf(online != null && api.isInOrbit(online));
            case "gravity" -> {
                double g = online != null ? api.getEffectiveGravityG(online) : 1.0;
                if (Math.abs(g - 0.22) < 0.05) {
                    yield "0.22g";
                }
                yield String.format(Locale.US, "%.1fg", g);
            }
            case "belt" -> online != null ? api.getFrontierBeltName(online.getLocation()) : "Surface";
            case "active_missiles" -> String.valueOf(api.getActiveMissileCount());
            case "active_craters" -> String.valueOf(api.getActiveCraterCount());
            default -> null;
        };
    }
}
