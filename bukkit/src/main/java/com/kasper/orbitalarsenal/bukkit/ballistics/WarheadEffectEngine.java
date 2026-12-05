package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.api.CraterRollbackEvent;
import com.kasper.orbitalarsenal.api.WarheadDetonateEvent;
import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.compat.RegionProtectionAdapter;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.Vec3;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.model.WarheadProfile;
import com.kasper.orbitalarsenal.common.physics.BlastCoverPhysics;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshot;
import com.kasper.orbitalarsenal.common.rollback.OverlappingRollbackOwnership;
import com.kasper.orbitalarsenal.common.rollback.SavedBlockState;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Campfire;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Full choreography engine for all 15 OrbitalArsenal warhead, tactical, and show systems:
 * <ul>
 *   <li>4-zone inverse-square blast physics with bunker/cover ray-marching delegated to {@link BlastCoverPhysics}.</li>
 *   <li>Zero-farm crater replacement guard preventing valuable ore/resource block generation.</li>
 *   <li>Canonical True-Original Block Ownership ledger for overlapping salvos delegated to
 *       {@link OverlappingRollbackOwnership} with radial {@code <= 3,000} blocks/tick restoration.</li>
 *   <li>Zero hard dependencies (optional region protection via {@link RegionProtectionAdapter}) and full
 *       Paper 1.21.4–26.3 compatibility (including {@link RocketModelRig#spawnFlash}).</li>
 * </ul>
 */
public final class WarheadEffectEngine implements Listener {

    private static final Display.Brightness FULL_BRIGHT = new Display.Brightness(15, 15);
    private static final Display.Brightness SOLID_SHADER_BRIGHT = new Display.Brightness(13, 14);
    private static final Quaternionf IDENTITY = new Quaternionf();
    private static final float MIN_CULL_BOX = 4.5f;
    private static final float MAX_CULL_BOX = 64.0f;

    private static final Color FLASH_NUKE = Color.fromRGB(255, 245, 200);
    private static final Color FLASH_AMBER = Color.fromRGB(255, 165, 60);
    private static final Color FLASH_CYAN = Color.fromRGB(169, 223, 255);
    private static final Color FLASH_VIOLET = Color.fromRGB(216, 180, 248);

    private static final Color COLOR_GOLD = Color.fromRGB(0xFF, 0xE0, 0x82);
    private static final Color COLOR_AMBER = Color.fromRGB(0xE0, 0x8A, 0x1E);
    private static final Color COLOR_CYAN = Color.fromRGB(0xA9, 0xDF, 0xFF);
    private static final Color COLOR_MINT = Color.fromRGB(0x6E, 0xE7, 0xB7);

    private static final Particle.DustOptions DUST_AMBER = new Particle.DustOptions(Color.fromRGB(224, 138, 30), 2.0f);
    private static final Particle.DustOptions DUST_SMOKE = new Particle.DustOptions(Color.fromRGB(158, 149, 137), 2.2f);
    private static final Particle.DustOptions DUST_CYAN = new Particle.DustOptions(Color.fromRGB(169, 223, 255), 1.6f);
    private static final Particle.DustOptions DUST_VIOLET = new Particle.DustOptions(Color.fromRGB(190, 120, 245), 1.8f);

    private static final int ROLLBACK_BLOCKS_PER_TICK = 450;
    private static final int EXCAVATION_BLOCKS_PER_TICK = 4_250;

    private static final Set<Material> PROTECTED_MATERIALS = EnumSet.of(
            Material.AIR, Material.CAVE_AIR, Material.VOID_AIR,
            Material.BEDROCK, Material.BARRIER, Material.LIGHT,
            Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK, Material.REPEATING_COMMAND_BLOCK,
            Material.STRUCTURE_BLOCK, Material.STRUCTURE_VOID, Material.JIGSAW,
            Material.END_PORTAL, Material.END_PORTAL_FRAME, Material.END_GATEWAY, Material.NETHER_PORTAL,
            Material.SPAWNER, Material.TRIAL_SPAWNER, Material.VAULT,
            Material.BEACON, Material.ENDER_CHEST, Material.RESPAWN_ANCHOR,
            Material.REINFORCED_DEEPSLATE, Material.LODESTONE, Material.DRAGON_EGG
    );

    private final OrbitalArsenalPlugin plugin;
    private final NamespacedKey singularityGravityKey;
    private final NamespacedKey singularitySafeFallKey;
    private final OverlappingRollbackOwnership ownership = new OverlappingRollbackOwnership();

    private final Set<TrackedEffect> activeEffects = ConcurrentHashMap.newKeySet();
    private final Set<ActiveExcavation> activeExcavations = ConcurrentHashMap.newKeySet();
    private final Set<UUID> singularityAffectedPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> nuclearTwilightPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, BukkitTask> nuclearTwilightResetTasks = new ConcurrentHashMap<>();
    private final Map<String, ActiveRollback> activeRollbacks = new ConcurrentHashMap<>();
    private final Map<String, BukkitTask> scheduledRollbacks = new ConcurrentHashMap<>();

    private enum CraterShape {
        WIDE_BOWL,
        SHALLOW_THERMAL,
        DEEP_BOREHOLE,
        SPHERICAL_SCOOP,
        MIRV_CLUSTER,
        BUNKER_CAVERN
    }

    private record PlannedBlockChange(int x, int y, int z, Material targetMaterial) {}

    private record FrostRingPlan(String snapshotId, List<List<PlannedBlockChange>> rings) {}

    private static final class ActiveExcavation {
        final String snapshotId;
        final World world;
        final List<PlannedBlockChange> plan;
        final Set<Long> heldChunkKeys = new HashSet<>();
        int cursor = 0;
        BukkitTask task;

        ActiveExcavation(String snapshotId, World world, List<PlannedBlockChange> plan) {
            this.snapshotId = snapshotId;
            this.world = world;
            this.plan = plan;
        }
    }

    /**
     * Shared crash-safe crater session for MIRV and Cluster salvos: all original blocks across all sub-craters
     * are saved atomically into one snapshot before the first block is modified, then carved as submunitions land.
     */
    public static final class MirvCraterSession {
        final World world;
        final ImpactMode effectiveMode;
        final CraterSnapshot snapshot;
        final List<List<PlannedBlockChange>> perImpactPlans;
        final Set<Long> modifiedBlockKeys = new HashSet<>();

        MirvCraterSession(
                World world,
                ImpactMode effectiveMode,
                CraterSnapshot snapshot,
                List<List<PlannedBlockChange>> perImpactPlans
        ) {
            this.world = world;
            this.effectiveMode = effectiveMode;
            this.snapshot = snapshot;
            this.perImpactPlans = perImpactPlans;
        }
    }

    private static final class TrackedEffect {
        final List<BlockDisplay> displays = new ArrayList<>();
        final List<RocketModelRig.FxMeshHandle> meshes = new ArrayList<>();
        final List<BukkitTask> tasks = new ArrayList<>();
        final Set<UUID> localGravityPlayers = new HashSet<>();

        void addDisplay(BlockDisplay d) {
            if (d != null) {
                displays.add(d);
            }
        }

        void addMesh(RocketModelRig.FxMeshHandle m) {
            if (m != null) {
                meshes.add(m);
            }
        }

        void addTask(BukkitTask t) {
            if (t != null) {
                tasks.add(t);
            }
        }

        void cleanup(WarheadEffectEngine engine) {
            for (BukkitTask t : tasks) {
                if (t != null) {
                    t.cancel();
                }
            }
            tasks.clear();
            for (RocketModelRig.FxMeshHandle m : meshes) {
                if (m != null) {
                    m.remove();
                }
            }
            meshes.clear();
            for (BlockDisplay d : displays) {
                RocketModelRig.safeRemoveEntity(d);
            }
            displays.clear();
            for (UUID pid : localGravityPlayers) {
                engine.removeSingularityModifiers(pid, false);
            }
            localGravityPlayers.clear();
        }
    }

    private static final class FlungChunk {
        final BlockDisplay display;
        final Location pos;
        final Vector velocity;
        final Vector3f spinAxis;
        final Quaternionf rot = new Quaternionf();
        final float scale;
        int ticksLeft;

        FlungChunk(BlockDisplay display, Location pos, Vector velocity, float scale, int ticksLeft) {
            this.display = display;
            this.pos = pos;
            this.velocity = velocity;
            this.scale = scale;
            this.ticksLeft = ticksLeft;
            this.spinAxis = new Vector3f(
                    (float) ThreadLocalRandom.current().nextDouble(-1.0, 1.0),
                    (float) ThreadLocalRandom.current().nextDouble(-1.0, 1.0),
                    (float) ThreadLocalRandom.current().nextDouble(-1.0, 1.0)
            );
            if (spinAxis.lengthSquared() < 0.01f) {
                spinAxis.set(1.0f, 0.3f, 0.5f);
            }
            spinAxis.normalize();
        }
    }

    private static final class ActiveRollback {
        final CraterSnapshot snapshot;
        final World world;
        final List<List<SavedBlockState>> pass1Batches;
        final List<List<SavedBlockState>> pass2Batches;
        final Set<Long> heldChunkKeys = new HashSet<>();
        int batchIndex1 = 0;
        int batchIndex2 = 0;
        int restoredCount = 0;
        BukkitTask task;
        CommandSender notifySender;

        ActiveRollback(
                CraterSnapshot snapshot,
                World world,
                List<List<SavedBlockState>> pass1Batches,
                List<List<SavedBlockState>> pass2Batches,
                CommandSender notifySender
        ) {
            this.snapshot = snapshot;
            this.world = world;
            this.pass1Batches = pass1Batches;
            this.pass2Batches = pass2Batches;
            this.notifySender = notifySender;
        }
    }

    public WarheadEffectEngine(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
        this.singularityGravityKey = new NamespacedKey(plugin, "singularity_zero_g");
        this.singularitySafeFallKey = new NamespacedKey(plugin, "singularity_safefall");
    }

    private String tr(CommandSender v, String en, String ru) {
        return plugin.getMessageService().isRussian(v) ? ru : en;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Startup (crash-safe auto-recovery) and clean shutdown
    // ─────────────────────────────────────────────────────────────────────

    public void start() {
        rebuildBlockOwnershipFromDataStore();
        long now = System.currentTimeMillis();
        List<CraterSnapshot> pending = plugin.getDataStore().getPendingRollbackSnapshots();
        for (CraterSnapshot rec : pending) {
            if (rec == null || rec.isRestored()) {
                continue;
            }
            long remMs = rec.autoRollbackAtMillis() - now;
            if (remMs <= 2_000L) {
                startAnimatedRollback(rec, null);
            } else {
                long delayTicks = Math.max(20L, remMs / 50L);
                scheduleAutoRollback(rec, delayTicks);
            }
        }
    }

    public void shutdown() {
        for (TrackedEffect fx : new ArrayList<>(activeEffects)) {
            fx.cleanup(this);
        }
        activeEffects.clear();

        // Cancel unfinished ROLLBACK excavations (they are about to be restored synchronously);
        // synchronously finish only unfinished permanent DESTROY craters still owned by their snapshot.
        for (ActiveExcavation ex : new ArrayList<>(activeExcavations)) {
            if (ex.task != null) {
                ex.task.cancel();
                ex.task = null;
            }
            CraterSnapshot rec = ex.snapshotId != null
                    ? plugin.getDataStore().getSnapshot(ex.snapshotId)
                    : null;
            boolean willRollbackNow = rec == null || rec.isRestored() || rec.autoRollbackAtMillis() > 0L;
            if (willRollbackNow) {
                releaseExcavationChunks(ex);
            } else {
                finishExcavationSync(ex);
            }
        }
        activeExcavations.clear();

        for (UUID pid : new ArrayList<>(singularityAffectedPlayers)) {
            removeSingularityModifiers(pid, false);
        }
        singularityAffectedPlayers.clear();

        for (BukkitTask t : nuclearTwilightResetTasks.values()) {
            if (t != null) {
                t.cancel();
            }
        }
        nuclearTwilightResetTasks.clear();
        for (UUID pid : new ArrayList<>(nuclearTwilightPlayers)) {
            clearNuclearTwilight(pid);
        }
        nuclearTwilightPlayers.clear();

        for (BukkitTask t : scheduledRollbacks.values()) {
            if (t != null) {
                t.cancel();
            }
        }
        scheduledRollbacks.clear();

        // Finish all in-progress animated rollbacks synchronously while respecting ownership
        for (ActiveRollback rb : new ArrayList<>(activeRollbacks.values())) {
            if (rb.task != null) {
                rb.task.cancel();
                rb.task = null;
            }
            finishRollbackSync(rb);
        }
        activeRollbacks.clear();

        // Restore all pending ROLLBACK snapshots synchronously (LIFO order as extra safety alongside ownership)
        List<CraterSnapshot> pending = new ArrayList<>(plugin.getDataStore().getPendingRollbackSnapshots());
        Collections.reverse(pending);
        for (CraterSnapshot rec : pending) {
            restoreSnapshotImmediatelySync(rec);
        }
        ownership.clear();
        plugin.getDataStore().saveSnapshotsSync();
    }

    public boolean hasActiveEffects() {
        return !activeEffects.isEmpty() || !activeExcavations.isEmpty();
    }

    public void cleanupPlayer(Player player) {
        if (player == null) {
            return;
        }
        UUID pid = player.getUniqueId();
        removeSingularityModifiers(pid, false);
        clearNuclearTwilight(pid);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        cleanupPlayer(event.getPlayer());
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        clearNuclearTwilight(event.getPlayer().getUniqueId());
    }

    private void applyNuclearTwilight(Player player, long durationTicks, boolean tsar) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID pid = player.getUniqueId();
        if (plugin.getFlightEngine() != null && plugin.getFlightEngine().isRidingRocket(pid)) {
            return;
        }
        BukkitTask prev = nuclearTwilightResetTasks.remove(pid);
        if (prev != null) {
            prev.cancel();
        }
        nuclearTwilightPlayers.add(pid);
        try {
            // Crimson nuclear twilight (13200L for Tsar Bomba / 12950L for Saturn ICBM)
            player.setPlayerTime(tsar ? 13200L : 12950L, false);
        } catch (Throwable ignored) {
        }
        BukkitTask resetTask = Bukkit.getScheduler().runTaskLater(
                plugin, () -> clearNuclearTwilight(pid), Math.max(20L, durationTicks));
        nuclearTwilightResetTasks.put(pid, resetTask);
    }

    private void clearNuclearTwilight(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        BukkitTask prev = nuclearTwilightResetTasks.remove(playerUuid);
        if (prev != null) {
            prev.cancel();
        }
        if (!nuclearTwilightPlayers.remove(playerUuid)) {
            return;
        }
        Player p = Bukkit.getPlayer(playerUuid);
        if (p != null && p.isOnline()) {
            // Do not override stratospheric darkness while riding a crewed spacecraft
            if (plugin.getFlightEngine() != null && plugin.getFlightEngine().isRidingRocket(playerUuid)) {
                return;
            }
            try {
                p.resetPlayerTime();
            } catch (Throwable ignored) {
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Main detonation entrypoint for all 15 warhead & special systems
    // ─────────────────────────────────────────────────────────────────────

    public void detonate(WarheadClass type, ImpactMode requestedMode, Location epicenter, Player initiator) {
        if (type == null || epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(type);
        if (profile == null || !profile.enabled()) {
            return;
        }

        ImpactMode effMode = resolveEffectiveMode(type, requestedMode, epicenter);
        WarheadDetonateEvent event = new WarheadDetonateEvent(
                type,
                effMode,
                epicenter,
                profile.radius(),
                profile.power(),
                initiator
        );
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }

        ImpactMode finalMode = resolveEffectiveMode(type, event.getImpactMode(), epicenter);
        int finalRadius = event.getBlastRadius() > 0 ? event.getBlastRadius() : profile.radius();
        double finalPower = event.getPower();
        double pScale = computePowerScale(type, profile, finalPower);

        switch (type) {
            case NUKE -> detonateNuclearMega(epicenter, finalMode, initiator, false, finalRadius, pScale, profile);
            case TSAR -> detonateNuclearMega(epicenter, finalMode, initiator, true, finalRadius, pScale, profile);
            case MIRV -> detonateMirvDirect(epicenter, finalMode, initiator, finalRadius, pScale, profile);
            case THERMOBARIC -> detonateThermobaric(epicenter, finalMode, initiator, finalRadius, pScale);
            case KINETIC -> detonateKinetic(epicenter, finalMode, initiator, finalRadius, pScale);
            case SINGULARITY -> detonateSingularity(epicenter, finalMode, initiator, finalRadius, pScale);
            case EMP -> detonateEmp(epicenter, finalMode, initiator, finalRadius, pScale);
            case CRYO -> detonateCryo(epicenter, finalMode, initiator, finalRadius, pScale);
            case CRUISE -> detonateCruise(epicenter, finalMode, initiator, finalRadius, pScale);
            case BUNKER_BUSTER -> detonateBunkerBuster(epicenter, finalMode, initiator, finalRadius, pScale);
            case CLUSTER -> detonateClusterBarrageInternal(epicenter, finalMode, initiator, finalRadius, pScale, profile);
            case INCENDIARY -> detonateIncendiaryAirburstInternal(epicenter, finalMode, initiator, finalRadius, pScale, profile);
            case SUPERNOVA, INTERCEPTOR, SPACECRAFT -> detonateSupernova(epicenter);
        }
    }

    private double powerRatio(WarheadClass type) {
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(type);
        return computePowerScale(type, profile, profile != null ? profile.power() : plugin.getWarheadPower(type));
    }

    private static double computePowerScale(WarheadClass type, WarheadProfile profile, double effectivePower) {
        double def = Math.max(0.1, type.defaultPower());
        double dmgMult = profile != null ? profile.damageMultiplier() : 1.0;
        if (!Double.isFinite(dmgMult) || dmgMult <= 0.0 || !Double.isFinite(effectivePower) || effectivePower <= 0.0) {
            return 0.0;
        }
        return Math.max(0.35, Math.min(2.5, (effectivePower / def) * dmgMult));
    }

    // ─── 1. ICBM Saturn (NUKE) & 1B. Thermonuclear Tsar Bomba AN602 (TSAR) ───

    private void detonateNuclearMega(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            boolean tsar,
            int configuredRadius,
            double pScale,
            WarheadProfile profile
    ) {
        World world = epicenter.getWorld();
        WarheadClass type = tsar ? WarheadClass.TSAR : WarheadClass.NUKE;
        int radius = Math.max(tsar ? 16 : 12, configuredRadius > 0 ? configuredRadius : type.defaultBlastRadius());
        Location burstCenter = tsar ? epicenter.clone().add(0.0, 14.0, 0.0) : epicenter.clone().add(0.0, 2.0, 0.0);

        int defaultMushroom = Math.max(20, type.defaultMushroomHeight());
        int configuredMushroom = profile != null && profile.mushroomHeight() > 0
                ? profile.mushroomHeight()
                : defaultMushroom;
        double heightScale = Math.max(0.45, Math.min(2.0, configuredMushroom / (double) defaultMushroom));

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        // Regional AN602 warning alert within 350 blocks
        if (tsar) {
            broadcastTsarDetonationAlert(world, epicenter, mode);
        }

        // Phase 0 (t=0): First thermal double-flash pulse + instant triple sub-bass
        RocketModelRig.spawnFlash(world, burstCenter.getX(), burstCenter.getY() + 3.0, burstCenter.getZ(),
                tsar ? 20 : 14, 4.5, 3.0, 4.5, true, FLASH_NUKE);
        spawnForcedParticle(world, Particle.END_ROD, burstCenter.getX(), burstCenter.getY() + 3.0, burstCenter.getZ(),
                tsar ? 90 : 50, 5.0, 3.5, 5.0, 0.42, null);
        spawnForcedParticle(world, Particle.EXPLOSION_EMITTER, burstCenter.getX(), burstCenter.getY() + 2.0, burstCenter.getZ(),
                tsar ? 20 : 14, 5.5, 3.5, 5.5, 0.0, null);

        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playNuclearInitialDetonation(burstCenter, tsar);
        }

        // NUKE applies flash + 12s twilight immediately; TSAR fires brief flash at t=0 and massive second flash at t=6
        double flashRange = tsar ? 220.0 : 160.0;
        double blindRange = tsar ? 165.0 : 105.0;
        for (Player viewer : world.getPlayers()) {
            if (!viewer.isOnline() || viewer.isDead()) {
                continue;
            }
            double dist = viewer.getLocation().distance(burstCenter);
            if (dist <= flashRange) {
                viewer.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, tsar ? 12 : 30, 0, true, false, false));
                if (!tsar) {
                    applyNuclearTwilight(viewer, 240L, false);
                    if (mode != ImpactMode.SAFE && dist <= blindRange && isAffectedByKineticForce(viewer, mode)) {
                        double cover = computeCoverFactor(world, burstCenter, viewer.getEyeLocation(), blindRange + 6.0);
                        if (BlastCoverPhysics.shouldApplyThermalOrRadiation(cover, false)) {
                            viewer.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, true, false, false));
                            viewer.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 60, 0, true, false, false));
                        }
                    }
                }
            }
        }

        // Speed-of-sound shock front arrival + cascading canyon echoes (280b NUKE / 420b TSAR)
        scheduleNuclearShockFrontArrival(
                fx,
                epicenter,
                tsar ? 165.0 : 115.0,
                tsar ? 420.0 : 280.0,
                tsar ? 20.0 : 22.0,
                tsar ? 1.35 : 0.82,
                mode,
                tsar
        );

        // Destruction & damage STRICTLY outside SAFE mode (0 blocks, 0 fire, 0 damage, 0 debuffs in SAFE)
        if (mode != ImpactMode.SAFE) {
            int depth = tsar
                    ? Math.max(24, Math.min(30, (int) Math.round(radius * 0.37)))
                    : Math.max(16, Math.min(22, (int) Math.round(radius * 0.40)));
            int outerScorchRadius = tsar ? Math.max(102, radius + 26) : (radius + 16);
            carveCraterWithSnapshot(
                    world, epicenter, radius, depth,
                    CraterShape.WIDE_BOWL, type, mode, initiator,
                    outerScorchRadius, tsar
            );
            double blastR = tsar ? Math.max(88.0, radius * 1.16) : Math.max(61.0, radius * 1.18);
            double peakDmg = (tsar ? 400.0 : 150.0) * pScale;
            applyRealisticBlastDamage(burstCenter, blastR, peakDmg, tsar ? 3.1 : 2.45, true, true, false, mode, initiator);
        }

        // 5 custom 3D DualVisual FX meshes (108-block NUKE mushroom / 180-block TSAR stratospheric mushroom)
        float viewRange = tsar ? 22.0f : 16.0f;
        RocketModelRig.FxMeshHandle fireballMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, burstCenter.clone().add(0.0, 1.0, 0.0), RocketModelRig.FX_NUKE_FIREBALL, Material.SHROOMLIGHT, 4.5f, true, viewRange, 3
        );
        RocketModelRig.FxMeshHandle baseSurgeMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, epicenter.clone().add(0.0, 1.0, 0.0), RocketModelRig.FX_NUKE_BASE_SURGE, Material.GRAY_STAINED_GLASS, 5.0f, true, viewRange, 4
        );
        RocketModelRig.FxMeshHandle stemMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, epicenter.clone().add(0.0, 1.0, 0.0), RocketModelRig.FX_NUKE_STEM, Material.MAGMA_BLOCK, 2.6f, true, viewRange, 4
        );
        RocketModelRig.FxMeshHandle capMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, burstCenter.clone().add(0.0, 5.0, 0.0), RocketModelRig.FX_NUKE_CAP, Material.ORANGE_STAINED_GLASS, 5.5f, true, viewRange, 4
        );
        RocketModelRig.FxMeshHandle shockMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, epicenter.clone().add(0.0, 1.1, 0.0), RocketModelRig.FX_NUKE_SHOCKRING, Material.OCHRE_FROGLIGHT, 3.5f, true, viewRange, 2
        );
        fx.addMesh(fireballMesh);
        fx.addMesh(baseSurgeMesh);
        fx.addMesh(stemMesh);
        fx.addMesh(capMesh);
        fx.addMesh(shockMesh);

        // Ballistic ejected debris arcs (42 for NUKE / 60 for TSAR)
        List<FlungChunk> boulders = spawnFlungDebris(world, epicenter, tsar ? 60 : 42, fx, tsar ? 1.85 : 1.38);

        final int totalTicks = tsar ? 700 : 360; // 35s (TSAR) / 18s (NUKE) ash fallout & mushroom cloud
        final int fadeStartTick = totalTicks - 70;
        final float maxFbXZ = tsar ? 40.0f : 24.0f;
        final float maxFbY = tsar ? 34.0f : 20.0f;
        final double maxWaveR = tsar ? 165.0 : 115.0;
        final float maxShockMeshScale = tsar ? 92.0f : 62.0f;
        final float maxStemY = (float) ((tsar ? 76.0 : 50.0) * heightScale);
        final double maxCapAlt = (tsar ? 158.0 : 102.0) * heightScale;
        final float maxCapXZ = tsar ? 56.0f : 36.0f;
        final float maxCapY = tsar ? 30.0f : 20.0f;
        final float maxSurgeXZ = tsar ? 46.0f : 26.0f;

        final int[] tick = {0};
        final boolean[] initialBurstRemoved = {false};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];
            tickFlungDebris(world, boulders);

            // Second thermal double-flash pulse (TSAR t=6 / NUKE t=5)
            if ((tsar && t == 6) || (!tsar && t == 5)) {
                RocketModelRig.spawnFlash(world, burstCenter.getX(), burstCenter.getY() + 7.0, burstCenter.getZ(),
                        tsar ? 26 : 14, 6.0, 4.5, 6.0, true, FLASH_NUKE);
                spawnForcedParticle(world, Particle.END_ROD, burstCenter.getX(), burstCenter.getY() + 6.0, burstCenter.getZ(),
                        tsar ? 140 : 60, 8.0, 5.0, 8.0, 0.55, null);
                spawnForcedParticle(world, Particle.EXPLOSION_EMITTER, burstCenter.getX(), burstCenter.getY() + 6.0, burstCenter.getZ(),
                        tsar ? 24 : 10, 7.0, 4.0, 7.0, 0.0, null);
                if (tsar) {
                    // Brief overexposure + 25s crimson nuclear twilight within 220 blocks (guaranteed resetPlayerTime)
                    for (Player viewer : world.getPlayers()) {
                        if (!viewer.isOnline() || viewer.isDead()) {
                            continue;
                        }
                        double dist = viewer.getLocation().distance(burstCenter);
                        if (dist <= 220.0) {
                            viewer.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 40, 0, true, false, false));
                            applyNuclearTwilight(viewer, 500L, true);
                            if (mode != ImpactMode.SAFE && dist <= 165.0 && isAffectedByKineticForce(viewer, mode)) {
                                double cover = computeCoverFactor(world, burstCenter, viewer.getEyeLocation(), 172.0);
                                if (BlastCoverPhysics.shouldApplyThermalOrRadiation(cover, false)) {
                                    viewer.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 28, 0, true, false, false));
                                    viewer.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 90, 0, true, false, false));
                                }
                            }
                        }
                    }
                }
            }

            // Pyrocumulus lightning salvos for TSAR (+18t, +35t, +55t, +80t; 100% cosmetic/safe)
            if (tsar && (t == 18 || t == 35 || t == 55 || t == 80)) {
                double capRefY = epicenter.getY() + 18.0 + maxCapAlt * Math.min(1.0, t / 135.0);
                spawnPyrocumulusLightningSalvo(world, epicenter, radius, capRefY, t == 55 ? 4 : 3);
            }

            // Phase 1: Expanding plasma dome + shockwall
            int burstEndTick = tsar ? 72 : 78;
            if (t <= burstEndTick) {
                float p = Math.min(1.0f, (tsar ? Math.max(0, t - 5) / 65.0f : t / 64.0f));
                if (fireballMesh != null && fireballMesh.isAlive()) {
                    float fbXZ;
                    float fbY;
                    int growEnd = tsar ? 32 : 26;
                    if (t <= growEnd) {
                        float g = t / (float) growEnd;
                        float s = g * g * (3.0f - 2.0f * g);
                        fbXZ = 4.5f + s * (maxFbXZ - 4.5f);
                        fbY = 4.0f + s * (maxFbY - 4.0f);
                    } else {
                        float fbFade = Math.max(0.06f, 1.0f - (t - growEnd) / (float) Math.max(10, burstEndTick - growEnd));
                        fbXZ = maxFbXZ * fbFade;
                        fbY = maxFbY * fbFade;
                    }
                    Location fbLoc = epicenter.clone().add(0.0, (tsar ? 10.0 : 1.0) + 0.5 * fbY, 0.0);
                    fireballMesh.updatePose(fbLoc, fbXZ, fbY, fbXZ, new Quaternionf().rotateY(t * 0.035f), 2);
                }

                float shockScale = 3.5f + p * maxShockMeshScale;
                float shockThick = Math.max(0.22f, (tsar ? 3.8f : 2.6f) * (1.0f - p * 0.76f));
                if (shockMesh != null && shockMesh.isAlive()) {
                    shockMesh.updatePose(null, shockScale, shockThick, shockScale, new Quaternionf().rotateY(p * 1.4f), 2);
                }
                if (t % 2 == 0 && p > 0.0f && p < 1.0f) {
                    double ringR = 6.0 + p * (maxWaveR - 6.0);
                    int pts = tsar ? 48 : 36;
                    for (int i = 0; i < pts; i++) {
                        double ang = (Math.PI * 2.0 * i) / pts;
                        double rx = epicenter.getX() + Math.cos(ang) * ringR;
                        double rz = epicenter.getZ() + Math.sin(ang) * ringR;
                        spawnForcedParticle(world, Particle.CLOUD, rx, epicenter.getY() + 1.4, rz, 0,
                                Math.cos(ang) * (tsar ? 0.85 : 0.58), 0.12, Math.sin(ang) * (tsar ? 0.85 : 0.58), 1.0, null);
                        if (tsar && i % 3 == 0) {
                            spawnForcedParticle(world, Particle.CAMPFIRE_SIGNAL_SMOKE, rx, epicenter.getY() + 2.8, rz, 0,
                                    Math.cos(ang) * 0.65, 0.18, Math.sin(ang) * 0.65, 1.0, null);
                        }
                        if (t <= 32 && i % 4 == 0) {
                            spawnForcedParticle(world, Particle.EXPLOSION_EMITTER, rx, epicenter.getY() + 1.2, rz, 1, 0.4, 0.4, 0.4, 0.0, null);
                        }
                    }
                    // Double ground shockwave for NUKE / Base Surge flame ring for TSAR
                    if (!tsar && t >= 14) {
                        double r2 = ((t - 14) / 64.0) * maxWaveR;
                        for (int i = 0; i < 24; i++) {
                            double ang = (Math.PI * 2.0 * i) / 24.0;
                            spawnForcedParticle(world, Particle.CAMPFIRE_COSY_SMOKE,
                                    epicenter.getX() + Math.cos(ang) * r2, epicenter.getY() + 0.9, epicenter.getZ() + Math.sin(ang) * r2,
                                    0, Math.cos(ang) * 0.48, 0.08, Math.sin(ang) * 0.48, 1.0, null);
                        }
                    } else if (tsar && t >= 16) {
                        double surgeR = Math.min(140.0, ((t - 16) / 56.0) * 140.0);
                        for (int i = 0; i < 32; i++) {
                            double ang = (Math.PI * 2.0 * i) / 32.0;
                            double sx = epicenter.getX() + Math.cos(ang) * surgeR;
                            double sz = epicenter.getZ() + Math.sin(ang) * surgeR;
                            spawnForcedParticle(world, Particle.FLAME, sx, epicenter.getY() + 1.5, sz, 0,
                                    Math.cos(ang) * 0.52, 0.14, Math.sin(ang) * 0.52, 1.0, null);
                        }
                    }
                }
            } else if (!initialBurstRemoved[0]) {
                initialBurstRemoved[0] = true;
                if (fireballMesh != null) fireballMesh.remove();
                if (shockMesh != null) shockMesh.remove();
            }

            // Wilson condensation rings (2 tiers for NUKE / 3 tiers for TSAR)
            int wilsonEnd = tsar ? 145 : 100;
            if (t >= 14 && t <= wilsonEnd && t % 3 == 0) {
                double wp = (t - 14) / (double) Math.max(1, wilsonEnd - 14);
                int wPts = tsar ? 32 : 24;
                if (tsar) {
                    double r1 = 22.0 + wp * 34.0;
                    double y1 = epicenter.getY() + (38.0 + wp * 14.0) * heightScale;
                    double r2 = 28.0 + wp * 40.0;
                    double y2 = epicenter.getY() + (78.0 + wp * 16.0) * heightScale;
                    double r3 = 34.0 + wp * 46.0;
                    double y3 = epicenter.getY() + (118.0 + wp * 18.0) * heightScale;
                    for (int i = 0; i < wPts; i++) {
                        double ang = (Math.PI * 2.0 * i) / wPts;
                        double ca = Math.cos(ang);
                        double sa = Math.sin(ang);
                        spawnForcedParticle(world, Particle.CLOUD, epicenter.getX() + ca * r1, y1, epicenter.getZ() + sa * r1,
                                0, ca * 0.18, 0.03, sa * 0.18, 1.0, null);
                        if (t >= 34) {
                            spawnForcedParticle(world, Particle.CLOUD, epicenter.getX() + ca * r2, y2, epicenter.getZ() + sa * r2,
                                    0, ca * 0.20, 0.03, sa * 0.20, 1.0, null);
                        }
                        if (t >= 58) {
                            spawnForcedParticle(world, Particle.CLOUD, epicenter.getX() + ca * r3, y3, epicenter.getZ() + sa * r3,
                                    0, ca * 0.22, 0.03, sa * 0.22, 1.0, null);
                        }
                    }
                } else {
                    double r1 = 14.0 + wp * 20.0;
                    double y1 = epicenter.getY() + (26.0 + wp * 18.0) * heightScale;
                    double r2 = 18.0 + wp * 24.0;
                    double y2 = epicenter.getY() + (54.0 + wp * 24.0) * heightScale;
                    for (int i = 0; i < wPts; i++) {
                        double ang = (Math.PI * 2.0 * i) / wPts;
                        double ca = Math.cos(ang);
                        double sa = Math.sin(ang);
                        spawnForcedParticle(world, Particle.CLOUD, epicenter.getX() + ca * r1, y1, epicenter.getZ() + sa * r1,
                                0, ca * 0.14, 0.03, sa * 0.14, 1.0, null);
                        if (t >= 34) {
                            spawnForcedParticle(world, Particle.CLOUD, epicenter.getX() + ca * r2, y2, epicenter.getZ() + sa * r2,
                                    0, ca * 0.16, 0.03, sa * 0.16, 1.0, null);
                        }
                    }
                }
            }

            // Wave 3 (TSAR Negative Phase, t=75..105): vacuum suction rushing back into the mushroom stem
            if (tsar && t >= 75 && t <= 105) {
                if (t == 75 && plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playReentryRoar(epicenter.clone().add(0.0, 12.0, 0.0), 260.0);
                }
                if (t % 2 == 0) {
                    for (int i = 0; i < 24; i++) {
                        double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
                        double r = 24.0 + ThreadLocalRandom.current().nextDouble() * 88.0;
                        double px = epicenter.getX() + Math.cos(ang) * r;
                        double pz = epicenter.getZ() + Math.sin(ang) * r;
                        spawnForcedParticle(world, Particle.CAMPFIRE_SIGNAL_SMOKE, px, epicenter.getY() + 1.8, pz,
                                0, -Math.cos(ang) * 0.78, 0.34, -Math.sin(ang) * 0.78, 1.0, null);
                        if (i % 3 == 0) {
                            spawnForcedParticle(world, Particle.FLAME, px, epicenter.getY() + 2.2, pz,
                                    0, -Math.cos(ang) * 0.72, 0.38, -Math.sin(ang) * 0.72, 1.0, null);
                        }
                    }
                }
            } else if (t >= 14 && t <= 220 && t % 3 == 0) {
                // Standard convective inflow into stem base
                int pts = tsar ? 16 : 12;
                for (int i = 0; i < pts; i++) {
                    double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
                    double r = 12.0 + ThreadLocalRandom.current().nextDouble() * (tsar ? 48.0 : 28.0);
                    double px = epicenter.getX() + Math.cos(ang) * r;
                    double pz = epicenter.getZ() + Math.sin(ang) * r;
                    spawnForcedParticle(world, Particle.CAMPFIRE_COSY_SMOKE, px, epicenter.getY() + 1.2, pz,
                            0, -Math.cos(ang) * 0.42, 0.24, -Math.sin(ang) * 0.42, 1.0, null);
                }
            }

            // Phase 2: Towering mushroom rise + boiling cap + radioactive ash fallout
            if (t <= totalTicks) {
                float rawRise = Math.min(1.0f, t / (tsar ? 145.0f : 100.0f));
                float rise = rawRise * rawRise * (3.0f - 2.0f * rawRise);
                float fade = t > fadeStartTick ? Math.max(0.03f, 1.0f - (t - fadeStartTick) / 70.0f) : 1.0f;

                if (t % 2 == 1 || t >= fadeStartTick) {
                    float surgeProg = Math.min(1.0f, t / (tsar ? 180.0f : 150.0f));
                    float surgeW = Math.max(0.2f, (5.0f + (maxSurgeXZ - 5.0f) * surgeProg) * fade);
                    float surgeY = Math.max(0.15f, (3.6f + (tsar ? 16.0f : 9.5f) * surgeProg) * fade);
                    if (baseSurgeMesh != null && baseSurgeMesh.isAlive()) {
                        baseSurgeMesh.updatePose(epicenter.clone().add(0.0, 0.5 * surgeY, 0.0), surgeW, surgeY, surgeW,
                                new Quaternionf().rotateY(-t * 0.008f), 4);
                    }

                    float stemSy = Math.max(0.2f, (2.6f + (maxStemY - 2.6f) * rise) * (0.25f + 0.75f * fade));
                    float stemW = Math.max(0.2f, ((tsar ? 6.2f : 4.0f) + (tsar ? 12.5f : 7.5f) * rise) * fade * (1.0f + 0.035f * (float) Math.sin(t * 0.11)));
                    Location stemLoc = epicenter.clone().add(0.0, 0.5 * stemSy, 0.0);
                    if (stemMesh != null && stemMesh.isAlive()) {
                        stemMesh.updatePose(stemLoc, stemW, stemSy, stemW, new Quaternionf().rotateY(t * 0.01f), 4);
                    }

                    double capY = epicenter.getY() + 6.0 + maxCapAlt * rise;
                    float capXZ = Math.max(0.2f, (5.5f + (maxCapXZ - 5.5f) * rise + (t > 120 ? (t - 120) * (tsar ? 0.018f : 0.012f) : 0.0f)) * fade);
                    float capYScale = Math.max(0.2f, (4.2f + (maxCapY - 4.2f) * rise) * fade);
                    Location capLoc = new Location(world, epicenter.getX(), capY, epicenter.getZ());
                    if (capMesh != null && capMesh.isAlive()) {
                        capMesh.updatePose(capLoc, capXZ, capYScale, capXZ, new Quaternionf().rotateY(-t * 0.011f), 4);
                    }
                }

                // Boiling toroidal cap visible from 350+ blocks
                if (t % 4 == 0 && t < totalTicks - 25) {
                    double capCenterY = epicenter.getY() + 6.0 + maxCapAlt * rise;
                    double capSpread = (tsar ? 18.0 : 12.0) + rise * (tsar ? 36.0 : 20.0);
                    spawnForcedParticle(world, Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.getX(), capCenterY + (tsar ? 10.0 : 4.0), epicenter.getZ(),
                            tsar ? 22 : 14, capSpread, tsar ? 14.0 : 7.0, capSpread, 0.04, null);
                    if (t < (tsar ? 320 : 180)) {
                        spawnForcedParticle(world, Particle.FLAME, epicenter.getX(), capCenterY, epicenter.getZ(),
                                tsar ? 28 : 16, capSpread * 0.82, tsar ? 10.0 : 5.5, capSpread * 0.82, 0.08, null);
                    }
                }

                // Dense radioactive ash fallout and glowing embers
                if (t % 4 == 0 && t < totalTicks - 12) {
                    double ashYOff = (6.0 + maxCapAlt * rise) * 0.45 + 10.0;
                    double spreadR = tsar ? (24.0 + Math.min(1.0, t / 180.0) * 146.0) : (14.0 + rise * 52.0);
                    spawnForcedParticle(world, Particle.WHITE_ASH, epicenter.getX(), epicenter.getY() + ashYOff, epicenter.getZ(),
                            tsar ? 70 : 44, spreadR, 18.0, spreadR, 0.02, null);
                    spawnForcedParticle(world, Particle.ASH, epicenter.getX(), epicenter.getY() + ashYOff * 0.6, epicenter.getZ(),
                            tsar ? 60 : 36, spreadR, 14.0, spreadR, 0.02, null);
                    if (tsar && t % 8 == 0) {
                        spawnForcedParticle(world, Particle.LAVA, epicenter.getX(), epicenter.getY() + Math.min(48.0, ashYOff * 0.5), epicenter.getZ(),
                                18, spreadR * 0.55, 10.0, spreadR * 0.55, 0.04, null);
                    }
                    spawnForcedParticle(world, Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.getX(), epicenter.getY() + 4.0, epicenter.getZ(),
                            tsar ? 14 : 9, 6.0, 2.5, 6.0, 0.08, null);
                }
            }

            if (t >= totalTicks + 6) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L);
        fx.addTask(task);
    }

    private void broadcastTsarDetonationAlert(World world, Location epicenter, ImpactMode mode) {
        if (world == null || epicenter == null) {
            return;
        }
        int cx = epicenter.getBlockX();
        int cz = epicenter.getBlockZ();
        double maxDistSq = 350.0 * 350.0;

        for (Player p : world.getPlayers()) {
            if (p == null || !p.isOnline() || p.isDead()) {
                continue;
            }
            double dSq = p.getLocation().distanceSquared(epicenter);
            if (dSq > maxDistSq) {
                continue;
            }
            int distInt = (int) Math.round(Math.sqrt(dSq));
            String tsarTitle = plugin.getMessageService().warheadDisplayName(p, WarheadClass.TSAR);
            String modeTitle = plugin.getMessageService().impactModeName(p, mode);
            Component bar = Component.text(
                            tr(p, "⚠ Thermonuclear Flash ", "⚠ Термоядерная вспышка "), ChatUi.CORAL)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(
                            tr(p, "Shockwave incoming", "Ударная волна на подходе"), ChatUi.GOLD));
            Component header = ChatUi.header("✦",
                    tr(p, "Thermonuclear Detonation", "Термоядерная детонация"), tsarTitle);
            Component epicenterLine = ChatUi.rail(
                    tr(p, "Epicenter", "Эпицентр"),
                    String.format(Locale.US,
                            tr(p, "X %d, Z %d · %d blocks away", "X %d, Z %d · До вас %d бл."),
                            cx, cz, distInt),
                    ChatUi.CORAL
            );
            Component threatLine = mode != ImpactMode.SAFE
                    ? ChatUi.rail(
                            tr(p, "Threat", "Угроза"),
                            tr(p, "Brace for shockwave and take cover behind solid walls",
                                    "Ожидайте ударную волну и укройтесь за стенами"),
                            ChatUi.GOLD)
                    : ChatUi.rail(
                            tr(p, "Mode", "Режим"),
                            modeTitle + tr(p, " · Safe showcase without destruction",
                                    " · Безопасная демонстрация без разрушений"),
                            ChatUi.parseColor(mode.accentHex(), ChatUi.MINT));

            p.sendActionBar(bar);
            p.sendMessage(header);
            p.sendMessage(epicenterLine);
            p.sendMessage(threatLine);
        }
    }

    private void spawnPyrocumulusLightningSalvo(World world, Location epicenter, int craterRadius, double capY, int bolts) {
        if (world == null || epicenter == null) {
            return;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < bolts; i++) {
            double ang = (Math.PI * 2.0 * i) / Math.max(1, bolts) + rng.nextDouble(-0.45, 0.45);
            boolean rimBolt = (i % 2 == 0);
            double dist = rimBolt
                    ? (craterRadius * (0.65 + rng.nextDouble() * 0.45))
                    : (16.0 + rng.nextDouble() * 34.0);
            double lx = epicenter.getX() + Math.cos(ang) * dist;
            double lz = epicenter.getZ() + Math.sin(ang) * dist;
            int bx = (int) Math.floor(lx);
            int bz = (int) Math.floor(lz);
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                continue;
            }
            double ly = rimBolt
                    ? Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(bx, bz)) + 1.0
                    : Math.min(world.getMaxHeight() + 180.0, capY + rng.nextDouble(-12.0, 14.0));
            world.strikeLightningEffect(new Location(world, lx, ly, lz));
        }
    }

    private void scheduleNuclearShockFrontArrival(
            TrackedEffect fx,
            Location epicenter,
            double pushRadius,
            double maxHearRadius,
            double waveSpeedBlocksPerTick,
            double maxPushStrength,
            ImpactMode mode,
            boolean tsar
    ) {
        if (fx == null || epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        World world = epicenter.getWorld();
        double safeWaveSpeed = Math.max(10.0, waveSpeedBlocksPerTick);

        for (Player viewer : world.getPlayers()) {
            if (viewer == null || !viewer.isOnline() || viewer.isDead()) {
                continue;
            }
            double dist = viewer.getLocation().distance(epicenter);
            if (dist > maxHearRadius) {
                continue;
            }
            long delayTicks = Math.max(tsar ? 6L : 2L, Math.min(360L, Math.round(dist / safeWaveSpeed)));
            UUID viewerId = viewer.getUniqueId();
            fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Player live = Bukkit.getPlayer(viewerId);
                if (live == null || !live.isOnline() || live.isDead() || !live.getWorld().equals(world)) {
                    return;
                }
                double curDist = live.getLocation().distance(epicenter);
                if (curDist > maxHearRadius * 1.15) {
                    return;
                }
                if (plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playNuclearShockFrontAndEchoesForPlayer(live, epicenter, curDist, maxHearRadius, tsar);
                }

                // Physical shockwall knockback and concussion strictly outside SAFE mode (with cover check)
                if (mode != ImpactMode.SAFE && maxPushStrength > 0.0 && curDist <= pushRadius && isAffectedByKineticForce(live, mode)) {
                    double cover = computeCoverFactor(world, epicenter, live.getEyeLocation(), pushRadius + 8.0);
                    double falloff = Math.max(0.0, 1.0 - (curDist / pushRadius));
                    double speed = Math.min(tsar ? 1.55 : 0.95, maxPushStrength * Math.pow(falloff, 0.85) * cover);
                    if (speed > 0.06) {
                        Vector out = live.getLocation().toVector().subtract(epicenter.toVector());
                        out.setY(0.0);
                        if (out.lengthSquared() < 0.04) {
                            out = new Vector(0.6, 0.0, 0.6);
                        }
                        out.normalize().multiply(speed).setY(Math.min(tsar ? 0.72 : 0.48, (0.14 + (tsar ? 0.42 : 0.24) * falloff) * cover));
                        if (Double.isFinite(out.getX()) && Double.isFinite(out.getY()) && Double.isFinite(out.getZ())) {
                            live.setVelocity(live.getVelocity().multiply(0.35).add(out));
                            live.setFallDistance(0.0f);
                            if (plugin.getFlightEngine() != null) {
                                plugin.getFlightEngine().grantFallImmunity(viewerId, 4_500L);
                            }
                        }
                    }
                    if (BlastCoverPhysics.shouldApplyThermalOrRadiation(cover, false) && curDist <= pushRadius * 0.85) {
                        live.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, tsar ? 110 : 65, 0, true, false, false));
                    }
                    spawnForcedParticle(world, Particle.CLOUD,
                            live.getLocation().getX(), live.getLocation().getY() + 0.8, live.getLocation().getZ(),
                            tsar ? 18 : 10, 1.3, 0.5, 1.3, 0.09, null);
                }
            }, delayTicks));
        }
    }

    private static <T> void spawnForcedParticle(
            World world,
            Particle particle,
            double x, double y, double z,
            int count,
            double ox, double oy, double oz,
            double extra,
            T data
    ) {
        if (world == null || particle == null) {
            return;
        }
        world.spawnParticle(particle, x, y, z, count, ox, oy, oz, extra, data, true);
    }

    // ─── 2. MIRV Squall: Multi-Warhead Bus + Staggered Mini-Craters ───

    public MirvCraterSession prepareMirvCraterSession(
            World world,
            Location center,
            List<Location> impactPoints,
            ImpactMode requestedMode,
            Player initiator
    ) {
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(WarheadClass.MIRV);
        if (profile != null && !profile.enabled()) {
            return null;
        }
        ImpactMode effMode = resolveEffectiveMode(WarheadClass.MIRV, requestedMode, center);
        if (effMode == ImpactMode.SAFE || world == null || center == null || impactPoints == null || impactPoints.isEmpty()) {
            return null;
        }

        Map<Long, SavedBlockState> uniqueOriginals = new HashMap<>();
        List<List<PlannedBlockChange>> perImpact = new ArrayList<>(impactPoints.size());

        for (Location imp : impactPoints) {
            List<PlannedBlockChange> plan = collectCraterPlan(
                    world, imp, 10, 5, CraterShape.MIRV_CLUSTER, effMode, initiator, uniqueOriginals
            );
            perImpact.add(plan);
        }

        if (uniqueOriginals.isEmpty()) {
            return null;
        }

        String initiatorName = initiator != null ? initiator.getName() : "Server";
        long delaySec = effMode == ImpactMode.ROLLBACK ? plugin.getRollbackDelaySeconds() : 0L;
        CraterSnapshot snap = registerAndAdoptSnapshot(
                world,
                center.getBlockX(),
                center.getBlockY(),
                center.getBlockZ(),
                WarheadClass.MIRV,
                effMode,
                initiatorName,
                delaySec,
                uniqueOriginals
        );
        return new MirvCraterSession(world, effMode, snap, perImpact);
    }

    public void detonateMirvSubmunition(
            Location epicenter,
            ImpactMode requestedMode,
            Player initiator,
            int index,
            int total,
            MirvCraterSession craterSession
    ) {
        detonateMirvSubmunitionInternal(epicenter, requestedMode, initiator, index, total, craterSession, powerRatio(WarheadClass.MIRV));
    }

    private void detonateMirvSubmunitionInternal(
            Location epicenter,
            ImpactMode requestedMode,
            Player initiator,
            int index,
            int total,
            MirvCraterSession craterSession,
            double pScale
    ) {
        if (epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(WarheadClass.MIRV);
        if (profile != null && !profile.enabled()) {
            return;
        }
        World world = epicenter.getWorld();
        ImpactMode mode = resolveEffectiveMode(WarheadClass.MIRV, requestedMode, epicenter);

        RocketModelRig.spawnFlash(world, epicenter.getX(), epicenter.getY() + 1.5, epicenter.getZ(), 3, 0.5, 0.5, 0.5, false, FLASH_AMBER);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, epicenter.clone().add(0.0, 0.9, 0.0), 6, 2.6, 1.4, 2.6, 0.0);
        world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, 0.8, 0.0), 68, 3.0, 1.6, 3.0, 0.30);
        world.spawnParticle(Particle.LAVA, epicenter.clone().add(0.0, 1.0, 0.0), 30, 2.6, 1.2, 2.6, 0.16);
        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playBoom(epicenter, 220.0, 1.15f);
            if (index % 3 == 0) {
                plugin.getSoundUtil().playDeepRumble(epicenter, 180.0, 0.88f);
            }
        }

        if (mode != ImpactMode.SAFE) {
            if (craterSession != null && index >= 0 && index < craterSession.perImpactPlans.size()) {
                String sid = craterSession.snapshot != null ? craterSession.snapshot.id() : null;
                applyPlannedChanges(world, sid, craterSession.perImpactPlans.get(index), craterSession.modifiedBlockKeys);
            } else {
                carveCraterWithSnapshot(world, epicenter, 10, 5, CraterShape.MIRV_CLUSTER, WarheadClass.MIRV, mode, initiator, 1.25);
            }
            applyRealisticBlastDamage(epicenter, 18.0, 44.0 * pScale, 1.65, true, false, false, mode, initiator);
        }

        // Tall smoke column + 6 ejected burning debris boulders
        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);
        List<FlungChunk> debris = spawnFlungDebris(world, epicenter, 6, fx, 1.15);
        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            tickFlungDebris(world, debris);
            if (tick[0] <= 90 && tick[0] % 3 == 0) {
                double riseY = (tick[0] / 90.0) * 22.0;
                world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.clone().add(0.0, riseY, 0.0), 5, 1.4, 0.9, 1.4, 0.04);
            }
            if (tick[0] >= 96) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    private void detonateMirvDirect(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale,
            WarheadProfile profile
    ) {
        World world = epicenter.getWorld();
        int count = Math.max(4, Math.min(24,
                profile != null && profile.submunitions() > 0 ? profile.submunitions() : plugin.getMirvSubmunitionCount()));
        int zoneRadius = Math.max(8, configuredRadius > 0 ? configuredRadius : WarheadClass.MIRV.defaultBlastRadius());
        List<Location> points = new ArrayList<>(count);
        double golden = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < count; i++) {
            double r = (i == 0) ? 0.0 : zoneRadius * Math.sqrt((double) i / (double) count);
            double theta = i * golden;
            int bx = (int) Math.floor(epicenter.getX() + Math.cos(theta) * r);
            int bz = (int) Math.floor(epicenter.getZ() + Math.sin(theta) * r);
            int by = world.isChunkLoaded(bx >> 4, bz >> 4)
                    ? Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(bx, bz)) + 1
                    : epicenter.getBlockY();
            points.add(new Location(world, bx + 0.5, by, bz + 0.5));
        }

        MirvCraterSession session = prepareMirvCraterSession(world, epicenter, points, mode, initiator);
        for (int i = 0; i < count; i++) {
            final int idx = i;
            Bukkit.getScheduler().runTaskLater(plugin, () ->
                    detonateMirvSubmunitionInternal(points.get(idx), mode, initiator, idx, count, session, pScale), i * 3L);
        }
    }

    // ─── 3. FAEB Vacuum (THERMOBARIC: aerosol expansion -> implosion -> searing fireball) ───

    private void detonateThermobaric(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(8, configuredRadius > 0 ? configuredRadius : WarheadClass.THERMOBARIC.defaultBlastRadius());

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        // Stage 1 (t=0): Dispersal pop and dense aerosol cloud release
        world.playSound(epicenter, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.MASTER, 1.8f, 0.52f);
        world.playSound(epicenter, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, 0.95f, 0.50f);

        Location cloudCenter = epicenter.clone().add(0.0, 5.0, 0.0);
        RocketModelRig.FxMeshHandle cloudMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, cloudCenter, RocketModelRig.FX_THERMO_CLOUD, Material.ORANGE_STAINED_GLASS, 2.4f, true, 9.0f, 2
        );
        fx.addMesh(cloudMesh);

        final RocketModelRig.FxMeshHandle[] shockRings = new RocketModelRig.FxMeshHandle[2];

        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];

            // Phase 1 (t=1..12): Aerosol expansion -> Phase 2 (t=13..24): Vacuum implosion
            if (t <= 24) {
                if (t == 13) {
                    world.playSound(epicenter, Sound.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.MASTER, 1.8f, 0.90f);
                }
                if (cloudMesh != null && cloudMesh.isAlive()) {
                    float cScale;
                    float spin;
                    if (t <= 12) {
                        float g = t / 12.0f;
                        cScale = 2.4f + 13.6f * (g * g * (3.0f - 2.0f * g));
                        spin = t * 0.07f;
                    } else {
                        float c = (t - 12) / 12.0f;
                        cScale = Math.max(3.2f, 16.0f - 12.8f * (c * c));
                        spin = t * 0.07f + c * c * 2.8f;
                    }
                    Quaternionf rot = new Quaternionf().rotateY(spin).rotateX(0.18f * (float) Math.sin(t * 0.14));
                    cloudMesh.updatePose(null, cScale, cScale * 0.88f, cScale, rot, 2);
                }

                boolean imploding = t > 12;
                double p = t / 24.0;
                double cloudR = imploding ? (radius * (1.12 - (t - 12) / 16.0)) : (4.5 + (t / 12.0) * radius);
                double dirSign = imploding ? -0.52 : 0.28;
                for (int i = 0; i < 32; i++) {
                    double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
                    double r = Math.max(1.5, cloudR * (0.35 + ThreadLocalRandom.current().nextDouble() * 0.65));
                    double y = epicenter.getY() + 0.5 + ThreadLocalRandom.current().nextDouble() * 7.5;
                    double px = epicenter.getX() + Math.cos(ang) * r;
                    double pz = epicenter.getZ() + Math.sin(ang) * r;
                    world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, px, y, pz, 0,
                            Math.cos(ang) * dirSign, imploding ? -0.05 : 0.05, Math.sin(ang) * dirSign, 1.0);
                    if (i % 3 == 0) {
                        world.spawnParticle(Particle.DUST, px, y, pz, 1, 0.25, 0.25, 0.25, 0.0,
                                (i % 2 == 0) ? DUST_AMBER : DUST_SMOKE);
                    }
                }
                // Vacuum pull strictly outside SAFE mode
                if (mode != ImpactMode.SAFE && imploding && t % 2 == 0) {
                    double pullR = radius + 12.0;
                    for (Entity e : world.getNearbyEntities(epicenter, pullR, pullR * 0.7, pullR)) {
                        if (!(e instanceof LivingEntity le) || !isAffectedByKineticForce(le, mode)) {
                            continue;
                        }
                        Vector toCenter = epicenter.toVector().add(new Vector(0.0, 1.4, 0.0)).subtract(le.getLocation().toVector());
                        double d = toCenter.length();
                        if (d > 1.8 && d <= pullR) {
                            Vector pull = toCenter.normalize().multiply(0.34 + p * 0.22);
                            pull.setY(Math.min(0.26, pull.getY() + 0.08));
                            le.setVelocity(le.getVelocity().multiply(0.45).add(pull));
                        }
                    }
                }
                return;
            }

            // Phase 3 (t=25): Blinding ignition of fuel-air cloud + twin shockwave rings
            if (t == 25) {
                RocketModelRig.spawnFlash(world, epicenter.getX(), epicenter.getY() + 3.0, epicenter.getZ(), 10, 3.2, 2.0, 3.2, false, FLASH_AMBER);
                world.spawnParticle(Particle.EXPLOSION_EMITTER, epicenter.clone().add(0.0, 2.0, 0.0), 14, 6.0, 3.2, 6.0, 0.0);
                world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, 2.0, 0.0), 180, 6.0, 3.5, 6.0, 0.55);
                world.spawnParticle(Particle.LAVA, epicenter.clone().add(0.0, 2.0, 0.0), 70, 5.5, 3.0, 5.5, 0.30);

                scheduleDelayedShockwaveArrival(fx, epicenter, radius * 1.2, 1.68f, 0.72, mode, true);

                shockRings[0] = RocketModelRig.FxMeshHandle.spawn(
                        plugin, epicenter.clone().add(0.0, 1.2, 0.0), RocketModelRig.FX_NUKE_SHOCKRING, Material.MAGMA_BLOCK, 3.0f, true, 9.0f, 3
                );
                shockRings[1] = RocketModelRig.FxMeshHandle.spawn(
                        plugin, epicenter.clone().add(0.0, 5.5, 0.0), RocketModelRig.FX_NUKE_SHOCKRING, Material.SHROOMLIGHT, 2.4f, true, 9.0f, 3
                );
                fx.addMesh(shockRings[0]);
                fx.addMesh(shockRings[1]);

                if (mode != ImpactMode.SAFE) {
                    carveCraterWithSnapshot(world, epicenter, radius, Math.max(8, (int) Math.round(radius * 0.36)),
                            CraterShape.SHALLOW_THERMAL, WarheadClass.THERMOBARIC, mode, initiator, 1.52);
                    applyRealisticBlastDamage(epicenter, Math.max(36.0, radius * 1.25), 68.0 * pScale, 2.2, true, false, false, mode, initiator);
                }
            }

            if (t >= 25 && t <= 92) {
                float p = (t - 25) / 67.0f;
                float fade = Math.max(0.06f, 1.0f - p * 0.90f);
                if (cloudMesh != null && cloudMesh.isAlive()) {
                    float eruptScale = Math.max(0.25f, (3.8f + 22.0f * (float) Math.sqrt(p)) * fade);
                    Location riseLoc = cloudCenter.clone().add(0.0, p * 12.0, 0.0);
                    cloudMesh.updatePose(riseLoc, eruptScale, eruptScale * 0.88f, eruptScale, new Quaternionf().rotateY(t * 0.08f), 2);
                }
                float rLow = 3.0f + p * (radius + 14.0f);
                float rHi = 2.4f + p * (radius + 8.0f);
                if (shockRings[0] != null && shockRings[0].isAlive()) {
                    shockRings[0].updatePose(epicenter.clone().add(0.0, 1.2 + p * 2.2, 0.0),
                            rLow, Math.max(0.18f, 2.4f * fade), rLow, new Quaternionf().rotateY(p * 1.2f), 3);
                }
                if (shockRings[1] != null && shockRings[1].isAlive()) {
                    shockRings[1].updatePose(epicenter.clone().add(0.0, 5.5 + p * 11.0, 0.0),
                            rHi, Math.max(0.18f, 1.9f * fade), rHi, new Quaternionf().rotateY(-p * 1.4f), 3);
                }
                if (t % 2 == 0) {
                    world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, 2.5 + p * 10.0, 0.0), 34, rHi * 0.45, 2.0, rHi * 0.45, 0.10);
                    world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.clone().add(0.0, 4.0 + p * 14.0, 0.0), 12, rHi * 0.35, 2.4, rHi * 0.35, 0.05);
                }
            }

            if (t >= 96) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 4. Hypersonic Spear (KINETIC: 100-block plasma beam, deep borehole, 40 boulders, seismic cracks) ───

    private void detonateKinetic(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(6, configuredRadius > 0 ? configuredRadius : WarheadClass.KINETIC.defaultBlastRadius());

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        RocketModelRig.spawnFlash(world, epicenter.getX(), epicenter.getY() + 2.5, epicenter.getZ(), 8, 1.6, 2.2, 1.6, false, FLASH_CYAN);
        for (int y = 0; y <= 96; y += 5) {
            world.spawnParticle(Particle.SONIC_BOOM, epicenter.clone().add(0.0, y, 0.0), 1, 0.0, 0.0, 0.0, 0.0);
        }

        scheduleDelayedShockwaveArrival(fx, epicenter, Math.max(24, radius * 2.2), 1.85f, 0.72, mode, true);
        fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) != null) {
                world.playSound(epicenter, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, 2.5f, 0.65f);
            }
        }, 2L));

        if (mode != ImpactMode.SAFE) {
            carveCraterWithSnapshot(world, epicenter, radius, 44,
                    CraterShape.DEEP_BOREHOLE, WarheadClass.KINETIC, mode, initiator, 1.0);
            applyRealisticBlastDamage(epicenter, 38.0, 95.0 * pScale, 1.95, false, false, false, mode, initiator);
        }

        // 100-block vertical plasma beam mesh (fx_kinetic_beam)
        Location beamCenter = epicenter.clone().add(0.0, 51.0, 0.0);
        RocketModelRig.FxMeshHandle beamMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, beamCenter, RocketModelRig.FX_KINETIC_BEAM, Material.SEA_LANTERN, 3.8f, true, 12.0f, 2
        );
        if (beamMesh != null) {
            beamMesh.updatePose(beamCenter, 4.2f, 34.0f, 4.2f, IDENTITY, 1);
            fx.addMesh(beamMesh);
        }
        RocketModelRig.FxMeshHandle impactCollar = RocketModelRig.FxMeshHandle.spawn(
                plugin, epicenter.clone().add(0.0, 0.85, 0.0), RocketModelRig.FX_NUKE_SHOCKRING, Material.LIGHT_BLUE_STAINED_GLASS, 2.2f, true, 9.0f, 2
        );
        fx.addMesh(impactCollar);

        // 40 stone/magma boulders erupting vertically
        List<FlungChunk> rockShards = spawnFlungDebris(world, epicenter, 40, fx, 1.55);
        BlockData crackData = Material.COBBLED_DEEPSLATE.createBlockData();

        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];
            tickFlungDebris(world, rockShards);

            // 12 radial seismic ground cracks + collar expansion (t=1..34)
            if (t <= 34) {
                float rp = t / 34.0f;
                if (impactCollar != null && impactCollar.isAlive()) {
                    float rs = 2.2f + rp * 22.0f;
                    impactCollar.updatePose(null, rs, Math.max(0.14f, 1.8f * (1.0f - rp * 0.8f)), rs, new Quaternionf().rotateY(rp * 1.6f), 2);
                }
                double dist = 2.0 + t * 1.15;
                for (int ray = 0; ray < 12; ray++) {
                    double ang = (Math.PI * 2.0 * ray) / 12.0;
                    double rx = epicenter.getX() + Math.cos(ang) * dist;
                    double rz = epicenter.getZ() + Math.sin(ang) * dist;
                    int rbx = (int) Math.floor(rx);
                    int rbz = (int) Math.floor(rz);
                    if (!world.isChunkLoaded(rbx >> 4, rbz >> 4)) {
                        continue;
                    }
                    int ry = world.getHighestBlockYAt(rbx, rbz);
                    Location crackLoc = new Location(world, rx, ry + 1.05, rz);
                    world.spawnParticle(Particle.BLOCK, crackLoc, 7, 0.3, 0.18, 0.3, 0.18, crackData);
                    world.spawnParticle(Particle.ELECTRIC_SPARK, crackLoc, 4, 0.2, 0.3, 0.2, 0.10);
                    world.spawnParticle(Particle.DUST, crackLoc, 2, 0.2, 0.18, 0.2, 0.0, DUST_CYAN);
                }
            } else if (t == 35 && impactCollar != null) {
                impactCollar.remove();
            }

            // Beam spin, narrow, and fade over 4.4s (88 ticks)
            if (t <= 88 && beamMesh != null && beamMesh.isAlive()) {
                float fade = Math.max(0.05f, 1.0f - (t / 88.0f));
                float width = 4.2f * fade;
                beamMesh.updatePose(null, width, 34.0f, width, new Quaternionf().rotateY(t * 0.20f), 2);
            }

            if (t >= 92) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 5. Singularity (SINGULARITY: 3.5s zero-G accretion vortex -> 0.5s collapse -> Hawking burst) ───

    private void detonateSingularity(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(8, configuredRadius > 0 ? configuredRadius : WarheadClass.SINGULARITY.defaultBlastRadius());
        Location coreLoc = epicenter.clone().add(0.0, 9.0, 0.0);

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        world.playSound(coreLoc, Sound.BLOCK_END_PORTAL_SPAWN, SoundCategory.MASTER, 1.8f, 0.58f);
        world.playSound(coreLoc, Sound.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.MASTER, 1.7f, 0.50f);
        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playDeepRumble(coreLoc, 190.0, 0.65f);
        }

        RocketModelRig.FxMeshHandle diskMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, coreLoc, RocketModelRig.FX_SINGULARITY_DISK, Material.OBSIDIAN, 2.2f, true, 10.0f, 2
        );
        fx.addMesh(diskMesh);

        Quaternionf diskTilt = new Quaternionf().rotateX((float) Math.toRadians(24.0)).rotateZ((float) Math.toRadians(-16.0));
        final int collapseStartTick = 70; // 3.5s accretion vortex
        final int burstTick = 80;         // 0.5s vacuum collapse silence -> Hawking burst at t=80
        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];

            if (t < burstTick) {
                float scale;
                float spin;
                if (t <= 22) {
                    float grow = t / 22.0f;
                    scale = 2.2f + 16.8f * (grow * grow * (3.0f - 2.0f * grow));
                    spin = t * 0.16f;
                } else if (t <= collapseStartTick) {
                    scale = 19.0f + (float) Math.sin(t * 0.25) * 0.65f;
                    spin = t * 0.16f;
                } else {
                    float collapse = (t - collapseStartTick) / (float) (burstTick - collapseStartTick);
                    scale = Math.max(0.20f, 19.0f * (1.0f - collapse * collapse));
                    spin = t * 0.16f + collapse * collapse * 6.0f;
                }
                if (diskMesh != null && diskMesh.isAlive()) {
                    diskMesh.updatePose(null, scale, new Quaternionf(diskTilt).rotateY(spin));
                }

                if (t % 2 == 0) {
                    double spread = t <= collapseStartTick ? 11.5 : Math.max(0.5, 11.5 * (1.0 - (t - collapseStartTick) / 10.0));
                    world.spawnParticle(Particle.REVERSE_PORTAL, coreLoc, 40, spread, spread * 0.55, spread, 0.18);
                    world.spawnParticle(Particle.END_ROD, coreLoc, 16, spread * 1.15, spread * 0.45, spread * 1.15, 0.03);
                    world.spawnParticle(Particle.DUST, coreLoc, 18, spread, spread * 0.35, spread, 0.0, (t % 4 == 0) ? DUST_CYAN : DUST_VIOLET);
                }

                // Zero-G orbital vortex capture strictly outside SAFE mode
                if (mode != ImpactMode.SAFE) {
                    Set<UUID> stillNear = new HashSet<>();
                    double pullR = Math.min(34.0, radius + 6.0);
                    for (Entity e : world.getNearbyEntities(coreLoc, pullR, pullR, pullR)) {
                        if (!(e instanceof LivingEntity le) || !isAffectedByKineticForce(le, mode)) {
                            continue;
                        }
                        if (le instanceof Player p) {
                            UUID pid = p.getUniqueId();
                            stillNear.add(pid);
                            if (fx.localGravityPlayers.add(pid)) {
                                applySingularityModifiers(p);
                            }
                            p.setFallDistance(0.0f);
                        }
                        Vector toCore = coreLoc.toVector().subtract(le.getLocation().toVector());
                        double dist = toCore.length();
                        if (dist > 0.5) {
                            Vector radial = toCore.clone().normalize();
                            Vector tangent = new Vector(-radial.getZ(), 0.0, radial.getX());
                            if (tangent.lengthSquared() < 1.0e-6) {
                                tangent = new Vector(1.0, 0.0, 0.0);
                            } else {
                                tangent.normalize();
                            }
                            tangent.multiply(t <= collapseStartTick ? 0.38 : 0.15);
                            double radialPull = t > collapseStartTick ? 0.38 : ((dist > 6.5) ? 0.28 : -0.10);
                            Vector desired = radial.multiply(radialPull).add(tangent);
                            desired.setY(Math.max(-0.28, Math.min(0.42, (coreLoc.getY() - le.getLocation().getY()) * 0.11)));
                            Vector nextVel = le.getVelocity().multiply(0.55).add(desired.multiply(0.58));
                            if (Double.isFinite(nextVel.getX()) && Double.isFinite(nextVel.getY()) && Double.isFinite(nextVel.getZ())) {
                                le.setVelocity(nextVel);
                            }
                        }
                    }
                    for (UUID oldPid : new ArrayList<>(fx.localGravityPlayers)) {
                        if (!stillNear.contains(oldPid)) {
                            fx.localGravityPlayers.remove(oldPid);
                            removeSingularityModifiers(oldPid, true);
                        }
                    }
                }
                return;
            }

            // t == 80: Violet Hawking burst + deep spherical crater scoop
            if (t == burstTick) {
                RocketModelRig.spawnFlash(world, coreLoc.getX(), coreLoc.getY(), coreLoc.getZ(), 10, 2.4, 2.4, 2.4, false, FLASH_VIOLET);
                RocketModelRig.spawnFlash(world, coreLoc.getX(), coreLoc.getY(), coreLoc.getZ(), 6, 1.8, 1.8, 1.8, false, FLASH_CYAN);
                world.spawnParticle(Particle.EXPLOSION_EMITTER, coreLoc, 8, 3.8, 3.8, 3.8, 0.0);
                world.spawnParticle(Particle.END_ROD, coreLoc, 150, 4.5, 4.5, 4.5, 0.65);
                world.spawnParticle(Particle.PORTAL, coreLoc, 160, 5.0, 5.0, 5.0, 0.95);
                if (plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playStage(coreLoc, 210.0);
                }
                scheduleDelayedShockwaveArrival(fx, coreLoc, radius * 1.2, 1.72f, 0.68, mode, true);

                if (diskMesh != null) {
                    diskMesh.remove();
                }
                for (UUID pid : new ArrayList<>(fx.localGravityPlayers)) {
                    removeSingularityModifiers(pid, true);
                }
                fx.localGravityPlayers.clear();

                if (mode != ImpactMode.SAFE) {
                    double flingR = Math.min(34.0, radius + 6.0);
                    for (Entity e : world.getNearbyEntities(coreLoc, flingR, flingR, flingR)) {
                        if (!(e instanceof LivingEntity le) || !isAffectedByKineticForce(le, mode)) {
                            continue;
                        }
                        Vector out = le.getLocation().toVector().subtract(coreLoc.toVector());
                        if (out.lengthSquared() < 0.05) {
                            out = new Vector(1.0, 0.4, 0.0);
                        }
                        out.normalize().multiply(1.18).setY(0.68);
                        le.setVelocity(out);
                        le.setFallDistance(0.0f);
                        if (le instanceof Player p && plugin.getFlightEngine() != null) {
                            plugin.getFlightEngine().grantFallImmunity(p.getUniqueId(), 6_500L);
                        }
                    }

                    carveCraterWithSnapshot(world, epicenter, Math.max(8, radius - 4), Math.max(8, (int) Math.round(radius * 0.58)),
                            CraterShape.SPHERICAL_SCOOP, WarheadClass.SINGULARITY, mode, initiator, 1.0);
                    applyRealisticBlastDamage(coreLoc, Math.max(34.0, radius * 1.15), 78.0 * pScale, 1.7, false, false, false, mode, initiator);
                }
            }

            if (t >= burstTick + 45) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 6. Supernova (SUPERNOVA — ALWAYS SAFE: 4-stage firework cascade + 3D ringed planet) ───

    private void detonateSupernova(Location epicenter) {
        World world = epicenter.getWorld();
        Location skyCenter = epicenter.clone().add(0.0, 24.0, 0.0);

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        // 4 synchronized festival firework cascades
        int[] stageDelays = {0, 20, 42, 65};
        Color[] stageColors = {COLOR_GOLD, COLOR_AMBER, COLOR_CYAN, COLOR_MINT};
        for (int s = 0; s < stageDelays.length; s++) {
            final int stageIdx = s;
            fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (Bukkit.getWorld(world.getUID()) == null) {
                    return;
                }
                double ringR = 6.0 + stageIdx * 4.5;
                int bursts = 6 + stageIdx * 2;
                Color primary = stageColors[stageIdx];
                Color fade = stageColors[(stageIdx + 1) % stageColors.length];
                for (int i = 0; i < bursts; i++) {
                    double ang = (Math.PI * 2.0 * i) / bursts + stageIdx * 0.35;
                    Location fwLoc = skyCenter.clone().add(
                            Math.cos(ang) * ringR,
                            (i % 2 == 0 ? 4.0 : -3.0) + stageIdx * 1.5,
                            Math.sin(ang) * ringR
                    );
                    spawnHarmlessFirework(world, fwLoc, primary, fade,
                            stageIdx == 3 ? FireworkEffect.Type.STAR : FireworkEffect.Type.BALL_LARGE);
                }
                world.playSound(skyCenter, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1.8f, 1.15f + stageIdx * 0.15f);
            }, stageDelays[s]));
        }

        // Giant spinning 3D ringed planet mesh in the sky (scale 2.0 -> 14.0)
        RocketModelRig.FxMeshHandle saturnMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, skyCenter, RocketModelRig.FX_SUPERNOVA_SATURN, Material.GOLD_BLOCK, 2.0f, true, 7.0f, 3
        );
        fx.addMesh(saturnMesh);

        Quaternionf saturnTilt = new Quaternionf().rotateX((float) Math.toRadians(26.0)).rotateZ((float) Math.toRadians(15.0));
        final int totalTicks = 200; // 10 seconds of celestial glow
        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];

            float rawGrow = Math.min(1.0f, t / 28.0f);
            float grow = rawGrow * rawGrow * (3.0f - 2.0f * rawGrow);
            float fade = t > 165 ? Math.max(0.04f, 1.0f - (t - 165) / 35.0f) : 1.0f;
            float scale = (2.0f + 12.0f * grow) * fade;
            float spin = t * 0.045f;

            if (saturnMesh != null && saturnMesh.isAlive() && (t % 2 == 1 || t >= 165)) {
                saturnMesh.updatePose(null, scale, new Quaternionf(saturnTilt).rotateY(spin));
            }

            // Cascading rain of golden sparks
            if (t % 2 == 0 && t < 185) {
                world.spawnParticle(Particle.END_ROD, skyCenter.clone().add(0.0, -4.0, 0.0), 18, 12.0, 8.0, 12.0, 0.03);
                world.spawnParticle(Particle.WAX_ON, skyCenter.clone().add(0.0, -8.0, 0.0), 20, 14.0, 10.0, 14.0, 0.05);
                if (t % 6 == 0) {
                    world.spawnParticle(Particle.FIREWORK, skyCenter, 14, 10.0, 3.0, 10.0, 0.09);
                }
            }

            if (t >= totalTicks) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 7. EMP Eclipse (EMP: Y+26 pulse, 14 3D lightning arcs, shield/elytra disable, 7s static) ───

    private void detonateEmp(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(10, configuredRadius > 0 ? configuredRadius : WarheadClass.EMP.defaultBlastRadius());
        Location airburst = epicenter.clone().add(0.0, 26.0, 0.0);

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playEmpBlast(airburst, 290.0);
        }
        scheduleDelayedShockwaveArrival(fx, airburst, radius, 1.15f, 0.28, mode, false);
        RocketModelRig.spawnFlash(world, airburst.getX(), airburst.getY(), airburst.getZ(), 10, 3.0, 2.0, 3.0, false, FLASH_CYAN);
        world.spawnParticle(Particle.ELECTRIC_SPARK, airburst, 180, 4.5, 3.5, 4.5, 0.65);
        world.spawnParticle(Particle.WAX_ON, airburst, 60, 3.5, 2.5, 3.5, 0.30);

        // Jam launch pad countdowns inside EMP radius outside SAFE mode
        if (mode != ImpactMode.SAFE && plugin.getLaunchPadManager() != null) {
            plugin.getLaunchPadManager().jamCountdownsInRadius(epicenter, radius + 12.0, initiator);
        }

        // Electromagnetic shield/elytra disruption & debuffs strictly outside SAFE mode
        double entityRad = Math.max(46.0, radius * 1.25);
        double entityRadSq = entityRad * entityRad;
        for (Entity entity : world.getNearbyEntities(epicenter, entityRad, entityRad, entityRad)) {
            if (!(entity instanceof LivingEntity le) || le.isDead() || isEntityInvulnerable(le)) {
                continue;
            }
            if (le.getLocation().distanceSquared(epicenter) > entityRadSq) {
                continue;
            }
            if (le instanceof Player p) {
                if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (isPlayerRegionProtected(p)) {
                    continue;
                }
                if (mode != ImpactMode.SAFE) {
                    p.setCooldown(Material.SHIELD, 140);
                    if (p.isGliding()) {
                        p.setGliding(false);
                        p.setCooldown(Material.ELYTRA, 120);
                        if (plugin.getFlightEngine() != null) {
                            plugin.getFlightEngine().grantFallImmunity(p.getUniqueId(), 6_000L);
                        }
                    }
                }
            }
            if (mode != ImpactMode.SAFE) {
                le.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 120, 0, true, false, true));
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 120, 1, true, false, true));
                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 110, 0, true, false, true));
            }
            world.spawnParticle(Particle.ELECTRIC_SPARK, le.getLocation().add(0.0, 1.0, 0.0), 22, 0.45, 0.65, 0.45, 0.14);
        }
        if (mode != ImpactMode.SAFE) {
            applyRealisticBlastDamage(airburst, Math.max(38.0, radius * 1.05), 16.0 * pScale, 0.45, false, false, false, mode, initiator);
            extinguishEmpBlocksWithSnapshot(world, epicenter, radius, mode, initiator);
        }

        // Collect nearby redstone/copper/iron blocks for ground arcing sparks
        List<Location> conductiveBlocks = collectEmpConductiveSparks(world, epicenter, Math.min(22, radius));

        // 2 EMP torus meshes + 14 cascading 3D lightning arcs (7 seconds)
        RocketModelRig.FxMeshHandle outerTorus = RocketModelRig.FxMeshHandle.spawn(
                plugin, airburst, RocketModelRig.FX_EMP_TORUS, Material.SEA_LANTERN, 3.0f, true, 10.0f, 3
        );
        RocketModelRig.FxMeshHandle innerCoil = RocketModelRig.FxMeshHandle.spawn(
                plugin, airburst, RocketModelRig.FX_EMP_TORUS, Material.WAXED_COPPER_BLOCK, 2.2f, true, 9.0f, 2
        );
        fx.addMesh(outerTorus);
        fx.addMesh(innerCoil);

        List<RocketModelRig.FxMeshHandle> empArcs = new ArrayList<>(14);
        for (int i = 0; i < 14; i++) {
            RocketModelRig.FxMeshHandle arc = RocketModelRig.FxMeshHandle.spawn(
                    plugin, airburst, RocketModelRig.FX_EMP_ARC, Material.CYAN_STAINED_GLASS, 1.2f, true, 9.5f, 1
            );
            if (arc != null) {
                fx.addMesh(arc);
                empArcs.add(arc);
            }
        }

        float maxTorusScale = Math.max(26.0f, Math.min(36.0f, radius * 1.10f));
        double glitchRadSq = (radius * 1.8) * (radius * 1.8);
        final int durationTicks = 140; // 7 seconds of interference & arcs
        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];

            float waveP = Math.min(1.0f, t / (float) (durationTicks - 6));
            float waveFade = t > (durationTicks - 28) ? Math.max(0.05f, 1.0f - (t - (durationTicks - 28)) / 28.0f) : 1.0f;
            float torusScale = 3.0f + waveP * (maxTorusScale - 3.0f);
            float torusYScale = Math.max(0.25f, (2.4f + waveP * 2.8f) * waveFade);
            double waveY = airburst.getY() - waveP * 11.0;

            if (outerTorus != null && outerTorus.isAlive()) {
                outerTorus.updatePose(new Location(world, airburst.getX(), waveY, airburst.getZ()),
                        torusScale, torusYScale, torusScale, new Quaternionf().rotateY(t * 0.085f), 3);
            }
            if (innerCoil != null && innerCoil.isAlive()) {
                float coilScale = (float) ((2.2 + Math.sin(waveP * Math.PI) * 7.8) * waveFade);
                Quaternionf coilRot = new Quaternionf().rotateX(0.55f + t * 0.12f).rotateY(-t * 0.18f);
                innerCoil.updatePose(null, Math.max(0.18f, coilScale), coilRot);
            }

            // 7-second bilingual radio static in ActionBar of nearby players
            if (t <= durationTicks && t % 4 == 1) {
                double remSec = Math.max(0.1, (durationTicks - t) / 20.0);
                boolean alt = ((t / 4) % 2 == 0);
                String leftBar = alt ? "░▒▓ " : "▒▓░ ";
                String rightBar = alt ? " ▓▒░" : " ░▓▒";
                Component staticBarEn = Component.text(leftBar, ChatUi.MUTED)
                        .append(Component.text("EMP Interference ", ChatUi.CYAN))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text("Signal Lost ", ChatUi.SAND))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(String.format(Locale.US, "%.1fs", remSec), ChatUi.GOLD))
                        .append(Component.text(rightBar, ChatUi.MUTED));
                Component staticBarRu = Component.text(leftBar, ChatUi.MUTED)
                        .append(Component.text("Помехи ЭМИ ", ChatUi.CYAN))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text("Потеря связи ", ChatUi.SAND))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(String.format(Locale.US, "%.1f с", remSec), ChatUi.GOLD))
                        .append(Component.text(rightBar, ChatUi.MUTED));
                for (Player viewer : world.getPlayers()) {
                    if (viewer.getLocation().distanceSquared(epicenter) <= glitchRadSq) {
                        viewer.sendActionBar(plugin.getMessageService().isRussian(viewer) ? staticBarRu : staticBarEn);
                    }
                }
            }

            // Arcing sparks from conductive redstone/copper/iron blocks
            if (!conductiveBlocks.isEmpty() && t <= durationTicks - 4 && t % 4 == 0) {
                int sparks = Math.min(12, conductiveBlocks.size());
                int offset = (t / 4) * 5;
                for (int i = 0; i < sparks; i++) {
                    Location cLoc = conductiveBlocks.get((offset + i) % conductiveBlocks.size());
                    world.spawnParticle(Particle.ELECTRIC_SPARK, cLoc, 6, 0.35, 0.35, 0.35, 0.12);
                    if (i % 3 == 0) {
                        world.spawnParticle(Particle.DUST, cLoc, 2, 0.25, 0.25, 0.25, 0.0, DUST_CYAN);
                    }
                }
            }

            // 14 cascading 3D lightning arcs (ground -> torus) + thunder rolls
            if (t <= durationTicks && (t == 1 || t % 5 == 0)) {
                double topR = Math.min(16.0, 3.2 + waveP * 11.5);
                float arcFade = t > (durationTicks - 22) ? Math.max(0.18f, 1.0f - (t - (durationTicks - 22)) / 22.0f) : 1.0f;
                if (t == 25 || t == 65 || t == 105) {
                    world.playSound(epicenter, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, 1.6f, 0.95f);
                }
                for (int i = 0; i < empArcs.size(); i++) {
                    RocketModelRig.FxMeshHandle arc = empArcs.get(i);
                    if (!arc.isAlive()) {
                        continue;
                    }
                    double baseAng = (Math.PI * 2.0 * i) / empArcs.size() + (t / 5) * 0.36;
                    double angJitter = ThreadLocalRandom.current().nextDouble(-0.20, 0.20);
                    double ang = baseAng + angJitter;
                    double groundR = Math.max(5.5, radius * (0.38 + (i % 4) * 0.19) + ThreadLocalRandom.current().nextDouble(-2.0, 2.0));

                    double ax = airburst.getX() + Math.cos(ang) * topR;
                    double ay = waveY - 0.5;
                    double az = airburst.getZ() + Math.sin(ang) * topR;

                    double bx = epicenter.getX() + Math.cos(ang + 0.10) * groundR;
                    double bz = epicenter.getZ() + Math.sin(ang + 0.10) * groundR;
                    double by = epicenter.getY();
                    int gbx = (int) Math.floor(bx);
                    int gbz = (int) Math.floor(bz);
                    if (world.isChunkLoaded(gbx >> 4, gbz >> 4)) {
                        by = Math.max(epicenter.getY() - 8.0, Math.min(epicenter.getY() + 10.0, world.getHighestBlockYAt(gbx, gbz) + 1.0));
                    }

                    Vector3f upVec = new Vector3f((float) (ax - bx), (float) (ay - by), (float) (az - bz));
                    float len = Math.max(4.0f, upVec.length());
                    Location mid = new Location(world, (ax + bx) * 0.5, (ay + by) * 0.5, (az + bz) * 0.5);
                    float roll = (float) (ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0);
                    Quaternionf rot = RocketModelRig.orientationFromDirection(upVec, roll);
                    float thickness = (2.35f + (float) ThreadLocalRandom.current().nextDouble() * 0.75f) * arcFade;
                    arc.updatePose(mid, thickness, len / 3.0f, thickness, rot, 1);

                    if (i % 2 == 0) {
                        world.spawnParticle(Particle.ELECTRIC_SPARK, bx, by + 0.4, bz, 8, 0.5, 0.4, 0.5, 0.14);
                        world.spawnParticle(Particle.DUST, bx, by + 0.5, bz, 4, 0.4, 0.3, 0.4, 0.0, DUST_CYAN);
                    }
                }
                world.spawnParticle(Particle.ELECTRIC_SPARK, epicenter.clone().add(0.0, 3.0, 0.0),
                        30, radius * 0.65, 3.0, radius * 0.65, 0.18);
            }

            if (t >= durationTicks + 4) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    private void extinguishEmpBlocksWithSnapshot(World world, Location center, int radius, ImpactMode mode, Player initiator) {
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minAllowedY = world.getMinHeight() + 4;
        int maxAllowedY = world.getMaxHeight() - 2;
        boolean checkRegion = isRegionBlockCheckActive();
        boolean adminDestroy = initiator != null && plugin.isAdmin(initiator) && mode == ImpactMode.DESTROY;

        Map<Long, SavedBlockState> originals = new LinkedHashMap<>();
        List<Block> toExtinguish = new ArrayList<>();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                int bx = cx + dx;
                int bz = cz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                for (int dy = -5; dy <= 10; dy++) {
                    int by = cy + dy;
                    if (by < minAllowedY || by > maxAllowedY) {
                        continue;
                    }
                    Block b = world.getBlockAt(bx, by, bz);
                    if (PROTECTED_MATERIALS.contains(b.getType())) {
                        continue;
                    }
                    if (!(b.getBlockData() instanceof Lightable lightable) || !lightable.isLit()) {
                        continue;
                    }
                    if (plugin.getDataStore().findPadAtBlock(world.getName(), bx, by, bz) != null) {
                        continue;
                    }

                    BlockState st = b.getState(false);
                    if (st instanceof InventoryHolder) {
                        continue;
                    }
                    if (st instanceof TileState) {
                        if (!(st instanceof Campfire cf) || !isEmptyCampfire(cf)) {
                            continue;
                        }
                    }
                    if (checkRegion && !plugin.getRegionProtectionAdapter().canModifyBlock(world, bx, by, bz, initiator, adminDestroy)) {
                        continue;
                    }
                    long key = packBlockKey(bx, by, bz);
                    originals.computeIfAbsent(key, k -> new SavedBlockState(bx, by, bz, b.getBlockData().getAsString()));
                    toExtinguish.add(b);
                }
            }
        }

        if (originals.isEmpty()) {
            return;
        }
        String initiatorName = initiator != null ? initiator.getName() : "Server";
        long delaySec = mode == ImpactMode.ROLLBACK ? plugin.getRollbackDelaySeconds() : 0L;
        CraterSnapshot snap = registerAndAdoptSnapshot(
                world, cx, cy, cz, WarheadClass.EMP, mode, initiatorName, delaySec, originals
        );

        String worldName = world.getName();
        for (Block b : toExtinguish) {
            if (!isBlockOwnedBy(worldName, packBlockKey(b.getX(), b.getY(), b.getZ()), snap.id())) {
                continue;
            }
            if (b.getBlockData() instanceof Lightable lightable && lightable.isLit()) {
                lightable.setLit(false);
                b.setBlockData(lightable, false);
            }
        }
    }

    private static boolean isEmptyCampfire(Campfire cf) {
        int size = cf.getSize();
        for (int i = 0; i < size; i++) {
            if (cf.getItem(i) != null && !cf.getItem(i).getType().isAir()) {
                return false;
            }
        }
        return true;
    }

    // ─── 8. Cryo Absolute Zero (CRYO: 1.4s creeping freeze wave, 7 26-block 3D spires, 42 HP) ───

    private void detonateCryo(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(8, configuredRadius > 0 ? configuredRadius : WarheadClass.CRYO.defaultBlastRadius());

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playCryoFreeze(epicenter, 280.0);
        }
        scheduleDelayedShockwaveArrival(fx, epicenter, radius, 1.15f, 0.38, mode, false);
        RocketModelRig.spawnFlash(world, epicenter.getX(), epicenter.getY() + 2.0, epicenter.getZ(), 6, 2.0, 1.2, 2.0, false, FLASH_CYAN);
        world.spawnParticle(Particle.SNOWFLAKE, epicenter.clone().add(0.0, 2.0, 0.0), 220, 5.5, 2.5, 5.5, 0.30);
        world.spawnParticle(Particle.CLOUD, epicenter.clone().add(0.0, 0.8, 0.0), 90, 5.0, 0.8, 5.0, 0.22);

        // Deep hypothermia (220 ticks) and cryo blast damage strictly outside SAFE mode
        double entityRad = Math.max(58.0, radius * 1.45);
        double entityRadSq = entityRad * entityRad;
        for (Entity entity : world.getNearbyEntities(epicenter, entityRad, entityRad, entityRad)) {
            if (!(entity instanceof LivingEntity le) || le.isDead() || isEntityInvulnerable(le)) {
                continue;
            }
            if (le.getLocation().distanceSquared(epicenter) > entityRadSq) {
                continue;
            }
            if (le instanceof Player p) {
                if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (isPlayerRegionProtected(p)) {
                    continue;
                }
            }
            if (mode != ImpactMode.SAFE) {
                le.setFreezeTicks(Math.max(le.getFreezeTicks(), 220));
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 130, 1, true, false, true));
            }
            world.spawnParticle(Particle.SNOWFLAKE, le.getLocation().add(0.0, 1.0, 0.0), 14, 0.45, 0.55, 0.45, 0.05);
        }
        if (mode != ImpactMode.SAFE) {
            applyRealisticBlastDamage(epicenter, Math.max(30.0, radius * 0.95), 42.0 * pScale, 0.95, false, false, false, mode, initiator);
        }

        // Crash-safe snapshot at t=0 + 14 concentric creeping freeze rings over 1.4s (28 ticks)
        final int frostRingCount = 14;
        final FrostRingPlan frostPlan = (mode != ImpactMode.SAFE)
                ? prepareCreepingFrostRingsWithSnapshot(world, epicenter, radius, frostRingCount, mode, initiator)
                : null;
        final List<List<PlannedBlockChange>> frostRings = frostPlan != null ? frostPlan.rings() : List.of();
        final String frostSnapshotId = frostPlan != null ? frostPlan.snapshotId() : null;

        // 7 towering (up to 26 blocks) erupting 3D ice spires for 14 seconds (280 ticks)
        record CryoSpireSpec(RocketModelRig.FxMeshHandle mesh, float ox, float oz, float maxW, float maxH, Quaternionf tilt, int startTick) {}
        List<CryoSpireSpec> spires = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            float ox;
            float oz;
            float maxW;
            float maxH;
            Quaternionf tilt;
            int startTick;
            if (i == 0) {
                ox = 0.0f;
                oz = 0.0f;
                maxW = 6.2f;
                maxH = 13.5f;
                tilt = new Quaternionf().rotateY(0.35f).rotateZ(0.06f);
                startTick = 1;
            } else {
                double ang = ((Math.PI * 2.0) * (i - 1)) / 6.0 + (i % 2 == 0 ? 0.18 : -0.14);
                double r = 6.8 + (i % 3) * 3.8;
                ox = (float) (Math.cos(ang) * r);
                oz = (float) (Math.sin(ang) * r);
                maxW = 4.2f + (i % 2) * 1.1f;
                maxH = 8.4f + ((i + 1) % 3) * 1.6f;
                float lean = 0.28f + (i % 3) * 0.09f;
                tilt = new Quaternionf().rotateY((float) -ang).rotateZ(-lean);
                startTick = Math.max(4, Math.min(24, (int) Math.round((r / Math.max(1.0, radius)) * 26.0)));
            }
            Vector3f baseShift = new Vector3f(0.0f, 0.5f * 0.22f, 0.0f).rotate(tilt);
            Location startAnchor = epicenter.clone().add(ox + baseShift.x, -0.15 + baseShift.y, oz + baseShift.z);
            RocketModelRig.FxMeshHandle spire = RocketModelRig.FxMeshHandle.spawn(
                    plugin, startAnchor, RocketModelRig.FX_CRYO_SPIRE, Material.BLUE_ICE, 0.22f, true, 9.0f, 4
            );
            if (spire != null) {
                fx.addMesh(spire);
                spires.add(new CryoSpireSpec(spire, ox, oz, maxW, maxH, tilt, startTick));
            }
        }

        final int totalTicks = 280; // 14 seconds
        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];

            // Creeping frost wave ring by ring over 1.4s (t=2, 4, ..., 28)
            if (t <= frostRingCount * 2 && t % 2 == 0) {
                int ringIdx = (t / 2) - 1;
                if (ringIdx >= 0 && ringIdx < frostRings.size()) {
                    applyPlannedChangesLoadedOnly(world, frostSnapshotId, frostRings.get(ringIdx));
                }
                double ringR = Math.max(1.8, ((ringIdx + 1) / (double) frostRingCount) * radius);
                int fogPts = Math.max(18, Math.min(48, (int) Math.round(ringR * 1.8)));
                for (int i = 0; i < fogPts; i++) {
                    double ang = (Math.PI * 2.0 * i) / fogPts;
                    double rx = epicenter.getX() + Math.cos(ang) * ringR;
                    double rz = epicenter.getZ() + Math.sin(ang) * ringR;
                    world.spawnParticle(Particle.CLOUD, rx, epicenter.getY() + 0.55, rz,
                            0, Math.cos(ang) * 0.12, 0.03, Math.sin(ang) * 0.12, 1.0);
                    if (i % 2 == 0) {
                        world.spawnParticle(Particle.SNOWFLAKE, rx, epicenter.getY() + 1.0, rz,
                                2, 0.4, 0.35, 0.4, 0.04);
                    }
                }
                if (ringIdx % 3 == 0) {
                    world.playSound(epicenter, Sound.BLOCK_GLASS_PLACE, SoundCategory.BLOCKS, 1.3f, 1.30f + ringIdx * 0.03f);
                }
            }

            if ((t <= 44 && (t % 2 == 1 || t == 44)) || (t >= 248 && t % 3 == 0)) {
                float fade = t > 248 ? Math.max(0.05f, 1.0f - (t - 248) / 32.0f) : 1.0f;
                for (CryoSpireSpec s : spires) {
                    if (!s.mesh.isAlive()) {
                        continue;
                    }
                    float local = Math.max(0.0f, Math.min(1.0f, (t - s.startTick) / 16.0f));
                    float grow = local * local * (3.0f - 2.0f * local);
                    float k = Math.max(0.05f, grow * fade);
                    float sy = Math.max(0.20f, s.maxH * k);
                    float sw = Math.max(0.25f, s.maxW * (0.2f + 0.8f * k));
                    Vector3f baseShift = new Vector3f(0.0f, 0.5f * sy, 0.0f).rotate(s.tilt);
                    Location anchor = epicenter.clone().add(s.ox + baseShift.x, -0.15 + baseShift.y, s.oz + baseShift.z);
                    s.mesh.updatePose(anchor, sw, sy, sw, s.tilt, 4);
                }
            }

            if (t % 2 == 0 && t < 268) {
                double swirlAngle = t * 0.18;
                for (int arm = 0; arm < 3; arm++) {
                    double a = swirlAngle + arm * (Math.PI * 2.0 / 3.0);
                    double r = (radius * 0.78) * ((t % 30) / 30.0 + 0.15);
                    Location pt = epicenter.clone().add(Math.cos(a) * r, 1.0 + (t % 24) * 0.30, Math.sin(a) * r);
                    world.spawnParticle(Particle.SNOWFLAKE, pt, 5, 0.8, 0.5, 0.8, 0.05);
                }
                if (t % 6 == 0) {
                    world.spawnParticle(Particle.CLOUD, epicenter.clone().add(0.0, 0.75, 0.0),
                            18, radius * 0.65, 0.35, radius * 0.65, 0.02);
                }
                world.spawnParticle(Particle.WHITE_ASH, epicenter.clone().add(0.0, 6.0, 0.0),
                        30, radius * 0.85, 4.5, radius * 0.85, 0.03);
            }

            if (t >= totalTicks) {
                world.playSound(epicenter, Sound.BLOCK_GLASS_BREAK, SoundCategory.BLOCKS, 1.5f, 1.20f);
                world.playSound(epicenter, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, SoundCategory.BLOCKS, 1.6f, 1.10f);
                world.spawnParticle(Particle.SNOWFLAKE, epicenter.clone().add(0.0, 2.5, 0.0), 100, radius * 0.6, 2.5, radius * 0.6, 0.14);
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 9. Caliber Cruise Missile (CRUISE: precision HE warhead + shrapnel) ───

    private void detonateCruise(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(6, configuredRadius > 0 ? configuredRadius : WarheadClass.CRUISE.defaultBlastRadius());

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        RocketModelRig.spawnFlash(world, epicenter.getX(), epicenter.getY() + 2.0, epicenter.getZ(), 6, 1.6, 1.4, 1.6, false, FLASH_AMBER);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, epicenter.clone().add(0.0, 1.5, 0.0), 12, 3.8, 2.2, 3.8, 0.0);
        world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, 1.5, 0.0), 130, 3.6, 2.6, 3.6, 0.42);
        world.spawnParticle(Particle.ELECTRIC_SPARK, epicenter.clone().add(0.0, 1.8, 0.0), 90, 4.0, 2.4, 4.0, 0.55);

        scheduleDelayedShockwaveArrival(fx, epicenter, radius * 1.15, 1.55f, 0.68, mode, false);

        if (mode != ImpactMode.SAFE) {
            carveCraterWithSnapshot(world, epicenter, radius, Math.max(8, (int) Math.round(radius * 0.50)),
                    CraterShape.WIDE_BOWL, WarheadClass.CRUISE, mode, initiator, 1.20);
            applyRealisticBlastDamage(epicenter, Math.max(28.0, radius * 1.15), 66.0 * pScale, 1.85, true, false, false, mode, initiator);
        }

        RocketModelRig.FxMeshHandle plumeFire = RocketModelRig.FxMeshHandle.spawn(
                plugin, epicenter.clone().add(0.0, 1.2, 0.0), RocketModelRig.FX_NUKE_FIREBALL, Material.SHROOMLIGHT, 2.4f, true, 8.0f, 2
        );
        RocketModelRig.FxMeshHandle shockRing = RocketModelRig.FxMeshHandle.spawn(
                plugin, epicenter.clone().add(0.0, 0.8, 0.0), RocketModelRig.FX_NUKE_SHOCKRING, Material.OCHRE_FROGLIGHT, 2.0f, true, 8.0f, 2
        );
        fx.addMesh(plumeFire);
        fx.addMesh(shockRing);

        List<FlungChunk> shrapnel = spawnFlungDebris(world, epicenter, 24, fx, 1.30);

        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];
            tickFlungDebris(world, shrapnel);

            if (t <= 42) {
                float p = t / 42.0f;
                float fade = Math.max(0.06f, 1.0f - p * 0.90f);
                if (plumeFire != null && plumeFire.isAlive()) {
                    float w = (2.4f + 7.2f * (float) Math.sqrt(p)) * fade;
                    float h = (3.2f + 14.0f * (float) Math.sqrt(p)) * fade;
                    plumeFire.updatePose(epicenter.clone().add(0.0, 0.5 * h, 0.0), w, h, w, new Quaternionf().rotateY(t * 0.07f), 2);
                }
                if (shockRing != null && shockRing.isAlive()) {
                    float rs = 2.0f + p * (radius + 8.0f);
                    shockRing.updatePose(null, rs, Math.max(0.14f, 1.6f * fade), rs, new Quaternionf().rotateY(p * 1.4f), 2);
                }
            } else if (t == 43) {
                if (plumeFire != null) plumeFire.remove();
                if (shockRing != null) shockRing.remove();
            }

            if (t <= 110 && t % 3 == 0) {
                double rise = (t / 110.0) * 28.0;
                world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.clone().add(0.0, rise, 0.0), 6, 2.2, 1.5, 2.2, 0.04);
                if (t < 45) {
                    world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, rise * 0.55, 0.0), 10, 1.8, 1.2, 1.8, 0.07);
                }
            }

            if (t >= 116) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 10. Penetrator Bunker Buster (BUNKER_BUSTER: 1.5s deep penetration -> subterranean cavern blast, bypasses cover) ───

    private void detonateBunkerBuster(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale
    ) {
        World world = epicenter.getWorld();
        int radius = Math.max(8, configuredRadius > 0 ? configuredRadius : WarheadClass.BUNKER_BUSTER.defaultBlastRadius());

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        // t=0: No surface blast — heavy kinetic concrete penetration impact + dust plume
        world.playSound(epicenter, Sound.BLOCK_ANVIL_LAND, SoundCategory.MASTER, 1.6f, 0.50f);
        world.playSound(epicenter, Sound.BLOCK_DEEPSLATE_BREAK, SoundCategory.MASTER, 1.8f, 0.55f);
        world.playSound(epicenter, Sound.ENTITY_IRON_GOLEM_DAMAGE, SoundCategory.MASTER, 1.4f, 0.58f);
        BlockData dustData = Material.COBBLED_DEEPSLATE.createBlockData();
        world.spawnParticle(Particle.BLOCK, epicenter.clone().add(0.0, 0.8, 0.0), 38, 0.8, 0.9, 0.8, 0.22, dustData);
        world.spawnParticle(Particle.CLOUD, epicenter.clone().add(0.0, 1.0, 0.0), 18, 0.9, 0.7, 0.9, 0.08);
        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playDeepRumble(epicenter, 185.0, 0.72f);
        }

        final List<FlungChunk> geyserRocks = new ArrayList<>();
        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];
            if (!geyserRocks.isEmpty()) {
                tickFlungDebris(world, geyserRocks);
            }

            // t=1..30 (1.5s): Subterranean 18-block penetration + surface tremors
            if (t <= 30) {
                if (t % 3 == 0) {
                    world.spawnParticle(Particle.BLOCK, epicenter.clone().add(0.0, 0.6, 0.0), 16, 1.6, 0.4, 1.6, 0.14, dustData);
                    world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, epicenter.clone().add(0.0, 0.7, 0.0), 5, 0.7, 0.4, 0.7, 0.06);
                }
                if (t == 14 && plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playDeepRumble(epicenter, 190.0, 0.64f);
                }
                if (mode != ImpactMode.SAFE && t % 5 == 0) {
                    double quakeR = 32.0;
                    for (Entity e : world.getNearbyEntities(epicenter, quakeR, 28.0, quakeR)) {
                        if (!(e instanceof Player p) || !isAffectedByKineticForce(p, mode)) {
                            continue;
                        }
                        if (isStandingOnSolidGround(p)) {
                            double jx = ThreadLocalRandom.current().nextDouble(-0.07, 0.07);
                            double jz = ThreadLocalRandom.current().nextDouble(-0.07, 0.07);
                            p.setVelocity(p.getVelocity().add(new Vector(jx, 0.08, jz)));
                        }
                    }
                }
                return;
            }

            // t==31 (+1.5s): Deep subterranean detonation -> 55-block vertical stone & flame geyser
            if (t == 31) {
                Location subEpicenter = new Location(world, epicenter.getX(),
                        Math.max(world.getMinHeight() + 8.0, epicenter.getY() - 16.0), epicenter.getZ());

                RocketModelRig.spawnFlash(world, epicenter.getX(), epicenter.getY() + 3.0, epicenter.getZ(), 8, 2.0, 2.0, 2.0, false, FLASH_AMBER);
                world.spawnParticle(Particle.EXPLOSION_EMITTER, epicenter.clone().add(0.0, 2.5, 0.0), 14, 3.5, 4.0, 3.5, 0.0);
                for (int y = 0; y <= 55; y += 3) {
                    Location gLoc = epicenter.clone().add(0.0, y, 0.0);
                    world.spawnParticle(Particle.FLAME, gLoc, 16, 1.4 + y * 0.05, 1.2, 1.4 + y * 0.05, 0.16);
                    world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, gLoc, 6, 1.8 + y * 0.06, 1.0, 1.8 + y * 0.06, 0.08);
                    if (y % 6 == 0) {
                        world.spawnParticle(Particle.LAVA, gLoc, 6, 1.5, 1.0, 1.5, 0.12);
                    }
                }

                scheduleDelayedShockwaveArrival(fx, epicenter, Math.max(30.0, radius * 1.35), 1.90f, 0.72, mode, true);
                geyserRocks.addAll(spawnFlungDebris(world, epicenter, 32, fx, 1.65));

                if (mode != ImpactMode.SAFE) {
                    carveCraterWithSnapshot(world, epicenter, radius, 30,
                            CraterShape.BUNKER_CAVERN, WarheadClass.BUNKER_BUSTER, mode, initiator, 1.0);
                    // Penetrates bunkers: bypassCover = true
                    applyRealisticBlastDamage(subEpicenter, Math.max(34.0, radius * 1.35), 80.0 * pScale, 2.1, true, false, true, mode, initiator);
                }
            }

            if (t >= 32 && t <= 72 && t % 2 == 0) {
                double geyserH = 12.0 + (t - 32) * 1.1;
                world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.clone().add(0.0, Math.min(55.0, geyserH), 0.0),
                        8, 2.8, 2.2, 2.8, 0.06);
                if (t < 54) {
                    world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, Math.min(44.0, geyserH * 0.8), 0.0),
                            14, 2.2, 1.8, 2.2, 0.10);
                }
            }

            if (t >= 115) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    // ─── 11. MLRS Hurricane (CLUSTER: 32 × R=5 saturation barrage over 3.5s) ───

    public void detonateClusterBarrage(Location epicenter, ImpactMode requestedMode, Player initiator) {
        if (epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(WarheadClass.CLUSTER);
        if (profile == null || !profile.enabled()) {
            return;
        }
        ImpactMode effMode = resolveEffectiveMode(WarheadClass.CLUSTER, requestedMode, epicenter);
        WarheadDetonateEvent event = new WarheadDetonateEvent(
                WarheadClass.CLUSTER, effMode, epicenter, profile.radius(), profile.power(), initiator);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }
        ImpactMode finalMode = resolveEffectiveMode(WarheadClass.CLUSTER, event.getImpactMode(), epicenter);
        int finalRadius = event.getBlastRadius() > 0 ? event.getBlastRadius() : profile.radius();
        double pScale = computePowerScale(WarheadClass.CLUSTER, profile, event.getPower());
        detonateClusterBarrageInternal(epicenter, finalMode, initiator, finalRadius, pScale, profile);
    }

    private void detonateClusterBarrageInternal(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale,
            WarheadProfile profile
    ) {
        if (epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        World world = epicenter.getWorld();
        int count = Math.max(8, Math.min(64,
                profile != null && profile.submunitions() > 0 ? profile.submunitions() : plugin.getClusterSubmunitionCount()));
        int zoneRadius = Math.max(10, configuredRadius > 0 ? configuredRadius : WarheadClass.CLUSTER.defaultBlastRadius());
        Location canisterPos = epicenter.clone().add(0.0, 50.0, 0.0);

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        // High-altitude canister split burst at Y+50
        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playSonicBoom(canisterPos, 210.0);
            plugin.getSoundUtil().playStage(canisterPos, 190.0);
        }
        RocketModelRig.spawnFlash(world, canisterPos.getX(), canisterPos.getY(), canisterPos.getZ(), 5, 1.8, 1.2, 1.8, false, FLASH_AMBER);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, canisterPos, 4, 2.8, 1.5, 2.8, 0.0);
        world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, canisterPos, 24, 3.6, 1.6, 3.6, 0.12);

        List<Location> impactPoints = new ArrayList<>(count);
        double golden = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < count; i++) {
            double r = (i == 0) ? 0.0 : zoneRadius * Math.sqrt((double) i / (double) count);
            double theta = i * golden + ThreadLocalRandom.current().nextDouble(-0.22, 0.22);
            double tx = epicenter.getX() + Math.cos(theta) * r;
            double tz = epicenter.getZ() + Math.sin(theta) * r;
            int bx = (int) Math.floor(tx);
            int bz = (int) Math.floor(tz);
            int ty = epicenter.getBlockY();
            if (world.isChunkLoaded(bx >> 4, bz >> 4)) {
                ty = Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(bx, bz)) + 1;
            }
            impactPoints.add(new Location(world, tx, ty, tz));
        }

        // Single atomic crash-safe snapshot covering all submunition mini-craters
        MirvCraterSession session = null;
        if (mode != ImpactMode.SAFE) {
            Map<Long, SavedBlockState> uniqueOriginals = new HashMap<>();
            List<List<PlannedBlockChange>> perImpact = new ArrayList<>(count);
            for (Location imp : impactPoints) {
                perImpact.add(collectCraterPlan(world, imp, 5, 3, CraterShape.MIRV_CLUSTER, mode, initiator, uniqueOriginals));
            }
            if (!uniqueOriginals.isEmpty()) {
                String initiatorName = initiator != null ? initiator.getName() : "Server";
                long delaySec = mode == ImpactMode.ROLLBACK ? plugin.getRollbackDelaySeconds() : 0L;
                CraterSnapshot snap = registerAndAdoptSnapshot(
                        world, epicenter.getBlockX(), epicenter.getBlockY(), epicenter.getBlockZ(),
                        WarheadClass.CLUSTER, mode, initiatorName, delaySec, uniqueOriginals
                );
                session = new MirvCraterSession(world, mode, snap, perImpact);
            }
        }
        final MirvCraterSession finalSession = session;

        // 3.5-second carpet saturation barrage
        for (int i = 0; i < count; i++) {
            final int idx = i;
            final Location targetPt = impactPoints.get(idx);
            long launchDelay = Math.max(2L, Math.round((idx / (double) Math.max(1, count - 1)) * 66.0));
            long impactDelay = launchDelay + 14L;

            if (idx % 6 == 0) {
                fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (Bukkit.getWorld(world.getUID()) != null && plugin.getSoundUtil() != null) {
                        plugin.getSoundUtil().playIncomingWhistle(targetPt, 140.0, 0.95f + (idx % 5) * 0.12f);
                    }
                }, Math.max(1L, launchDelay)));
            }

            // Falling submunition tracer (6 steps over 12 ticks)
            fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (Bukkit.getWorld(world.getUID()) == null) {
                    return;
                }
                for (int step = 1; step <= 6; step++) {
                    final double frac = step / 6.0;
                    fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (Bukkit.getWorld(world.getUID()) == null) {
                            return;
                        }
                        double px = canisterPos.getX() + (targetPt.getX() - canisterPos.getX()) * frac;
                        double py = canisterPos.getY() + (targetPt.getY() - canisterPos.getY()) * frac;
                        double pz = canisterPos.getZ() + (targetPt.getZ() - canisterPos.getZ()) * frac;
                        world.spawnParticle(Particle.FLAME, px, py, pz, 2, 0.12, 0.12, 0.12, 0.02);
                        world.spawnParticle(Particle.SMOKE, px, py, pz, 2, 0.14, 0.14, 0.14, 0.01);
                    }, step * 2L));
                }
            }, launchDelay));

            fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (Bukkit.getWorld(world.getUID()) == null) {
                    return;
                }
                RocketModelRig.spawnFlash(world, targetPt.getX(), targetPt.getY() + 0.8, targetPt.getZ(), 1, 0.2, 0.2, 0.2, false, FLASH_AMBER);
                world.spawnParticle(Particle.EXPLOSION_EMITTER, targetPt.clone().add(0.0, 0.6, 0.0), 3, 1.5, 0.8, 1.5, 0.0);
                world.spawnParticle(Particle.FLAME, targetPt.clone().add(0.0, 0.5, 0.0), 28, 1.8, 1.0, 1.8, 0.22);
                world.spawnParticle(Particle.ELECTRIC_SPARK, targetPt.clone().add(0.0, 0.8, 0.0), 18, 2.0, 1.0, 2.0, 0.28);
                world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, targetPt.clone().add(0.0, 1.2, 0.0), 4, 1.0, 0.8, 1.0, 0.04);

                if (idx % 2 == 0 && plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playBoom(targetPt, 195.0, 0.92f);
                } else {
                    world.playSound(targetPt, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, 1.5f, 0.78f + (idx % 4) * 0.08f);
                }
                if (idx % 10 == 0 && plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playDeepRumble(epicenter, 185.0, 0.92f);
                }

                if (mode != ImpactMode.SAFE) {
                    if (finalSession != null && idx < finalSession.perImpactPlans.size()) {
                        String sid = finalSession.snapshot != null ? finalSession.snapshot.id() : null;
                        applyPlannedChanges(world, sid, finalSession.perImpactPlans.get(idx), finalSession.modifiedBlockKeys);
                    }
                    applyRealisticBlastDamage(targetPt, 11.0, 28.0 * pScale, 1.15, true, false, false, mode, initiator);
                }
            }, impactDelay));
        }

        fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            fx.cleanup(this);
            activeEffects.remove(fx);
        }, 120L));
    }

    // ─── 12. Phosphorus Napalm (INCENDIARY: Y+36 airburst -> 30 white-phosphorus comets + 20s firestorm) ───

    public void detonateIncendiaryAirburst(Location epicenter, ImpactMode requestedMode, Player initiator) {
        if (epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(WarheadClass.INCENDIARY);
        if (profile == null || !profile.enabled()) {
            return;
        }
        ImpactMode effMode = resolveEffectiveMode(WarheadClass.INCENDIARY, requestedMode, epicenter);
        WarheadDetonateEvent event = new WarheadDetonateEvent(
                WarheadClass.INCENDIARY, effMode, epicenter, profile.radius(), profile.power(), initiator);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }
        ImpactMode finalMode = resolveEffectiveMode(WarheadClass.INCENDIARY, event.getImpactMode(), epicenter);
        int finalRadius = event.getBlastRadius() > 0 ? event.getBlastRadius() : profile.radius();
        double pScale = computePowerScale(WarheadClass.INCENDIARY, profile, event.getPower());
        detonateIncendiaryAirburstInternal(epicenter, finalMode, initiator, finalRadius, pScale, profile);
    }

    private void detonateIncendiaryAirburstInternal(
            Location epicenter,
            ImpactMode mode,
            Player initiator,
            int configuredRadius,
            double pScale,
            WarheadProfile profile
    ) {
        if (epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        World world = epicenter.getWorld();
        int radius = Math.max(10, configuredRadius > 0 ? configuredRadius : WarheadClass.INCENDIARY.defaultBlastRadius());
        Location burstPos = epicenter.clone().add(0.0, 36.0, 0.0);

        TrackedEffect fx = new TrackedEffect();
        activeEffects.add(fx);

        // Blinding white airburst flash at Y+36
        RocketModelRig.spawnFlash(world, burstPos.getX(), burstPos.getY(), burstPos.getZ(), 12, 3.0, 2.0, 3.0, false, FLASH_NUKE);
        world.spawnParticle(Particle.END_ROD, burstPos, 120, 4.0, 2.5, 4.0, 0.45);
        world.spawnParticle(Particle.CLOUD, burstPos, 80, 4.5, 2.0, 4.5, 0.25);
        if (plugin.getSoundUtil() != null) {
            plugin.getSoundUtil().playSonicBoom(burstPos, 230.0);
            plugin.getSoundUtil().playStage(burstPos, 210.0);
        }
        scheduleDelayedShockwaveArrival(fx, burstPos, radius, 1.35f, 0.45, mode, false);

        // 30 white phosphorus comets dispersing in a dome with dense white smoke curtains
        final int cometCount = Math.max(6, Math.min(60,
                profile != null && profile.submunitions() > 0 ? profile.submunitions() : 30));
        record PhosphorusComet(Location start, Location end, int travelTicks, double arcLift) {}
        List<PhosphorusComet> comets = new ArrayList<>(cometCount);
        double golden = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < cometCount; i++) {
            double r = (i == 0) ? 1.5 : radius * Math.sqrt((double) i / (double) cometCount);
            double ang = i * golden + ThreadLocalRandom.current().nextDouble(-0.18, 0.18);
            double tx = epicenter.getX() + Math.cos(ang) * r;
            double tz = epicenter.getZ() + Math.sin(ang) * r;
            int bx = (int) Math.floor(tx);
            int bz = (int) Math.floor(tz);
            int ty = epicenter.getBlockY();
            if (world.isChunkLoaded(bx >> 4, bz >> 4)) {
                ty = Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(bx, bz)) + 1;
            }
            int travel = 24 + (i % 5) * 4;
            comets.add(new PhosphorusComet(burstPos.clone(), new Location(world, tx, ty, tz), travel, 6.0 + (i % 4) * 2.5));
        }

        // Single atomic snapshot for fire/charred-surface blocks outside SAFE mode
        if (mode != ImpactMode.SAFE) {
            igniteIncendiaryZoneWithSnapshot(world, epicenter, radius, mode, initiator);
        }

        final int[] tick = {0};
        fx.addTask(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (Bukkit.getWorld(world.getUID()) == null) {
                fx.cleanup(this);
                activeEffects.remove(fx);
                return;
            }
            tick[0]++;
            int t = tick[0];

            // Phase 1 (t=1..44): Falling white comets + smoke curtains
            if (t <= 44) {
                for (int i = 0; i < comets.size(); i++) {
                    PhosphorusComet c = comets.get(i);
                    if (t > c.travelTicks) {
                        continue;
                    }
                    double p = t / (double) c.travelTicks;
                    double px = c.start.getX() + (c.end.getX() - c.start.getX()) * p;
                    double py = c.start.getY() + (c.end.getY() - c.start.getY()) * (p * p) + Math.sin(p * Math.PI) * c.arcLift;
                    double pz = c.start.getZ() + (c.end.getZ() - c.start.getZ()) * p;
                    world.spawnParticle(Particle.END_ROD, px, py, pz, 2, 0.14, 0.14, 0.14, 0.02);
                    world.spawnParticle(Particle.FLAME, px, py, pz, 2, 0.18, 0.18, 0.18, 0.03);
                    if (t % 2 == 0) {
                        world.spawnParticle(Particle.CLOUD, px, py + 0.6, pz, 2, 0.25, 0.4, 0.25, 0.01);
                        world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, px, py + 0.8, pz, 1, 0.2, 0.4, 0.2, 0.01);
                    }
                    if (t == c.travelTicks) {
                        world.spawnParticle(Particle.FLAME, c.end, 20, 1.4, 0.6, 1.4, 0.12);
                        world.spawnParticle(Particle.LAVA, c.end, 8, 1.0, 0.5, 1.0, 0.08);
                        if (i % 4 == 0) {
                            world.playSound(c.end, Sound.ENTITY_BLAZE_SHOOT, SoundCategory.MASTER, 1.1f, 0.65f);
                        }
                    }
                }
            }

            if (t == 28 && mode != ImpactMode.SAFE) {
                applyRealisticBlastDamage(epicenter, Math.max(30.0, radius * 0.90), 36.0 * pScale, 0.85, true, false, false, mode, initiator);
            }

            // Phase 2 (t=25..400, 20s): Raging sea of flames, embers, and white phosphorus smoke
            if (t >= 25 && t <= 400) {
                if (t % 4 == 0) {
                    world.spawnParticle(Particle.FLAME, epicenter.clone().add(0.0, 1.4, 0.0), 36, radius * 0.65, 1.4, radius * 0.65, 0.06);
                    world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, epicenter.clone().add(0.0, 4.0, 0.0), 14, radius * 0.62, 3.0, radius * 0.62, 0.03);
                    world.spawnParticle(Particle.CLOUD, epicenter.clone().add(0.0, 3.2, 0.0), 12, radius * 0.60, 2.2, radius * 0.60, 0.02);
                }
                // Periodic thermal ignition inside burning zone (respects cover & SAFE mode)
                if (mode != ImpactMode.SAFE && t % 20 == 0 && t <= 360) {
                    for (Entity e : world.getNearbyEntities(epicenter, radius, 12.0, radius)) {
                        if (!(e instanceof LivingEntity le) || le.isDead() || isEntityInvulnerable(le)) {
                            continue;
                        }
                        if (le instanceof Player p) {
                            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                                continue;
                            }
                            if (isPlayerRegionProtected(p)) {
                                continue;
                            }
                        }
                        if (le.getLocation().distanceSquared(epicenter) <= (double) radius * radius) {
                            double cover = computeCoverFactor(world, burstPos, le.getEyeLocation(), radius + 40.0);
                            if (BlastCoverPhysics.shouldApplyThermalOrRadiation(cover, false)) {
                                le.setFireTicks(Math.max(le.getFireTicks(), 100));
                            }
                        }
                    }
                }
            }

            if (t >= 404) {
                fx.cleanup(this);
                activeEffects.remove(fx);
            }
        }, 1L, 1L));
    }

    private void igniteIncendiaryZoneWithSnapshot(World world, Location center, int radius, ImpactMode mode, Player initiator) {
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minAllowedY = world.getMinHeight() + 4;
        int maxAllowedY = world.getMaxHeight() - 3;
        boolean checkRegion = isRegionBlockCheckActive();
        boolean adminDestroy = initiator != null && plugin.isAdmin(initiator) && mode == ImpactMode.DESTROY;

        Map<Long, SavedBlockState> originals = new HashMap<>();
        List<PlannedBlockChange> plan = new ArrayList<>();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > radius) {
                    continue;
                }
                int bx = cx + dx;
                int bz = cz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                int topY = world.getHighestBlockYAt(bx, bz);
                if (topY < minAllowedY || topY >= maxAllowedY || Math.abs(topY - cy) > 18) {
                    continue;
                }

                Block surf = world.getBlockAt(bx, topY, bz);
                Material mat = surf.getType();
                if (PROTECTED_MATERIALS.contains(mat) || surf.isLiquid()) {
                    continue;
                }
                if (!canSafelyModifyBlock(world, surf, bx, topY, bz, checkRegion, adminDestroy, initiator)) {
                    continue;
                }

                double norm = dist / Math.max(1.0, radius);
                double roll = hashNoise(bx, topY, bz);
                if (isVaporizableFoliage(mat)) {
                    originals.computeIfAbsent(packBlockKey(bx, topY, bz),
                            k -> new SavedBlockState(bx, topY, bz, surf.getBlockData().getAsString()));
                    plan.add(new PlannedBlockChange(bx, topY, bz, roll < 0.42 ? Material.FIRE : Material.AIR));
                } else if (mat.isSolid() && mat.isOccluding()) {
                    if (norm < 0.48 && roll < 0.24) {
                        originals.computeIfAbsent(packBlockKey(bx, topY, bz),
                                k -> new SavedBlockState(bx, topY, bz, surf.getBlockData().getAsString()));
                        Material scorched = sanitizeCraterMaterial(roll < 0.10 ? Material.MAGMA_BLOCK : Material.BLACKSTONE);
                        plan.add(new PlannedBlockChange(bx, topY, bz, scorched));
                    }
                    Block above = world.getBlockAt(bx, topY + 1, bz);
                    if (above.getType().isAir() && roll < (0.58 - norm * 0.32)
                            && canSafelyModifyBlock(world, above, bx, topY + 1, bz, checkRegion, adminDestroy, initiator)) {
                        originals.computeIfAbsent(packBlockKey(bx, topY + 1, bz),
                                k -> new SavedBlockState(bx, topY + 1, bz, above.getBlockData().getAsString()));
                        plan.add(new PlannedBlockChange(bx, topY + 1, bz, Material.FIRE));
                    }
                }
            }
        }
        if (originals.isEmpty() || plan.isEmpty()) {
            return;
        }
        plan.sort(Comparator.comparingDouble(c -> (double) (c.x - cx) * (c.x - cx) + (double) (c.z - cz) * (c.z - cz)));
        String initiatorName = initiator != null ? initiator.getName() : "Server";
        long delaySec = mode == ImpactMode.ROLLBACK ? plugin.getRollbackDelaySeconds() : 0L;
        CraterSnapshot snap = registerAndAdoptSnapshot(
                world, cx, cy, cz, WarheadClass.INCENDIARY, mode, initiatorName, delaySec, originals
        );
        startBatchedExcavation(world, snap.id(), plan);
    }

    private FrostRingPlan prepareCreepingFrostRingsWithSnapshot(
            World world,
            Location center,
            int radius,
            int ringCount,
            ImpactMode mode,
            Player initiator
    ) {
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minAllowedY = world.getMinHeight() + 5;
        int maxAllowedY = world.getMaxHeight() - 3;
        boolean checkRegion = isRegionBlockCheckActive();
        boolean adminDestroy = initiator != null && plugin.isAdmin(initiator) && mode == ImpactMode.DESTROY;

        Map<Long, SavedBlockState> originals = new HashMap<>();
        List<List<PlannedBlockChange>> rings = new ArrayList<>(ringCount);
        for (int i = 0; i < ringCount; i++) {
            rings.add(new ArrayList<>());
        }

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > radius + 0.4) {
                    continue;
                }
                double norm = dist / Math.max(1.0, radius);
                if (norm > 0.84 && hashNoise(cx + dx, cy, cz + dz) > 0.58) {
                    continue;
                }
                int bx = cx + dx;
                int bz = cz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                int ringIdx = Math.max(0, Math.min(ringCount - 1, (int) (norm * ringCount)));

                for (int dy = -5; dy <= 5; dy++) {
                    int by = cy + dy;
                    if (by < minAllowedY || by > maxAllowedY) {
                        continue;
                    }

                    Block block = world.getBlockAt(bx, by, bz);
                    Material mat = block.getType();
                    if (mat.isAir() || PROTECTED_MATERIALS.contains(mat)) {
                        continue;
                    }

                    Block above = world.getBlockAt(bx, by + 1, bz);
                    Material aboveMat = above.getType();
                    if (aboveMat.isSolid() && aboveMat.isOccluding()) {
                        continue;
                    }
                    if (!canSafelyModifyBlock(world, block, bx, by, bz, checkRegion, adminDestroy, initiator)) {
                        continue;
                    }

                    Material frozenMat = null;
                    if (mat == Material.WATER) {
                        frozenMat = norm < 0.40 ? Material.PACKED_ICE : Material.ICE;
                    } else if (mat == Material.LAVA) {
                        frozenMat = Material.SMOOTH_BASALT;
                    } else if (mat == Material.FIRE || mat == Material.SOUL_FIRE) {
                        frozenMat = Material.AIR;
                    } else if (mat.isSolid() && mat.isOccluding()) {
                        double roll = hashNoise(bx, by, bz);
                        if (norm < 0.36) {
                            frozenMat = roll < 0.55 ? Material.PACKED_ICE : Material.ICE;
                        } else if (norm < 0.72) {
                            if (roll < 0.25) {
                                frozenMat = Material.PACKED_ICE;
                            } else if (roll < 0.60) {
                                frozenMat = Material.ICE;
                            } else {
                                frozenMat = Material.SNOW_BLOCK;
                            }
                        } else {
                            if (roll < 0.20) {
                                frozenMat = Material.ICE;
                            } else if (roll < 0.84) {
                                frozenMat = Material.SNOW_BLOCK;
                            } else {
                                frozenMat = Material.POWDER_SNOW;
                            }
                        }
                    }

                    if (frozenMat != null) {
                        frozenMat = sanitizeCraterMaterial(frozenMat);
                        originals.computeIfAbsent(packBlockKey(bx, by, bz),
                                k -> new SavedBlockState(bx, by, bz, block.getBlockData().getAsString()));
                        rings.get(ringIdx).add(new PlannedBlockChange(bx, by, bz, frozenMat));

                        if (frozenMat != Material.AIR && frozenMat != Material.POWDER_SNOW
                                && aboveMat.isAir() && by + 1 <= maxAllowedY
                                && hashNoise(bx + 17, by, bz - 11) < 0.46
                                && canSafelyModifyBlock(world, above, bx, by + 1, bz, checkRegion, adminDestroy, initiator)) {
                            originals.computeIfAbsent(packBlockKey(bx, by + 1, bz),
                                    k -> new SavedBlockState(bx, by + 1, bz, above.getBlockData().getAsString()));
                            rings.get(ringIdx).add(new PlannedBlockChange(bx, by + 1, bz, Material.SNOW));
                        }
                    }
                }
            }
        }

        if (originals.isEmpty()) {
            return null;
        }
        // CRASH-SAFE: persist canonical snapshot BEFORE modifying ring 0
        String initiatorName = initiator != null ? initiator.getName() : "Server";
        long delaySec = mode == ImpactMode.ROLLBACK ? plugin.getRollbackDelaySeconds() : 0L;
        CraterSnapshot snap = registerAndAdoptSnapshot(
                world, cx, cy, cz, WarheadClass.CRYO, mode, initiatorName, delaySec, originals
        );
        return new FrostRingPlan(snap.id(), rings);
    }

    private void applyPlannedChangesLoadedOnly(World world, String snapshotId, List<PlannedBlockChange> plan) {
        if (world == null || plan == null || plan.isEmpty()) {
            return;
        }
        String worldName = world.getName();
        for (PlannedBlockChange change : plan) {
            if (!world.isChunkLoaded(change.x >> 4, change.z >> 4)) {
                continue;
            }
            if (!isBlockOwnedBy(worldName, packBlockKey(change.x, change.y, change.z), snapshotId)) {
                continue;
            }
            world.getBlockAt(change.x, change.y, change.z).setBlockData(change.targetMaterial.createBlockData(), false);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Crater generation with region/container protection and crash-safe snapshots
    // ─────────────────────────────────────────────────────────────────────

    private void carveCraterWithSnapshot(
            World world,
            Location center,
            int radius,
            int depth,
            CraterShape shape,
            WarheadClass type,
            ImpactMode mode,
            Player initiator,
            double surfaceScorchFactor
    ) {
        int outerScorchRadius = surfaceScorchFactor > 1.02
                ? Math.max(radius + 4, (int) Math.ceil(radius * surfaceScorchFactor))
                : 0;
        carveCraterWithSnapshot(world, center, radius, depth, shape, type, mode, initiator, outerScorchRadius, false);
    }

    private void carveCraterWithSnapshot(
            World world,
            Location center,
            int radius,
            int depth,
            CraterShape shape,
            WarheadClass type,
            ImpactMode mode,
            Player initiator,
            int outerScorchRadius,
            boolean windfallBlowdown
    ) {
        if (world == null || center == null || mode == ImpactMode.SAFE) {
            return;
        }
        Map<Long, SavedBlockState> originals = new HashMap<>();
        List<PlannedBlockChange> plan = collectCraterPlan(world, center, radius, depth, shape, mode, initiator, originals);

        // Outer thermal scorch belt, foliage vaporization & windfall blowdown
        if (outerScorchRadius > radius) {
            appendSurfaceScorchAndFoliagePass(world, center, radius, outerScorchRadius, windfallBlowdown, mode, initiator, originals, plan);
        }

        if (originals.isEmpty() || plan.isEmpty()) {
            return;
        }

        int cx = center.getBlockX();
        int cz = center.getBlockZ();
        plan.sort(Comparator.comparingDouble(c -> (double) (c.x - cx) * (c.x - cx) + (double) (c.z - cz) * (c.z - cz)));

        // CRASH-SAFE: persist canonical snapshot BEFORE altering the first block in the world
        String initiatorName = initiator != null ? initiator.getName() : "Server";
        long delaySec = mode == ImpactMode.ROLLBACK ? plugin.getRollbackDelaySeconds() : 0L;
        CraterSnapshot snap = registerAndAdoptSnapshot(
                world,
                cx,
                center.getBlockY(),
                cz,
                type,
                mode,
                initiatorName,
                delaySec,
                originals
        );

        if (plan.size() <= EXCAVATION_BLOCKS_PER_TICK) {
            applyPlannedChanges(world, snap.id(), plan, null);
        } else {
            startBatchedExcavation(world, snap.id(), plan);
        }
    }

    private void appendSurfaceScorchAndFoliagePass(
            World world,
            Location center,
            int craterRadius,
            int outerRadius,
            boolean windfallBlowdown,
            ImpactMode mode,
            Player initiator,
            Map<Long, SavedBlockState> originalsOut,
            List<PlannedBlockChange> planOut
    ) {
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minAllowedY = world.getMinHeight() + 5;
        int maxAllowedY = world.getMaxHeight() - 3;
        boolean checkRegion = isRegionBlockCheckActive();
        boolean adminDestroyOverride = initiator != null && plugin.isAdmin(initiator) && mode == ImpactMode.DESTROY;

        for (int dx = -outerRadius; dx <= outerRadius; dx++) {
            for (int dz = -outerRadius; dz <= outerRadius; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > outerRadius || dist < craterRadius * 0.84) {
                    continue;
                }
                int bx = cx + dx;
                int bz = cz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                int topY = world.getHighestBlockYAt(bx, bz);
                if (topY < minAllowedY || topY > maxAllowedY || Math.abs(topY - cy) > 48) {
                    continue;
                }
                double bandFrac = Math.max(0.0, Math.min(1.0, (dist - craterRadius * 0.84) / Math.max(1.0, outerRadius - craterRadius * 0.84)));
                int scanFloor = Math.max(minAllowedY, topY - (windfallBlowdown ? 16 : 12));

                for (int by = topY; by >= scanFloor; by--) {
                    long key = packBlockKey(bx, by, bz);
                    if (originalsOut.containsKey(key)) {
                        continue;
                    }
                    Block block = world.getBlockAt(bx, by, bz);
                    Material mat = block.getType();
                    if (mat.isAir()) {
                        continue;
                    }
                    if (PROTECTED_MATERIALS.contains(mat) || block.isLiquid()) {
                        break;
                    }

                    if (isVaporizableFoliage(mat) || (windfallBlowdown && isFragileBlastBreakable(mat))) {
                        if (!canSafelyModifyBlock(world, block, bx, by, bz, checkRegion, adminDestroyOverride, initiator)) {
                            continue;
                        }
                        double roll = hashNoise(bx, by, bz);
                        if (bandFrac < 0.86 || roll < (1.0 - bandFrac) * 2.6) {
                            originalsOut.put(key, new SavedBlockState(bx, by, bz, block.getBlockData().getAsString()));
                            planOut.add(new PlannedBlockChange(bx, by, bz, Material.AIR));
                        }
                        continue;
                    }

                    // First solid surface block (or tree trunk in windfall zone)
                    if (mat.isSolid() && mat.isOccluding()) {
                        double roll = hashNoise(bx + 19, by, bz - 23);
                        boolean isWood = windfallBlowdown && isIgnitableTimber(mat);
                        if (!isWood && bandFrac < 0.50 && roll < (0.38 - bandFrac * 0.45)
                                && canSafelyModifyBlock(world, block, bx, by, bz, checkRegion, adminDestroyOverride, initiator)) {
                            originalsOut.put(key, new SavedBlockState(bx, by, bz, block.getBlockData().getAsString()));
                            Material charred = sanitizeCraterMaterial(roll < 0.14 ? Material.BLACKSTONE
                                    : (roll < 0.26 ? Material.SMOOTH_BASALT : Material.COARSE_DIRT));
                            planOut.add(new PlannedBlockChange(bx, by, bz, charred));
                        }
                        int fireY = by + 1;
                        double fireChance = isWood
                                ? (0.42 * (1.0 - bandFrac * 0.55))
                                : ((windfallBlowdown ? 0.24 : 0.20) * (1.0 - bandFrac));
                        if (fireY <= maxAllowedY && roll < fireChance) {
                            long aboveKey = packBlockKey(bx, fireY, bz);
                            if (!originalsOut.containsKey(aboveKey)) {
                                Block above = world.getBlockAt(bx, fireY, bz);
                                if (above.getType().isAir()
                                        && canSafelyModifyBlock(world, above, bx, fireY, bz, checkRegion, adminDestroyOverride, initiator)) {
                                    originalsOut.put(aboveKey, new SavedBlockState(bx, fireY, bz, above.getBlockData().getAsString()));
                                    planOut.add(new PlannedBlockChange(bx, fireY, bz, Material.FIRE));
                                }
                            }
                        }
                        break;
                    }
                }
            }
        }
    }

    private static boolean isFragileBlastBreakable(Material mat) {
        if (mat == null || mat.isAir()) {
            return false;
        }
        String n = mat.name();
        return n.contains("GLASS")
                || n.endsWith("TORCH")
                || n.endsWith("LANTERN")
                || mat == Material.FLOWER_POT
                || mat == Material.COBWEB
                || mat == Material.GLOW_LICHEN;
    }

    private static boolean isIgnitableTimber(Material mat) {
        if (mat == null || mat.isAir()) {
            return false;
        }
        String n = mat.name();
        return n.endsWith("_LOG")
                || n.endsWith("_WOOD")
                || n.endsWith("_PLANKS")
                || n.endsWith("_FENCE")
                || n.endsWith("_STEM");
    }

    private static boolean isVaporizableFoliage(Material mat) {
        if (mat == null || mat.isAir()) {
            return false;
        }
        String n = mat.name();
        return n.endsWith("_LEAVES")
                || n.contains("GRASS")
                || n.contains("FERN")
                || n.contains("FLOWER")
                || n.contains("TULIP")
                || n.contains("VINE")
                || n.contains("BUSH")
                || n.contains("SAPLING")
                || n.contains("AZALEA")
                || n.contains("MOSS")
                || n.contains("PETALS")
                || n.contains("MUSHROOM")
                || mat == Material.DANDELION
                || mat == Material.POPPY
                || mat == Material.BLUE_ORCHID
                || mat == Material.ALLIUM
                || mat == Material.AZURE_BLUET
                || mat == Material.OXEYE_DAISY
                || mat == Material.CORNFLOWER
                || mat == Material.LILY_OF_THE_VALLEY
                || mat == Material.SUNFLOWER
                || mat == Material.LILAC
                || mat == Material.PEONY
                || mat == Material.BAMBOO
                || mat == Material.SUGAR_CANE
                || mat == Material.WHEAT
                || mat == Material.CARROTS
                || mat == Material.POTATOES
                || mat == Material.BEETROOTS
                || mat == Material.SNOW;
    }

    private void startBatchedExcavation(World world, String snapshotId, List<PlannedBlockChange> plan) {
        if (world == null || plan == null || plan.isEmpty()) {
            return;
        }
        ActiveExcavation ex = new ActiveExcavation(snapshotId, world, plan);
        for (PlannedBlockChange c : plan) {
            int cx = c.x >> 4;
            int cz = c.z >> 4;
            long ck = (((long) cx) << 32) | (cz & 0xffffffffL);
            if (ex.heldChunkKeys.add(ck)) {
                world.addPluginChunkTicket(cx, cz, plugin);
            }
        }
        activeExcavations.add(ex);
        // Carve the first batch immediately on the detonation tick so the epicenter opens instantly
        if (!tickExcavation(ex)) {
            return;
        }
        ex.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!tickExcavation(ex) && ex.task != null) {
                ex.task.cancel();
                ex.task = null;
            }
        }, 1L, 1L);
    }

    private boolean tickExcavation(ActiveExcavation ex) {
        if (ex == null || ex.world == null || Bukkit.getWorld(ex.world.getUID()) == null) {
            if (ex != null) {
                activeExcavations.remove(ex);
                releaseExcavationChunks(ex);
            }
            return false;
        }
        if (ex.snapshotId != null && getOwnedCount(ex.snapshotId) <= 0) {
            activeExcavations.remove(ex);
            releaseExcavationChunks(ex);
            return false;
        }
        String worldName = ex.world.getName();
        int end = Math.min(ex.plan.size(), ex.cursor + EXCAVATION_BLOCKS_PER_TICK);
        while (ex.cursor < end) {
            PlannedBlockChange change = ex.plan.get(ex.cursor++);
            if (!ex.world.isChunkLoaded(change.x >> 4, change.z >> 4)) {
                continue;
            }
            if (!isBlockOwnedBy(worldName, packBlockKey(change.x, change.y, change.z), ex.snapshotId)) {
                continue;
            }
            ex.world.getBlockAt(change.x, change.y, change.z).setBlockData(change.targetMaterial.createBlockData(), false);
        }
        if (ex.cursor >= ex.plan.size()) {
            activeExcavations.remove(ex);
            releaseExcavationChunks(ex);
            return false;
        }
        return true;
    }

    private void finishExcavationSync(ActiveExcavation ex) {
        if (ex == null || ex.world == null) {
            return;
        }
        if (Bukkit.getWorld(ex.world.getUID()) != null
                && (ex.snapshotId == null || getOwnedCount(ex.snapshotId) > 0)) {
            String worldName = ex.world.getName();
            while (ex.cursor < ex.plan.size()) {
                PlannedBlockChange change = ex.plan.get(ex.cursor++);
                if (!ex.world.isChunkLoaded(change.x >> 4, change.z >> 4)) {
                    continue;
                }
                if (!isBlockOwnedBy(worldName, packBlockKey(change.x, change.y, change.z), ex.snapshotId)) {
                    continue;
                }
                ex.world.getBlockAt(change.x, change.y, change.z).setBlockData(change.targetMaterial.createBlockData(), false);
            }
        }
        releaseExcavationChunks(ex);
    }

    private void cancelExcavationsForSnapshot(String snapshotId) {
        if (snapshotId == null) {
            return;
        }
        for (ActiveExcavation ex : new ArrayList<>(activeExcavations)) {
            if (snapshotId.equals(ex.snapshotId)) {
                if (ex.task != null) {
                    ex.task.cancel();
                    ex.task = null;
                }
                activeExcavations.remove(ex);
                releaseExcavationChunks(ex);
            }
        }
    }

    private void releaseExcavationChunks(ActiveExcavation ex) {
        if (ex == null || ex.world == null) {
            return;
        }
        for (Long ck : ex.heldChunkKeys) {
            int cx = (int) (ck >> 32);
            int cz = (int) ck.longValue();
            try {
                ex.world.removePluginChunkTicket(cx, cz, plugin);
            } catch (Throwable ignored) {
            }
        }
        ex.heldChunkKeys.clear();
    }

    private List<PlannedBlockChange> collectCraterPlan(
            World world,
            Location center,
            int radius,
            int depth,
            CraterShape shape,
            ImpactMode mode,
            Player initiator,
            Map<Long, SavedBlockState> originalsOut
    ) {
        List<PlannedBlockChange> plan = new ArrayList<>();
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minAllowedY = world.getMinHeight() + 5;
        int maxAllowedY = world.getMaxHeight() - 2;

        boolean checkRegion = isRegionBlockCheckActive();
        boolean adminDestroyOverride = initiator != null && plugin.isAdmin(initiator) && mode == ImpactMode.DESTROY;
        int maxUp = (shape == CraterShape.DEEP_BOREHOLE || shape == CraterShape.BUNKER_CAVERN)
                ? 4
                : Math.max(4, Math.min(26, radius / 2 + 2));

        for (int dx = -radius - 1; dx <= radius + 1; dx++) {
            for (int dz = -radius - 1; dz <= radius + 1; dz++) {
                double horiz = Math.hypot(dx, dz);
                if (horiz > radius + 1.2) {
                    continue;
                }
                int bx = cx + dx;
                int bz = cz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                for (int dy = -depth - 1; dy <= maxUp; dy++) {
                    int by = cy + dy;
                    if (by < minAllowedY || by > maxAllowedY) {
                        continue;
                    }

                    double normDist = evaluateCraterField(dx, dy, dz, radius, depth, shape);
                    if (normDist > 1.14) {
                        continue;
                    }

                    Block block = world.getBlockAt(bx, by, bz);
                    Material mat = block.getType();
                    if (PROTECTED_MATERIALS.contains(mat)) {
                        continue;
                    }
                    if (!canSafelyModifyBlock(world, block, bx, by, bz, checkRegion, adminDestroyOverride, initiator)) {
                        continue;
                    }

                    Material targetMat;
                    if (normDist <= 0.92) {
                        targetMat = Material.AIR;
                    } else {
                        // Textured scorched rim and crater floor (never replace air/liquid on the rim)
                        if (mat.isAir() || block.isLiquid()) {
                            continue;
                        }
                        targetMat = pickScorchedMaterial(shape, dy, normDist);
                    }

                    long blockKey = packBlockKey(bx, by, bz);
                    originalsOut.computeIfAbsent(blockKey, k ->
                            new SavedBlockState(bx, by, bz, block.getBlockData().getAsString()));
                    plan.add(new PlannedBlockChange(bx, by, bz, targetMat));
                }
            }
        }
        return plan;
    }

    private static double evaluateCraterField(int dx, int dy, int dz, int radius, int depth, CraterShape shape) {
        double rx = dx / (double) Math.max(1, radius);
        double rz = dz / (double) Math.max(1, radius);
        double ry = dy < 0
                ? (dy / (double) Math.max(1, depth))
                : (dy / (double) Math.max(2, radius * 0.65));

        double noise = (hashNoise(dx, dy, dz) - 0.5) * 0.14;
        return switch (shape) {
            case DEEP_BOREHOLE -> {
                double cyl = Math.hypot(rx, rz);
                double depthFactor = dy < 0 ? Math.abs(dy) / (double) Math.max(1, depth) : (dy / 4.0);
                yield Math.max(cyl, depthFactor * 0.96) + (cyl * depthFactor * 0.25) + noise;
            }
            case BUNKER_CAVERN -> {
                double shaftR = Math.hypot(dx, dz) / 3.5;
                if (dy >= -12) {
                    double topCap = dy > 2 ? (dy / 3.2) : 0.0;
                    yield Math.max(shaftR, topCap) + noise;
                }
                double cavernCenterY = -12.0 - Math.max(7.0, (depth - 12) * 0.50);
                double cavernHalfH = Math.max(7.5, (depth - 10) * 0.54);
                double cry = (dy - cavernCenterY) / cavernHalfH;
                double cavernField = Math.sqrt(rx * rx + cry * cry + rz * rz);
                yield (dy > cavernCenterY ? Math.min(cavernField, shaftR) : cavernField) + noise;
            }
            case SPHERICAL_SCOOP -> Math.sqrt(rx * rx + ry * ry + rz * rz) + noise;
            case SHALLOW_THERMAL -> Math.sqrt(rx * rx + (ry * 1.15) * (ry * 1.15) + rz * rz) + noise;
            default -> Math.sqrt(rx * rx + ry * ry + rz * rz) + noise;
        };
    }

    private static Material pickScorchedMaterial(CraterShape shape, int dy, double normDist) {
        int roll = ThreadLocalRandom.current().nextInt(100);
        Material chosen;
        if (shape == CraterShape.DEEP_BOREHOLE || shape == CraterShape.BUNKER_CAVERN) {
            // Deep fused shaft/cavern without farmable valuable blocks
            if (roll < 22) chosen = Material.MAGMA_BLOCK;
            else if (roll < 46) chosen = Material.CRACKED_POLISHED_BLACKSTONE_BRICKS;
            else if (roll < 66) chosen = Material.SMOOTH_BASALT;
            else if (roll < 86) chosen = Material.COBBLED_DEEPSLATE;
            else if (roll < 94) chosen = Material.BLACKSTONE;
            else chosen = Material.TUFF;
        } else if (shape == CraterShape.SPHERICAL_SCOOP) {
            // Cosmic violet-black singularity crater without obsidian/sculk farming
            if (roll < 26) chosen = Material.BLACKSTONE;
            else if (roll < 46) chosen = Material.POLISHED_BLACKSTONE;
            else if (roll < 64) chosen = Material.SMOOTH_BASALT;
            else if (roll < 78) chosen = Material.BLACK_CONCRETE;
            else if (roll < 90) chosen = Material.PURPLE_TERRACOTTA;
            else chosen = Material.PURPLE_CONCRETE;
        } else if (shape == CraterShape.SHALLOW_THERMAL) {
            if (roll < 24) chosen = Material.MAGMA_BLOCK;
            else if (roll < 50) chosen = Material.BLACKSTONE;
            else if (roll < 70) chosen = Material.SMOOTH_BASALT;
            else if (roll < 86) chosen = Material.BASALT;
            else chosen = Material.TUFF;
        } else if (shape == CraterShape.WIDE_BOWL) {
            // Fused trinitite glass (non-amethyst stained glass) and basalt nuclear rim
            if (roll < 10 && normDist >= 0.96) chosen = Material.LIGHT_GRAY_STAINED_GLASS;
            else if (roll < 18 && normDist >= 0.96) chosen = Material.GRAY_STAINED_GLASS;
            else if (roll < 34 && dy <= 0) chosen = Material.MAGMA_BLOCK;
            else if (roll < 56) chosen = Material.BLACKSTONE;
            else if (roll < 74) chosen = Material.SMOOTH_BASALT;
            else if (roll < 86) chosen = Material.BASALT;
            else if (roll < 94) chosen = Material.COBBLED_DEEPSLATE;
            else chosen = Material.TUFF;
        } else {
            if (roll < 14 && dy <= 0) chosen = Material.MAGMA_BLOCK;
            else if (roll < 42) chosen = Material.BLACKSTONE;
            else if (roll < 64) chosen = Material.SMOOTH_BASALT;
            else if (roll < 84) chosen = Material.COBBLED_DEEPSLATE;
            else chosen = Material.TUFF;
        }
        return sanitizeCraterMaterial(chosen);
    }

    private static Material sanitizeCraterMaterial(Material candidate) {
        if (candidate == null || BlastCoverPhysics.isFarmableValuableBlock(candidate.name())) {
            return Material.BLACKSTONE;
        }
        return candidate;
    }

    private boolean isRegionBlockCheckActive() {
        return plugin.isWorldGuardCheckEnabled()
                && plugin.getRegionProtectionAdapter() != null
                && plugin.getRegionProtectionAdapter().isAvailable();
    }

    private boolean isPlayerRegionProtected(Player player) {
        return player != null
                && plugin.getRegionProtectionAdapter() != null
                && plugin.getRegionProtectionAdapter().isPlayerProtected(player);
    }

    private boolean canSafelyModifyBlock(
            World world,
            Block block,
            int bx, int by, int bz,
            boolean checkRegion,
            boolean adminDestroyOverride,
            Player initiator
    ) {
        // Protect launch pad blocks
        if (plugin.getDataStore().findPadAtBlock(world.getName(), bx, by, bz) != null) {
            return false;
        }
        // Protect all containers and tile entities via Paper no-snapshot API getState(false)
        BlockState state = block.getState(false);
        if (state instanceof InventoryHolder || state instanceof TileState) {
            return false;
        }
        // Optional region protection adapter (WorldGuard when installed, noop on bare Paper)
        if (checkRegion && !plugin.getRegionProtectionAdapter().canModifyBlock(world, bx, by, bz, initiator, adminDestroyOverride)) {
            return false;
        }
        return true;
    }

    private void applyPlannedChanges(World world, String snapshotId, List<PlannedBlockChange> plan, Set<Long> dedup) {
        if (world == null || plan == null || plan.isEmpty()) {
            return;
        }
        String worldName = world.getName();
        for (PlannedBlockChange change : plan) {
            long key = packBlockKey(change.x, change.y, change.z);
            if (dedup != null && !dedup.add(key)) {
                continue;
            }
            if (!isBlockOwnedBy(worldName, key, snapshotId)) {
                continue;
            }
            Block b = world.getBlockAt(change.x, change.y, change.z);
            b.setBlockData(change.targetMaterial.createBlockData(), false);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Canonical True-Original Block Ownership ledger (delegated to :common)
    // ─────────────────────────────────────────────────────────────────────

    int getOwnedCount(String snapshotId) {
        return ownership.getOwnedBlockCount(snapshotId);
    }

    boolean isBlockOwnedBy(String worldName, long blockKey, String snapshotId) {
        return ownership.isBlockOwnedBy(worldName, blockKey, snapshotId);
    }

    /**
     * Rebuilds the canonical true-original ownership ledger strictly chronologically (oldest first)
     * from {@code crater-snapshots.bin.gz} on startup, syncing any canonicalized block lists and
     * marking completely superseded snapshots restored.
     */
    void rebuildBlockOwnershipFromDataStore() {
        List<CraterSnapshot> activeOldestFirst = plugin.getDataStore().getAllActiveSnapshotsOldestFirst();
        Map<String, List<SavedBlockState>> beforeBlocks = new HashMap<>(activeOldestFirst.size());
        for (CraterSnapshot rec : activeOldestFirst) {
            if (rec != null && !rec.isRestored()) {
                beforeBlocks.put(rec.id(), rec.blocks());
            }
        }

        Set<String> superseded = ownership.rebuildFromSnapshotsOldestFirst(activeOldestFirst);

        for (CraterSnapshot rec : activeOldestFirst) {
            if (rec == null) {
                continue;
            }
            if (superseded.contains(rec.id())) {
                plugin.getDataStore().markSnapshotRestored(rec.id());
            } else {
                List<SavedBlockState> prev = beforeBlocks.get(rec.id());
                if (prev != rec.blocks()) {
                    plugin.getDataStore().updateSnapshotBlocks(rec.id(), rec.blocks());
                }
            }
        }
        for (String id : superseded) {
            plugin.getDataStore().markSnapshotRestored(id);
        }
        plugin.getDataStore().saveSnapshotsIfDirtySync();
    }

    /**
     * Unified snapshot adoption pipeline:
     * <ol>
     *   <li>Resolves canonical true-original blocks prior to any cap eviction so overlapping evicted craters
     *       never lose their pre-strike original state.</li>
     *   <li>Adopts the snapshot via {@link OverlappingRollbackOwnership#adoptSnapshot(CraterSnapshot)},
     *       immediately restoring any cap-evicted pending rollbacks.</li>
     *   <li>Persists canonical blocks to {@link RocketDataStore} BEFORE the first block in the world changes.</li>
     *   <li>Supersedes completely absorbed older snapshots and synchronizes rollback timers across connected clusters.</li>
     * </ol>
     */
    CraterSnapshot registerAndAdoptSnapshot(
            World world,
            int centerX,
            int centerY,
            int centerZ,
            WarheadClass type,
            ImpactMode mode,
            String initiatorName,
            long delaySec,
            Map<Long, SavedBlockState> capturedOriginals
    ) {
        String worldName = world.getName();
        String snapId = plugin.getDataStore().generateSnapshotId();
        long now = System.currentTimeMillis();
        long autoAt = (mode == ImpactMode.ROLLBACK && delaySec > 0L)
                ? now + delaySec * 1000L
                : 0L;

        // Pre-resolve canonical true-original blocks while any soon-to-be-evicted snapshots are still in ownership
        List<SavedBlockState> resolvedOriginals = new ArrayList<>(capturedOriginals.size());
        for (SavedBlockState captured : capturedOriginals.values()) {
            OverlappingRollbackOwnership.BlockOwnershipEntry existing =
                    ownership.getOwnership(worldName, captured.x(), captured.y(), captured.z());
            resolvedOriginals.add(existing != null ? existing.trueOriginal() : captured);
        }

        CraterSnapshot rawSnap = new CraterSnapshot(
                snapId,
                worldName,
                centerX,
                centerY,
                centerZ,
                type,
                mode,
                initiatorName,
                now,
                autoAt,
                false,
                resolvedOriginals
        );

        OverlappingRollbackOwnership.AdoptResult res = ownership.adoptSnapshot(rawSnap);

        // Immediately restore any oldest pending ROLLBACK snapshots evicted by MAX_PENDING_ROLLBACK_SNAPSHOTS
        for (CraterSnapshot evicted : res.evictedPendingRollbacks()) {
            restoreEvictedSnapshotImmediatelySync(evicted);
        }

        // Persist canonical snapshot to disk BEFORE any block in the world is modified (crash-safe)
        CraterSnapshot stored = plugin.getDataStore().createSnapshotWithId(
                snapId,
                worldName,
                centerX,
                centerY,
                centerZ,
                type,
                mode,
                initiatorName,
                now,
                autoAt,
                res.canonicalSnapshot().blocks()
        );
        plugin.getDataStore().updateSnapshotBlocks(snapId, res.canonicalSnapshot().blocks());

        // Close completely absorbed older snapshots immediately
        for (String oldId : res.supersededOwners()) {
            supersedeSnapshot(oldId);
        }

        if (mode == ImpactMode.ROLLBACK && autoAt > 0L) {
            scheduleAutoRollback(stored, Math.max(1L, delaySec * 20L));
            syncOverlappingClusterRollbackTimes(stored, res.displacedOwners(), now);
        }
        plugin.getDataStore().saveSnapshotsIfDirtySync();
        return stored;
    }

    private void restoreEvictedSnapshotImmediatelySync(CraterSnapshot evicted) {
        if (evicted == null) {
            return;
        }
        String snapId = evicted.id();
        cancelExcavationsForSnapshot(snapId);
        BukkitTask sched = scheduledRollbacks.remove(snapId);
        if (sched != null) {
            sched.cancel();
        }
        int restoredCount = 0;
        ActiveRollback activeRb = activeRollbacks.remove(snapId);
        if (activeRb != null) {
            if (activeRb.task != null) {
                activeRb.task.cancel();
                activeRb.task = null;
            }
            String worldName = activeRb.world.getName();
            while (activeRb.batchIndex1 < activeRb.pass1Batches.size()) {
                for (SavedBlockState sb : activeRb.pass1Batches.get(activeRb.batchIndex1++)) {
                    if (ownership.getOwnership(worldName, sb.x(), sb.y(), sb.z()) == null
                            && restoreSingleBlock(activeRb.world, sb)) {
                        restoredCount++;
                    }
                }
            }
            while (activeRb.batchIndex2 < activeRb.pass2Batches.size()) {
                for (SavedBlockState sb : activeRb.pass2Batches.get(activeRb.batchIndex2++)) {
                    if (ownership.getOwnership(worldName, sb.x(), sb.y(), sb.z()) == null
                            && restoreSingleBlock(activeRb.world, sb)) {
                        restoredCount++;
                    }
                }
            }
            releaseRollbackChunks(activeRb);
        } else {
            World world = Bukkit.getWorld(evicted.worldName());
            if (world != null) {
                String worldName = world.getName();
                List<SavedBlockState> pass1Raw = new ArrayList<>(evicted.blocks().size());
                List<SavedBlockState> pass2Raw = new ArrayList<>();
                splitRestorePasses(evicted.blocks(), pass1Raw, pass2Raw);
                for (List<SavedBlockState> batch : OverlappingRollbackOwnership.computeRadialBatches(
                        pass1Raw, evicted.centerX(), evicted.centerY(), evicted.centerZ(), OverlappingRollbackOwnership.MAX_BLOCKS_PER_TICK)) {
                    for (SavedBlockState sb : batch) {
                        if (ownership.getOwnership(worldName, sb.x(), sb.y(), sb.z()) == null
                                && restoreSingleBlock(world, sb)) {
                            restoredCount++;
                        }
                    }
                }
                for (List<SavedBlockState> batch : OverlappingRollbackOwnership.computeRadialBatches(
                        pass2Raw, evicted.centerX(), evicted.centerY(), evicted.centerZ(), OverlappingRollbackOwnership.MAX_BLOCKS_PER_TICK)) {
                    for (SavedBlockState sb : batch) {
                        if (ownership.getOwnership(worldName, sb.x(), sb.y(), sb.z()) == null
                                && restoreSingleBlock(world, sb)) {
                            restoredCount++;
                        }
                    }
                }
            }
        }
        plugin.getDataStore().markSnapshotRestored(snapId);
        fireRollbackCompletedEvent(evicted, restoredCount);
    }

    private void supersedeSnapshot(String oldId) {
        if (oldId == null) {
            return;
        }
        cancelExcavationsForSnapshot(oldId);
        BukkitTask sched = scheduledRollbacks.remove(oldId);
        if (sched != null) {
            sched.cancel();
        }
        ActiveRollback rb = activeRollbacks.remove(oldId);
        if (rb != null) {
            if (rb.task != null) {
                rb.task.cancel();
                rb.task = null;
            }
            releaseRollbackChunks(rb);
        }
        ownership.removeSnapshot(oldId);
        plugin.getDataStore().markSnapshotRestored(oldId);
    }

    private void syncOverlappingClusterRollbackTimes(
            CraterSnapshot newest,
            Set<String> displacedOwners,
            long now
    ) {
        if (newest == null || newest.autoRollbackAtMillis() <= 0L) {
            return;
        }
        List<CraterSnapshot> pending = plugin.getDataStore().getPendingRollbackSnapshots();
        if (pending.size() <= 1) {
            return;
        }
        Map<String, Long> prevAutoAtForActive = new HashMap<>();
        for (CraterSnapshot rec : pending) {
            if (rec != null && activeRollbacks.containsKey(rec.id())) {
                prevAutoAtForActive.put(rec.id(), rec.autoRollbackAtMillis());
            }
        }

        Map<String, Long> syncedTimers = OverlappingRollbackOwnership.syncClusterRollbackTimers(
                newest,
                displacedOwners,
                pending,
                plugin.getRollbackDelaySeconds()
        );
        if (syncedTimers.isEmpty()) {
            return;
        }

        boolean anyTimerUpdated = false;
        for (Map.Entry<String, Long> entry : syncedTimers.entrySet()) {
            String memberId = entry.getKey();
            long syncedAt = entry.getValue();
            if (activeRollbacks.containsKey(memberId)) {
                CraterSnapshot activeRec = plugin.getDataStore().getSnapshot(memberId);
                Long prevAt = prevAutoAtForActive.get(memberId);
                if (activeRec != null && prevAt != null) {
                    activeRec.setAutoRollbackAtMillis(prevAt);
                }
                continue;
            }
            plugin.getDataStore().updateSnapshotAutoRollbackAt(memberId, syncedAt);
            CraterSnapshot oldRec = plugin.getDataStore().getSnapshot(memberId);
            if (oldRec != null && !oldRec.isRestored()) {
                long delayTicks = Math.max(1L, (syncedAt - now + 49L) / 50L);
                scheduleAutoRollback(oldRec, delayTicks);
                anyTimerUpdated = true;
            }
        }
        if (anyTimerUpdated) {
            plugin.getDataStore().saveSnapshotsSync();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Radial layered crater restoration and /arsenal undo
    // ─────────────────────────────────────────────────────────────────────

    public void rollbackSnapshot(String snapshotId, CommandSender sender) {
        if (snapshotId == null || snapshotId.isBlank()) {
            if (sender != null) {
                sender.sendMessage(Component.text(
                        tr(sender, "✖ Specify a snapshot ID, last, or all.", "✖ Укажите ID снимка, last или all."),
                        ChatUi.CORAL));
            }
            return;
        }
        CraterSnapshot rec = plugin.getDataStore().getSnapshot(snapshotId);
        if (rec == null) {
            if (sender != null) {
                sender.sendMessage(Component.text(
                        tr(sender, "✖ Crater snapshot \"" + snapshotId + "\" was not found in the buffer.",
                                "✖ Снимок кратера «" + snapshotId + "» не найден в буфере."),
                        ChatUi.CORAL));
            }
            return;
        }
        if (rec.isRestored()) {
            if (sender != null) {
                sender.sendMessage(Component.text(
                        tr(sender, "▸ Snapshot \"" + snapshotId + "\" has already been restored.",
                                "▸ Снимок «" + snapshotId + "» уже был восстановлен."),
                        ChatUi.GOLD));
            }
            return;
        }
        startAnimatedRollback(rec, sender);
    }

    public void rollbackLatest(CommandSender sender) {
        CraterSnapshot latest = plugin.getDataStore().getLatestActiveSnapshot();
        if (latest == null) {
            if (sender != null) {
                sender.sendMessage(Component.text(
                        tr(sender, "▸ There are no active unrestored craters right now.",
                                "▸ Активных невосстановленных кратеров сейчас нет."),
                        ChatUi.GOLD));
            }
            return;
        }
        startAnimatedRollback(latest, sender);
    }

    public void rollbackAll(CommandSender sender) {
        List<CraterSnapshot> all = plugin.getDataStore().getAllSnapshots();
        int started = 0;
        for (CraterSnapshot rec : all) {
            if (rec != null && !rec.isRestored() && !activeRollbacks.containsKey(rec.id())) {
                if (startAnimatedRollback(rec, null)) {
                    started++;
                }
            }
        }
        if (sender != null) {
            if (started == 0) {
                sender.sendMessage(Component.text(
                        tr(sender, "▸ There are no active craters to restore.",
                                "▸ Активных кратеров для восстановления нет."),
                        ChatUi.GOLD));
            } else {
                sender.sendMessage(Component.text(
                        tr(sender, "✔ Started layered restoration for " + started + " crater(s).",
                                "✔ Запущено послойное восстановление " + started + " кратеров."),
                        ChatUi.MINT));
            }
        }
    }

    private void scheduleAutoRollback(CraterSnapshot rec, long delayTicks) {
        BukkitTask prev = scheduledRollbacks.remove(rec.id());
        if (prev != null) {
            prev.cancel();
        }
        if (!plugin.isEnabled()) {
            return;
        }
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            scheduledRollbacks.remove(rec.id());
            CraterSnapshot current = plugin.getDataStore().getSnapshot(rec.id());
            if (current != null && !current.isRestored()) {
                startAnimatedRollback(current, null);
            }
        }, Math.max(1L, delayTicks));
        scheduledRollbacks.put(rec.id(), task);
    }

    private boolean startAnimatedRollback(CraterSnapshot rec, CommandSender sender) {
        if (rec == null || rec.isRestored() || activeRollbacks.containsKey(rec.id())) {
            return false;
        }
        World world = Bukkit.getWorld(rec.worldName());
        if (world == null) {
            if (sender != null) {
                sender.sendMessage(Component.text(
                        tr(sender, "✖ World \"" + rec.worldName() + "\" is not loaded — rollback cannot proceed.",
                                "✖ Мир «" + rec.worldName() + "» не загружен — откат невозможен."),
                        ChatUi.CORAL));
            }
            return false;
        }

        // Fire cancellable CraterRollbackEvent (STARTED)
        CraterRollbackEvent startEv = new CraterRollbackEvent(
                rec.id(),
                rec.worldName(),
                rec.centerX(),
                rec.centerY(),
                rec.centerZ(),
                rec.warheadClass(),
                rec.blocks().size(),
                CraterRollbackEvent.Phase.STARTED
        );
        Bukkit.getPluginManager().callEvent(startEv);
        if (startEv.isCancelled()) {
            return false;
        }

        cancelExcavationsForSnapshot(rec.id());
        BukkitTask scheduled = scheduledRollbacks.remove(rec.id());
        if (scheduled != null) {
            scheduled.cancel();
        }

        // Retain ONLY blocks still owned by this snapshot so a stale crater never overwrites a newer one
        List<SavedBlockState> owned = new ArrayList<>();
        for (SavedBlockState b : rec.blocks()) {
            OverlappingRollbackOwnership.BlockOwnershipEntry own =
                    ownership.getOwnership(rec.worldName(), b.x(), b.y(), b.z());
            if (own != null && rec.id().equals(own.ownerSnapshotId())) {
                owned.add(own.trueOriginal());
            }
        }
        if (owned.isEmpty()) {
            ownership.removeSnapshot(rec.id());
            plugin.getDataStore().markSnapshotRestored(rec.id());
            plugin.getDataStore().saveSnapshotsIfDirtySync();
            fireRollbackCompletedEvent(rec, 0);
            if (sender != null) {
                sender.sendMessage(Component.text(
                        tr(sender, "▸ Snapshot \"" + rec.id() + "\" was fully superseded by a newer crater and closed.",
                                "▸ Снимок «" + rec.id() + "» полностью поглощён более новым кратером и закрыт."),
                        ChatUi.GOLD));
            }
            return false;
        }

        List<SavedBlockState> pass1Raw = new ArrayList<>(owned.size());
        List<SavedBlockState> pass2Raw = new ArrayList<>();
        splitRestorePasses(owned, pass1Raw, pass2Raw);

        // Strictly bounded radial bottom-up tick batches (<= 3,000 blocks/tick)
        int batchLimit = Math.max(ROLLBACK_BLOCKS_PER_TICK,
                Math.min(OverlappingRollbackOwnership.MAX_BLOCKS_PER_TICK, owned.size() / 140));
        List<List<SavedBlockState>> pass1Batches = OverlappingRollbackOwnership.computeRadialBatches(
                pass1Raw, rec.centerX(), rec.centerY(), rec.centerZ(), batchLimit);
        List<List<SavedBlockState>> pass2Batches = OverlappingRollbackOwnership.computeRadialBatches(
                pass2Raw, rec.centerX(), rec.centerY(), rec.centerZ(), batchLimit);

        ActiveRollback rb = new ActiveRollback(rec, world, pass1Batches, pass2Batches, sender);
        for (SavedBlockState b : owned) {
            int cx = b.x() >> 4;
            int cz = b.z() >> 4;
            long ck = (((long) cx) << 32) | (cz & 0xffffffffL);
            if (rb.heldChunkKeys.add(ck)) {
                world.addPluginChunkTicket(cx, cz, plugin);
            }
        }

        if (sender != null) {
            sender.sendMessage(Component.text(
                    tr(sender, "▸ Started layered crater restoration for " + rec.id() + " (" + owned.size() + " blocks)...",
                            "▸ Запущено послойное восстановление кратера " + rec.id() + " (" + owned.size() + " блоков)..."),
                    ChatUi.GOLD));
        }

        activeRollbacks.put(rec.id(), rb);
        rb.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tickRollback(rb), 1L, 1L);
        return true;
    }

    private void tickRollback(ActiveRollback rb) {
        String worldName = rb.world.getName();
        String snapId = rb.snapshot.id();
        Location lastRestored = null;

        List<SavedBlockState> batch = null;
        if (rb.batchIndex1 < rb.pass1Batches.size()) {
            batch = rb.pass1Batches.get(rb.batchIndex1++);
        } else if (rb.batchIndex2 < rb.pass2Batches.size()) {
            batch = rb.pass2Batches.get(rb.batchIndex2++);
        }

        if (batch != null) {
            for (SavedBlockState sb : batch) {
                OverlappingRollbackOwnership.BlockOwnershipEntry own =
                        ownership.releaseBlockOnRestore(worldName, sb.x(), sb.y(), sb.z(), snapId);
                if (own == null) {
                    continue;
                }
                if (restoreSingleBlock(rb.world, own.trueOriginal())) {
                    rb.restoredCount++;
                    lastRestored = new Location(rb.world, sb.x() + 0.5, sb.y() + 0.8, sb.z() + 0.5);
                }
            }
        }

        // Restoration sparkles at current Y layer
        if (lastRestored != null) {
            rb.world.spawnParticle(Particle.REVERSE_PORTAL, lastRestored, 6, 1.8, 0.4, 1.8, 0.05);
            rb.world.spawnParticle(Particle.END_ROD, lastRestored, 4, 2.2, 0.4, 2.2, 0.02);
        }

        if (rb.batchIndex1 >= rb.pass1Batches.size() && rb.batchIndex2 >= rb.pass2Batches.size()) {
            if (rb.task != null) {
                rb.task.cancel();
                rb.task = null;
            }
            activeRollbacks.remove(snapId);
            releaseRollbackChunks(rb);
            ownership.removeSnapshot(snapId);
            plugin.getDataStore().markSnapshotRestored(snapId);
            plugin.getDataStore().saveSnapshotsSync();

            fireRollbackCompletedEvent(rb.snapshot, rb.restoredCount);

            Location center = new Location(rb.world, rb.snapshot.centerX() + 0.5, rb.snapshot.centerY() + 1.0, rb.snapshot.centerZ() + 0.5);
            rb.world.playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 1.2f, 1.35f);
            rb.world.spawnParticle(Particle.END_ROD, center, 26, 3.5, 1.5, 3.5, 0.05);

            if (rb.notifySender != null) {
                rb.notifySender.sendMessage(Component.text(
                        tr(rb.notifySender,
                                "✔ Crater " + snapId + " fully restored (" + rb.restoredCount + " blocks).",
                                "✔ Кратер " + snapId + " полностью восстановлен (" + rb.restoredCount + " блоков)."),
                        ChatUi.MINT
                ));
            }
        }
    }

    private void finishRollbackSync(ActiveRollback rb) {
        String worldName = rb.world.getName();
        String snapId = rb.snapshot.id();
        while (rb.batchIndex1 < rb.pass1Batches.size()) {
            for (SavedBlockState sb : rb.pass1Batches.get(rb.batchIndex1++)) {
                OverlappingRollbackOwnership.BlockOwnershipEntry own =
                        ownership.releaseBlockOnRestore(worldName, sb.x(), sb.y(), sb.z(), snapId);
                if (own != null && restoreSingleBlock(rb.world, own.trueOriginal())) {
                    rb.restoredCount++;
                }
            }
        }
        while (rb.batchIndex2 < rb.pass2Batches.size()) {
            for (SavedBlockState sb : rb.pass2Batches.get(rb.batchIndex2++)) {
                OverlappingRollbackOwnership.BlockOwnershipEntry own =
                        ownership.releaseBlockOnRestore(worldName, sb.x(), sb.y(), sb.z(), snapId);
                if (own != null && restoreSingleBlock(rb.world, own.trueOriginal())) {
                    rb.restoredCount++;
                }
            }
        }
        releaseRollbackChunks(rb);
        ownership.removeSnapshot(snapId);
        plugin.getDataStore().markSnapshotRestored(snapId);
        fireRollbackCompletedEvent(rb.snapshot, rb.restoredCount);
    }

    private void restoreSnapshotImmediatelySync(CraterSnapshot rec) {
        if (rec == null || rec.isRestored()) {
            return;
        }
        cancelExcavationsForSnapshot(rec.id());
        World world = Bukkit.getWorld(rec.worldName());
        if (world == null) {
            return;
        }
        String worldName = world.getName();
        String snapId = rec.id();

        List<SavedBlockState> pass1Raw = new ArrayList<>(rec.blocks().size());
        List<SavedBlockState> pass2Raw = new ArrayList<>();
        splitRestorePasses(rec.blocks(), pass1Raw, pass2Raw);

        int restoredCount = 0;
        for (List<SavedBlockState> batch : OverlappingRollbackOwnership.computeRadialBatches(
                pass1Raw, rec.centerX(), rec.centerY(), rec.centerZ(), OverlappingRollbackOwnership.MAX_BLOCKS_PER_TICK)) {
            for (SavedBlockState sb : batch) {
                OverlappingRollbackOwnership.BlockOwnershipEntry own =
                        ownership.releaseBlockOnRestore(worldName, sb.x(), sb.y(), sb.z(), snapId);
                if (own != null && restoreSingleBlock(world, own.trueOriginal())) {
                    restoredCount++;
                }
            }
        }
        for (List<SavedBlockState> batch : OverlappingRollbackOwnership.computeRadialBatches(
                pass2Raw, rec.centerX(), rec.centerY(), rec.centerZ(), OverlappingRollbackOwnership.MAX_BLOCKS_PER_TICK)) {
            for (SavedBlockState sb : batch) {
                OverlappingRollbackOwnership.BlockOwnershipEntry own =
                        ownership.releaseBlockOnRestore(worldName, sb.x(), sb.y(), sb.z(), snapId);
                if (own != null && restoreSingleBlock(world, own.trueOriginal())) {
                    restoredCount++;
                }
            }
        }
        ownership.removeSnapshot(snapId);
        plugin.getDataStore().markSnapshotRestored(snapId);
        fireRollbackCompletedEvent(rec, restoredCount);
    }

    private static void splitRestorePasses(
            List<SavedBlockState> source,
            List<SavedBlockState> pass1Out,
            List<SavedBlockState> pass2Out
    ) {
        for (SavedBlockState b : source) {
            try {
                BlockData data = Bukkit.createBlockData(b.blockData());
                if (!data.getMaterial().isSolid() && !data.getMaterial().isAir()) {
                    pass2Out.add(b);
                } else {
                    pass1Out.add(b);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean restoreSingleBlock(World world, SavedBlockState sb) {
        try {
            BlockData data = Bukkit.createBlockData(sb.blockData());
            world.getBlockAt(sb.x(), sb.y(), sb.z()).setBlockData(data, false);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void fireRollbackCompletedEvent(CraterSnapshot rec, int restoredCount) {
        if (rec == null) {
            return;
        }
        try {
            CraterRollbackEvent doneEv = new CraterRollbackEvent(
                    rec.id(),
                    rec.worldName(),
                    rec.centerX(),
                    rec.centerY(),
                    rec.centerZ(),
                    rec.warheadClass(),
                    restoredCount,
                    CraterRollbackEvent.Phase.COMPLETED
            );
            Bukkit.getPluginManager().callEvent(doneEv);
        } catch (Throwable ignored) {
        }
    }

    private void releaseRollbackChunks(ActiveRollback rb) {
        for (Long ck : rb.heldChunkKeys) {
            int cx = (int) (ck >> 32);
            int cz = (int) ck.longValue();
            try {
                rb.world.removePluginChunkTicket(cx, cz, plugin);
            } catch (Throwable ignored) {
            }
        }
        rb.heldChunkKeys.clear();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Realistic shockwave arrival (speed of light vs speed of sound) & helpers
    // ─────────────────────────────────────────────────────────────────────

    private void scheduleDelayedShockwaveArrival(
            TrackedEffect fx,
            Location epicenter,
            double baseRadius,
            float intensity,
            double maxPushStrength,
            ImpactMode mode,
            boolean megaton
    ) {
        if (fx == null || epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        World world = epicenter.getWorld();
        double maxHearRadius = Math.max(megaton ? 280.0 : 165.0, baseRadius * (megaton ? 6.2 : 5.2));
        double pushRadius = Math.max(22.0, baseRadius * 2.7);

        for (Player viewer : world.getPlayers()) {
            if (viewer == null || !viewer.isOnline() || viewer.isDead()) {
                continue;
            }
            double dist = viewer.getLocation().distance(epicenter);
            if (dist > maxHearRadius) {
                continue;
            }
            long delayTicks = Math.max(1L, Math.min(240L, (long) (dist / 28.0)));
            UUID viewerId = viewer.getUniqueId();
            fx.addTask(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Player live = Bukkit.getPlayer(viewerId);
                if (live == null || !live.isOnline() || live.isDead() || !live.getWorld().equals(world)) {
                    return;
                }
                double curDist = live.getLocation().distance(epicenter);
                if (curDist > maxHearRadius * 1.18) {
                    return;
                }
                if (plugin.getSoundUtil() != null) {
                    plugin.getSoundUtil().playCataclysmImpactForPlayer(live, epicenter, curDist, maxHearRadius, intensity, megaton);
                }

                // Physical shockwave push strictly outside SAFE mode
                if (mode != ImpactMode.SAFE && maxPushStrength > 0.0 && curDist <= pushRadius && isAffectedByKineticForce(live, mode)) {
                    double cover = computeCoverFactor(world, epicenter, live.getEyeLocation(), pushRadius + 6.0);
                    double falloff = Math.max(0.0, 1.0 - (curDist / pushRadius));
                    double speed = Math.min(0.86, maxPushStrength * falloff * cover);
                    if (speed > 0.05) {
                        Vector out = live.getLocation().toVector().subtract(epicenter.toVector());
                        out.setY(0.0);
                        if (out.lengthSquared() < 0.04) {
                            out = new Vector(0.6, 0.0, 0.6);
                        }
                        out.normalize().multiply(speed).setY(Math.min(0.46, (0.12 + 0.22 * falloff) * cover));
                        if (Double.isFinite(out.getX()) && Double.isFinite(out.getY()) && Double.isFinite(out.getZ())) {
                            live.setVelocity(live.getVelocity().multiply(0.45).add(out));
                            live.setFallDistance(0.0f);
                            if (plugin.getFlightEngine() != null) {
                                plugin.getFlightEngine().grantFallImmunity(viewerId, 3_500L);
                            }
                        }
                    }
                    if (curDist <= baseRadius * 2.2) {
                        world.spawnParticle(Particle.CLOUD, live.getLocation().add(0.0, 0.6, 0.0), 10, 1.0, 0.45, 1.0, 0.07);
                    }
                }
            }, delayTicks));
        }
    }

    private static List<Location> collectEmpConductiveSparks(World world, Location center, int radius) {
        List<Location> found = new ArrayList<>();
        if (world == null || center == null || radius <= 0) {
            return found;
        }
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minAllowedY = world.getMinHeight() + 2;
        int maxAllowedY = world.getMaxHeight() - 2;
        int rSq = radius * radius;
        for (int dx = -radius; dx <= radius && found.size() < 48; dx++) {
            for (int dz = -radius; dz <= radius && found.size() < 48; dz++) {
                if (dx * dx + dz * dz > rSq) {
                    continue;
                }
                int bx = cx + dx;
                int bz = cz + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                for (int dy = -4; dy <= 7 && found.size() < 48; dy++) {
                    int by = cy + dy;
                    if (by < minAllowedY || by > maxAllowedY) {
                        continue;
                    }
                    Material mat = world.getBlockAt(bx, by, bz).getType();
                    if (isEmpConductiveMaterial(mat)) {
                        found.add(new Location(world, bx + 0.5, by + 0.75, bz + 0.5));
                    }
                }
            }
        }
        return found;
    }

    private static boolean isEmpConductiveMaterial(Material mat) {
        if (mat == null || mat.isAir()) {
            return false;
        }
        String name = mat.name();
        return name.contains("REDSTONE")
                || name.contains("COPPER")
                || name.contains("IRON")
                || name.contains("LIGHTNING_ROD")
                || mat == Material.REPEATER
                || mat == Material.COMPARATOR
                || mat == Material.OBSERVER
                || mat == Material.PISTON
                || mat == Material.STICKY_PISTON
                || mat == Material.HOPPER
                || mat == Material.DAYLIGHT_DETECTOR;
    }

    // ─────────────────────────────────────────────────────────────────────
    // 4-zone blast physics (delegated to :common BlastCoverPhysics) & visuals
    // ─────────────────────────────────────────────────────────────────────

    private ImpactMode resolveEffectiveMode(WarheadClass type, ImpactMode requested, Location loc) {
        if (type == null || type.isAlwaysSafe()) {
            return ImpactMode.SAFE;
        }
        if (loc == null || loc.getWorld() == null) {
            return ImpactMode.SAFE;
        }
        if (plugin.isWorldForcedSafe(loc.getWorld().getName())) {
            return ImpactMode.SAFE;
        }
        return requested != null ? requested : ImpactMode.SAFE;
    }

    /**
     * 4-zone inverse-square blast damage, impulse, thermal flash, and radiation delegated to
     * {@link BlastCoverPhysics}. Strictly does nothing in {@link ImpactMode#SAFE}.
     */
    private void applyRealisticBlastDamage(
            Location epicenter,
            double blastRadius,
            double peakDamage,
            double maxKnockback,
            boolean thermal,
            boolean nuclearRadiation,
            boolean bypassCover,
            ImpactMode mode,
            Player initiator
    ) {
        boolean safeMode = (mode == ImpactMode.SAFE);
        World world = epicenter != null ? epicenter.getWorld() : null;
        if (safeMode || world == null || blastRadius <= 0.0 || peakDamage <= 0.0) {
            return;
        }

        double maxRange = blastRadius * BlastCoverPhysics.MAX_RANGE_MULTIPLIER;
        Vec3 epiVec = new Vec3(epicenter.getX(), epicenter.getY(), epicenter.getZ());

        for (Entity entity : world.getNearbyEntities(epicenter, maxRange, maxRange, maxRange)) {
            if (!(entity instanceof LivingEntity le) || le.isDead() || isEntityInvulnerable(le)) {
                continue;
            }
            if (le instanceof Player p) {
                if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (plugin.getFlightEngine() != null && plugin.getFlightEngine().isRidingRocket(p.getUniqueId())) {
                    continue;
                }
                if (isPlayerRegionProtected(p)) {
                    continue;
                }
            }

            Location leLoc = le.getLocation();
            double dist = leLoc.distance(epicenter);
            BlastCoverPhysics.BlastZone zone = BlastCoverPhysics.classifyZone(dist, blastRadius);
            if (zone == BlastCoverPhysics.BlastZone.OUT_OF_RANGE) {
                continue;
            }

            double cover = bypassCover
                    ? BlastCoverPhysics.COVER_EXPOSED
                    : computeCoverFactor(world, epicenter, le.getEyeLocation(), maxRange + 8.0);
            double dmg = BlastCoverPhysics.computeBlastDamage(dist, blastRadius, peakDamage, cover, safeMode);

            if (dmg >= 0.5) {
                if (initiator != null && initiator.isOnline() && !initiator.equals(le)) {
                    le.damage(dmg, initiator);
                } else {
                    le.damage(dmg);
                }
            }

            // Shockwave velocity impulse attenuated by cover and distance
            if (maxKnockback > 0.0 && !le.isDead()) {
                Vec3 impulse = BlastCoverPhysics.computeShockwaveImpulse(
                        epiVec,
                        new Vec3(leLoc.getX(), leLoc.getY(), leLoc.getZ()),
                        blastRadius,
                        peakDamage,
                        maxKnockback,
                        cover,
                        safeMode
                );
                if (impulse.isFinite() && impulse.lengthSquared() > 1.0e-6) {
                    Vector push = new Vector(impulse.x(), impulse.y(), impulse.z());
                    le.setVelocity(le.getVelocity().multiply(0.35).add(push));
                }
            }

            // Thermal flash & nuclear radiation (blocked inside bunkers with cover <= 0.25)
            boolean thermalOrRadAllowed = BlastCoverPhysics.shouldApplyThermalOrRadiation(cover, safeMode);
            double zoneFrac = BlastCoverPhysics.computeZoneDamageFraction(dist, blastRadius, peakDamage);
            if (thermal && thermalOrRadAllowed && dist <= blastRadius * 1.15 && !le.isDead()) {
                int burnTicks = (int) Math.round((90.0 + 160.0 * zoneFrac) * cover);
                le.setFireTicks(Math.max(le.getFireTicks(), burnTicks));
            }

            if (le instanceof Player p && !p.isDead() && thermalOrRadAllowed) {
                if (zone == BlastCoverPhysics.BlastZone.VAPORIZATION
                        || zone == BlastCoverPhysics.BlastZone.SEVERE_BLAST
                        || zone == BlastCoverPhysics.BlastZone.SHOCKWAVE) {
                    int nauseaTicks = (int) Math.round(70.0 + 90.0 * zoneFrac);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, nauseaTicks, 0, true, false, false));
                    if (zone == BlastCoverPhysics.BlastZone.VAPORIZATION || zone == BlastCoverPhysics.BlastZone.SEVERE_BLAST) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 45, 0, true, false, false));
                    }
                }
                if (nuclearRadiation) {
                    int radTicks = (zone != BlastCoverPhysics.BlastZone.FALLOUT_EDGE) ? 120 : 75;
                    p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, radTicks, 0, true, true, true));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, radTicks, 0, true, false, false));
                }
            }
        }
    }

    /**
     * Line-of-sight bunker/cover ray-march delegated to {@link BlastCoverPhysics#computeCoverFactor}.
     */
    private static double computeCoverFactor(World world, Location epicenter, Location eyeLoc, double maxDist) {
        if (world == null || epicenter == null || eyeLoc == null || !world.equals(eyeLoc.getWorld())) {
            return BlastCoverPhysics.COVER_EXPOSED;
        }
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        Vec3 epi = new Vec3(epicenter.getX(), epicenter.getY(), epicenter.getZ());
        Vec3 eye = new Vec3(eyeLoc.getX(), eyeLoc.getY(), eyeLoc.getZ());
        return BlastCoverPhysics.computeCoverFactor(epi, eye, maxDist, (bx, by, bz) -> {
            if (by < minY || by >= maxY) {
                return 0.0;
            }
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                return 0.0;
            }
            Material mat = world.getBlockAt(bx, by, bz).getType();
            if (mat.isAir() || isVaporizableFoliage(mat)) {
                return 0.0;
            }
            if (mat.isOccluding()) {
                return 1.0;
            }
            return mat.isSolid() ? 0.5 : 0.0;
        });
    }

    private static final MethodHandle ENTITY_INVULNERABLE_HANDLE = resolveEntityInvulnerableHandle();

    private static MethodHandle resolveEntityInvulnerableHandle() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        MethodType boolReturn = MethodType.methodType(boolean.class);
        // Prefer Paper 26.x Entity#isMarkedInvulnerable() with 1.21.4 fallback to Entity#isInvulnerable().
        try {
            return lookup.findVirtual(Entity.class, "isMarkedInvulnerable", boolReturn);
        } catch (NoSuchMethodException | IllegalAccessException ignored) {
            try {
                return lookup.findVirtual(Entity.class, "isInvulnerable", boolReturn);
            } catch (NoSuchMethodException | IllegalAccessException ignoredFallback) {
                return null;
            }
        }
    }

    private static boolean isEntityInvulnerable(Entity entity) {
        if (entity == null || ENTITY_INVULNERABLE_HANDLE == null) {
            return false;
        }
        try {
            return (boolean) ENTITY_INVULNERABLE_HANDLE.invokeExact(entity);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isAffectedByKineticForce(LivingEntity le, ImpactMode mode) {
        if (mode == ImpactMode.SAFE || le == null || le.isDead() || isEntityInvulnerable(le)) {
            return false;
        }
        if (le instanceof Player p) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                return false;
            }
            if (plugin.getFlightEngine() != null && plugin.getFlightEngine().isRidingRocket(p.getUniqueId())) {
                return false;
            }
            if (isPlayerRegionProtected(p)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isStandingOnSolidGround(Player player) {
        Location feet = player.getLocation();
        World w = feet.getWorld();
        if (w == null || Math.abs(player.getVelocity().getY()) >= 0.09) {
            return false;
        }
        int bx = feet.getBlockX();
        int bz = feet.getBlockZ();
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) {
            return false;
        }
        int by = (int) Math.floor(feet.getY() - 0.12);
        if (by < w.getMinHeight() || by >= w.getMaxHeight()) {
            return false;
        }
        return w.getBlockAt(bx, by, bz).getType().isSolid();
    }

    private void applySingularityModifiers(Player player) {
        if (player == null) {
            return;
        }
        singularityAffectedPlayers.add(player.getUniqueId());
        setTransientModifier(player, Attribute.GRAVITY, singularityGravityKey, -0.96, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        setTransientModifier(player, Attribute.SAFE_FALL_DISTANCE, singularitySafeFallKey, 500.0, AttributeModifier.Operation.ADD_NUMBER);
    }

    private void removeSingularityModifiers(UUID playerUuid, boolean grantFallGrace) {
        if (playerUuid == null) {
            return;
        }
        singularityAffectedPlayers.remove(playerUuid);
        Player p = Bukkit.getPlayer(playerUuid);
        if (p != null) {
            removeModifier(p, Attribute.GRAVITY, singularityGravityKey);
            removeModifier(p, Attribute.SAFE_FALL_DISTANCE, singularitySafeFallKey);
            p.setFallDistance(0.0f);
        }
        if (grantFallGrace && plugin.getFlightEngine() != null) {
            plugin.getFlightEngine().grantFallImmunity(playerUuid, 6_000L);
        }
    }

    private List<FlungChunk> spawnFlungDebris(World world, Location epicenter, int count, TrackedEffect fx, double velocityScale) {
        List<FlungChunk> chunks = new ArrayList<>(count);
        Material[] mats = sampleLocalSurfaceMaterials(world, epicenter);
        double vScale = Math.max(0.65, Math.min(2.2, velocityScale));
        int lifeTicks = (int) Math.round(48 * Math.min(1.45, Math.max(0.95, vScale)));
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count + ThreadLocalRandom.current().nextDouble(-0.25, 0.25);
            double horizSpeed = (0.35 + ThreadLocalRandom.current().nextDouble() * 0.65) * vScale;
            double upSpeed = (0.65 + ThreadLocalRandom.current().nextDouble() * 0.65) * vScale;
            Material m = (i % 4 == 0) ? Material.MAGMA_BLOCK : mats[i % mats.length];
            Location start = epicenter.clone().add(Math.cos(ang) * 1.4, 1.0, Math.sin(ang) * 1.4);
            BlockDisplay bd = spawnFxDisplay(world, start, m, m == Material.MAGMA_BLOCK, 5.5f, 2);
            fx.addDisplay(bd);
            float scale = 0.58f + (float) ThreadLocalRandom.current().nextDouble() * 0.68f;
            setCenteredTransform(bd, 0f, 0f, 0f, scale, scale, scale, IDENTITY, 1);
            chunks.add(new FlungChunk(bd, start, new Vector(Math.cos(ang) * horizSpeed, upSpeed, Math.sin(ang) * horizSpeed), scale, lifeTicks));
        }
        return chunks;
    }

    private static void tickFlungDebris(World world, List<FlungChunk> chunks) {
        Iterator<FlungChunk> it = chunks.iterator();
        while (it.hasNext()) {
            FlungChunk c = it.next();
            c.ticksLeft--;
            if (c.ticksLeft <= 0 || !c.display.isValid()) {
                RocketModelRig.safeRemoveEntity(c.display);
                it.remove();
                continue;
            }
            c.velocity.setY(c.velocity.getY() - 0.065);
            c.pos.add(c.velocity);
            c.rot.mul(new Quaternionf().fromAxisAngleRad(c.spinAxis, 0.22f));
            c.display.teleport(c.pos);
            setCenteredTransform(c.display, 0f, 0f, 0f, c.scale, c.scale, c.scale, c.rot, 2);
            if (c.ticksLeft % 3 == 0) {
                world.spawnParticle(Particle.SMOKE, c.pos, 1, 0.1, 0.1, 0.1, 0.01);
            }
            if (c.ticksLeft < 40
                    && world.isChunkLoaded(c.pos.getBlockX() >> 4, c.pos.getBlockZ() >> 4)
                    && c.pos.getBlock().getType().isSolid()) {
                world.spawnParticle(Particle.CLOUD, c.pos, 3, 0.3, 0.15, 0.3, 0.02);
                RocketModelRig.safeRemoveEntity(c.display);
                it.remove();
            }
        }
    }

    private static Material[] sampleLocalSurfaceMaterials(World world, Location center) {
        List<Material> sampled = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx += 2) {
            for (int dz = -2; dz <= 2; dz += 2) {
                int bx = center.getBlockX() + dx;
                int bz = center.getBlockZ() + dz;
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }
                Block b = world.getBlockAt(bx, Math.max(world.getMinHeight() + 1, center.getBlockY() - 1), bz);
                Material m = b.getType();
                if (m.isSolid() && m.isOccluding() && !PROTECTED_MATERIALS.contains(m)) {
                    sampled.add(m);
                }
            }
        }
        if (sampled.isEmpty()) {
            return new Material[]{Material.COBBLED_DEEPSLATE, Material.STONE, Material.DIRT, Material.BLACKSTONE};
        }
        return sampled.toArray(new Material[0]);
    }

    private static void spawnHarmlessFirework(World world, Location loc, Color primary, Color fade, FireworkEffect.Type type) {
        Firework fw = world.spawn(loc, Firework.class, f -> {
            f.setPersistent(false);
            f.addScoreboardTag(RocketModelRig.FX_TAG);
            f.setSilent(false);
            FireworkMeta meta = f.getFireworkMeta();
            meta.clearEffects();
            meta.setPower(0);
            meta.addEffect(FireworkEffect.builder()
                    .with(type)
                    .withColor(primary)
                    .withFade(fade)
                    .trail(true)
                    .flicker(true)
                    .build());
            f.setFireworkMeta(meta);
        });
        fw.detonate();
    }

    private static BlockDisplay spawnFxDisplay(
            World world,
            Location anchor,
            Material mat,
            boolean emissive,
            float viewRange,
            int interpDuration
    ) {
        Location clean = new Location(world, anchor.getX(), anchor.getY(), anchor.getZ(), 0.0f, 0.0f);
        return world.spawn(clean, BlockDisplay.class, bd -> {
            bd.setPersistent(false);
            bd.addScoreboardTag(RocketModelRig.FX_TAG);
            bd.setBlock(mat.createBlockData());
            bd.setTeleportDuration(2);
            bd.setInterpolationDuration(interpDuration);
            bd.setInterpolationDelay(0);
            bd.setViewRange(viewRange);
            bd.setShadowRadius(0.0f);
            bd.setShadowStrength(0.0f);
            bd.setBrightness(emissive ? FULL_BRIGHT : SOLID_SHADER_BRIGHT);
            bd.setDisplayWidth(MIN_CULL_BOX);
            bd.setDisplayHeight(MIN_CULL_BOX);
        });
    }

    private static void setCenteredTransform(
            BlockDisplay bd,
            float cx, float cy, float cz,
            float sx, float sy, float sz,
            Quaternionf rot,
            int interpDuration
    ) {
        if (bd == null || !bd.isValid()) {
            return;
        }
        Vector3f half = new Vector3f(sx * 0.5f, sy * 0.5f, sz * 0.5f).rotate(rot);
        Vector3f tr = new Vector3f(cx, cy, cz).sub(half);
        Transformation tf = new Transformation(tr, rot, new Vector3f(sx, sy, sz), IDENTITY);
        bd.setInterpolationDelay(0);
        bd.setInterpolationDuration(interpDuration);
        bd.setTransformation(tf);
        updateCullBoundsIfChanged(bd, tf);
    }

    private static void updateCullBoundsIfChanged(Display d, Transformation tf) {
        if (d == null || tf == null) {
            return;
        }
        Vector3f sc = tf.getScale();
        Vector3f tr = tf.getTranslation();
        float maxScale = Math.max(Math.abs(sc.x), Math.max(Math.abs(sc.y), Math.abs(sc.z)));
        float offsetMag = Math.max(Math.abs(tr.x), Math.max(Math.abs(tr.y), Math.abs(tr.z)));
        float desired = Math.max(MIN_CULL_BOX, Math.min(MAX_CULL_BOX, maxScale * 2.2f + offsetMag * 1.5f + 1.5f));
        if (Math.abs(d.getDisplayWidth() - desired) > 0.75f) {
            d.setDisplayWidth(desired);
        }
        if (Math.abs(d.getDisplayHeight() - desired) > 0.75f) {
            d.setDisplayHeight(desired);
        }
    }

    static long packBlockKey(int x, int y, int z) {
        return OverlappingRollbackOwnership.packBlockKey(x, y, z);
    }

    private static double hashNoise(int x, int y, int z) {
        long h = x * 374761393L + y * 668265263L + z * 2147483647L;
        h = (h ^ (h >>> 13)) * 1274126177L;
        return ((h ^ (h >>> 16)) & 0xFFFFL) / 65535.0;
    }

    private static void setTransientModifier(
            Player player,
            Attribute attribute,
            NamespacedKey key,
            double amount,
            AttributeModifier.Operation op
    ) {
        try {
            AttributeInstance inst = player.getAttribute(attribute);
            if (inst == null) {
                return;
            }
            inst.removeModifier(key);
            inst.addTransientModifier(new AttributeModifier(key, amount, op));
        } catch (Throwable ignored) {
        }
    }

    private static void removeModifier(Player player, Attribute attribute, NamespacedKey key) {
        try {
            AttributeInstance inst = player.getAttribute(attribute);
            if (inst != null) {
                inst.removeModifier(key);
            }
        } catch (Throwable ignored) {
        }
    }
}
