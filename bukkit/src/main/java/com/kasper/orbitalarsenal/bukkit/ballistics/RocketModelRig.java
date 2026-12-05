package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.bukkit.visual.PackVisuals;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * JOML-based DualVisual 3D Display Entity rig builder ({@link Quaternionf} / {@link Transformation})
 * combining optional custom 3D resource-pack meshes ({@link ItemDisplay} + {@link PackVisuals#enabled})
 * with lazy vanilla {@link BlockDisplay} fallbacks (spawned only when at least one viewer in the world
 * does not have the optional resource pack enabled):
 * <ul>
 *   <li>{@link FxMeshHandle}: universal animated 3D mesh for blasts, drills, anomalies, and beacons</li>
 *   <li>{@link LaserRingVisual}: rotating holographic laser-designator target ring (1 RP entity)</li>
 *   <li>{@link PadVisual}: 3x3 launch complex with flame trench, 4 strobes, and hinged service gantry (0..38 deg)</li>
 *   <li>{@link RocketVisual}: 15 unique multi-stage 3D rockets (2 RP entities: hull + dynamic plume) + stage separation</li>
 *   <li>{@link SubmunitionVisual}: 3D MIRV / cluster submunition warhead</li>
 *   <li>{@link VaporConeVisual}: transonic Prandtl-Glauert condensation cone (1 RP entity)</li>
 *   <li>{@link RadarArcVisual}: holographic 3D ballistic trajectory arc with live flight blip</li>
 *   <li>{@link ParachuteVisual}: seamless 3D parachute canopy + optional drop pod</li>
 *   <li>{@link CargoPodVisual}: armored orbital supply drop pod with canopy, label, and interaction hitbox</li>
 *   <li>{@link DropPodStationVisual}: docked orbital drop pod with glazed hatch and interaction hitbox</li>
 *   <li>{@link ReactorCoreVisual}: fusion reactor core with counter-rotating magnetic containment rings</li>
 *   <li>{@link HologlobeVisual}: holographic 3D ringed planet globe with orbiting satellite for Mission Control</li>
 *   <li>{@link OrbitalSatelliteVisual}: orbital relay satellite with solar wings and strobe beacon</li>
 * </ul>
 *
 * <p>All entities are created strictly with {@code setPersistent(false)} and tagged with {@link #FX_TAG}.</p>
 */
public final class RocketModelRig {

    public static final String FX_TAG = "orbitalarsenal_fx";
    public static final String PAD_TAG_PREFIX = "orbitalarsenal_pad_";
    public static final String PAD_PART_TAG = "orbitalarsenal_pad_part";
    public static final String PAD_ID_TAG_PREFIX = PAD_TAG_PREFIX;
    public static final String ORBIT_SAT_TAG = "orbitalarsenal_orbit_sat";

    // Canonical 3D resource-pack mesh markers (Material.PAPER, PackVisuals.mark)
    public static final String FX_ROCKET_PREFIX = "rockets/fx_rocket_";
    public static final String FX_ROCKET_CRUISE = "rockets/fx_rocket_cruise";
    public static final String FX_ROCKET_BUNKER_BUSTER = "rockets/fx_rocket_bunker_buster";
    public static final String FX_ROCKET_CLUSTER = "rockets/fx_rocket_cluster";
    public static final String FX_ROCKET_INCENDIARY = "rockets/fx_rocket_incendiary";
    public static final String FX_ROCKET_TSAR = "rockets/fx_rocket_tsar";
    public static final String FX_EXHAUST_PLUME = "rockets/fx_exhaust_plume";
    public static final String FX_MACH_CONE = "rockets/fx_mach_cone";
    public static final String FX_REENTRY_PLASMA = "rockets/fx_reentry_plasma";
    public static final String FX_EVAC_BEACON = "rockets/fx_evac_beacon";
    public static final String FX_PARACHUTE_CANOPY = "rockets/fx_parachute_canopy";
    public static final String FX_DROP_POD = "rockets/fx_drop_pod";
    public static final String FX_SATELLITE = "rockets/fx_satellite";
    public static final String FX_CARGO_POD = "rockets/fx_cargo_pod";
    public static final String FX_REACTOR_CORE = "rockets/fx_reactor_core";
    public static final String FX_REACTOR_RING = "rockets/fx_reactor_ring";
    public static final String FX_HOLOGLOBE = "rockets/fx_hologlobe";
    public static final String FX_MIRV_WARHEAD = "rockets/fx_mirv_warhead";
    public static final String FX_CONSOLE_HOLO = "rockets/fx_console_holo";
    public static final String FX_NUKE_STEM = "rockets/fx_nuke_stem";
    public static final String FX_NUKE_CAP = "rockets/fx_nuke_cap";
    public static final String FX_NUKE_SHOCKRING = "rockets/fx_nuke_shockring";
    public static final String FX_NUKE_FIREBALL = "rockets/fx_nuke_fireball";
    public static final String FX_NUKE_BASE_SURGE = "rockets/fx_nuke_base_surge";
    public static final String FX_EMP_TORUS = "rockets/fx_emp_torus";
    public static final String FX_EMP_ARC = "rockets/fx_emp_arc";
    public static final String FX_THERMO_CLOUD = "rockets/fx_thermo_cloud";
    public static final String FX_KINETIC_BEAM = "rockets/fx_kinetic_beam";
    public static final String FX_CRYO_SPIRE = "rockets/fx_cryo_spire";
    public static final String FX_SINGULARITY_DISK = "rockets/fx_singularity_disk";
    public static final String FX_SUPERNOVA_SATURN = "rockets/fx_supernova_saturn";
    public static final String FX_LASER_RING = "rockets/fx_laser_ring";
    public static final String FX_DRILL_BEAM = "rockets/fx_drill_beam";
    public static final String FX_ANOMALY_CORE = "rockets/fx_anomaly_core";
    public static final String FX_MONOLITH = "rockets/fx_monolith";
    public static final String FX_CATAPULT_RING = "rockets/fx_catapult_ring";

    // Compatibility MARKER_FX_* aliases
    public static final String MARKER_FX_MACH_CONE = FX_MACH_CONE;
    public static final String MARKER_FX_REENTRY_PLASMA = FX_REENTRY_PLASMA;
    public static final String MARKER_FX_EVAC_BEACON = FX_EVAC_BEACON;
    public static final String MARKER_FX_SATELLITE = FX_SATELLITE;
    public static final String MARKER_FX_CARGO_POD = FX_CARGO_POD;
    public static final String MARKER_FX_REACTOR_CORE = FX_REACTOR_CORE;
    public static final String MARKER_FX_REACTOR_RING = FX_REACTOR_RING;
    public static final String MARKER_FX_HOLOGLOBE = FX_HOLOGLOBE;
    public static final String MARKER_FX_MIRV_WARHEAD = FX_MIRV_WARHEAD;
    public static final String MARKER_FX_CONSOLE_HOLO = FX_CONSOLE_HOLO;
    public static final String MARKER_FX_NUKE_FIREBALL = FX_NUKE_FIREBALL;
    public static final String MARKER_FX_NUKE_BASE_SURGE = FX_NUKE_BASE_SURGE;
    public static final String MARKER_FX_EMP_ARC = FX_EMP_ARC;
    public static final String MARKER_FX_THERMO_CLOUD = FX_THERMO_CLOUD;
    public static final String MARKER_FX_KINETIC_BEAM = FX_KINETIC_BEAM;
    public static final String MARKER_FX_MONOLITH = FX_MONOLITH;
    public static final String MARKER_FX_CATAPULT_RING = FX_CATAPULT_RING;

    // ItemDisplay calibration matching JSON mesh coordinates (FIXED: [0..16] -> [-0.5..+0.5])
    private static final float ROCKET_MODEL_HEIGHT_BLOCKS = 2.0f;    // fx_rocket_*: Y=[0..32] -> [-0.5..+1.5]
    private static final float ROCKET_MODEL_BASE_OFFSET_Y = 0.5f;    // Shifts nozzle from -0.5 to 0.0 (flush with pad)
    private static final float PLUME_BASE_WIDTH = 1.85f;             // fx_exhaust_plume: throat Y=8 (0.0), tail Y=-16 (-1.5)
    private static final float PLUME_BASE_LENGTH = 2.25f;
    private static final float PLUME_THROAT_INSET_Y = 0.12f;
    private static final float CANOPY_RP_SCALE_PLAYER = 2.85f;       // fx_parachute_canopy: ring Y=-2.5 (-0.656), dome diameter 1.825*s
    private static final float CANOPY_RP_OFFSET_Y_PLAYER = 3.29f;    // Ring sits at player shoulders (+1.42), canopy +3.1..+5.3
    private static final float CANOPY_RP_SCALE_POD = 3.25f;
    private static final float CANOPY_RP_OFFSET_Y_POD = 4.38f;       // Ring sits at capsule docking collar (+2.25)
    private static final float DROP_POD_RP_SCALE = 1.85f;            // fx_drop_pod: Y=[-2..17.8] -> [-0.625..+0.6125]
    private static final float DROP_POD_RP_OFFSET_Y = 1.16f;         // Heatshield flush at Y=0.0, beacon at +2.29
    private static final float STATION_DROP_POD_RP_SCALE = 2.10f;    // Docked drop pod inside station bay (H ~ 2.60 blocks)
    private static final float STATION_DROP_POD_RP_OFFSET_Y = 1.31f; // Heatshield (-0.625*s) flush on deck Y=0.0
    private static final float SATELLITE_RP_SCALE = 1.85f;           // fx_satellite: x=-14..30 -> solar span ~5.1 blocks
    private static final float CARGO_POD_RP_SCALE = 1.40f;           // fx_cargo_pod: Y=[0..24] -> [-0.5..+1.0], H = 2.10 blocks
    private static final float CARGO_POD_RP_OFFSET_Y = 0.70f;        // Landing pads (-0.5*s) flush on ground Y=0.0
    private static final float CARGO_CANOPY_RP_SCALE = 3.05f;        // Cargo pod canopy above top collar (+2.10)
    private static final float CARGO_CANOPY_RP_OFFSET_Y = 4.10f;
    private static final float REACTOR_CORE_RP_SCALE = 1.55f;        // fx_reactor_core (r=0.81 blocks) in reactor chamber
    private static final float REACTOR_OUTER_RING_RP_SCALE = 2.15f;  // fx_reactor_ring outer gimbal ring (r=1.42..1.92)
    private static final float REACTOR_INNER_RING_RP_SCALE = 1.50f;  // fx_reactor_ring inner gimbal ring (r=0.99..1.34, non-intersecting)
    private static final float HOLOGLOBE_RP_SCALE = 1.42f;           // fx_hologlobe in Mission Control (r_out=1.31, moon at r=1.48)
    private static final float MIRV_WARHEAD_RP_SCALE = 1.25f;        // fx_mirv_warhead (+Y nose cone)
    private static final float CONSOLE_HOLO_BASE_OFFSET_Y = 0.50f;   // fx_console_holo (Y=[0..20] -> base at -0.5*s)
    private static final float LASER_RING_BASE_SCALE = 1.85f;        // fx_laser_ring: radius 0.90*s ~ 1.66 blocks, beam up +1.15

    private static final Color BOARD_BG_DARK = Color.fromARGB(215, 14, 13, 19);
    public static final Display.Brightness FULL_BRIGHT = new Display.Brightness(15, 15);
    public static final Display.Brightness SOLID_SHADER_BRIGHT = new Display.Brightness(13, 14);
    private static final float GROUND_ANCHOR_LIFT_Y = 0.5f;
    private static final float MIN_CULL_BOX = 4.5f;
    private static final float MAX_CULL_BOX = 64.0f;
    private static final Quaternionf IDENTITY = new Quaternionf();
    private static final Vector3f WORLD_UP = new Vector3f(0.0f, 1.0f, 0.0f);

    private static final Set<DetachedStageVisual> ACTIVE_DEBRIS = ConcurrentHashMap.newKeySet();
    private static final Set<VaporConeVisual> ACTIVE_VAPOR_CONES = ConcurrentHashMap.newKeySet();
    private static final Set<LaserRingVisual> ACTIVE_LASER_RINGS = ConcurrentHashMap.newKeySet();
    private static final Set<RadarArcVisual> ACTIVE_RADAR_ARCS = ConcurrentHashMap.newKeySet();
    private static final Set<DualVisual> ACTIVE_DUAL_VISUALS = ConcurrentHashMap.newKeySet();

    private static volatile Plugin registeredPlugin;
    private static volatile VisibilityListener visibilityListener;

    private RocketModelRig() {
    }

    public static String rocketFxMarker(WarheadClass type) {
        return (type != null ? type : WarheadClass.NUKE).fxPackMarker();
    }

    /**
     * Spawns a transonic Prandtl-Glauert condensation cone (Max-Q / Mach 1).
     */
    public static VaporConeVisual spawnMachCone(Plugin plugin, Location origin, Vector direction) {
        return VaporConeVisual.spawn(plugin, origin, direction);
    }

    public static VaporConeVisual spawnMachCone(Plugin plugin, Location origin, Vector3f direction) {
        return VaporConeVisual.spawn(plugin, origin, direction);
    }

    /**
     * Spawns a glowing 3D atmospheric reentry plasma bow-shock mesh ({@link #FX_REENTRY_PLASMA}).
     */
    public static FxMeshHandle spawnReentryPlasma(Plugin plugin, Location origin) {
        return spawnReentryPlasma(plugin, origin, 2.35f);
    }

    public static FxMeshHandle spawnReentryPlasma(Plugin plugin, Location origin, float scale) {
        return FxMeshHandle.spawn(plugin, origin, FX_REENTRY_PLASMA, Material.ORANGE_STAINED_GLASS, scale, true, 5.5f, 2);
    }

    /**
     * Spawns a deployable tripod evacuation beacon 3D mesh ({@link #FX_EVAC_BEACON}) for Deep Space.
     */
    public static FxMeshHandle spawnEvacBeaconModel(Plugin plugin, Location origin) {
        return spawnEvacBeaconModel(plugin, origin, 1.45f);
    }

    public static FxMeshHandle spawnEvacBeaconModel(Plugin plugin, Location origin, float scale) {
        if (origin == null || origin.getWorld() == null) {
            return null;
        }
        // Shift up by +0.5*scale so tripod base (model Y=0 -> -0.5*scale) rests flush on the deck/surface
        Location seated = origin.clone().add(0.0, 0.5 * clampScale(scale), 0.0);
        return FxMeshHandle.spawn(plugin, seated, FX_EVAC_BEACON, Material.BEACON, scale, true, 3.8f, 2);
    }

    /**
     * Spawns a 3D holographic console ({@link #FX_CONSOLE_HOLO}) for orbital station terminals.
     * Compensates for the 180-degree rotation of {@link ItemDisplay.ItemDisplayTransform#FIXED}
     * so the screen (+Z in model space) faces {@code yawDeg}.
     */
    public static FxMeshHandle spawnConsoleHolo(Plugin plugin, Location loc, float yawDeg, float scale) {
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        float s = clampScale(scale);
        Location seated = loc.clone().add(0.0, CONSOLE_HOLO_BASE_OFFSET_Y * s, 0.0);
        FxMeshHandle handle = FxMeshHandle.spawn(
                plugin, seated, FX_CONSOLE_HOLO, Material.LIGHT_BLUE_STAINED_GLASS, s, true, 3.2f, 2
        );
        if (handle != null) {
            handle.updatePose(null, s, s, s, new Quaternionf().rotateY((float) Math.toRadians(180.0 - yawDeg)), 1);
        }
        return handle;
    }

    public static FxMeshHandle spawnConsoleHolo(Plugin plugin, Location loc, float yawDeg) {
        return spawnConsoleHolo(plugin, loc, yawDeg, 1.20f);
    }

    /**
     * Paper 1.21.4-26.3 compatibility helper for {@link Particle#FLASH}, which takes {@link Void}
     * data on 1.21.4-1.21.8 and {@link Color} data on 1.21.9-26.3.
     */
    public static void spawnFlash(
            World world,
            Location loc,
            int count,
            double ox,
            double oy,
            double oz,
            Color color
    ) {
        if (world == null || loc == null) {
            return;
        }
        if (Particle.FLASH.getDataType() == Color.class) {
            Color resolved = color != null ? color : Color.WHITE;
            world.spawnParticle(Particle.FLASH, loc, count, ox, oy, oz, 0.0, resolved);
        } else {
            world.spawnParticle(Particle.FLASH, loc, count, ox, oy, oz, 0.0);
        }
    }

    /**
     * Paper 1.21.4-26.3 compatibility helper for {@link Particle#FLASH} using explicit world
     * coordinates and an optional long-range {@code force} broadcast flag.
     */
    public static void spawnFlash(
            World world,
            double x,
            double y,
            double z,
            int count,
            double ox,
            double oy,
            double oz,
            boolean force,
            Color color
    ) {
        if (world == null) {
            return;
        }
        if (Particle.FLASH.getDataType() == Color.class) {
            Color resolved = color != null ? color : Color.WHITE;
            if (force) {
                world.spawnParticle(Particle.FLASH, null, null, x, y, z, count, ox, oy, oz, 0.0, resolved, true);
            } else {
                world.spawnParticle(Particle.FLASH, x, y, z, count, ox, oy, oz, 0.0, resolved);
            }
        } else {
            if (force) {
                world.spawnParticle(Particle.FLASH, null, null, x, y, z, count, ox, oy, oz, 0.0, (Void) null, true);
            } else {
                world.spawnParticle(Particle.FLASH, x, y, z, count, ox, oy, oz, 0.0);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // DualVisual visibility management: RP ItemDisplay + lazy vanilla fallback
    // ─────────────────────────────────────────────────────────────────────

    private interface DualVisual {
        World getWorld();
        boolean isAlive();
        void syncViewer(Player viewer);
        void syncAllViewers();
        void pruneUnusedFallback(UUID excludedPlayerUuid);
        void collectEntityUuids(Set<UUID> out);
        void remove();
    }

    /**
     * Registers listeners for {@link PackVisuals.ViewChanged} and player transitions so viewers
     * with the resource pack see custom 3D meshes while vanilla viewers see lazy BlockDisplay
     * fallbacks (never a raw paper item).
     */
    public static void registerVisibilityListener(Plugin plugin) {
        if (plugin == null) {
            return;
        }
        shutdownVisibilityListener();
        registeredPlugin = plugin;
        VisibilityListener listener = new VisibilityListener();
        visibilityListener = listener;
        Bukkit.getPluginManager().registerEvents(listener, plugin);
    }

    public static void shutdownVisibilityListener() {
        VisibilityListener old = visibilityListener;
        visibilityListener = null;
        if (old != null) {
            HandlerList.unregisterAll(old);
        }
    }

    private static Plugin resolvePlugin(Plugin explicit) {
        if (explicit != null) {
            return explicit;
        }
        if (registeredPlugin != null) {
            return registeredPlugin;
        }
        return OrbitalArsenalPlugin.getInstance();
    }

    private static boolean safePackEnabled(Player viewer) {
        if (viewer == null || !viewer.isOnline()) {
            return false;
        }
        try {
            return PackVisuals.enabled(viewer);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasNonPackViewer(World world, UUID excludedPlayerUuid) {
        if (world == null) {
            return false;
        }
        for (Player p : world.getPlayers()) {
            if (p == null || !p.isOnline()) continue;
            if (excludedPlayerUuid != null && excludedPlayerUuid.equals(p.getUniqueId())) continue;
            if (!safePackEnabled(p)) {
                return true;
            }
        }
        return false;
    }

    private static void showSafe(Plugin plugin, Player viewer, Entity entity) {
        if (plugin == null || !plugin.isEnabled() || viewer == null || !viewer.isOnline() || entity == null || !entity.isValid()) {
            return;
        }
        viewer.showEntity(plugin, entity);
    }

    private static void hideSafe(Plugin plugin, Player viewer, Entity entity) {
        if (plugin == null || !plugin.isEnabled() || viewer == null || !viewer.isOnline() || entity == null || !entity.isValid()) {
            return;
        }
        viewer.hideEntity(plugin, entity);
    }

    private static void syncAllVisualsForPlayer(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        World playerWorld = player.getWorld();
        for (DualVisual vis : new ArrayList<>(ACTIVE_DUAL_VISUALS)) {
            if (!vis.isAlive()) {
                ACTIVE_DUAL_VISUALS.remove(vis);
                continue;
            }
            World vw = vis.getWorld();
            if (vw != null && vw.equals(playerWorld)) {
                vis.syncViewer(player);
                vis.pruneUnusedFallback(null);
            }
        }
    }

    private static void pruneWorldFallbacks(World world, UUID excludedPlayerUuid) {
        if (world == null) {
            return;
        }
        for (DualVisual vis : new ArrayList<>(ACTIVE_DUAL_VISUALS)) {
            if (!vis.isAlive()) {
                ACTIVE_DUAL_VISUALS.remove(vis);
                continue;
            }
            if (world.equals(vis.getWorld())) {
                vis.pruneUnusedFallback(excludedPlayerUuid);
            }
        }
    }

    private static final class VisibilityListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR)
        public void onPackViewChanged(PackVisuals.ViewChanged event) {
            Player player = event.getPlayer();
            if (player != null && player.isOnline()) {
                syncAllVisualsForPlayer(player);
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onPlayerJoin(PlayerJoinEvent event) {
            Player player = event.getPlayer();
            syncAllVisualsForPlayer(player);
            Plugin pl = resolvePlugin(null);
            if (pl != null && pl.isEnabled()) {
                Bukkit.getScheduler().runTask(pl, () -> {
                    if (player.isOnline()) {
                        syncAllVisualsForPlayer(player);
                    }
                });
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
            Player player = event.getPlayer();
            pruneWorldFallbacks(event.getFrom(), null);
            syncAllVisualsForPlayer(player);
            Plugin pl = resolvePlugin(null);
            if (pl != null && pl.isEnabled()) {
                Bukkit.getScheduler().runTask(pl, () -> {
                    if (player.isOnline()) {
                        syncAllVisualsForPlayer(player);
                    }
                });
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onPlayerRespawn(PlayerRespawnEvent event) {
            Player player = event.getPlayer();
            Plugin pl = resolvePlugin(null);
            if (pl != null && pl.isEnabled()) {
                Bukkit.getScheduler().runTask(pl, () -> {
                    if (player.isOnline()) {
                        syncAllVisualsForPlayer(player);
                    }
                });
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onPlayerQuit(PlayerQuitEvent event) {
            Player player = event.getPlayer();
            World world = player.getWorld();
            UUID quittingId = player.getUniqueId();
            pruneWorldFallbacks(world, quittingId);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Global cleanup and Paper Moonrise-safe entity lifecycle utilities
    // ─────────────────────────────────────────────────────────────────────

    public static String padIdTag(String padId) {
        if (padId == null || padId.isBlank()) {
            return null;
        }
        return PAD_TAG_PREFIX + padId;
    }

    public static boolean hasPadEntityTag(Entity entity) {
        if (entity == null) {
            return false;
        }
        for (String tag : entity.getScoreboardTags()) {
            if (PAD_PART_TAG.equals(tag) || tag.startsWith(PAD_TAG_PREFIX)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Removes an entity regardless of {@link Entity#isValid()}. On Paper Moonrise, entities inside
     * {@code HIDDEN} chunks report {@code isValid() == false} yet remain alive in
     * {@code ChunkEntitySlices} until {@link Entity#remove()} is called.
     */
    public static void safeRemoveEntity(Entity entity) {
        if (entity == null) {
            return;
        }
        try {
            if (!entity.isDead()) {
                entity.remove();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void addUuidIfPresent(Set<UUID> out, Entity entity) {
        if (out != null && entity != null) {
            out.add(entity.getUniqueId());
        }
    }

    /**
     * Collects UUIDs of all live FX entities owned by active {@link RocketModelRig} visuals
     * (rockets, parachutes, pods, blasts, laser rings, detached stages, radar arcs, and orbital props).
     */
    public static Set<UUID> collectAllTrackedVisualUuids() {
        Set<UUID> out = ConcurrentHashMap.newKeySet();
        for (DualVisual vis : ACTIVE_DUAL_VISUALS) {
            if (vis != null) {
                vis.collectEntityUuids(out);
            }
        }
        for (DetachedStageVisual debris : ACTIVE_DEBRIS) {
            if (debris != null) {
                debris.collectEntityUuids(out);
            }
        }
        for (VaporConeVisual cone : ACTIVE_VAPOR_CONES) {
            if (cone != null) {
                cone.collectEntityUuids(out);
            }
        }
        for (LaserRingVisual ring : ACTIVE_LASER_RINGS) {
            if (ring != null) {
                ring.collectEntityUuids(out);
            }
        }
        for (RadarArcVisual arc : ACTIVE_RADAR_ARCS) {
            if (arc != null) {
                arc.collectEntityUuids(out);
            }
        }
        return out;
    }

    public static void shutdownAllTransientVisuals() {
        for (DetachedStageVisual debris : new ArrayList<>(ACTIVE_DEBRIS)) {
            debris.remove();
        }
        ACTIVE_DEBRIS.clear();
        for (VaporConeVisual cone : new ArrayList<>(ACTIVE_VAPOR_CONES)) {
            cone.remove();
        }
        ACTIVE_VAPOR_CONES.clear();
        for (LaserRingVisual ring : new ArrayList<>(ACTIVE_LASER_RINGS)) {
            ring.remove();
        }
        ACTIVE_LASER_RINGS.clear();
        for (RadarArcVisual arc : new ArrayList<>(ACTIVE_RADAR_ARCS)) {
            arc.remove();
        }
        ACTIVE_RADAR_ARCS.clear();
        for (DualVisual vis : new ArrayList<>(ACTIVE_DUAL_VISUALS)) {
            vis.remove();
        }
        ACTIVE_DUAL_VISUALS.clear();
    }

    public static int purgeTaggedEntities(World world) {
        if (world == null) {
            return 0;
        }
        int removed = 0;
        for (Entity entity : world.getEntities()) {
            Set<String> tags = entity.getScoreboardTags();
            if (tags.contains(FX_TAG) || tags.contains(ORBIT_SAT_TAG) || hasPadEntityTag(entity)) {
                safeRemoveEntity(entity);
                removed++;
            }
        }
        return removed;
    }

    public static int purgeAllTaggedEntities() {
        shutdownAllTransientVisuals();
        int total = 0;
        for (World world : Bukkit.getWorlds()) {
            total += purgeTaggedEntities(world);
        }
        return total;
    }

    // ─────────────────────────────────────────────────────────────────────
    // JOML transform math core: exact block-centered Display transforms
    // ─────────────────────────────────────────────────────────────────────

    private record PartSpec(
            Material material,
            float cx,
            float cy,
            float cz,
            float sx,
            float sy,
            float sz,
            Quaternionf localRot,
            int stageGroup,
            boolean emissive
    ) {}

    private static PartSpec part(
            Material material,
            float cx, float cy, float cz,
            float sx, float sy, float sz,
            float rotXDeg, float rotYDeg, float rotZDeg,
            int stageGroup,
            boolean emissive
    ) {
        Quaternionf q = new Quaternionf().rotateXYZ(
                (float) Math.toRadians(rotXDeg),
                (float) Math.toRadians(rotYDeg),
                (float) Math.toRadians(rotZDeg)
        );
        return new PartSpec(material, cx, cy, cz, sx, sy, sz, q, stageGroup, emissive);
    }

    private static PartSpec part(
            Material material,
            float cx, float cy, float cz,
            float sx, float sy, float sz,
            int stageGroup,
            boolean emissive
    ) {
        return new PartSpec(material, cx, cy, cz, sx, sy, sz, new Quaternionf(), stageGroup, emissive);
    }

    private static Transformation computePartTransformation(PartSpec p, Quaternionf parentRot, float uniformScale) {
        float sx = p.sx * uniformScale;
        float sy = p.sy * uniformScale;
        float sz = p.sz * uniformScale;
        Vector3f center = new Vector3f(p.cx * uniformScale, p.cy * uniformScale, p.cz * uniformScale).rotate(parentRot);
        Quaternionf combinedRot = new Quaternionf(parentRot).mul(p.localRot);
        Vector3f halfScaled = new Vector3f(sx * 0.5f, sy * 0.5f, sz * 0.5f).rotate(combinedRot);
        Vector3f translation = center.sub(halfScaled);
        return new Transformation(translation, combinedRot, new Vector3f(sx, sy, sz), IDENTITY);
    }

    private static Transformation computeAnisotropicTransformation(
            PartSpec p,
            Quaternionf parentRot,
            float radialMult,
            float axialMult
    ) {
        float sx = p.sx * radialMult;
        float sy = p.sy * axialMult;
        float sz = p.sz * radialMult;
        Vector3f center = new Vector3f(p.cx * radialMult, p.cy * axialMult, p.cz * radialMult).rotate(parentRot);
        Quaternionf combinedRot = new Quaternionf(parentRot).mul(p.localRot);
        Vector3f halfScaled = new Vector3f(sx * 0.5f, sy * 0.5f, sz * 0.5f).rotate(combinedRot);
        Vector3f translation = center.sub(halfScaled);
        return new Transformation(translation, combinedRot, new Vector3f(sx, sy, sz), IDENTITY);
    }

    private static Transformation computeHingedPartTransformation(
            PartSpec p,
            Quaternionf baseYawRot,
            Vector3f hingePivotLocal,
            Quaternionf hingeRot
    ) {
        Vector3f rel = new Vector3f(p.cx, p.cy, p.cz).sub(hingePivotLocal);
        rel.rotate(hingeRot).add(hingePivotLocal).rotate(baseYawRot);
        Quaternionf combinedRot = new Quaternionf(baseYawRot).mul(hingeRot).mul(p.localRot);
        Vector3f halfScaled = new Vector3f(p.sx * 0.5f, p.sy * 0.5f, p.sz * 0.5f).rotate(combinedRot);
        Vector3f translation = rel.sub(halfScaled);
        return new Transformation(translation, combinedRot, new Vector3f(p.sx, p.sy, p.sz), IDENTITY);
    }

    public static Quaternionf orientationFromDirection(Vector3f rawDir, float rollRadians) {
        Vector3f dir = new Vector3f(rawDir);
        if (dir.lengthSquared() < 1.0e-6f) {
            dir.set(0.0f, 1.0f, 0.0f);
        } else {
            dir.normalize();
        }
        Quaternionf q;
        if (dir.y < -0.9995f) {
            q = new Quaternionf().rotateX((float) Math.PI);
        } else {
            q = new Quaternionf().rotationTo(WORLD_UP, dir);
        }
        if (Math.abs(rollRadians) > 1.0e-4f) {
            q.mul(new Quaternionf().rotateY(rollRadians));
        }
        return q;
    }

    private static BlockDisplay spawnPartDisplay(
            World world,
            Location anchor,
            PartSpec spec,
            Transformation tf,
            float viewRange,
            int teleportDur,
            int interpDur
    ) {
        return spawnPartDisplay(world, anchor, spec, tf, viewRange, teleportDur, interpDur, true);
    }

    private static BlockDisplay spawnPartDisplay(
            World world,
            Location anchor,
            PartSpec spec,
            Transformation tf,
            float viewRange,
            int teleportDur,
            int interpDur,
            boolean visibleByDefault
    ) {
        BlockData blockData = spec.material.createBlockData();
        return world.spawn(anchor, BlockDisplay.class, d -> {
            d.setVisibleByDefault(visibleByDefault);
            d.setPersistent(false);
            d.addScoreboardTag(FX_TAG);
            d.setBlock(blockData);
            d.setTransformation(tf);
            d.setTeleportDuration(teleportDur);
            d.setInterpolationDuration(interpDur);
            d.setInterpolationDelay(0);
            d.setViewRange(viewRange);
            d.setShadowRadius(0.0f);
            d.setShadowStrength(0.0f);
            d.setBrightness(spec.emissive ? FULL_BRIGHT : SOLID_SHADER_BRIGHT);
            applyCullBounds(d, tf);
            PackVisuals.ensureShaderSafeDisplay(d);
        });
    }

    private static ItemStack createFxPaperStack(String rpMarker) {
        ItemStack stack = new ItemStack(Material.PAPER);
        PackVisuals.mark(stack, rpMarker);
        return stack;
    }

    /**
     * Spawns an {@link ItemDisplay} carrying a custom 3D resource-pack model with
     * {@code setVisibleByDefault(false)} so vanilla players never see raw paper items.
     * Explicitly configures {@link Display.Brightness} and cull bounds for Iris/Sodium shaders.
     */
    private static ItemDisplay spawnFxItemDisplay(
            World world,
            Location anchor,
            String rpMarker,
            Transformation tf,
            boolean emissive,
            float viewRange,
            int teleportDur,
            int interpDur
    ) {
        ItemStack stack = createFxPaperStack(rpMarker);
        return world.spawn(anchor, ItemDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.addScoreboardTag(FX_TAG);
            d.setItemStack(stack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(tf);
            d.setTeleportDuration(teleportDur);
            d.setInterpolationDuration(interpDur);
            d.setInterpolationDelay(0);
            d.setViewRange(viewRange);
            d.setShadowRadius(0.0f);
            d.setShadowStrength(0.0f);
            d.setBrightness(emissive ? FULL_BRIGHT : SOLID_SHADER_BRIGHT);
            applyCullBounds(d, tf);
            PackVisuals.ensureShaderSafeDisplay(d);
        });
    }

    /**
     * Computes a safe bounding box extent for Sodium/Iris frustum culling based on model scale and translation.
     */
    public static float computeCullExtent(Transformation tf) {
        if (tf == null) {
            return MIN_CULL_BOX;
        }
        Vector3f sc = tf.getScale();
        Vector3f tr = tf.getTranslation();
        float maxScale = sc != null
                ? Math.max(Math.abs(sc.x), Math.max(Math.abs(sc.y), Math.abs(sc.z)))
                : 1.0f;
        if (!Float.isFinite(maxScale)) {
            maxScale = 1.0f;
        }
        float trReach = (tr != null && Float.isFinite(tr.x) && Float.isFinite(tr.y) && Float.isFinite(tr.z))
                ? tr.length()
                : 0.0f;
        float raw = maxScale * 2.6f + trReach * 2.0f;
        return Math.max(MIN_CULL_BOX, Math.min(MAX_CULL_BOX, raw));
    }

    public static void applyCullBounds(Display d, Transformation tf) {
        if (d == null) {
            return;
        }
        float cullBox = computeCullExtent(tf);
        d.setDisplayWidth(cullBox);
        d.setDisplayHeight(cullBox);
    }

    public static void updateCullBoundsIfChanged(Display d, Transformation tf) {
        if (d == null || !d.isValid()) {
            return;
        }
        float cullBox = computeCullExtent(tf);
        if (Math.abs(d.getDisplayWidth() - cullBox) > 0.5f || Math.abs(d.getDisplayHeight() - cullBox) > 0.5f) {
            d.setDisplayWidth(cullBox);
            d.setDisplayHeight(cullBox);
        }
    }

    private static Location liftedDisplayAnchor(Location loc) {
        return new Location(loc.getWorld(), loc.getX(), loc.getY() + GROUND_ANCHOR_LIFT_Y, loc.getZ(), 0.0f, 0.0f);
    }

    private static Transformation shiftTransformY(Transformation tf, float deltaY) {
        if (tf == null || Math.abs(deltaY) < 1.0e-6f) {
            return tf;
        }
        Vector3f tr = new Vector3f(tf.getTranslation());
        tr.y += deltaY;
        return new Transformation(
                tr,
                new Quaternionf(tf.getLeftRotation()),
                new Vector3f(tf.getScale()),
                new Quaternionf(tf.getRightRotation())
        );
    }

    private static float clampScale(float v) {
        if (!Float.isFinite(v)) {
            return 1.0f;
        }
        return Math.max(0.001f, Math.min(64.0f, v));
    }

    private static Transformation centeredCubeTransform(float sx, float sy, float sz, Quaternionf rot) {
        Quaternionf q = rot != null ? new Quaternionf(rot) : new Quaternionf();
        Vector3f half = new Vector3f(sx * 0.5f, sy * 0.5f, sz * 0.5f).rotate(q);
        return new Transformation(half.negate(), q, new Vector3f(sx, sy, sz), IDENTITY);
    }

    private static Location cleanAnchor(Location loc) {
        return new Location(loc.getWorld(), loc.getX(), loc.getY(), loc.getZ(), 0.0f, 0.0f);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 0A. FxMeshHandle — universal animated RP 3D mesh (blasts, drill, anomaly)
    // ─────────────────────────────────────────────────────────────────────

    public static final class FxMeshHandle implements DualVisual {
        private final Plugin plugin;
        private final String rpMarker;
        private final Material fallbackMaterial;
        private final boolean emissive;
        private final float viewRange;
        private final int defaultInterpTicks;
        private ItemDisplay rpDisplay;
        private BlockDisplay fallbackDisplay;
        private Location currentOrigin;
        private float scaleX;
        private float scaleY;
        private float scaleZ;
        private Quaternionf currentRot = new Quaternionf();
        private boolean removed = false;

        private FxMeshHandle(
                Plugin plugin,
                Location origin,
                String rpMarker,
                Material fallbackMat,
                float initialScale,
                boolean emissive,
                float viewRange,
                int interpTicks
        ) {
            this.plugin = resolvePlugin(plugin);
            this.rpMarker = rpMarker;
            this.fallbackMaterial = fallbackMat != null ? fallbackMat : Material.GOLD_BLOCK;
            this.emissive = emissive;
            this.viewRange = Math.max(0.5f, viewRange);
            this.defaultInterpTicks = Math.max(1, interpTicks);
            this.currentOrigin = cleanAnchor(origin);
            float s = clampScale(initialScale);
            this.scaleX = s;
            this.scaleY = s;
            this.scaleZ = s;

            World world = this.currentOrigin.getWorld();
            Location spawnAnchor = liftedDisplayAnchor(this.currentOrigin);
            Transformation rpTf = new Transformation(new Vector3f(0.0f, -GROUND_ANCHOR_LIFT_Y, 0.0f), new Quaternionf(), new Vector3f(s, s, s), IDENTITY);
            this.rpDisplay = spawnFxItemDisplay(world, spawnAnchor, rpMarker, rpTf, emissive, this.viewRange, 2, this.defaultInterpTicks);

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static FxMeshHandle spawn(
                Plugin plugin,
                Location origin,
                String rpMarker,
                Material fallbackMat,
                float initialScale,
                boolean emissive,
                float viewRange,
                int interpTicks
        ) {
            if (origin == null || origin.getWorld() == null || rpMarker == null || rpMarker.isBlank()) {
                return null;
            }
            return new FxMeshHandle(plugin, origin, rpMarker, fallbackMat, initialScale, emissive, viewRange, interpTicks);
        }

        public static FxMeshHandle spawn(
                Plugin plugin,
                Location origin,
                String rpMarker,
                Material fallbackMat,
                float initialScale,
                boolean emissive
        ) {
            return spawn(plugin, origin, rpMarker, fallbackMat, initialScale, emissive, 5.0f, 2);
        }

        public void updatePose(Location loc, float scaleX, float scaleY, float scaleZ, Quaternionf rot) {
            updatePose(loc, scaleX, scaleY, scaleZ, rot, this.defaultInterpTicks);
        }

        public void updatePose(Location loc, float scaleX, float scaleY, float scaleZ, Quaternionf rot, int interpTicks) {
            if (removed) {
                return;
            }
            boolean worldChanged = false;
            boolean moved = false;
            if (loc != null && loc.getWorld() != null) {
                Location next = cleanAnchor(loc);
                if (!next.getWorld().equals(this.currentOrigin.getWorld())) {
                    worldChanged = true;
                    moved = true;
                } else if (next.distanceSquared(this.currentOrigin) > 1.0e-5) {
                    moved = true;
                }
                this.currentOrigin = next;
            }

            this.scaleX = clampScale(scaleX);
            this.scaleY = clampScale(scaleY);
            this.scaleZ = clampScale(scaleZ);
            this.currentRot = rot != null ? new Quaternionf(rot) : new Quaternionf();
            int dur = Math.max(1, interpTicks);

            Location liftedAnchor = moved ? liftedDisplayAnchor(this.currentOrigin) : null;
            if (rpDisplay != null && rpDisplay.isValid()) {
                if (moved) {
                    rpDisplay.teleport(liftedAnchor);
                }
                Transformation rpTf = new Transformation(
                        new Vector3f(0.0f, -GROUND_ANCHOR_LIFT_Y, 0.0f),
                        new Quaternionf(this.currentRot),
                        new Vector3f(this.scaleX, this.scaleY, this.scaleZ),
                        IDENTITY
                );
                rpDisplay.setInterpolationDelay(0);
                rpDisplay.setInterpolationDuration(dur);
                rpDisplay.setTransformation(rpTf);
                updateCullBoundsIfChanged(rpDisplay, rpTf);
            }
            if (fallbackDisplay != null && fallbackDisplay.isValid()) {
                if (moved) {
                    fallbackDisplay.teleport(liftedAnchor);
                }
                Transformation fbTf = shiftTransformY(centeredCubeTransform(this.scaleX, this.scaleY, this.scaleZ, this.currentRot), -GROUND_ANCHOR_LIFT_Y);
                fallbackDisplay.setInterpolationDelay(0);
                fallbackDisplay.setInterpolationDuration(dur);
                fallbackDisplay.setTransformation(fbTf);
                updateCullBoundsIfChanged(fallbackDisplay, fbTf);
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        public void updatePose(Location loc, float uniformScale, Quaternionf rot) {
            updatePose(loc, uniformScale, uniformScale, uniformScale, rot, this.defaultInterpTicks);
        }

        public void setLocation(Location loc) {
            if (removed || loc == null || loc.getWorld() == null) {
                return;
            }
            Location next = cleanAnchor(loc);
            boolean worldChanged = !next.getWorld().equals(this.currentOrigin.getWorld());
            this.currentOrigin = next;
            Location liftedAnchor = liftedDisplayAnchor(this.currentOrigin);
            if (rpDisplay != null && rpDisplay.isValid()) {
                rpDisplay.teleport(liftedAnchor);
            }
            if (fallbackDisplay != null && fallbackDisplay.isValid()) {
                fallbackDisplay.teleport(liftedAnchor);
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || (fallbackDisplay != null && fallbackDisplay.isValid())) {
                return;
            }
            World world = currentOrigin.getWorld();
            if (world == null) {
                return;
            }
            PartSpec spec = part(fallbackMaterial, 0f, 0f, 0f, 1f, 1f, 1f, 0, emissive);
            this.fallbackDisplay = spawnPartDisplay(
                    world,
                    liftedDisplayAnchor(currentOrigin),
                    spec,
                    shiftTransformY(centeredCubeTransform(scaleX, scaleY, scaleZ, currentRot), -GROUND_ANCHOR_LIFT_Y),
                    viewRange,
                    2,
                    defaultInterpTicks,
                    false
            );
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    showSafe(plugin, p, fallbackDisplay);
                }
            }
        }

        private void despawnFallback() {
            safeRemoveEntity(fallbackDisplay);
            fallbackDisplay = null;
        }

        @Override
        public World getWorld() {
            return currentOrigin != null ? currentOrigin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) {
                return;
            }
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpDisplay);
                hideSafe(plugin, viewer, fallbackDisplay);
            } else {
                hideSafe(plugin, viewer, rpDisplay);
                ensureFallbackSpawned();
                showSafe(plugin, viewer, fallbackDisplay);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) {
                return;
            }
            World world = getWorld();
            if (world == null) {
                return;
            }
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpDisplay);
                    hideSafe(plugin, p, fallbackDisplay);
                } else {
                    hideSafe(plugin, p, rpDisplay);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        showSafe(plugin, p, fallbackDisplay);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (fallbackDisplay != null && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public Location getLocation() {
            return currentOrigin.clone();
        }

        public String getRpMarker() {
            return rpMarker;
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpDisplay);
            addUuidIfPresent(out, fallbackDisplay);
        }

        @Override
        public boolean isAlive() {
            return !removed && rpDisplay != null && !rpDisplay.isDead() && rpDisplay.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpDisplay);
            rpDisplay = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 0B. LaserRingVisual — holographic laser-designator target ring
    // ─────────────────────────────────────────────────────────────────────

    public static final class LaserRingVisual implements DualVisual {
        private static final List<PartSpec> FALLBACK_BRACKETS = List.of(
                part(Material.RED_CONCRETE, 1.10f, 0.06f, 0.0f, 0.24f, 0.08f, 0.72f, 0, true),
                part(Material.RED_CONCRETE, -1.10f, 0.06f, 0.0f, 0.24f, 0.08f, 0.72f, 0, true),
                part(Material.RED_CONCRETE, 0.0f, 0.06f, 1.10f, 0.72f, 0.08f, 0.24f, 0, true),
                part(Material.RED_CONCRETE, 0.0f, 0.06f, -1.10f, 0.72f, 0.08f, 0.24f, 0, true),
                part(Material.GOLD_BLOCK, 0.0f, 0.08f, 0.0f, 0.26f, 0.06f, 0.26f, 0f, 45f, 0f, 0, true)
        );

        private final Plugin plugin;
        private Location currentOrigin;
        private ItemDisplay rpRing;
        private final List<BlockDisplay> fallbackDisplays = new ArrayList<>();
        private float currentRotRad = 0.0f;
        private float currentScale = LASER_RING_BASE_SCALE;
        private BukkitTask task;
        private int tick = 0;
        private int maxTicks = 0;
        private boolean removed = false;

        private LaserRingVisual(Plugin plugin, Location center, int durationTicks) {
            this.plugin = resolvePlugin(plugin);
            this.currentOrigin = cleanAnchor(center).add(0.0, 0.14, 0.0);
            this.maxTicks = durationTicks;
            World world = this.currentOrigin.getWorld();

            this.rpRing = spawnFxItemDisplay(
                    world,
                    liftedDisplayAnchor(this.currentOrigin),
                    FX_LASER_RING,
                    computeRingTransform(0.0f, LASER_RING_BASE_SCALE),
                    true,
                    4.5f,
                    2,
                    2
            );
            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();

            if (durationTicks > 0 && this.plugin != null && this.plugin.isEnabled()) {
                ACTIVE_LASER_RINGS.add(this);
                this.task = Bukkit.getScheduler().runTaskTimer(this.plugin, this::step, 1L, 1L);
            }
        }

        public static LaserRingVisual spawn(Plugin plugin, Location center, int durationTicks) {
            if (center == null || center.getWorld() == null) {
                return null;
            }
            return new LaserRingVisual(plugin, center, Math.max(1, durationTicks));
        }

        public static LaserRingVisual spawn(Plugin plugin, Location center) {
            if (center == null || center.getWorld() == null) {
                return null;
            }
            return new LaserRingVisual(plugin, center, 0);
        }

        private static Transformation computeRingTransform(float rotRad, float scale) {
            float s = clampScale(scale);
            return new Transformation(new Vector3f(0.0f, -GROUND_ANCHOR_LIFT_Y, 0.0f), new Quaternionf().rotateY(rotRad), new Vector3f(s, s, s), IDENTITY);
        }

        private void step() {
            tick++;
            if (removed || tick > maxTicks || currentOrigin.getWorld() == null) {
                remove();
                return;
            }
            float rot = tick * 0.16f;
            float pulse = LASER_RING_BASE_SCALE * (1.0f + 0.12f * (float) Math.sin(tick * 0.35f));
            updatePose(null, rot, pulse);
        }

        public void updatePose(Location loc, float rotRad, float scale) {
            if (removed) {
                return;
            }
            boolean moved = false;
            boolean worldChanged = false;
            if (loc != null && loc.getWorld() != null) {
                Location next = cleanAnchor(loc).add(0.0, 0.14, 0.0);
                if (!next.getWorld().equals(this.currentOrigin.getWorld())) {
                    worldChanged = true;
                    moved = true;
                } else if (next.distanceSquared(this.currentOrigin) > 1.0e-5) {
                    moved = true;
                }
                this.currentOrigin = next;
            }
            this.currentRotRad = rotRad;
            this.currentScale = clampScale(scale);
            Location liftedAnchor = moved ? liftedDisplayAnchor(this.currentOrigin) : null;

            if (rpRing != null && rpRing.isValid()) {
                if (moved) {
                    rpRing.teleport(liftedAnchor);
                }
                Transformation ringTf = computeRingTransform(this.currentRotRad, this.currentScale);
                rpRing.setInterpolationDelay(0);
                rpRing.setInterpolationDuration(2);
                rpRing.setTransformation(ringTf);
                updateCullBoundsIfChanged(rpRing, ringTf);
            }
            if (!fallbackDisplays.isEmpty()) {
                Quaternionf q = new Quaternionf().rotateY(this.currentRotRad);
                float fbScale = this.currentScale / LASER_RING_BASE_SCALE;
                for (int i = 0; i < fallbackDisplays.size(); i++) {
                    BlockDisplay d = fallbackDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    if (moved) {
                        d.teleport(liftedAnchor);
                    }
                    Transformation fbTf = shiftTransformY(computePartTransformation(FALLBACK_BRACKETS.get(i), q, fbScale), -GROUND_ANCHOR_LIFT_Y);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(fbTf);
                    updateCullBoundsIfChanged(d, fbTf);
                }
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackDisplays.isEmpty()) {
                return;
            }
            World world = getWorld();
            if (world == null) {
                return;
            }
            Quaternionf q = new Quaternionf().rotateY(currentRotRad);
            float fbScale = currentScale / LASER_RING_BASE_SCALE;
            Location liftedAnchor = liftedDisplayAnchor(currentOrigin);
            for (PartSpec s : FALLBACK_BRACKETS) {
                fallbackDisplays.add(spawnPartDisplay(
                        world, liftedAnchor, s,
                        shiftTransformY(computePartTransformation(s, q, fbScale), -GROUND_ANCHOR_LIFT_Y),
                        4.0f, 2, 2, false
                ));
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackDisplays) {
                        showSafe(plugin, p, d);
                    }
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackDisplays) {
                safeRemoveEntity(d);
            }
            fallbackDisplays.clear();
        }

        @Override
        public World getWorld() {
            return currentOrigin != null ? currentOrigin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpRing);
                for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpRing);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpRing);
                    for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpRing);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (!fallbackDisplays.isEmpty() && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public Location getOrigin() {
            return currentOrigin.clone();
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpRing);
            for (BlockDisplay d : fallbackDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && rpRing != null && !rpRing.isDead() && rpRing.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            if (task != null) {
                task.cancel();
                task = null;
            }
            ACTIVE_LASER_RINGS.remove(this);
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpRing);
            rpRing = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 1. PadVisual — 3x3 launch complex with retractable service gantry
    // ─────────────────────────────────────────────────────────────────────

    public static final class PadVisual {
        private static final Vector3f TOWER_PIVOT = new Vector3f(0.0f, 0.35f, -1.48f);
        private static final float MAX_RETRACT_DEG = 38.0f;

        private final String padId;
        private final String padIdTag;
        private final Location origin;
        private final Location displayAnchor;
        private final Quaternionf baseYawRot;
        private final List<BlockDisplay> staticParts = new ArrayList<>();
        private final List<BlockDisplay> strobeDisplays = new ArrayList<>();
        private final List<BlockDisplay> towerDisplays = new ArrayList<>();
        private final List<PartSpec> towerSpecs = new ArrayList<>();
        private final List<BlockDisplay> countdownRingDisplays = new ArrayList<>();
        private final TextDisplay statusDisplay;
        private final Interaction interaction;
        private float retractProgress = 0.0f;
        private boolean strobeLit = false;
        private boolean countdownHotColor = false;
        private boolean removed = false;

        private PadVisual(Location origin, float yawDeg, String padId) {
            this.padId = padId;
            this.padIdTag = padIdTag(padId);
            this.origin = cleanAnchor(origin);
            this.displayAnchor = liftedDisplayAnchor(this.origin);
            this.baseYawRot = new Quaternionf().rotateY((float) Math.toRadians(-yawDeg));
            World world = this.origin.getWorld();

            List<PartSpec> baseSpecs = new ArrayList<>();
            baseSpecs.add(part(Material.POLISHED_DEEPSLATE, 0.0f, 0.15f, 0.0f, 3.20f, 0.30f, 3.20f, 0, false));
            baseSpecs.add(part(Material.POLISHED_BLACKSTONE, 0.0f, 0.32f, 0.0f, 2.55f, 0.14f, 2.55f, 0, false));
            baseSpecs.add(part(Material.NETHERITE_BLOCK, 0.0f, 0.36f, 0.0f, 1.45f, 0.14f, 1.45f, 0, false));
            baseSpecs.add(part(Material.MAGMA_BLOCK, 0.0f, 0.40f, 0.0f, 0.92f, 0.08f, 0.92f, 0, true));
            for (int i = 0; i < 4; i++) {
                float angle = i * 90.0f;
                float rad = (float) Math.toRadians(angle);
                float gx = (float) Math.sin(rad) * 0.92f;
                float gz = (float) Math.cos(rad) * 0.92f;
                baseSpecs.add(part(Material.POLISHED_ANDESITE, gx, 0.41f, gz, 0.44f, 0.08f, 0.54f, 0f, angle, 0f, 0, false));
            }
            for (int i = 0; i < 4; i++) {
                float angle = 45.0f + i * 90.0f;
                float rad = (float) Math.toRadians(angle);
                float cx = (float) Math.sin(rad) * 0.88f;
                float cz = (float) Math.cos(rad) * 0.88f;
                baseSpecs.add(part(Material.IRON_BLOCK, cx, 0.62f, cz, 0.24f, 0.56f, 0.28f, -18f, angle, 0f, 0, false));
            }
            float[][] corners = {{-1.42f, -1.42f}, {1.42f, -1.42f}, {-1.42f, 1.42f}, {1.42f, 1.42f}};
            for (float[] c : corners) {
                baseSpecs.add(part(Material.BLACK_CONCRETE, c[0], 0.44f, c[1], 0.32f, 0.28f, 0.32f, 0, false));
                baseSpecs.add(part(Material.YELLOW_CONCRETE, c[0], 0.64f, c[1], 0.28f, 0.16f, 0.28f, 0, false));
            }
            baseSpecs.add(part(Material.POLISHED_BLACKSTONE, 0.0f, 0.45f, -1.48f, 1.05f, 0.42f, 0.56f, 0, false));

            for (PartSpec s : baseSpecs) {
                BlockDisplay d = spawnPartDisplay(world, this.displayAnchor, s,
                        shiftTransformY(computePartTransformation(s, baseYawRot, 1.0f), -GROUND_ANCHOR_LIFT_Y), 2.5f, 1, 2);
                tagPadEntity(d);
                staticParts.add(d);
            }

            for (float[] c : corners) {
                PartSpec lamp = part(Material.REDSTONE_LAMP, c[0], 0.84f, c[1], 0.24f, 0.24f, 0.24f, 0, true);
                BlockDisplay d = spawnPartDisplay(world, this.displayAnchor, lamp,
                        shiftTransformY(computePartTransformation(lamp, baseYawRot, 1.0f), -GROUND_ANCHOR_LIFT_Y), 2.5f, 1, 2);
                tagPadEntity(d);
                strobeDisplays.add(d);
            }

            towerSpecs.add(part(Material.POLISHED_DEEPSLATE, -0.32f, 4.45f, -1.48f, 0.18f, 8.20f, 0.18f, 0, false));
            towerSpecs.add(part(Material.POLISHED_DEEPSLATE, 0.32f, 4.45f, -1.48f, 0.18f, 8.20f, 0.18f, 0, false));
            towerSpecs.add(part(Material.GRAY_CONCRETE, 0.0f, 4.25f, -1.96f, 0.16f, 7.80f, 0.16f, 0, false));
            for (int level = 0; level < 5; level++) {
                float ly = 1.4f + level * 1.65f;
                towerSpecs.add(part(Material.IRON_BLOCK, 0.0f, ly, -1.48f, 0.78f, 0.12f, 0.16f, 0, false));
                towerSpecs.add(part(Material.IRON_BLOCK, -0.16f, ly, -1.72f, 0.10f, 0.10f, 0.56f, 0f, -26f, 0f, 0, false));
                towerSpecs.add(part(Material.IRON_BLOCK, 0.16f, ly, -1.72f, 0.10f, 0.10f, 0.56f, 0f, 26f, 0f, 0, false));
            }
            towerSpecs.add(part(Material.IRON_BLOCK, 0.0f, 3.05f, -1.48f, 0.10f, 1.75f, 0.10f, 0f, 0f, 22f, 0, false));
            towerSpecs.add(part(Material.IRON_BLOCK, 0.0f, 6.35f, -1.48f, 0.10f, 1.75f, 0.10f, 0f, 0f, -22f, 0, false));
            towerSpecs.add(part(Material.GOLD_BLOCK, 0.0f, 3.65f, -0.96f, 0.16f, 0.16f, 1.05f, 0, false));
            towerSpecs.add(part(Material.COPPER_BLOCK, 0.0f, 6.45f, -1.00f, 0.14f, 0.14f, 0.96f, 0, false));
            towerSpecs.add(part(Material.SEA_LANTERN, 0.0f, 8.70f, -1.48f, 0.34f, 0.34f, 0.34f, 0, true));

            for (PartSpec s : towerSpecs) {
                BlockDisplay d = spawnPartDisplay(world, this.displayAnchor, s,
                        shiftTransformY(computeHingedPartTransformation(s, baseYawRot, TOWER_PIVOT, IDENTITY), -GROUND_ANCHOR_LIFT_Y), 2.8f, 1, 4);
                tagPadEntity(d);
                towerDisplays.add(d);
            }

            Vector3f labelOffset = new Vector3f(1.65f, 2.35f, 0.0f).rotate(baseYawRot);
            Location textLoc = this.origin.clone().add(labelOffset.x, labelOffset.y, labelOffset.z);
            this.statusDisplay = world.spawn(textLoc, TextDisplay.class, td -> {
                td.setPersistent(false);
                td.addScoreboardTag(FX_TAG);
                td.addScoreboardTag(PAD_PART_TAG);
                if (this.padIdTag != null) {
                    td.addScoreboardTag(this.padIdTag);
                }
                td.setBillboard(Display.Billboard.CENTER);
                td.setBackgroundColor(BOARD_BG_DARK);
                td.setShadowed(true);
                td.setLineWidth(230);
                td.setViewRange(1.8f);
                td.setShadowRadius(0.0f);
                td.setShadowStrength(0.0f);
                td.setBrightness(FULL_BRIGHT);
                td.setDisplayWidth(MIN_CULL_BOX);
                td.setDisplayHeight(MIN_CULL_BOX);
                PackVisuals.ensureShaderSafeDisplay(td);
                td.text(Component.text("Launch Complex", ChatUi.GOLD));
            });

            this.interaction = world.spawn(this.origin.clone().add(0.0, 0.15, 0.0), Interaction.class, inter -> {
                inter.setPersistent(false);
                inter.addScoreboardTag(FX_TAG);
                inter.addScoreboardTag(PAD_PART_TAG);
                if (this.padIdTag != null) {
                    inter.addScoreboardTag(this.padIdTag);
                }
                inter.setInteractionWidth(3.2f);
                inter.setInteractionHeight(2.6f);
                inter.setResponsive(true);
            });
        }

        private void tagPadEntity(Entity e) {
            if (e == null) {
                return;
            }
            e.setPersistent(false);
            e.addScoreboardTag(FX_TAG);
            e.addScoreboardTag(PAD_PART_TAG);
            if (this.padIdTag != null) {
                e.addScoreboardTag(this.padIdTag);
            }
        }

        public static PadVisual spawn(Location origin, float yawDeg) {
            return new PadVisual(origin, yawDeg, null);
        }

        public static PadVisual spawn(Location origin, float yawDeg, String padId) {
            return new PadVisual(origin, yawDeg, padId);
        }

        public String getPadId() {
            return padId;
        }

        public void setTowerRetractProgress(float progress) {
            if (removed) {
                return;
            }
            float clamped = Math.max(0.0f, Math.min(1.0f, progress));
            if (Math.abs(clamped - this.retractProgress) < 0.005f) {
                return;
            }
            this.retractProgress = clamped;
            Quaternionf hingeRot = new Quaternionf().rotateX((float) Math.toRadians(-clamped * MAX_RETRACT_DEG));
            for (int i = 0; i < towerDisplays.size(); i++) {
                BlockDisplay d = towerDisplays.get(i);
                if (d == null || !d.isValid()) continue;
                Transformation tf = shiftTransformY(computeHingedPartTransformation(towerSpecs.get(i), baseYawRot, TOWER_PIVOT, hingeRot), -GROUND_ANCHOR_LIFT_Y);
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(4);
                d.setTransformation(tf);
                updateCullBoundsIfChanged(d, tf);
            }
        }

        public void setStrobeLit(boolean lit) {
            if (removed || this.strobeLit == lit) {
                return;
            }
            this.strobeLit = lit;
            BlockData data = (lit ? Material.OCHRE_FROGLIGHT : Material.REDSTONE_LAMP).createBlockData();
            for (BlockDisplay d : strobeDisplays) {
                if (d != null && d.isValid()) {
                    d.setBlock(data);
                }
            }
        }

        /**
         * Lazily-spawned pulsating countdown ring around the launch pad (zero extra entities
         * while idle; smoothly contracts and heats up as {@code progress} advances 0.0 -> 1.0).
         */
        public void setCountdownGlow(boolean active, float progress) {
            if (removed || !active) {
                clearCountdownRing();
                return;
            }
            World world = origin.getWorld();
            if (world == null) {
                return;
            }
            float clamped = Math.max(0.0f, Math.min(1.0f, Float.isFinite(progress) ? progress : 0.0f));
            boolean hot = clamped >= 0.65f;
            float pulse = (float) Math.sin(clamped * Math.PI * 10.0) * 0.06f;
            float radius = 2.18f - clamped * 0.52f + pulse;
            float ringY = 0.34f + clamped * 0.22f;
            float thickness = 0.11f + clamped * 0.06f;
            float segLen = radius * 0.80f;
            Quaternionf spin = new Quaternionf(baseYawRot).rotateY(clamped * (float) (Math.PI * 2.0));

            if (countdownRingDisplays.isEmpty()) {
                this.countdownHotColor = hot;
                Material mat = hot ? Material.OCHRE_FROGLIGHT : Material.SEA_LANTERN;
                for (int i = 0; i < 8; i++) {
                    float angle = i * 45.0f;
                    float rad = (float) Math.toRadians(angle);
                    float rx = (float) Math.sin(rad) * radius;
                    float rz = (float) Math.cos(rad) * radius;
                    PartSpec spec = part(mat, rx, ringY, rz, segLen, thickness, thickness, 0f, angle, 0f, 0, true);
                    BlockDisplay ringPart = spawnPartDisplay(
                            world, this.displayAnchor, spec,
                            shiftTransformY(computePartTransformation(spec, spin, 1.0f), -GROUND_ANCHOR_LIFT_Y),
                            3.0f, 1, 3, true
                    );
                    tagPadEntity(ringPart);
                    countdownRingDisplays.add(ringPart);
                }
                return;
            }

            if (this.countdownHotColor != hot) {
                this.countdownHotColor = hot;
                BlockData data = (hot ? Material.OCHRE_FROGLIGHT : Material.SEA_LANTERN).createBlockData();
                for (BlockDisplay d : countdownRingDisplays) {
                    if (d != null && d.isValid()) {
                        d.setBlock(data);
                    }
                }
            }
            for (int i = 0; i < countdownRingDisplays.size(); i++) {
                BlockDisplay d = countdownRingDisplays.get(i);
                if (d == null || !d.isValid()) continue;
                float angle = i * 45.0f;
                float rad = (float) Math.toRadians(angle);
                float rx = (float) Math.sin(rad) * radius;
                float rz = (float) Math.cos(rad) * radius;
                PartSpec spec = part(hot ? Material.OCHRE_FROGLIGHT : Material.SEA_LANTERN,
                        rx, ringY, rz, segLen, thickness, thickness, 0f, angle, 0f, 0, true);
                Transformation ringTf = shiftTransformY(computePartTransformation(spec, spin, 1.0f), -GROUND_ANCHOR_LIFT_Y);
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(3);
                d.setTransformation(ringTf);
                updateCullBoundsIfChanged(d, ringTf);
            }
        }

        private void clearCountdownRing() {
            for (BlockDisplay d : countdownRingDisplays) {
                safeRemoveEntity(d);
            }
            countdownRingDisplays.clear();
            this.countdownHotColor = false;
        }

        public void setStatusText(Component text) {
            if (!removed && statusDisplay != null && statusDisplay.isValid() && text != null) {
                statusDisplay.text(text);
            }
        }

        public UUID getInteractionUuid() {
            return interaction != null ? interaction.getUniqueId() : null;
        }

        public Location getOrigin() {
            return origin.clone();
        }

        public Location getRocketMountLocation() {
            return origin.clone().add(0.0, 0.44, 0.0);
        }

        public void collectEntityUuids(Set<UUID> out) {
            if (out == null || removed) {
                return;
            }
            for (BlockDisplay d : staticParts) {
                addUuidIfPresent(out, d);
            }
            for (BlockDisplay d : strobeDisplays) {
                addUuidIfPresent(out, d);
            }
            for (BlockDisplay d : towerDisplays) {
                addUuidIfPresent(out, d);
            }
            for (BlockDisplay d : countdownRingDisplays) {
                addUuidIfPresent(out, d);
            }
            addUuidIfPresent(out, statusDisplay);
            addUuidIfPresent(out, interaction);
        }

        public boolean isAlive() {
            if (removed || interaction == null || interaction.isDead() || !interaction.isValid()) {
                return false;
            }
            if (staticParts.isEmpty() || strobeDisplays.isEmpty() || towerDisplays.isEmpty()) {
                return false;
            }
            BlockDisplay base = staticParts.get(0);
            BlockDisplay tower = towerDisplays.get(0);
            return base != null && !base.isDead() && base.isValid()
                    && tower != null && !tower.isDead() && tower.isValid();
        }

        public void remove() {
            removed = true;
            for (BlockDisplay d : staticParts) {
                safeRemoveEntity(d);
            }
            for (BlockDisplay d : strobeDisplays) {
                safeRemoveEntity(d);
            }
            for (BlockDisplay d : towerDisplays) {
                safeRemoveEntity(d);
            }
            clearCountdownRing();
            safeRemoveEntity(statusDisplay);
            safeRemoveEntity(interaction);
            staticParts.clear();
            strobeDisplays.clear();
            towerDisplays.clear();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 2. RocketVisual — 15 unique 3D rockets (RP: 2 entities; lazy fallback)
    // ─────────────────────────────────────────────────────────────────────

    public static final class RocketVisual implements DualVisual {
        private final Plugin plugin;
        private final WarheadClass type;
        private final float hullScale;
        private final List<PartSpec> remainingFallbackSpecs;
        private final List<BlockDisplay> fallbackDisplays = new ArrayList<>();
        private final Set<Integer> detachedGroups = ConcurrentHashMap.newKeySet();
        private ItemDisplay rpHull;
        private ItemDisplay rpPlume;
        private Location currentOrigin;
        private Quaternionf currentOrientation = new Quaternionf();
        private Vector3f currentDir = new Vector3f(0.0f, 1.0f, 0.0f);
        private float thrustIntensity = 0.0f;
        private boolean removed = false;

        private RocketVisual(Plugin plugin, WarheadClass type, Location origin) {
            this.plugin = resolvePlugin(plugin);
            this.type = type != null ? type : WarheadClass.NUKE;
            this.hullScale = clampScale((float) (this.type.heightBlocks() / ROCKET_MODEL_HEIGHT_BLOCKS));
            this.remainingFallbackSpecs = new ArrayList<>(buildRocketBlueprint(this.type));
            this.currentOrigin = cleanAnchor(origin);
            World world = this.currentOrigin.getWorld();

            Location spawnAnchor = liftedDisplayAnchor(this.currentOrigin);
            this.rpHull = spawnFxItemDisplay(
                    world,
                    spawnAnchor,
                    rocketFxMarker(this.type),
                    computeHullTransform(this.currentOrientation),
                    false,
                    5.0f,
                    2,
                    2
            );
            this.rpPlume = spawnFxItemDisplay(
                    world,
                    spawnAnchor,
                    FX_EXHAUST_PLUME,
                    computePlumeTransform(this.currentOrientation, 0.0f, 0.5f),
                    true,
                    5.0f,
                    2,
                    2
            );
            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static RocketVisual spawn(Plugin plugin, WarheadClass type, Location origin) {
            return new RocketVisual(plugin, type, origin);
        }

        private Transformation computeHullTransform(Quaternionf rot) {
            Vector3f offset = new Vector3f(0.0f, ROCKET_MODEL_BASE_OFFSET_Y * hullScale, 0.0f).rotate(rot);
            offset.y -= GROUND_ANCHOR_LIFT_Y;
            return new Transformation(offset, new Quaternionf(rot), new Vector3f(hullScale, hullScale, hullScale), IDENTITY);
        }

        private Transformation computePlumeTransform(Quaternionf rot, float thrust, float flicker) {
            if (thrust <= 0.01f) {
                return new Transformation(new Vector3f(0.0f, -GROUND_ANCHOR_LIFT_Y, 0.0f), new Quaternionf(rot), new Vector3f(0.001f, 0.001f, 0.001f), IDENTITY);
            }
            float w = clampScale(PLUME_BASE_WIDTH * (0.65f + 0.55f * thrust) * (0.94f + 0.12f * flicker));
            float len = clampScale(PLUME_BASE_LENGTH * (0.45f + 0.95f * thrust) * (0.92f + 0.16f * flicker));
            // Throat of fx_exhaust_plume is at local Y=0.0; inset 0.12 blocks inside the nozzle
            Vector3f offset = new Vector3f(0.0f, PLUME_THROAT_INSET_Y, 0.0f).rotate(rot);
            offset.y -= GROUND_ANCHOR_LIFT_Y;
            return new Transformation(offset, new Quaternionf(rot), new Vector3f(w, len, w), IDENTITY);
        }

        public void setThrustIntensity(float intensity) {
            if (removed) {
                return;
            }
            float clamped = Math.max(0.0f, Math.min(1.0f, Float.isFinite(intensity) ? intensity : 0.0f));
            boolean significant = Math.abs(clamped - this.thrustIntensity) > 0.015f || clamped > 0.01f;
            this.thrustIntensity = clamped;
            if (significant && rpPlume != null && rpPlume.isValid()) {
                float flicker = ThreadLocalRandom.current().nextFloat();
                Transformation plumeTf = computePlumeTransform(this.currentOrientation, this.thrustIntensity, flicker);
                rpPlume.setInterpolationDelay(0);
                rpPlume.setInterpolationDuration(2);
                rpPlume.setTransformation(plumeTf);
                updateCullBoundsIfChanged(rpPlume, plumeTf);
            }
        }

        public float getThrustIntensity() {
            return thrustIntensity;
        }

        public void updateTransform(Location newPos, Vector direction) {
            Vector3f dir = direction != null
                    ? new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ())
                    : new Vector3f(0.0f, 1.0f, 0.0f);
            updateTransform(newPos, dir, 0.0f);
        }

        public void updateTransform(Location newPos, Vector3f direction, float rollRadians) {
            if (removed || newPos == null || newPos.getWorld() == null) {
                return;
            }
            Location next = cleanAnchor(newPos);
            boolean worldChanged = !next.getWorld().equals(this.currentOrigin.getWorld());
            boolean moved = worldChanged || next.distanceSquared(this.currentOrigin) > 1.0e-5;
            this.currentOrigin = next;
            if (direction != null && direction.lengthSquared() > 1.0e-6f) {
                this.currentDir = new Vector3f(direction).normalize();
            }
            this.currentOrientation = orientationFromDirection(this.currentDir, rollRadians);
            Location liftedAnchor = moved ? liftedDisplayAnchor(this.currentOrigin) : null;

            if (rpHull != null && rpHull.isValid()) {
                if (moved) {
                    rpHull.teleport(liftedAnchor);
                }
                Transformation hullTf = computeHullTransform(this.currentOrientation);
                rpHull.setInterpolationDelay(0);
                rpHull.setInterpolationDuration(2);
                rpHull.setTransformation(hullTf);
                updateCullBoundsIfChanged(rpHull, hullTf);
            }
            if (rpPlume != null && rpPlume.isValid()) {
                if (moved) {
                    rpPlume.teleport(liftedAnchor);
                }
                float flicker = ThreadLocalRandom.current().nextFloat();
                Transformation plumeTf = computePlumeTransform(this.currentOrientation, this.thrustIntensity, flicker);
                rpPlume.setInterpolationDelay(0);
                rpPlume.setInterpolationDuration(2);
                rpPlume.setTransformation(plumeTf);
                updateCullBoundsIfChanged(rpPlume, plumeTf);
            }

            if (!fallbackDisplays.isEmpty()) {
                int count = Math.min(fallbackDisplays.size(), remainingFallbackSpecs.size());
                for (int i = 0; i < count; i++) {
                    BlockDisplay d = fallbackDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    if (moved) {
                        d.teleport(liftedAnchor);
                    }
                    Transformation fbTf = shiftTransformY(computePartTransformation(remainingFallbackSpecs.get(i), this.currentOrientation, 1.0f), -GROUND_ANCHOR_LIFT_Y);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(fbTf);
                    updateCullBoundsIfChanged(d, fbTf);
                }
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        public DetachedStageVisual detachStage(int stageGroup, Vector initialVelocity) {
            if (removed || !detachedGroups.add(stageGroup)) {
                return null;
            }
            // Strip detached stage from lazy vanilla fallback (and remaining spec list)
            if (!fallbackDisplays.isEmpty()) {
                Iterator<PartSpec> specIt = remainingFallbackSpecs.iterator();
                Iterator<BlockDisplay> dispIt = fallbackDisplays.iterator();
                while (specIt.hasNext() && dispIt.hasNext()) {
                    PartSpec s = specIt.next();
                    BlockDisplay d = dispIt.next();
                    if (s.stageGroup == stageGroup) {
                        safeRemoveEntity(d);
                        specIt.remove();
                        dispIt.remove();
                    }
                }
            } else {
                remainingFallbackSpecs.removeIf(s -> s.stageGroup == stageGroup);
            }

            World world = getWorld();
            if (world == null || plugin == null || !plugin.isEnabled()) {
                return null;
            }
            // Compact 3-part burning booster debris visible to all viewers (RP and vanilla)
            List<PartSpec> debrisSpecs = List.of(
                    part(Material.NETHERITE_BLOCK, 0.0f, 0.36f, 0.0f, 0.92f, 0.72f, 0.92f, stageGroup, false),
                    part(Material.POLISHED_DEEPSLATE, 0.0f, 1.35f, 0.0f, 1.06f, 1.45f, 1.06f, stageGroup, false),
                    part(Material.MAGMA_BLOCK, 0.0f, 0.14f, 0.0f, 0.62f, 0.28f, 0.62f, stageGroup, true)
            );
            List<BlockDisplay> debrisDisplays = new ArrayList<>(debrisSpecs.size());
            for (PartSpec s : debrisSpecs) {
                debrisDisplays.add(spawnPartDisplay(
                        world,
                        this.currentOrigin,
                        s,
                        computePartTransformation(s, this.currentOrientation, 1.0f),
                        4.0f,
                        2,
                        2,
                        true
                ));
            }
            DetachedStageVisual debris = new DetachedStageVisual(
                    plugin,
                    this.currentOrigin.clone(),
                    new Quaternionf(this.currentOrientation),
                    initialVelocity != null ? initialVelocity.clone() : new Vector(0.0, -0.35, 0.0),
                    debrisSpecs,
                    debrisDisplays
            );
            debris.start();
            return debris;
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackDisplays.isEmpty() || remainingFallbackSpecs.isEmpty()) {
                return;
            }
            World world = getWorld();
            if (world == null) {
                return;
            }
            Location liftedAnchor = liftedDisplayAnchor(this.currentOrigin);
            for (PartSpec spec : remainingFallbackSpecs) {
                fallbackDisplays.add(spawnPartDisplay(
                        world,
                        liftedAnchor,
                        spec,
                        shiftTransformY(computePartTransformation(spec, this.currentOrientation, 1.0f), -GROUND_ANCHOR_LIFT_Y),
                        4.5f,
                        2,
                        2,
                        false
                ));
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackDisplays) {
                        showSafe(plugin, p, d);
                    }
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackDisplays) {
                safeRemoveEntity(d);
            }
            fallbackDisplays.clear();
        }

        @Override
        public World getWorld() {
            return currentOrigin != null ? currentOrigin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpHull);
                showSafe(plugin, viewer, rpPlume);
                for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpHull);
                hideSafe(plugin, viewer, rpPlume);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpHull);
                    showSafe(plugin, p, rpPlume);
                    for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpHull);
                    hideSafe(plugin, p, rpPlume);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (!fallbackDisplays.isEmpty() && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public WarheadClass getType() {
            return type;
        }

        public Location getOrigin() {
            return currentOrigin.clone();
        }

        public Location getNoseLocation() {
            Vector3f tip = new Vector3f(0.0f, (float) type.heightBlocks(), 0.0f).rotate(currentOrientation);
            return currentOrigin.clone().add(tip.x, tip.y, tip.z);
        }

        public Location getEngineNozzleLocation() {
            Vector3f base = new Vector3f(0.0f, -0.15f, 0.0f).rotate(currentOrientation);
            return currentOrigin.clone().add(base.x, base.y, base.z);
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpHull);
            addUuidIfPresent(out, rpPlume);
            for (BlockDisplay d : fallbackDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && rpHull != null && !rpHull.isDead() && rpHull.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpHull);
            safeRemoveEntity(rpPlume);
            rpHull = null;
            rpPlume = null;
            despawnFallback();
            remainingFallbackSpecs.clear();
        }
    }

    /**
     * Tumbling detached rocket booster stage after separation. Auto-cleans on impact or plugin disable.
     */
    public static final class DetachedStageVisual {
        private final Plugin plugin;
        private final Location pos;
        private final Quaternionf rot;
        private final Vector velocity;
        private final List<PartSpec> specs;
        private final List<BlockDisplay> displays;
        private final Vector3f spinAxis;
        private BukkitTask task;
        private int ticksAlive = 0;

        private DetachedStageVisual(
                Plugin plugin,
                Location pos,
                Quaternionf rot,
                Vector velocity,
                List<PartSpec> specs,
                List<BlockDisplay> displays
        ) {
            this.plugin = plugin;
            this.pos = pos;
            this.rot = rot;
            this.velocity = velocity;
            this.specs = specs;
            this.displays = displays;
            this.spinAxis = new Vector3f(0.75f, 0.25f, 0.61f).normalize();
        }

        private void start() {
            ACTIVE_DEBRIS.add(this);
            this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        }

        private void tick() {
            ticksAlive++;
            if (ticksAlive > 65 || pos.getWorld() == null || pos.getY() < pos.getWorld().getMinHeight() + 2) {
                remove();
                return;
            }
            velocity.setY(Math.max(-2.8, velocity.getY() - 0.075));
            velocity.multiply(0.985);
            pos.add(velocity);
            rot.mul(new Quaternionf().fromAxisAngleRad(spinAxis, 0.14f));

            if (!pos.getWorld().isChunkLoaded(pos.getBlockX() >> 4, pos.getBlockZ() >> 4)) {
                remove();
                return;
            }
            Location anchor = cleanAnchor(pos);
            for (int i = 0; i < displays.size(); i++) {
                BlockDisplay d = displays.get(i);
                if (d == null || !d.isValid()) continue;
                d.teleport(anchor);
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(2);
                d.setTransformation(computePartTransformation(specs.get(i), rot, 1.0f));
            }
            if (ticksAlive % 2 == 0) {
                pos.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, pos, 3, 0.4, 0.4, 0.4, 0.025);
                if (ticksAlive < 42) {
                    pos.getWorld().spawnParticle(Particle.FLAME, pos, 4, 0.25, 0.25, 0.25, 0.04);
                }
            }
            if (pos.getBlockY() < pos.getWorld().getMaxHeight() && pos.getBlock().getType().isSolid()) {
                pos.getWorld().spawnParticle(Particle.EXPLOSION, pos, 2, 0.4, 0.4, 0.4, 0.0);
                remove();
            }
        }

        public void collectEntityUuids(Set<UUID> out) {
            for (BlockDisplay d : displays) {
                addUuidIfPresent(out, d);
            }
        }

        public void remove() {
            if (task != null) {
                task.cancel();
                task = null;
            }
            for (BlockDisplay d : displays) {
                safeRemoveEntity(d);
            }
            displays.clear();
            ACTIVE_DEBRIS.remove(this);
        }
    }

    /**
     * Compact 3D submunition visual for MIRV / cluster warheads (RP fx_mirv_warhead + lazy fallback).
     */
    public static final class SubmunitionVisual implements DualVisual {
        private final Plugin plugin;
        private final List<PartSpec> fallbackSpecs;
        private final List<BlockDisplay> fallbackDisplays = new ArrayList<>();
        private ItemDisplay rpWarhead;
        private Location pos;
        private Quaternionf lastRot = new Quaternionf();
        private boolean removed = false;

        private SubmunitionVisual(Plugin plugin, Location origin, Material bodyMat, Material glowMat) {
            this.plugin = resolvePlugin(plugin);
            this.pos = cleanAnchor(origin);
            this.fallbackSpecs = List.of(
                    part(glowMat, 0.0f, 0.12f, 0.0f, 0.28f, 0.26f, 0.28f, 0, true),
                    part(bodyMat, 0.0f, 0.62f, 0.0f, 0.34f, 0.85f, 0.34f, 0f, 45f, 0f, 0, false),
                    part(Material.GOLD_BLOCK, 0.0f, 1.18f, 0.0f, 0.22f, 0.36f, 0.22f, 0, true)
            );
            World world = this.pos.getWorld();
            this.rpWarhead = spawnFxItemDisplay(
                    world,
                    this.pos,
                    FX_MIRV_WARHEAD,
                    computeRpTransform(this.lastRot),
                    true,
                    4.5f,
                    2,
                    2
            );
            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static SubmunitionVisual spawn(Location origin, Material bodyMat, Material glowMat) {
            return new SubmunitionVisual(null, origin, bodyMat, glowMat);
        }

        public static SubmunitionVisual spawn(Plugin plugin, Location origin, Material bodyMat, Material glowMat) {
            return new SubmunitionVisual(plugin, origin, bodyMat, glowMat);
        }

        private static Transformation computeRpTransform(Quaternionf q) {
            float s = MIRV_WARHEAD_RP_SCALE;
            return new Transformation(new Vector3f(), new Quaternionf(q), new Vector3f(s, s, s), IDENTITY);
        }

        public void update(Location newPos, Vector direction) {
            if (removed || newPos == null || newPos.getWorld() == null) return;
            if (!newPos.getWorld().isChunkLoaded(newPos.getBlockX() >> 4, newPos.getBlockZ() >> 4)) return;
            Location next = cleanAnchor(newPos);
            boolean worldChanged = !next.getWorld().equals(this.pos.getWorld());
            this.pos = next;
            Vector3f dir = direction != null
                    ? new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ())
                    : new Vector3f(0.0f, -1.0f, 0.0f);
            this.lastRot = orientationFromDirection(dir, 0.0f);

            if (rpWarhead != null && rpWarhead.isValid()) {
                rpWarhead.teleport(this.pos);
                rpWarhead.setInterpolationDelay(0);
                rpWarhead.setInterpolationDuration(2);
                rpWarhead.setTransformation(computeRpTransform(this.lastRot));
            }
            if (!fallbackDisplays.isEmpty()) {
                for (int i = 0; i < fallbackDisplays.size(); i++) {
                    BlockDisplay d = fallbackDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    d.teleport(this.pos);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(computePartTransformation(fallbackSpecs.get(i), this.lastRot, 1.0f));
                }
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackDisplays.isEmpty()) return;
            World world = getWorld();
            if (world == null) return;
            for (PartSpec s : fallbackSpecs) {
                fallbackDisplays.add(spawnPartDisplay(
                        world, this.pos, s, computePartTransformation(s, this.lastRot, 1.0f), 3.2f, 2, 2, false
                ));
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackDisplays) {
                safeRemoveEntity(d);
            }
            fallbackDisplays.clear();
        }

        @Override
        public World getWorld() {
            return pos != null ? pos.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpWarhead);
                for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpWarhead);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpWarhead);
                    for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpWarhead);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (!fallbackDisplays.isEmpty() && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpWarhead);
            for (BlockDisplay d : fallbackDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && rpWarhead != null && !rpWarhead.isDead() && rpWarhead.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpWarhead);
            rpWarhead = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3. VaporConeVisual — transonic Prandtl-Glauert cone (RP: 1 entity)
    // ─────────────────────────────────────────────────────────────────────

    public static final class VaporConeVisual implements DualVisual {
        private final Plugin plugin;
        private final Location anchor;
        private final Quaternionf orientation;
        private final List<PartSpec> fallbackSpecs = new ArrayList<>();
        private final List<BlockDisplay> fallbackDisplays = new ArrayList<>();
        private ItemDisplay rpCone;
        private BukkitTask task;
        private int tick = 0;
        private float currentProgress = 0.0f;
        private boolean removed = false;

        private VaporConeVisual(Plugin plugin, Location origin, Vector3f direction) {
            this.plugin = resolvePlugin(plugin);
            this.anchor = cleanAnchor(origin);
            this.orientation = orientationFromDirection(direction != null ? direction : WORLD_UP, 0.0f);
            World world = this.anchor.getWorld();

            fallbackSpecs.add(part(Material.QUARTZ_BLOCK, 0.0f, 0.0f, 0.0f, 1.15f, 0.14f, 1.15f, 0, true));
            for (int i = 0; i < 8; i++) {
                float angle = i * 45.0f;
                float rad = (float) Math.toRadians(angle);
                float px = (float) Math.sin(rad) * 1.15f;
                float pz = (float) Math.cos(rad) * 1.15f;
                fallbackSpecs.add(part(Material.WHITE_STAINED_GLASS, px, -0.32f, pz, 0.88f, 0.12f, 0.96f, 38f, angle, 0f, 0, true));
            }

            this.rpCone = spawnFxItemDisplay(
                    world,
                    this.anchor,
                    FX_MACH_CONE,
                    computeRpConeTransform(0.0f),
                    true,
                    5.0f,
                    1,
                    2
            );
            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        private Transformation computeRpConeTransform(float progress) {
            float radial = clampScale(1.35f + progress * 4.35f);
            float axial = clampScale(Math.max(0.24f, 1.20f - progress * 0.88f));
            return new Transformation(new Vector3f(), new Quaternionf(orientation), new Vector3f(radial, axial, radial), IDENTITY);
        }

        public static VaporConeVisual spawn(Plugin plugin, Location origin, Vector3f direction) {
            if (plugin == null || origin == null || origin.getWorld() == null) {
                return null;
            }
            VaporConeVisual cone = new VaporConeVisual(plugin, origin, direction);
            cone.start();
            return cone;
        }

        public static VaporConeVisual spawn(Plugin plugin, Location origin, Vector direction) {
            Vector3f dir = direction != null
                    ? new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ())
                    : new Vector3f(0.0f, 1.0f, 0.0f);
            return spawn(plugin, origin, dir);
        }

        private void start() {
            ACTIVE_VAPOR_CONES.add(this);
            if (plugin != null && plugin.isEnabled()) {
                this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::step, 1L, 1L);
            }
        }

        private void step() {
            tick++;
            if (removed || tick > 14 || anchor.getWorld() == null) {
                remove();
                return;
            }
            this.currentProgress = tick / 14.0f;
            if (rpCone != null && rpCone.isValid()) {
                Transformation coneTf = computeRpConeTransform(currentProgress);
                rpCone.setInterpolationDelay(0);
                rpCone.setInterpolationDuration(2);
                rpCone.setTransformation(coneTf);
                updateCullBoundsIfChanged(rpCone, coneTf);
            }
            if (!fallbackDisplays.isEmpty()) {
                float radial = 0.65f + currentProgress * 2.25f;
                float axial = Math.max(0.15f, 1.0f - currentProgress * 0.78f);
                for (int i = 0; i < fallbackDisplays.size(); i++) {
                    BlockDisplay d = fallbackDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    Transformation fbTf = computeAnisotropicTransformation(fallbackSpecs.get(i), orientation, radial, axial);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(fbTf);
                    updateCullBoundsIfChanged(d, fbTf);
                }
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackDisplays.isEmpty()) return;
            World world = getWorld();
            if (world == null) return;
            float radial = 0.65f + currentProgress * 2.25f;
            float axial = Math.max(0.15f, 1.0f - currentProgress * 0.78f);
            for (PartSpec s : fallbackSpecs) {
                fallbackDisplays.add(spawnPartDisplay(
                        world, this.anchor, s,
                        computeAnisotropicTransformation(s, orientation, radial, axial),
                        4.0f, 1, 2, false
                ));
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackDisplays) {
                safeRemoveEntity(d);
            }
            fallbackDisplays.clear();
        }

        @Override
        public World getWorld() {
            return anchor != null ? anchor.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpCone);
                for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpCone);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpCone);
                    for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpCone);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (!fallbackDisplays.isEmpty() && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpCone);
            for (BlockDisplay d : fallbackDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && rpCone != null && !rpCone.isDead() && rpCone.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            if (task != null) {
                task.cancel();
                task = null;
            }
            ACTIVE_VAPOR_CONES.remove(this);
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpCone);
            rpCone = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 4. RadarArcVisual — holographic 3D trajectory arc with live blip
    // ─────────────────────────────────────────────────────────────────────

    public static final class RadarArcVisual {
        private static final int DOT_COUNT = 12;

        private final Location anchor;
        private final Vector3f p0;
        private final Vector3f p1;
        private final Vector3f p2;
        private final List<BlockDisplay> arcDots = new ArrayList<>();
        private final BlockDisplay liveBlip;
        private final BlockDisplay targetMarker;

        private RadarArcVisual(Location hologramOrigin, Location worldStart, Location worldTarget, float spanBlocks) {
            this.anchor = cleanAnchor(hologramOrigin);
            World world = this.anchor.getWorld();

            double dx = (worldTarget != null && worldStart != null) ? (worldTarget.getX() - worldStart.getX()) : spanBlocks;
            double dz = (worldTarget != null && worldStart != null) ? (worldTarget.getZ() - worldStart.getZ()) : 0.0;
            double horiz = Math.hypot(dx, dz);
            float dirX = horiz > 0.01 ? (float) (dx / horiz) : 1.0f;
            float dirZ = horiz > 0.01 ? (float) (dz / horiz) : 0.0f;
            float half = Math.max(0.6f, spanBlocks * 0.5f);
            float apexH = Math.max(0.55f, spanBlocks * 0.62f);

            this.p0 = new Vector3f(-dirX * half, 0.0f, -dirZ * half);
            this.p1 = new Vector3f(0.0f, apexH, 0.0f);
            this.p2 = new Vector3f(dirX * half, 0.0f, dirZ * half);

            for (int i = 0; i < DOT_COUNT; i++) {
                float t = i / (float) (DOT_COUNT - 1);
                Vector3f pt = sampleQuadratic(p0, p1, p2, t);
                Material mat = (i % 3 == 0) ? Material.SEA_LANTERN : Material.CYAN_STAINED_GLASS;
                PartSpec dot = part(mat, pt.x, pt.y, pt.z, 0.085f, 0.085f, 0.085f, 0, true);
                arcDots.add(spawnPartDisplay(world, this.anchor, dot,
                        computePartTransformation(dot, IDENTITY, 1.0f), 1.8f, 1, 2));
            }

            PartSpec endSpec = part(Material.REDSTONE_BLOCK, p2.x, p2.y, p2.z, 0.14f, 0.14f, 0.14f, 0f, 45f, 0f, 0, true);
            this.targetMarker = spawnPartDisplay(world, this.anchor, endSpec,
                    computePartTransformation(endSpec, IDENTITY, 1.0f), 1.8f, 1, 2);

            PartSpec blipSpec = part(Material.GOLD_BLOCK, p0.x, p0.y, p0.z, 0.17f, 0.17f, 0.17f, 45f, 45f, 0f, 0, true);
            this.liveBlip = spawnPartDisplay(world, this.anchor, blipSpec,
                    computePartTransformation(blipSpec, IDENTITY, 1.0f), 1.8f, 1, 2);
            ACTIVE_RADAR_ARCS.add(this);
        }

        public static RadarArcVisual spawn(Location hologramOrigin, Location worldStart, Location worldTarget) {
            return spawn(hologramOrigin, worldStart, worldTarget, 1.9f);
        }

        public static RadarArcVisual spawn(Location hologramOrigin, Location worldStart, Location worldTarget, float spanBlocks) {
            if (hologramOrigin == null || hologramOrigin.getWorld() == null) {
                return null;
            }
            return new RadarArcVisual(hologramOrigin, worldStart, worldTarget, spanBlocks);
        }

        public void updateProgress(double progress) {
            if (liveBlip == null || !liveBlip.isValid()) {
                return;
            }
            float t = (float) Math.max(0.0, Math.min(1.0, progress));
            Vector3f pt = sampleQuadratic(p0, p1, p2, t);
            PartSpec blipSpec = part(Material.GOLD_BLOCK, pt.x, pt.y, pt.z, 0.17f, 0.17f, 0.17f, t * 360f, 45f, 0f, 0, true);
            liveBlip.setInterpolationDelay(0);
            liveBlip.setInterpolationDuration(2);
            liveBlip.setTransformation(computePartTransformation(blipSpec, IDENTITY, 1.0f));
        }

        public boolean isAlive() {
            return liveBlip != null && liveBlip.isValid();
        }

        public void collectEntityUuids(Set<UUID> out) {
            for (BlockDisplay d : arcDots) {
                addUuidIfPresent(out, d);
            }
            addUuidIfPresent(out, liveBlip);
            addUuidIfPresent(out, targetMarker);
        }

        public void remove() {
            ACTIVE_RADAR_ARCS.remove(this);
            for (BlockDisplay d : arcDots) {
                safeRemoveEntity(d);
            }
            arcDots.clear();
            safeRemoveEntity(liveBlip);
            safeRemoveEntity(targetMarker);
        }

        private static Vector3f sampleQuadratic(Vector3f a, Vector3f b, Vector3f c, float t) {
            float u = 1.0f - t;
            return new Vector3f(
                    u * u * a.x + 2.0f * u * t * b.x + t * t * c.x,
                    u * u * a.y + 2.0f * u * t * b.y + t * t * c.y,
                    u * u * a.z + 2.0f * u * t * b.z + t * t * c.z
            );
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 5. ParachuteVisual — 3D parachute canopy + 4 cords + optional drop pod
    // ─────────────────────────────────────────────────────────────────────

    private static List<PartSpec> buildCanopySpecs(float canopyBaseY, float harnessY) {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.GOLD_BLOCK, 0.0f, canopyBaseY + 0.88f, 0.0f, 1.10f, 0.22f, 1.10f, 0, false));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90.0f;
            float rad = (float) Math.toRadians(angle);
            float px = (float) Math.sin(rad) * 1.02f;
            float pz = (float) Math.cos(rad) * 1.02f;
            Material m = (i % 2 == 0) ? Material.ORANGE_WOOL : Material.WHITE_WOOL;
            list.add(part(m, px, canopyBaseY + 0.64f, pz, 1.18f, 0.18f, 1.08f, 24f, angle, 0f, 0, false));
        }
        for (int i = 0; i < 8; i++) {
            float angle = i * 45.0f;
            float rad = (float) Math.toRadians(angle);
            float px = (float) Math.sin(rad) * 1.92f;
            float pz = (float) Math.cos(rad) * 1.92f;
            Material m = switch (i % 4) {
                case 0 -> Material.ORANGE_WOOL;
                case 1 -> Material.WHITE_WOOL;
                case 2 -> Material.YELLOW_WOOL;
                default -> Material.WHITE_WOOL;
            };
            list.add(part(m, px, canopyBaseY + 0.05f, pz, 1.02f, 0.18f, 0.96f, 52f, angle, 0f, 0, false));
        }
        float midY = (canopyBaseY + harnessY) * 0.5f;
        float cordLen = (float) Math.hypot(1.55, canopyBaseY - harnessY);
        float cordTilt = (float) Math.toDegrees(Math.atan2(1.55, canopyBaseY - harnessY));
        for (int i = 0; i < 4; i++) {
            float angle = 45.0f + i * 90.0f;
            float rad = (float) Math.toRadians(angle);
            float sx = (float) Math.sin(rad) * 0.82f;
            float sz = (float) Math.cos(rad) * 0.82f;
            list.add(part(Material.POLISHED_DEEPSLATE, sx, midY, sz, 0.07f, cordLen, 0.07f, cordTilt, angle, 0f, 0, false));
        }
        return list;
    }

    public static final class ParachuteVisual implements DualVisual {
        private final Plugin plugin;
        private final List<PartSpec> canopySpecs;
        private final List<BlockDisplay> fallbackCanopyDisplays = new ArrayList<>();
        private final List<PartSpec> podSpecs = new ArrayList<>();
        private final List<BlockDisplay> fallbackPodDisplays = new ArrayList<>();
        private final boolean hasDropPod;
        private ItemDisplay rpCanopy;
        private ItemDisplay rpPod;
        private boolean canopyDeployed;
        private Location currentOrigin;
        private Quaternionf lastCanopyRot = new Quaternionf();
        private Quaternionf lastPodRot = new Quaternionf();
        private boolean removed = false;

        private ParachuteVisual(Plugin plugin, Location origin, boolean isDropPod, boolean canopyInitiallyDeployed) {
            this.plugin = resolvePlugin(plugin);
            this.currentOrigin = cleanAnchor(origin);
            this.hasDropPod = isDropPod;
            this.canopyDeployed = canopyInitiallyDeployed;
            World world = this.currentOrigin.getWorld();

            float canopyBaseY = isDropPod ? 4.45f : 3.75f;
            float harnessY = isDropPod ? 1.85f : 1.05f;
            this.canopySpecs = buildCanopySpecs(canopyBaseY, harnessY);

            if (isDropPod) {
                podSpecs.add(part(Material.MAGMA_BLOCK, 0.0f, 0.14f, 0.0f, 1.56f, 0.24f, 1.56f, 0, true));
                podSpecs.add(part(Material.OCHRE_FROGLIGHT, 0.0f, 0.08f, 0.0f, 1.15f, 0.14f, 1.15f, 0f, 45f, 0f, 0, true));
                podSpecs.add(part(Material.POLISHED_DEEPSLATE, 0.0f, 0.52f, 0.0f, 1.48f, 0.54f, 1.48f, 0, false));
                podSpecs.add(part(Material.IRON_BLOCK, 0.0f, 1.08f, 0.0f, 1.24f, 0.68f, 1.24f, 0, false));
                podSpecs.add(part(Material.IRON_BLOCK, 0.0f, 1.08f, 0.0f, 1.14f, 0.66f, 1.14f, 0f, 45f, 0f, 0, false));
                podSpecs.add(part(Material.CYAN_STAINED_GLASS, 0.0f, 1.18f, 0.62f, 0.72f, 0.42f, 0.18f, 0, true));
                podSpecs.add(part(Material.GOLD_BLOCK, 0.0f, 1.54f, 0.0f, 1.02f, 0.22f, 1.02f, 0, false));
                podSpecs.add(part(Material.POLISHED_BLACKSTONE, 0.0f, 1.82f, 0.0f, 0.72f, 0.34f, 0.72f, 0, false));
            }

            // RP mode: 1 seamless canopy + optional 1 drop pod (1-2 entities instead of 22)
            this.rpCanopy = spawnFxItemDisplay(
                    world,
                    this.currentOrigin,
                    FX_PARACHUTE_CANOPY,
                    computeRpCanopyTransform(this.lastCanopyRot, this.canopyDeployed),
                    false,
                    4.5f,
                    2,
                    3
            );
            if (isDropPod) {
                this.rpPod = spawnFxItemDisplay(
                        world,
                        this.currentOrigin,
                        FX_DROP_POD,
                        computeRpPodTransform(this.lastPodRot),
                        false,
                        4.5f,
                        2,
                        2
                );
            }

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static ParachuteVisual spawn(Location origin, boolean isDropPod) {
            return new ParachuteVisual(null, origin, isDropPod, !isDropPod);
        }

        public static ParachuteVisual spawn(Location origin, boolean isDropPod, boolean canopyInitiallyDeployed) {
            return new ParachuteVisual(null, origin, isDropPod, canopyInitiallyDeployed);
        }

        public static ParachuteVisual spawn(Plugin plugin, Location origin, boolean isDropPod, boolean canopyInitiallyDeployed) {
            return new ParachuteVisual(plugin, origin, isDropPod, canopyInitiallyDeployed);
        }

        private Transformation computeRpCanopyTransform(Quaternionf rot, boolean deployed) {
            float targetScale = hasDropPod ? CANOPY_RP_SCALE_POD : CANOPY_RP_SCALE_PLAYER;
            float s = deployed ? targetScale : 0.001f;
            float offsetY = hasDropPod ? CANOPY_RP_OFFSET_Y_POD : CANOPY_RP_OFFSET_Y_PLAYER;
            Vector3f offset = deployed
                    ? new Vector3f(0.0f, offsetY, 0.0f).rotate(rot)
                    : new Vector3f(0.0f, hasDropPod ? 2.25f : 1.45f, 0.0f).rotate(rot);
            return new Transformation(offset, new Quaternionf(rot), new Vector3f(s, s, s), IDENTITY);
        }

        private Transformation computeRpPodTransform(Quaternionf rot) {
            Vector3f offset = new Vector3f(0.0f, DROP_POD_RP_OFFSET_Y, 0.0f).rotate(rot);
            return new Transformation(offset, new Quaternionf(rot), new Vector3f(DROP_POD_RP_SCALE, DROP_POD_RP_SCALE, DROP_POD_RP_SCALE), IDENTITY);
        }

        public void setCanopyDeployed(boolean deployed) {
            if (removed) return;
            this.canopyDeployed = deployed;
            if (rpCanopy != null && rpCanopy.isValid()) {
                Transformation canopyTf = computeRpCanopyTransform(lastCanopyRot, deployed);
                rpCanopy.setInterpolationDelay(0);
                rpCanopy.setInterpolationDuration(6);
                rpCanopy.setTransformation(canopyTf);
                updateCullBoundsIfChanged(rpCanopy, canopyTf);
            }
            if (!fallbackCanopyDisplays.isEmpty()) {
                float scale = deployed ? 1.0f : 0.01f;
                for (int i = 0; i < fallbackCanopyDisplays.size(); i++) {
                    BlockDisplay d = fallbackCanopyDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(6);
                    Transformation fbTf = computePartTransformation(canopySpecs.get(i), lastCanopyRot, scale);
                    d.setTransformation(fbTf);
                    updateCullBoundsIfChanged(d, fbTf);
                }
            }
        }

        public void updatePosition(Location origin, float swayXRad, float swayZRad, float yawRad) {
            if (removed || origin == null || origin.getWorld() == null) return;
            Location next = cleanAnchor(origin);
            boolean worldChanged = !next.getWorld().equals(this.currentOrigin.getWorld());
            boolean moved = worldChanged || next.distanceSquared(this.currentOrigin) > 1.0e-5;
            this.currentOrigin = next;
            this.lastCanopyRot = new Quaternionf().rotateY(yawRad).rotateX(swayXRad).rotateZ(swayZRad);
            this.lastPodRot = new Quaternionf().rotateY(yawRad).rotateX(swayXRad * 0.45f).rotateZ(swayZRad * 0.45f);

            if (rpCanopy != null && rpCanopy.isValid()) {
                if (moved) rpCanopy.teleport(this.currentOrigin);
                rpCanopy.setInterpolationDelay(0);
                rpCanopy.setInterpolationDuration(2);
                rpCanopy.setTransformation(computeRpCanopyTransform(this.lastCanopyRot, this.canopyDeployed));
            }
            if (hasDropPod && rpPod != null && rpPod.isValid()) {
                if (moved) rpPod.teleport(this.currentOrigin);
                rpPod.setInterpolationDelay(0);
                rpPod.setInterpolationDuration(2);
                rpPod.setTransformation(computeRpPodTransform(this.lastPodRot));
            }
            if (!fallbackCanopyDisplays.isEmpty()) {
                float scale = canopyDeployed ? 1.0f : 0.01f;
                for (int i = 0; i < fallbackCanopyDisplays.size(); i++) {
                    BlockDisplay d = fallbackCanopyDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    if (moved) d.teleport(this.currentOrigin);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(computePartTransformation(canopySpecs.get(i), this.lastCanopyRot, scale));
                }
            }
            if (hasDropPod && !fallbackPodDisplays.isEmpty()) {
                for (int i = 0; i < fallbackPodDisplays.size(); i++) {
                    BlockDisplay d = fallbackPodDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    if (moved) d.teleport(this.currentOrigin);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(computePartTransformation(podSpecs.get(i), this.lastPodRot, 1.0f));
                }
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackCanopyDisplays.isEmpty()) return;
            World world = getWorld();
            if (world == null) return;
            float scale = canopyDeployed ? 1.0f : 0.01f;
            for (PartSpec s : canopySpecs) {
                fallbackCanopyDisplays.add(spawnPartDisplay(
                        world, this.currentOrigin, s,
                        computePartTransformation(s, lastCanopyRot, scale),
                        3.5f, 2, 3, false
                ));
            }
            if (hasDropPod) {
                for (PartSpec s : podSpecs) {
                    fallbackPodDisplays.add(spawnPartDisplay(
                            world, this.currentOrigin, s,
                            computePartTransformation(s, lastPodRot, 1.0f),
                            3.5f, 2, 2, false
                    ));
                }
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackCanopyDisplays) showSafe(plugin, p, d);
                    for (BlockDisplay d : fallbackPodDisplays) showSafe(plugin, p, d);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackCanopyDisplays) {
                safeRemoveEntity(d);
            }
            for (BlockDisplay d : fallbackPodDisplays) {
                safeRemoveEntity(d);
            }
            fallbackCanopyDisplays.clear();
            fallbackPodDisplays.clear();
        }

        @Override
        public World getWorld() {
            return currentOrigin != null ? currentOrigin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpCanopy);
                showSafe(plugin, viewer, rpPod);
                for (BlockDisplay d : fallbackCanopyDisplays) hideSafe(plugin, viewer, d);
                for (BlockDisplay d : fallbackPodDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpCanopy);
                hideSafe(plugin, viewer, rpPod);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackCanopyDisplays) showSafe(plugin, viewer, d);
                for (BlockDisplay d : fallbackPodDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpCanopy);
                    showSafe(plugin, p, rpPod);
                    for (BlockDisplay d : fallbackCanopyDisplays) hideSafe(plugin, p, d);
                    for (BlockDisplay d : fallbackPodDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpCanopy);
                    hideSafe(plugin, p, rpPod);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackCanopyDisplays) showSafe(plugin, p, d);
                        for (BlockDisplay d : fallbackPodDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if ((!fallbackCanopyDisplays.isEmpty() || !fallbackPodDisplays.isEmpty())
                    && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public boolean isCanopyDeployed() {
            return canopyDeployed;
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpCanopy);
            addUuidIfPresent(out, rpPod);
            for (BlockDisplay d : fallbackCanopyDisplays) {
                addUuidIfPresent(out, d);
            }
            for (BlockDisplay d : fallbackPodDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && ((rpCanopy != null && !rpCanopy.isDead() && rpCanopy.isValid())
                    || (rpPod != null && !rpPod.isDead() && rpPod.isValid()));
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpCanopy);
            safeRemoveEntity(rpPod);
            rpCanopy = null;
            rpPod = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 6. CargoPodVisual — armored orbital supply drop pod (RP: 1-2 entities)
    // ─────────────────────────────────────────────────────────────────────

    public static final class CargoPodVisual implements DualVisual {
        private final Plugin plugin;
        private final List<PartSpec> bodySpecs;
        private final List<BlockDisplay> fallbackBodyDisplays = new ArrayList<>();
        private final List<PartSpec> canopySpecs;
        private final List<BlockDisplay> fallbackCanopyDisplays = new ArrayList<>();
        private ItemDisplay rpBody;
        private ItemDisplay rpCanopy;
        private final TextDisplay label;
        private final Interaction interaction;
        private boolean hasCanopy;
        private boolean canopyDeployed;
        private Location currentOrigin;
        private Quaternionf lastBodyRot = new Quaternionf();
        private Quaternionf lastCanopyRot = new Quaternionf();
        private boolean removed = false;

        private CargoPodVisual(Plugin plugin, Location origin, boolean withParachute, boolean canopyInitiallyDeployed, Component labelText) {
            this.plugin = resolvePlugin(plugin);
            this.currentOrigin = cleanAnchor(origin);
            this.hasCanopy = withParachute;
            this.canopyDeployed = withParachute && canopyInitiallyDeployed;
            World world = this.currentOrigin.getWorld();

            this.bodySpecs = List.of(
                    part(Material.COPPER_BLOCK, 0.0f, 0.14f, 0.0f, 1.48f, 0.24f, 1.48f, 0, false),
                    part(Material.POLISHED_DEEPSLATE, 0.0f, 0.68f, 0.0f, 1.36f, 0.88f, 1.36f, 0, false),
                    part(Material.POLISHED_DEEPSLATE, 0.0f, 0.68f, 0.0f, 1.28f, 0.86f, 1.28f, 0f, 45f, 0f, 0, false),
                    part(Material.GOLD_BLOCK, 0.0f, 0.68f, 0.0f, 1.42f, 0.18f, 0.42f, 0, false),
                    part(Material.GOLD_BLOCK, 0.0f, 0.68f, 0.0f, 0.42f, 0.18f, 1.42f, 0, false),
                    part(Material.IRON_BLOCK, 0.0f, 1.26f, 0.0f, 1.06f, 0.32f, 1.06f, 0, false),
                    part(Material.SEA_LANTERN, 0.0f, 1.54f, 0.0f, 0.46f, 0.26f, 0.46f, 0f, 45f, 0f, 0, true)
            );
            this.canopySpecs = withParachute ? buildCanopySpecs(4.15f, 1.58f) : List.of();

            Location spawnAnchor = liftedDisplayAnchor(this.currentOrigin);
            this.rpBody = spawnFxItemDisplay(
                    world,
                    spawnAnchor,
                    FX_CARGO_POD,
                    computeRpBodyTransform(this.lastBodyRot),
                    false,
                    4.5f,
                    2,
                    2
            );
            if (withParachute) {
                this.rpCanopy = spawnFxItemDisplay(
                        world,
                        spawnAnchor,
                        FX_PARACHUTE_CANOPY,
                        computeRpCanopyTransform(this.lastCanopyRot, this.canopyDeployed),
                        false,
                        4.5f,
                        2,
                        3
                );
            }

            this.label = world.spawn(this.currentOrigin.clone().add(0.0, 2.25, 0.0), TextDisplay.class, td -> {
                td.setPersistent(false);
                td.addScoreboardTag(FX_TAG);
                td.setBillboard(Display.Billboard.CENTER);
                td.setBackgroundColor(BOARD_BG_DARK);
                td.setShadowed(true);
                td.setLineWidth(230);
                td.setViewRange(2.0f);
                td.setTeleportDuration(2);
                td.setShadowRadius(0.0f);
                td.setShadowStrength(0.0f);
                td.setBrightness(FULL_BRIGHT);
                td.setDisplayWidth(MIN_CULL_BOX);
                td.setDisplayHeight(MIN_CULL_BOX);
                PackVisuals.ensureShaderSafeDisplay(td);
                td.text(labelText != null ? labelText : Component.text("Orbital Supply Pod", ChatUi.GOLD));
            });

            this.interaction = world.spawn(this.currentOrigin.clone().add(0.0, 0.10, 0.0), Interaction.class, inter -> {
                inter.setPersistent(false);
                inter.addScoreboardTag(FX_TAG);
                inter.setInteractionWidth(1.85f);
                inter.setInteractionHeight(1.95f);
                inter.setResponsive(true);
            });

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static CargoPodVisual spawn(Location origin, boolean withParachute, boolean canopyDeployed, Component labelText) {
            return new CargoPodVisual(null, origin, withParachute, canopyDeployed, labelText);
        }

        public static CargoPodVisual spawn(Location origin, boolean withParachute, Component labelText) {
            return new CargoPodVisual(null, origin, withParachute, false, labelText);
        }

        private static Transformation computeRpBodyTransform(Quaternionf rot) {
            Vector3f offset = new Vector3f(0.0f, CARGO_POD_RP_OFFSET_Y, 0.0f).rotate(rot);
            offset.y -= GROUND_ANCHOR_LIFT_Y;
            return new Transformation(offset, new Quaternionf(rot), new Vector3f(CARGO_POD_RP_SCALE, CARGO_POD_RP_SCALE, CARGO_POD_RP_SCALE), IDENTITY);
        }

        private static Transformation computeRpCanopyTransform(Quaternionf rot, boolean deployed) {
            float s = deployed ? CARGO_CANOPY_RP_SCALE : 0.001f;
            Vector3f offset = new Vector3f(0.0f, deployed ? CARGO_CANOPY_RP_OFFSET_Y : 1.95f, 0.0f).rotate(rot);
            offset.y -= GROUND_ANCHOR_LIFT_Y;
            return new Transformation(offset, new Quaternionf(rot), new Vector3f(s, s, s), IDENTITY);
        }

        public void setCanopyDeployed(boolean deployed) {
            if (removed || !hasCanopy) return;
            this.canopyDeployed = deployed;
            if (rpCanopy != null && rpCanopy.isValid()) {
                Transformation canopyTf = computeRpCanopyTransform(this.lastCanopyRot, deployed);
                rpCanopy.setInterpolationDelay(0);
                rpCanopy.setInterpolationDuration(6);
                rpCanopy.setTransformation(canopyTf);
                updateCullBoundsIfChanged(rpCanopy, canopyTf);
            }
            if (!fallbackCanopyDisplays.isEmpty()) {
                float scale = deployed ? 1.0f : 0.01f;
                for (int i = 0; i < fallbackCanopyDisplays.size(); i++) {
                    BlockDisplay d = fallbackCanopyDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    Transformation fbTf = shiftTransformY(computePartTransformation(canopySpecs.get(i), this.lastCanopyRot, scale), -GROUND_ANCHOR_LIFT_Y);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(6);
                    d.setTransformation(fbTf);
                    updateCullBoundsIfChanged(d, fbTf);
                }
            }
        }

        public void foldAndRemoveCanopy() {
            this.hasCanopy = false;
            this.canopyDeployed = false;
            safeRemoveEntity(rpCanopy);
            rpCanopy = null;
            for (BlockDisplay d : fallbackCanopyDisplays) {
                safeRemoveEntity(d);
            }
            fallbackCanopyDisplays.clear();
        }

        public void setLabelText(Component text) {
            if (label != null && label.isValid() && text != null) {
                label.text(text);
            }
        }

        public void updatePosition(Location origin, float swayXRad, float swayZRad, float yawRad) {
            if (removed || origin == null || origin.getWorld() == null) return;
            Location next = cleanAnchor(origin);
            boolean worldChanged = !next.getWorld().equals(this.currentOrigin.getWorld());
            boolean moved = worldChanged || next.distanceSquared(this.currentOrigin) > 1.0e-5;
            this.currentOrigin = next;
            this.lastBodyRot = new Quaternionf().rotateY(yawRad).rotateX(swayXRad * 0.45f).rotateZ(swayZRad * 0.45f);
            this.lastCanopyRot = new Quaternionf().rotateY(yawRad).rotateX(swayXRad).rotateZ(swayZRad);
            Location liftedAnchor = moved ? liftedDisplayAnchor(this.currentOrigin) : null;

            if (rpBody != null && rpBody.isValid()) {
                if (moved) rpBody.teleport(liftedAnchor);
                rpBody.setInterpolationDelay(0);
                rpBody.setInterpolationDuration(2);
                rpBody.setTransformation(computeRpBodyTransform(this.lastBodyRot));
            }
            if (hasCanopy && rpCanopy != null && rpCanopy.isValid()) {
                if (moved) rpCanopy.teleport(liftedAnchor);
                Transformation canopyTf = computeRpCanopyTransform(this.lastCanopyRot, this.canopyDeployed);
                rpCanopy.setInterpolationDelay(0);
                rpCanopy.setInterpolationDuration(2);
                rpCanopy.setTransformation(canopyTf);
                updateCullBoundsIfChanged(rpCanopy, canopyTf);
            }
            if (!fallbackBodyDisplays.isEmpty()) {
                for (int i = 0; i < fallbackBodyDisplays.size(); i++) {
                    BlockDisplay d = fallbackBodyDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    if (moved) d.teleport(liftedAnchor);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(shiftTransformY(computePartTransformation(bodySpecs.get(i), this.lastBodyRot, 1.0f), -GROUND_ANCHOR_LIFT_Y));
                }
            }
            if (hasCanopy && !fallbackCanopyDisplays.isEmpty()) {
                float scale = canopyDeployed ? 1.0f : 0.01f;
                for (int i = 0; i < fallbackCanopyDisplays.size(); i++) {
                    BlockDisplay d = fallbackCanopyDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    if (moved) d.teleport(liftedAnchor);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(shiftTransformY(computePartTransformation(canopySpecs.get(i), this.lastCanopyRot, scale), -GROUND_ANCHOR_LIFT_Y));
                }
            }
            if (label != null && label.isValid()) {
                label.teleport(this.currentOrigin.clone().add(0.0, 2.25, 0.0));
            }
            if (interaction != null && interaction.isValid()) {
                interaction.teleport(this.currentOrigin.clone().add(0.0, 0.10, 0.0));
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackBodyDisplays.isEmpty()) return;
            World world = getWorld();
            if (world == null) return;
            Location liftedAnchor = liftedDisplayAnchor(this.currentOrigin);
            for (PartSpec s : bodySpecs) {
                fallbackBodyDisplays.add(spawnPartDisplay(
                        world, liftedAnchor, s,
                        shiftTransformY(computePartTransformation(s, this.lastBodyRot, 1.0f), -GROUND_ANCHOR_LIFT_Y),
                        3.5f, 2, 2, false
                ));
            }
            if (hasCanopy) {
                float scale = canopyDeployed ? 1.0f : 0.01f;
                for (PartSpec s : canopySpecs) {
                    fallbackCanopyDisplays.add(spawnPartDisplay(
                            world, liftedAnchor, s,
                            shiftTransformY(computePartTransformation(s, this.lastCanopyRot, scale), -GROUND_ANCHOR_LIFT_Y),
                            3.5f, 2, 3, false
                    ));
                }
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackBodyDisplays) showSafe(plugin, p, d);
                    for (BlockDisplay d : fallbackCanopyDisplays) showSafe(plugin, p, d);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackBodyDisplays) {
                safeRemoveEntity(d);
            }
            for (BlockDisplay d : fallbackCanopyDisplays) {
                safeRemoveEntity(d);
            }
            fallbackBodyDisplays.clear();
            fallbackCanopyDisplays.clear();
        }

        @Override
        public World getWorld() {
            return currentOrigin != null ? currentOrigin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpBody);
                showSafe(plugin, viewer, rpCanopy);
                for (BlockDisplay d : fallbackBodyDisplays) hideSafe(plugin, viewer, d);
                for (BlockDisplay d : fallbackCanopyDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpBody);
                hideSafe(plugin, viewer, rpCanopy);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackBodyDisplays) showSafe(plugin, viewer, d);
                for (BlockDisplay d : fallbackCanopyDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpBody);
                    showSafe(plugin, p, rpCanopy);
                    for (BlockDisplay d : fallbackBodyDisplays) hideSafe(plugin, p, d);
                    for (BlockDisplay d : fallbackCanopyDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpBody);
                    hideSafe(plugin, p, rpCanopy);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackBodyDisplays) showSafe(plugin, p, d);
                        for (BlockDisplay d : fallbackCanopyDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if ((!fallbackBodyDisplays.isEmpty() || !fallbackCanopyDisplays.isEmpty())
                    && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public UUID getInteractionUuid() {
            return interaction != null ? interaction.getUniqueId() : null;
        }

        public Location getOrigin() {
            return currentOrigin.clone();
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpBody);
            addUuidIfPresent(out, rpCanopy);
            for (BlockDisplay d : fallbackBodyDisplays) {
                addUuidIfPresent(out, d);
            }
            for (BlockDisplay d : fallbackCanopyDisplays) {
                addUuidIfPresent(out, d);
            }
            addUuidIfPresent(out, label);
            addUuidIfPresent(out, interaction);
        }

        @Override
        public boolean isAlive() {
            return !removed && interaction != null && !interaction.isDead() && interaction.isValid()
                    && rpBody != null && !rpBody.isDead() && rpBody.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpBody);
            safeRemoveEntity(rpCanopy);
            rpBody = null;
            rpCanopy = null;
            despawnFallback();
            safeRemoveEntity(label);
            safeRemoveEntity(interaction);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 7. DropPodStationVisual — docked orbital drop pod on station (RP: 1 entity)
    // ─────────────────────────────────────────────────────────────────────

    public static final class DropPodStationVisual implements DualVisual {
        private final Plugin plugin;
        private final Location origin;
        private final Location displayAnchor;
        private final Quaternionf yawRot;
        private final int podNumber;
        private final List<PartSpec> fallbackSpecs;
        private final List<BlockDisplay> fallbackParts = new ArrayList<>();
        private ItemDisplay rpPod;
        private final TextDisplay label;
        private final Interaction interaction;
        private boolean removed = false;

        private DropPodStationVisual(Plugin plugin, Location origin, float yawDeg, int podNumber, Component labelText) {
            this.plugin = resolvePlugin(plugin);
            this.origin = cleanAnchor(origin);
            this.displayAnchor = liftedDisplayAnchor(this.origin);
            this.podNumber = podNumber;
            this.yawRot = new Quaternionf().rotateY((float) Math.toRadians(-yawDeg));
            World world = this.origin.getWorld();

            this.fallbackSpecs = List.of(
                    part(Material.POLISHED_BLACKSTONE, 0.0f, 0.16f, 0.0f, 2.05f, 0.30f, 2.05f, 0, false),
                    part(Material.COPPER_BLOCK, 0.0f, 0.38f, 0.0f, 1.82f, 0.20f, 1.82f, 0, false),
                    part(Material.POLISHED_DEEPSLATE, 0.0f, 0.84f, 0.0f, 1.62f, 0.72f, 1.62f, 0, false),
                    part(Material.IRON_BLOCK, 0.0f, 1.48f, 0.0f, 1.42f, 0.86f, 1.42f, 0, false),
                    part(Material.IRON_BLOCK, 0.0f, 1.48f, 0.0f, 1.32f, 0.84f, 1.32f, 0f, 45f, 0f, 0, false),
                    part(Material.CYAN_STAINED_GLASS, 0.0f, 1.56f, 0.72f, 0.84f, 0.56f, 0.16f, 0, true),
                    part(Material.SEA_LANTERN, 0.0f, 1.50f, 0.32f, 0.42f, 0.36f, 0.36f, 0, true),
                    part(Material.GOLD_BLOCK, 0.0f, 2.04f, 0.0f, 1.18f, 0.24f, 1.18f, 0, false),
                    part(Material.POLISHED_DEEPSLATE, 0.0f, 2.38f, 0.0f, 0.84f, 0.46f, 0.84f, 0, false),
                    part(Material.OCHRE_FROGLIGHT, 0.0f, 2.68f, 0.0f, 0.32f, 0.18f, 0.32f, 0, true)
            );

            Transformation rpTf = new Transformation(
                    new Vector3f(0.0f, STATION_DROP_POD_RP_OFFSET_Y - GROUND_ANCHOR_LIFT_Y, 0.0f),
                    new Quaternionf(this.yawRot),
                    new Vector3f(STATION_DROP_POD_RP_SCALE, STATION_DROP_POD_RP_SCALE, STATION_DROP_POD_RP_SCALE),
                    IDENTITY
            );
            this.rpPod = spawnFxItemDisplay(world, this.displayAnchor, FX_DROP_POD, rpTf, false, 3.5f, 1, 2);

            this.label = world.spawn(this.origin.clone().add(0.0, 3.25, 0.0), TextDisplay.class, td -> {
                td.setPersistent(false);
                td.addScoreboardTag(FX_TAG);
                td.setBillboard(Display.Billboard.CENTER);
                td.setBackgroundColor(BOARD_BG_DARK);
                td.setShadowed(true);
                td.setLineWidth(230);
                td.setViewRange(1.8f);
                td.setShadowRadius(0.0f);
                td.setShadowStrength(0.0f);
                td.setBrightness(FULL_BRIGHT);
                td.setDisplayWidth(MIN_CULL_BOX);
                td.setDisplayHeight(MIN_CULL_BOX);
                PackVisuals.ensureShaderSafeDisplay(td);
                if (labelText != null) {
                    td.text(labelText);
                } else {
                    td.text(Component.text("Drop Pod #" + podNumber, ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text("▶ Right-Click · Drop to Surface", ChatUi.CYAN)));
                }
            });

            this.interaction = world.spawn(this.origin.clone().add(0.0, 0.15, 0.0), Interaction.class, inter -> {
                inter.setPersistent(false);
                inter.addScoreboardTag(FX_TAG);
                inter.setInteractionWidth(2.3f);
                inter.setInteractionHeight(2.9f);
                inter.setResponsive(true);
            });

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static DropPodStationVisual spawn(Location origin, float yawDeg, int podNumber) {
            return new DropPodStationVisual(null, origin, yawDeg, podNumber, null);
        }

        public static DropPodStationVisual spawn(Location origin, float yawDeg, int podNumber, Component labelText) {
            return new DropPodStationVisual(null, origin, yawDeg, podNumber, labelText);
        }

        public void setLabelText(Component text) {
            if (!removed && label != null && label.isValid() && text != null) {
                label.text(text);
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackParts.isEmpty()) return;
            World world = getWorld();
            if (world == null) return;
            for (PartSpec s : fallbackSpecs) {
                fallbackParts.add(spawnPartDisplay(
                        world, this.displayAnchor, s,
                        shiftTransformY(computePartTransformation(s, this.yawRot, 1.0f), -GROUND_ANCHOR_LIFT_Y),
                        2.5f, 1, 2, false
                ));
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackParts) showSafe(plugin, p, d);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackParts) {
                safeRemoveEntity(d);
            }
            fallbackParts.clear();
        }

        @Override
        public World getWorld() {
            return origin != null ? origin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpPod);
                for (BlockDisplay d : fallbackParts) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpPod);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackParts) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpPod);
                    for (BlockDisplay d : fallbackParts) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpPod);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackParts) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (!fallbackParts.isEmpty() && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public UUID getInteractionUuid() {
            return interaction != null ? interaction.getUniqueId() : null;
        }

        public Location getOrigin() {
            return origin.clone();
        }

        public int getPodNumber() {
            return podNumber;
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpPod);
            for (BlockDisplay d : fallbackParts) {
                addUuidIfPresent(out, d);
            }
            addUuidIfPresent(out, label);
            addUuidIfPresent(out, interaction);
        }

        @Override
        public boolean isAlive() {
            return !removed && interaction != null && !interaction.isDead() && interaction.isValid()
                    && rpPod != null && !rpPod.isDead() && rpPod.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpPod);
            rpPod = null;
            despawnFallback();
            safeRemoveEntity(label);
            safeRemoveEntity(interaction);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 8. ReactorCoreVisual — fusion reactor core (RP: 1 core + 2 gimbal rings)
    // ─────────────────────────────────────────────────────────────────────

    public static final class ReactorCoreVisual implements DualVisual {
        private final Plugin plugin;
        private final Location center;
        private ItemDisplay rpCore;
        private ItemDisplay rpOuterRing;
        private ItemDisplay rpInnerRing;

        private final PartSpec coreOuterSpec;
        private final PartSpec coreInnerSpec;
        private BlockDisplay fallbackCoreOuter;
        private BlockDisplay fallbackCoreInner;
        private final List<PartSpec> outerRingSpecs = new ArrayList<>();
        private final List<BlockDisplay> fallbackOuterRing = new ArrayList<>();
        private final List<PartSpec> midRingSpecs = new ArrayList<>();
        private final List<BlockDisplay> fallbackMidRing = new ArrayList<>();
        private final List<PartSpec> innerRingSpecs = new ArrayList<>();
        private final List<BlockDisplay> fallbackInnerRing = new ArrayList<>();

        private float lastAngleRad = 0.0f;
        private boolean removed = false;

        private ReactorCoreVisual(Plugin plugin, Location center) {
            this.plugin = resolvePlugin(plugin);
            this.center = cleanAnchor(center);
            World world = this.center.getWorld();

            this.coreOuterSpec = part(Material.SEA_LANTERN, 0.0f, 0.0f, 0.0f, 0.92f, 0.92f, 0.92f, 45f, 45f, 0f, 0, true);
            this.coreInnerSpec = part(Material.SHROOMLIGHT, 0.0f, 0.0f, 0.0f, 0.68f, 0.68f, 0.68f, 0, true);
            buildOctagonalRing(outerRingSpecs, Material.WAXED_COPPER_BLOCK, 2.05f, 0.20f, false);
            buildOctagonalRing(midRingSpecs, Material.GOLD_BLOCK, 1.62f, 0.16f, true);
            buildOctagonalRing(innerRingSpecs, Material.LIGHT_BLUE_STAINED_GLASS, 1.24f, 0.14f, true);

            // RP mode: 1 pulsating fusion core + 2 counter-rotating magnetic gimbal rings
            this.rpCore = spawnFxItemDisplay(
                    world, this.center, FX_REACTOR_CORE,
                    new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(REACTOR_CORE_RP_SCALE), IDENTITY),
                    true, 3.2f, 1, 4
            );
            this.rpOuterRing = spawnFxItemDisplay(
                    world, this.center, FX_REACTOR_RING,
                    new Transformation(new Vector3f(), new Quaternionf().rotateX(0.45f), new Vector3f(REACTOR_OUTER_RING_RP_SCALE), IDENTITY),
                    true, 3.2f, 1, 4
            );
            this.rpInnerRing = spawnFxItemDisplay(
                    world, this.center, FX_REACTOR_RING,
                    new Transformation(new Vector3f(), new Quaternionf().rotateZ(-0.65f), new Vector3f(REACTOR_INNER_RING_RP_SCALE), IDENTITY),
                    true, 3.2f, 1, 4
            );

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        private static void buildOctagonalRing(List<PartSpec> out, Material mat, float radius, float thickness, boolean emissive) {
            float segLen = radius * 0.84f;
            for (int i = 0; i < 8; i++) {
                float angle = i * 45.0f;
                float rad = (float) Math.toRadians(angle);
                float rx = (float) Math.sin(rad) * radius;
                float rz = (float) Math.cos(rad) * radius;
                out.add(part(mat, rx, 0.0f, rz, segLen, thickness, thickness, 0f, angle, 0f, 0, emissive));
            }
        }

        public static ReactorCoreVisual spawn(Location center) {
            if (center == null || center.getWorld() == null) return null;
            return new ReactorCoreVisual(null, center);
        }

        public void animate(float angleRadians) {
            tickAnimation(angleRadians);
        }

        public void updateAnimation(float angleRadians) {
            tickAnimation(angleRadians);
        }

        public void tickAnimation(float angleRadians) {
            if (removed) return;
            this.lastAngleRad = angleRadians;
            float pulse = 1.0f + 0.09f * (float) Math.sin(angleRadians * 2.4f);
            Quaternionf coreRot = new Quaternionf().rotateY(angleRadians * 1.35f).rotateX(angleRadians * 0.85f);
            Quaternionf qOuter = new Quaternionf().rotateX(0.48f).rotateY(angleRadians * 0.70f).rotateZ(0.22f * (float) Math.sin(angleRadians * 0.45f));
            Quaternionf qMid = new Quaternionf().rotateZ(-0.68f).rotateY(-angleRadians * 1.15f).rotateX(angleRadians * 0.52f);
            Quaternionf qInner = new Quaternionf().rotateX(angleRadians * 1.55f).rotateZ(0.52f);

            if (rpCore != null && rpCore.isValid()) {
                float coreS = REACTOR_CORE_RP_SCALE * pulse;
                rpCore.setInterpolationDelay(0);
                rpCore.setInterpolationDuration(4);
                rpCore.setTransformation(new Transformation(new Vector3f(), new Quaternionf(coreRot), new Vector3f(coreS, coreS, coreS), IDENTITY));
            }
            if (rpOuterRing != null && rpOuterRing.isValid()) {
                rpOuterRing.setInterpolationDelay(0);
                rpOuterRing.setInterpolationDuration(4);
                rpOuterRing.setTransformation(new Transformation(new Vector3f(), new Quaternionf(qOuter), new Vector3f(REACTOR_OUTER_RING_RP_SCALE), IDENTITY));
            }
            if (rpInnerRing != null && rpInnerRing.isValid()) {
                rpInnerRing.setInterpolationDelay(0);
                rpInnerRing.setInterpolationDuration(4);
                rpInnerRing.setTransformation(new Transformation(new Vector3f(), new Quaternionf(qMid), new Vector3f(REACTOR_INNER_RING_RP_SCALE), IDENTITY));
            }

            if (fallbackCoreOuter != null && fallbackCoreOuter.isValid()) {
                fallbackCoreOuter.setInterpolationDelay(0);
                fallbackCoreOuter.setInterpolationDuration(4);
                fallbackCoreOuter.setTransformation(computePartTransformation(coreOuterSpec, coreRot, pulse));
            }
            if (fallbackCoreInner != null && fallbackCoreInner.isValid()) {
                Quaternionf innerCoreRot = new Quaternionf().rotateY(-angleRadians * 1.8f);
                fallbackCoreInner.setInterpolationDelay(0);
                fallbackCoreInner.setInterpolationDuration(4);
                fallbackCoreInner.setTransformation(computePartTransformation(coreInnerSpec, innerCoreRot, 2.0f - pulse));
            }
            if (!fallbackOuterRing.isEmpty()) {
                applyRingRot(fallbackOuterRing, outerRingSpecs, qOuter);
                applyRingRot(fallbackMidRing, midRingSpecs, qMid);
                applyRingRot(fallbackInnerRing, innerRingSpecs, qInner);
            }
        }

        private static void applyRingRot(List<BlockDisplay> displays, List<PartSpec> specs, Quaternionf q) {
            for (int i = 0; i < displays.size(); i++) {
                BlockDisplay d = displays.get(i);
                if (d == null || !d.isValid()) continue;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(4);
                d.setTransformation(computePartTransformation(specs.get(i), q, 1.0f));
            }
        }

        private void ensureFallbackSpawned() {
            if (removed || fallbackCoreOuter != null) return;
            World world = getWorld();
            if (world == null) return;
            this.fallbackCoreOuter = spawnPartDisplay(world, this.center, coreOuterSpec,
                    computePartTransformation(coreOuterSpec, IDENTITY, 1.0f), 2.2f, 1, 4, false);
            this.fallbackCoreInner = spawnPartDisplay(world, this.center, coreInnerSpec,
                    computePartTransformation(coreInnerSpec, IDENTITY, 1.0f), 2.2f, 1, 4, false);
            for (PartSpec s : outerRingSpecs) {
                fallbackOuterRing.add(spawnPartDisplay(world, this.center, s, computePartTransformation(s, IDENTITY, 1.0f), 2.2f, 1, 4, false));
            }
            for (PartSpec s : midRingSpecs) {
                fallbackMidRing.add(spawnPartDisplay(world, this.center, s, computePartTransformation(s, IDENTITY, 1.0f), 2.2f, 1, 4, false));
            }
            for (PartSpec s : innerRingSpecs) {
                fallbackInnerRing.add(spawnPartDisplay(world, this.center, s, computePartTransformation(s, IDENTITY, 1.0f), 2.2f, 1, 4, false));
            }
            tickAnimation(lastAngleRad);
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    showFallbackFor(p);
                }
            }
        }

        private void showFallbackFor(Player viewer) {
            showSafe(plugin, viewer, fallbackCoreOuter);
            showSafe(plugin, viewer, fallbackCoreInner);
            for (BlockDisplay d : fallbackOuterRing) showSafe(plugin, viewer, d);
            for (BlockDisplay d : fallbackMidRing) showSafe(plugin, viewer, d);
            for (BlockDisplay d : fallbackInnerRing) showSafe(plugin, viewer, d);
        }

        private void hideFallbackFor(Player viewer) {
            hideSafe(plugin, viewer, fallbackCoreOuter);
            hideSafe(plugin, viewer, fallbackCoreInner);
            for (BlockDisplay d : fallbackOuterRing) hideSafe(plugin, viewer, d);
            for (BlockDisplay d : fallbackMidRing) hideSafe(plugin, viewer, d);
            for (BlockDisplay d : fallbackInnerRing) hideSafe(plugin, viewer, d);
        }

        private void despawnFallback() {
            safeRemoveEntity(fallbackCoreOuter);
            safeRemoveEntity(fallbackCoreInner);
            fallbackCoreOuter = null;
            fallbackCoreInner = null;
            for (BlockDisplay d : fallbackOuterRing) safeRemoveEntity(d);
            for (BlockDisplay d : fallbackMidRing) safeRemoveEntity(d);
            for (BlockDisplay d : fallbackInnerRing) safeRemoveEntity(d);
            fallbackOuterRing.clear();
            fallbackMidRing.clear();
            fallbackInnerRing.clear();
        }

        @Override
        public World getWorld() {
            return center != null ? center.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpCore);
                showSafe(plugin, viewer, rpOuterRing);
                showSafe(plugin, viewer, rpInnerRing);
                hideFallbackFor(viewer);
            } else {
                hideSafe(plugin, viewer, rpCore);
                hideSafe(plugin, viewer, rpOuterRing);
                hideSafe(plugin, viewer, rpInnerRing);
                ensureFallbackSpawned();
                showFallbackFor(viewer);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpCore);
                    showSafe(plugin, p, rpOuterRing);
                    showSafe(plugin, p, rpInnerRing);
                    hideFallbackFor(p);
                } else {
                    hideSafe(plugin, p, rpCore);
                    hideSafe(plugin, p, rpOuterRing);
                    hideSafe(plugin, p, rpInnerRing);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) showFallbackFor(p);
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (fallbackCoreOuter != null && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public Location getOrigin() {
            return center.clone();
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpCore);
            addUuidIfPresent(out, rpOuterRing);
            addUuidIfPresent(out, rpInnerRing);
            addUuidIfPresent(out, fallbackCoreOuter);
            addUuidIfPresent(out, fallbackCoreInner);
            for (BlockDisplay d : fallbackOuterRing) addUuidIfPresent(out, d);
            for (BlockDisplay d : fallbackMidRing) addUuidIfPresent(out, d);
            for (BlockDisplay d : fallbackInnerRing) addUuidIfPresent(out, d);
        }

        @Override
        public boolean isAlive() {
            return !removed && rpCore != null && !rpCore.isDead() && rpCore.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpCore);
            safeRemoveEntity(rpOuterRing);
            safeRemoveEntity(rpInnerRing);
            rpCore = null;
            rpOuterRing = null;
            rpInnerRing = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 9. HologlobeVisual — Mission Control 3D ringed globe + orbiting moon
    // ─────────────────────────────────────────────────────────────────────

    public static final class HologlobeVisual implements DualVisual {
        private final Plugin plugin;
        private final Location center;
        private ItemDisplay rpGlobe;
        private final List<PartSpec> fallbackPlanetSpecs;
        private final List<BlockDisplay> fallbackPlanetDisplays = new ArrayList<>();
        private final BlockDisplay moonDisplay;
        private float lastAngleRad = 0.0f;
        private boolean removed = false;

        private HologlobeVisual(Plugin plugin, Location center) {
            this.plugin = resolvePlugin(plugin);
            this.center = cleanAnchor(center);
            World world = this.center.getWorld();

            this.fallbackPlanetSpecs = List.of(
                    part(Material.SEA_LANTERN, 0.0f, 0.0f, 0.0f, 0.62f, 0.62f, 0.62f, 0, true),
                    part(Material.LIGHT_BLUE_STAINED_GLASS, 0.0f, 0.0f, 0.0f, 0.78f, 0.78f, 0.78f, 35f, 45f, 0f, 0, true),
                    part(Material.GOLD_BLOCK, 0.0f, 0.0f, 0.0f, 1.56f, 0.06f, 1.56f, 22f, 0f, 12f, 0, true),
                    part(Material.YELLOW_STAINED_GLASS, 0.0f, 0.0f, 0.0f, 1.48f, 0.07f, 1.48f, 22f, 45f, 12f, 0, true)
            );

            this.rpGlobe = spawnFxItemDisplay(
                    world,
                    this.center,
                    FX_HOLOGLOBE,
                    new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(HOLOGLOBE_RP_SCALE), IDENTITY),
                    true,
                    2.8f,
                    1,
                    4
            );

            PartSpec moonSpec = part(Material.DIAMOND_BLOCK, 1.48f, 0.18f, 0.0f, 0.16f, 0.16f, 0.16f, 45f, 45f, 0f, 0, true);
            this.moonDisplay = spawnPartDisplay(world, this.center, moonSpec,
                    computePartTransformation(moonSpec, IDENTITY, 1.0f), 2.4f, 1, 4);

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static HologlobeVisual spawn(Location center) {
            if (center == null || center.getWorld() == null) return null;
            return new HologlobeVisual(null, center);
        }

        public void tickAnimation(float angleRadians) {
            if (removed) return;
            this.lastAngleRad = angleRadians;
            Quaternionf planetRot = new Quaternionf().rotateY(angleRadians * 0.75f);
            if (rpGlobe != null && rpGlobe.isValid()) {
                rpGlobe.setInterpolationDelay(0);
                rpGlobe.setInterpolationDuration(4);
                rpGlobe.setTransformation(new Transformation(new Vector3f(), new Quaternionf(planetRot), new Vector3f(HOLOGLOBE_RP_SCALE), IDENTITY));
            }
            if (!fallbackPlanetDisplays.isEmpty()) {
                for (int i = 0; i < fallbackPlanetDisplays.size(); i++) {
                    BlockDisplay d = fallbackPlanetDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(4);
                    d.setTransformation(computePartTransformation(fallbackPlanetSpecs.get(i), planetRot, 1.0f));
                }
            }
            if (moonDisplay != null && moonDisplay.isValid()) {
                float mx = (float) Math.cos(angleRadians * 1.35f) * 1.48f;
                float my = (float) Math.sin(angleRadians * 1.35f) * 0.26f;
                float mz = (float) Math.sin(angleRadians * 1.35f) * 1.48f;
                PartSpec moonSpec = part(Material.DIAMOND_BLOCK, mx, my, mz, 0.16f, 0.16f, 0.16f, 45f, angleRadians * 60f, 0f, 0, true);
                moonDisplay.setInterpolationDelay(0);
                moonDisplay.setInterpolationDuration(4);
                moonDisplay.setTransformation(computePartTransformation(moonSpec, IDENTITY, 1.0f));
            }
        }

        public void updateAnimation(float angleRadians) {
            tickAnimation(angleRadians);
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackPlanetDisplays.isEmpty()) return;
            World world = getWorld();
            if (world == null) return;
            Quaternionf planetRot = new Quaternionf().rotateY(lastAngleRad * 0.75f);
            for (PartSpec s : fallbackPlanetSpecs) {
                fallbackPlanetDisplays.add(spawnPartDisplay(
                        world, this.center, s, computePartTransformation(s, planetRot, 1.0f), 1.8f, 1, 4, false
                ));
            }
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackPlanetDisplays) showSafe(plugin, p, d);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackPlanetDisplays) {
                safeRemoveEntity(d);
            }
            fallbackPlanetDisplays.clear();
        }

        @Override
        public World getWorld() {
            return center != null ? center.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpGlobe);
                for (BlockDisplay d : fallbackPlanetDisplays) hideSafe(plugin, viewer, d);
            } else {
                hideSafe(plugin, viewer, rpGlobe);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackPlanetDisplays) showSafe(plugin, viewer, d);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpGlobe);
                    for (BlockDisplay d : fallbackPlanetDisplays) hideSafe(plugin, p, d);
                } else {
                    hideSafe(plugin, p, rpGlobe);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackPlanetDisplays) showSafe(plugin, p, d);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if (!fallbackPlanetDisplays.isEmpty() && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public Location getOrigin() {
            return center.clone();
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpGlobe);
            addUuidIfPresent(out, moonDisplay);
            for (BlockDisplay d : fallbackPlanetDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && rpGlobe != null && !rpGlobe.isDead() && rpGlobe.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpGlobe);
            rpGlobe = null;
            despawnFallback();
            safeRemoveEntity(moonDisplay);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 10. OrbitalSatelliteVisual — orbital relay satellite (RP: 1 entity + ORBIT_SAT_TAG)
    // ─────────────────────────────────────────────────────────────────────

    public static final class OrbitalSatelliteVisual implements DualVisual {
        private final Plugin plugin;
        private final List<PartSpec> fallbackSpecs;
        private final List<BlockDisplay> fallbackDisplays = new ArrayList<>();
        private BlockDisplay fallbackStrobe;
        private ItemDisplay rpSatellite;
        private Location currentOrigin;
        private Quaternionf lastRot = new Quaternionf();
        private boolean strobeLit = false;
        private boolean removed = false;

        private OrbitalSatelliteVisual(Plugin plugin, Location origin) {
            this.plugin = resolvePlugin(plugin);
            this.currentOrigin = cleanAnchor(origin);
            World world = this.currentOrigin.getWorld();

            this.fallbackSpecs = List.of(
                    part(Material.GOLD_BLOCK, 0.0f, 0.0f, 0.0f, 0.86f, 0.86f, 1.15f, 0, false),
                    part(Material.IRON_BLOCK, 0.0f, 0.0f, 0.0f, 0.78f, 0.78f, 1.22f, 0f, 0f, 45f, 0, false),
                    part(Material.QUARTZ_BLOCK, 0.0f, 0.0f, 0.78f, 0.94f, 0.94f, 0.16f, 0, false),
                    part(Material.SEA_LANTERN, 0.0f, 0.0f, 1.06f, 0.18f, 0.18f, 0.48f, 0, true),
                    part(Material.COPPER_BLOCK, 0.0f, 0.0f, 0.0f, 4.40f, 0.10f, 0.10f, 0, false),
                    part(Material.LAPIS_BLOCK, -1.65f, 0.0f, 0.0f, 1.95f, 0.08f, 0.92f, 18f, 0f, 0f, 0, false),
                    part(Material.BLUE_STAINED_GLASS, -1.65f, 0.04f, 0.0f, 1.88f, 0.06f, 0.86f, 18f, 0f, 0f, 0, true),
                    part(Material.LAPIS_BLOCK, 1.65f, 0.0f, 0.0f, 1.95f, 0.08f, 0.92f, 18f, 0f, 0f, 0, false),
                    part(Material.BLUE_STAINED_GLASS, 1.65f, 0.04f, 0.0f, 1.88f, 0.06f, 0.86f, 18f, 0f, 0f, 0, true),
                    part(Material.SEA_LANTERN, 0.0f, 0.0f, -0.68f, 0.34f, 0.34f, 0.22f, 0, true)
            );

            this.rpSatellite = spawnFxItemDisplay(
                    world,
                    this.currentOrigin,
                    FX_SATELLITE,
                    computeRpTransform(this.lastRot),
                    true,
                    4.2f,
                    3,
                    4
            );
            this.rpSatellite.addScoreboardTag(ORBIT_SAT_TAG);

            ACTIVE_DUAL_VISUALS.add(this);
            syncAllViewers();
        }

        public static OrbitalSatelliteVisual spawn(Location origin) {
            if (origin == null || origin.getWorld() == null) return null;
            return new OrbitalSatelliteVisual(null, origin);
        }

        private static Transformation computeRpTransform(Quaternionf q) {
            // ItemDisplayTransform.FIXED rotates the model 180 deg around Y; compensate so the dish (+Z) faces forward along orbit
            return new Transformation(new Vector3f(), new Quaternionf(q).rotateY((float) Math.PI), new Vector3f(SATELLITE_RP_SCALE), IDENTITY);
        }

        public void updateOrbitPose(Location newPos, float yawRad, float bankRad, boolean strobeOn) {
            if (removed || newPos == null || newPos.getWorld() == null) return;
            // NEVER teleport a satellite into an unloaded chunk (prevents sync chunk loads and entity cloning)
            if (!newPos.getWorld().isChunkLoaded(newPos.getBlockX() >> 4, newPos.getBlockZ() >> 4)) return;

            Location next = cleanAnchor(newPos);
            boolean worldChanged = !next.getWorld().equals(this.currentOrigin.getWorld());
            this.currentOrigin = next;
            this.lastRot = new Quaternionf().rotateY(yawRad).rotateZ(bankRad);

            if (rpSatellite != null && rpSatellite.isValid()) {
                rpSatellite.teleport(this.currentOrigin);
                rpSatellite.setInterpolationDelay(0);
                rpSatellite.setInterpolationDuration(4);
                rpSatellite.setTransformation(computeRpTransform(this.lastRot));
            }
            if (!fallbackDisplays.isEmpty()) {
                for (int i = 0; i < fallbackDisplays.size(); i++) {
                    BlockDisplay d = fallbackDisplays.get(i);
                    if (d == null || !d.isValid()) continue;
                    d.teleport(this.currentOrigin);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(4);
                    d.setTransformation(computePartTransformation(fallbackSpecs.get(i), this.lastRot, 1.0f));
                }
            }
            if (fallbackStrobe != null && fallbackStrobe.isValid()) {
                fallbackStrobe.teleport(this.currentOrigin);
                PartSpec strobeSpec = part(strobeOn ? Material.SEA_LANTERN : Material.REDSTONE_BLOCK,
                        0.0f, 0.56f, 0.0f, 0.22f, 0.22f, 0.22f, 0, true);
                if (this.strobeLit != strobeOn) {
                    this.strobeLit = strobeOn;
                    fallbackStrobe.setBlock(strobeSpec.material.createBlockData());
                }
                fallbackStrobe.setInterpolationDelay(0);
                fallbackStrobe.setInterpolationDuration(4);
                fallbackStrobe.setTransformation(computePartTransformation(strobeSpec, this.lastRot, 1.0f));
            } else {
                this.strobeLit = strobeOn;
            }
            if (worldChanged) {
                syncAllViewers();
            }
        }

        public void updateOrbitPose(Location newPos, Vector tangentDir, float bankRad, boolean strobeOn) {
            float yawRad = 0.0f;
            if (tangentDir != null && (Math.abs(tangentDir.getX()) > 1e-4 || Math.abs(tangentDir.getZ()) > 1e-4)) {
                yawRad = (float) Math.atan2(tangentDir.getX(), tangentDir.getZ());
            }
            updateOrbitPose(newPos, yawRad, bankRad, strobeOn);
        }

        private void ensureFallbackSpawned() {
            if (removed || !fallbackDisplays.isEmpty()) return;
            World world = getWorld();
            if (world == null || !world.isChunkLoaded(currentOrigin.getBlockX() >> 4, currentOrigin.getBlockZ() >> 4)) {
                return;
            }
            for (PartSpec s : fallbackSpecs) {
                BlockDisplay d = spawnPartDisplay(
                        world, this.currentOrigin, s, computePartTransformation(s, this.lastRot, 1.0f), 3.2f, 3, 4, false
                );
                d.addScoreboardTag(ORBIT_SAT_TAG);
                fallbackDisplays.add(d);
            }
            PartSpec strobeSpec = part(strobeLit ? Material.SEA_LANTERN : Material.REDSTONE_BLOCK,
                    0.0f, 0.56f, 0.0f, 0.22f, 0.22f, 0.22f, 0, true);
            this.fallbackStrobe = spawnPartDisplay(
                    world, this.currentOrigin, strobeSpec, computePartTransformation(strobeSpec, this.lastRot, 1.0f), 3.2f, 3, 4, false
            );
            this.fallbackStrobe.addScoreboardTag(ORBIT_SAT_TAG);
            for (Player p : world.getPlayers()) {
                if (!safePackEnabled(p)) {
                    for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                    showSafe(plugin, p, fallbackStrobe);
                }
            }
        }

        private void despawnFallback() {
            for (BlockDisplay d : fallbackDisplays) {
                safeRemoveEntity(d);
            }
            fallbackDisplays.clear();
            safeRemoveEntity(fallbackStrobe);
            fallbackStrobe = null;
        }

        @Override
        public World getWorld() {
            return currentOrigin != null ? currentOrigin.getWorld() : null;
        }

        @Override
        public void syncViewer(Player viewer) {
            if (removed || viewer == null || !viewer.isOnline()) return;
            if (safePackEnabled(viewer)) {
                showSafe(plugin, viewer, rpSatellite);
                for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, viewer, d);
                hideSafe(plugin, viewer, fallbackStrobe);
            } else {
                hideSafe(plugin, viewer, rpSatellite);
                ensureFallbackSpawned();
                for (BlockDisplay d : fallbackDisplays) showSafe(plugin, viewer, d);
                showSafe(plugin, viewer, fallbackStrobe);
            }
        }

        @Override
        public void syncAllViewers() {
            if (removed) return;
            World world = getWorld();
            if (world == null) return;
            boolean anyNonPack = false;
            for (Player p : world.getPlayers()) {
                if (safePackEnabled(p)) {
                    showSafe(plugin, p, rpSatellite);
                    for (BlockDisplay d : fallbackDisplays) hideSafe(plugin, p, d);
                    hideSafe(plugin, p, fallbackStrobe);
                } else {
                    hideSafe(plugin, p, rpSatellite);
                    anyNonPack = true;
                }
            }
            if (anyNonPack) {
                ensureFallbackSpawned();
                for (Player p : world.getPlayers()) {
                    if (!safePackEnabled(p)) {
                        for (BlockDisplay d : fallbackDisplays) showSafe(plugin, p, d);
                        showSafe(plugin, p, fallbackStrobe);
                    }
                }
            } else {
                despawnFallback();
            }
        }

        @Override
        public void pruneUnusedFallback(UUID excludedPlayerUuid) {
            if ((!fallbackDisplays.isEmpty() || fallbackStrobe != null)
                    && !hasNonPackViewer(getWorld(), excludedPlayerUuid)) {
                despawnFallback();
            }
        }

        public Location getOrigin() {
            return currentOrigin.clone();
        }

        @Override
        public void collectEntityUuids(Set<UUID> out) {
            addUuidIfPresent(out, rpSatellite);
            addUuidIfPresent(out, fallbackStrobe);
            for (BlockDisplay d : fallbackDisplays) {
                addUuidIfPresent(out, d);
            }
        }

        @Override
        public boolean isAlive() {
            return !removed && rpSatellite != null && !rpSatellite.isDead() && rpSatellite.isValid();
        }

        @Override
        public void remove() {
            removed = true;
            ACTIVE_DUAL_VISUALS.remove(this);
            safeRemoveEntity(rpSatellite);
            rpSatellite = null;
            despawnFallback();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Blueprints for all 15 unique multi-stage 3D rockets (lazy vanilla fallback)
    // ─────────────────────────────────────────────────────────────────────

    private static List<PartSpec> buildRocketBlueprint(WarheadClass type) {
        return switch (type) {
            case NUKE -> blueprintNuke();
            case MIRV -> blueprintMirv();
            case THERMOBARIC -> blueprintThermobaric();
            case KINETIC -> blueprintKinetic();
            case SINGULARITY -> blueprintSingularity();
            case EMP -> blueprintEmp();
            case CRYO -> blueprintCryo();
            case CRUISE -> blueprintCruise();
            case BUNKER_BUSTER -> blueprintBunkerBuster();
            case CLUSTER -> blueprintCluster();
            case INCENDIARY -> blueprintIncendiary();
            case TSAR -> blueprintTsar();
            case SUPERNOVA -> blueprintSupernova();
            case INTERCEPTOR -> blueprintInterceptor();
            case SPACECRAFT -> blueprintSpacecraft();
        };
    }

    /** Cruise missile (H = 4.4): streamlined low-altitude airframe with swept wings. */
    private static List<PartSpec> blueprintCruise() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.28f, 0f, 0.56f, 0.56f, 0.56f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.08f, 0f, 0.36f, 0.16f, 0.36f, 1, true));
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 1.95f, 0f, 0.62f, 2.85f, 0.62f, 2, false));
        list.add(part(Material.POLISHED_DEEPSLATE, 0f, 1.35f, 0.36f, 0.38f, 0.95f, 0.26f, 2, false));
        list.add(part(Material.IRON_BLOCK, 1.05f, 2.10f, 0f, 1.55f, 0.10f, 0.54f, 0f, 0f, -14f, 2, false));
        list.add(part(Material.IRON_BLOCK, -1.05f, 2.10f, 0f, 1.55f, 0.10f, 0.54f, 0f, 0f, 14f, 2, false));
        list.add(part(Material.POLISHED_BLACKSTONE, 0f, 0.72f, -0.45f, 0.10f, 0.72f, 0.42f, 2, false));
        list.add(part(Material.RED_CONCRETE, 0f, 3.62f, 0f, 0.54f, 0.62f, 0.54f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 4.12f, 0f, 0.32f, 0.44f, 0.32f, 0f, 45f, 0f, 2, true));
        return list;
    }

    /** Bunker Buster penetrator (H = 5.0): heavy tungsten earth-penetrator with armor-piercing tip. */
    private static List<PartSpec> blueprintBunkerBuster() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.34f, 0f, 0.82f, 0.68f, 0.82f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.10f, 0f, 0.54f, 0.20f, 0.54f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            list.add(part(Material.GOLD_BLOCK, (float) Math.sin(rad) * 0.68f, 0.92f, (float) Math.cos(rad) * 0.68f,
                    0.14f, 1.15f, 0.48f, -12f, angle, 0f, 1, false));
        }
        list.add(part(Material.OBSIDIAN, 0f, 2.25f, 0f, 0.92f, 3.10f, 0.92f, 2, false));
        list.add(part(Material.POLISHED_BLACKSTONE, 0f, 2.25f, 0f, 0.86f, 3.05f, 0.86f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 3.65f, 0f, 0.96f, 0.28f, 0.96f, 2, false));
        list.add(part(Material.NETHERITE_BLOCK, 0f, 4.22f, 0f, 0.62f, 0.82f, 0.62f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.OCHRE_FROGLIGHT, 0f, 4.78f, 0f, 0.28f, 0.42f, 0.28f, 2, true));
        return list;
    }

    /** Cluster MLRS rocket (H = 4.8): tactical submunition dispenser with lattice stabilizers. */
    private static List<PartSpec> blueprintCluster() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.POLISHED_BLACKSTONE, 0f, 0.30f, 0f, 0.74f, 0.60f, 0.74f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.10f, 0f, 0.48f, 0.18f, 0.48f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            list.add(part(Material.IRON_BLOCK, (float) Math.sin(rad) * 0.68f, 0.78f, (float) Math.cos(rad) * 0.68f,
                    0.12f, 0.92f, 0.48f, -14f, angle, 0f, 1, false));
        }
        list.add(part(Material.GREEN_TERRACOTTA, 0f, 2.15f, 0f, 0.88f, 3.05f, 0.88f, 2, false));
        list.add(part(Material.YELLOW_CONCRETE, 0f, 1.55f, 0f, 0.92f, 0.24f, 0.92f, 2, false));
        list.add(part(Material.YELLOW_CONCRETE, 0f, 3.15f, 0f, 0.92f, 0.24f, 0.92f, 2, false));
        list.add(part(Material.POLISHED_DEEPSLATE, 0f, 4.02f, 0f, 0.68f, 0.78f, 0.68f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.SHROOMLIGHT, 0f, 4.58f, 0f, 0.32f, 0.38f, 0.32f, 2, true));
        return list;
    }

    /** Incendiary rocket (H = 4.8): white-phosphorus airburst munition with thermal nose fairing. */
    private static List<PartSpec> blueprintIncendiary() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.POLISHED_BLACKSTONE, 0f, 0.30f, 0f, 0.76f, 0.60f, 0.76f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.10f, 0f, 0.50f, 0.18f, 0.50f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            list.add(part(Material.RED_NETHER_BRICKS, (float) Math.sin(rad) * 0.70f, 0.82f, (float) Math.cos(rad) * 0.70f,
                    0.14f, 0.96f, 0.48f, -14f, angle, 0f, 1, false));
        }
        list.add(part(Material.RED_CONCRETE, 0f, 2.20f, 0f, 0.90f, 2.95f, 0.90f, 2, false));
        list.add(part(Material.WHITE_CONCRETE, 0f, 2.70f, 0f, 0.94f, 0.32f, 0.94f, 2, false));
        list.add(part(Material.ORANGE_CONCRETE, 0f, 3.25f, 0f, 0.94f, 0.32f, 0.94f, 2, false));
        list.add(part(Material.SHROOMLIGHT, 0f, 4.02f, 0f, 0.66f, 0.72f, 0.66f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.SEA_LANTERN, 0f, 4.58f, 0f, 0.34f, 0.36f, 0.34f, 2, true));
        return list;
    }

    /** Tsar thermonuclear megaton carrier (H = 7.2): super-heavy multi-stage casing with tail stabilizer. */
    private static List<PartSpec> blueprintTsar() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.BLACK_CONCRETE, 0f, 0.58f, 0f, 1.56f, 1.15f, 1.56f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.16f, 0f, 0.88f, 0.30f, 0.88f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            list.add(part(Material.POLISHED_BLACKSTONE, (float) Math.sin(rad) * 1.15f, 1.18f, (float) Math.cos(rad) * 1.15f,
                    0.20f, 1.65f, 0.82f, -10f, angle, 0f, 1, false));
        }
        list.add(part(Material.GRAY_CONCRETE, 0f, 3.15f, 0f, 1.72f, 3.65f, 1.72f, 2, false));
        list.add(part(Material.GRAY_CONCRETE, 0f, 3.15f, 0f, 1.64f, 3.60f, 1.64f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.WHITE_CONCRETE, 0f, 2.30f, 0f, 1.78f, 0.38f, 1.78f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 3.70f, 0f, 1.78f, 0.36f, 1.78f, 2, true));
        list.add(part(Material.WHITE_CONCRETE, 0f, 4.65f, 0f, 1.70f, 0.38f, 1.70f, 2, false));
        list.add(part(Material.POLISHED_BLACKSTONE, 0f, 5.55f, 0f, 1.38f, 1.18f, 1.38f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 6.42f, 0f, 0.92f, 0.72f, 0.92f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.OCHRE_FROGLIGHT, 0f, 6.96f, 0f, 0.44f, 0.48f, 0.44f, 2, true));
        return list;
    }

    /** Nuclear ICBM (20 segments, H = 8.8): heavy two-stage strategic carrier. */
    private static List<PartSpec> blueprintNuke() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.42f, 0f, 0.96f, 0.84f, 0.96f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.14f, 0f, 0.64f, 0.28f, 0.64f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.92f;
            float fz = (float) Math.cos(rad) * 0.92f;
            list.add(part(Material.POLISHED_BLACKSTONE, fx, 1.35f, fz, 0.16f, 1.90f, 0.76f, -14f, angle, 0f, 1, false));
            list.add(part(Material.GOLD_BLOCK, fx * 1.18f, 0.92f, fz * 1.18f, 0.14f, 0.85f, 0.24f, -14f, angle, 0f, 1, false));
        }
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 2.55f, 0f, 1.24f, 3.40f, 1.24f, 1, false));
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 2.55f, 0f, 1.18f, 3.36f, 1.18f, 0f, 45f, 0f, 1, false));
        list.add(part(Material.GRAY_CONCRETE, 0f, 1.85f, 0f, 1.30f, 0.34f, 1.30f, 1, false));

        list.add(part(Material.GOLD_BLOCK, 0f, 4.42f, 0f, 1.28f, 0.36f, 1.28f, 2, false));
        list.add(part(Material.POLISHED_DEEPSLATE, 0f, 5.55f, 0f, 1.12f, 1.92f, 1.12f, 2, false));
        list.add(part(Material.POLISHED_DEEPSLATE, 0f, 5.55f, 0f, 1.06f, 1.88f, 1.06f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.YELLOW_CONCRETE, 0f, 6.72f, 0f, 1.16f, 0.42f, 1.16f, 2, false));
        list.add(part(Material.BLACK_CONCRETE, 0f, 6.72f, 0f, 1.10f, 0.44f, 1.10f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 7.36f, 0f, 0.92f, 0.88f, 0.92f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 8.02f, 0f, 0.62f, 0.62f, 0.62f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.OCHRE_FROGLIGHT, 0f, 8.54f, 0f, 0.32f, 0.52f, 0.32f, 2, true));
        return list;
    }

    /** MIRV carrier (21 segments, H = 8.2): multiple-warhead bus with 4 visible reentry pods. */
    private static List<PartSpec> blueprintMirv() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.38f, 0f, 0.88f, 0.76f, 0.88f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.12f, 0f, 0.56f, 0.24f, 0.56f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.84f;
            float fz = (float) Math.cos(rad) * 0.84f;
            list.add(part(Material.ORANGE_CONCRETE, fx, 1.25f, fz, 0.14f, 1.65f, 0.68f, -16f, angle, 0f, 1, false));
        }
        list.add(part(Material.POLISHED_BASALT, 0f, 2.38f, 0f, 1.08f, 3.25f, 1.08f, 1, false));
        list.add(part(Material.GRAY_CONCRETE, 0f, 2.38f, 0f, 1.02f, 3.20f, 1.02f, 0f, 45f, 0f, 1, false));
        list.add(part(Material.ORANGE_CONCRETE, 0f, 3.65f, 0f, 1.14f, 0.28f, 1.14f, 1, false));

        list.add(part(Material.CUT_COPPER, 0f, 4.18f, 0f, 1.14f, 0.42f, 1.14f, 2, false));
        list.add(part(Material.IRON_BLOCK, 0f, 5.38f, 0f, 1.20f, 2.00f, 1.20f, 2, false));
        for (int i = 0; i < 4; i++) {
            float angle = 45f + i * 90f;
            float rad = (float) Math.toRadians(angle);
            float px = (float) Math.sin(rad) * 0.66f;
            float pz = (float) Math.cos(rad) * 0.66f;
            list.add(part(Material.ORANGE_TERRACOTTA, px, 5.45f, pz, 0.34f, 1.35f, 0.34f, 0f, angle, 0f, 2, false));
            list.add(part(Material.SHROOMLIGHT, px, 6.26f, pz, 0.24f, 0.32f, 0.24f, 0f, angle, 0f, 2, true));
        }
        list.add(part(Material.SMOOTH_STONE, 0f, 6.86f, 0f, 0.94f, 0.98f, 0.94f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 7.66f, 0f, 0.56f, 0.68f, 0.56f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.SHROOMLIGHT, 0f, 8.08f, 0f, 0.26f, 0.30f, 0.26f, 2, true));
        return list;
    }

    /** Thermobaric fuel-air carrier (18 segments, H = 7.4): heavy wide-body aerosol warhead. */
    private static List<PartSpec> blueprintThermobaric() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.POLISHED_BLACKSTONE, 0f, 0.42f, 0f, 1.10f, 0.84f, 1.10f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.14f, 0f, 0.74f, 0.26f, 0.74f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.98f;
            float fz = (float) Math.cos(rad) * 0.98f;
            list.add(part(Material.RED_NETHER_BRICKS, fx, 1.15f, fz, 0.20f, 1.48f, 0.68f, -10f, angle, 0f, 1, false));
        }
        list.add(part(Material.BLACK_CONCRETE, 0f, 1.56f, 0f, 1.38f, 1.44f, 1.38f, 1, false));

        list.add(part(Material.COPPER_BLOCK, 0f, 2.48f, 0f, 1.46f, 0.36f, 1.46f, 2, false));
        list.add(part(Material.RED_CONCRETE, 0f, 3.92f, 0f, 1.42f, 2.55f, 1.42f, 2, false));
        list.add(part(Material.RED_CONCRETE, 0f, 3.92f, 0f, 1.34f, 2.50f, 1.34f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.BLACK_CONCRETE, 0f, 3.25f, 0f, 1.48f, 0.26f, 1.48f, 2, false));
        list.add(part(Material.BLACK_CONCRETE, 0f, 4.58f, 0f, 1.48f, 0.26f, 1.48f, 2, false));
        list.add(part(Material.SHROOMLIGHT, 0f, 3.92f, 0f, 1.50f, 0.56f, 0.44f, 2, true));
        list.add(part(Material.SHROOMLIGHT, 0f, 3.92f, 0f, 0.44f, 0.56f, 1.50f, 2, true));
        list.add(part(Material.COPPER_BLOCK, 0f, 5.40f, 0f, 1.38f, 0.36f, 1.38f, 2, false));
        list.add(part(Material.RED_TERRACOTTA, 0f, 6.18f, 0f, 1.16f, 1.20f, 1.16f, 2, false));
        list.add(part(Material.RED_TERRACOTTA, 0f, 6.84f, 0f, 0.84f, 0.54f, 0.84f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 7.22f, 0f, 0.48f, 0.36f, 0.48f, 2, true));
        return list;
    }

    /** Hypersonic kinetic rod (17 segments, H = 7.2): slim tungsten penetrator dart. */
    private static List<PartSpec> blueprintKinetic() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.34f, 0f, 0.62f, 0.68f, 0.62f, 1, false));
        list.add(part(Material.SEA_LANTERN, 0f, 0.12f, 0f, 0.44f, 0.24f, 0.44f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.64f;
            float fz = (float) Math.cos(rad) * 0.64f;
            list.add(part(Material.CYAN_TERRACOTTA, fx, 1.10f, fz, 0.10f, 1.75f, 0.58f, -18f, angle, 0f, 1, false));
        }
        list.add(part(Material.POLISHED_DEEPSLATE, 0f, 1.65f, 0f, 0.72f, 1.95f, 0.72f, 1, false));

        list.add(part(Material.LIGHT_BLUE_CONCRETE, 0f, 2.75f, 0f, 0.76f, 0.26f, 0.76f, 2, true));
        list.add(part(Material.NETHERITE_BLOCK, 0f, 4.15f, 0f, 0.64f, 2.55f, 0.64f, 2, false));
        list.add(part(Material.NETHERITE_BLOCK, 0f, 4.15f, 0f, 0.58f, 2.50f, 0.58f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.SEA_LANTERN, 0.34f, 4.15f, 0f, 0.08f, 2.35f, 0.14f, 2, true));
        list.add(part(Material.SEA_LANTERN, -0.34f, 4.15f, 0f, 0.08f, 2.35f, 0.14f, 2, true));
        list.add(part(Material.IRON_BLOCK, 0f, 5.75f, 0f, 0.52f, 0.85f, 0.52f, 2, false));
        list.add(part(Material.DIAMOND_BLOCK, 0f, 6.42f, 0f, 0.34f, 0.72f, 0.34f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.SEA_LANTERN, 0f, 6.96f, 0f, 0.18f, 0.52f, 0.18f, 2, true));
        list.add(part(Material.LIGHT_BLUE_CONCRETE, 0f, 5.45f, 0.30f, 0.12f, 0.60f, 0.08f, 2, true));
        list.add(part(Material.LIGHT_BLUE_CONCRETE, 0f, 5.45f, -0.30f, 0.12f, 0.60f, 0.08f, 2, true));
        return list;
    }

    /** Singularity gravitational torpedo (19 segments, H = 6.8): open-frame containment core. */
    private static List<PartSpec> blueprintSingularity() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.AMETHYST_BLOCK, 0f, 0.36f, 0f, 0.82f, 0.72f, 0.82f, 1, true));
        list.add(part(Material.CRYING_OBSIDIAN, 0f, 0.12f, 0f, 0.54f, 0.24f, 0.54f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.84f;
            float fz = (float) Math.cos(rad) * 0.84f;
            list.add(part(Material.PURPUR_BLOCK, fx, 1.22f, fz, 0.14f, 1.56f, 0.62f, -20f, angle, 0f, 1, false));
        }
        list.add(part(Material.OBSIDIAN, 0f, 1.72f, 0f, 1.04f, 2.00f, 1.04f, 1, false));

        list.add(part(Material.OBSIDIAN, 0.44f, 3.72f, 0.44f, 0.18f, 2.05f, 0.18f, 2, false));
        list.add(part(Material.OBSIDIAN, -0.44f, 3.72f, 0.44f, 0.18f, 2.05f, 0.18f, 2, false));
        list.add(part(Material.OBSIDIAN, 0.44f, 3.72f, -0.44f, 0.18f, 2.05f, 0.18f, 2, false));
        list.add(part(Material.OBSIDIAN, -0.44f, 3.72f, -0.44f, 0.18f, 2.05f, 0.18f, 2, false));
        list.add(part(Material.SEA_LANTERN, 0f, 3.72f, 0f, 0.58f, 0.58f, 0.58f, 45f, 45f, 0f, 2, true));
        list.add(part(Material.AMETHYST_BLOCK, 0f, 3.72f, 0f, 1.52f, 0.14f, 1.52f, 35f, 0f, 20f, 2, true));
        list.add(part(Material.PURPLE_STAINED_GLASS, 0f, 3.72f, 0f, 1.48f, 0.14f, 1.48f, -35f, 45f, -20f, 2, true));
        list.add(part(Material.OBSIDIAN, 0f, 5.05f, 0f, 1.06f, 0.62f, 1.06f, 2, false));
        list.add(part(Material.AMETHYST_BLOCK, 0f, 5.78f, 0f, 0.72f, 0.86f, 0.72f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.PEARLESCENT_FROGLIGHT, 0f, 6.46f, 0f, 0.38f, 0.66f, 0.38f, 2, true));
        list.add(part(Material.CRYING_OBSIDIAN, 0f, 2.74f, 0f, 1.12f, 0.24f, 1.12f, 2, false));
        list.add(part(Material.CRYING_OBSIDIAN, 0f, 4.70f, 0f, 1.12f, 0.24f, 1.12f, 2, false));
        return list;
    }

    /** EMP pulse carrier (20 segments, H = 7.5): copper Tesla coils and capacitor spire. */
    private static List<PartSpec> blueprintEmp() {
        List<PartSpec> list = new ArrayList<>();
        // Stage 1: copper ion nozzle + 4 trapezoidal stabilizers
        list.add(part(Material.WAXED_COPPER_BLOCK, 0f, 0.38f, 0f, 0.88f, 0.76f, 0.88f, 1, false));
        list.add(part(Material.SEA_LANTERN, 0f, 0.12f, 0f, 0.56f, 0.24f, 0.56f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.86f;
            float fz = (float) Math.cos(rad) * 0.86f;
            list.add(part(Material.OXIDIZED_COPPER, fx, 1.20f, fz, 0.14f, 1.62f, 0.64f, -15f, angle, 0f, 1, false));
        }
        list.add(part(Material.POLISHED_DEEPSLATE, 0f, 1.98f, 0f, 1.06f, 2.45f, 1.06f, 1, false));
        list.add(part(Material.BLACK_CONCRETE, 0f, 1.98f, 0f, 1.00f, 2.40f, 1.00f, 0f, 45f, 0f, 1, false));

        // Stage 2: 3 toroidal copper Tesla coils around a glowing cyan core
        list.add(part(Material.SEA_LANTERN, 0f, 4.65f, 0f, 0.76f, 2.65f, 0.76f, 2, true));
        list.add(part(Material.LIGHT_BLUE_STAINED_GLASS, 0f, 4.65f, 0f, 0.88f, 2.60f, 0.88f, 0f, 45f, 0f, 2, true));
        float[] coilHeights = {3.75f, 4.65f, 5.55f};
        for (float cy : coilHeights) {
            list.add(part(Material.WAXED_COPPER_BLOCK, 0f, cy, 0f, 1.46f, 0.24f, 1.46f, 2, false));
            list.add(part(Material.CUT_COPPER, 0f, cy, 0f, 1.40f, 0.22f, 1.40f, 0f, 45f, 0f, 2, false));
        }
        list.add(part(Material.IRON_BLOCK, 0f, 6.22f, 0f, 0.92f, 0.46f, 0.92f, 2, false));
        list.add(part(Material.DIAMOND_BLOCK, 0f, 6.68f, 0f, 0.56f, 0.48f, 0.56f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.WAXED_COPPER_BLOCK, 0f, 7.18f, 0f, 0.20f, 0.64f, 0.20f, 2, false));
        list.add(part(Material.SEA_LANTERN, 0f, 7.42f, 0f, 0.30f, 0.22f, 0.30f, 2, true));
        return list;
    }

    /** Cryogenic Dewar carrier (19 segments, H = 7.6): prismarine booster and blue-ice cryo tanks. */
    private static List<PartSpec> blueprintCryo() {
        List<PartSpec> list = new ArrayList<>();
        // Stage 1: prismarine booster + 4 ice fins
        list.add(part(Material.DARK_PRISMARINE, 0f, 0.38f, 0f, 0.90f, 0.76f, 0.90f, 1, false));
        list.add(part(Material.SEA_LANTERN, 0f, 0.12f, 0f, 0.58f, 0.24f, 0.58f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.88f;
            float fz = (float) Math.cos(rad) * 0.88f;
            list.add(part(Material.BLUE_ICE, fx, 1.24f, fz, 0.14f, 1.68f, 0.66f, -16f, angle, 0f, 1, true));
        }
        list.add(part(Material.PRISMARINE_BRICKS, 0f, 2.05f, 0f, 1.12f, 2.55f, 1.12f, 1, false));
        list.add(part(Material.QUARTZ_BLOCK, 0f, 3.25f, 0f, 1.20f, 0.26f, 1.20f, 1, false));

        // Stage 2: twin blue-ice cryogenic reservoirs + crystal ice spire
        list.add(part(Material.PACKED_ICE, 0f, 4.65f, 0f, 1.18f, 2.55f, 1.18f, 2, false));
        list.add(part(Material.BLUE_ICE, 0f, 4.65f, 0f, 1.12f, 2.50f, 1.12f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.SEA_LANTERN, 0f, 4.65f, 0f, 1.24f, 0.42f, 0.38f, 2, true));
        list.add(part(Material.SEA_LANTERN, 0f, 4.65f, 0f, 0.38f, 0.42f, 1.24f, 2, true));
        list.add(part(Material.QUARTZ_BLOCK, 0f, 3.95f, 0f, 1.24f, 0.22f, 1.24f, 2, false));
        list.add(part(Material.QUARTZ_BLOCK, 0f, 5.35f, 0f, 1.24f, 0.22f, 1.24f, 2, false));
        list.add(part(Material.BLUE_ICE, 0f, 6.26f, 0f, 0.88f, 0.72f, 0.88f, 2, true));
        list.add(part(Material.AMETHYST_BLOCK, 0f, 6.84f, 0f, 0.56f, 0.58f, 0.56f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.SEA_LANTERN, 0f, 7.36f, 0f, 0.26f, 0.50f, 0.26f, 2, true));
        list.add(part(Material.SNOW_BLOCK, 0f, 1.45f, 0f, 1.16f, 0.20f, 1.16f, 1, false));
        list.add(part(Material.SNOW_BLOCK, 0f, 5.88f, 0f, 1.06f, 0.18f, 1.06f, 2, false));
        return list;
    }

    /** Supernova ceremonial firework rocket (19 segments, H = 6.6): gold-trimmed hull with tilted planetary ring. */
    private static List<PartSpec> blueprintSupernova() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.GOLD_BLOCK, 0f, 0.36f, 0f, 0.86f, 0.72f, 0.86f, 1, false));
        list.add(part(Material.GLOWSTONE, 0f, 0.12f, 0f, 0.56f, 0.24f, 0.56f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.82f;
            float fz = (float) Math.cos(rad) * 0.82f;
            Material m = (i % 2 == 0) ? Material.GOLD_BLOCK : Material.LIME_CONCRETE;
            list.add(part(m, fx, 1.18f, fz, 0.14f, 1.48f, 0.62f, -15f, angle, 0f, 1, false));
        }
        list.add(part(Material.QUARTZ_BLOCK, 0f, 2.08f, 0f, 1.04f, 2.75f, 1.04f, 1, false));
        list.add(part(Material.QUARTZ_BLOCK, 0f, 2.08f, 0f, 0.98f, 2.70f, 0.98f, 0f, 45f, 0f, 1, false));

        list.add(part(Material.GOLD_BLOCK, 0f, 3.65f, 0f, 1.95f, 0.16f, 1.95f, 22f, 0f, 14f, 2, true));
        list.add(part(Material.YELLOW_STAINED_GLASS, 0f, 3.65f, 0f, 1.85f, 0.18f, 1.85f, 22f, 45f, 14f, 2, true));
        list.add(part(Material.QUARTZ_BLOCK, 0f, 4.45f, 0f, 0.98f, 1.65f, 0.98f, 2, false));
        list.add(part(Material.EMERALD_BLOCK, 0f, 4.18f, 0f, 1.04f, 0.26f, 1.04f, 2, true));
        list.add(part(Material.LIGHT_BLUE_CONCRETE, 0f, 4.78f, 0f, 1.04f, 0.26f, 1.04f, 2, true));
        list.add(part(Material.SHROOMLIGHT, 0f, 5.56f, 0f, 0.78f, 0.68f, 0.78f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.GOLD_BLOCK, 0f, 6.08f, 0f, 0.50f, 0.48f, 0.50f, 2, false));
        list.add(part(Material.DIAMOND_BLOCK, 0f, 6.46f, 0f, 0.28f, 0.36f, 0.28f, 0f, 45f, 0f, 2, true));
        list.add(part(Material.GOLD_BLOCK, 0f, 1.38f, 0f, 1.08f, 0.22f, 1.08f, 1, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 2.86f, 0f, 1.08f, 0.22f, 1.08f, 1, false));
        list.add(part(Material.SHROOMLIGHT, 0f, 5.20f, 0f, 0.86f, 0.18f, 0.86f, 2, true));
        return list;
    }

    /** ABM Dome interceptor (18 segments, H = 6.8): agile anti-ballistic missile with forward canards. */
    private static List<PartSpec> blueprintInterceptor() {
        List<PartSpec> list = new ArrayList<>();
        // Stage 1: high-acceleration solid booster + 4 delta fins
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.32f, 0f, 0.68f, 0.64f, 0.68f, 1, false));
        list.add(part(Material.SEA_LANTERN, 0f, 0.10f, 0f, 0.48f, 0.20f, 0.48f, 1, true));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float fx = (float) Math.sin(rad) * 0.72f;
            float fz = (float) Math.cos(rad) * 0.72f;
            list.add(part(Material.WHITE_CONCRETE, fx, 1.05f, fz, 0.10f, 1.55f, 0.64f, -22f, angle, 0f, 1, false));
        }
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 1.85f, 0f, 0.76f, 2.35f, 0.76f, 1, false));

        // Stage 2: kinetic kill vehicle with 4 gold forward canards and radar seeker dome
        list.add(part(Material.EMERALD_BLOCK, 0f, 3.16f, 0f, 0.82f, 0.32f, 0.82f, 2, true));
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 4.42f, 0f, 0.68f, 2.20f, 0.68f, 2, false));
        list.add(part(Material.SMOOTH_QUARTZ, 0f, 4.42f, 0f, 0.62f, 2.16f, 0.62f, 0f, 45f, 0f, 2, false));
        for (int i = 0; i < 4; i++) {
            float angle = 45f + i * 90f;
            float rad = (float) Math.toRadians(angle);
            float cx = (float) Math.sin(rad) * 0.48f;
            float cz = (float) Math.cos(rad) * 0.48f;
            list.add(part(Material.GOLD_BLOCK, cx, 4.95f, cz, 0.08f, 0.62f, 0.36f, -18f, angle, 0f, 2, false));
        }
        list.add(part(Material.GOLD_BLOCK, 0f, 5.72f, 0f, 0.50f, 0.48f, 0.50f, 2, false));
        list.add(part(Material.IRON_BLOCK, 0f, 6.22f, 0f, 0.32f, 0.56f, 0.32f, 0f, 45f, 0f, 2, false));
        list.add(part(Material.SEA_LANTERN, 0f, 6.64f, 0f, 0.18f, 0.34f, 0.18f, 2, true));
        return list;
    }

    /** Crewed Orbital Spacecraft (28 segments, H = 9.5): three-stage orbital launch vehicle. */
    private static List<PartSpec> blueprintSpacecraft() {
        List<PartSpec> list = new ArrayList<>();
        list.add(part(Material.NETHERITE_BLOCK, 0f, 0.44f, 0f, 0.98f, 0.88f, 0.98f, 1, false));
        list.add(part(Material.MAGMA_BLOCK, 0f, 0.14f, 0f, 0.66f, 0.28f, 0.66f, 1, true));
        list.add(part(Material.WHITE_CONCRETE, 0f, 2.48f, 0f, 1.18f, 3.25f, 1.18f, 1, false));
        list.add(part(Material.BLACK_CONCRETE, 0f, 1.65f, 0f, 1.22f, 0.42f, 1.22f, 1, false));
        for (int i = 0; i < 4; i++) {
            float angle = i * 90f;
            float rad = (float) Math.toRadians(angle);
            float bx = (float) Math.sin(rad) * 0.94f;
            float bz = (float) Math.cos(rad) * 0.94f;
            list.add(part(Material.SMOOTH_QUARTZ, bx, 1.88f, bz, 0.48f, 2.65f, 0.48f, 1, false));
            list.add(part(Material.IRON_BLOCK, bx, 3.42f, bz, 0.36f, 0.48f, 0.36f, 0f, 45f, 0f, 1, false));
            list.add(part(Material.MAGMA_BLOCK, bx, 0.42f, bz, 0.34f, 0.28f, 0.34f, 1, true));
        }

        list.add(part(Material.BLACK_CONCRETE, 0f, 4.35f, 0f, 1.18f, 0.52f, 1.18f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 4.72f, 0f, 1.20f, 0.22f, 1.20f, 2, false));
        list.add(part(Material.WHITE_CONCRETE, 0f, 5.72f, 0f, 1.06f, 1.82f, 1.06f, 2, false));
        list.add(part(Material.POLISHED_DIORITE, 0f, 6.82f, 0f, 1.00f, 0.52f, 1.00f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 6.82f, 0f, 1.08f, 0.24f, 0.36f, 2, false));
        list.add(part(Material.GOLD_BLOCK, 0f, 6.82f, 0f, 0.36f, 0.24f, 1.08f, 2, false));

        list.add(part(Material.GOLD_BLOCK, 0f, 7.22f, 0f, 1.04f, 0.22f, 1.04f, 3, false));
        list.add(part(Material.WHITE_CONCRETE, 0f, 7.82f, 0f, 0.92f, 0.98f, 0.92f, 3, false));
        list.add(part(Material.CYAN_STAINED_GLASS, 0f, 7.90f, 0f, 0.98f, 0.40f, 0.52f, 3, true));
        list.add(part(Material.CYAN_STAINED_GLASS, 0f, 7.90f, 0f, 0.52f, 0.40f, 0.98f, 3, true));
        list.add(part(Material.IRON_BLOCK, 0f, 8.54f, 0f, 0.56f, 0.46f, 0.56f, 0f, 45f, 0f, 3, false));
        list.add(part(Material.IRON_BLOCK, 0f, 9.14f, 0f, 0.16f, 0.78f, 0.16f, 3, false));
        return list;
    }
}
