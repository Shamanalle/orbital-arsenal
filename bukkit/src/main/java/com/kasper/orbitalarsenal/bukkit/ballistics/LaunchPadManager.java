package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.compat.PlayerRestrictionAdapter;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.model.WarheadProfile;
import io.papermc.paper.event.entity.EntityLoadCrossbowEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.scheduler.BukkitTask;

/**
 * Manages the full lifecycle of 3D OrbitalArsenal launch pads:
 * <ul>
 *     <li>Placement validation (optional region protection, restriction adapter, arena/orbit bans,
 *     3x3 solid support + sky clearance, single-use anti-dupe tokens);</li>
 *     <li>Paper Moonrise-safe Display/Interaction lifecycle ({@link #isPadChunkReady(World, int, int)},
 *     {@link EntitiesLoadEvent}/{@link EntitiesUnloadEvent} reconciliation, per-pad scoreboard tags,
 *     orphan sweeping without duplicating entities in {@code HIDDEN} chunks);</li>
 *     <li>Missile loading/unloading, {@link WarheadProfile} enable/cooldown/economy enforcement,
 *     bow/crossbow missile firing guards;</li>
 *     <li>Crew boarding (up to 4 astronauts) and warhead riding;</li>
 *     <li>Cinematic pre-launch countdown (cryogenic venting, umbilical tower retraction, ignition trench
 *     exhaust, per-viewer BossBar &amp; telemetry) handing off seamlessly to {@link RocketFlightEngine};</li>
 *     <li>ABM Dome automatic radar interception and EMP countdown jamming.</li>
 * </ul>
 */
public final class LaunchPadManager implements Listener {

    private static final int MAX_SPACECRAFT_CREW = 4;
    private static final double MAX_BOARD_DISTANCE = 14.0;
    private static final double MAX_WAIT_DISTANCE = 22.0;
    private static final Set<String> ALWAYS_BLOCKED_ARENAS = Set.of(
            "events", "duel_arena", "pvp_arena", "ffa_arena"
    );

    private static final String ORBIT_FX_TAG = "orbitalarsenal_orbit_fx";
    private static final double PAD_SWEEP_RADIUS_XZ = 5.5;
    private static final double PAD_SWEEP_HALF_Y = 7.5;
    private static final double PAD_SWEEP_CENTER_Y_OFFSET = 4.5;

    private final OrbitalArsenalPlugin plugin;
    private final Map<String, PadRuntime> runtimes = new ConcurrentHashMap<>();
    private final Map<UUID, String> interactionToPadId = new ConcurrentHashMap<>();
    private BukkitTask ambientTask;
    private long ambientTickCounter = 0L;

    private static final class PadRuntime {
        final String padId;
        RocketModelRig.PadVisual padVisual;
        RocketModelRig.RocketVisual mountedRocketVisual;
        final List<UUID> crewUuids = new ArrayList<>();
        UUID riderUuid;
        CountdownState countdown;
        BukkitTask towerReturnTask;

        PadRuntime(String padId) {
            this.padId = padId;
        }
    }

    private static final class CountdownState {
        final String padId;
        final UUID initiatorUuid;
        final String initiatorName;
        final boolean adminInitiator;
        final WarheadClass rocketType;
        final ImpactMode impactMode;
        final Location launchOrigin;
        final Location targetLocation;
        final UUID targetPlayerUuid;
        final UUID interceptorTargetFlightId;
        final int totalTicks;
        int ticksRemaining;
        int lastAnnouncedSecond = Integer.MAX_VALUE;
        boolean ignitionPlayed = false;
        boolean towerStarted = false;
        boolean chunkTicketHeld = false;
        final Map<UUID, BossBar> bossBars = new HashMap<>();
        BukkitTask task;

        CountdownState(
                String padId,
                Player initiator,
                boolean adminInitiator,
                WarheadClass rocketType,
                ImpactMode impactMode,
                Location launchOrigin,
                Location targetLocation,
                UUID targetPlayerUuid,
                UUID interceptorTargetFlightId,
                int totalSeconds
        ) {
            this.padId = padId;
            this.initiatorUuid = initiator != null ? initiator.getUniqueId() : null;
            this.initiatorName = initiator != null ? initiator.getName() : "Server";
            this.adminInitiator = adminInitiator;
            this.rocketType = rocketType;
            this.impactMode = impactMode;
            this.launchOrigin = launchOrigin.clone();
            this.targetLocation = targetLocation != null ? targetLocation.clone() : null;
            this.targetPlayerUuid = targetPlayerUuid;
            this.interceptorTargetFlightId = interceptorTargetFlightId;
            this.totalTicks = Math.max(20, totalSeconds * 20);
            this.ticksRemaining = this.totalTicks;
        }
    }

    public LaunchPadManager(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Localization & Styling Helpers
    // ─────────────────────────────────────────────────────────────────────

    private String tr(CommandSender viewer, String en, String ru) {
        return plugin.getMessageService().isRussian(viewer) ? ru : en;
    }

    private String shortTitle(CommandSender viewer, WarheadClass wc) {
        return plugin.getMessageService().warheadShortTitle(viewer, wc);
    }

    private String displayName(CommandSender viewer, WarheadClass wc) {
        return plugin.getMessageService().warheadDisplayName(viewer, wc);
    }

    private TextColor accentColor(WarheadClass wc) {
        return wc != null ? ChatUi.parseColor(wc.accentHex(), ChatUi.GOLD) : ChatUi.GOLD;
    }

    private String formatCooldownRemaining(CommandSender viewer, long remainingMs) {
        long totalSeconds = Math.max(1L, (remainingMs + 999L) / 1000L);
        if (totalSeconds >= 60L) {
            long mins = totalSeconds / 60L;
            long secs = totalSeconds % 60L;
            if (secs > 0L) {
                return tr(viewer, mins + "m " + secs + "s", mins + " мин " + secs + " с");
            }
            return tr(viewer, mins + "m", mins + " мин");
        }
        return tr(viewer, totalSeconds + "s", totalSeconds + " с");
    }

    // ─────────────────────────────────────────────────────────────────────
    // Manager Lifecycle & Orphaned Display Entity Reconciliation
    // ─────────────────────────────────────────────────────────────────────

    public void start() {
        String orbitWorldName = plugin.getOrbitWorldName();
        for (World world : Bukkit.getWorlds()) {
            if (world != null && !world.getName().equalsIgnoreCase(orbitWorldName)) {
                purgeOrphanedWorldDisplays(world, true);
            }
        }

        for (RocketDataStore.PadRecord pad : plugin.getDataStore().getAllPads()) {
            ensurePadVisualIfLoaded(pad);
        }

        if (ambientTask != null) {
            ambientTask.cancel();
        }
        this.ambientTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAmbient, 10L, 5L);
    }

    public void shutdown() {
        abortAllCountdowns();
        if (ambientTask != null) {
            ambientTask.cancel();
            ambientTask = null;
        }
        for (PadRuntime rt : new ArrayList<>(runtimes.values())) {
            cleanupRuntimeVisuals(rt);
            rt.crewUuids.clear();
            rt.riderUuid = null;
        }
        runtimes.clear();
        interactionToPadId.clear();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Bow / Crossbow Missile Firing Guards
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityShootBow(EntityShootBowEvent event) {
        if (plugin.getItemCatalog().isRocketPluginItem(event.getConsumable())) {
            event.setCancelled(true);
            if (event.getEntity() instanceof Player player) {
                player.sendActionBar(Component.text(
                        tr(player,
                                "▸ Missiles cannot be fired from a bow — load them into a Launch Pad",
                                "▸ Боевую ракету нельзя выпускать из лука — зарядите её в Пусковой комплекс"),
                        ChatUi.GOLD));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityLoadCrossbow(EntityLoadCrossbowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        RocketItemCatalog catalog = plugin.getItemCatalog();
        ItemStack crossbow = event.getCrossbow();
        if (crossbow != null && crossbow.hasItemMeta() && crossbow.getItemMeta() instanceof CrossbowMeta cmeta) {
            for (ItemStack charged : cmeta.getChargedProjectiles()) {
                if (catalog.isRocketPluginItem(charged)) {
                    event.setCancelled(true);
                    player.sendActionBar(Component.text(
                            tr(player,
                                    "▸ Missiles cannot be loaded into a crossbow — use a Launch Pad",
                                    "▸ Боевую ракету нельзя заряжать в арбалет — используйте Пусковой комплекс"),
                            ChatUi.GOLD));
                    return;
                }
            }
        }
        ItemStack selectedAmmo = findVanillaCrossbowAmmo(player, event.getHand());
        if (selectedAmmo != null && catalog.isRocketPluginItem(selectedAmmo)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text(
                    tr(player,
                            "▸ Missiles cannot be loaded into a crossbow — use a Launch Pad",
                            "▸ Боевую ракету нельзя заряжать в арбалет — используйте Пусковой комплекс"),
                    ChatUi.GOLD));
        }
    }

    private static ItemStack findVanillaCrossbowAmmo(Player player, EquipmentSlot crossbowHand) {
        PlayerInventory inv = player.getInventory();
        ItemStack otherHand = crossbowHand == EquipmentSlot.OFF_HAND
                ? inv.getItemInMainHand()
                : inv.getItemInOffHand();
        if (isCrossbowHandAmmo(otherHand)) {
            return otherHand;
        }
        for (int slot = 0; slot < 36; slot++) {
            ItemStack st = inv.getItem(slot);
            if (isArrowAmmo(st)) {
                return st;
            }
        }
        return null;
    }

    private static boolean isCrossbowHandAmmo(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        Material t = stack.getType();
        return t == Material.ARROW
                || t == Material.SPECTRAL_ARROW
                || t == Material.TIPPED_ARROW
                || t == Material.FIREWORK_ROCKET;
    }

    private static boolean isArrowAmmo(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        Material t = stack.getType();
        return t == Material.ARROW || t == Material.SPECTRAL_ARROW || t == Material.TIPPED_ARROW;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Paper Moonrise Chunk & Entity Lifecycle Reconciliation
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        World world = chunk.getWorld();
        if (world == null || world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return;
        }
        int cx = chunk.getX();
        int cz = chunk.getZ();

        // Defer by 1 tick so Paper Moonrise transitions the chunk & ChunkEntitySlices into active state
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!isPadChunkReady(world, cx, cz)) {
                return;
            }
            Chunk readyChunk = world.getChunkAt(cx, cz);
            purgeOrphanedChunkDisplays(readyChunk, false);
            for (RocketDataStore.PadRecord pad : plugin.getDataStore().getPadsInWorld(world.getName())) {
                if ((pad.blockX() >> 4) == cx && (pad.blockZ() >> 4) == cz) {
                    ensurePadVisualIfLoaded(pad);
                }
            }
            if (plugin.getFlightEngine() != null) {
                plugin.getFlightEngine().onChunkLoaded(world, cx, cz);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        Chunk chunk = event.getChunk();
        World world = chunk.getWorld();
        if (world == null || world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return;
        }
        int cx = chunk.getX();
        int cz = chunk.getZ();
        if (!isPadChunkReady(world, cx, cz)) {
            return;
        }
        purgeOrphanedChunkDisplays(chunk, false);
        for (RocketDataStore.PadRecord pad : plugin.getDataStore().getPadsInWorld(world.getName())) {
            if ((pad.blockX() >> 4) == cx && (pad.blockZ() >> 4) == cz) {
                ensurePadVisualIfLoaded(pad);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesUnload(EntitiesUnloadEvent event) {
        Chunk chunk = event.getChunk();
        World world = chunk.getWorld();
        if (world == null || world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return;
        }
        int cx = chunk.getX();
        int cz = chunk.getZ();
        Set<UUID> protectedCountdownUuids = new HashSet<>();
        for (RocketDataStore.PadRecord pad : plugin.getDataStore().getPadsInWorld(world.getName())) {
            if ((pad.blockX() >> 4) == cx && (pad.blockZ() >> 4) == cz) {
                PadRuntime rt = runtimes.get(pad.id());
                if (rt != null) {
                    if (rt.countdown == null) {
                        cleanupRuntimeVisuals(rt);
                    } else {
                        if (rt.padVisual != null) {
                            rt.padVisual.collectEntityUuids(protectedCountdownUuids);
                        }
                        if (rt.mountedRocketVisual != null) {
                            rt.mountedRocketVisual.collectEntityUuids(protectedCountdownUuids);
                        }
                    }
                }
            }
        }
        for (Entity entity : event.getEntities()) {
            if ((entity instanceof Display || entity instanceof Interaction)
                    && RocketModelRig.hasPadEntityTag(entity)
                    && !protectedCountdownUuids.contains(entity.getUniqueId())) {
                RocketModelRig.safeRemoveEntity(entity);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        World world = chunk.getWorld();
        if (world == null) {
            return;
        }
        int cx = chunk.getX();
        int cz = chunk.getZ();
        if (plugin.getFlightEngine() != null) {
            plugin.getFlightEngine().onChunkUnloaded(world, cx, cz);
        }
        for (RocketDataStore.PadRecord pad : plugin.getDataStore().getPadsInWorld(world.getName())) {
            if ((pad.blockX() >> 4) == cx && (pad.blockZ() >> 4) == cz) {
                PadRuntime rt = runtimes.get(pad.id());
                if (rt != null && rt.countdown == null) {
                    cleanupRuntimeVisuals(rt);
                }
            }
        }
    }

    /**
     * Paper Moonrise-safe chunk readiness check: verifies both block chunk and
     * {@code ChunkEntitySlices} are loaded and load level is {@code BORDER}, {@code TICKING},
     * or {@code ENTITY_TICKING} so spawned Display/Interaction entities report {@code isValid() == true}.
     * Prevents infinite PadVisual duplication loops in {@code HIDDEN}/{@code INACCESSIBLE} chunks.
     */
    public static boolean isPadChunkReady(World world, int chunkX, int chunkZ) {
        if (world == null || !world.isChunkLoaded(chunkX, chunkZ)) {
            return false;
        }
        Chunk chunk = world.getChunkAt(chunkX, chunkZ);
        if (!chunk.isLoaded() || !chunk.isEntitiesLoaded()) {
            return false;
        }
        Chunk.LoadLevel level = chunk.getLoadLevel();
        return level == Chunk.LoadLevel.BORDER
                || level == Chunk.LoadLevel.TICKING
                || level == Chunk.LoadLevel.ENTITY_TICKING;
    }

    private Set<UUID> collectAllProtectedEntityUuids() {
        Set<UUID> protectedUuids = new HashSet<>(RocketModelRig.collectAllTrackedVisualUuids());
        protectedUuids.addAll(interactionToPadId.keySet());
        for (PadRuntime rt : runtimes.values()) {
            if (rt == null) {
                continue;
            }
            if (rt.padVisual != null) {
                rt.padVisual.collectEntityUuids(protectedUuids);
            }
            if (rt.mountedRocketVisual != null) {
                rt.mountedRocketVisual.collectEntityUuids(protectedUuids);
            }
        }
        return protectedUuids;
    }

    private boolean isSafeForLegacyFxSweep() {
        boolean warheadActive = plugin.getWarheadEngine() != null && plugin.getWarheadEngine().hasActiveEffects();
        boolean flightActive = plugin.getFlightEngine() != null && plugin.getFlightEngine().getActiveFlightCount() > 0;
        return !warheadActive && !flightActive;
    }

    private boolean removeIfOrphanedPadOrLegacyEntity(
            Entity entity,
            String specificPadId,
            Set<UUID> protectedUuids,
            boolean allowLegacyUntaggedSweep,
            boolean ignoreMinAgeForLegacy
    ) {
        if (entity == null || entity.isDead()) {
            return false;
        }
        if (!(entity instanceof Display || entity instanceof Interaction)) {
            return false;
        }
        UUID uuid = entity.getUniqueId();
        if (protectedUuids.contains(uuid)) {
            return false;
        }
        if (plugin.getFlightEngine() != null && plugin.getFlightEngine().isCargoPodInteraction(uuid)) {
            return false;
        }
        Set<String> tags = entity.getScoreboardTags();
        if (tags.contains(ORBIT_FX_TAG) || tags.contains(RocketModelRig.ORBIT_SAT_TAG)) {
            return false;
        }

        String specificTag = (specificPadId != null && !specificPadId.isBlank())
                ? RocketModelRig.padIdTag(specificPadId)
                : null;
        if (specificTag != null && !specificTag.isBlank() && tags.contains(specificTag)) {
            RocketModelRig.safeRemoveEntity(entity);
            return true;
        }
        if (RocketModelRig.hasPadEntityTag(entity)) {
            RocketModelRig.safeRemoveEntity(entity);
            return true;
        }
        if (allowLegacyUntaggedSweep && tags.contains(RocketModelRig.FX_TAG)) {
            // Preserve active 2-second Star Flare bolt (SEA_LANTERN BlockDisplay without pad tags)
            if (!ignoreMinAgeForLegacy
                    && entity instanceof BlockDisplay bd
                    && bd.getBlock().getMaterial() == Material.SEA_LANTERN
                    && bd.getTicksLived() < 60) {
                return false;
            }
            RocketModelRig.safeRemoveEntity(entity);
            return true;
        }
        return false;
    }

    private int purgeOrphanedChunkDisplays(Chunk chunk, boolean ignoreMinAgeForLegacy) {
        if (chunk == null || !chunk.isLoaded() || !chunk.isEntitiesLoaded()) {
            return 0;
        }
        World world = chunk.getWorld();
        if (world == null || world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return 0;
        }
        Set<UUID> protectedUuids = collectAllProtectedEntityUuids();
        boolean allowLegacy = isSafeForLegacyFxSweep();
        int removed = 0;
        for (Entity entity : chunk.getEntities()) {
            if (removeIfOrphanedPadOrLegacyEntity(entity, null, protectedUuids, allowLegacy, ignoreMinAgeForLegacy)) {
                removed++;
            }
        }
        return removed;
    }

    private int purgeOrphanedWorldDisplays(World world, boolean ignoreMinAgeForLegacy) {
        if (world == null || world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return 0;
        }
        Set<UUID> protectedUuids = collectAllProtectedEntityUuids();
        boolean allowLegacy = isSafeForLegacyFxSweep();
        int removed = 0;
        for (Entity entity : world.getEntities()) {
            if (removeIfOrphanedPadOrLegacyEntity(entity, null, protectedUuids, allowLegacy, ignoreMinAgeForLegacy)) {
                removed++;
            }
        }
        return removed;
    }

    /**
     * Sweeps orphaned Display/Interaction entities around a launch pad origin (including neighboring chunks)
     * belonging to {@code specificPadId} or stray/untracked pad parts, never touching live neighbor pads,
     * active flights, or cargo pods.
     */
    int sweepPadAreaEntities(Location origin, String specificPadId, boolean allowLegacyOverride) {
        return sweepPadAreaEntities(origin, specificPadId, allowLegacyOverride, true);
    }

    int sweepPadAreaEntities(Location origin, String specificPadId, boolean allowLegacyOverride, boolean ignoreMinAgeForLegacy) {
        if (origin == null || origin.getWorld() == null) {
            return 0;
        }
        World world = origin.getWorld();
        if (world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return 0;
        }
        Set<UUID> protectedUuids = collectAllProtectedEntityUuids();
        boolean allowLegacy = allowLegacyOverride && isSafeForLegacyFxSweep();
        Location center = origin.clone().add(0.0, PAD_SWEEP_CENTER_Y_OFFSET, 0.0);
        int removed = 0;
        for (Entity entity : world.getNearbyEntities(center, PAD_SWEEP_RADIUS_XZ, PAD_SWEEP_HALF_Y, PAD_SWEEP_RADIUS_XZ)) {
            if (removeIfOrphanedPadOrLegacyEntity(entity, specificPadId, protectedUuids, allowLegacy, ignoreMinAgeForLegacy)) {
                removed++;
            }
        }
        return removed;
    }

    /**
     * Self-healing cleanup when a player interacts with an orphaned pad Interaction entity.
     */
    public boolean cleanupOrphanedPadInteraction(Entity clicked) {
        if (!(clicked instanceof Interaction) || clicked.isDead()) {
            return false;
        }
        World world = clicked.getWorld();
        if (world == null || world.getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return false;
        }
        UUID uuid = clicked.getUniqueId();
        if (interactionToPadId.containsKey(uuid)) {
            return false;
        }
        if (plugin.getFlightEngine() != null && plugin.getFlightEngine().isCargoPodInteraction(uuid)) {
            return false;
        }
        Set<String> tags = clicked.getScoreboardTags();
        if (tags.contains(ORBIT_FX_TAG)
                || tags.contains(RocketModelRig.ORBIT_SAT_TAG)
                || (!tags.contains(RocketModelRig.FX_TAG) && !RocketModelRig.hasPadEntityTag(clicked))) {
            return false;
        }
        Set<UUID> protectedUuids = collectAllProtectedEntityUuids();
        if (protectedUuids.contains(uuid)) {
            return false;
        }
        int swept = sweepPadAreaEntities(clicked.getLocation(), null, true);
        RocketModelRig.safeRemoveEntity(clicked);
        return swept > 0 || clicked.isDead();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Launch Pad Placement & Dismantling
    // ─────────────────────────────────────────────────────────────────────

    public RocketDataStore.PadRecord placePad(Player player, Location rawLocation, UUID tokenId) {
        if (player == null || !player.isOnline() || rawLocation == null || rawLocation.getWorld() == null) {
            return null;
        }
        PlayerRestrictionAdapter restrictions = plugin.getRestrictionAdapter();
        boolean isAdmin = plugin.isAdmin(player);

        if (!restrictions.isAuthenticated(player)) {
            player.sendMessage(plugin.getMessageService().text(player, "restrictions.not_authenticated", ChatUi.CORAL));
            return null;
        }
        if (!isAdmin) {
            if (!restrictions.isBypassed(player) && restrictions.isInPvpCombat(player)) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ You cannot deploy a launch pad while in PvP combat.",
                                "✖ Нельзя разворачивать пусковой комплекс во время боя."),
                        ChatUi.CORAL));
                return null;
            }
            if (restrictions.isRestrictedCreative(player)) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ Switch to Survival mode to deploy a launch pad.",
                                "✖ Переключитесь в режим Выживания, чтобы установить пусковой комплекс."),
                        ChatUi.CORAL));
                return null;
            }
        }

        World world = rawLocation.getWorld();
        String worldLower = world.getName().toLowerCase(Locale.ROOT);
        if (isArenaOrOrbitWorld(worldLower)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Launch pads cannot be deployed in arenas or the orbital sector.",
                            "✖ В аренах и орбитальном секторе установка пусковых комплексов запрещена."),
                    ChatUi.CORAL));
            return null;
        }
        if (!isAdmin && plugin.isWorldBlockedForPads(world.getName())) {
            player.sendMessage(plugin.getMessageService().text(player, "errors.world_blocked", ChatUi.CORAL));
            return null;
        }

        int bx = rawLocation.getBlockX();
        int by = rawLocation.getBlockY();
        int bz = rawLocation.getBlockZ();

        if (by < world.getMinHeight() + 2 || by > world.getMaxHeight() - 12) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Choose an open site at a suitable altitude.",
                            "✖ Выберите открытую площадку на подходящей высоте."),
                    ChatUi.CORAL));
            return null;
        }

        // Prevent overlapping nearby launch pads (minimum 5-block spacing)
        for (RocketDataStore.PadRecord existing : plugin.getDataStore().getPadsInWorld(world.getName())) {
            if (Math.abs(existing.blockX() - bx) <= 4
                    && Math.abs(existing.blockZ() - bz) <= 4
                    && Math.abs(existing.blockY() - by) <= 6) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ Too close to another launch pad (minimum 5 blocks apart).",
                                "✖ Слишком близко к другому пусковому комплексу (минимум 5 блоков)."),
                        ChatUi.CORAL));
                return null;
            }
        }

        // Optional region protection check across the entire 3x3 pad footprint for non-admins
        if (!isAdmin && plugin.isWorldGuardCheckEnabled()) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Location check = new Location(world, bx + dx + 0.5, by, bz + dz + 0.5);
                    if (!plugin.getRegionProtectionAdapter().canBuildAt(player, check)) {
                        player.sendMessage(Component.text(
                                tr(player,
                                        "✖ You do not have build permission in this protected region.",
                                        "✖ У вас нет прав на строительство в этой защищённой зоне."),
                                ChatUi.CORAL));
                        return null;
                    }
                }
            }
        }

        // Validate flat 3x3 solid base, 3x3x4 clearance, and 10-block vertical launch shaft
        String clearanceError = validateClearance3x3(player, world, bx, by, bz);
        if (clearanceError != null) {
            player.sendMessage(Component.text("✖ " + clearanceError, ChatUi.CORAL));
            return null;
        }

        // Anti-dupe check and single-use UUID token consumption
        if (!isAdmin) {
            if (tokenId == null || !plugin.getDataStore().consumeToken(tokenId, RocketItemCatalog.KIND_LAUNCH_PAD)) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ This launch pad module has already been used or is invalid.",
                                "✖ Этот экземпляр пускового комплекса уже использован или недействителен."),
                        ChatUi.CORAL));
                return null;
            }
        } else if (tokenId != null) {
            plugin.getDataStore().consumeToken(tokenId, RocketItemCatalog.KIND_LAUNCH_PAD);
        }

        String padId = plugin.getDataStore().generatePadId();
        float snappedYaw = snapCardinalYaw(player.getLocation().getYaw());
        RocketDataStore.PadRecord record = new RocketDataStore.PadRecord(
                padId,
                player.getUniqueId(),
                player.getName(),
                world.getName(),
                bx,
                by,
                bz,
                snappedYaw,
                System.currentTimeMillis()
        );
        plugin.getDataStore().putPad(record);
        plugin.getDataStore().saveStateSync();

        ensurePadVisualIfLoaded(record);
        Location origin = record.getOriginLocation();
        if (origin != null) {
            world.playSound(origin, Sound.BLOCK_ANVIL_PLACE, SoundCategory.BLOCKS, 0.9f, 0.85f);
            world.playSound(origin, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 0.85f, 0.95f);
            world.spawnParticle(Particle.CLOUD, origin.clone().add(0.0, 0.4, 0.0), 18, 1.1, 0.25, 1.1, 0.03);
        }

        player.sendMessage(ChatUi.header("", tr(player, "Launch Pad", "Пусковой комплекс"), record.id()));
        player.sendMessage(ChatUi.rail(tr(player, "Site", "Площадка"), record.coordsSummary(), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(
                tr(player, "Controls", "Управление"),
                tr(player, "Right-click with missile to load · Empty hand for console",
                        "ПКМ ракетой — зарядка · ПКМ рукой — пульт"),
                ChatUi.SAND));
        plugin.getSoundUtil().playUiSuccess(player);
        return record;
    }

    public boolean pickupPad(Player player, String padId) {
        if (player == null || padId == null) {
            return false;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Launch pad not found.", "✖ Пусковой комплекс не найден."),
                    ChatUi.CORAL));
            return false;
        }
        if (!canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can dismantle this launch pad.",
                            "✖ Демонтировать комплекс может только его владелец или администратор."),
                    ChatUi.CORAL));
            return false;
        }
        if (isCountdownActive(padId)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Cannot dismantle a launch pad during an active countdown.",
                            "✖ Нельзя демонтировать комплекс во время предстартового отсчёта."),
                    ChatUi.CORAL));
            return false;
        }

        Location origin = pad.getOriginLocation();

        // Safely unload any mounted missile before dismantling
        if (pad.loadedRocket() != null) {
            unloadMissile(player, padId);
        }

        // Remove from store first so no deferred chunk task or event can respawn the pad visual
        plugin.getDataStore().removePad(padId);
        plugin.getDataStore().saveStateSync();

        PadRuntime rt = runtimes.remove(padId);
        interactionToPadId.values().removeIf(id -> padId.equals(id));
        if (rt != null) {
            rt.crewUuids.clear();
            rt.riderUuid = null;
            cleanupRuntimeVisuals(rt);
        }

        // Sweep all pad entities across its AABB (including adjacent chunks and stray parts)
        sweepPadAreaEntities(origin, padId, true);
        if (origin != null && origin.getWorld() != null && plugin.isEnabled()) {
            Location followUpOrigin = origin.clone();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.getDataStore().getPad(padId) == null) {
                    sweepPadAreaEntities(followUpOrigin, padId, true);
                }
            }, 2L);
        }

        // Issue a fresh single-use launch pad item back to the player
        UUID freshToken = plugin.getDataStore().issueToken(
                RocketItemCatalog.KIND_LAUNCH_PAD, null, null, player.getUniqueId()
        );
        RocketItemCatalog.giveOrDrop(player, plugin.getItemCatalog().createLaunchPad(freshToken));

        if (origin != null && origin.getWorld() != null) {
            origin.getWorld().playSound(origin, Sound.BLOCK_PISTON_CONTRACT, SoundCategory.BLOCKS, 0.9f, 0.85f);
            origin.getWorld().spawnParticle(Particle.CLOUD, origin.clone().add(0.0, 0.5, 0.0), 14, 0.9, 0.3, 0.9, 0.02);
        }
        player.sendMessage(Component.text(
                tr(player,
                        "✔ Launch pad " + padId + " dismantled and returned to your inventory.",
                        "✔ Пусковой комплекс " + padId + " демонтирован и возвращён в инвентарь."),
                ChatUi.MINT));
        plugin.getSoundUtil().playUiSuccess(player);
        return true;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Loading & Unloading Missiles
    // ─────────────────────────────────────────────────────────────────────

    public boolean loadMissile(Player player, String padId, WarheadClass type, ImpactMode requestedMode, UUID tokenId) {
        if (player == null || padId == null || type == null) {
            return false;
        }
        PlayerRestrictionAdapter restrictions = plugin.getRestrictionAdapter();
        boolean isAdmin = plugin.isAdmin(player);

        if (!restrictions.isAuthenticated(player)) {
            player.sendMessage(plugin.getMessageService().text(player, "restrictions.not_authenticated", ChatUi.CORAL));
            return false;
        }
        if (!isAdmin && restrictions.isRestrictedCreative(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Missiles cannot be loaded in Creative mode.",
                            "✖ Нельзя заряжать ракеты в творческом режиме."),
                    ChatUi.CORAL));
            return false;
        }

        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Launch pad not found.", "✖ Пусковой комплекс не найден."),
                    ChatUi.CORAL));
            return false;
        }
        if (!canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can load this launch pad.",
                            "✖ Заряжать этот стол может только владелец или администратор."),
                    ChatUi.CORAL));
            return false;
        }
        if (isCountdownActive(padId)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Cannot swap missiles during an active countdown.",
                            "✖ Нельзя менять ракету во время предстартового отсчёта."),
                    ChatUi.CORAL));
            return false;
        }

        // WarheadProfile enabled check (warheads.yml)
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(type);
        if (profile != null && !profile.enabled()) {
            player.sendMessage(plugin.getMessageService().text(player, "errors.warhead_disabled", ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }

        if (pad.loadedRocket() != null) {
            if (isAdmin) {
                unloadMissileInternal(player, pad, true);
            } else {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ Unload the currently mounted missile first.",
                                "✖ Сначала разрядите уже установленную ракету."),
                        ChatUi.CORAL));
                return false;
            }
        }

        ImpactMode baseMode = requestedMode != null
                ? requestedMode
                : (profile != null ? profile.defaultMode() : ImpactMode.SAFE);
        ImpactMode effectiveMode = type.effectiveMode(baseMode);
        if (plugin.isWorldForcedSafe(pad.worldName())) {
            effectiveMode = ImpactMode.SAFE;
        }

        if (!isAdmin) {
            if (tokenId == null || !plugin.getDataStore().consumeToken(tokenId, RocketItemCatalog.KIND_MISSILE)) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ This missile item has already been used or is invalid.",
                                "✖ Этот экземпляр ракеты уже использован или недействителен."),
                        ChatUi.CORAL));
                return false;
            }
        } else if (tokenId != null) {
            plugin.getDataStore().consumeToken(tokenId, RocketItemCatalog.KIND_MISSILE);
        }

        pad.setLoadedRocket(type);
        pad.setImpactMode(effectiveMode);
        pad.setLoadedTokenId(tokenId);
        plugin.getDataStore().markStateDirty();

        PadRuntime rt = ensurePadVisualIfLoaded(pad);
        if (rt != null) {
            rt.crewUuids.clear();
            rt.riderUuid = null;
            if (rt.towerReturnTask != null) {
                rt.towerReturnTask.cancel();
                rt.towerReturnTask = null;
            }
            if (rt.padVisual != null && rt.padVisual.isAlive()) {
                rt.padVisual.setTowerRetractProgress(0.0f);
                mountRocketVisual(rt, type);
                updateStatusDisplay(pad, rt);
            }
        }

        Location origin = pad.getOriginLocation();
        if (origin != null && origin.getWorld() != null) {
            origin.getWorld().playSound(origin, Sound.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.7f, 1.15f);
            origin.getWorld().playSound(origin, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 0.85f, 0.85f);
            origin.getWorld().spawnParticle(Particle.CLOUD, origin.clone().add(0.0, 1.0, 0.0), 16, 0.65, 0.8, 0.65, 0.02);
        }

        player.sendMessage(Component.text(
                tr(player,
                        "✔ Loaded onto pad " + padId + ": ",
                        "✔ На комплекс " + padId + " установлена ракета: "),
                ChatUi.MINT).append(Component.text(displayName(player, type), accentColor(type))));
        plugin.getSoundUtil().playUiSuccess(player);
        return true;
    }

    public boolean unloadMissile(Player player, String padId) {
        if (player == null || padId == null) {
            return false;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Launch pad not found.", "✖ Пусковой комплекс не найден."),
                    ChatUi.CORAL));
            return false;
        }
        if (!canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can unload this launch pad.",
                            "✖ Разряжать стол может только владелец или администратор."),
                    ChatUi.CORAL));
            return false;
        }
        if (isCountdownActive(padId)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Cannot unload a missile during an active countdown.",
                            "✖ Нельзя разрядить ракету во время предстартового отсчёта."),
                    ChatUi.CORAL));
            return false;
        }
        if (pad.loadedRocket() == null) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ No missile is currently mounted on this launch pad.",
                            "✖ На пусковом комплексе сейчас нет ракеты."),
                    ChatUi.CORAL));
            return false;
        }
        unloadMissileInternal(player, pad, false);
        return true;
    }

    private void unloadMissileInternal(Player player, RocketDataStore.PadRecord pad, boolean silent) {
        WarheadClass oldType = pad.loadedRocket();
        ImpactMode oldMode = pad.impactMode();
        UUID originalToken = pad.loadedTokenId();

        pad.setLoadedRocket(null);
        pad.setLoadedTokenId(null);
        plugin.getDataStore().markStateDirty();

        PadRuntime rt = runtimes.get(pad.id());
        if (rt != null) {
            notifyAndClearPassengers(
                    rt,
                    "▸ Missile unloaded from the launch pad — boarding cancelled.",
                    "▸ Ракета снята с пускового стола — посадка отменена."
            );
            if (rt.mountedRocketVisual != null) {
                rt.mountedRocketVisual.remove();
                rt.mountedRocketVisual = null;
            }
            updateStatusDisplay(pad, rt);
        }

        // Clean refund of the original single-use token
        boolean refundedItem = false;
        if (originalToken != null) {
            plugin.getDataStore().unconsumeToken(originalToken);
            RocketItemCatalog.giveOrDrop(player, plugin.getItemCatalog().createMissile(oldType, oldMode, originalToken));
            refundedItem = true;
        }

        if (!silent) {
            String title = shortTitle(player, oldType);
            if (refundedItem) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Unloaded " + title + " and returned it to your inventory.",
                                "✔ Ракета " + title + " снята и возвращена в ваш инвентарь."),
                        ChatUi.MINT));
            } else {
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Unloaded " + title + " from the launch pad.",
                                "✔ Ракета " + title + " снята с пускового комплекса."),
                        ChatUi.MINT));
            }
            plugin.getSoundUtil().playUiClick(player);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Targeting, Impact Modes, ABM Defense, Crew & Rider Boarding
    // ─────────────────────────────────────────────────────────────────────

    public void setPadTargetCoords(String padId, World world, double x, double y, double z) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null || world == null) {
            return;
        }
        String label = String.format(Locale.US, "X %.0f, Z %.0f", x, z);
        pad.setTarget(world.getName(), x, y, z, label, null);
        plugin.getDataStore().markStateDirty();
        PadRuntime rt = runtimes.get(padId);
        if (rt != null) {
            updateStatusDisplay(pad, rt);
        }
    }

    public void setPadTargetPlayer(String padId, Player target) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null || target == null || !target.isOnline()) {
            return;
        }
        Location loc = target.getLocation();
        if (loc.getWorld() == null) {
            return;
        }
        pad.setTarget(
                loc.getWorld().getName(),
                loc.getX(),
                loc.getY(),
                loc.getZ(),
                tr(null, "Player " + target.getName(), "Игрок " + target.getName()),
                target.getUniqueId()
        );
        plugin.getDataStore().markStateDirty();
        PadRuntime rt = runtimes.get(padId);
        if (rt != null) {
            updateStatusDisplay(pad, rt);
        }
    }

    public void setPadImpactMode(String padId, ImpactMode mode) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null || mode == null) {
            return;
        }
        WarheadClass loaded = pad.loadedRocket();
        ImpactMode eff = loaded != null ? loaded.effectiveMode(mode) : mode;
        if (plugin.isWorldForcedSafe(pad.worldName())) {
            eff = ImpactMode.SAFE;
        }
        pad.setImpactMode(eff);
        plugin.getDataStore().markStateDirty();
        PadRuntime rt = runtimes.get(padId);
        if (rt != null) {
            updateStatusDisplay(pad, rt);
        }
    }

    public void setPadAutoDefense(Player player, String padId, boolean enabled) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            return;
        }
        if (player != null && !canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can control ABM radar settings.",
                            "✖ Управлять радаром ПВО может только владелец комплекса или администратор."),
                    ChatUi.CORAL));
            return;
        }
        pad.setAutoDefense(enabled);
        plugin.getDataStore().markStateDirty();
        PadRuntime rt = runtimes.get(padId);
        if (rt != null) {
            updateStatusDisplay(pad, rt);
        }
        if (player != null && player.isOnline()) {
            int rad = plugin.getAbmDefenseRadius();
            player.sendMessage(Component.text(
                    enabled
                            ? tr(player,
                                    "✔ ABM Dome auto-defense armed: automatic interception within " + rad + " blocks.",
                                    "✔ Режим ПВО «Купол» активирован: автоматический перехват в радиусе " + rad + " бл.")
                            : tr(player,
                                    "▸ ABM automatic interception disabled (manual launch remains available).",
                                    "▸ Автоматический перехват ПВО отключён (доступен ручной пуск)."),
                    enabled ? ChatUi.MINT : ChatUi.GOLD
            ));
            plugin.getSoundUtil().playUiClick(player);
        }
    }

    public void setPadAutoDefense(String padId, boolean enabled) {
        setPadAutoDefense(null, padId, enabled);
    }

    public void toggleCrewOrRider(Player player, String padId) {
        if (player == null || !player.isOnline() || padId == null) {
            return;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Launch pad not found.", "✖ Пусковой комплекс не найден."),
                    ChatUi.CORAL));
            return;
        }
        WarheadClass loaded = pad.loadedRocket();
        if (loaded == null) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Load a missile or spacecraft onto the pad first.",
                            "✖ Сначала зарядите ракету или корабль на пусковой стол."),
                    ChatUi.CORAL));
            return;
        }
        if (loaded.isInterceptor()) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Dome ABM interceptors cannot be ridden.",
                            "✖ Зенитная ракета-перехватчик «Купол» не предназначена для полёта верхом."),
                    ChatUi.CORAL));
            return;
        }
        if (isCountdownActive(padId)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Boarding is locked while the launch countdown is running.",
                            "✖ Посадка закрыта: уже идёт предстартовый отсчёт."),
                    ChatUi.CORAL));
            return;
        }

        PlayerRestrictionAdapter restrictions = plugin.getRestrictionAdapter();
        if (!restrictions.isAuthenticated(player)) {
            player.sendMessage(plugin.getMessageService().text(player, "restrictions.not_authenticated", ChatUi.CORAL));
            return;
        }
        if (!restrictions.isBypassed(player) && restrictions.isInPvpCombat(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ You cannot board a missile while in PvP combat.",
                            "✖ Нельзя садиться на ракету во время боя."),
                    ChatUi.CORAL));
            return;
        }

        Location origin = pad.getOriginLocation();
        if (origin == null || origin.getWorld() == null
                || !origin.getWorld().equals(player.getWorld())
                || origin.distanceSquared(player.getLocation()) > MAX_BOARD_DISTANCE * MAX_BOARD_DISTANCE) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Move closer to the launch pad (within 14 blocks).",
                            "✖ Подойдите ближе к пусковому комплексу (до 14 блоков)."),
                    ChatUi.CORAL));
            return;
        }

        PadRuntime rt = ensurePadVisualIfLoaded(pad);
        if (rt == null) {
            return;
        }
        prunePassengers(pad, rt);
        UUID pid = player.getUniqueId();
        String craftName = plugin.getCraftName();

        if (loaded.isCrewed()) {
            if (rt.crewUuids.remove(pid)) {
                player.sendMessage(Component.text(
                        tr(player,
                                "▸ You left the crew of spacecraft " + craftName + ".",
                                "▸ Вы покинули экипаж корабля «" + craftName + "»."),
                        ChatUi.GOLD));
                plugin.getSoundUtil().playUiClick(player);
            } else {
                if (rt.crewUuids.size() >= MAX_SPACECRAFT_CREW) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ All " + MAX_SPACECRAFT_CREW + " cabin seats are already occupied.",
                                    "✖ Все " + MAX_SPACECRAFT_CREW + " места в кабине корабля уже заняты."),
                            ChatUi.CORAL));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                removePlayerFromAllPads(pid);
                rt.crewUuids.add(pid);
                int seatNum = rt.crewUuids.size();
                player.showTitle(Title.title(
                        Component.text(
                                tr(player, "✦ " + craftName + " Crew", "✦ Экипаж «" + craftName + "»"),
                                ChatUi.CYAN),
                        Component.text(
                                tr(player,
                                        "Seat #" + seatNum + " of " + MAX_SPACECRAFT_CREW + " · Awaiting launch",
                                        "Место №" + seatNum + " из " + MAX_SPACECRAFT_CREW + " · Ожидание старта"),
                                ChatUi.SAND),
                        Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1600), Duration.ofMillis(350))
                ));
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Assigned to seat #" + seatNum + " aboard " + craftName + ". Stay near the pad until liftoff.",
                                "✔ Вы заняли кресло №" + seatNum + " в корабле «" + craftName + "». Оставайтесь рядом со столом до старта."),
                        ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
        } else {
            if (pid.equals(rt.riderUuid)) {
                rt.riderUuid = null;
                player.sendMessage(Component.text(
                        tr(player,
                                "▸ You dismounted from the missile hull.",
                                "▸ Вы слезли с корпуса ракеты."),
                        ChatUi.GOLD));
                plugin.getSoundUtil().playUiClick(player);
            } else if (rt.riderUuid != null) {
                Player current = Bukkit.getPlayer(rt.riderUuid);
                String who = current != null ? current.getName() : tr(player, "another player", "другой игрок");
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ " + who + " is already riding this missile.",
                                "✖ На корпусе ракеты уже сидит " + who + "."),
                        ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(player);
                return;
            } else {
                removePlayerFromAllPads(pid);
                rt.riderUuid = pid;
                player.showTitle(Title.title(
                        Component.text(tr(player, "✦ Missile Ride", "✦ Полёт верхом"), ChatUi.AMBER),
                        Component.text(
                                tr(player,
                                        "Press Shift mid-flight to deploy 3D parachute",
                                        "Shift в полёте раскроет 3D-парашют"),
                                ChatUi.SAND),
                        Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1700), Duration.ofMillis(350))
                ));
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Mounted onto " + shortTitle(player, loaded) + ". Press Shift mid-flight to eject with a parachute.",
                                "✔ Вы забрались верхом на " + shortTitle(player, loaded) + ". Нажмите Shift в полёте для катапультирования."),
                        ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
        }
        updateStatusDisplay(pad, rt);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Pre-Launch Countdown & Seamless Handoff to RocketFlightEngine
    // ─────────────────────────────────────────────────────────────────────

    public boolean startLaunchSequence(Player initiator, String padId) {
        if (padId == null) {
            return false;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            if (initiator != null) {
                initiator.sendMessage(Component.text(
                        tr(initiator, "✖ Launch pad not found.", "✖ Пусковой комплекс не найден."),
                        ChatUi.CORAL));
            }
            return false;
        }
        WarheadClass type = pad.loadedRocket();
        if (type == null) {
            if (initiator != null) {
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ No missile is loaded on this launch pad.",
                                "✖ На комплексе не установлена ракета."),
                        ChatUi.CORAL));
            }
            return false;
        }
        if (isCountdownActive(padId)) {
            if (initiator != null) {
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ Countdown is already running for this launch pad.",
                                "✖ Обратный отсчёт для этого комплекса уже запущен."),
                        ChatUi.CORAL));
            }
            return false;
        }

        // WarheadProfile enabled check (warheads.yml)
        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(type);
        if (profile != null && !profile.enabled()) {
            if (initiator != null) {
                initiator.sendMessage(plugin.getMessageService().text(initiator, "errors.warhead_disabled", ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(initiator);
            }
            return false;
        }

        boolean isAdmin = plugin.isAdmin(initiator);
        PadRuntime rt = ensurePadVisualIfLoaded(pad);
        if (rt == null) {
            if (initiator != null) {
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ The launch pad world or chunk is not currently loaded.",
                                "✖ Мир или чанк пускового комплекса сейчас не загружен."),
                        ChatUi.CORAL));
            }
            return false;
        }

        if (initiator != null) {
            PlayerRestrictionAdapter restrictions = plugin.getRestrictionAdapter();
            if (!restrictions.isAuthenticated(initiator)) {
                initiator.sendMessage(plugin.getMessageService().text(initiator, "restrictions.not_authenticated", ChatUi.CORAL));
                return false;
            }
            if (!isAdmin && restrictions.isRestrictedCreative(initiator)) {
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ Launching missiles is disabled in Creative mode.",
                                "✖ Запуск ракет в творческом режиме недоступен."),
                        ChatUi.CORAL));
                return false;
            }
            boolean isSeatedCrew = type.isCrewed() && rt.crewUuids.contains(initiator.getUniqueId());
            if (!canManagePad(initiator, pad) && !isSeatedCrew) {
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ Only the pad owner or an administrator can initiate launch.",
                                "✖ Запустить ракету может только владелец стола или администратор."),
                        ChatUi.CORAL));
                return false;
            }
        }

        if (plugin.getFlightEngine().getActiveFlightCount() >= plugin.getMaxActiveRockets()) {
            if (initiator != null) {
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ Server limit for concurrent active missiles reached. Wait a few seconds.",
                                "✖ Превышен лимит одновременно активных ракет на сервере. Подождите несколько секунд."),
                        ChatUi.CORAL));
            }
            return false;
        }

        Location origin = pad.getOriginLocation();
        if (origin == null || origin.getWorld() == null) {
            return false;
        }

        Location targetLoc = null;
        UUID targetPlayerUuid = pad.targetPlayerUuid();
        UUID interceptorTargetFlightId = null;
        if (type.isInterceptor()) {
            interceptorTargetFlightId = plugin.getFlightEngine().findNearestInterceptableFlight(origin);
            if (interceptorTargetFlightId == null) {
                if (initiator != null) {
                    initiator.sendMessage(Component.text(
                            tr(initiator,
                                    "▸ Airspace clear — Dome ABM radar detected no incoming warheads.",
                                    "▸ Воздушное пространство чисто — радар ПВО «Купол» не обнаружил входящих боеголовок."),
                            ChatUi.GOLD));
                    plugin.getSoundUtil().playUiError(initiator);
                }
                return false;
            }
        } else if (!type.isCrewed()) {
            if (!pad.hasTarget()) {
                if (initiator != null) {
                    initiator.sendMessage(Component.text(
                            tr(initiator,
                                    "✖ Set target coordinates in the pad console or with a Laser Designator first.",
                                    "✖ Сначала укажите цель в пульте или через Лазерный целеуказатель."),
                            ChatUi.CORAL));
                }
                return false;
            }
            if (targetPlayerUuid != null) {
                Player tracked = Bukkit.getPlayer(targetPlayerUuid);
                if (tracked != null && tracked.isOnline() && tracked.getWorld().equals(origin.getWorld())) {
                    targetLoc = tracked.getLocation().clone();
                }
            }
            if (targetLoc == null) {
                targetLoc = pad.getTargetLocation();
            }
            if (targetLoc == null || targetLoc.getWorld() == null || !targetLoc.getWorld().equals(origin.getWorld())) {
                if (initiator != null) {
                    initiator.sendMessage(Component.text(
                            tr(initiator,
                                    "✖ Target must be located in the same world as the launch pad.",
                                    "✖ Цель должна находиться в том же мире, что и пусковой комплекс."),
                            ChatUi.CORAL));
                }
                return false;
            }
        } else {
            // Ensure the orbital world is ready before spacecraft liftoff
            plugin.getSpaceOrbitManager().ensureOrbitWorldReady();
            prunePassengers(pad, rt);
            if (rt.crewUuids.isEmpty() && initiator != null && initiator.getWorld().equals(origin.getWorld())
                    && initiator.getLocation().distanceSquared(origin) <= MAX_BOARD_DISTANCE * MAX_BOARD_DISTANCE) {
                rt.crewUuids.add(initiator.getUniqueId());
            }
        }

        // Per-player per-warhead cooldown enforcement (warheads.yml, non-admins)
        String cooldownKey = "launch_" + type.id();
        if (profile != null && profile.cooldownSeconds() > 0 && initiator != null && !isAdmin) {
            long remainingMs = plugin.getDataStore().getActivityCooldownRemainingMillis(initiator.getUniqueId(), cooldownKey);
            if (remainingMs > 0L) {
                String timeStr = formatCooldownRemaining(initiator, remainingMs);
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ Launch cooldown active for " + shortTitle(initiator, type) + ": wait " + timeStr + ".",
                                "✖ Перезарядка запуска " + shortTitle(initiator, type) + ": подождите " + timeStr + "."),
                        ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(initiator);
                return false;
            }
        }

        // Optional Vault launch cost enforcement (warheads.yml, non-admins)
        if (profile != null && profile.launchCost() > 0.0 && initiator != null && !isAdmin && plugin.isEconomyAvailable()) {
            double cost = profile.launchCost();
            if (!plugin.withdrawCurrency(initiator, cost)) {
                String formattedCost = plugin.formatCurrency(cost);
                String formattedBal = plugin.formatCurrency(plugin.getPlayerBalance(initiator));
                initiator.sendMessage(Component.text(
                        tr(initiator,
                                "✖ Insufficient funds to launch " + shortTitle(initiator, type)
                                        + ": requires " + formattedCost + " (balance: " + formattedBal + ").",
                                "✖ Недостаточно средств для запуска " + shortTitle(initiator, type)
                                        + ": требуется " + formattedCost + " (баланс: " + formattedBal + ")."),
                        ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(initiator);
                return false;
            }
            initiator.sendMessage(Component.text(
                    tr(initiator,
                            "▸ Launch fee deducted: " + plugin.formatCurrency(cost) + ".",
                            "▸ Списан пусковой сбор: " + plugin.formatCurrency(cost) + "."),
                    ChatUi.GOLD));
        }

        // Record per-player warhead cooldown once all preconditions & payment succeed
        if (profile != null && profile.cooldownSeconds() > 0 && initiator != null && !isAdmin) {
            plugin.getDataStore().setActivityCooldown(
                    initiator.getUniqueId(),
                    cooldownKey,
                    profile.cooldownSeconds() * 1000L
            );
        }

        // Ensure mounted 3D missile visual exists on the pad
        if (rt.mountedRocketVisual == null || !rt.mountedRocketVisual.isAlive()) {
            mountRocketVisual(rt, type);
        }

        ImpactMode effMode = type.effectiveMode(pad.impactMode());
        if (plugin.isWorldForcedSafe(origin.getWorld().getName())) {
            effMode = ImpactMode.SAFE;
        }

        int countdownSecs = type.isInterceptor()
                ? 1
                : ((isAdmin && initiator != null && initiator.isSneaking())
                        ? plugin.getQuickCountdownSeconds()
                        : plugin.getCountdownSeconds());

        CountdownState state = new CountdownState(
                padId,
                initiator,
                isAdmin,
                type,
                effMode,
                rt.padVisual != null ? rt.padVisual.getRocketMountLocation() : origin.clone().add(0.0, 0.44, 0.0),
                targetLoc,
                targetPlayerUuid,
                interceptorTargetFlightId,
                countdownSecs
        );
        rt.countdown = state;
        origin.getWorld().addPluginChunkTicket(origin.getBlockX() >> 4, origin.getBlockZ() >> 4, plugin);
        state.chunkTicketHeld = true;
        if (rt.padVisual != null && rt.padVisual.isAlive()) {
            rt.padVisual.setCountdownGlow(true, 0.0f);
        }
        attachCountdownBossBar(rt, state, countdownSecs);

        // Alert siren and nearby broadcast
        if (type.isInterceptor()) {
            if (initiator != null) {
                plugin.getSoundUtil().playLock(initiator, origin);
            }
            plugin.getSoundUtil().playIgnition(origin, 160.0);
        } else {
            plugin.getSoundUtil().playSiren(origin, 175.0);
        }
        broadcastCountdownStart(pad, rt, state, countdownSecs);

        state.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tickCountdown(pad, rt, state), 1L, 1L);
        return true;
    }

    private void tickCountdown(RocketDataStore.PadRecord pad, PadRuntime rt, CountdownState state) {
        if (rt.countdown != state) {
            cancelCountdown(state);
            return;
        }
        World world = state.launchOrigin.getWorld();
        if (world == null) {
            rt.countdown = null;
            cancelCountdown(state);
            return;
        }

        state.ticksRemaining--;
        int secsLeft = (int) Math.ceil(state.ticksRemaining / 20.0);
        updateCountdownBossBar(state);
        if (rt.padVisual != null && rt.padVisual.isAlive()) {
            float glowProg = Math.max(0.0f, Math.min(1.0f, 1.0f - ((float) state.ticksRemaining / (float) state.totalTicks)));
            rt.padVisual.setCountdownGlow(true, glowProg);
        }

        // Per-second countdown telemetry (ActionBar, Title on final 3s, tone pulse)
        if (secsLeft > 0 && secsLeft < state.lastAnnouncedSecond) {
            state.lastAnnouncedSecond = secsLeft;
            plugin.getSoundUtil().playCountdownTick(state.launchOrigin, 90.0, secsLeft);
            sendCountdownTelemetry(state, rt, secsLeft);
            updateStatusDisplay(pad, rt);
        }

        // T-6..T-3s: cryogenic liquid oxygen venting along the rocket hull
        if (state.ticksRemaining <= 120 && state.ticksRemaining > 50 && state.ticksRemaining % 4 == 0) {
            double h = state.rocketType.heightBlocks();
            for (int side = 0; side < 2; side++) {
                double ang = (state.ticksRemaining * 0.17) + side * Math.PI;
                double ox = Math.cos(ang) * 0.85;
                double oz = Math.sin(ang) * 0.85;
                world.spawnParticle(
                        Particle.CLOUD,
                        state.launchOrigin.getX() + ox,
                        state.launchOrigin.getY() + h * (0.42 + side * 0.16),
                        state.launchOrigin.getZ() + oz,
                        0,
                        ox * 0.12,
                        -0.05,
                        oz * 0.12,
                        1.0
                );
            }
            if (state.ticksRemaining == 100) {
                world.playSound(state.launchOrigin, Sound.BLOCK_LAVA_EXTINGUISH, SoundCategory.BLOCKS, 0.85f, 1.35f);
            }
        }

        // T-3.5s: smooth umbilical mast retraction (38 deg) and clamp release
        if (state.ticksRemaining <= 70 && rt.padVisual != null && rt.padVisual.isAlive()) {
            if (!state.towerStarted) {
                state.towerStarted = true;
                world.playSound(state.launchOrigin, Sound.BLOCK_PISTON_CONTRACT, SoundCategory.BLOCKS, 1.0f, 0.72f);
                world.playSound(state.launchOrigin, Sound.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.85f, 0.55f);
                world.playSound(state.launchOrigin, Sound.BLOCK_IRON_TRAPDOOR_OPEN, SoundCategory.BLOCKS, 0.9f, 0.62f);
            }
            float progress = Math.min(1.0f, (70 - state.ticksRemaining) / 50.0f);
            rt.padVisual.setTowerRetractProgress(progress);
            if (state.ticksRemaining % 4 == 0) {
                world.spawnParticle(Particle.CLOUD, state.launchOrigin.clone().add(0.0, 3.2, 0.0), 4, 0.45, 0.6, 0.45, 0.03);
            }
        }

        // T-2.5s: main engine ignition and exhaust plume from flame trenches
        if (state.ticksRemaining <= 50) {
            if (!state.ignitionPlayed) {
                state.ignitionPlayed = true;
                plugin.getSoundUtil().playIgnition(state.launchOrigin, 210.0);
                RocketModelRig.spawnFlash(
                        world, state.launchOrigin.clone().add(0.0, 0.5, 0.0),
                        1, 0.0, 0.0, 0.0, Color.fromRGB(255, 224, 130)
                );
            }
            float ignitionThrust = Math.max(0.08f, Math.min(1.0f, (50.0f - state.ticksRemaining) / 44.0f));
            if (rt.mountedRocketVisual != null && rt.mountedRocketVisual.isAlive()) {
                rt.mountedRocketVisual.setThrustIntensity(ignitionThrust);
            }
            spawnIgnitionPlume(world, state.launchOrigin, (50 - state.ticksRemaining) / 50.0);
            if (state.ticksRemaining == 30 || state.ticksRemaining == 14 || state.ticksRemaining == 4) {
                RocketModelRig.spawnFlash(
                        world, state.launchOrigin.clone().add(0.0, 0.45, 0.0),
                        1, 0.0, 0.0, 0.0, Color.fromRGB(255, 196, 104)
                );
            }
            // T-2..T-0s: 4-way flame-trench exhaust jets
            if (state.ticksRemaining <= 40 && state.ticksRemaining % 2 == 0) {
                double trenchVel = 0.30 + ignitionThrust * 0.28;
                double[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (double[] d : dirs) {
                    world.spawnParticle(
                            Particle.FLAME,
                            state.launchOrigin.getX() + d[0] * 1.15,
                            state.launchOrigin.getY() + 0.14,
                            state.launchOrigin.getZ() + d[1] * 1.15,
                            0,
                            d[0] * trenchVel,
                            0.05,
                            d[1] * trenchVel,
                            1.0
                    );
                    world.spawnParticle(
                            Particle.CAMPFIRE_SIGNAL_SMOKE,
                            state.launchOrigin.getX() + d[0] * 1.55,
                            state.launchOrigin.getY() + 0.20,
                            state.launchOrigin.getZ() + d[1] * 1.55,
                            0,
                            d[0] * (trenchVel * 0.92),
                            0.08,
                            d[1] * (trenchVel * 0.92),
                            1.0
                    );
                }
            }
            if (state.ticksRemaining == 16) {
                world.playSound(state.launchOrigin, Sound.ENTITY_RAVAGER_ROAR, SoundCategory.MASTER, 1.15f, 0.52f);
            }
        }

        // Rapid corner strobe flashing during countdown
        if (rt.padVisual != null && rt.padVisual.isAlive() && state.ticksRemaining % 4 == 0) {
            rt.padVisual.setStrobeLit((state.ticksRemaining / 4) % 2 == 0);
        }

        if (state.ticksRemaining <= 0) {
            completeLaunchHandoff(pad, rt, state);
        }
    }

    private void completeLaunchHandoff(RocketDataStore.PadRecord pad, PadRuntime rt, CountdownState state) {
        cancelCountdown(state);
        rt.countdown = null;
        if (rt.padVisual != null && rt.padVisual.isAlive()) {
            rt.padVisual.setCountdownGlow(false, 0.0f);
        }

        // Seamlessly transfer live 3D visual ownership to RocketFlightEngine without flicker
        RocketModelRig.RocketVisual handoffVisual = rt.mountedRocketVisual;
        rt.mountedRocketVisual = null;

        // Gather eligible crew or missile rider
        List<Player> crewList = new ArrayList<>();
        Player rider = null;
        World world = state.launchOrigin.getWorld();

        if (state.rocketType.isCrewed()) {
            for (UUID uid : new ArrayList<>(rt.crewUuids)) {
                Player p = Bukkit.getPlayer(uid);
                if (isEligibleForLiftoff(p, world, state.launchOrigin, 28.0)) {
                    crewList.add(p);
                    plugin.allowOrbitEntry(p.getUniqueId(), 150_000L);
                }
            }
        } else if (rt.riderUuid != null) {
            Player r = Bukkit.getPlayer(rt.riderUuid);
            if (isEligibleForLiftoff(r, world, state.launchOrigin, 24.0)) {
                rider = r;
            }
        }
        rt.crewUuids.clear();
        rt.riderUuid = null;

        // Clear loaded slot on pad
        pad.setLoadedRocket(null);
        pad.setLoadedTokenId(null);
        plugin.getDataStore().markStateDirty();

        // Liftoff blast flash & exhaust cloud
        if (world != null) {
            RocketModelRig.spawnFlash(
                    world, state.launchOrigin.clone().add(0.0, 0.55, 0.0),
                    1, 0.0, 0.0, 0.0, Color.fromRGB(255, 232, 160)
            );
            world.spawnParticle(Particle.EXPLOSION_EMITTER, state.launchOrigin.clone().add(0.0, 0.4, 0.0), 1, 0.2, 0.2, 0.2, 0.0);
            world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, state.launchOrigin.clone().add(0.0, 0.5, 0.0), 42, 2.2, 0.45, 2.2, 0.08);
            world.spawnParticle(Particle.FLAME, state.launchOrigin.clone().add(0.0, 0.3, 0.0), 48, 1.3, 0.35, 1.3, 0.15);
            world.spawnParticle(Particle.LAVA, state.launchOrigin.clone().add(0.0, 0.4, 0.0), 20, 1.6, 0.4, 1.6, 0.1);
        }

        // Refresh tracked player target coordinates right at liftoff
        Location finalTarget = state.targetLocation;
        if (!state.rocketType.isCrewed() && state.targetPlayerUuid != null && world != null) {
            Player tracked = Bukkit.getPlayer(state.targetPlayerUuid);
            if (tracked != null && tracked.isOnline() && tracked.getWorld().equals(world)) {
                finalTarget = tracked.getLocation().clone();
            }
        }

        // Smoothly raise umbilical mast back to vertical 4s after liftoff
        scheduleTowerReturn(pad, rt);
        updateStatusDisplay(pad, rt);

        UUID statOwner = state.initiatorUuid != null ? state.initiatorUuid : pad.ownerUuid();
        if (statOwner != null) {
            plugin.getDataStore().incrementLaunches(statOwner);
        }

        if (state.rocketType.isInterceptor()) {
            plugin.getFlightEngine().launchInterceptor(
                    pad,
                    state.launchOrigin,
                    state.interceptorTargetFlightId,
                    handoffVisual,
                    statOwner
            );
            return;
        }

        plugin.getFlightEngine().launchFromPad(
                pad,
                state.launchOrigin,
                finalTarget,
                state.targetPlayerUuid,
                crewList,
                rider,
                handoffVisual,
                state.rocketType,
                state.impactMode,
                state.initiatorUuid
        );
    }

    /**
     * ABM Dome automatic radar interception: scans for an armed {@link WarheadClass#INTERCEPTOR} pad
     * with {@code autoDefense == true} within {@code abmDefenseRadius} and launches an interceptor immediately.
     */
    public boolean tryAutoIntercept(
            World world,
            Location missilePos,
            Location missileTarget,
            WarheadClass incomingType,
            UUID targetFlightId
    ) {
        if (world == null || targetFlightId == null || incomingType == null || !incomingType.isInterceptableStrike()) {
            return false;
        }
        WarheadProfile abmProfile = plugin.getConfigService().getWarheadProfile(WarheadClass.INTERCEPTOR);
        if (abmProfile != null && !abmProfile.enabled()) {
            return false;
        }
        double defenseRad = plugin.getAbmDefenseRadius();
        double defenseRadSq = defenseRad * defenseRad;

        RocketDataStore.PadRecord bestPad = null;
        double bestDistSq = Double.MAX_VALUE;

        for (RocketDataStore.PadRecord pad : plugin.getDataStore().getPadsInWorld(world.getName())) {
            if (pad.loadedRocket() != WarheadClass.INTERCEPTOR || !pad.autoDefense()) {
                continue;
            }
            if (isCountdownActive(pad.id())) {
                continue;
            }
            Location padLoc = pad.getOriginLocation();
            if (padLoc == null) {
                continue;
            }
            double distToTargetSq = missileTarget != null && world.equals(missileTarget.getWorld())
                    ? horizontalDistSq(padLoc, missileTarget)
                    : Double.MAX_VALUE;
            double distToPosSq = missilePos != null && world.equals(missilePos.getWorld())
                    ? horizontalDistSq(padLoc, missilePos)
                    : Double.MAX_VALUE;
            double minSq = Math.min(distToTargetSq, distToPosSq);
            if (minSq <= defenseRadSq && minSq < bestDistSq) {
                bestDistSq = minSq;
                bestPad = pad;
            }
        }

        if (bestPad == null) {
            return false;
        }
        if (ThreadLocalRandom.current().nextDouble() > plugin.getAbmInterceptProbability()) {
            return false;
        }

        Location origin = bestPad.getOriginLocation();
        if (origin == null) {
            return false;
        }
        world.addPluginChunkTicket(origin.getBlockX() >> 4, origin.getBlockZ() >> 4, plugin);
        PadRuntime rt = ensurePadVisualIfLoaded(bestPad);

        RocketModelRig.RocketVisual handoffVisual = null;
        Location mountLoc = origin.clone().add(0.0, 0.44, 0.0);
        if (rt != null) {
            handoffVisual = rt.mountedRocketVisual;
            rt.mountedRocketVisual = null;
            if (handoffVisual != null && handoffVisual.isAlive()) {
                handoffVisual.setThrustIntensity(1.0f);
            }
            if (rt.padVisual != null && rt.padVisual.isAlive()) {
                mountLoc = rt.padVisual.getRocketMountLocation();
                rt.padVisual.setTowerRetractProgress(1.0f);
                rt.padVisual.setStrobeLit(true);
            }
        }

        bestPad.setLoadedRocket(null);
        bestPad.setLoadedTokenId(null);
        plugin.getDataStore().markStateDirty();
        if (bestPad.ownerUuid() != null) {
            plugin.getDataStore().incrementLaunches(bestPad.ownerUuid());
        }

        // ABM radar siren & hot interceptor liftoff burst
        plugin.getSoundUtil().playSiren(origin, 95.0);
        plugin.getSoundUtil().playIgnition(origin, 130.0);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, mountLoc, 1, 0.2, 0.2, 0.2, 0.0);
        world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, mountLoc, 22, 1.1, 0.4, 1.1, 0.06);
        world.spawnParticle(Particle.FLAME, mountLoc, 28, 0.7, 0.3, 0.7, 0.14);

        for (Player p : world.getPlayers()) {
            boolean isOwner = bestPad.ownerUuid() != null && bestPad.ownerUuid().equals(p.getUniqueId());
            if (isOwner || p.getLocation().distanceSquared(origin) <= 130.0 * 130.0) {
                plugin.getSoundUtil().playLock(p, origin);
                p.sendMessage(ChatUi.header(
                        "",
                        tr(p, "Dome ABM Defense", "Система ПВО «Купол»"),
                        tr(p, "Automatic Intercept", "Автоматический перехват")
                ));
                p.sendMessage(ChatUi.rail(
                        tr(p, "Threat", "Угроза"),
                        shortTitle(p, incomingType) + tr(p,
                                " · Interceptor launched from " + bestPad.id(),
                                " · Пуск перехватчика с " + bestPad.id()),
                        ChatUi.MINT
                ));
            }
        }

        if (rt != null) {
            scheduleTowerReturn(bestPad, rt);
            updateStatusDisplay(bestPad, rt);
        }
        try {
            world.removePluginChunkTicket(origin.getBlockX() >> 4, origin.getBlockZ() >> 4, plugin);
        } catch (Throwable ignored) {
        }

        plugin.getFlightEngine().launchInterceptor(
                bestPad,
                mountLoc,
                targetFlightId,
                handoffVisual,
                bestPad.ownerUuid()
        );
        return true;
    }

    /**
     * Suppresses active non-admin pre-launch countdowns inside an EMP Eclipse blast radius
     * without destroying the mounted missile on the pad.
     */
    public int jamCountdownsInRadius(Location epicenter, double radius, Player empInitiator) {
        if (epicenter == null || epicenter.getWorld() == null || radius <= 0.0) {
            return 0;
        }
        double radSq = radius * radius;
        UUID empUid = empInitiator != null ? empInitiator.getUniqueId() : null;
        int jammed = 0;

        for (PadRuntime rt : runtimes.values()) {
            CountdownState st = rt.countdown;
            if (st == null || st.adminInitiator) {
                continue;
            }
            if (st.launchOrigin.getWorld() == null || !st.launchOrigin.getWorld().equals(epicenter.getWorld())) {
                continue;
            }
            if (empUid != null && empUid.equals(st.initiatorUuid)) {
                continue;
            }
            if (st.launchOrigin.distanceSquared(epicenter) > radSq) {
                continue;
            }

            cancelCountdown(st);
            rt.countdown = null;
            if (rt.mountedRocketVisual != null && rt.mountedRocketVisual.isAlive()) {
                rt.mountedRocketVisual.setThrustIntensity(0.0f);
            }
            if (rt.padVisual != null && rt.padVisual.isAlive()) {
                rt.padVisual.setCountdownGlow(false, 0.0f);
                rt.padVisual.setTowerRetractProgress(0.0f);
            }
            RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(rt.padId);
            if (pad != null) {
                updateStatusDisplay(pad, rt);
            }
            notifyAndClearPassengers(
                    rt,
                    "⚠ EMP Eclipse jammed launch pad " + rt.padId + " — launch aborted!",
                    "⚠ ЭМИ «Затмение» подавил автоматику пускового комплекса " + rt.padId + " — пуск прерван!"
            );
            if (st.initiatorUuid != null) {
                Player initPlayer = Bukkit.getPlayer(st.initiatorUuid);
                if (initPlayer != null && initPlayer.isOnline()) {
                    initPlayer.sendMessage(Component.text(
                            tr(initPlayer,
                                    "⚠ EMP Eclipse disabled launch automation on pad " + rt.padId + "!",
                                    "⚠ ЭМИ-импульс «Затмение» отключил пусковую автоматику стола " + rt.padId + "!"),
                            ChatUi.CORAL));
                }
            }
            jammed++;
        }
        return jammed;
    }

    private static double horizontalDistSq(Location a, Location b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    private void scheduleTowerReturn(RocketDataStore.PadRecord pad, PadRuntime rt) {
        if (rt.towerReturnTask != null) {
            rt.towerReturnTask.cancel();
        }
        final int[] step = {0};
        rt.towerReturnTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (rt.countdown != null || rt.padVisual == null || !rt.padVisual.isAlive()
                    || plugin.getDataStore().getPad(rt.padId) == null || runtimes.get(rt.padId) != rt) {
                if (rt.towerReturnTask != null) {
                    rt.towerReturnTask.cancel();
                    rt.towerReturnTask = null;
                }
                return;
            }
            step[0]++;
            float progress = Math.max(0.0f, 1.0f - (step[0] / 20.0f));
            rt.padVisual.setTowerRetractProgress(progress);
            if (progress <= 0.001f) {
                rt.padVisual.setTowerRetractProgress(0.0f);
                rt.towerReturnTask.cancel();
                rt.towerReturnTask = null;
                updateStatusDisplay(pad, rt);
            }
        }, 80L, 2L);
    }

    public void abortAllCountdowns() {
        for (PadRuntime rt : runtimes.values()) {
            if (rt.countdown != null) {
                CountdownState st = rt.countdown;
                cancelCountdown(st);
                rt.countdown = null;
                if (rt.mountedRocketVisual != null && rt.mountedRocketVisual.isAlive()) {
                    rt.mountedRocketVisual.setThrustIntensity(0.0f);
                }
                if (rt.padVisual != null && rt.padVisual.isAlive()) {
                    rt.padVisual.setCountdownGlow(false, 0.0f);
                    rt.padVisual.setTowerRetractProgress(0.0f);
                }
                RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(rt.padId);
                if (pad != null) {
                    updateStatusDisplay(pad, rt);
                }
                notifyAndClearPassengers(
                        rt,
                        "⚠ Pre-launch countdown aborted.",
                        "⚠ Предстартовый отсчёт экстренно прерван."
                );
            }
        }
    }

    private void cancelCountdown(CountdownState state) {
        if (state == null) {
            return;
        }
        if (state.task != null) {
            state.task.cancel();
            state.task = null;
        }
        clearCountdownBossBar(state);
        if (state.chunkTicketHeld && state.launchOrigin != null && state.launchOrigin.getWorld() != null) {
            state.chunkTicketHeld = false;
            try {
                state.launchOrigin.getWorld().removePluginChunkTicket(
                        state.launchOrigin.getBlockX() >> 4,
                        state.launchOrigin.getBlockZ() >> 4,
                        plugin
                );
            } catch (Throwable ignored) {
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Public Accessors & Utilities for GUI / InteractionListener
    // ─────────────────────────────────────────────────────────────────────

    public String findPadIdByInteraction(UUID interactionUuid) {
        return interactionUuid != null ? interactionToPadId.get(interactionUuid) : null;
    }

    public List<Player> getPadCrew(String padId) {
        PadRuntime rt = padId != null ? runtimes.get(padId) : null;
        if (rt == null || rt.crewUuids.isEmpty()) {
            return List.of();
        }
        List<Player> out = new ArrayList<>();
        for (UUID uid : rt.crewUuids) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                out.add(p);
            }
        }
        return out;
    }

    public Player getPadRider(String padId) {
        PadRuntime rt = padId != null ? runtimes.get(padId) : null;
        if (rt == null || rt.riderUuid == null) {
            return null;
        }
        Player p = Bukkit.getPlayer(rt.riderUuid);
        return (p != null && p.isOnline()) ? p : null;
    }

    public boolean isCountdownActive(String padId) {
        PadRuntime rt = padId != null ? runtimes.get(padId) : null;
        return rt != null && rt.countdown != null;
    }

    public boolean canManagePad(Player player, RocketDataStore.PadRecord pad) {
        if (player == null || pad == null) {
            return false;
        }
        if (plugin.isAdmin(player)) {
            return true;
        }
        return pad.ownerUuid() != null && pad.ownerUuid().equals(player.getUniqueId());
    }

    public void removePlayerFromAllPads(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        for (PadRuntime rt : runtimes.values()) {
            boolean changed = rt.crewUuids.remove(playerUuid);
            if (playerUuid.equals(rt.riderUuid)) {
                rt.riderUuid = null;
                changed = true;
            }
            if (rt.countdown != null) {
                BossBar removedBar = rt.countdown.bossBars.remove(playerUuid);
                if (removedBar != null) {
                    Player p = Bukkit.getPlayer(playerUuid);
                    if (p != null) {
                        p.hideBossBar(removedBar);
                    }
                }
            }
            if (changed) {
                RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(rt.padId);
                if (pad != null) {
                    updateStatusDisplay(pad, rt);
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Ambient Animation Loop (Cryo Venting, Strobes, Telemetry, Chunk Watch)
    // ─────────────────────────────────────────────────────────────────────

    private void tickAmbient() {
        ambientTickCounter++;
        for (RocketDataStore.PadRecord pad : plugin.getDataStore().getAllPads()) {
            World world = Bukkit.getWorld(pad.worldName());
            if (!isPadChunkReady(world, pad.blockX() >> 4, pad.blockZ() >> 4)) {
                PadRuntime rt = runtimes.get(pad.id());
                if (rt != null && rt.countdown == null && rt.padVisual != null) {
                    cleanupRuntimeVisuals(rt);
                }
                continue;
            }

            PadRuntime rt = ensurePadVisualIfLoaded(pad);
            if (rt == null || rt.padVisual == null || !rt.padVisual.isAlive()) {
                continue;
            }

            if (rt.countdown != null) {
                continue;
            }

            boolean armed = pad.loadedRocket() != null;
            boolean strobeLit = armed ? (ambientTickCounter % 4L < 2L) : (ambientTickCounter % 8L == 0L);
            rt.padVisual.setStrobeLit(strobeLit);

            // Prune crew/rider who wandered too far every 20 ticks
            if (ambientTickCounter % 4L == 0L) {
                if (prunePassengers(pad, rt)) {
                    updateStatusDisplay(pad, rt);
                }
            }

            // Cryogenic oxygen vapor cascading down the mounted rocket hull
            if (armed) {
                if (rt.mountedRocketVisual == null || !rt.mountedRocketVisual.isAlive()) {
                    mountRocketVisual(rt, pad.loadedRocket());
                }
                Location mount = rt.padVisual.getRocketMountLocation();
                double h = pad.loadedRocket().heightBlocks();
                double angle = (ambientTickCounter * 0.65) % (Math.PI * 2.0);
                double vx = Math.cos(angle) * 0.72;
                double vz = Math.sin(angle) * 0.72;
                double ventY = h * (0.35 + ThreadLocalRandom.current().nextDouble() * 0.35);
                world.spawnParticle(
                        Particle.CLOUD,
                        mount.getX() + vx,
                        mount.getY() + ventY,
                        mount.getZ() + vz,
                        0,
                        vx * 0.04,
                        -0.065,
                        vz * 0.04,
                        1.0
                );
                if (ambientTickCounter % 2L == 0L) {
                    world.spawnParticle(
                            Particle.WHITE_SMOKE,
                            mount.getX(),
                            mount.getY() + 0.35,
                            mount.getZ(),
                            2,
                            0.55,
                            0.12,
                            0.55,
                            0.015
                    );
                }
            }

            if (ambientTickCounter % 12L == 0L) {
                updateStatusDisplay(pad, rt);
            }
        }

        // Self-healing sweep of orphaned pad/legacy entities every 10 seconds
        if (ambientTickCounter % 40L == 0L) {
            String orbitWorldName = plugin.getOrbitWorldName();
            for (World world : Bukkit.getWorlds()) {
                if (world != null && !world.getName().equalsIgnoreCase(orbitWorldName)) {
                    purgeOrphanedWorldDisplays(world, false);
                }
            }
        }
    }

    private PadRuntime ensurePadVisualIfLoaded(RocketDataStore.PadRecord pad) {
        if (pad == null) {
            return null;
        }
        World world = Bukkit.getWorld(pad.worldName());
        int cx = pad.blockX() >> 4;
        int cz = pad.blockZ() >> 4;
        if (!isPadChunkReady(world, cx, cz)) {
            PadRuntime existing = runtimes.get(pad.id());
            if (existing != null && existing.countdown == null && existing.padVisual != null) {
                cleanupRuntimeVisuals(existing);
            }
            return null;
        }
        PadRuntime rt = runtimes.computeIfAbsent(pad.id(), PadRuntime::new);
        if (rt.padVisual == null || !rt.padVisual.isAlive()) {
            cleanupRuntimeVisuals(rt);
            Location origin = pad.getOriginLocation();
            if (origin == null) {
                return rt;
            }
            // Sweep any leftover entities for this pad before spawning a fresh visual rig
            sweepPadAreaEntities(origin, pad.id(), true, false);
            rt.padVisual = RocketModelRig.PadVisual.spawn(origin, pad.yaw(), pad.id());
            UUID interId = rt.padVisual.getInteractionUuid();
            if (interId != null) {
                interactionToPadId.put(interId, pad.id());
            }
            if (pad.loadedRocket() != null && rt.countdown == null) {
                mountRocketVisual(rt, pad.loadedRocket());
            }
            updateStatusDisplay(pad, rt);
        }
        return rt;
    }

    private void mountRocketVisual(PadRuntime rt, WarheadClass type) {
        if (rt.mountedRocketVisual != null) {
            rt.mountedRocketVisual.remove();
            rt.mountedRocketVisual = null;
        }
        if (rt.padVisual != null && rt.padVisual.isAlive() && type != null) {
            rt.mountedRocketVisual = RocketModelRig.RocketVisual.spawn(plugin, type, rt.padVisual.getRocketMountLocation());
        }
    }

    private void cleanupRuntimeVisuals(PadRuntime rt) {
        if (rt.towerReturnTask != null) {
            rt.towerReturnTask.cancel();
            rt.towerReturnTask = null;
        }
        if (rt.mountedRocketVisual != null) {
            rt.mountedRocketVisual.remove();
            rt.mountedRocketVisual = null;
        }
        if (rt.padVisual != null) {
            UUID interId = rt.padVisual.getInteractionUuid();
            if (interId != null) {
                interactionToPadId.remove(interId);
            }
            rt.padVisual.remove();
            rt.padVisual = null;
        }
        interactionToPadId.values().removeIf(id -> rt.padId.equals(id));
    }

    private void updateStatusDisplay(RocketDataStore.PadRecord pad, PadRuntime rt) {
        if (rt.padVisual == null || !rt.padVisual.isAlive()) {
            return;
        }
        Component line1 = Component.text(tr(null, "▋ Launch Pad ", "▋ Пусковой комплекс "), ChatUi.GOLD)
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(pad.id(), ChatUi.MUTED));

        Component line2;
        Component line3;
        Component line4;

        if (rt.countdown != null) {
            int secs = Math.max(1, (int) Math.ceil(rt.countdown.ticksRemaining / 20.0));
            line2 = Component.text(tr(null, "│ Launch ", "│ Старт "), ChatUi.SAND)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(
                            "T-" + secs + tr(null, "s · ", " с · ") + shortTitle(null, rt.countdown.rocketType),
                            ChatUi.CORAL));
            line3 = Component.text(tr(null, "│ Status ", "│ Статус "), ChatUi.SAND)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(
                            secs <= 3
                                    ? tr(null, "Engine ignition", "Зажигание двигателей")
                                    : tr(null, "Umbilical retraction", "Отвод кабель-мачты"),
                            ChatUi.GOLD));
            line4 = Component.text(
                    tr(null, "⚠ Clear the flame trench", "⚠ Отойдите от газоотвода"),
                    ChatUi.CORAL);
        } else if (pad.loadedRocket() != null) {
            WarheadClass type = pad.loadedRocket();
            line2 = Component.text(tr(null, "│ Missile ", "│ Ракета "), ChatUi.SAND)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(shortTitle(null, type), accentColor(type)));
            if (type.isCrewed()) {
                line3 = Component.text(tr(null, "│ Crew ", "│ Экипаж "), ChatUi.SAND)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(
                                rt.crewUuids.size() + " / " + MAX_SPACECRAFT_CREW + tr(null, " · Orbit", " · Орбита"),
                                ChatUi.CYAN));
            } else if (type.isInterceptor()) {
                String radarMode = pad.autoDefense()
                        ? tr(null,
                                "Auto-Intercept · " + plugin.getAbmDefenseRadius() + "m",
                                "Автоперехват · " + plugin.getAbmDefenseRadius() + " бл.")
                        : tr(null, "Manual ABM Launch", "Ручной пуск ПВО");
                line3 = Component.text(tr(null, "│ ABM Radar ", "│ Радар ПВО "), ChatUi.SAND)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(radarMode, pad.autoDefense() ? ChatUi.MINT : ChatUi.GOLD));
            } else {
                String targetStr = pad.hasTarget()
                        ? (pad.targetLabel() != null && !pad.targetLabel().isBlank()
                                ? pad.targetLabel()
                                : String.format(Locale.US, "X %.0f, Z %.0f", pad.targetX(), pad.targetZ()))
                        : tr(null, "Unset", "Не задана");
                line3 = Component.text(tr(null, "│ Target ", "│ Цель "), ChatUi.SAND)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(targetStr, pad.hasTarget() ? ChatUi.MINT : ChatUi.CORAL));
            }
            if (type.isInterceptor()) {
                line4 = Component.text(
                        tr(null, "▶ RMB · Dome ABM Console", "▶ ПКМ · Пульт ПВО «Купол»"),
                        ChatUi.MINT);
            } else {
                String riderHint = (!type.isCrewed() && rt.riderUuid != null)
                        ? tr(null, " · Rider ready", " · Всадник готов")
                        : "";
                line4 = Component.text(tr(null, "▶ RMB · Console", "▶ ПКМ · Пульт"), ChatUi.GOLD)
                        .append(Component.text("  ·  ", ChatUi.RAIL))
                        .append(Component.text(
                                tr(null, "Shift+RMB · Board", "Shift+ПКМ · Посадка") + riderHint,
                                ChatUi.CYAN));
            }
        } else {
            line2 = Component.text(tr(null, "│ Status ", "│ Статус "), ChatUi.SAND)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(null, "Awaiting payload", "Ожидает зарядки"), ChatUi.MUTED));
            line3 = Component.text(tr(null, "│ Owner ", "│ Владелец "), ChatUi.SAND)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(pad.ownerName(), ChatUi.SAND));
            line4 = Component.text(
                    tr(null, "▶ RMB with missile · Load", "▶ ПКМ ракетой · Зарядить"),
                    ChatUi.GOLD);
        }

        rt.padVisual.setStatusText(line1
                .append(Component.newline()).append(line2)
                .append(Component.newline()).append(line3)
                .append(Component.newline()).append(line4));
    }

    private boolean prunePassengers(RocketDataStore.PadRecord pad, PadRuntime rt) {
        Location origin = pad.getOriginLocation();
        if (origin == null || origin.getWorld() == null) {
            return false;
        }
        boolean changed = false;

        Iterator<UUID> it = rt.crewUuids.iterator();
        while (it.hasNext()) {
            Player p = Bukkit.getPlayer(it.next());
            if (!isEligibleForLiftoff(p, origin.getWorld(), origin, MAX_WAIT_DISTANCE)) {
                it.remove();
                changed = true;
                if (p != null && p.isOnline()) {
                    p.sendMessage(Component.text(
                            tr(p,
                                    "▸ You moved away from the launch pad — your crew seat was released.",
                                    "▸ Вы отошли от пускового комплекса — место в экипаже освобождено."),
                            ChatUi.GOLD));
                }
            }
        }
        if (rt.riderUuid != null) {
            Player r = Bukkit.getPlayer(rt.riderUuid);
            if (!isEligibleForLiftoff(r, origin.getWorld(), origin, MAX_WAIT_DISTANCE)) {
                rt.riderUuid = null;
                changed = true;
                if (r != null && r.isOnline()) {
                    r.sendMessage(Component.text(
                            tr(r,
                                    "▸ You moved away from the launch pad — missile rider slot released.",
                                    "▸ Вы отошли от пускового комплекса — место на корпусе освобождено."),
                            ChatUi.GOLD));
                }
            }
        }
        return changed;
    }

    private void notifyAndClearPassengers(PadRuntime rt, String enMessage, String ruMessage) {
        for (UUID uid : rt.crewUuids) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                p.sendMessage(Component.text(tr(p, enMessage, ruMessage), ChatUi.GOLD));
            }
        }
        if (rt.riderUuid != null) {
            Player r = Bukkit.getPlayer(rt.riderUuid);
            if (r != null && r.isOnline()) {
                r.sendMessage(Component.text(tr(r, enMessage, ruMessage), ChatUi.GOLD));
            }
        }
        rt.crewUuids.clear();
        rt.riderUuid = null;
    }

    private boolean isEligibleForLiftoff(Player p, World world, Location origin, double maxDist) {
        if (p == null || !p.isOnline() || p.isDead()) {
            return false;
        }
        if (!p.getWorld().equals(world)) {
            return false;
        }
        if (p.getLocation().distanceSquared(origin) > maxDist * maxDist) {
            return false;
        }
        PlayerRestrictionAdapter restrictions = plugin.getRestrictionAdapter();
        if (!restrictions.isAuthenticated(p)) {
            return false;
        }
        return restrictions.isBypassed(p) || !restrictions.isInPvpCombat(p);
    }

    private void attachCountdownBossBar(PadRuntime rt, CountdownState state, int totalSecs) {
        Set<UUID> targets = new HashSet<>();
        if (state.initiatorUuid != null) {
            targets.add(state.initiatorUuid);
        }
        targets.addAll(rt.crewUuids);
        if (rt.riderUuid != null) {
            targets.add(rt.riderUuid);
        }
        for (UUID uid : targets) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                Component title = Component.text(
                        tr(p, "▸ Launch " + shortTitle(p, state.rocketType) + " ",
                                "▸ Пуск «" + shortTitle(p, state.rocketType) + "» "),
                        ChatUi.GOLD)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(
                                tr(p, "Countdown T-" + totalSecs + "s", "Отсчёт T-" + totalSecs + " с"),
                                ChatUi.MINT));
                BossBar bar = BossBar.bossBar(title, 0.0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
                p.showBossBar(bar);
                state.bossBars.put(uid, bar);
            }
        }
    }

    private void updateCountdownBossBar(CountdownState state) {
        if (state.bossBars.isEmpty()) {
            return;
        }
        float progress = Math.max(0.0f, Math.min(1.0f, 1.0f - ((float) state.ticksRemaining / (float) state.totalTicks)));
        int secsLeft = Math.max(1, (int) Math.ceil(state.ticksRemaining / 20.0));
        BossBar.Color color = secsLeft <= 2 ? BossBar.Color.RED : BossBar.Color.YELLOW;

        for (Map.Entry<UUID, BossBar> entry : state.bossBars.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            BossBar bar = entry.getValue();
            String stageText = secsLeft <= 2
                    ? tr(p, "Engine ignition", "Зажигание ЖРД")
                    : (secsLeft <= 4
                            ? tr(p, "Mast retraction", "Отвод мачты")
                            : tr(p, "Preparation", "Подготовка"));
            bar.progress(progress);
            bar.color(color);
            bar.name(
                    Component.text("▸ " + shortTitle(p, state.rocketType) + " ", ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(
                                    "T-" + secsLeft + tr(p, "s ", " с "),
                                    secsLeft <= 2 ? ChatUi.CORAL : ChatUi.MINT))
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(stageText, ChatUi.SAND))
            );
        }
    }

    private void clearCountdownBossBar(CountdownState state) {
        if (state.bossBars.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, BossBar> entry : state.bossBars.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null) {
                p.hideBossBar(entry.getValue());
            }
        }
        state.bossBars.clear();
    }

    private void broadcastCountdownStart(RocketDataStore.PadRecord pad, PadRuntime rt, CountdownState state, int secs) {
        World world = state.launchOrigin.getWorld();
        if (world == null) {
            return;
        }
        String stationName = plugin.getStationName();

        for (Player p : world.getPlayers()) {
            boolean participant = rt.crewUuids.contains(p.getUniqueId())
                    || p.getUniqueId().equals(rt.riderUuid)
                    || p.getUniqueId().equals(state.initiatorUuid);
            if (!participant && p.getLocation().distanceSquared(state.launchOrigin) > 96.0 * 96.0) {
                continue;
            }
            String targetLabel;
            if (state.rocketType.isCrewed()) {
                targetLabel = tr(p, stationName + " Orbital Station", "Орбитальная станция «" + stationName + "»");
            } else if (state.rocketType.isInterceptor()) {
                targetLabel = tr(p, "Intercept incoming warhead", "Перехват входящей боеголовки");
            } else if (pad.targetLabel() != null && !pad.targetLabel().isBlank()) {
                targetLabel = pad.targetLabel();
            } else if (state.targetLocation != null) {
                targetLabel = String.format(Locale.US, "X %.0f, Z %.0f", state.targetLocation.getX(), state.targetLocation.getZ());
            } else {
                targetLabel = tr(p, "Unset", "Не задана");
            }

            p.sendMessage(ChatUi.header(
                    "",
                    tr(p, "Launch Countdown", "Предстартовый отсчёт"),
                    "T-" + secs + tr(p, "s", " с")
            ));
            p.sendMessage(ChatUi.rail(
                    tr(p, "Missile", "Ракета"),
                    displayName(p, state.rocketType),
                    accentColor(state.rocketType)
            ));
            p.sendMessage(ChatUi.rail(tr(p, "Course", "Курс"), targetLabel, ChatUi.CYAN));
        }
    }

    private void sendCountdownTelemetry(CountdownState state, PadRuntime rt, int secsLeft) {
        World world = state.launchOrigin.getWorld();
        if (world == null) {
            return;
        }

        for (Player p : world.getPlayers()) {
            boolean participant = rt.crewUuids.contains(p.getUniqueId())
                    || p.getUniqueId().equals(rt.riderUuid)
                    || p.getUniqueId().equals(state.initiatorUuid);
            if (!participant && p.getLocation().distanceSquared(state.launchOrigin) > 64.0 * 64.0) {
                continue;
            }
            String stageText = secsLeft <= 2
                    ? tr(p, "Engine ignition", "Зажигание ЖРД")
                    : (secsLeft <= 4
                            ? tr(p, "Mast retraction", "Отвод мачты")
                            : tr(p, "Tank purge", "Продувка баков"));
            String title = shortTitle(p, state.rocketType);
            Component bar = Component.text(
                    tr(p, "▸ Launch " + title + " ", "▸ Старт «" + title + "» "),
                    ChatUi.GOLD)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(
                            "T-" + secsLeft + tr(p, "s ", " с "),
                            secsLeft <= 3 ? ChatUi.CORAL : ChatUi.MINT))
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(stageText, ChatUi.SAND));
            p.sendActionBar(bar);

            if (secsLeft <= 3) {
                Title finalTitle = Title.title(
                        Component.text("T-" + secsLeft, secsLeft == 1 ? ChatUi.CORAL : ChatUi.GOLD),
                        Component.text(title + " · " + stageText, ChatUi.SAND),
                        Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(720), Duration.ofMillis(160))
                );
                p.showTitle(finalTitle);
            }
        }
    }

    private static void spawnIgnitionPlume(World world, Location mount, double intensity) {
        double spread = 0.55 + intensity * 1.15;
        int smokeCount = 5 + (int) (intensity * 10);
        int flameCount = 6 + (int) (intensity * 12);
        // Radial burst of hot smoke venting from flame grates
        for (int i = 0; i < smokeCount; i++) {
            double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
            double speed = 0.08 + intensity * 0.14;
            world.spawnParticle(
                    Particle.CAMPFIRE_COSY_SMOKE,
                    mount.getX() + Math.cos(ang) * 0.45,
                    mount.getY() + 0.08,
                    mount.getZ() + Math.sin(ang) * 0.45,
                    0,
                    Math.cos(ang) * speed,
                    0.04 + intensity * 0.05,
                    Math.sin(ang) * speed,
                    1.0
            );
        }
        world.spawnParticle(Particle.FLAME, mount.getX(), mount.getY() + 0.15, mount.getZ(), flameCount, spread * 0.35, 0.12, spread * 0.35, 0.07);
        world.spawnParticle(Particle.LAVA, mount.getX(), mount.getY() + 0.18, mount.getZ(), 3 + (int) (intensity * 5), spread * 0.4, 0.15, spread * 0.4, 0.05);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3x3 Site Clearance Validation & World Guards
    // ─────────────────────────────────────────────────────────────────────

    private String validateClearance3x3(CommandSender viewer, World world, int cx, int cy, int cz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block support = world.getBlockAt(cx + dx, cy - 1, cz + dz);
                if (support.isPassable() || support.isLiquid()) {
                    return tr(viewer,
                            "A solid flat 3x3 base is required for the launch pad.",
                            "Для пускового комплекса нужна твёрдая ровная опора 3×3 блока.");
                }
                for (int dy = 0; dy <= 3; dy++) {
                    Block above = world.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (!above.isPassable() && above.getType() != Material.SNOW) {
                        return tr(viewer,
                                "Clear a 3x3 footprint and 4 blocks of headroom to place the pad.",
                                "Освободите площадку 3×3 блока и 4 блока по высоте для установки стола.");
                    }
                }
            }
        }
        // Central launch column must have at least 10 blocks of open sky directly above
        for (int dy = 0; dy <= 9; dy++) {
            Block b = world.getBlockAt(cx, cy + dy, cz);
            if (!b.isPassable()) {
                return tr(viewer,
                        "The center of the launch pad needs at least 10 blocks of open sky above it.",
                        "Над центром пускового комплекса должно быть свободное небо (минимум 10 блоков).");
            }
        }
        return null;
    }

    private boolean isArenaOrOrbitWorld(String worldLower) {
        if (worldLower.equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return true;
        }
        if (ALWAYS_BLOCKED_ARENAS.contains(worldLower)) {
            return true;
        }
        return worldLower.startsWith("bw_") || worldLower.startsWith("bedwars_");
    }

    private static float snapCardinalYaw(float yaw) {
        float norm = ((yaw % 360.0f) + 360.0f) % 360.0f;
        return Math.round(norm / 90.0f) * 90.0f;
    }
}
