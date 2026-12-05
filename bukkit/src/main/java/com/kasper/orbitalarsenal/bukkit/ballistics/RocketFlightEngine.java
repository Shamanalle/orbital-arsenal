package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.api.MissileInterceptEvent;
import com.kasper.orbitalarsenal.api.MissileLaunchEvent;
import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.ballistics.BallisticTrajectoryMath;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.Vec3;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import io.papermc.paper.entity.TeleportFlag;
import java.time.Duration;
import java.util.ArrayList;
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
import org.bukkit.Color;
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
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 20 Hz ballistic flight, hypersonic kinetic strike, MIRV separation, ABM Dome interception,
 * 60-second crewed spacecraft ascent, emergency 3D parachute ejection, atmospheric drop pods,
 * orbital cargo deliveries, cosmic gadget physics, star flares, and meteor showers.
 */
public final class RocketFlightEngine implements Listener {

    public static final String SEAT_TAG = "orbitalarsenal_rocket_seat";

    private static final Display.Brightness FULL_BRIGHT = new Display.Brightness(15, 15);
    private static final Quaternionf IDENTITY = new Quaternionf();
    private static final Color FLASH_INTERCEPT = Color.fromRGB(169, 255, 225);
    private static final Particle.DustOptions LASER_CYAN_DUST = new Particle.DustOptions(Color.fromRGB(169, 223, 255), 1.45f);
    private static final Particle.DustOptions LASER_CORAL_DUST = new Particle.DustOptions(Color.fromRGB(255, 128, 128), 1.55f);
    private static final Attribute CAMERA_DISTANCE_ATTRIBUTE = resolveOptionalAttribute("CAMERA_DISTANCE");

    private final OrbitalArsenalPlugin plugin;

    private final NamespacedKey rideCameraKey;
    private final NamespacedKey rideSafeFallKey;
    private final NamespacedKey chuteGravityKey;
    private final NamespacedKey chuteSafeFallKey;
    private final NamespacedKey jetFeatherGravityKey;
    private final NamespacedKey jetSafeFallKey;
    private final NamespacedKey grappleSafeFallKey;

    private final List<ActiveFlight> activeFlights = new ArrayList<>();
    private final Map<UUID, ParachuteSession> activeParachutes = new ConcurrentHashMap<>();
    private final Map<UUID, DropPodSession> activeDropPods = new ConcurrentHashMap<>();
    private final Map<String, CargoPodSession> activeCargoDrops = new ConcurrentHashMap<>();
    private final Map<String, LandedCargoPod> landedCargoPods = new ConcurrentHashMap<>();
    private final Map<UUID, String> cargoInteractionToId = new ConcurrentHashMap<>();
    private final Map<UUID, Long> jetFeatherUntilMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> grappleSafeFallUntilMs = new ConcurrentHashMap<>();
    private final List<StarFlareEffect> activeStarFlares = new ArrayList<>();
    private final List<MidAirInterceptSphere> activeInterceptSpheres = new ArrayList<>();
    private final List<FlakDebris> activeFlakDebris = new ArrayList<>();
    private final List<MeteorShowerSession> activeMeteorShowers = new ArrayList<>();

    private final Map<UUID, RideBinding> playerRides = new ConcurrentHashMap<>();
    private final Map<UUID, RideBinding> seatToBinding = new ConcurrentHashMap<>();
    private final Set<UUID> intentionalDismounts = ConcurrentHashMap.newKeySet();
    private final Set<UUID> darkenedSkyPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> fallImmunityUntilMs = new ConcurrentHashMap<>();

    private BukkitTask mainTickTask;
    private long globalTickCounter = 0L;
    private volatile long lastEntityActivityMs = 0L;
    private boolean insideAutoAbmDispatch = false;

    private enum FlightProfile {
        BALLISTIC_ARC,
        MIRV_CARRIER,
        KINETIC_STRIKE,
        SPACECRAFT_ASCENT,
        ABM_INTERCEPTOR,
        CRUISE_TERRAIN,
        BUNKER_PENETRATOR,
        CLUSTER_BARRAGE,
        INCENDIARY_AIRBURST,
        TSAR_PARACHUTE
    }

    private enum SeatKind {
        STRIKE_RIDER,
        SPACECRAFT_CREW,
        DROP_POD
    }

    private static final class RideBinding {
        final UUID playerUuid;
        final UUID seatUuid;
        final ArmorStand seat;
        final SeatKind kind;
        final int seatIndex;
        ActiveFlight flight;
        DropPodSession dropPod;

        RideBinding(UUID playerUuid, ArmorStand seat, SeatKind kind, int seatIndex) {
            this.playerUuid = playerUuid;
            this.seatUuid = seat.getUniqueId();
            this.seat = seat;
            this.kind = kind;
            this.seatIndex = seatIndex;
        }
    }

    private static final class MidAirInterceptSphere {
        final RocketModelRig.FxMeshHandle shockMesh;
        final Quaternionf tilt = new Quaternionf()
                .rotateX((float) Math.toRadians(28.0))
                .rotateZ((float) Math.toRadians(-18.0));
        int tick = 0;
        final int maxTicks = 18;

        MidAirInterceptSphere(RocketModelRig.FxMeshHandle shockMesh) {
            this.shockMesh = shockMesh;
        }

        boolean step() {
            tick++;
            if (tick >= maxTicks || shockMesh == null || !shockMesh.isAlive()) {
                remove();
                return false;
            }
            float p = tick / (float) maxTicks;
            float radScale = 1.6f + p * 9.5f;
            float thickness = Math.max(0.15f, 1.8f * (1.0f - p * 0.85f));
            shockMesh.updatePose(null, radScale, thickness, radScale, new Quaternionf(tilt).rotateY(p * 2.2f), 2);
            return true;
        }

        void remove() {
            if (shockMesh != null) {
                shockMesh.remove();
            }
        }
    }

    private static final class FlakDebris {
        final World world;
        final Location pos;
        final Vector velocity;
        int ticksLeft;

        FlakDebris(World world, Location start, Vector velocity, int lifeTicks) {
            this.world = world;
            this.pos = start.clone();
            this.velocity = velocity.clone();
            this.ticksLeft = lifeTicks;
        }

        boolean step() {
            ticksLeft--;
            if (ticksLeft <= 0 || world == null || Bukkit.getWorld(world.getUID()) == null) {
                return false;
            }
            velocity.setY(Math.max(-2.2, velocity.getY() - 0.068));
            velocity.multiply(0.975);
            pos.add(velocity);
            if (!world.isChunkLoaded(pos.getBlockX() >> 4, pos.getBlockZ() >> 4)) {
                return false;
            }
            world.spawnParticle(Particle.FLAME, pos, 2, 0.14, 0.14, 0.14, 0.02);
            world.spawnParticle(Particle.SMOKE, pos, 2, 0.18, 0.18, 0.18, 0.015);
            if (ticksLeft % 3 == 0) {
                world.spawnParticle(Particle.ELECTRIC_SPARK, pos, 2, 0.2, 0.2, 0.2, 0.05);
            }
            if (pos.getBlock().getType().isSolid()) {
                world.spawnParticle(Particle.CLOUD, pos, 4, 0.3, 0.15, 0.3, 0.03);
                return false;
            }
            return true;
        }
    }

    private static final class MeteorStreak {
        final Location pos;
        final Vector velocity;
        final boolean cyan;
        int ticksLeft;

        MeteorStreak(Location start, Vector velocity, boolean cyan, int lifeTicks) {
            this.pos = start.clone();
            this.velocity = velocity.clone();
            this.cyan = cyan;
            this.ticksLeft = lifeTicks;
        }
    }

    private static final class MeteorShowerSession {
        final World world;
        final Location center;
        final List<MeteorStreak> streaks = new ArrayList<>();
        int tick = 0;
        int spawnedCount = 0;
        final int totalMeteors = 18;
        final int maxTicks = 240;

        MeteorShowerSession(World world, Location center) {
            this.world = world;
            this.center = center.clone();
        }
    }

    private static final class StarFlareEffect {
        final World world;
        final Location pos;
        final double burstY;
        BlockDisplay flareBolt;
        RocketModelRig.FxMeshHandle saturnMesh;
        boolean burst = false;
        int burstTicks = 0;

        StarFlareEffect(World world, Location start, double burstY, BlockDisplay flareBolt) {
            this.world = world;
            this.pos = start.clone();
            this.burstY = burstY;
            this.flareBolt = flareBolt;
        }

        void remove() {
            if (flareBolt != null) {
                RocketModelRig.safeRemoveEntity(flareBolt);
                flareBolt = null;
            }
            if (saturnMesh != null) {
                saturnMesh.remove();
                saturnMesh = null;
            }
        }
    }

    private static final class MirvSubmunition {
        final int index;
        final RocketModelRig.SubmunitionVisual visual;
        final Location startPos;
        final Location targetPos;
        final int startTickOffset;
        final int flightTicks;
        final double spiralAngleOffset;
        final double spiralRadius;
        int elapsed = 0;
        boolean whistlePlayed = false;
        boolean impacted = false;

        MirvSubmunition(
                int index,
                RocketModelRig.SubmunitionVisual visual,
                Location startPos,
                Location targetPos,
                int startTickOffset,
                int flightTicks,
                double spiralAngleOffset,
                double spiralRadius
        ) {
            this.index = index;
            this.visual = visual;
            this.startPos = startPos;
            this.targetPos = targetPos;
            this.startTickOffset = startTickOffset;
            this.flightTicks = flightTicks;
            this.spiralAngleOffset = spiralAngleOffset;
            this.spiralRadius = spiralRadius;
        }
    }

    private static final class ActiveFlight {
        final UUID flightId = UUID.randomUUID();
        final FlightProfile profile;
        final WarheadClass type;
        final ImpactMode mode;
        final World world;
        final UUID initiatorUuid;
        final Location launchOrigin;
        Location targetLoc;
        final UUID targetPlayerUuid;
        final boolean orbitalStrike;

        RocketModelRig.RocketVisual visual;
        RocketModelRig.FxMeshHandle reentryPlasma;
        RocketModelRig.RadarArcVisual radarArc;
        BossBar bossBar;
        final Set<UUID> bossBarViewers = new HashSet<>();

        final List<RideBinding> rides = new ArrayList<>();
        final Set<Long> heldChunkKeys = new HashSet<>();
        final Set<Long> prefetchedChunkKeys = new HashSet<>();
        long currentChunkKey = Long.MIN_VALUE;
        long targetChunkKey = Long.MIN_VALUE;
        boolean targetSurfaceResolved = false;
        boolean targetZonePreloaded = false;
        int targetHoldTicks = 0;

        Location currentPos;
        Vector currentVelocity = new Vector(0.0, 1.0, 0.0);
        boolean machConeTriggered = false;
        boolean targetedByAbm = false;
        boolean reentryRoarPlayed = false;
        int lastWhistleTick = -100;

        // Ballistic cubic Bezier curve + adaptive progress [0.0 .. 1.0]
        Location p0;
        Location p1;
        Location p2;
        Location p3;
        int totalFlightTicks;
        int launchRampTicks = 56;
        double progress = 0.0;
        double airburstOffsetY = 0.0;
        int tick = 0;
        boolean stage1Detached = false;
        boolean stage2Detached = false;
        boolean sirenPlayed = false;
        int riderSkyStage = 0;

        // MIRV carrier state
        boolean mirvSplit = false;
        final List<MirvSubmunition> submunitions = new ArrayList<>();
        WarheadEffectEngine.MirvCraterSession mirvCraterSession;

        // Kinetic strike state
        int kineticPhase = 0;
        int kineticPauseTicks = 0;
        int kineticPauseTargetTicks = 24;
        double kineticY;

        // Crewed spacecraft 60-second ascent state
        double craftY;
        double craftSpeed = 0.14;
        boolean maxQAnnounced = false;
        boolean skyDarkened = false;
        int skyStage = 0;
        boolean fairingJettisoned = false;
        boolean orbitTransitionStarted = false;
        int orbitTransitionTicks = 0;

        // Cruise terrain-following & Tsar parachute state
        RocketModelRig.FxMeshHandle tsarCanopy;
        boolean tsarChuteDeployed = false;
        int tsarChuteTicks = 0;
        double tsarChuteStartY = 0.0;
        double cruiseSmoothedY = 0.0;
        double cruiseSpeedBpt = 1.65;
        double cruiseClearanceY = 26.0;
        boolean cruiseBoosterDropped = false;
        boolean cruisePopupAnnounced = false;
        int lastJetSoundTick = -100;
        int lastRumbleTick = -100;

        // ABM Dome interceptor state
        UUID interceptorTargetId;
        double interceptorInitialDist = 60.0;
        boolean automaticAbm = false;

        boolean finished = false;

        ActiveFlight(
                FlightProfile profile,
                WarheadClass type,
                ImpactMode mode,
                World world,
                UUID initiatorUuid,
                Location launchOrigin,
                Location targetLoc,
                UUID targetPlayerUuid,
                boolean orbitalStrike,
                RocketModelRig.RocketVisual visual
        ) {
            this.profile = profile;
            this.type = type;
            this.mode = mode;
            this.world = world;
            this.initiatorUuid = initiatorUuid;
            this.launchOrigin = launchOrigin.clone();
            this.currentPos = launchOrigin.clone();
            this.targetLoc = targetLoc != null ? targetLoc.clone() : launchOrigin.clone();
            this.targetPlayerUuid = targetPlayerUuid;
            this.orbitalStrike = orbitalStrike;
            this.visual = visual;
        }
    }

    private static final class ParachuteSession {
        final UUID playerUuid;
        final RocketModelRig.ParachuteVisual visual;
        int ticksAlive = 0;

        ParachuteSession(UUID playerUuid, RocketModelRig.ParachuteVisual visual) {
            this.playerUuid = playerUuid;
            this.visual = visual;
        }
    }

    private static final class DropPodSession {
        final UUID playerUuid;
        final World world;
        final Location targetLanding;
        final double entryStartY;
        final double chuteOpenY;
        final RocketModelRig.ParachuteVisual visual;
        RocketModelRig.FxMeshHandle reentryPlasma;
        final RideBinding ride;
        final long heldChunkKey;
        Location currentPos;
        double verticalSpeed = -2.15;
        boolean retroFired = false;
        boolean reentryRoarPlayed = false;
        boolean canopyOpened = false;
        boolean softLandingRetroFired = false;
        int ticksAlive = 0;

        DropPodSession(
                UUID playerUuid,
                World world,
                Location startPos,
                Location targetLanding,
                double chuteOpenY,
                RocketModelRig.ParachuteVisual visual,
                RideBinding ride,
                long heldChunkKey
        ) {
            this.playerUuid = playerUuid;
            this.world = world;
            this.currentPos = startPos.clone();
            this.entryStartY = startPos.getY();
            this.targetLanding = targetLanding.clone();
            this.chuteOpenY = chuteOpenY;
            this.visual = visual;
            this.ride = ride;
            this.heldChunkKey = heldChunkKey;
        }
    }

    private static final class CargoPodSession {
        final RocketDataStore.CargoDelivery delivery;
        final World world;
        final Location targetLanding;
        final double chuteOpenY;
        final RocketModelRig.CargoPodVisual visual;
        final long heldChunkKey;
        Location currentPos;
        double verticalSpeed = -1.35;
        boolean canopyOpened = false;
        int ticksAlive = 0;

        CargoPodSession(
                RocketDataStore.CargoDelivery delivery,
                World world,
                Location startPos,
                Location targetLanding,
                double chuteOpenY,
                RocketModelRig.CargoPodVisual visual,
                long heldChunkKey
        ) {
            this.delivery = delivery;
            this.world = world;
            this.currentPos = startPos.clone();
            this.targetLanding = targetLanding.clone();
            this.chuteOpenY = chuteOpenY;
            this.visual = visual;
            this.heldChunkKey = heldChunkKey;
        }
    }

    private static final class LandedCargoPod {
        final String deliveryId;
        final RocketModelRig.CargoPodVisual visual;
        final long landedAtMs;

        LandedCargoPod(String deliveryId, RocketModelRig.CargoPodVisual visual, long landedAtMs) {
            this.deliveryId = deliveryId;
            this.visual = visual;
            this.landedAtMs = landedAtMs;
        }
    }

    public RocketFlightEngine(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
        this.rideCameraKey = new NamespacedKey(plugin, "rocket_ride_camera");
        this.rideSafeFallKey = new NamespacedKey(plugin, "rocket_ride_safefall");
        this.chuteGravityKey = new NamespacedKey(plugin, "rocket_chute_gravity");
        this.chuteSafeFallKey = new NamespacedKey(plugin, "rocket_chute_safefall");
        this.jetFeatherGravityKey = new NamespacedKey(plugin, "jet_feather_g");
        this.jetSafeFallKey = new NamespacedKey(plugin, "jet_safe_fall");
        this.grappleSafeFallKey = new NamespacedKey(plugin, "grapple_safe_fall");
    }

    private String tr(CommandSender viewer, String en, String ru) {
        return plugin.getMessageService().isRussian(viewer) ? ru : en;
    }

    private static TextColor accentColor(WarheadClass wc) {
        return wc != null ? ChatUi.parseColor(wc.accentHex(), ChatUi.GOLD) : ChatUi.GOLD;
    }

    private static Attribute resolveOptionalAttribute(String fieldName) {
        try {
            Object value = Attribute.class.getField(fieldName).get(null);
            return value instanceof Attribute attr ? attr : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Lifecycle: startup (restoring pending pods) and clean shutdown
    // ─────────────────────────────────────────────────────────────────────

    public void start() {
        if (mainTickTask != null) {
            mainTickTask.cancel();
        }
        // Restore pending landed cargo pods from persistent storage if their chunks are already loaded
        for (RocketDataStore.CargoDelivery pending : plugin.getDataStore().getPendingCargoDeliveries()) {
            trySpawnLandedCargoPodIfChunkLoaded(pending);
        }
        this.mainTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 1L, 1L);
    }

    public void shutdown() {
        if (mainTickTask != null) {
            mainTickTask.cancel();
            mainTickTask = null;
        }
        abortAllFlights(false);

        for (UUID pid : new ArrayList<>(activeParachutes.keySet())) {
            endParachuteSession(pid, false);
        }
        activeParachutes.clear();

        for (UUID pid : new ArrayList<>(activeDropPods.keySet())) {
            endDropPodSession(pid, true);
        }
        activeDropPods.clear();

        // Remove only 3D visuals & chunk tickets; CargoDelivery entries remain safely persisted in RocketDataStore
        for (CargoPodSession cs : new ArrayList<>(activeCargoDrops.values())) {
            if (cs.visual != null) {
                if (cs.visual.getInteractionUuid() != null) {
                    cargoInteractionToId.remove(cs.visual.getInteractionUuid());
                }
                cs.visual.remove();
            }
            releaseChunkKey(cs.world, cs.heldChunkKey);
        }
        activeCargoDrops.clear();

        for (LandedCargoPod lp : new ArrayList<>(landedCargoPods.values())) {
            if (lp.visual != null) {
                if (lp.visual.getInteractionUuid() != null) {
                    cargoInteractionToId.remove(lp.visual.getInteractionUuid());
                }
                lp.visual.remove();
            }
        }
        landedCargoPods.clear();
        cargoInteractionToId.clear();

        for (StarFlareEffect sf : new ArrayList<>(activeStarFlares)) {
            sf.remove();
        }
        activeStarFlares.clear();

        for (MidAirInterceptSphere sp : new ArrayList<>(activeInterceptSpheres)) {
            sp.remove();
        }
        activeInterceptSpheres.clear();
        activeFlakDebris.clear();
        activeMeteorShowers.clear();

        for (UUID pid : new ArrayList<>(darkenedSkyPlayers)) {
            resetDarkenedSky(pid);
        }
        darkenedSkyPlayers.clear();

        jetFeatherUntilMs.clear();
        grappleSafeFallUntilMs.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            cleanupPlayerModifiers(p);
        }

        for (World w : Bukkit.getWorlds()) {
            if (w != null) {
                try {
                    w.removePluginChunkTickets(plugin);
                } catch (Throwable ignored) {
                }
            }
        }
        fallImmunityUntilMs.clear();
        playerRides.clear();
        seatToBinding.clear();
        intentionalDismounts.clear();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Defensive Listeners (guaranteed resetPlayerTime on world change / quit / death)
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        resetDarkenedSky(player);
        RideBinding ride = playerRides.get(player.getUniqueId());
        if (ride != null && ride.flight != null && !player.getWorld().equals(ride.flight.world)) {
            releaseRideBinding(ride, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        handlePlayerQuitOrDeath(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        handlePlayerQuitOrDeath(event.getEntity());
    }

    // ─────────────────────────────────────────────────────────────────────
    // Pad Launch, Orbital Strike, and ABM Dome Interception
    // ─────────────────────────────────────────────────────────────────────

    public void launchFromPad(
            RocketDataStore.PadRecord pad,
            Location launchOrigin,
            Location targetLoc,
            UUID targetPlayerUuid,
            List<Player> crew,
            Player rider,
            RocketModelRig.RocketVisual existingVisual
    ) {
        WarheadClass type = (existingVisual != null)
                ? existingVisual.getType()
                : (pad != null && pad.loadedRocket() != null ? pad.loadedRocket() : WarheadClass.NUKE);
        ImpactMode mode = pad != null ? type.effectiveMode(pad.impactMode()) : ImpactMode.SAFE;
        UUID initiator = pad != null ? pad.ownerUuid() : null;
        launchFromPad(pad, launchOrigin, targetLoc, targetPlayerUuid, crew, rider, existingVisual, type, mode, initiator);
    }

    public void launchFromPad(
            RocketDataStore.PadRecord pad,
            Location launchOrigin,
            Location targetLoc,
            UUID targetPlayerUuid,
            List<Player> crew,
            Player rider,
            RocketModelRig.RocketVisual existingVisual,
            WarheadClass warheadClass,
            ImpactMode impactMode,
            UUID initiatorUuid
    ) {
        if (launchOrigin == null || launchOrigin.getWorld() == null || warheadClass == null) {
            if (existingVisual != null) {
                existingVisual.remove();
            }
            return;
        }
        if (!plugin.getConfigService().getWarheadCatalog().isEnabled(warheadClass)) {
            if (existingVisual != null) {
                existingVisual.remove();
            }
            return;
        }
        if (warheadClass.isInterceptor()) {
            UUID nearest = findNearestInterceptableFlight(launchOrigin);
            launchInterceptor(pad, launchOrigin, nearest, existingVisual, initiatorUuid, false);
            return;
        }

        World world = launchOrigin.getWorld();
        ImpactMode effectiveMode = warheadClass.effectiveMode(impactMode);
        if (plugin.isWorldForcedSafe(world.getName())) {
            effectiveMode = ImpactMode.SAFE;
        }

        Player initiatorPlayer = initiatorUuid != null ? Bukkit.getPlayer(initiatorUuid) : null;
        Location initialTarget = targetLoc != null ? targetLoc : launchOrigin;
        MissileLaunchEvent launchEvent = new MissileLaunchEvent(
                initiatorPlayer,
                warheadClass,
                effectiveMode,
                launchOrigin,
                initialTarget,
                false
        );
        Bukkit.getPluginManager().callEvent(launchEvent);
        if (launchEvent.isCancelled()) {
            if (existingVisual != null) {
                existingVisual.remove();
            }
            return;
        }
        effectiveMode = warheadClass.effectiveMode(launchEvent.getImpactMode());
        if (plugin.isWorldForcedSafe(world.getName())) {
            effectiveMode = ImpactMode.SAFE;
        }
        Location resolvedTarget = launchEvent.getTargetLocation();
        if (resolvedTarget == null || resolvedTarget.getWorld() == null || !world.equals(resolvedTarget.getWorld())) {
            resolvedTarget = initialTarget;
        }

        RocketModelRig.RocketVisual visual = (existingVisual != null && existingVisual.isAlive())
                ? existingVisual
                : RocketModelRig.RocketVisual.spawn(plugin, warheadClass, launchOrigin);
        visual.setThrustIntensity(1.0f);

        FlightProfile profile = switch (warheadClass) {
            case MIRV -> FlightProfile.MIRV_CARRIER;
            case KINETIC -> FlightProfile.KINETIC_STRIKE;
            case SPACECRAFT -> FlightProfile.SPACECRAFT_ASCENT;
            case CRUISE -> FlightProfile.CRUISE_TERRAIN;
            case BUNKER_BUSTER -> FlightProfile.BUNKER_PENETRATOR;
            case CLUSTER -> FlightProfile.CLUSTER_BARRAGE;
            case INCENDIARY -> FlightProfile.INCENDIARY_AIRBURST;
            case TSAR -> FlightProfile.TSAR_PARACHUTE;
            default -> FlightProfile.BALLISTIC_ARC;
        };

        ActiveFlight flight = new ActiveFlight(
                profile,
                warheadClass,
                effectiveMode,
                world,
                initiatorUuid,
                launchOrigin,
                resolvedTarget,
                targetPlayerUuid,
                false,
                visual
        );

        boolean hasRider = !warheadClass.isCrewed() && rider != null && rider.isOnline() && !rider.isDead();

        // Origin chunk is already loaded around the pad; resolve target chunk asynchronously
        acquireFlightChunk(flight, launchOrigin.getBlockX() >> 4, launchOrigin.getBlockZ() >> 4, false);
        double airOffsetY = switch (profile) {
            case CLUSTER_BARRAGE -> 50.0;
            case INCENDIARY_AIRBURST -> 36.0;
            case TSAR_PARACHUTE -> 82.0;
            default -> 0.0;
        };
        flight.airburstOffsetY = airOffsetY;
        if (resolvedTarget != null && !warheadClass.isCrewed()) {
            resolveTargetSurfaceAsync(flight, airOffsetY);
        }

        switch (profile) {
            case BALLISTIC_ARC, MIRV_CARRIER -> setupBallisticBezier(flight, launchOrigin, flight.targetLoc, hasRider);
            case BUNKER_PENETRATOR -> setupBunkerPenetratorBezier(flight, launchOrigin, flight.targetLoc, hasRider);
            case CLUSTER_BARRAGE -> setupBallisticBezier(flight, launchOrigin, flight.targetLoc.clone().add(0.0, 50.0, 0.0), hasRider);
            case INCENDIARY_AIRBURST -> setupBallisticBezier(flight, launchOrigin, flight.targetLoc.clone().add(0.0, 36.0, 0.0), hasRider);
            case TSAR_PARACHUTE -> setupTsarParachuteBezier(flight, launchOrigin, flight.targetLoc.clone().add(0.0, 82.0, 0.0), hasRider);
            case CRUISE_TERRAIN -> {
                flight.cruiseSmoothedY = launchOrigin.getY();
                double horiz = Math.hypot(flight.targetLoc.getX() - launchOrigin.getX(), flight.targetLoc.getZ() - launchOrigin.getZ());
                BallisticTrajectoryMath.BallisticPlan cruisePlan = computeBallisticPlan(
                        WarheadClass.CRUISE, horiz, launchOrigin.getY(), flight.targetLoc.getY(), hasRider
                );
                flight.cruiseSpeedBpt = cruisePlan.cruiseSpeedBps() / 20.0;
                flight.cruiseClearanceY = Math.max(24.0, Math.min(46.0, cruisePlan.desiredPeakDelta()));
                flight.totalFlightTicks = cruisePlan.totalFlightTicks();
                flight.launchRampTicks = 18;
            }
            case KINETIC_STRIKE -> {
                flight.kineticPhase = 0;
                flight.kineticY = launchOrigin.getY();
                double horiz = Math.hypot(flight.targetLoc.getX() - launchOrigin.getX(), flight.targetLoc.getZ() - launchOrigin.getZ());
                flight.kineticPauseTargetTicks = Math.max(24, Math.min(180, (int) Math.round(24.0 + horiz / 65.0)));
                preloadTargetZoneAsync(flight);
            }
            case SPACECRAFT_ASCENT -> {
                flight.craftY = launchOrigin.getY();
                flight.craftSpeed = 0.14;
            }
            default -> setupBallisticBezier(flight, launchOrigin, flight.targetLoc, hasRider);
        }

        // Heavy cinematic liftoff: blinding flash, layered engine roar, flame trench, and ground tremor
        boolean heavyLiftoff = isHeavyLiftoffType(warheadClass);
        plugin.getSoundUtil().playHeavyLiftoff(launchOrigin, heavyLiftoff);
        RocketModelRig.spawnFlash(world, launchOrigin.clone().add(0.0, 1.4, 0.0), heavyLiftoff ? 6 : 3, 1.2, 0.8, 1.2, Color.fromRGB(255, 224, 130));
        world.spawnParticle(Particle.EXPLOSION_EMITTER, launchOrigin.clone().add(0.0, 1.0, 0.0), heavyLiftoff ? 4 : 2, 1.8, 0.6, 1.8, 0.0);
        world.spawnParticle(Particle.FLAME, launchOrigin.clone().add(0.0, 0.8, 0.0), heavyLiftoff ? 65 : 35, 2.2, 0.5, 2.2, 0.18);
        world.spawnParticle(Particle.LAVA, launchOrigin.clone().add(0.0, 1.0, 0.0), heavyLiftoff ? 28 : 14, 1.8, 0.6, 1.8, 0.12);
        spawnFlameTrenchPlume(world, launchOrigin, 0.0);
        applyLaunchGroundTremor(world, launchOrigin, heavyLiftoff ? 44.0 : 28.0, heavyLiftoff ? 0.11 : 0.06);

        // Holographic 3D trajectory arc above launch complex
        Location radarEnd = warheadClass.isCrewed()
                ? launchOrigin.clone().add(2.0, 40.0, 0.0)
                : flight.targetLoc;
        flight.radarArc = RocketModelRig.RadarArcVisual.spawn(
                launchOrigin.clone().add(0.0, 2.05, 0.0),
                launchOrigin,
                radarEnd,
                1.95f
        );

        // Seat crew or strike rider
        if (warheadClass.isCrewed() && crew != null) {
            int seatIdx = 0;
            for (Player member : crew) {
                if (member == null || !member.isOnline() || member.isDead()) {
                    continue;
                }
                plugin.allowOrbitEntry(member.getUniqueId(), 150_000L);
                attachPassengerSeat(flight, member, SeatKind.SPACECRAFT_CREW, seatIdx++, launchOrigin);
            }
        } else if (!warheadClass.isCrewed() && rider != null && rider.isOnline() && !rider.isDead()) {
            attachPassengerSeat(flight, rider, SeatKind.STRIKE_RIDER, 0, launchOrigin);
        }

        attachFlightBossBar(flight);
        activeFlights.add(flight);
    }

    public void launchOrbitalStrike(
            Player initiator,
            WarheadClass type,
            ImpactMode requestedMode,
            Location targetLoc,
            UUID targetPlayerUuid
    ) {
        if (type == null || type.isCrewed() || type.isInterceptor() || targetLoc == null || targetLoc.getWorld() == null) {
            return;
        }
        if (!plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
            return;
        }
        World world = targetLoc.getWorld();
        ImpactMode effMode = type.effectiveMode(requestedMode);
        if (plugin.isWorldForcedSafe(world.getName())) {
            effMode = ImpactMode.SAFE;
        }

        double angle = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
        FlightProfile profile = resolveOrbitalStrikeProfile(type);
        Location spawnLoc = computeOrbitalSpawnLocation(world, profile, targetLoc, angle);

        MissileLaunchEvent launchEvent = new MissileLaunchEvent(
                initiator,
                type,
                effMode,
                spawnLoc,
                targetLoc,
                true
        );
        Bukkit.getPluginManager().callEvent(launchEvent);
        if (launchEvent.isCancelled()) {
            return;
        }
        effMode = type.effectiveMode(launchEvent.getImpactMode());
        Location resolvedTarget = launchEvent.getTargetLocation();
        if (resolvedTarget != null && resolvedTarget.getWorld() != null) {
            targetLoc = resolvedTarget;
            world = targetLoc.getWorld();
            spawnLoc = computeOrbitalSpawnLocation(world, profile, targetLoc, angle);
        }
        if (plugin.isWorldForcedSafe(world.getName())) {
            effMode = ImpactMode.SAFE;
        }

        if (initiator != null) {
            plugin.getDataStore().incrementLaunches(initiator.getUniqueId());
        }

        RocketModelRig.RocketVisual visual = RocketModelRig.RocketVisual.spawn(plugin, type, spawnLoc);
        visual.setThrustIntensity(profile == FlightProfile.KINETIC_STRIKE ? 0.0f : 1.0f);
        ActiveFlight flight = new ActiveFlight(
                profile,
                type,
                effMode,
                world,
                initiator != null ? initiator.getUniqueId() : null,
                spawnLoc,
                targetLoc,
                targetPlayerUuid,
                true,
                visual
        );

        double orbitalAirOffset = switch (profile) {
            case CLUSTER_BARRAGE -> 50.0;
            case INCENDIARY_AIRBURST -> 36.0;
            case TSAR_PARACHUTE -> 82.0;
            default -> 0.0;
        };
        flight.airburstOffsetY = orbitalAirOffset;
        flight.launchRampTicks = 0;
        resolveTargetSurfaceAsync(flight, orbitalAirOffset);
        preloadTargetZoneAsync(flight);

        if (profile == FlightProfile.KINETIC_STRIKE) {
            flight.kineticPhase = 1;
            flight.kineticPauseTicks = 0;
            flight.kineticPauseTargetTicks = 24;
            flight.kineticY = 380.0;
            visual.updateTransform(spawnLoc, new Vector(0.0, -1.0, 0.0));
        } else if (profile == FlightProfile.MIRV_CARRIER) {
            flight.p0 = spawnLoc.clone();
            Location apex = new Location(world, flight.targetLoc.getX(), Math.max(flight.targetLoc.getY() + 92.0, 175.0), flight.targetLoc.getZ());
            flight.p1 = spawnLoc.clone().add(0.0, 10.0, 0.0);
            flight.p2 = apex.clone().add(0.0, 6.0, 0.0);
            flight.p3 = flight.targetLoc.clone();
            flight.totalFlightTicks = 76;
            flight.sirenPlayed = true;
            plugin.getSoundUtil().playSiren(flight.targetLoc, 165.0);
        } else if (profile == FlightProfile.CRUISE_TERRAIN) {
            flight.cruiseBoosterDropped = true;
            flight.cruiseSmoothedY = spawnLoc.getY();
            flight.cruiseSpeedBpt = 1.65;
            flight.cruiseClearanceY = 26.0;
            flight.totalFlightTicks = 120;
            flight.sirenPlayed = true;
            plugin.getSoundUtil().playSiren(flight.targetLoc, 155.0);
            notifyTargetZone(flight);
        } else if (profile == FlightProfile.BUNKER_PENETRATOR) {
            flight.p0 = spawnLoc.clone();
            flight.p3 = flight.targetLoc.clone();
            double dx = flight.p3.getX() - flight.p0.getX();
            double dz = flight.p3.getZ() - flight.p0.getZ();
            flight.p1 = new Location(world, flight.p0.getX() + dx * 0.45, flight.p0.getY() - 18.0, flight.p0.getZ() + dz * 0.45);
            flight.p2 = new Location(world, flight.p3.getX(), flight.p3.getY() + 130.0, flight.p3.getZ());
            flight.totalFlightTicks = 78;
            flight.sirenPlayed = true;
            plugin.getSoundUtil().playSiren(flight.targetLoc, 170.0);
            notifyTargetZone(flight);
        } else if (profile == FlightProfile.CLUSTER_BARRAGE || profile == FlightProfile.INCENDIARY_AIRBURST || profile == FlightProfile.TSAR_PARACHUTE) {
            double airY = orbitalAirOffset;
            flight.p0 = spawnLoc.clone();
            flight.p3 = flight.targetLoc.clone().add(0.0, airY, 0.0);
            double dx = flight.p3.getX() - flight.p0.getX();
            double dz = flight.p3.getZ() - flight.p0.getZ();
            flight.p1 = new Location(world, flight.p0.getX() + dx * 0.35, flight.p0.getY() - 22.0, flight.p0.getZ() + dz * 0.35);
            flight.p2 = new Location(world, flight.p0.getX() + dx * 0.80, flight.p3.getY() + 55.0, flight.p0.getZ() + dz * 0.80);
            flight.totalFlightTicks = profile == FlightProfile.TSAR_PARACHUTE ? 88 : 78;
            flight.sirenPlayed = true;
            plugin.getSoundUtil().playSiren(flight.targetLoc, profile == FlightProfile.TSAR_PARACHUTE ? 240.0 : 165.0);
            notifyTargetZone(flight);
        } else {
            flight.p0 = spawnLoc.clone();
            flight.p3 = flight.targetLoc.clone();
            double dx = flight.p3.getX() - flight.p0.getX();
            double dz = flight.p3.getZ() - flight.p0.getZ();
            flight.p1 = new Location(world, flight.p0.getX() + dx * 0.35, flight.p0.getY() - 25.0, flight.p0.getZ() + dz * 0.35);
            flight.p2 = new Location(world, flight.p0.getX() + dx * 0.80, flight.p3.getY() + 62.0, flight.p0.getZ() + dz * 0.80);
            flight.totalFlightTicks = type == WarheadClass.NUKE ? 102 : 84;
            flight.sirenPlayed = true;
            if (!type.isAlwaysSafe()) {
                plugin.getSoundUtil().playSiren(flight.targetLoc, 175.0);
                notifyTargetZone(flight);
            }
        }

        attachFlightBossBar(flight);
        activeFlights.add(flight);
    }

    private static FlightProfile resolveOrbitalStrikeProfile(WarheadClass type) {
        return switch (type) {
            case KINETIC -> FlightProfile.KINETIC_STRIKE;
            case MIRV -> FlightProfile.MIRV_CARRIER;
            case CRUISE -> FlightProfile.CRUISE_TERRAIN;
            case BUNKER_BUSTER -> FlightProfile.BUNKER_PENETRATOR;
            case CLUSTER -> FlightProfile.CLUSTER_BARRAGE;
            case INCENDIARY -> FlightProfile.INCENDIARY_AIRBURST;
            case TSAR -> FlightProfile.TSAR_PARACHUTE;
            default -> FlightProfile.BALLISTIC_ARC;
        };
    }

    private static Location computeOrbitalSpawnLocation(World world, FlightProfile profile, Location targetLoc, double angle) {
        return switch (profile) {
            case KINETIC_STRIKE -> new Location(world, targetLoc.getX(), 380.0, targetLoc.getZ());
            case MIRV_CARRIER -> new Location(world, targetLoc.getX() + Math.cos(angle) * 42.0, 210.0, targetLoc.getZ() + Math.sin(angle) * 42.0);
            case CRUISE_TERRAIN -> new Location(world, targetLoc.getX() + Math.cos(angle) * 115.0, Math.min(240.0, targetLoc.getY() + 42.0), targetLoc.getZ() + Math.sin(angle) * 115.0);
            case BUNKER_PENETRATOR -> new Location(world, targetLoc.getX() + Math.cos(angle) * 46.0, Math.min(360.0, targetLoc.getY() + 210.0), targetLoc.getZ() + Math.sin(angle) * 46.0);
            case CLUSTER_BARRAGE -> new Location(world, targetLoc.getX() + Math.cos(angle) * 52.0, Math.min(330.0, targetLoc.getY() + 165.0), targetLoc.getZ() + Math.sin(angle) * 52.0);
            case INCENDIARY_AIRBURST -> new Location(world, targetLoc.getX() + Math.cos(angle) * 52.0, Math.min(330.0, targetLoc.getY() + 160.0), targetLoc.getZ() + Math.sin(angle) * 52.0);
            case TSAR_PARACHUTE -> new Location(world, targetLoc.getX() + Math.cos(angle) * 56.0, Math.min(360.0, targetLoc.getY() + 195.0), targetLoc.getZ() + Math.sin(angle) * 56.0);
            default -> new Location(world, targetLoc.getX() + Math.cos(angle) * 58.0, Math.min(340.0, targetLoc.getY() + 170.0), targetLoc.getZ() + Math.sin(angle) * 58.0);
        };
    }

    /**
     * Finds the nearest airborne strike warhead in the same world for manual ABM Dome interception.
     */
    public UUID findNearestInterceptableFlight(Location padOrigin) {
        if (padOrigin == null || padOrigin.getWorld() == null) {
            return null;
        }
        World world = padOrigin.getWorld();
        double maxRad = Math.max(260.0, plugin.getAbmDefenseRadius() * 1.5);
        double maxRadSq = maxRad * maxRad;

        ActiveFlight best = null;
        double bestSq = Double.MAX_VALUE;
        for (ActiveFlight f : activeFlights) {
            if (f.finished || !f.world.equals(world) || !f.type.isInterceptableStrike()) {
                continue;
            }
            if (f.mirvSplit) {
                continue;
            }
            Location ref = f.currentPos != null ? f.currentPos : f.targetLoc;
            if (ref == null) {
                continue;
            }
            double dSq = padOrigin.distanceSquared(ref);
            double tSq = f.targetLoc != null ? padOrigin.distanceSquared(f.targetLoc) : dSq;
            double minSq = Math.min(dSq, tSq);
            if (minSq <= maxRadSq && minSq < bestSq) {
                bestSq = minSq;
                best = f;
            }
        }
        return best != null ? best.flightId : null;
    }

    public void launchInterceptor(
            RocketDataStore.PadRecord pad,
            Location launchOrigin,
            UUID targetFlightId,
            RocketModelRig.RocketVisual existingVisual,
            UUID ownerUuid
    ) {
        launchInterceptor(pad, launchOrigin, targetFlightId, existingVisual, ownerUuid, insideAutoAbmDispatch);
    }

    public void launchInterceptor(
            RocketDataStore.PadRecord pad,
            Location launchOrigin,
            UUID targetFlightId,
            RocketModelRig.RocketVisual existingVisual,
            UUID ownerUuid,
            boolean automaticAbm
    ) {
        if (launchOrigin == null || launchOrigin.getWorld() == null) {
            if (existingVisual != null) {
                existingVisual.remove();
            }
            return;
        }
        ActiveFlight target = findActiveFlightById(targetFlightId);
        if (target == null) {
            UUID fallbackId = findNearestInterceptableFlight(launchOrigin);
            target = findActiveFlightById(fallbackId);
        }
        if (target == null || target.finished) {
            if (existingVisual != null) {
                existingVisual.remove();
            }
            return;
        }

        Player ownerPlayer = ownerUuid != null ? Bukkit.getPlayer(ownerUuid) : null;
        MissileLaunchEvent launchEvent = new MissileLaunchEvent(
                ownerPlayer,
                WarheadClass.INTERCEPTOR,
                ImpactMode.SAFE,
                launchOrigin,
                target.currentPos,
                false
        );
        Bukkit.getPluginManager().callEvent(launchEvent);
        if (launchEvent.isCancelled()) {
            if (existingVisual != null) {
                existingVisual.remove();
            }
            return;
        }

        target.targetedByAbm = true;
        RocketModelRig.RocketVisual visual = (existingVisual != null && existingVisual.isAlive())
                ? existingVisual
                : RocketModelRig.RocketVisual.spawn(plugin, WarheadClass.INTERCEPTOR, launchOrigin);
        visual.setThrustIntensity(1.0f);

        ActiveFlight abm = new ActiveFlight(
                FlightProfile.ABM_INTERCEPTOR,
                WarheadClass.INTERCEPTOR,
                ImpactMode.SAFE,
                launchOrigin.getWorld(),
                ownerUuid,
                launchOrigin,
                target.currentPos.clone(),
                null,
                false,
                visual
        );
        abm.interceptorTargetId = target.flightId;
        abm.interceptorInitialDist = Math.max(12.0, launchOrigin.distance(target.currentPos));
        abm.automaticAbm = automaticAbm;
        acquireFlightChunk(abm, launchOrigin.getBlockX() >> 4, launchOrigin.getBlockZ() >> 4, false);

        abm.radarArc = RocketModelRig.RadarArcVisual.spawn(
                launchOrigin.clone().add(0.0, 2.05, 0.0),
                launchOrigin,
                target.currentPos,
                1.85f
        );
        attachFlightBossBar(abm);
        activeFlights.add(abm);
    }

    private ActiveFlight findActiveFlightById(UUID id) {
        if (id == null) {
            return null;
        }
        for (ActiveFlight f : activeFlights) {
            if (!f.finished && id.equals(f.flightId)) {
                return f;
            }
        }
        return null;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Cosmic Gadgets (Ion Jet Module, Gravity Grapple, Star Flare, Cargo Pod)
    // ─────────────────────────────────────────────────────────────────────

    public boolean isParachuting(UUID playerUuid) {
        return playerUuid != null && activeParachutes.containsKey(playerUuid);
    }

    public void activateJetModuleLeap(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID pid = player.getUniqueId();
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }

        Vector look = loc.getDirection();
        Vector impulse = new Vector(look.getX() * 0.88, Math.max(0.56, look.getY() * 0.72 + 0.42), look.getZ() * 0.88);
        if (impulse.length() > 1.04) {
            impulse.normalize().multiply(1.04);
        }
        player.setVelocity(impulse);
        player.setFallDistance(0.0f);
        grantFallImmunity(pid, 8_500L);

        plugin.getSoundUtil().playRcsPuff(player);
        world.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.55f, 1.85f);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0.0, 0.3, 0.0), 18, 0.35, 0.2, 0.35, 0.06);
        world.spawnParticle(Particle.CLOUD, loc.clone().add(0.0, 0.2, 0.0), 14, 0.4, 0.15, 0.4, 0.05);
        world.spawnParticle(Particle.END_ROD, loc.clone().add(0.0, 0.4, 0.0), 10, 0.35, 0.25, 0.35, 0.04);

        // Preserve orbital zero-G in space_orbit; on surface grant 6 seconds of feather gravity
        boolean inOrbitZeroG = plugin.getSpaceOrbitManager() != null && plugin.getSpaceOrbitManager().isZeroGravity(pid);
        if (!inOrbitZeroG && !activeParachutes.containsKey(pid)) {
            setTransientModifier(player, Attribute.GRAVITY, jetFeatherGravityKey, -0.70, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
            setTransientModifier(player, Attribute.SAFE_FALL_DISTANCE, jetSafeFallKey, 200.0, AttributeModifier.Operation.ADD_NUMBER);
            jetFeatherUntilMs.put(pid, System.currentTimeMillis() + 6_000L);
        }
    }

    /**
     * Pulls a player smoothly toward a Gravity Grapple anchor with 4.5s safe-fall protection.
     */
    public void activateGravityGrapplePull(Player player, Location hitLoc) {
        if (player == null || !player.isOnline() || hitLoc == null || hitLoc.getWorld() == null) {
            return;
        }
        Location eye = player.getEyeLocation();
        if (!hitLoc.getWorld().equals(eye.getWorld())) {
            return;
        }
        UUID pid = player.getUniqueId();
        boolean inOrbit = plugin.getSpaceOrbitManager() != null && plugin.getSpaceOrbitManager().isInOrbitWorld(player);

        Vector toAnchor = hitLoc.toVector().subtract(eye.toVector());
        double dist = toAnchor.length();
        if (dist < 0.5) {
            return;
        }
        double speedCap = inOrbit ? 1.22 : 1.08;
        double pullScale = Math.min(speedCap, 0.72 + dist * 0.016);
        Vector pull = toAnchor.normalize().multiply(pullScale);
        pull.setY(Math.max(pull.getY() + (inOrbit ? 0.08 : 0.24), inOrbit ? -0.45 : 0.22));
        if (pull.length() > speedCap) {
            pull.normalize().multiply(speedCap);
        }

        player.setVelocity(pull);
        player.setFallDistance(0.0f);
        grantFallImmunity(pid, 5_500L);
        setTransientModifier(player, Attribute.SAFE_FALL_DISTANCE, grappleSafeFallKey, 200.0, AttributeModifier.Operation.ADD_NUMBER);
        grappleSafeFallUntilMs.put(pid, System.currentTimeMillis() + 4_500L);
    }

    /**
     * Triggers a 12-second 100% safe orbital meteor shower of 18 shooting stars over the target world.
     */
    public void triggerMeteorShowerOverWorld(World targetWorld, Location center, Player initiator) {
        World world = targetWorld;
        if (world == null && center != null) {
            world = center.getWorld();
        }
        if (world == null) {
            world = Bukkit.getWorld(plugin.getMainSurvivalWorldName());
        }
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        if (world == null) {
            return;
        }
        Location resolvedCenter = (center != null && world.equals(center.getWorld()))
                ? center.clone()
                : world.getSpawnLocation().clone();

        activeMeteorShowers.add(new MeteorShowerSession(world, resolvedCenter));
        String stationName = plugin.getStationName();
        String actorEn = initiator != null ? initiator.getName() : (stationName + " Mission Control");
        String actorRu = initiator != null ? initiator.getName() : ("ЦУП «" + stationName + "»");

        Set<UUID> notified = new HashSet<>();
        for (Player p : world.getPlayers()) {
            notified.add(p.getUniqueId());
            sendMeteorShowerAnnouncement(p, actorEn, actorRu);
        }
        if (initiator != null && initiator.isOnline() && notified.add(initiator.getUniqueId())) {
            sendMeteorShowerAnnouncement(initiator, actorEn, actorRu);
        }
    }

    private void sendMeteorShowerAnnouncement(Player viewer, String actorEn, String actorRu) {
        Component header = ChatUi.header(
                "",
                tr(viewer, "Orbital Meteor Shower", "Орбитальный звездопад"),
                tr(viewer, "Mirror Observatory", "Обсерватория «Зеркало»")
        );
        Component body = ChatUi.rail(
                tr(viewer, "Event", "Событие"),
                tr(viewer,
                        actorEn + " triggered an orbital meteor shower from Mirror Observatory!",
                        actorRu + " запустил(а) орбитальный звездопад из Обсерватории «Зеркало»!"),
                ChatUi.CYAN
        );
        viewer.sendMessage(header);
        viewer.sendMessage(body);
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.9f, 1.35f);
    }

    public void launchStarFlare(Player player, Location origin) {
        if (origin == null || origin.getWorld() == null) {
            return;
        }
        World world = origin.getWorld();
        Location start = origin.clone().add(0.0, 0.6, 0.0);
        double burstY = Math.min(world.getMaxHeight() - 6.0, start.getY() + 42.0);

        plugin.getSoundUtil().playStage(start, 95.0);
        BlockDisplay bolt = world.spawn(new Location(world, start.getX(), start.getY(), start.getZ(), 0f, 0f), BlockDisplay.class, bd -> {
            bd.setPersistent(false);
            bd.addScoreboardTag(RocketModelRig.FX_TAG);
            bd.setBlock(Material.SEA_LANTERN.createBlockData());
            bd.setBrightness(FULL_BRIGHT);
            bd.setTeleportDuration(2);
            bd.setInterpolationDuration(2);
            bd.setViewRange(4.0f);
            bd.setTransformation(new Transformation(
                    new Vector3f(-0.14f, 0.0f, -0.14f),
                    IDENTITY,
                    new Vector3f(0.28f, 0.85f, 0.28f),
                    IDENTITY
            ));
        });
        activeStarFlares.add(new StarFlareEffect(world, start, burstY, bolt));
    }

    /**
     * Initiates atmospheric descent of an orbital cargo pod from the station or via cargo beacon.
     */
    public void startCargoPodDrop(RocketDataStore.CargoDelivery delivery, Location targetLoc) {
        if (delivery == null) {
            return;
        }
        Location dest = targetLoc != null ? targetLoc : delivery.targetLocation();
        if (dest == null || dest.getWorld() == null) {
            return;
        }
        World world = dest.getWorld();
        int cx = dest.getBlockX() >> 4;
        int cz = dest.getBlockZ() >> 4;
        world.addPluginChunkTicket(cx, cz, plugin);
        long ck = chunkKey(cx, cz);

        int bx = dest.getBlockX();
        int bz = dest.getBlockZ();
        int surfaceY = Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(bx, bz));
        Location resolvedLanding = new Location(world, bx + 0.5, surfaceY + 1.0, bz + 0.5);
        plugin.getDataStore().updateCargoDeliveryLocation(delivery.id(), resolvedLanding);

        double entryY = Math.min(world.getMaxHeight() - 8.0, Math.max(resolvedLanding.getY() + 75.0, 240.0));
        double chuteY = Math.max(resolvedLanding.getY() + 34.0, Math.min(entryY - 28.0, 145.0));
        Location startPos = new Location(world, resolvedLanding.getX(), entryY, resolvedLanding.getZ());

        Component descentLabel = Component.text(tr(null, "▋ Orbital Cargo", "▋ Орбитальный груз"), ChatUi.GOLD)
                .append(Component.newline())
                .append(Component.text(tr(null, "│ Recipient · ", "│ Получатель · ") + delivery.recipientName(), ChatUi.CYAN));

        RocketModelRig.CargoPodVisual visual = RocketModelRig.CargoPodVisual.spawn(startPos, true, false, descentLabel);
        CargoPodSession session = new CargoPodSession(delivery, world, startPos, resolvedLanding, chuteY, visual, ck);
        activeCargoDrops.put(delivery.id(), session);

        plugin.getSoundUtil().playSonicBoom(resolvedLanding.clone().add(0.0, 35.0, 0.0), 95.0);
        if (delivery.recipientUuid() != null) {
            Player rec = Bukkit.getPlayer(delivery.recipientUuid());
            if (rec != null && rec.isOnline()) {
                rec.sendMessage(ChatUi.header(
                        "",
                        tr(rec, "Orbital Delivery", "Орбитальная доставка"),
                        tr(rec, "Pod entered atmosphere", "Капсула вошла в атмосферу")
                ));
                rec.sendMessage(ChatUi.rail(tr(rec, "Sender", "Отправитель"), delivery.senderName(), ChatUi.SAND));
                rec.sendMessage(ChatUi.rail(
                        tr(rec, "Drop Zone", "Точка сброса"),
                        String.format(Locale.US, "X %d, Z %d (%s)", bx, bz, world.getName()),
                        ChatUi.CYAN
                ));
            }
        }
    }

    public boolean isCargoPodInteraction(UUID interactionUuid) {
        return interactionUuid != null && cargoInteractionToId.containsKey(interactionUuid);
    }

    public boolean tryClaimCargoPod(Player player, UUID interactionUuid) {
        if (player == null || !player.isOnline() || interactionUuid == null) {
            return false;
        }
        String deliveryId = cargoInteractionToId.get(interactionUuid);
        if (deliveryId == null) {
            return false;
        }

        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            player.sendMessage(Component.text(
                    tr(player, "✖ You cannot open a cargo pod right now.", "✖ Сейчас вы не можете вскрыть грузовую капсулу."),
                    ChatUi.CORAL
            ));
            return true;
        }
        if (!plugin.isAdmin(player) && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Switch to Survival mode to claim items from a cargo pod.",
                            "✖ Переключитесь в режим Выживания, чтобы забрать предметы из грузовой капсулы."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return true;
        }

        RocketDataStore.CargoDelivery del = plugin.getDataStore().getCargoDelivery(deliveryId);
        LandedCargoPod landed = landedCargoPods.get(deliveryId);
        if (del == null) {
            cargoInteractionToId.remove(interactionUuid);
            if (landed != null && landed.visual != null) {
                landed.visual.remove();
            }
            landedCargoPods.remove(deliveryId);
            return true;
        }

        boolean isOwnerOrSender = player.getUniqueId().equals(del.recipientUuid())
                || (del.senderUuid() != null && player.getUniqueId().equals(del.senderUuid()))
                || plugin.isAdmin(player);
        long landedAt = landed != null ? landed.landedAtMs : del.createdAtMs();
        long lockRemainingMs = (landedAt + plugin.getCargoOwnerLockSeconds() * 1000L) - System.currentTimeMillis();
        if (!isOwnerOrSender && lockRemainingMs > 0L) {
            long sec = Math.max(1L, (lockRemainingMs + 999L) / 1000L);
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ This pod is protected by " + del.recipientName() + "'s biometric lock for " + sec + "s.",
                            "✖ Капсула защищена биометрическим замком получателя " + del.recipientName() + " ещё " + sec + " сек."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return true;
        }

        // Atomic single-use claim persisted immediately to disk (zero duplication risk)
        List<ItemStack> claimedItems = plugin.getDataStore().claimCargoDelivery(deliveryId);
        cargoInteractionToId.remove(interactionUuid);
        if (landed != null) {
            landedCargoPods.remove(deliveryId);
            if (landed.visual != null) {
                Location fxLoc = landed.visual.getOrigin().add(0.0, 1.0, 0.0);
                if (fxLoc.getWorld() != null) {
                    fxLoc.getWorld().spawnParticle(Particle.END_ROD, fxLoc, 24, 0.7, 0.6, 0.7, 0.08);
                    fxLoc.getWorld().spawnParticle(Particle.CLOUD, fxLoc, 14, 0.6, 0.3, 0.6, 0.04);
                }
                landed.visual.remove();
            }
        }

        if (claimedItems.isEmpty()) {
            player.sendMessage(Component.text(
                    tr(player, "▸ This cargo pod has already been unpacked.", "▸ Эта капсула уже была распакована."),
                    ChatUi.GOLD
            ));
            return true;
        }

        for (ItemStack item : claimedItems) {
            RocketItemCatalog.giveOrDrop(player, item);
        }
        plugin.getSoundUtil().playMeteorChime(player.getLocation());
        player.sendMessage(ChatUi.header(
                "",
                tr(player, "Orbital Delivery", "Орбитальная доставка"),
                tr(player, "Cargo received", "Груз получен")
        ));
        player.sendMessage(ChatUi.rail(tr(player, "Sender", "Отправитель"), del.senderName(), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(
                tr(player, "Items received", "Получено позиций"),
                tr(player, claimedItems.size() + " stacks", claimedItems.size() + " шт."),
                ChatUi.MINT
        ));
        return true;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Emergency 3D Parachute Ejection & Atmospheric Drop Pod Descent
    // ─────────────────────────────────────────────────────────────────────

    public void deployEmergencyParachute(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID pid = player.getUniqueId();
        if (activeParachutes.containsKey(pid)) {
            return;
        }

        RideBinding existingRide = playerRides.get(pid);
        if (existingRide != null) {
            if (existingRide.kind != SeatKind.STRIKE_RIDER) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ Ejection chute is only available while riding a strike missile.",
                                "✖ Катапульта доступна только при полёте верхом на ударной ракете."),
                        ChatUi.CORAL
                ));
                return;
            }
            releaseRideBinding(existingRide, false);
        }

        cleanupRideModifiers(player);
        clearJetFeatherModifiers(player);
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }

        Vector ejectDir = loc.getDirection().setY(0.0);
        if (ejectDir.lengthSquared() < 0.01) {
            ejectDir = new Vector(0.4, 0.0, 0.4);
        } else {
            ejectDir.normalize().multiply(0.45);
        }
        // Softly arrest downward velocity on auto-deploy, or provide a light upward boost on manual ejection
        double currentVy = player.getVelocity().getY();
        double nextVy = currentVy < -0.6 ? -0.18 : 0.54;
        player.setVelocity(new Vector(ejectDir.getX(), nextVy, ejectDir.getZ()));
        player.setFallDistance(0.0f);

        plugin.getSoundUtil().playStage(loc, 75.0);
        world.spawnParticle(Particle.CLOUD, loc.clone().add(0.0, 1.2, 0.0), 18, 0.65, 0.45, 0.65, 0.05);

        setTransientModifier(player, Attribute.GRAVITY, chuteGravityKey, -0.82, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        setTransientModifier(player, Attribute.SAFE_FALL_DISTANCE, chuteSafeFallKey, 500.0, AttributeModifier.Operation.ADD_NUMBER);
        grantFallImmunity(pid, 48_000L);

        RocketModelRig.ParachuteVisual chuteVisual = RocketModelRig.ParachuteVisual.spawn(loc, false, true);
        activeParachutes.put(pid, new ParachuteSession(pid, chuteVisual));

        player.showTitle(Title.title(
                Component.text(tr(player, "✦ Parachute Deployed", "✦ Парашют раскрыт"), ChatUi.GOLD),
                Component.text(tr(player, "3D canopy stabilized · Smooth descent", "3D-купол стабилизирован · Плавное снижение"), ChatUi.SAND),
                Title.Times.times(Duration.ofMillis(120), Duration.ofMillis(1400), Duration.ofMillis(350))
        ));
    }

    public void startDropPodDescent(Player player, Location landingTarget, boolean announce) {
        if (player == null || !player.isOnline() || landingTarget == null || landingTarget.getWorld() == null) {
            return;
        }
        UUID pid = player.getUniqueId();

        endParachuteSession(pid, false);
        endDropPodSession(pid, false);
        cleanupPlayerModifiers(player);

        World world = landingTarget.getWorld();
        int cx = landingTarget.getBlockX() >> 4;
        int cz = landingTarget.getBlockZ() >> 4;
        world.addPluginChunkTicket(cx, cz, plugin);
        long chunkKey = chunkKey(cx, cz);

        int bx = landingTarget.getBlockX();
        int bz = landingTarget.getBlockZ();
        int groundBlockY = Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(bx, bz));
        Location resolvedLanding = new Location(world, bx + 0.5, groundBlockY + 1.0, bz + 0.5);

        double entryY = Math.max(
                resolvedLanding.getY() + 120.0,
                Math.min(900.0, plugin.getDropPodEntryY())
        );
        double chuteY = Math.max(resolvedLanding.getY() + 42.0, Math.min(entryY - 90.0, plugin.getDropPodChuteY()));
        Location startPos = new Location(world, resolvedLanding.getX(), entryY, resolvedLanding.getZ(), player.getLocation().getYaw(), 22.0f);

        player.setFallDistance(0.0f);
        plugin.allowOrbitExit(pid, 15_000L);
        if (!player.getWorld().equals(world) || player.getLocation().distanceSquared(startPos) > 4.0) {
            player.teleport(startPos);
        }

        RocketModelRig.ParachuteVisual podVisual = RocketModelRig.ParachuteVisual.spawn(startPos, true, false);
        ArmorStand seat = spawnSeatEntity(startPos.clone().add(0.0, 0.35, 0.0));
        RideBinding binding = new RideBinding(pid, seat, SeatKind.DROP_POD, 0);

        DropPodSession session = new DropPodSession(
                pid,
                world,
                startPos,
                resolvedLanding,
                chuteY,
                podVisual,
                binding,
                chunkKey
        );
        binding.dropPod = session;

        playerRides.put(pid, binding);
        seatToBinding.put(seat.getUniqueId(), binding);
        seat.addPassenger(player);

        setTransientModifier(player, CAMERA_DISTANCE_ATTRIBUTE, rideCameraKey, 4.5, AttributeModifier.Operation.ADD_NUMBER);
        setTransientModifier(player, Attribute.SAFE_FALL_DISTANCE, rideSafeFallKey, 500.0, AttributeModifier.Operation.ADD_NUMBER);
        grantFallImmunity(pid, 95_000L);

        activeDropPods.put(pid, session);

        if (announce) {
            player.showTitle(Title.title(
                    Component.text(tr(player, "✦ Atmospheric Entry", "✦ Вход в атмосферу"), ChatUi.GOLD),
                    Component.text(tr(player, "Heat shield active · Orbital descent", "Тепловой экран активирован · Спуск с орбиты"), ChatUi.SAND),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1900), Duration.ofMillis(350))
            ));
            player.sendMessage(ChatUi.header("", tr(player, "Drop Pod", "Спускаемая капсула"), world.getName()));
            player.sendMessage(ChatUi.rail(
                    tr(player, "Entry Altitude", "Высота входа"),
                    formatSpacedInt((int) Math.round(entryY)) + tr(player, " m", " м"),
                    ChatUi.GOLD
            ));
            player.sendMessage(ChatUi.rail(
                    tr(player, "Landing Zone", "Точка посадки"),
                    String.format(Locale.US, "X %.0f, Z %.0f", resolvedLanding.getX(), resolvedLanding.getZ()),
                    ChatUi.CYAN
            ));
            plugin.getSoundUtil().playReentryRoar(startPos, 175.0);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Status, Abort, and Interaction Hooks
    // ─────────────────────────────────────────────────────────────────────

    public boolean isRidingRocket(UUID playerUuid) {
        return playerUuid != null && playerRides.containsKey(playerUuid);
    }

    public boolean isSeatEntity(UUID entityUuid) {
        return entityUuid != null && seatToBinding.containsKey(entityUuid);
    }

    public boolean hasFallImmunity(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        Long until = fallImmunityUntilMs.get(playerUuid);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() > until) {
            fallImmunityUntilMs.remove(playerUuid);
            return false;
        }
        return true;
    }

    public void grantFallImmunity(UUID playerUuid, long durationMillis) {
        if (playerUuid == null || durationMillis <= 0L) {
            return;
        }
        long target = System.currentTimeMillis() + durationMillis;
        fallImmunityUntilMs.merge(playerUuid, target, Math::max);
    }

    public boolean handleRiderDismount(Player player, Entity dismounted) {
        if (player == null || dismounted == null) {
            return false;
        }
        UUID pid = player.getUniqueId();
        if (intentionalDismounts.contains(pid)) {
            return false;
        }
        RideBinding binding = seatToBinding.get(dismounted.getUniqueId());
        if (binding == null || !binding.playerUuid.equals(pid)) {
            return false;
        }

        if (binding.kind == SeatKind.SPACECRAFT_CREW) {
            String craft = plugin.getCraftName();
            player.sendActionBar(Component.text(
                    tr(player,
                            "▸ " + craft + " cabin is sealed · Ascending to orbit",
                            "▸ Кабина «" + craft + "» герметична · Выход на орбиту"),
                    ChatUi.CYAN
            ));
            return true;
        }
        if (binding.kind == SeatKind.DROP_POD) {
            player.sendActionBar(Component.text(
                    tr(player,
                            "▸ Drop pod is sealed · Wait for soft touchdown",
                            "▸ Спускаемая капсула герметична · Дождитесь мягкой посадки"),
                    ChatUi.GOLD
            ));
            return true;
        }

        resetDarkenedSky(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                deployEmergencyParachute(player);
            }
        });
        return false;
    }

    public void handlePlayerQuitOrDeath(Player player) {
        if (player == null) {
            return;
        }
        UUID pid = player.getUniqueId();
        for (ActiveFlight f : activeFlights) {
            if (f.bossBar != null && f.bossBarViewers.remove(pid)) {
                player.hideBossBar(f.bossBar);
            }
        }
        RideBinding ride = playerRides.get(pid);
        if (ride != null) {
            if (ride.kind == SeatKind.DROP_POD) {
                endDropPodSession(pid, true);
            } else {
                releaseRideBinding(ride, true);
            }
        }
        endParachuteSession(pid, false);
        jetFeatherUntilMs.remove(pid);
        grappleSafeFallUntilMs.remove(pid);
        resetDarkenedSky(player);
        cleanupPlayerModifiers(player);
    }

    public void cleanupPlayerModifiers(Player player) {
        if (player == null) {
            return;
        }
        resetDarkenedSky(player);
        cleanupRideModifiers(player);
        removeModifier(player, Attribute.GRAVITY, chuteGravityKey);
        removeModifier(player, Attribute.SAFE_FALL_DISTANCE, chuteSafeFallKey);
        clearJetFeatherModifiers(player);
        grappleSafeFallUntilMs.remove(player.getUniqueId());
        removeModifier(player, Attribute.SAFE_FALL_DISTANCE, grappleSafeFallKey);
    }

    private void setSkyTimeForPlayer(Player player, long timeTicks) {
        if (player == null || !player.isOnline()) {
            return;
        }
        darkenedSkyPlayers.add(player.getUniqueId());
        try {
            player.setPlayerTime(timeTicks, false);
        } catch (Throwable ignored) {
        }
    }

    private void resetDarkenedSky(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        darkenedSkyPlayers.remove(playerUuid);
        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null) {
            try {
                player.resetPlayerTime();
            } catch (Throwable ignored) {
            }
        }
    }

    private void resetDarkenedSky(Player player) {
        if (player == null) {
            return;
        }
        if (darkenedSkyPlayers.remove(player.getUniqueId())) {
            try {
                player.resetPlayerTime();
            } catch (Throwable ignored) {
            }
        }
    }

    private void cleanupRideModifiers(Player player) {
        removeModifier(player, CAMERA_DISTANCE_ATTRIBUTE, rideCameraKey);
        removeModifier(player, Attribute.SAFE_FALL_DISTANCE, rideSafeFallKey);
    }

    private void clearJetFeatherModifiers(Player player) {
        jetFeatherUntilMs.remove(player.getUniqueId());
        removeModifier(player, Attribute.GRAVITY, jetFeatherGravityKey);
        removeModifier(player, Attribute.SAFE_FALL_DISTANCE, jetSafeFallKey);
    }

    public void abortAllFlights() {
        abortAllFlights(true);
    }

    private void abortAllFlights(boolean allowParachute) {
        for (ActiveFlight flight : new ArrayList<>(activeFlights)) {
            cleanupFlight(flight, true, allowParachute);
        }
        activeFlights.clear();
    }

    public int getActiveFlightCount() {
        return activeFlights.size();
    }

    public boolean hasLiveEntities() {
        return !activeFlights.isEmpty()
                || !activeParachutes.isEmpty()
                || !activeDropPods.isEmpty()
                || !activeCargoDrops.isEmpty()
                || !landedCargoPods.isEmpty()
                || !activeStarFlares.isEmpty()
                || !activeInterceptSpheres.isEmpty()
                || (System.currentTimeMillis() - lastEntityActivityMs < 5_000L);
    }

    public void markTransientFxActivity() {
        this.lastEntityActivityMs = System.currentTimeMillis();
    }

    public void onChunkLoaded(World world, int cx, int cz) {
        if (world == null) {
            return;
        }
        for (RocketDataStore.CargoDelivery del : plugin.getDataStore().getPendingCargoDeliveries()) {
            if (activeCargoDrops.containsKey(del.id()) || landedCargoPods.containsKey(del.id())) {
                continue;
            }
            Location loc = del.targetLocation();
            if (loc != null && world.equals(loc.getWorld())
                    && (loc.getBlockX() >> 4) == cx && (loc.getBlockZ() >> 4) == cz) {
                trySpawnLandedCargoPodIfChunkLoaded(del);
            }
        }
    }

    public void onChunkUnloaded(World world, int cx, int cz) {
        if (world == null || landedCargoPods.isEmpty()) {
            return;
        }
        for (LandedCargoPod lp : new ArrayList<>(landedCargoPods.values())) {
            RocketDataStore.CargoDelivery del = plugin.getDataStore().getCargoDelivery(lp.deliveryId);
            Location loc = del != null ? del.targetLocation() : (lp.visual != null ? lp.visual.getOrigin() : null);
            if (loc != null && world.equals(loc.getWorld())
                    && (loc.getBlockX() >> 4) == cx && (loc.getBlockZ() >> 4) == cz) {
                landedCargoPods.remove(lp.deliveryId);
                if (lp.visual != null) {
                    if (lp.visual.getInteractionUuid() != null) {
                        cargoInteractionToId.remove(lp.visual.getInteractionUuid());
                    }
                    lp.visual.remove();
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Main 20 Hz Simulation Loop
    // ─────────────────────────────────────────────────────────────────────

    private void tickAll() {
        globalTickCounter++;
        if (!activeFlights.isEmpty() || !activeParachutes.isEmpty() || !activeDropPods.isEmpty()
                || !activeCargoDrops.isEmpty() || !activeStarFlares.isEmpty()) {
            lastEntityActivityMs = System.currentTimeMillis();
        }

        // 1. Active missile, spacecraft, and ABM interceptor flights (iterated over snapshot copy)
        for (ActiveFlight flight : new ArrayList<>(activeFlights)) {
            if (flight.finished) {
                activeFlights.remove(flight);
                continue;
            }
            try {
                boolean keep = tickFlight(flight);
                if (!keep || flight.finished) {
                    cleanupFlight(flight, false, false);
                    activeFlights.remove(flight);
                }
            } catch (Throwable ex) {
                plugin.getLogger().warning("[OrbitalArsenal] Flight tick error for " + flight.type + ": " + ex.getMessage());
                cleanupFlight(flight, true, true);
                activeFlights.remove(flight);
            }
        }

        // 2. Emergency 3D parachutes
        for (UUID pid : new ArrayList<>(activeParachutes.keySet())) {
            tickParachute(pid);
        }

        // 3. Atmospheric Drop Pods
        for (UUID pid : new ArrayList<>(activeDropPods.keySet())) {
            tickDropPod(pid);
        }

        // 4. Orbital Cargo Pods (descent and landed lifecycle)
        for (String cid : new ArrayList<>(activeCargoDrops.keySet())) {
            tickCargoDrop(cid);
        }
        if (globalTickCounter % 40L == 0L) {
            tickLandedAndPendingCargoPods();
        }

        // 5. Ion Jet Module feather gravity (6s) and Gravity Grapple safe-fall (4.5s)
        tickJetFeatherSessions();
        tickGrappleSafeFallSessions();

        // 6. Star flares, meteor showers, ABM intercept shock spheres, and flak debris
        tickStarFlares();
        tickMeteorShowers();
        Iterator<MidAirInterceptSphere> iit = activeInterceptSpheres.iterator();
        while (iit.hasNext()) {
            if (!iit.next().step()) {
                iit.remove();
            }
        }
        Iterator<FlakDebris> fit = activeFlakDebris.iterator();
        while (fit.hasNext()) {
            if (!fit.next().step()) {
                fit.remove();
            }
        }
    }

    private boolean tickFlight(ActiveFlight f) {
        if (f.world == null || Bukkit.getWorld(f.world.getUID()) == null) {
            return false;
        }
        f.tick++;

        // Automatic ABM Dome radar scan every 4 ticks
        int minRadarTick = f.orbitalStrike ? 4 : 16;
        if (f.type.isInterceptableStrike() && !f.targetedByAbm && !f.mirvSplit && f.tick >= minRadarTick && f.tick % 4 == 0) {
            boolean prevFlag = insideAutoAbmDispatch;
            insideAutoAbmDispatch = true;
            try {
                if (plugin.getLaunchPadManager().tryAutoIntercept(f.world, f.currentPos, f.targetLoc, f.type, f.flightId)) {
                    f.targetedByAbm = true;
                }
            } finally {
                insideAutoAbmDispatch = prevFlag;
            }
        }

        return switch (f.profile) {
            case BALLISTIC_ARC -> tickBallisticArc(f);
            case MIRV_CARRIER -> tickMirvCarrier(f);
            case KINETIC_STRIKE -> tickKineticStrike(f);
            case SPACECRAFT_ASCENT -> tickSpacecraftAscent(f);
            case ABM_INTERCEPTOR -> tickAbmInterceptor(f);
            case CRUISE_TERRAIN -> tickCruiseTerrain(f);
            case BUNKER_PENETRATOR -> tickBallisticArc(f);
            case CLUSTER_BARRAGE -> tickAirburstCarrier(f, true);
            case INCENDIARY_AIRBURST -> tickAirburstCarrier(f, false);
            case TSAR_PARACHUTE -> tickTsarParachute(f);
        };
    }

    // ─── A. Ballistic Arc (NUKE, THERMOBARIC, SINGULARITY, EMP, CRYO, SUPERNOVA, BUNKER_BUSTER) ───

    private boolean tickBallisticArc(ActiveFlight f) {
        if (f.tick > Math.max(7200, f.totalFlightTicks * 3 + 200)) {
            return false;
        }

        double stepFactor = ballisticStepMultiplier(f.tick, f.progress, f.launchRampTicks, f.orbitalStrike);
        double pacingFactor = computeAdaptiveChunkPacing(f, f.currentPos, f.currentVelocity);
        double dt = (stepFactor * pacingFactor) / Math.max(1.0, (double) f.totalFlightTicks);
        f.progress = Math.min(1.0, f.progress + dt);
        double u = f.progress;

        int estTicksLeft = Math.max(0, (int) Math.round((1.0 - u) * f.totalFlightTicks / Math.max(0.25, stepFactor * pacingFactor)));
        if (!f.targetZonePreloaded && estTicksLeft <= 120) {
            preloadTargetZoneAsync(f);
        }
        if (!f.sirenPlayed && estTicksLeft <= 105 && !f.type.isAlwaysSafe()) {
            f.sirenPlayed = true;
            plugin.getSoundUtil().playSiren(f.targetLoc, 185.0);
            notifyTargetZone(f);
        }

        Location prevPos = f.currentPos != null ? f.currentPos.clone() : f.p0.clone();
        Location pos = evalCubicBezier(f.world, f.p0, f.p1, f.p2, f.p3, u);
        f.currentPos = pos.clone();
        f.currentVelocity = pos.toVector().subtract(prevPos.toVector());

        Vector tangent = evalCubicBezierDerivative(f.p0, f.p1, f.p2, f.p3, u);
        if (tangent.lengthSquared() < 1.0e-5) {
            tangent = new Vector(0.0, -1.0, 0.0);
        } else {
            tangent.normalize();
        }

        // Async corridor chunk prefetching for riders and Moonrise-safe visual lifecycle
        if (!f.rides.isEmpty() && f.tick % 4 == 0) {
            prefetchFlightCorridorAsync(f, pos, tangent);
        }
        boolean posChunkLoaded = LaunchPadManager.isPadChunkReady(f.world, pos.getBlockX() >> 4, pos.getBlockZ() >> 4);
        ensureFlightVisualForChunk(f, pos, posChunkLoaded);

        // Heavy liftoff: wide flame-trench exhaust carpet and ground tremor for the first ~2.8s
        double altAbovePad = pos.getY() - f.launchOrigin.getY();
        if (!f.orbitalStrike && posChunkLoaded && altAbovePad <= 40.0 && f.tick <= 70) {
            spawnFlameTrenchPlume(f.world, f.launchOrigin, altAbovePad);
            if (isHeavyLiftoffType(f.type) && f.tick <= 55 && (f.tick - f.lastRumbleTick) >= 16) {
                f.lastRumbleTick = f.tick;
                plugin.getSoundUtil().playDeepRumble(pos, 210.0, 0.90f);
                applyLaunchGroundTremor(f.world, f.launchOrigin, 38.0, 0.08);
            }
        }

        // Transonic Mach 1 condensation cone
        if (posChunkLoaded) {
            triggerMachVaporConeIfReady(f, pos, tangent, f.orbitalStrike ? 14 : 44);
        }

        // Apogee Stage 1 separation and upper-stage ignition flash
        if (!f.stage1Detached && !f.orbitalStrike && u >= 0.48) {
            f.stage1Detached = true;
            if (posChunkLoaded && f.visual != null && f.visual.isAlive()) {
                Vector backward = tangent.clone().multiply(-0.35).add(new Vector(0.0, -0.25, 0.0));
                f.visual.detachStage(1, backward);
                plugin.getSoundUtil().playSonicBoom(pos, 175.0);
                plugin.getSoundUtil().playStage(pos, 160.0);
                RocketModelRig.spawnFlash(f.world, pos, 2, 0.35, 0.35, 0.35, Color.fromRGB(255, 224, 130));
                f.world.spawnParticle(Particle.FLAME, pos, 32, 0.65, 0.65, 0.65, 0.16);
            }
        }

        float roll = (f.tick * 0.06f);
        if (posChunkLoaded && f.visual != null && f.visual.isAlive()) {
            float thrust = u < 0.72 ? 1.0f : Math.max(0.45f, (float) (1.0 - (u - 0.72) * 1.8));
            f.visual.setThrustIntensity(thrust);
            f.visual.updateTransform(pos, new Vector3f((float) tangent.getX(), (float) tangent.getY(), (float) tangent.getZ()), roll);
            spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), tangent);
        }

        // Terminal dive (~3.8s to impact): fiery bolide plasma, ground warning ring, and roar
        if (!f.type.isAlwaysSafe() && posChunkLoaded && estTicksLeft <= 76 && estTicksLeft > 0
                && (f.orbitalStrike || (u >= 0.50 && tangent.getY() < -0.10))) {
            Location noseLoc = (f.visual != null && f.visual.isAlive()) ? f.visual.getNoseLocation() : pos;
            updateTerminalDiveEffects(f, noseLoc, tangent, estTicksLeft);
        }

        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(u);
        }
        Player lv = resolveFlightLocaleViewer(f);
        String suffix = f.profile == FlightProfile.BUNKER_PENETRATOR && estTicksLeft <= 45
                ? tr(lv, "Vertical Penetration", "Вертикальный пробой")
                : (pacingFactor < 0.99 ? tr(lv, "Streaming Route", "Прогрузка маршрута") : null);
        updateFlightBossBar(f, u, f.currentVelocity.length(), pos.getY(), estTicksLeft / 20.0, suffix);
        updateFlightSeats(f, pos, tangent, estTicksLeft);

        if (f.progress >= 1.0) {
            if (holdUntilTargetChunkReady(f)) {
                return true;
            }
            if (!f.targetSurfaceResolved) {
                resolveTargetSurfaceIfLoaded(f, f.airburstOffsetY);
            }
            releaseAllSeatsBeforeImpact(f, false);
            if (f.reentryPlasma != null) {
                f.reentryPlasma.remove();
                f.reentryPlasma = null;
            }
            if (f.visual != null) {
                f.visual.remove();
                f.visual = null;
            }
            Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
            plugin.getWarheadEngine().detonate(f.type, f.mode, f.targetLoc, initiator);
            return false;
        }
        return true;
    }

    // ─── A2. Cruise Missile (CRUISE_TERRAIN: <= 2.1 bl/tick terrain-following + async streaming) ───

    private boolean tickCruiseTerrain(ActiveFlight f) {
        if (f.tick > Math.max(7200, f.totalFlightTicks + 600)) {
            return false;
        }
        Location prevPos = f.currentPos != null ? f.currentPos.clone() : f.launchOrigin.clone();
        Location nextPos;
        Vector tangent;
        int estTicksLeft;
        String phaseSuffix = null;
        Player lv = resolveFlightLocaleViewer(f);

        if (!f.cruiseBoosterDropped && f.tick <= 18) {
            // Phase 1: solid-fuel vertical booster climb (+22 blocks)
            double boostFrac = f.tick / 18.0;
            double y = f.launchOrigin.getY() + 22.0 * (boostFrac * (0.45 + 0.55 * boostFrac));
            nextPos = new Location(f.world, f.launchOrigin.getX(), y, f.launchOrigin.getZ());
            tangent = new Vector(0.0, 1.0, 0.0);
            spawnFlameTrenchPlume(f.world, f.launchOrigin, y - f.launchOrigin.getY());
            estTicksLeft = Math.max(10, f.totalFlightTicks - f.tick);
            phaseSuffix = tr(lv, "Booster Ignition", "Разгон ускорителя");

            if (f.tick == 18) {
                f.cruiseBoosterDropped = true;
                f.cruiseSmoothedY = y;
                if (f.visual != null && f.visual.isAlive()) {
                    f.visual.detachStage(1, new Vector(0.0, -0.45, 0.0));
                }
                plugin.getSoundUtil().playStage(nextPos, 155.0);
                plugin.getSoundUtil().playJetWhine(nextPos, 165.0, 1.0f);
                f.lastJetSoundTick = f.tick;
                RocketModelRig.spawnFlash(f.world, nextPos, 2, 0.3, 0.3, 0.3, Color.fromRGB(255, 224, 130));
            }
        } else {
            // Phase 2: low-altitude terrain-following cruise (strictly <= 2.1 bl/tick, 1.8 with rider)
            double dx = f.targetLoc.getX() - prevPos.getX();
            double dz = f.targetLoc.getZ() - prevPos.getZ();
            double remHoriz = Math.hypot(dx, dz);
            Vector horizDir = remHoriz > 0.05 ? new Vector(dx / remHoriz, 0.0, dz / remHoriz) : new Vector(1.0, 0.0, 0.0);

            if (f.tick % 4 == 0) {
                prefetchFlightCorridorAsync(f, prevPos, horizDir);
            }
            double maxCapBpt = f.rides.isEmpty() ? 2.10 : 1.80;
            double baseSpeed = Math.min(maxCapBpt, Math.max(1.15, f.cruiseSpeedBpt));
            double pacingFactor = computeAdaptiveChunkPacing(f, prevPos, horizDir);
            double cruiseSpeed = Math.min(maxCapBpt, baseSpeed * pacingFactor);
            estTicksLeft = Math.max(0, (int) Math.round(remHoriz / Math.max(0.45, cruiseSpeed)));

            if (!f.targetZonePreloaded && estTicksLeft <= 120) {
                preloadTargetZoneAsync(f);
            }

            double stepH = Math.min(remHoriz, cruiseSpeed);
            double nx = remHoriz > 0.05 ? prevPos.getX() + horizDir.getX() * stepH : f.targetLoc.getX();
            double nz = remHoriz > 0.05 ? prevPos.getZ() + horizDir.getZ() * stepH : f.targetLoc.getZ();

            double targetY;
            if (remHoriz > 45.0) {
                // Never call getHighestBlockYAt in an unloaded chunk
                int bx = (int) Math.floor(nx);
                int bz = (int) Math.floor(nz);
                int cx = bx >> 4;
                int cz = bz >> 4;
                if (f.world.isChunkLoaded(cx, cz)) {
                    int surfY = Math.max(f.world.getMinHeight() + 4, f.world.getHighestBlockYAt(bx, bz));
                    targetY = Math.max(f.targetLoc.getY() + 14.0, surfY + f.cruiseClearanceY);
                } else {
                    targetY = f.cruiseSmoothedY;
                    requestAsyncChunkPrefetch(f, cx, cz);
                }
                f.cruiseSmoothedY = f.cruiseSmoothedY * 0.80 + targetY * 0.20;
                phaseSuffix = pacingFactor < 0.99
                        ? tr(lv, "Terrain · Streaming", "Огибание · Прогрузка")
                        : tr(lv, "Terrain Following", "Огибание рельефа");
            } else if (remHoriz > 16.0) {
                if (!f.cruisePopupAnnounced) {
                    f.cruisePopupAnnounced = true;
                    if (!f.sirenPlayed) {
                        f.sirenPlayed = true;
                        plugin.getSoundUtil().playSiren(f.targetLoc, 165.0);
                        notifyTargetZone(f);
                    }
                    plugin.getSoundUtil().playJetWhine(prevPos, 175.0, 1.24f);
                    f.lastJetSoundTick = f.tick;
                }
                targetY = f.targetLoc.getY() + Math.max(34.0, f.cruiseClearanceY + 10.0);
                f.cruiseSmoothedY = f.cruiseSmoothedY * 0.74 + targetY * 0.26;
                phaseSuffix = tr(lv, "Terminal Pop-Up", "Боевая горка");
            } else {
                double diveFrac = Math.max(0.0, Math.min(1.0, 1.0 - (remHoriz / 16.0)));
                double dropStep = Math.max(2.1, Math.abs(f.cruiseSmoothedY - f.targetLoc.getY()) * (0.30 + diveFrac * 0.55));
                if (f.cruiseSmoothedY > f.targetLoc.getY()) {
                    f.cruiseSmoothedY = Math.max(f.targetLoc.getY(), f.cruiseSmoothedY - dropStep);
                } else {
                    f.cruiseSmoothedY = Math.min(f.targetLoc.getY(), f.cruiseSmoothedY + dropStep);
                }
                phaseSuffix = tr(lv, "Terminal Dive", "Терминальное пике");
            }

            nextPos = new Location(f.world, nx, f.cruiseSmoothedY, nz);
            tangent = nextPos.toVector().subtract(prevPos.toVector());
            if (tangent.lengthSquared() < 1.0e-5) {
                tangent = new Vector(0.0, -1.0, 0.0);
            } else {
                tangent.normalize();
            }

            boolean posLoaded = f.world.isChunkLoaded(nextPos.getBlockX() >> 4, nextPos.getBlockZ() >> 4);
            if (posLoaded && (f.tick - f.lastJetSoundTick) >= 26) {
                f.lastJetSoundTick = f.tick;
                float pitch = remHoriz <= 30.0 ? 1.22f : 1.02f;
                plugin.getSoundUtil().playJetWhine(nextPos, 160.0, pitch);
            }
            if (posLoaded && remHoriz <= 24.0) {
                Location nose = (f.visual != null && f.visual.isAlive()) ? f.visual.getNoseLocation() : nextPos;
                updateTerminalDiveEffects(f, nose, tangent, Math.max(1, estTicksLeft));
            }
        }

        f.currentPos = nextPos.clone();
        f.currentVelocity = nextPos.toVector().subtract(prevPos.toVector());
        boolean nextLoaded = LaunchPadManager.isPadChunkReady(f.world, nextPos.getBlockX() >> 4, nextPos.getBlockZ() >> 4);
        ensureFlightVisualForChunk(f, nextPos, nextLoaded);

        if (nextLoaded && f.visual != null && f.visual.isAlive()) {
            f.visual.setThrustIntensity(1.0f);
            f.visual.updateTransform(nextPos, tangent);
            spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), tangent);
        }

        double totalHoriz = Math.max(12.0, Math.hypot(f.targetLoc.getX() - f.launchOrigin.getX(), f.targetLoc.getZ() - f.launchOrigin.getZ()));
        double remNow = Math.hypot(f.targetLoc.getX() - nextPos.getX(), f.targetLoc.getZ() - nextPos.getZ());
        double remAlt = Math.abs(nextPos.getY() - f.targetLoc.getY());
        double prog = Math.max(0.0, Math.min(1.0, 1.0 - (remNow / totalHoriz)));
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(prog);
        }
        updateFlightBossBar(f, prog, f.currentVelocity.length(), nextPos.getY(), estTicksLeft / 20.0, phaseSuffix);
        updateFlightSeats(f, nextPos, tangent, estTicksLeft);

        if (f.cruiseBoosterDropped && ((remNow <= 2.3 && remAlt <= 3.5) || f.tick >= Math.max(7000, f.totalFlightTicks + 500))) {
            if (holdUntilTargetChunkReady(f)) {
                return true;
            }
            if (!f.targetSurfaceResolved) {
                resolveTargetSurfaceIfLoaded(f, 0.0);
            }
            releaseAllSeatsBeforeImpact(f, false);
            if (f.reentryPlasma != null) {
                f.reentryPlasma.remove();
                f.reentryPlasma = null;
            }
            if (f.visual != null) {
                f.visual.remove();
                f.visual = null;
            }
            Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
            plugin.getWarheadEngine().detonate(WarheadClass.CRUISE, f.mode, f.targetLoc, initiator);
            return false;
        }
        return true;
    }

    // ─── A3. Airburst Carriers (CLUSTER Y+50 / INCENDIARY Y+36) ───

    private boolean tickAirburstCarrier(ActiveFlight f, boolean cluster) {
        if (f.tick > Math.max(7200, f.totalFlightTicks * 3 + 200)) {
            return false;
        }
        double stepFactor = ballisticStepMultiplier(f.tick, f.progress, f.launchRampTicks, f.orbitalStrike);
        double pacingFactor = computeAdaptiveChunkPacing(f, f.currentPos, f.currentVelocity);
        double dt = (stepFactor * pacingFactor) / Math.max(1.0, (double) f.totalFlightTicks);
        f.progress = Math.min(1.0, f.progress + dt);
        double u = f.progress;

        int estTicksLeft = Math.max(0, (int) Math.round((1.0 - u) * f.totalFlightTicks / Math.max(0.25, stepFactor * pacingFactor)));
        if (!f.targetZonePreloaded && estTicksLeft <= 120) {
            preloadTargetZoneAsync(f);
        }
        if (!f.sirenPlayed && estTicksLeft <= 95) {
            f.sirenPlayed = true;
            plugin.getSoundUtil().playSiren(f.targetLoc, 175.0);
            notifyTargetZone(f);
        }

        Location prevPos = f.currentPos != null ? f.currentPos.clone() : f.p0.clone();
        Location pos = evalCubicBezier(f.world, f.p0, f.p1, f.p2, f.p3, u);
        f.currentPos = pos.clone();
        f.currentVelocity = pos.toVector().subtract(prevPos.toVector());

        Vector tangent = evalCubicBezierDerivative(f.p0, f.p1, f.p2, f.p3, u);
        if (tangent.lengthSquared() < 1.0e-5) {
            tangent = new Vector(0.0, -1.0, 0.0);
        } else {
            tangent.normalize();
        }

        if (!f.rides.isEmpty() && f.tick % 4 == 0) {
            prefetchFlightCorridorAsync(f, pos, tangent);
        }
        boolean posLoaded = LaunchPadManager.isPadChunkReady(f.world, pos.getBlockX() >> 4, pos.getBlockZ() >> 4);
        ensureFlightVisualForChunk(f, pos, posLoaded);

        double altAbovePad = pos.getY() - f.launchOrigin.getY();
        if (!f.orbitalStrike && posLoaded && altAbovePad <= 40.0 && f.tick <= 70) {
            spawnFlameTrenchPlume(f.world, f.launchOrigin, altAbovePad);
        }
        if (posLoaded) {
            triggerMachVaporConeIfReady(f, pos, tangent, f.orbitalStrike ? 14 : 40);
        }

        if (posLoaded && f.visual != null && f.visual.isAlive()) {
            f.visual.setThrustIntensity(u < 0.78 ? 1.0f : 0.45f);
            f.visual.updateTransform(pos, tangent);
            spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), tangent);
        }
        if (posLoaded && estTicksLeft <= 64 && estTicksLeft > 0 && (f.orbitalStrike || tangent.getY() < -0.05)) {
            Location nose = (f.visual != null && f.visual.isAlive()) ? f.visual.getNoseLocation() : pos;
            updateTerminalDiveEffects(f, nose, tangent, estTicksLeft);
        }
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(u);
        }
        Player lv = resolveFlightLocaleViewer(f);
        updateFlightBossBar(
                f, u, f.currentVelocity.length(), pos.getY(), estTicksLeft / 20.0,
                cluster
                        ? tr(lv, "Cluster Canister Release", "Выход на раскрытие кассеты")
                        : tr(lv, "Airburst Approach", "Выход на воздушный подрыв")
        );
        updateFlightSeats(f, pos, tangent, estTicksLeft);

        if (f.progress >= 1.0) {
            if (holdUntilTargetChunkReady(f)) {
                return true;
            }
            if (!f.targetSurfaceResolved) {
                resolveTargetSurfaceIfLoaded(f, f.airburstOffsetY);
            }
            releaseAllSeatsBeforeImpact(f, true);
            if (f.reentryPlasma != null) {
                f.reentryPlasma.remove();
                f.reentryPlasma = null;
            }
            if (f.visual != null) {
                f.visual.remove();
                f.visual = null;
            }
            Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
            if (cluster) {
                plugin.getWarheadEngine().detonateClusterBarrage(f.targetLoc, f.mode, initiator);
            } else {
                plugin.getWarheadEngine().detonateIncendiaryAirburst(f.targetLoc, f.mode, initiator);
            }
            return false;
        }
        return true;
    }

    // ─── A4. Tsar Bomba (TSAR_PARACHUTE: suborbital arc -> Y+82 3D parachute -> 3.5s descent -> Y+14 airburst) ───

    private boolean tickTsarParachute(ActiveFlight f) {
        Player lv = resolveFlightLocaleViewer(f);
        if (!f.tsarChuteDeployed) {
            if (f.tick > Math.max(7200, f.totalFlightTicks * 3 + 300)) {
                return false;
            }
            double stepFactor = ballisticStepMultiplier(f.tick, f.progress, f.launchRampTicks, f.orbitalStrike);
            double pacingFactor = computeAdaptiveChunkPacing(f, f.currentPos, f.currentVelocity);
            double dt = (stepFactor * pacingFactor) / Math.max(1.0, (double) f.totalFlightTicks);
            f.progress = Math.min(1.0, f.progress + dt);
            double u = f.progress;

            int estTicksLeft = Math.max(0, (int) Math.round((1.0 - u) * f.totalFlightTicks / Math.max(0.25, stepFactor * pacingFactor)));
            if (!f.targetZonePreloaded && estTicksLeft <= 120) {
                preloadTargetZoneAsync(f);
            }
            if (!f.sirenPlayed && estTicksLeft <= 125) {
                f.sirenPlayed = true;
                plugin.getSoundUtil().playSiren(f.targetLoc, 240.0);
                notifyTargetZone(f);
            }

            Location prevPos = f.currentPos != null ? f.currentPos.clone() : f.p0.clone();
            Location pos = evalCubicBezier(f.world, f.p0, f.p1, f.p2, f.p3, u);
            f.currentPos = pos.clone();
            f.currentVelocity = pos.toVector().subtract(prevPos.toVector());

            Vector tangent = evalCubicBezierDerivative(f.p0, f.p1, f.p2, f.p3, u);
            if (tangent.lengthSquared() < 1.0e-5) {
                tangent = new Vector(0.0, -1.0, 0.0);
            } else {
                tangent.normalize();
            }

            if (!f.rides.isEmpty() && f.tick % 4 == 0) {
                prefetchFlightCorridorAsync(f, pos, tangent);
            }
            boolean posLoaded = LaunchPadManager.isPadChunkReady(f.world, pos.getBlockX() >> 4, pos.getBlockZ() >> 4);
            ensureFlightVisualForChunk(f, pos, posLoaded);

            double altAbovePad = pos.getY() - f.launchOrigin.getY();
            if (!f.orbitalStrike && posLoaded && altAbovePad <= 40.0 && f.tick <= 70) {
                spawnFlameTrenchPlume(f.world, f.launchOrigin, altAbovePad);
                if (f.tick <= 55 && (f.tick - f.lastRumbleTick) >= 14) {
                    f.lastRumbleTick = f.tick;
                    plugin.getSoundUtil().playDeepRumble(pos, 235.0, 0.86f);
                    applyLaunchGroundTremor(f.world, f.launchOrigin, 46.0, 0.11);
                }
            }
            if (posLoaded) {
                triggerMachVaporConeIfReady(f, pos, tangent, f.orbitalStrike ? 14 : 46);
            }

            if (posLoaded && f.visual != null && f.visual.isAlive()) {
                f.visual.setThrustIntensity(u < 0.78 ? 1.0f : 0.45f);
                f.visual.updateTransform(pos, new Vector3f((float) tangent.getX(), (float) tangent.getY(), (float) tangent.getZ()), f.tick * 0.04f);
                spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), tangent);
            }
            if (posLoaded && estTicksLeft <= 68 && estTicksLeft > 0 && (f.orbitalStrike || tangent.getY() < -0.05)) {
                Location nose = (f.visual != null && f.visual.isAlive()) ? f.visual.getNoseLocation() : pos;
                updateTerminalDiveEffects(f, nose, tangent, estTicksLeft);
            }
            if (f.radarArc != null && f.radarArc.isAlive()) {
                f.radarArc.updateProgress(u * 0.72);
            }
            updateFlightBossBar(
                    f, u * 0.72, f.currentVelocity.length(), pos.getY(), (estTicksLeft + 70) / 20.0,
                    tr(lv, "Thermonuclear Delivery", "Доставка термоядерного заряда")
            );
            updateFlightSeats(f, pos, tangent, Math.max(0, estTicksLeft + 70));

            if (f.progress >= 1.0) {
                if (holdUntilTargetChunkReady(f)) {
                    return true;
                }
                if (!f.targetSurfaceResolved) {
                    resolveTargetSurfaceIfLoaded(f, f.airburstOffsetY);
                }
                // Deploy giant 3D brake parachute canopy at Y+82
                f.tsarChuteDeployed = true;
                f.tsarChuteTicks = 0;
                f.tsarChuteStartY = Math.max(pos.getY(), f.targetLoc.getY() + 82.0);
                Location deployPos = new Location(f.world, f.targetLoc.getX(), f.tsarChuteStartY, f.targetLoc.getZ());
                ensureFlightVisualForChunk(f, deployPos, true);
                releaseAllSeatsBeforeImpact(f, true);
                if (f.reentryPlasma != null) {
                    f.reentryPlasma.remove();
                    f.reentryPlasma = null;
                }
                if (f.visual != null && f.visual.isAlive()) {
                    f.visual.detachStage(1, new Vector(0.24, -0.35, -0.22));
                    f.visual.setThrustIntensity(0.0f);
                }
                f.tsarCanopy = RocketModelRig.FxMeshHandle.spawn(
                        plugin,
                        deployPos.clone().add(0.0, 5.2, 0.0),
                        RocketModelRig.FX_PARACHUTE_CANOPY,
                        Material.WHITE_WOOL,
                        5.6f,
                        false,
                        8.0f,
                        2
                );
                plugin.getSoundUtil().playStage(deployPos, 240.0);
                plugin.getSoundUtil().playSiren(f.targetLoc, 260.0);
                f.world.spawnParticle(Particle.CLOUD, deployPos.clone().add(0.0, 4.5, 0.0), 48, 3.2, 1.4, 3.2, 0.08);
            }
            return true;
        }

        // Phase 2: 3.5-second (70 ticks) parachute descent from Y+82 down to Y+14 airburst
        f.tsarChuteTicks++;
        final int chuteTotal = 70;
        double p = Math.min(1.0, f.tsarChuteTicks / (double) chuteTotal);
        double burstY = f.targetLoc.getY() + 14.0;
        double curY = lerp(f.tsarChuteStartY, burstY, p);
        double swayX = Math.sin(f.tsarChuteTicks * 0.14) * 1.1;
        double swayZ = Math.cos(f.tsarChuteTicks * 0.12) * 0.9;
        Location prevPos = f.currentPos != null ? f.currentPos.clone() : f.targetLoc.clone().add(0.0, 82.0, 0.0);
        Location pos = new Location(f.world, f.targetLoc.getX() + swayX, curY, f.targetLoc.getZ() + swayZ);
        f.currentPos = pos.clone();
        f.currentVelocity = pos.toVector().subtract(prevPos.toVector());

        if (f.visual != null && f.visual.isAlive()) {
            Vector downTilt = new Vector(swayX * 0.06, -1.0, swayZ * 0.06).normalize();
            f.visual.updateTransform(pos, downTilt);
        }
        if (f.tsarCanopy != null && f.tsarCanopy.isAlive()) {
            Quaternionf canopyTilt = new Quaternionf()
                    .rotateZ((float) (swayX * 0.08))
                    .rotateX((float) (-swayZ * 0.08))
                    .rotateY(f.tsarChuteTicks * 0.015f);
            f.tsarCanopy.updatePose(pos.clone().add(0.0, 5.2, 0.0), 5.6f, 5.6f, 5.6f, canopyTilt, 2);
        }

        if (f.tsarChuteTicks % 16 == 1) {
            plugin.getSoundUtil().playTerminalApproach(f.targetLoc, pos, 240.0, (float) p);
        }
        if (f.tsarChuteTicks % 3 == 0) {
            double warnR = Math.max(4.0, 34.0 * (1.0 - p * 0.72));
            for (int i = 0; i < 24; i++) {
                double ang = (Math.PI * 2.0 * i) / 24.0 + p * 2.2;
                f.world.spawnParticle(Particle.DUST,
                        f.targetLoc.getX() + Math.cos(ang) * warnR,
                        f.targetLoc.getY() + 0.35,
                        f.targetLoc.getZ() + Math.sin(ang) * warnR,
                        1, 0.0, 0.0, 0.0, 0.0, LASER_CORAL_DUST);
            }
            f.world.spawnParticle(Particle.CLOUD, pos.clone().add(0.0, 2.6, 0.0), 3, 0.6, 0.4, 0.6, 0.01);
        }
        if (f.tsarChuteTicks % 5 == 0) {
            double secLeft = Math.max(0.0, (chuteTotal - f.tsarChuteTicks) / 20.0);
            double radSq = 220.0 * 220.0;
            for (Player pl : f.world.getPlayers()) {
                if (pl.getLocation().distanceSquared(f.targetLoc) <= radSq) {
                    Component bar = Component.text(tr(pl, "⚠ Tsar Bomba on Parachute ", "⚠ «Царь-бомба» на парашюте "), ChatUi.CORAL)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(
                                    String.format(Locale.US, tr(pl, "Detonation %.1fs", "Подрыв %.1f с"), secLeft),
                                    ChatUi.GOLD
                            ));
                    pl.sendActionBar(bar);
                }
            }
        }
        double totalProg = 0.72 + 0.28 * p;
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(totalProg);
        }
        updateFlightBossBar(
                f, totalProg, Math.abs(f.currentVelocity.getY()), curY, (chuteTotal - f.tsarChuteTicks) / 20.0,
                tr(lv, "Parachute Descent", "Спуск на парашюте")
        );

        if (f.tsarChuteTicks >= chuteTotal) {
            if (f.tsarCanopy != null) {
                f.tsarCanopy.remove();
                f.tsarCanopy = null;
            }
            if (f.visual != null) {
                f.visual.remove();
                f.visual = null;
            }
            Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
            plugin.getWarheadEngine().detonate(WarheadClass.TSAR, f.mode, f.targetLoc, initiator);
            return false;
        }
        return true;
    }

    // ─── B. MIRV Carrier (apogee fairing jettison -> golden-angle dispersion ellipse) ───

    private boolean tickMirvCarrier(ActiveFlight f) {
        if (!f.mirvSplit) {
            double splitProgTarget = f.orbitalStrike ? 0.52 : 0.68;
            double stepFactor = ballisticStepMultiplier(f.tick, f.progress, f.launchRampTicks, f.orbitalStrike);
            double pacingFactor = computeAdaptiveChunkPacing(f, f.currentPos, f.currentVelocity);
            double dt = (stepFactor * pacingFactor) / Math.max(1.0, (double) f.totalFlightTicks);
            f.progress = Math.min(splitProgTarget, f.progress + dt);
            double u = f.progress;

            int ticksToSplit = Math.max(0, (int) Math.round((splitProgTarget - u) * f.totalFlightTicks / Math.max(0.25, stepFactor * pacingFactor)));
            if (!f.targetZonePreloaded && ticksToSplit <= 130) {
                preloadTargetZoneAsync(f);
            }

            Location prevPos = f.currentPos != null ? f.currentPos.clone() : f.p0.clone();
            Location pos = f.orbitalStrike
                    ? lerpLocation(f.p0, f.p2, Math.min(1.0, u / Math.max(0.01, splitProgTarget)))
                    : evalCubicBezier(f.world, f.p0, f.p1, f.p2, f.p3, u);
            f.currentPos = pos.clone();
            f.currentVelocity = pos.toVector().subtract(prevPos.toVector());

            Vector tangent = f.orbitalStrike
                    ? f.p2.toVector().subtract(f.p0.toVector())
                    : evalCubicBezierDerivative(f.p0, f.p1, f.p2, f.p3, u);
            if (tangent.lengthSquared() < 1.0e-5) {
                tangent = new Vector(0.0, -1.0, 0.0);
            } else {
                tangent.normalize();
            }

            if (!f.rides.isEmpty() && f.tick % 4 == 0) {
                prefetchFlightCorridorAsync(f, pos, tangent);
            }
            boolean posLoaded = LaunchPadManager.isPadChunkReady(f.world, pos.getBlockX() >> 4, pos.getBlockZ() >> 4);
            ensureFlightVisualForChunk(f, pos, posLoaded);

            if (!f.orbitalStrike && posLoaded && pos.getY() - f.launchOrigin.getY() <= 38.0 && f.tick <= 70) {
                spawnFlameTrenchPlume(f.world, f.launchOrigin, pos.getY() - f.launchOrigin.getY());
            }
            if (posLoaded) {
                triggerMachVaporConeIfReady(f, pos, tangent, f.orbitalStrike ? 14 : 44);
            }

            if (!f.sirenPlayed && ticksToSplit <= 60) {
                f.sirenPlayed = true;
                plugin.getSoundUtil().playSiren(f.targetLoc, 165.0);
                notifyTargetZone(f);
            }

            if (posLoaded && f.visual != null && f.visual.isAlive()) {
                f.visual.updateTransform(pos, tangent);
                spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), tangent);
            }
            if (f.radarArc != null && f.radarArc.isAlive()) {
                f.radarArc.updateProgress(u);
            }
            updateFlightBossBar(f, u, f.currentVelocity.length(), pos.getY(), (ticksToSplit + 45) / 20.0, null);
            updateFlightSeats(f, pos, tangent, Math.max(0, ticksToSplit + 45));

            if (u >= splitProgTarget) {
                if (holdUntilTargetChunkReady(f)) {
                    return true;
                }
                if (!f.targetSurfaceResolved) {
                    resolveTargetSurfaceIfLoaded(f, 0.0);
                }
                deployMirvSubmunitions(f, pos);
            }
            return true;
        }

        boolean anyAlive = false;
        Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
        int total = f.submunitions.size();
        int impactedCount = 0;

        for (MirvSubmunition sub : f.submunitions) {
            if (sub.impacted) {
                impactedCount++;
                continue;
            }
            anyAlive = true;
            sub.elapsed++;
            if (sub.elapsed < sub.startTickOffset) {
                continue;
            }
            int activeTick = sub.elapsed - sub.startTickOffset;
            double p = Math.min(1.0, (double) activeTick / (double) sub.flightTicks);
            double ease = Math.pow(p, 1.32);
            double spiralDecay = Math.sin(p * Math.PI) * sub.spiralRadius;
            double spinAngle = sub.spiralAngleOffset + p * Math.PI * 2.2;

            double x = lerp(sub.startPos.getX(), sub.targetPos.getX(), ease) + Math.cos(spinAngle) * spiralDecay;
            double y = lerp(sub.startPos.getY(), sub.targetPos.getY(), ease) + Math.sin(p * Math.PI) * 14.0;
            double z = lerp(sub.startPos.getZ(), sub.targetPos.getZ(), ease) + Math.sin(spinAngle) * spiralDecay;

            double nextP = Math.min(1.0, (double) (activeTick + 1) / (double) sub.flightTicks);
            double nextEase = Math.pow(nextP, 1.32);
            double nextSpiral = Math.sin(nextP * Math.PI) * sub.spiralRadius;
            double nextAngle = sub.spiralAngleOffset + nextP * Math.PI * 2.2;
            Vector vel = new Vector(
                    lerp(sub.startPos.getX(), sub.targetPos.getX(), nextEase) + Math.cos(nextAngle) * nextSpiral - x,
                    lerp(sub.startPos.getY(), sub.targetPos.getY(), nextEase) + Math.sin(nextP * Math.PI) * 14.0 - y,
                    lerp(sub.startPos.getZ(), sub.targetPos.getZ(), nextEase) + Math.sin(nextAngle) * nextSpiral - z
            );
            Location curLoc = new Location(f.world, x, y, z);
            sub.visual.update(curLoc, vel);

            // Reentry plasma trail on each warhead
            f.world.spawnParticle(Particle.FLAME, curLoc, 4, 0.14, 0.14, 0.14, 0.03);
            if (activeTick % 2 == 0) {
                f.world.spawnParticle(Particle.LAVA, curLoc, 2, 0.12, 0.12, 0.12, 0.04);
                f.world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, curLoc, 2, 0.18, 0.18, 0.18, 0.015);
                f.world.spawnParticle(Particle.END_ROD, curLoc, 1, 0.08, 0.08, 0.08, 0.01);
            }

            if (!sub.whistlePlayed && (sub.flightTicks - activeTick) <= 22) {
                sub.whistlePlayed = true;
                float pitch = 0.92f + (sub.index % 5) * 0.11f;
                plugin.getSoundUtil().playIncomingWhistle(sub.targetPos, 115.0, pitch);
            }

            if (activeTick >= sub.flightTicks) {
                sub.impacted = true;
                sub.visual.remove();
                plugin.getWarheadEngine().detonateMirvSubmunition(
                        sub.targetPos,
                        f.mode,
                        initiator,
                        sub.index,
                        total,
                        f.mirvCraterSession
                );
            }
        }

        double splitProg = 0.52 + 0.48 * (impactedCount / (double) Math.max(1, total));
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(splitProg);
        }
        Player lv = resolveFlightLocaleViewer(f);
        updateFlightBossBar(
                f, splitProg, 3.2, f.targetLoc.getY(), 0.5,
                tr(lv, "Saturation Salvo " + impactedCount + "/" + total, "Ковровый залп " + impactedCount + "/" + total)
        );
        return anyAlive;
    }

    private void deployMirvSubmunitions(ActiveFlight f, Location apexPos) {
        f.mirvSplit = true;
        releaseAllSeatsBeforeImpact(f, true);

        plugin.getSoundUtil().playSonicBoom(apexPos, 210.0);
        plugin.getSoundUtil().playStage(apexPos, 180.0);
        plugin.getSoundUtil().playReentryRoar(f.targetLoc, 160.0);
        RocketModelRig.spawnFlash(f.world, apexPos, 3, 0.8, 0.8, 0.8, Color.fromRGB(255, 224, 130));
        f.world.spawnParticle(Particle.EXPLOSION_EMITTER, apexPos, 2, 1.2, 1.2, 1.2, 0.0);
        f.world.spawnParticle(Particle.FIREWORK, apexPos, 48, 2.0, 1.6, 2.0, 0.22);

        if (f.visual != null) {
            f.visual.detachStage(1, new Vector(0.18, -0.45, -0.18));
            f.visual.remove();
            f.visual = null;
        }

        int count = plugin.getMirvSubmunitionCount();
        int zoneRadius = Math.max(25, plugin.getWarheadRadius(WarheadClass.MIRV));
        List<Location> impactPoints = new ArrayList<>(count);

        // Dispersion ellipse aligned along carrier heading
        double dirX = f.targetLoc.getX() - f.launchOrigin.getX();
        double dirZ = f.targetLoc.getZ() - f.launchOrigin.getZ();
        double dirLen = Math.hypot(dirX, dirZ);
        double fx = dirLen > 1.0 ? dirX / dirLen : 1.0;
        double fz = dirLen > 1.0 ? dirZ / dirLen : 0.0;
        double sx = -fz;
        double sz = fx;
        double semiMajor = zoneRadius * 1.15;
        double semiMinor = zoneRadius * 0.78;

        double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < count; i++) {
            double normR = (i == 0) ? 0.0 : Math.sqrt((double) i / (double) count);
            double theta = i * goldenAngle + ThreadLocalRandom.current().nextDouble(-0.18, 0.18);
            double localMajor = Math.cos(theta) * semiMajor * normR;
            double localMinor = Math.sin(theta) * semiMinor * normR;
            double tx = f.targetLoc.getX() + fx * localMajor + sx * localMinor;
            double tz = f.targetLoc.getZ() + fz * localMajor + sz * localMinor;
            int bx = (int) Math.floor(tx);
            int bz = (int) Math.floor(tz);
            int ty = f.targetLoc.getBlockY();
            if (f.world.isChunkLoaded(bx >> 4, bz >> 4)) {
                ty = Math.max(f.world.getMinHeight() + 4, f.world.getHighestBlockYAt(bx, bz)) + 1;
            } else {
                requestAsyncChunkPrefetch(f, bx >> 4, bz >> 4);
            }
            impactPoints.add(new Location(f.world, tx, ty, tz));
        }

        Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
        f.mirvCraterSession = plugin.getWarheadEngine().prepareMirvCraterSession(
                f.world,
                f.targetLoc,
                impactPoints,
                f.mode,
                initiator
        );

        int runningOffset = 0;
        for (int i = 0; i < count; i++) {
            Location imp = impactPoints.get(i);
            Material bodyMat = (i % 2 == 0) ? Material.ORANGE_CONCRETE : Material.POLISHED_BLACKSTONE;
            Material glowMat = (i % 2 == 0) ? Material.SHROOMLIGHT : Material.OCHRE_FROGLIGHT;
            RocketModelRig.SubmunitionVisual sv = RocketModelRig.SubmunitionVisual.spawn(apexPos, bodyMat, glowMat);
            f.submunitions.add(new MirvSubmunition(
                    i,
                    sv,
                    apexPos.clone(),
                    imp,
                    runningOffset,
                    38 + (i % 3) * 2,
                    i * (Math.PI * 2.0 / count),
                    3.2 + (i % 3) * 1.4
            ));
            // Wave interval 0.15-0.30s (3-6 ticks) between warheads
            runningOffset += 3 + (i % 4);
        }
    }

    // ─── C. Hypersonic Kinetic Rod (KINETIC: Y=380 -> orbital lock -> Mach 8+ plasma dive) ───

    private boolean tickKineticStrike(ActiveFlight f) {
        Player lv = resolveFlightLocaleViewer(f);
        if (f.kineticPhase == 0) {
            double climbSpeed = Math.min(4.4, 0.55 + f.tick * 0.088 + (f.tick * f.tick) * 0.0005);
            f.kineticY += climbSpeed;
            Location pos = new Location(f.world, f.launchOrigin.getX(), f.kineticY, f.launchOrigin.getZ());
            f.currentPos = pos.clone();
            f.currentVelocity = new Vector(0.0, climbSpeed, 0.0);
            acquireFlightChunk(f, pos.getBlockX() >> 4, pos.getBlockZ() >> 4, false);

            Vector up = new Vector(0.0, 1.0, 0.0);
            if (!f.orbitalStrike && pos.getY() - f.launchOrigin.getY() <= 22.0) {
                spawnFlameTrenchPlume(f.world, f.launchOrigin, pos.getY() - f.launchOrigin.getY());
            }
            triggerMachVaporConeIfReady(f, pos, up, 36);

            if (!f.stage1Detached && (f.kineticY - f.launchOrigin.getY()) >= 70.0 && f.visual != null) {
                f.stage1Detached = true;
                f.visual.detachStage(1, new Vector(0.12, -0.5, -0.12));
                plugin.getSoundUtil().playSonicBoom(pos, 160.0);
                plugin.getSoundUtil().playStage(pos, 130.0);
            }

            if (f.visual != null && f.visual.isAlive()) {
                f.visual.updateTransform(pos, up);
                spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), up);
            }
            double climbProg = Math.min(0.45, (f.kineticY - f.launchOrigin.getY()) / Math.max(10.0, 380.0 - f.launchOrigin.getY()) * 0.45);
            if (f.radarArc != null && f.radarArc.isAlive()) {
                f.radarArc.updateProgress(climbProg);
            }
            updateFlightBossBar(f, climbProg, climbSpeed, f.kineticY, 3.0, tr(lv, "Stratospheric Climb", "Выход в стратосферу"));
            updateFlightSeats(f, pos, up, 60);

            if (f.kineticY >= 380.0) {
                f.kineticPhase = 1;
                f.kineticPauseTicks = 0;
                f.kineticY = 380.0;
                Location hoverPos = new Location(f.world, f.targetLoc.getX(), 380.0, f.targetLoc.getZ());
                f.currentPos = hoverPos.clone();
                f.currentVelocity = new Vector(0.0, 0.0, 0.0);
                preloadTargetZoneAsync(f);
                if (f.visual != null && f.visual.isAlive()) {
                    f.visual.setThrustIntensity(0.0f);
                    if (isTargetChunkLoaded(f)) {
                        f.visual.updateTransform(hoverPos, new Vector(0.0, -1.0, 0.0));
                    }
                }
            }
            return true;
        }

        if (f.kineticPhase == 1) {
            f.kineticPauseTicks++;
            int pauseTarget = Math.max(24, f.kineticPauseTargetTicks);
            boolean targetLoaded = isTargetChunkLoaded(f);
            if (!f.targetZonePreloaded) {
                preloadTargetZoneAsync(f);
            }
            if (targetLoaded && f.kineticPauseTicks == 1) {
                f.world.playSound(f.targetLoc, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.MASTER, 0.75f, 1.85f);
            }
            double progress = Math.min(1.0, f.kineticPauseTicks / (double) pauseTarget);
            if (targetLoaded) {
                double ringRadius = Math.max(0.8, 7.5 * (1.0 - progress * 0.85));
                for (int i = 0; i < 18; i++) {
                    double ang = (Math.PI * 2.0 * i) / 18.0 + progress * 2.5;
                    Location pt = f.targetLoc.clone().add(Math.cos(ang) * ringRadius, 0.25, Math.sin(ang) * ringRadius);
                    f.world.spawnParticle(Particle.DUST, pt, 1, 0.0, 0.0, 0.0, 0.0, LASER_CYAN_DUST);
                }
                for (double y = f.targetLoc.getY() + 1.0; y < f.targetLoc.getY() + 65.0; y += 3.5) {
                    f.world.spawnParticle(Particle.END_ROD, f.targetLoc.getX(), y, f.targetLoc.getZ(), 1, 0.02, 0.02, 0.02, 0.0);
                }
            }

            Location hoverPos = new Location(f.world, f.targetLoc.getX(), 380.0, f.targetLoc.getZ());
            f.currentPos = hoverPos.clone();
            int remPause = Math.max(0, pauseTarget - f.kineticPauseTicks);
            updateFlightBossBar(
                    f, 0.45 + 0.10 * progress, 0.0, 380.0, remPause / 20.0 + 2.8,
                    tr(lv, "Orbital Target Lock", "Орбитальный выход на цель")
            );
            updateFlightSeats(f, hoverPos, new Vector(0.0, -1.0, 0.0), remPause + 55);

            if (f.kineticPauseTicks >= pauseTarget) {
                if (holdUntilTargetChunkReady(f)) {
                    return true;
                }
                if (!f.targetSurfaceResolved) {
                    resolveTargetSurfaceIfLoaded(f, 0.0);
                }
                f.kineticPhase = 2;
                ensureFlightVisualForChunk(f, hoverPos, true);
                if (f.visual != null && f.visual.isAlive()) {
                    f.visual.setThrustIntensity(1.0f);
                }
                RocketModelRig.spawnMachCone(plugin, hoverPos, new Vector(0.0, -1.0, 0.0));
                f.reentryPlasma = RocketModelRig.spawnReentryPlasma(plugin, hoverPos, 2.55f);
            }
            return true;
        }

        // Phase 2: Mach 8+ hypersonic plunge (5.6 bl/tick)
        double plungeSpeed = 5.6;
        f.kineticY -= plungeSpeed;
        double impactY = f.targetLoc.getY();
        boolean hit = f.kineticY <= impactY;
        double clampedY = Math.max(impactY, f.kineticY);

        Location pos = new Location(f.world, f.targetLoc.getX(), clampedY, f.targetLoc.getZ());
        Vector down = new Vector(0.0, -1.0, 0.0);
        f.currentPos = pos.clone();
        f.currentVelocity = new Vector(0.0, -plungeSpeed, 0.0);

        if (f.visual != null && f.visual.isAlive()) {
            f.visual.setThrustIntensity(1.0f);
            f.visual.updateTransform(pos, down);
        }
        if (f.reentryPlasma != null && f.reentryPlasma.isAlive()) {
            Location plasmaLoc = pos.clone().add(0.0, -1.2, 0.0);
            Quaternionf downRot = RocketModelRig.orientationFromDirection(new Vector3f(0.0f, -1.0f, 0.0f), f.tick * 0.45f);
            f.reentryPlasma.updatePose(plasmaLoc, 2.45f, 3.1f, 2.45f, downRot, 1);
        }

        double diveProg = 0.55 + 0.45 * (1.0 - Math.max(0.0, (clampedY - impactY) / Math.max(1.0, 380.0 - impactY)));
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(diveProg);
        }
        updateFlightBossBar(
                f, diveProg, plungeSpeed, clampedY, Math.max(0.0, (clampedY - impactY) / (plungeSpeed * 20.0)),
                tr(lv, "Hypersonic Mach 8+", "Гиперзвук Mach 8+")
        );
        updateFlightSeats(f, pos, down, Math.max(0, (int) ((clampedY - impactY) / plungeSpeed)));

        f.world.spawnParticle(Particle.SOUL_FIRE_FLAME, pos, 16, 0.35, 1.4, 0.35, 0.07);
        f.world.spawnParticle(Particle.FLAME, pos, 10, 0.3, 1.2, 0.3, 0.05);
        f.world.spawnParticle(Particle.ELECTRIC_SPARK, pos, 12, 0.5, 1.6, 0.5, 0.14);
        if (f.tick % 4 == 0 && clampedY > impactY + 6.0) {
            RocketModelRig.spawnMachCone(plugin, pos.clone().add(0.0, 1.8, 0.0), down);
        }
        if (f.tick % 3 == 0) {
            f.world.spawnParticle(Particle.SONIC_BOOM, pos, 1, 0.0, 0.0, 0.0, 0.0);
        }

        if (hit) {
            releaseAllSeatsBeforeImpact(f, false);
            if (f.reentryPlasma != null) {
                f.reentryPlasma.remove();
                f.reentryPlasma = null;
            }
            if (f.visual != null) {
                f.visual.remove();
                f.visual = null;
            }
            Player initiator = f.initiatorUuid != null ? Bukkit.getPlayer(f.initiatorUuid) : null;
            plugin.getWarheadEngine().detonate(WarheadClass.KINETIC, f.mode, f.targetLoc, initiator);
            return false;
        }
        return true;
    }

    // ─── D. Crewed Spacecraft Ascent (SPACECRAFT -> space_orbit: 60s / 1,200 ticks to Y=2600) ───

    private boolean tickSpacecraftAscent(ActiveFlight f) {
        final int mecoTick = 1100;  // 55.0s active burn to Y ~= 2,600 (100 km)
        final int coastTicks = 100; // 5.0s silent zero-G coast among the stars -> 60.0s (1,200 ticks) total
        final double targetMecoY = Math.min(2600.0, f.launchOrigin.getY() + 2500.0);
        Player lv = resolveFlightLocaleViewer(f);

        if (f.orbitTransitionStarted) {
            f.orbitTransitionTicks++;
            f.craftY = Math.min(2640.0, f.craftY + 0.40);
            Location starPos = new Location(f.world, f.launchOrigin.getX(), f.craftY, f.launchOrigin.getZ());
            f.currentPos = starPos.clone();
            if (f.visual != null && f.visual.isAlive()) {
                f.visual.setThrustIntensity(0.0f);
                f.visual.updateTransform(starPos, new Vector(0.0, 1.0, 0.0));
            }
            if (f.orbitTransitionTicks % 2 == 0) {
                f.world.spawnParticle(Particle.END_ROD, starPos, 30, 5.5, 4.6, 5.5, 0.04);
            }
            updateFlightSeats(f, starPos, new Vector(0.0, 1.0, 0.0), 0);

            if (f.orbitTransitionTicks % 4 == 0) {
                int altKm = Math.min(106, Math.max(100, (int) Math.round(100.0 + (f.orbitTransitionTicks / (double) coastTicks) * 6.0)));
                for (RideBinding rb : f.rides) {
                    Player p = Bukkit.getPlayer(rb.playerUuid);
                    if (p != null && p.isOnline()) {
                        Component zeroGBar = Component.text(tr(p, "▲ Altitude " + altKm + " km ", "▲ Высота " + altKm + " км "), ChatUi.CYAN)
                                .append(Component.text("· ", ChatUi.RAIL))
                                .append(Component.text(tr(p, "7 820 m/s", "7 820 м/с"), ChatUi.GOLD))
                                .append(Component.text(" · ", ChatUi.RAIL))
                                .append(Component.text(tr(p, "0.0g · Zero-G", "0.0g · Невесомость"), ChatUi.MINT));
                        p.sendActionBar(zeroGBar);
                    }
                }
            }
            updateFlightBossBar(
                    f, 1.0, 0.40, f.craftY, Math.max(0.0, (coastTicks - f.orbitTransitionTicks) / 20.0),
                    tr(lv, "Orbit · Zero-G", "Орбита · Невесомость")
            );

            if (f.orbitTransitionTicks >= coastTicks) {
                List<Player> aliveCrew = new ArrayList<>();
                for (RideBinding rb : new ArrayList<>(f.rides)) {
                    Player p = Bukkit.getPlayer(rb.playerUuid);
                    releaseRideBinding(rb, false);
                    if (p != null && p.isOnline() && !p.isDead()) {
                        resetDarkenedSky(p);
                        cleanupPlayerModifiers(p);
                        plugin.allowOrbitEntry(p.getUniqueId(), 15_000L);
                        plugin.getSoundUtil().playDocking(p);
                        aliveCrew.add(p);
                    }
                }
                if (f.visual != null) {
                    f.visual.remove();
                    f.visual = null;
                }
                if (!aliveCrew.isEmpty()) {
                    plugin.getSpaceOrbitManager().arriveFromLaunch(aliveCrew, f.launchOrigin.clone());
                }
                return false;
            }
            return true;
        }

        // Smooth 55.0s orbital thrust curve delegated to :common BallisticTrajectoryMath
        double s = Math.max(0.0, Math.min(1.0, (double) f.tick / (double) mecoTick));
        double gainFrac = BallisticTrajectoryMath.computeSpacecraftAscentGainFraction(s);
        double prevY = f.craftY;
        f.craftY = f.launchOrigin.getY() + (targetMecoY - f.launchOrigin.getY()) * gainFrac;
        f.craftSpeed = Math.max(0.10, f.craftY - prevY);
        double altitudeGain = f.craftY - f.launchOrigin.getY();

        Location pos = new Location(f.world, f.launchOrigin.getX(), f.craftY, f.launchOrigin.getZ());
        Vector up = new Vector(0.0, 1.0, 0.0);
        f.currentPos = pos.clone();
        f.currentVelocity = new Vector(0.0, f.craftSpeed, 0.0);

        // T+0..11s (t=1..220): heavy liftoff, wide flame trench plume (up to +75 bl.), rumble & ground tremor
        if (altitudeGain <= 75.0) {
            spawnFlameTrenchPlume(f.world, f.launchOrigin, altitudeGain, 75.0);
        }
        if (f.tick <= 220 && (f.tick - f.lastRumbleTick) >= 22) {
            f.lastRumbleTick = f.tick;
            plugin.getSoundUtil().playDeepRumble(pos, 240.0, 0.88f);
            if (altitudeGain <= 95.0) {
                applyLaunchGroundTremor(f.world, f.launchOrigin, 46.0, 0.09);
            }
        }

        // T+13s (t=260): cloud layer breach
        if (f.tick == 260) {
            sendCrewNotice(f,
                    "▸ Mission Control · T+13s · Cloud layer breached · Thrust nominal",
                    "▸ ЦУП · T+13 с · Прорыв облачного слоя · Тяга в норме");
        }

        // T+21s (t=420): Max-Q and Prandtl-Glauert condensation cone
        if (!f.maxQAnnounced && f.tick >= 420) {
            f.maxQAnnounced = true;
            f.machConeTriggered = true;
            Location nose = (f.visual != null && f.visual.isAlive()) ? f.visual.getNoseLocation() : pos;
            RocketModelRig.spawnMachCone(plugin, nose, up);
            plugin.getSoundUtil().playSonicBoom(pos, 220.0);
            sendCrewNotice(f,
                    "▸ Mission Control · T+21s · Max-Q passed · Supersonic",
                    "▸ ЦУП · T+21 с · Пройден Max-Q · Сверхзвуковой режим");
        }

        // T+29s (t=580): Stage 1 separation and cryogenic Stage 2 ignition
        if (!f.stage1Detached && f.tick >= 580 && f.visual != null) {
            f.stage1Detached = true;
            f.visual.detachStage(1, new Vector(0.28, -0.42, -0.22));
            plugin.getSoundUtil().playSonicBoom(pos, 210.0);
            plugin.getSoundUtil().playStage(pos, 195.0);
            RocketModelRig.spawnFlash(f.world, pos, 3, 0.6, 0.6, 0.6, Color.fromRGB(169, 223, 255));
            f.world.spawnParticle(Particle.EXPLOSION_EMITTER, pos, 2, 0.6, 0.6, 0.6, 0.0);
            f.world.spawnParticle(Particle.SOUL_FIRE_FLAME, pos, 46, 0.8, 0.7, 0.8, 0.16);
            sendCrewNotice(f,
                    "▸ Mission Control · T+29s · Stage 1 separation · Cryogenic Stage 2 ignition",
                    "▸ ЦУП · T+29 с · Отделение 1-й ступени · Зажигание 2-й криогенной ступени");
        }

        // T+38..48s (t=760 -> 860 -> 960): smooth 3-step sky darkening (12800L -> 14200L -> 18000L) + starfield
        if (f.skyStage == 0 && f.tick >= 760) {
            f.skyStage = 1;
            f.skyDarkened = true;
            for (RideBinding rb : f.rides) {
                Player p = Bukkit.getPlayer(rb.playerUuid);
                if (p != null && p.isOnline()) {
                    setSkyTimeForPlayer(p, 12800L);
                }
            }
            sendCrewNotice(f,
                    "▸ Mission Control · T+38s · Upper stratosphere · Edge of atmosphere",
                    "▸ ЦУП · T+38 с · Верхняя стратосфера · Граница атмосферы");
        } else if (f.skyStage == 1 && f.tick >= 860) {
            f.skyStage = 2;
            for (RideBinding rb : f.rides) {
                Player p = Bukkit.getPlayer(rb.playerUuid);
                if (p != null && p.isOnline()) {
                    setSkyTimeForPlayer(p, 14200L);
                }
            }
        } else if (f.skyStage == 2 && f.tick >= 960) {
            f.skyStage = 3;
            for (RideBinding rb : f.rides) {
                Player p = Bukkit.getPlayer(rb.playerUuid);
                if (p != null && p.isOnline()) {
                    setSkyTimeForPlayer(p, 18000L);
                }
            }
            sendCrewNotice(f,
                    "▸ Mission Control · T+48s · Kármán line crossed · Open space",
                    "▸ ЦУП · T+48 с · Линия Кармана пройдена · Открытый космос");
        }
        if (f.skyDarkened && f.tick % 2 == 0) {
            f.world.spawnParticle(Particle.END_ROD, pos.clone().add(0.0, 9.0, 0.0), 14, 6.5, 4.8, 6.5, 0.02);
        }

        // T+45s (t=900): fairing jettison & Stage 2 separation -> Vacuum Stage 3
        if (!f.fairingJettisoned && f.tick >= 900 && f.visual != null) {
            f.fairingJettisoned = true;
            f.stage2Detached = true;
            f.visual.detachStage(2, new Vector(-0.24, -0.45, 0.24));
            plugin.getSoundUtil().playStage(pos, 180.0);
            RocketModelRig.spawnFlash(f.world, pos.clone().add(0.0, 5.5, 0.0), 2, 0.5, 0.5, 0.5, Color.fromRGB(255, 224, 130));
            f.world.spawnParticle(Particle.FIREWORK, pos.clone().add(0.0, 5.5, 0.0), 32, 1.5, 1.1, 1.5, 0.16);
            sendCrewNotice(f,
                    "▸ Mission Control · T+45s · Fairing jettison · Vacuum Stage 3",
                    "▸ ЦУП · T+45 с · Сброс обтекателя · Вакуумная 3-я ступень");
        }

        if (f.visual != null && f.visual.isAlive()) {
            f.visual.setThrustIntensity((float) Math.min(1.0, 0.58 + f.craftSpeed * 0.18));
            f.visual.updateTransform(pos, up);
            spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), up);
        }

        double prog = Math.min(0.92, s * 0.92);
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(prog);
        }
        String stageLabel = f.stage2Detached
                ? tr(lv, "Stage III · Vacuum", "Ступень III · Вакуум")
                : (f.stage1Detached
                        ? tr(lv, "Stage II · Stratosphere", "Ступень II · Стратосфера")
                        : tr(lv, "Stage I · Booster", "Ступень I · Разгон"));
        updateFlightBossBar(f, prog, f.craftSpeed, f.craftY, Math.max(0.0, (mecoTick + coastTicks - f.tick) / 20.0), stageLabel);
        updateFlightSeats(f, pos, up, 0);

        if (f.tick % 3 == 0) {
            int altKm = Math.max(0, (int) Math.round(gainFrac * 100.0));
            int roundedY = Math.max(0, (int) Math.round(f.craftY));
            String altTextEn = altKm < 2
                    ? (formatSpacedInt(roundedY) + " m")
                    : (altKm + " km (Y " + formatSpacedInt(roundedY) + ")");
            String altTextRu = altKm < 2
                    ? (formatSpacedInt(roundedY) + " м")
                    : (altKm + " км (Y " + formatSpacedInt(roundedY) + ")");
            int speedMps = (int) Math.round(120.0 + gainFrac * 7700.0);
            double gForce = BallisticTrajectoryMath.computeSpacecraftGForce(f.craftSpeed, f.stage1Detached);
            for (RideBinding rb : f.rides) {
                Player p = Bukkit.getPlayer(rb.playerUuid);
                if (p != null && p.isOnline()) {
                    Component bar = Component.text(tr(p, "▲ Altitude " + altTextEn + " ", "▲ Высота " + altTextRu + " "), ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(formatSpacedInt(speedMps) + tr(p, " m/s", " м/с"), ChatUi.CYAN))
                            .append(Component.text(" · ", ChatUi.RAIL))
                            .append(Component.text(String.format(Locale.US, "%.1fg", gForce), ChatUi.MINT));
                    p.sendActionBar(bar);
                }
            }
        }

        // T+55s (1,100 ticks): Main Engine Cut-Off (MECO, 100 km) -> 5.0s zero-G coast -> orbital arrival
        if (f.tick >= mecoTick) {
            f.orbitTransitionStarted = true;
            f.orbitTransitionTicks = 0;
            if (f.visual != null && f.visual.isAlive()) {
                f.visual.setThrustIntensity(0.0f);
            }
            plugin.getSoundUtil().playStage(pos, 160.0);
            sendCrewNotice(f,
                    "▸ Mission Control · T+55s · MECO · Altitude 100 km · Zero-G",
                    "▸ ЦУП · T+55 с · Отсечка двигателя MECO · Высота 100 км · Невесомость");
            String stationName = plugin.getStationName();
            for (RideBinding rb : f.rides) {
                Player p = Bukkit.getPlayer(rb.playerUuid);
                if (p != null && p.isOnline()) {
                    p.showTitle(Title.title(
                            Component.text(tr(p, "✦ Orbit Achieved", "✦ Выход на орбиту"), ChatUi.CYAN),
                            Component.text(
                                    tr(p,
                                            "MECO · 100 km · Approaching " + stationName + " Station",
                                            "Отсечка MECO · 100 км · Сближение со станцией «" + stationName + "»"),
                                    ChatUi.SAND
                            ),
                            Title.Times.times(Duration.ofMillis(120), Duration.ofMillis(1900), Duration.ofMillis(350))
                    ));
                }
            }
        }
        return true;
    }

    // ─── E. ABM Dome Interceptor (INTERCEPTOR: 3D lead-pursuit & mid-air warhead destruction) ───

    private boolean tickAbmInterceptor(ActiveFlight f) {
        ActiveFlight target = findActiveFlightById(f.interceptorTargetId);
        if (target == null || target.finished || target.currentPos == null) {
            f.world.spawnParticle(Particle.CLOUD, f.currentPos, 20, 0.8, 0.8, 0.8, 0.06);
            f.world.spawnParticle(Particle.FIREWORK, f.currentPos, 18, 0.7, 0.7, 0.7, 0.12);
            plugin.getSoundUtil().playStage(f.currentPos, 90.0);
            return false;
        }

        double speed = Math.min(5.2, 1.8 + f.tick * 0.24);
        double distNow = f.currentPos.distance(target.currentPos);
        double leadTicks = Math.min(10.0, distNow / Math.max(1.0, speed));
        Location leadPoint = target.currentPos.clone().add(target.currentVelocity.clone().multiply(leadTicks * 0.65));

        Vector pursuit = leadPoint.toVector().subtract(f.currentPos.toVector());
        if (pursuit.lengthSquared() < 1.0e-5) {
            pursuit = new Vector(0.0, 1.0, 0.0);
        } else {
            pursuit.normalize();
        }

        Location nextPos = (distNow <= speed + 1.2)
                ? target.currentPos.clone()
                : f.currentPos.clone().add(pursuit.clone().multiply(speed));
        f.currentPos = nextPos;
        f.currentVelocity = pursuit.clone().multiply(speed);
        acquireFlightChunk(f, nextPos.getBlockX() >> 4, nextPos.getBlockZ() >> 4, false);

        triggerMachVaporConeIfReady(f, nextPos, pursuit, 10);

        if (f.visual != null && f.visual.isAlive()) {
            f.visual.updateTransform(nextPos, pursuit);
            spawnRocketExhaust(f, f.visual.getEngineNozzleLocation(), pursuit);
        }

        double remDist = nextPos.distance(target.currentPos);
        double prog = Math.max(0.0, Math.min(1.0, 1.0 - (remDist / Math.max(10.0, f.interceptorInitialDist))));
        if (f.radarArc != null && f.radarArc.isAlive()) {
            f.radarArc.updateProgress(prog);
        }
        Player lv = resolveFlightLocaleViewer(f);
        updateFlightBossBar(
                f, prog, speed, nextPos.getY(), 0.0,
                String.format(Locale.US, tr(lv, "Closing %.0f m", "Сближение %.0f м"), remDist)
        );

        // Mid-air interception
        if (remDist <= 4.5 || f.tick >= 115) {
            Location interceptLoc = target.currentPos.clone();
            WarheadClass destroyedType = target.type;
            UUID attackerUuid = target.initiatorUuid;

            MissileInterceptEvent interceptEvent = new MissileInterceptEvent(
                    target.flightId,
                    destroyedType,
                    interceptLoc,
                    f.initiatorUuid,
                    f.automaticAbm
            );
            Bukkit.getPluginManager().callEvent(interceptEvent);
            if (interceptEvent.isCancelled()) {
                f.world.spawnParticle(Particle.CLOUD, f.currentPos, 16, 0.7, 0.7, 0.7, 0.05);
                plugin.getSoundUtil().playStage(f.currentPos, 85.0);
                return false;
            }

            // Destroy intercepted missile cleanly; any rider automatically ejects on a 3D parachute
            cleanupFlight(target, true, true);
            activeFlights.remove(target);

            spawnMidAirInterceptExplosion(f.world, interceptLoc);
            if (f.initiatorUuid != null) {
                plugin.getDataStore().incrementIntercepts(f.initiatorUuid);
            }

            int altY = interceptLoc.getBlockY();
            double radSq = 220.0 * 220.0;
            for (Player p : f.world.getPlayers()) {
                boolean involved = p.getUniqueId().equals(f.initiatorUuid) || p.getUniqueId().equals(attackerUuid);
                if (involved || p.getLocation().distanceSquared(interceptLoc) <= radSq) {
                    String shortName = plugin.getMessageService().warheadShortTitle(p, destroyedType);
                    Component alert = Component.text(
                            tr(p,
                                    "✔ Dome ABM intercepted " + shortName + " at Y=" + altY + " m!",
                                    "✔ Перехватчик «Купол» уничтожил боеголовку «" + shortName + "» на высоте " + altY + " м!"),
                            ChatUi.MINT
                    );
                    p.sendMessage(alert);
                }
            }
            return false;
        }
        return true;
    }

    private void spawnMidAirInterceptExplosion(World world, Location center) {
        if (world == null || center == null) {
            return;
        }
        RocketModelRig.spawnFlash(world, center, 4, 1.0, 1.0, 1.0, FLASH_INTERCEPT);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 3, 1.6, 1.6, 1.6, 0.0);
        world.spawnParticle(Particle.ELECTRIC_SPARK, center, 65, 2.4, 2.4, 2.4, 0.42);
        world.spawnParticle(Particle.LAVA, center, 28, 1.8, 1.8, 1.8, 0.18);
        world.spawnParticle(Particle.END_ROD, center, 36, 2.2, 2.2, 2.2, 0.24);

        // Proximity flak burst ring
        for (int i = 0; i < 16; i++) {
            double ang = (Math.PI * 2.0 * i) / 16.0;
            double ox = Math.cos(ang) * 2.4;
            double oz = Math.sin(ang) * 2.4;
            world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, center.getX() + ox, center.getY(), center.getZ() + oz,
                    0, Math.cos(ang) * 0.22, 0.05, Math.sin(ang) * 0.22, 1.0);
            world.spawnParticle(Particle.LARGE_SMOKE, center.getX() + ox * 0.7, center.getY() + 0.3, center.getZ() + oz * 0.7,
                    0, Math.cos(ang) * 0.16, 0.04, Math.sin(ang) * 0.16, 1.0);
        }

        // 4 burning falling flak debris trails
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < 4; i++) {
            double ang = (Math.PI * 0.5) * i + rng.nextDouble(-0.35, 0.35);
            double horiz = 0.32 + rng.nextDouble() * 0.28;
            double vy = 0.25 + rng.nextDouble() * 0.25;
            activeFlakDebris.add(new FlakDebris(world, center, new Vector(Math.cos(ang) * horiz, vy, Math.sin(ang) * horiz), 28));
        }

        plugin.getSoundUtil().playSonicBoom(center, 240.0);
        plugin.getSoundUtil().playBoom(center, 260.0, 1.15f);

        RocketModelRig.FxMeshHandle shockMesh = RocketModelRig.FxMeshHandle.spawn(
                plugin, center, RocketModelRig.FX_EMP_TORUS, Material.SEA_LANTERN, 1.6f, true, 5.5f, 2
        );
        if (shockMesh != null) {
            MidAirInterceptSphere anim = new MidAirInterceptSphere(shockMesh);
            anim.step();
            activeInterceptSpheres.add(anim);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3D Parachute, Drop Pod, Cargo Pod, Feather-G, Star Flares & Meteor Showers
    // ─────────────────────────────────────────────────────────────────────

    private void tickParachute(UUID pid) {
        ParachuteSession session = activeParachutes.get(pid);
        if (session == null) {
            return;
        }
        Player player = Bukkit.getPlayer(pid);
        if (player == null || !player.isOnline() || player.isDead()) {
            endParachuteSession(pid, false);
            return;
        }
        session.ticksAlive++;
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            endParachuteSession(pid, false);
            return;
        }

        Vector vel = player.getVelocity();
        if (vel.getY() < -0.27) {
            player.setVelocity(new Vector(vel.getX(), -0.27, vel.getZ()));
        }
        player.setFallDistance(0.0f);

        float swayX = (float) (Math.sin(session.ticksAlive * 0.085) * 0.14);
        float swayZ = (float) (Math.cos(session.ticksAlive * 0.072) * 0.14);
        float yawRad = (float) Math.toRadians(-loc.getYaw());
        session.visual.updatePosition(loc, swayX, swayZ, yawRad);

        if (session.ticksAlive % 6 == 0) {
            player.sendActionBar(Component.text(tr(player, "✦ 3D Parachute Open ", "✦ 3D-парашют раскрыт "), ChatUi.GOLD)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player, "Altitude Y ", "Высота Y ") + loc.getBlockY(), ChatUi.CYAN)));
        }

        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            if (session.ticksAlive >= 900) {
                endParachuteSession(pid, false);
            }
            return;
        }
        Block below = loc.clone().subtract(0.0, 0.35, 0.0).getBlock();
        boolean touchedSurface = session.ticksAlive >= 10
                && (((Entity) player).isOnGround() || below.isLiquid() || (!below.isPassable() && vel.getY() >= -0.05));
        if (touchedSurface || session.ticksAlive >= 900) {
            endParachuteSession(pid, true);
        }
    }

    private void endParachuteSession(UUID pid, boolean landedNicely) {
        ParachuteSession session = activeParachutes.remove(pid);
        if (session != null && session.visual != null) {
            session.visual.remove();
        }
        Player player = Bukkit.getPlayer(pid);
        if (player != null) {
            removeModifier(player, Attribute.GRAVITY, chuteGravityKey);
            removeModifier(player, Attribute.SAFE_FALL_DISTANCE, chuteSafeFallKey);
            player.setFallDistance(0.0f);
            grantFallImmunity(pid, 4_000L);
            if (landedNicely && player.isOnline()) {
                Location loc = player.getLocation();
                if (loc.getWorld() != null) {
                    loc.getWorld().spawnParticle(Particle.CLOUD, loc.clone().add(0.0, 0.2, 0.0), 14, 0.7, 0.15, 0.7, 0.04);
                    loc.getWorld().playSound(loc, Sound.BLOCK_WOOL_FALL, SoundCategory.PLAYERS, 0.9f, 0.95f);
                }
                player.sendActionBar(Component.text(
                        tr(player, "✔ Soft parachute landing complete", "✔ Мягкое приземление на парашюте завершено"),
                        ChatUi.MINT
                ));
            }
        }
    }

    private void tickDropPod(UUID pid) {
        DropPodSession s = activeDropPods.get(pid);
        if (s == null) {
            return;
        }
        Player player = Bukkit.getPlayer(pid);
        if (player == null || !player.isOnline() || player.isDead() || !player.getWorld().equals(s.world)) {
            endDropPodSession(pid, true);
            return;
        }
        s.ticksAlive++;

        // Stage 1: de-orbit retro-burn
        if (!s.retroFired) {
            s.retroFired = true;
            s.reentryRoarPlayed = true;
            RocketModelRig.spawnFlash(s.world, s.currentPos.clone().add(0.0, 0.6, 0.0), 2, 0.4, 0.4, 0.4, Color.fromRGB(255, 200, 110));
            s.world.spawnParticle(Particle.FLAME, s.currentPos.clone().add(0.0, 0.4, 0.0), 24, 0.7, 0.5, 0.7, 0.12);
            s.world.spawnParticle(Particle.SOUL_FIRE_FLAME, s.currentPos.clone().add(0.0, 0.4, 0.0), 14, 0.6, 0.4, 0.6, 0.08);
            plugin.getSoundUtil().playReentryRoar(s.currentPos, 140.0);
            s.reentryPlasma = RocketModelRig.spawnReentryPlasma(plugin, s.currentPos.clone().add(0.0, -0.35, 0.0), 2.15f);
        }

        // Stage 3: heat-shield jettison & 3D canopy deployment
        if (!s.canopyOpened && s.currentPos.getY() <= s.chuteOpenY) {
            s.canopyOpened = true;
            if (s.reentryPlasma != null) {
                s.reentryPlasma.remove();
                s.reentryPlasma = null;
            }
            s.visual.setCanopyDeployed(true);
            plugin.getSoundUtil().playStage(s.currentPos, 130.0);
            s.world.spawnParticle(Particle.CLOUD, s.currentPos.clone().add(0.0, 4.0, 0.0), 34, 1.9, 0.7, 1.9, 0.07);
            player.showTitle(Title.title(
                    Component.text(tr(player, "✦ Canopy Deployed", "✦ Купол раскрыт"), ChatUi.MINT),
                    Component.text(tr(player, "Braking · Preparing for soft touchdown", "Торможение · Подготовка к мягкой посадке"), ChatUi.SAND),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1400), Duration.ofMillis(300))
            ));
        }

        if (s.canopyOpened) {
            double targetSpeed = s.softLandingRetroFired ? -0.18 : -0.58;
            s.verticalSpeed = Math.min(targetSpeed, s.verticalSpeed + 0.095);
        } else {
            s.verticalSpeed = -2.15;
        }

        double nextY = s.currentPos.getY() + s.verticalSpeed;
        double groundY = s.targetLanding.getY();
        boolean landed = nextY <= groundY + 0.1;
        int probeY = (int) Math.floor(nextY - 0.2);
        if (!landed && probeY >= s.world.getMinHeight() && probeY < s.world.getMaxHeight()
                && s.world.isChunkLoaded(s.currentPos.getBlockX() >> 4, s.currentPos.getBlockZ() >> 4)) {
            Block probe = s.world.getBlockAt(s.currentPos.getBlockX(), probeY, s.currentPos.getBlockZ());
            if (!probe.isPassable() || probe.isLiquid()) {
                groundY = Math.floor(nextY) + 1.0;
                landed = true;
            }
        }

        // Stage 4: soft-landing retro thrusters 3-4.5 blocks before touchdown
        if (s.canopyOpened && !s.softLandingRetroFired && !landed && (nextY - groundY) <= 4.5) {
            s.softLandingRetroFired = true;
            s.verticalSpeed = -0.18;
            Location jetLoc = s.currentPos.clone().add(0.0, -0.3, 0.0);
            s.world.spawnParticle(Particle.FLAME, jetLoc, 32, 0.9, 0.25, 0.9, 0.14);
            s.world.spawnParticle(Particle.LAVA, jetLoc, 14, 0.7, 0.2, 0.7, 0.08);
            for (int i = 0; i < 12; i++) {
                double ang = (Math.PI * 2.0 * i) / 12.0;
                s.world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE,
                        s.currentPos.getX() + Math.cos(ang) * 0.6,
                        groundY + 0.35,
                        s.currentPos.getZ() + Math.sin(ang) * 0.6,
                        0, Math.cos(ang) * 0.28, 0.06, Math.sin(ang) * 0.28, 1.0);
                s.world.spawnParticle(Particle.CLOUD,
                        s.currentPos.getX() + Math.cos(ang) * 0.5,
                        groundY + 0.3,
                        s.currentPos.getZ() + Math.sin(ang) * 0.5,
                        0, Math.cos(ang) * 0.22, 0.05, Math.sin(ang) * 0.22, 1.0);
            }
            s.world.playSound(jetLoc, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.65f, 1.45f);
            s.world.playSound(jetLoc, Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.9f, 1.15f);
            plugin.getSoundUtil().playIgnition(jetLoc, 75.0);
            player.sendActionBar(Component.text(tr(player, "✦ Soft-Landing Retros ", "✦ Тормозные двигатели "), ChatUi.GOLD)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player, "Soft touchdown", "Мягкая посадка"), ChatUi.MINT)));
        }

        s.currentPos.setY(Math.max(groundY, nextY));

        float swayX = s.canopyOpened ? (float) (Math.sin(s.ticksAlive * 0.07) * 0.12) : (float) (Math.sin(s.ticksAlive * 0.45) * 0.05);
        float swayZ = s.canopyOpened ? (float) (Math.cos(s.ticksAlive * 0.06) * 0.12) : (float) (Math.cos(s.ticksAlive * 0.39) * 0.05);
        float yawRad = (float) Math.toRadians(-player.getLocation().getYaw());

        s.visual.updatePosition(s.currentPos, swayX, swayZ, yawRad);

        if (s.ride.seat != null && s.ride.seat.isValid()) {
            Location seatLoc = s.currentPos.clone().add(0.0, 0.35, 0.0);
            seatLoc.setYaw(player.getLocation().getYaw());
            teleportSeat(s.ride.seat, seatLoc);
            if (!s.ride.seat.getPassengers().contains(player)) {
                s.ride.seat.addPassenger(player);
            }
        }

        // Stage 2: plasma blackout atmospheric reentry (peak up to 1,650 °C)
        if (!s.canopyOpened) {
            double span = Math.max(40.0, s.entryStartY - s.chuteOpenY);
            double altFrac = Math.max(0.0, Math.min(1.0, (s.currentPos.getY() - s.chuteOpenY) / span));
            double heatCurve = Math.sin(Math.pow(altFrac, 0.72) * Math.PI * 0.85 + 0.18);
            double heatNorm = Math.max(0.15, Math.min(1.0, heatCurve));
            if (s.reentryPlasma != null && s.reentryPlasma.isAlive()) {
                float pulse = 2.15f + 0.50f * (float) heatNorm + 0.09f * (float) Math.sin(s.ticksAlive * 0.55);
                Location shieldLoc = s.currentPos.clone().add(0.0, -0.35, 0.0);
                // Reentry plasma cone apex (+Y) points strictly downward into the atmospheric flow
                Quaternionf downRot = RocketModelRig.orientationFromDirection(new Vector3f(0.0f, -1.0f, 0.0f), s.ticksAlive * 0.26f);
                s.reentryPlasma.updatePose(shieldLoc, pulse, pulse, pulse, downRot, 2);
            }
            if (s.ticksAlive % 28 == 0) {
                plugin.getSoundUtil().playReentryRoar(s.currentPos, 165.0);
            }
            s.world.spawnParticle(Particle.FLAME, s.currentPos.clone().add(0.0, -0.3, 0.0), 18, 0.75, 0.26, 0.75, 0.07);
            s.world.spawnParticle(Particle.SOUL_FIRE_FLAME, s.currentPos.clone().add(0.0, -0.15, 0.0), 9, 0.62, 0.22, 0.62, 0.05);
            s.world.spawnParticle(Particle.LAVA, s.currentPos.clone().add(0.0, -0.2, 0.0), 7, 0.65, 0.22, 0.65, 0.06);
            s.world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, s.currentPos.clone().add(0.0, 1.8, 0.0), 8, 0.50, 0.75, 0.50, 0.035);
            if (s.ticksAlive % 4 == 0) {
                int tempC = (int) Math.round(690.0 + 960.0 * heatNorm);
                player.sendActionBar(Component.text(tr(player, "⚠ Reentry Plasma ", "⚠ Плазма входа "), ChatUi.CORAL)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(formatSpacedInt(tempC) + " °C", ChatUi.GOLD))
                        .append(Component.text(" · ", ChatUi.RAIL))
                        .append(Component.text(
                                "Y " + formatSpacedInt((int) Math.round(s.currentPos.getY()))
                                        + tr(player, " · Blackout", " · Радиотишина"),
                                ChatUi.AMBER
                        )));
            }
        } else if (!s.softLandingRetroFired && s.ticksAlive % 6 == 0) {
            int agl = Math.max(0, (int) Math.round(s.currentPos.getY() - groundY));
            player.sendActionBar(Component.text(tr(player, "✦ Drop Pod · Parachute ", "✦ Спускаемая капсула · Парашют "), ChatUi.MINT)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player, "Altitude " + agl + " m", "Высота " + agl + " м"), ChatUi.CYAN)));
        }

        if (landed || s.ticksAlive >= 1400) {
            endDropPodSession(pid, false);
        }
    }

    private void endDropPodSession(UUID pid, boolean aborted) {
        DropPodSession s = activeDropPods.remove(pid);
        if (s == null) {
            return;
        }
        Location touchdown = s.currentPos.clone();
        releaseRideBinding(s.ride, false);
        if (s.reentryPlasma != null) {
            s.reentryPlasma.remove();
            s.reentryPlasma = null;
        }
        if (s.visual != null) {
            s.visual.remove();
        }
        releaseChunkKey(s.world, s.heldChunkKey);

        Player player = Bukkit.getPlayer(pid);
        if (player != null) {
            cleanupPlayerModifiers(player);
            player.setFallDistance(0.0f);
            grantFallImmunity(pid, 5_000L);
            if (!aborted && player.isOnline()) {
                Location safeSpot = touchdown.clone();
                safeSpot.setY(Math.max(s.targetLanding.getY(), safeSpot.getY()) + 0.1);
                player.teleport(safeSpot);
                s.world.spawnParticle(Particle.CLOUD, safeSpot, 24, 1.1, 0.2, 1.1, 0.06);
                s.world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, safeSpot, 14, 0.9, 0.25, 0.9, 0.03);
                s.world.playSound(safeSpot, Sound.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.55f, 0.85f);
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Drop pod touched down safely. Welcome back to the surface!",
                                "✔ Спускаемая капсула успешно приземлилась. С возвращением на поверхность!"),
                        ChatUi.MINT
                ));
                plugin.getSoundUtil().playUiSuccess(player);
            }
        }
    }

    private void tickCargoDrop(String deliveryId) {
        CargoPodSession cs = activeCargoDrops.get(deliveryId);
        if (cs == null) {
            return;
        }
        if (Bukkit.getWorld(cs.world.getUID()) == null) {
            if (cs.visual != null) {
                cs.visual.remove();
            }
            activeCargoDrops.remove(deliveryId);
            return;
        }
        cs.ticksAlive++;

        // Ground landing beacon beam
        if (cs.ticksAlive % 4 == 0) {
            for (double y = 0.3; y <= 14.0; y += 2.2) {
                cs.world.spawnParticle(Particle.END_ROD,
                        cs.targetLanding.getX(), cs.targetLanding.getY() + y, cs.targetLanding.getZ(),
                        1, 0.05, 0.05, 0.05, 0.0);
            }
        }

        if (!cs.canopyOpened && cs.currentPos.getY() <= cs.chuteOpenY) {
            cs.canopyOpened = true;
            cs.visual.setCanopyDeployed(true);
            plugin.getSoundUtil().playStage(cs.currentPos, 95.0);
            cs.world.spawnParticle(Particle.CLOUD, cs.currentPos.clone().add(0.0, 3.8, 0.0), 22, 1.5, 0.5, 1.5, 0.06);
        }

        cs.verticalSpeed = cs.canopyOpened ? Math.min(-0.36, cs.verticalSpeed + 0.08) : -1.35;
        double nextY = cs.currentPos.getY() + cs.verticalSpeed;
        double groundY = cs.targetLanding.getY();
        boolean landed = nextY <= groundY + 0.05;
        if (!landed) {
            Block probe = cs.world.getBlockAt(cs.currentPos.getBlockX(), (int) Math.floor(nextY - 0.15), cs.currentPos.getBlockZ());
            if (!probe.isPassable() || probe.isLiquid()) {
                groundY = Math.floor(nextY) + 1.0;
                landed = true;
            }
        }
        cs.currentPos.setY(Math.max(groundY, nextY));

        float swayX = cs.canopyOpened ? (float) (Math.sin(cs.ticksAlive * 0.08) * 0.11) : 0.0f;
        float swayZ = cs.canopyOpened ? (float) (Math.cos(cs.ticksAlive * 0.07) * 0.11) : 0.0f;
        cs.visual.updatePosition(cs.currentPos, swayX, swayZ, cs.ticksAlive * 0.03f);

        if (!cs.canopyOpened) {
            cs.world.spawnParticle(Particle.FLAME, cs.currentPos, 9, 0.5, 0.2, 0.5, 0.05);
            cs.world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, cs.currentPos.clone().add(0.0, 1.2, 0.0), 3, 0.35, 0.4, 0.35, 0.02);
        }

        if (landed || cs.ticksAlive >= 750) {
            activeCargoDrops.remove(deliveryId);
            cs.visual.foldAndRemoveCanopy();
            cs.visual.updatePosition(cs.currentPos, 0f, 0f, 0f);
            cs.visual.setLabelText(buildLandedCargoLabel(cs.delivery));
            plugin.getDataStore().updateCargoDeliveryLocation(deliveryId, cs.currentPos);
            releaseChunkKey(cs.world, cs.heldChunkKey);

            cs.world.spawnParticle(Particle.CLOUD, cs.currentPos.clone().add(0.0, 0.3, 0.0), 24, 1.0, 0.2, 1.0, 0.05);
            cs.world.playSound(cs.currentPos, Sound.BLOCK_ANVIL_LAND, SoundCategory.BLOCKS, 0.65f, 0.9f);
            cs.world.playSound(cs.currentPos, Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.8f, 1.25f);

            UUID interId = cs.visual.getInteractionUuid();
            if (interId != null) {
                cargoInteractionToId.put(interId, deliveryId);
            }
            landedCargoPods.put(deliveryId, new LandedCargoPod(deliveryId, cs.visual, System.currentTimeMillis()));

            if (cs.delivery.recipientUuid() != null) {
                Player rec = Bukkit.getPlayer(cs.delivery.recipientUuid());
                if (rec != null && rec.isOnline()) {
                    String coords = cs.currentPos.getBlockX() + ", " + cs.currentPos.getBlockY() + ", " + cs.currentPos.getBlockZ();
                    rec.sendMessage(Component.text(
                            tr(rec,
                                    "✔ Cargo pod landed (" + coords + "). Right-click the pod to claim!",
                                    "✔ Грузовая капсула приземлилась (" + coords + "). Нажмите ПКМ по капсуле, чтобы забрать груз!"),
                            ChatUi.MINT
                    ));
                    plugin.getSoundUtil().playUiSuccess(rec);
                }
            }
        }
    }

    private void tickLandedAndPendingCargoPods() {
        long now = System.currentTimeMillis();
        long expireMs = plugin.getCargoExpireSeconds() * 1000L;

        for (RocketDataStore.CargoDelivery del : plugin.getDataStore().getPendingCargoDeliveries()) {
            if (activeCargoDrops.containsKey(del.id())) {
                continue;
            }
            LandedCargoPod landed = landedCargoPods.get(del.id());
            if (landed != null && (landed.visual == null || !landed.visual.isAlive())) {
                if (landed.visual != null && landed.visual.getInteractionUuid() != null) {
                    cargoInteractionToId.remove(landed.visual.getInteractionUuid());
                }
                landedCargoPods.remove(del.id());
                landed = null;
            }

            long ageMs = now - (landed != null ? landed.landedAtMs : del.createdAtMs());
            if (ageMs >= expireMs) {
                // Auto-return expired cargo pod directly to online recipient (or sender)
                Player receiver = findEligibleAutoDeliveryReceiver(del.recipientUuid());
                if (receiver == null && del.senderUuid() != null) {
                    receiver = findEligibleAutoDeliveryReceiver(del.senderUuid());
                }
                if (receiver != null) {
                    List<ItemStack> items = plugin.getDataStore().claimCargoDelivery(del.id());
                    if (landed != null) {
                        if (landed.visual != null) {
                            if (landed.visual.getInteractionUuid() != null) {
                                cargoInteractionToId.remove(landed.visual.getInteractionUuid());
                            }
                            landed.visual.remove();
                        }
                        landedCargoPods.remove(del.id());
                    }
                    if (!items.isEmpty()) {
                        for (ItemStack it : items) {
                            RocketItemCatalog.giveOrDrop(receiver, it);
                        }
                        receiver.sendMessage(ChatUi.header(
                                "",
                                tr(receiver, "Orbital Delivery", "Орбитальная доставка"),
                                tr(receiver, "Automatic pod return", "Автоматический возврат капсулы")
                        ));
                        receiver.sendMessage(ChatUi.rail(
                                tr(receiver, "Delivered to inventory", "Доставлено в инвентарь"),
                                tr(receiver, items.size() + " stacks from " + del.senderName(), items.size() + " поз. от " + del.senderName()),
                                ChatUi.MINT
                        ));
                        plugin.getSoundUtil().playUiSuccess(receiver);
                    }
                    continue;
                }
            }

            if (landed == null) {
                trySpawnLandedCargoPodIfChunkLoaded(del);
            }
        }
    }

    private Player findEligibleAutoDeliveryReceiver(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        Player p = Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline() || p.isDead()) {
            return null;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(p)) {
            return null;
        }
        if (!plugin.isAdmin(p) && plugin.getRestrictionAdapter().isRestrictedCreative(p)) {
            return null;
        }
        String wName = p.getWorld().getName();
        if (plugin.isWorldBlockedForPads(wName) && !wName.equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return null;
        }
        return p;
    }

    private void trySpawnLandedCargoPodIfChunkLoaded(RocketDataStore.CargoDelivery del) {
        Location loc = del.targetLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        World w = loc.getWorld();
        if (!w.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return;
        }
        RocketModelRig.CargoPodVisual visual = RocketModelRig.CargoPodVisual.spawn(loc, false, false, buildLandedCargoLabel(del));
        UUID interId = visual.getInteractionUuid();
        if (interId != null) {
            cargoInteractionToId.put(interId, del.id());
        }
        landedCargoPods.put(del.id(), new LandedCargoPod(del.id(), visual, del.createdAtMs()));
    }

    private Component buildLandedCargoLabel(RocketDataStore.CargoDelivery del) {
        return Component.text(tr(null, "▋ Cargo Pod", "▋ Грузовая капсула"), ChatUi.GOLD)
                .append(Component.newline())
                .append(Component.text(tr(null, "│ For · ", "│ Для · ") + del.recipientName(), ChatUi.CYAN))
                .append(Component.newline())
                .append(Component.text(tr(null, "▶ Right-Click · Unpack cargo", "▶ ПКМ · Распаковать груз"), ChatUi.MINT));
    }

    private void tickJetFeatherSessions() {
        if (jetFeatherUntilMs.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : new ArrayList<>(jetFeatherUntilMs.entrySet())) {
            UUID pid = entry.getKey();
            Player p = Bukkit.getPlayer(pid);
            if (p == null || !p.isOnline() || p.isDead() || now >= entry.getValue()) {
                jetFeatherUntilMs.remove(pid);
                if (p != null) {
                    removeModifier(p, Attribute.GRAVITY, jetFeatherGravityKey);
                    removeModifier(p, Attribute.SAFE_FALL_DISTANCE, jetSafeFallKey);
                    grantFallImmunity(pid, 2_500L);
                }
                continue;
            }
            p.setFallDistance(0.0f);
            if (globalTickCounter % 4L == 0L && !((Entity) p).isOnGround()) {
                p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0.0, 0.15, 0.0), 1, 0.2, 0.05, 0.2, 0.01);
            }
        }
    }

    private void tickGrappleSafeFallSessions() {
        if (grappleSafeFallUntilMs.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : new ArrayList<>(grappleSafeFallUntilMs.entrySet())) {
            UUID pid = entry.getKey();
            Player p = Bukkit.getPlayer(pid);
            if (p == null || !p.isOnline() || p.isDead() || now >= entry.getValue()) {
                grappleSafeFallUntilMs.remove(pid);
                if (p != null) {
                    removeModifier(p, Attribute.SAFE_FALL_DISTANCE, grappleSafeFallKey);
                }
            }
        }
    }

    private void tickMeteorShowers() {
        if (activeMeteorShowers.isEmpty()) {
            return;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        Iterator<MeteorShowerSession> sit = activeMeteorShowers.iterator();
        while (sit.hasNext()) {
            MeteorShowerSession ms = sit.next();
            if (Bukkit.getWorld(ms.world.getUID()) == null) {
                sit.remove();
                continue;
            }
            ms.tick++;
            boolean hasViewers = !ms.world.getPlayers().isEmpty();

            // Spawn 18 shooting stars evenly across 10.5s (every 12 ticks)
            if (ms.spawnedCount < ms.totalMeteors && (ms.tick == 1 || ms.tick % 12 == 0)) {
                ms.spawnedCount++;
                if (hasViewers) {
                    double ang = rng.nextDouble() * Math.PI * 2.0;
                    double spawnR = 32.0 + rng.nextDouble() * 44.0;
                    double altOff = 52.0 + rng.nextDouble() * 38.0;
                    double sy = Math.min(ms.world.getMaxHeight() - 8.0, ms.center.getY() + altOff);
                    Location start = new Location(
                            ms.world,
                            ms.center.getX() + Math.cos(ang) * spawnR,
                            sy,
                            ms.center.getZ() + Math.sin(ang) * spawnR
                    );
                    double travelAng = ang + Math.PI + rng.nextDouble(-0.55, 0.55);
                    double horizSpeed = 2.1 + rng.nextDouble() * 0.9;
                    Vector vel = new Vector(
                            Math.cos(travelAng) * horizSpeed,
                            -(0.45 + rng.nextDouble() * 0.35),
                            Math.sin(travelAng) * horizSpeed
                    );
                    ms.streaks.add(new MeteorStreak(start, vel, (ms.spawnedCount % 3 == 0), 26));
                }
            }

            Iterator<MeteorStreak> mit = ms.streaks.iterator();
            while (mit.hasNext()) {
                MeteorStreak st = mit.next();
                st.ticksLeft--;
                st.pos.add(st.velocity);
                if (hasViewers && ms.world.isChunkLoaded(st.pos.getBlockX() >> 4, st.pos.getBlockZ() >> 4)) {
                    ms.world.spawnParticle(Particle.END_ROD, st.pos, 4, 0.25, 0.25, 0.25, 0.03);
                    if (st.cyan) {
                        ms.world.spawnParticle(Particle.SOUL_FIRE_FLAME, st.pos, 4, 0.35, 0.35, 0.35, 0.04);
                    } else {
                        ms.world.spawnParticle(Particle.FLAME, st.pos, 4, 0.35, 0.35, 0.35, 0.04);
                        ms.world.spawnParticle(Particle.WAX_ON, st.pos, 3, 0.45, 0.45, 0.45, 0.02);
                    }
                    if (st.ticksLeft <= 0) {
                        ms.world.spawnParticle(Particle.FIREWORK, st.pos, 26, 1.4, 1.4, 1.4, 0.22);
                        ms.world.spawnParticle(Particle.END_ROD, st.pos, 18, 1.6, 1.6, 1.6, 0.14);
                        ms.world.playSound(st.pos, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, SoundCategory.MASTER, 1.3f, 1.25f + rng.nextFloat() * 0.35f);
                        ms.world.playSound(st.pos, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1.1f, 1.3f + rng.nextFloat() * 0.3f);
                    }
                }
                if (st.ticksLeft <= 0) {
                    mit.remove();
                }
            }

            if (ms.tick >= ms.maxTicks && ms.streaks.isEmpty()) {
                sit.remove();
            }
        }
    }

    private void tickStarFlares() {
        if (activeStarFlares.isEmpty()) {
            return;
        }
        Quaternionf tilt = new Quaternionf().rotateX((float) Math.toRadians(26.0)).rotateZ((float) Math.toRadians(14.0));
        Iterator<StarFlareEffect> it = activeStarFlares.iterator();
        while (it.hasNext()) {
            StarFlareEffect sf = it.next();
            if (Bukkit.getWorld(sf.world.getUID()) == null) {
                sf.remove();
                it.remove();
                continue;
            }
            if (!sf.burst) {
                sf.pos.add(0.0, 1.65, 0.0);
                if (sf.flareBolt != null && sf.flareBolt.isValid()) {
                    sf.flareBolt.teleport(sf.pos);
                }
                sf.world.spawnParticle(Particle.END_ROD, sf.pos, 3, 0.12, 0.25, 0.12, 0.03);
                sf.world.spawnParticle(Particle.WAX_ON, sf.pos, 2, 0.15, 0.15, 0.15, 0.02);
                if (sf.pos.getY() >= sf.burstY) {
                    sf.burst = true;
                    if (sf.flareBolt != null) {
                        RocketModelRig.safeRemoveEntity(sf.flareBolt);
                        sf.flareBolt = null;
                    }
                    sf.world.playSound(sf.pos, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1.8f, 1.45f);
                    sf.world.playSound(sf.pos, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, SoundCategory.MASTER, 1.6f, 1.15f);
                    sf.world.spawnParticle(Particle.FIREWORK, sf.pos, 45, 2.0, 1.0, 2.0, 0.22);

                    sf.saturnMesh = RocketModelRig.FxMeshHandle.spawn(
                            plugin, sf.pos, RocketModelRig.FX_SUPERNOVA_SATURN, Material.OCHRE_FROGLIGHT, 0.8f, true, 5.0f, 3
                    );
                }
                continue;
            }

            sf.burstTicks++;
            float grow = Math.min(1.0f, sf.burstTicks / 16.0f);
            float fade = sf.burstTicks > 65 ? Math.max(0.03f, 1.0f - (sf.burstTicks - 65) / 25.0f) : 1.0f;
            float scale = (0.8f + 3.4f * grow) * fade;
            float spin = sf.burstTicks * 0.08f;
            if (sf.saturnMesh != null && sf.saturnMesh.isAlive()) {
                sf.saturnMesh.updatePose(null, scale, new Quaternionf(tilt).rotateY(spin));
            }
            if (sf.burstTicks % 3 == 0) {
                sf.world.spawnParticle(Particle.END_ROD, sf.pos.clone().add(0.0, -1.5, 0.0), 8, 3.8, 3.5, 3.8, 0.02);
                sf.world.spawnParticle(Particle.WAX_ON, sf.pos.clone().add(0.0, -3.0, 0.0), 8, 4.2, 4.0, 4.2, 0.04);
            }
            if (sf.burstTicks >= 90) {
                sf.remove();
                it.remove();
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Flight Telemetry BossBar, Passenger Seats, and Chunk Tickets
    // ─────────────────────────────────────────────────────────────────────

    private Player resolveFlightLocaleViewer(ActiveFlight f) {
        if (f == null) {
            return null;
        }
        if (f.initiatorUuid != null) {
            Player p = Bukkit.getPlayer(f.initiatorUuid);
            if (p != null && p.isOnline()) {
                return p;
            }
        }
        for (RideBinding rb : f.rides) {
            Player p = Bukkit.getPlayer(rb.playerUuid);
            if (p != null && p.isOnline()) {
                return p;
            }
        }
        return null;
    }

    private void attachFlightBossBar(ActiveFlight f) {
        BossBar.Color color = switch (f.type) {
            case SPACECRAFT, KINETIC, EMP, CRYO -> BossBar.Color.BLUE;
            case INTERCEPTOR, SUPERNOVA -> BossBar.Color.GREEN;
            case SINGULARITY -> BossBar.Color.PURPLE;
            case TSAR, INCENDIARY -> BossBar.Color.RED;
            default -> BossBar.Color.YELLOW;
        };
        Player lv = resolveFlightLocaleViewer(f);
        Component title = Component.text("▸ " + plugin.getMessageService().warheadShortTitle(lv, f.type), accentColor(f.type));
        f.bossBar = BossBar.bossBar(title, 0.0f, color, BossBar.Overlay.PROGRESS);

        Set<UUID> targets = new HashSet<>();
        if (f.initiatorUuid != null) {
            targets.add(f.initiatorUuid);
        }
        for (RideBinding rb : f.rides) {
            targets.add(rb.playerUuid);
        }
        for (UUID uid : targets) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                p.showBossBar(f.bossBar);
                f.bossBarViewers.add(uid);
            }
        }
    }

    private void updateFlightBossBar(ActiveFlight f, double progress, double speedBlocksPerTick, double altY, double etaSeconds, String customSuffix) {
        if (f.bossBar == null || f.tick % 2 != 0) {
            return;
        }
        Player lv = resolveFlightLocaleViewer(f);
        float clamped = (float) Math.max(0.0, Math.min(1.0, progress));
        // Mach speed scale (34 bl/s ~= Mach 1.0)
        double mach = Math.max(0.1, (speedBlocksPerTick * 20.0) / 34.0);
        String distPart = "";
        if (!f.type.isCrewed() && f.currentPos != null && f.targetLoc != null) {
            double remDist = Math.hypot(f.targetLoc.getX() - f.currentPos.getX(), f.targetLoc.getZ() - f.currentPos.getZ());
            distPart = remDist >= 1000.0
                    ? String.format(Locale.US, tr(lv, "%.1f km · ", "%.1f км · "), remDist / 1000.0)
                    : (formatSpacedInt((int) Math.round(remDist)) + tr(lv, " m · ", " м · "));
        }
        String etaPart = etaSeconds > 0.05
                ? String.format(Locale.US, tr(lv, " · %.1fs", " · %.1f с"), etaSeconds)
                : "";
        String suffix = (customSuffix != null && !customSuffix.isBlank())
                ? (distPart + customSuffix + etaPart)
                : (distPart + String.format(Locale.US, tr(lv, "ETA %.1fs", "Подлёт %.1f с"), Math.max(0.0, etaSeconds)));

        String shortTitle = plugin.getMessageService().warheadShortTitle(lv, f.type);
        Component text = Component.text("▸ " + shortTitle + " ", accentColor(f.type))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(String.format(Locale.US, tr(lv, "Mach %.1f", "%.1f Маха"), mach), ChatUi.GOLD))
                .append(Component.text(" · ", ChatUi.RAIL))
                .append(Component.text(tr(lv, "Alt ", "Высота ") + formatSpacedInt((int) Math.round(altY)) + tr(lv, " m", " м"), ChatUi.CYAN))
                .append(Component.text(" · ", ChatUi.RAIL))
                .append(Component.text(suffix, ChatUi.SAND));
        f.bossBar.progress(clamped);
        f.bossBar.name(text);
    }

    private void clearFlightBossBar(ActiveFlight f) {
        if (f.bossBar == null) {
            return;
        }
        for (UUID uid : f.bossBarViewers) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                p.hideBossBar(f.bossBar);
            }
        }
        f.bossBarViewers.clear();
        f.bossBar = null;
    }

    private void triggerMachVaporConeIfReady(ActiveFlight f, Location pos, Vector dir, int triggerTick) {
        if (!f.machConeTriggered && f.tick >= triggerTick) {
            f.machConeTriggered = true;
            Location nose = (f.visual != null && f.visual.isAlive()) ? f.visual.getNoseLocation() : pos;
            RocketModelRig.spawnMachCone(plugin, nose, dir);
            plugin.getSoundUtil().playSonicBoom(pos, 185.0);
        }
    }

    private void attachPassengerSeat(ActiveFlight flight, Player player, SeatKind kind, int seatIndex, Location baseLoc) {
        UUID pid = player.getUniqueId();
        endParachuteSession(pid, false);
        clearJetFeatherModifiers(player);

        ArmorStand seat = spawnSeatEntity(baseLoc.clone().add(0.0, 2.5, 0.0));
        RideBinding binding = new RideBinding(pid, seat, kind, seatIndex);
        binding.flight = flight;

        flight.rides.add(binding);
        playerRides.put(pid, binding);
        seatToBinding.put(seat.getUniqueId(), binding);

        seat.addPassenger(player);
        setTransientModifier(player, CAMERA_DISTANCE_ATTRIBUTE, rideCameraKey, 6.0, AttributeModifier.Operation.ADD_NUMBER);
        setTransientModifier(player, Attribute.SAFE_FALL_DISTANCE, rideSafeFallKey, 500.0, AttributeModifier.Operation.ADD_NUMBER);
        grantFallImmunity(pid, 75_000L);
    }

    private void updateFlightSeats(ActiveFlight f, Location rocketOrigin, Vector dir, int ticksLeft) {
        if (f.rides.isEmpty()) {
            return;
        }
        Vector normDir = dir.lengthSquared() > 1.0e-5 ? dir.clone().normalize() : new Vector(0.0, 1.0, 0.0);
        double height = f.type.heightBlocks();

        for (RideBinding rb : new ArrayList<>(f.rides)) {
            Player p = Bukkit.getPlayer(rb.playerUuid);
            if (p == null || !p.isOnline() || p.isDead()) {
                releaseRideBinding(rb, true);
                continue;
            }
            if (rb.seat == null || !rb.seat.isValid()) {
                releaseRideBinding(rb, true);
                continue;
            }

            Location seatLoc;
            if (rb.kind == SeatKind.SPACECRAFT_CREW) {
                double angle = (Math.PI * 0.5) * rb.seatIndex;
                double rad = 0.45;
                seatLoc = rocketOrigin.clone()
                        .add(normDir.clone().multiply(height * 0.72))
                        .add(Math.cos(angle) * rad, 0.0, Math.sin(angle) * rad);
            } else {
                seatLoc = rocketOrigin.clone()
                        .add(normDir.clone().multiply(height * 0.58))
                        .add(0.0, 0.45, 0.0);
            }
            seatLoc.setYaw(p.getLocation().getYaw());
            teleportSeat(rb.seat, seatLoc);

            // Refresh fall immunity every 8s during long-range flights (> 75s)
            if (f.tick % 160 == 0) {
                grantFallImmunity(p.getUniqueId(), 30_000L);
            }

            if (rb.kind == SeatKind.STRIKE_RIDER) {
                // Stratospheric sky darkening for strike riders: 340..420 -> dusk 13000L, >420 -> stars 18000L, <310 -> reset
                double yNow = rocketOrigin.getY();
                if (yNow > 420.0) {
                    if (f.riderSkyStage != 2) {
                        f.riderSkyStage = 2;
                        setSkyTimeForPlayer(p, 18000L);
                    }
                } else if (yNow >= 340.0) {
                    if (f.riderSkyStage != 1) {
                        f.riderSkyStage = 1;
                        setSkyTimeForPlayer(p, 13000L);
                    }
                } else if (yNow < 310.0 && f.riderSkyStage != 0) {
                    f.riderSkyStage = 0;
                    resetDarkenedSky(p);
                }

                if (f.tick % 5 == 0) {
                    double secLeft = ticksLeft / 20.0;
                    double remDist = f.targetLoc != null
                            ? Math.hypot(f.targetLoc.getX() - rocketOrigin.getX(), f.targetLoc.getZ() - rocketOrigin.getZ())
                            : 0.0;
                    String distStr = remDist >= 1000.0
                            ? String.format(Locale.US, tr(p, "%.1f km", "%.1f км"), remDist / 1000.0)
                            : (formatSpacedInt((int) Math.round(remDist)) + tr(p, " m", " м"));
                    String shortName = plugin.getMessageService().warheadShortTitle(p, f.type);
                    p.sendActionBar(Component.text(tr(p, "✦ Riding " + shortName + " ", "✦ Верхом на «" + shortName + "» "), ChatUi.AMBER)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text("Y " + formatSpacedInt((int) Math.round(yNow)) + " · " + distStr + " · ", ChatUi.CYAN))
                            .append(Component.text(
                                    String.format(Locale.US, tr(p, "%.1fs · Shift — chute", "%.1f с · Shift — парашют"), secLeft),
                                    ChatUi.SAND
                            )));
                }
            }
        }
    }

    private void releaseAllSeatsBeforeImpact(ActiveFlight f, boolean deployParachuteForRider) {
        for (RideBinding rb : new ArrayList<>(f.rides)) {
            Player p = Bukkit.getPlayer(rb.playerUuid);
            if (deployParachuteForRider && rb.kind == SeatKind.STRIKE_RIDER && p != null && p.isOnline() && !p.isDead()) {
                deployEmergencyParachute(p);
            } else {
                releaseRideBinding(rb, false);
                if (p != null && p.isOnline()) {
                    grantFallImmunity(p.getUniqueId(), 6_000L);
                }
            }
        }
        f.rides.clear();
    }

    private void releaseRideBinding(RideBinding rb, boolean fromCleanup) {
        if (rb == null) {
            return;
        }
        playerRides.remove(rb.playerUuid, rb);
        seatToBinding.remove(rb.seatUuid, rb);
        if (rb.flight != null) {
            rb.flight.rides.remove(rb);
        }

        Player p = Bukkit.getPlayer(rb.playerUuid);
        if (p != null) {
            if (rb.flight != null && rb.flight.bossBar != null && !rb.playerUuid.equals(rb.flight.initiatorUuid)) {
                if (rb.flight.bossBarViewers.remove(rb.playerUuid)) {
                    p.hideBossBar(rb.flight.bossBar);
                }
            }
            intentionalDismounts.add(rb.playerUuid);
            try {
                if (rb.seat != null && rb.seat.isValid()) {
                    rb.seat.removePassenger(p);
                }
            } finally {
                intentionalDismounts.remove(rb.playerUuid);
            }
            resetDarkenedSky(p);
            cleanupRideModifiers(p);
            p.setFallDistance(0.0f);
            if (fromCleanup && p.isOnline()) {
                grantFallImmunity(rb.playerUuid, 5_000L);
            }
        } else {
            resetDarkenedSky(rb.playerUuid);
        }
        if (rb.seat != null) {
            RocketModelRig.safeRemoveEntity(rb.seat);
        }
    }

    private void cleanupFlight(ActiveFlight f, boolean aborted, boolean allowParachute) {
        f.finished = true;
        clearFlightBossBar(f);
        if (f.radarArc != null) {
            f.radarArc.remove();
            f.radarArc = null;
        }

        if (aborted && allowParachute) {
            for (RideBinding rb : new ArrayList<>(f.rides)) {
                Player p = Bukkit.getPlayer(rb.playerUuid);
                if (rb.kind == SeatKind.STRIKE_RIDER && p != null && p.isOnline() && !p.isDead()
                        && !((Entity) p).isOnGround()
                        && f.world.isChunkLoaded(p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4)
                        && p.getLocation().getY() > f.world.getHighestBlockYAt(p.getLocation()) + 5) {
                    deployEmergencyParachute(p);
                } else {
                    releaseRideBinding(rb, true);
                }
            }
        } else {
            for (RideBinding rb : new ArrayList<>(f.rides)) {
                releaseRideBinding(rb, true);
            }
        }
        f.rides.clear();

        if (f.tsarCanopy != null) {
            f.tsarCanopy.remove();
            f.tsarCanopy = null;
        }
        if (f.reentryPlasma != null) {
            f.reentryPlasma.remove();
            f.reentryPlasma = null;
        }
        if (f.visual != null) {
            f.visual.remove();
            f.visual = null;
        }
        for (MirvSubmunition sub : f.submunitions) {
            if (sub.visual != null) {
                sub.visual.remove();
            }
        }
        f.submunitions.clear();

        for (Long key : new ArrayList<>(f.heldChunkKeys)) {
            releaseChunkKey(f.world, key);
        }
        f.heldChunkKeys.clear();
        f.prefetchedChunkKeys.clear();
    }

    @SuppressWarnings({"deprecation", "removal"})
    private static void teleportSeat(ArmorStand seat, Location loc) {
        seat.teleport(loc, TeleportFlag.EntityState.RETAIN_PASSENGERS);
    }

    private ArmorStand spawnSeatEntity(Location loc) {
        return loc.getWorld().spawn(loc, ArmorStand.class, stand -> {
            stand.setPersistent(false);
            stand.addScoreboardTag(RocketModelRig.FX_TAG);
            stand.addScoreboardTag(SEAT_TAG);
            stand.setInvisible(true);
            stand.setInvulnerable(true);
            stand.setGravity(false);
            stand.setMarker(true);
            stand.setSilent(true);
            stand.setSmall(true);
            stand.setBasePlate(false);
        });
    }

    private void acquireFlightChunk(ActiveFlight f, int cx, int cz, boolean isTarget) {
        long key = chunkKey(cx, cz);
        if (isTarget) {
            f.targetChunkKey = key;
        } else {
            if (f.currentChunkKey != Long.MIN_VALUE && f.currentChunkKey != key && f.currentChunkKey != f.targetChunkKey) {
                if (f.heldChunkKeys.remove(f.currentChunkKey)) {
                    releaseChunkKey(f.world, f.currentChunkKey);
                }
            }
            f.currentChunkKey = key;
        }
        if (f.heldChunkKeys.add(key)) {
            f.world.addPluginChunkTicket(cx, cz, plugin);
        }
    }

    private void releaseChunkKey(World world, long key) {
        if (world == null || key == Long.MIN_VALUE) {
            return;
        }
        int cx = (int) (key >> 32);
        int cz = (int) key;
        try {
            world.removePluginChunkTicket(cx, cz, plugin);
        } catch (Throwable ignored) {
        }
    }

    private static long chunkKey(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xffffffffL);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Ballistic Trajectory Math (delegated to :common BallisticTrajectoryMath)
    // and Non-Blocking Async Chunk Prefetching
    // ─────────────────────────────────────────────────────────────────────

    public static boolean isHeavyBallistic(WarheadClass type) {
        return BallisticTrajectoryMath.isHeavyBallistic(type);
    }

    public static BallisticTrajectoryMath.BallisticPlan computeBallisticPlan(
            WarheadClass type,
            double horizDist,
            double startY,
            double targetY,
            boolean hasRider
    ) {
        return BallisticTrajectoryMath.computeBallisticPlan(type, horizDist, startY, targetY, hasRider);
    }

    public static double ballisticStepMultiplier(int tick, double progress, int launchRampTicks, boolean orbitalStrike) {
        return BallisticTrajectoryMath.ballisticStepMultiplier(tick, progress, launchRampTicks, orbitalStrike);
    }

    private void setupBallisticBezier(ActiveFlight f, Location start, Location target, boolean hasRider) {
        f.p0 = start.clone();
        f.p3 = target.clone();
        double dx = f.p3.getX() - f.p0.getX();
        double dz = f.p3.getZ() - f.p0.getZ();
        double horizDist = Math.hypot(dx, dz);

        BallisticTrajectoryMath.BallisticPlan plan = computeBallisticPlan(f.type, horizDist, f.p0.getY(), f.p3.getY(), hasRider);
        double controlY = plan.controlY();

        f.p1 = new Location(f.world, f.p0.getX() + dx * 0.16, controlY, f.p0.getZ() + dz * 0.16);
        f.p2 = new Location(f.world, f.p0.getX() + dx * 0.84, controlY, f.p0.getZ() + dz * 0.84);
        f.totalFlightTicks = plan.totalFlightTicks();
        f.launchRampTicks = plan.launchRampTicks();
    }

    private void setupBunkerPenetratorBezier(ActiveFlight f, Location start, Location target, boolean hasRider) {
        f.p0 = start.clone();
        f.p3 = target.clone();
        double dx = f.p3.getX() - f.p0.getX();
        double dz = f.p3.getZ() - f.p0.getZ();
        double horizDist = Math.hypot(dx, dz);

        // Suborbital arc with p2 strictly above the target for a vertical bunker-busting dive
        BallisticTrajectoryMath.BallisticPlan plan = computeBallisticPlan(WarheadClass.BUNKER_BUSTER, horizDist, f.p0.getY(), f.p3.getY(), hasRider);
        double controlY = plan.controlY();

        f.p1 = new Location(f.world, f.p0.getX() + dx * 0.18, controlY, f.p0.getZ() + dz * 0.18);
        f.p2 = new Location(f.world, f.p3.getX(), controlY, f.p3.getZ());
        f.totalFlightTicks = plan.totalFlightTicks();
        f.launchRampTicks = plan.launchRampTicks();
    }

    private void setupTsarParachuteBezier(ActiveFlight f, Location start, Location chuteReleasePoint, boolean hasRider) {
        f.p0 = start.clone();
        f.p3 = chuteReleasePoint.clone();
        double dx = f.p3.getX() - f.p0.getX();
        double dz = f.p3.getZ() - f.p0.getZ();
        double horizDist = Math.hypot(dx, dz);

        BallisticTrajectoryMath.BallisticPlan plan = computeBallisticPlan(WarheadClass.TSAR, horizDist, f.p0.getY(), f.targetLoc.getY(), hasRider);
        double controlY = BallisticTrajectoryMath.computeTsarParachuteControlY(
                f.p0.getY(), f.p3.getY(), f.targetLoc.getY(), horizDist, hasRider
        );

        f.p1 = new Location(f.world, f.p0.getX() + dx * 0.16, controlY, f.p0.getZ() + dz * 0.16);
        f.p2 = new Location(f.world, f.p0.getX() + dx * 0.84, controlY, f.p0.getZ() + dz * 0.84);
        f.totalFlightTicks = plan.totalFlightTicks();
        f.launchRampTicks = plan.launchRampTicks();
    }

    private void resolveTargetSurfaceAsync(ActiveFlight f, double airburstOffsetY) {
        if (f.targetLoc == null || f.world == null) {
            return;
        }
        int bx = f.targetLoc.getBlockX();
        int bz = f.targetLoc.getBlockZ();
        int cx = bx >> 4;
        int cz = bz >> 4;
        if (f.world.isChunkLoaded(cx, cz)) {
            resolveTargetSurfaceIfLoaded(f, airburstOffsetY);
            return;
        }
        try {
            f.world.getChunkAtAsync(cx, cz).thenAccept(chunk -> {
                if (f.finished || f.world == null || Bukkit.getWorld(f.world.getUID()) == null) {
                    return;
                }
                resolveTargetSurfaceIfLoaded(f, airburstOffsetY);
            });
        } catch (Throwable ignored) {
        }
    }

    private static void resolveTargetSurfaceIfLoaded(ActiveFlight f, double airburstOffsetY) {
        if (f == null || f.targetLoc == null || f.world == null) {
            return;
        }
        int bx = f.targetLoc.getBlockX();
        int bz = f.targetLoc.getBlockZ();
        if (!f.world.isChunkLoaded(bx >> 4, bz >> 4)) {
            return;
        }
        int highest = Math.max(f.world.getMinHeight() + 4, f.world.getHighestBlockYAt(bx, bz));
        double newY = highest + 1.0;
        f.targetLoc = new Location(f.world, bx + 0.5, newY, bz + 0.5);
        if (f.p3 != null) {
            f.p3.setY(newY + airburstOffsetY);
            double minCtrlY = f.p3.getY() + 45.0;
            if (f.p1 != null && f.p1.getY() < minCtrlY) {
                f.p1.setY(minCtrlY);
            }
            if (f.p2 != null && f.p2.getY() < minCtrlY) {
                f.p2.setY(minCtrlY);
            }
        }
        f.targetSurfaceResolved = true;
    }

    private void preloadTargetZoneAsync(ActiveFlight f) {
        if (f == null || f.targetLoc == null || f.world == null || f.targetZonePreloaded) {
            return;
        }
        f.targetZonePreloaded = true;
        int tcx = f.targetLoc.getBlockX() >> 4;
        int tcz = f.targetLoc.getBlockZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final int cx = tcx + dx;
                final int cz = tcz + dz;
                final boolean center = (dx == 0 && dz == 0);
                try {
                    f.world.getChunkAtAsync(cx, cz).thenAccept(chunk -> {
                        if (f.finished || f.world == null || Bukkit.getWorld(f.world.getUID()) == null) {
                            return;
                        }
                        if (center) {
                            acquireFlightChunk(f, cx, cz, true);
                            if (!f.targetSurfaceResolved) {
                                resolveTargetSurfaceIfLoaded(f, f.airburstOffsetY);
                            }
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private boolean isTargetChunkLoaded(ActiveFlight f) {
        if (f == null || f.targetLoc == null || f.world == null) {
            return false;
        }
        return LaunchPadManager.isPadChunkReady(f.world, f.targetLoc.getBlockX() >> 4, f.targetLoc.getBlockZ() >> 4);
    }

    /**
     * Softly holds final impact up to 60 ticks if the target chunk is still streaming or transitioning
     * to BORDER/TICKING under Paper Moonrise.
     */
    private boolean holdUntilTargetChunkReady(ActiveFlight f) {
        if (isTargetChunkLoaded(f)) {
            return false;
        }
        if (f.targetHoldTicks >= 60) {
            return false;
        }
        f.targetHoldTicks++;
        if (f.targetHoldTicks == 1 || f.targetHoldTicks % 15 == 0) {
            int tcx = f.targetLoc.getBlockX() >> 4;
            int tcz = f.targetLoc.getBlockZ() >> 4;
            if (f.targetHoldTicks == 1) {
                acquireFlightChunk(f, tcx, tcz, true);
            }
            requestAsyncChunkPrefetch(f, tcx, tcz);
        }
        return true;
    }

    private void prefetchFlightCorridorAsync(ActiveFlight f, Location pos, Vector dir) {
        if (f == null || pos == null || dir == null || f.world == null) {
            return;
        }
        double hx = dir.getX();
        double hz = dir.getZ();
        double hLen = Math.hypot(hx, hz);
        if (hLen < 1.0e-4) {
            return;
        }
        double ux = hx / hLen;
        double uz = hz / hLen;
        double sx = -uz;
        double sz = ux;

        // Corridor lookahead: +2, +4, +6 chunks forward (plus side chunks at +2)
        int[] forwardChunks = {2, 4, 6};
        for (int fc : forwardChunks) {
            double dist = fc * 16.0;
            int cx = ((int) Math.floor(pos.getX() + ux * dist)) >> 4;
            int cz = ((int) Math.floor(pos.getZ() + uz * dist)) >> 4;
            requestAsyncChunkPrefetch(f, cx, cz);
            if (fc == 2) {
                int lx = ((int) Math.floor(pos.getX() + ux * dist + sx * 16.0)) >> 4;
                int lz = ((int) Math.floor(pos.getZ() + uz * dist + sz * 16.0)) >> 4;
                int rx = ((int) Math.floor(pos.getX() + ux * dist - sx * 16.0)) >> 4;
                int rz = ((int) Math.floor(pos.getZ() + uz * dist - sz * 16.0)) >> 4;
                requestAsyncChunkPrefetch(f, lx, lz);
                requestAsyncChunkPrefetch(f, rx, rz);
            }
        }
    }

    private void requestAsyncChunkPrefetch(ActiveFlight f, int cx, int cz) {
        if (f == null || f.world == null || f.world.isChunkLoaded(cx, cz)) {
            return;
        }
        if (f.prefetchedChunkKeys.size() > 512) {
            f.prefetchedChunkKeys.clear();
        }
        long ck = chunkKey(cx, cz);
        if (!f.prefetchedChunkKeys.add(ck)) {
            return;
        }
        try {
            f.world.getChunkAtAsync(cx, cz);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Adaptive Chunk Pacing: throttles ridden missiles smoothly to 0.45x (if +2 chunk or imminent target chunk
     * is still streaming) or 0.25x (if +1 chunk is unloaded) via {@link BallisticTrajectoryMath#computeAdaptiveChunkPace}.
     */
    private double computeAdaptiveChunkPacing(ActiveFlight f, Location pos, Vector dir) {
        if (f == null || f.rides.isEmpty() || pos == null || dir == null || f.world == null) {
            return BallisticTrajectoryMath.PACE_FULL;
        }
        double hx = dir.getX();
        double hz = dir.getZ();
        double hLen = Math.hypot(hx, hz);
        if (hLen < 1.0e-4) {
            return BallisticTrajectoryMath.PACE_FULL;
        }
        double ux = hx / hLen;
        double uz = hz / hLen;
        int c1x = ((int) Math.floor(pos.getX() + ux * 16.0)) >> 4;
        int c1z = ((int) Math.floor(pos.getZ() + uz * 16.0)) >> 4;
        boolean nearLoaded = f.world.isChunkLoaded(c1x, c1z);
        if (!nearLoaded) {
            requestAsyncChunkPrefetch(f, c1x, c1z);
        }
        int c2x = ((int) Math.floor(pos.getX() + ux * 32.0)) >> 4;
        int c2z = ((int) Math.floor(pos.getZ() + uz * 32.0)) >> 4;
        boolean nextLoaded = f.world.isChunkLoaded(c2x, c2z);
        if (!nextLoaded) {
            requestAsyncChunkPrefetch(f, c2x, c2z);
        }
        boolean targetReady = !f.targetZonePreloaded || isTargetChunkLoaded(f);
        return BallisticTrajectoryMath.computeAdaptiveChunkPace(nearLoaded, nextLoaded, targetReady);
    }

    private void ensureFlightVisualForChunk(ActiveFlight f, Location pos, boolean posChunkReady) {
        if (f == null || pos == null || f.world == null) {
            return;
        }
        boolean ready = posChunkReady && LaunchPadManager.isPadChunkReady(f.world, pos.getBlockX() >> 4, pos.getBlockZ() >> 4);
        if (ready) {
            if (f.visual == null || !f.visual.isAlive()) {
                // Always remove stale visual BEFORE spawning a replacement to prevent ACTIVE_DUAL_VISUALS leaks
                if (f.visual != null) {
                    f.visual.remove();
                    f.visual = null;
                }
                f.visual = RocketModelRig.RocketVisual.spawn(plugin, f.type, pos);
                f.visual.setThrustIntensity(1.0f);
            }
        } else if (f.rides.isEmpty() && f.visual != null) {
            // Unmanned missile crossed into unloaded chunks — despawn visual until re-entering loaded territory
            f.visual.remove();
            f.visual = null;
        }
    }

    private static boolean isHeavyLiftoffType(WarheadClass type) {
        return type != null && type.isHeavyLiftoff();
    }

    private void applyLaunchGroundTremor(World world, Location padBase, double radius, double strength) {
        if (world == null || padBase == null || radius <= 0.0 || strength <= 0.0) {
            return;
        }
        double radSq = radius * radius;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (Player p : world.getPlayers()) {
            if (!p.isOnline() || p.isDead() || isRidingRocket(p.getUniqueId())) {
                continue;
            }
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (!((Entity) p).isOnGround()) {
                continue;
            }
            double dSq = p.getLocation().distanceSquared(padBase);
            if (dSq > radSq) {
                continue;
            }
            double falloff = Math.max(0.20, 1.0 - Math.sqrt(dSq) / radius);
            double jx = rng.nextDouble(-strength, strength) * falloff * 0.65;
            double jz = rng.nextDouble(-strength, strength) * falloff * 0.65;
            double jy = Math.min(0.14, strength * falloff);
            p.setVelocity(p.getVelocity().add(new Vector(jx, jy, jz)));
        }
    }

    private static Vec3 toVec3(Location loc) {
        return new Vec3(loc.getX(), loc.getY(), loc.getZ());
    }

    public static Location evalQuadraticBezier(World w, Location p0, Location p1, Location p2, double t) {
        Vec3 pt = BallisticTrajectoryMath.evalQuadraticBezier(toVec3(p0), toVec3(p1), toVec3(p2), t);
        return new Location(w, pt.x(), pt.y(), pt.z());
    }

    public static Vector evalQuadraticBezierDerivative(Location p0, Location p1, Location p2, double t) {
        Vec3 d = BallisticTrajectoryMath.evalQuadraticBezierDerivative(toVec3(p0), toVec3(p1), toVec3(p2), t);
        return new Vector(d.x(), d.y(), d.z());
    }

    public static Location evalCubicBezier(World w, Location p0, Location p1, Location p2, Location p3, double t) {
        Vec3 pt = BallisticTrajectoryMath.evalCubicBezier(toVec3(p0), toVec3(p1), toVec3(p2), toVec3(p3), t);
        return new Location(w, pt.x(), pt.y(), pt.z());
    }

    public static Vector evalCubicBezierDerivative(Location p0, Location p1, Location p2, Location p3, double t) {
        Vec3 d = BallisticTrajectoryMath.evalCubicBezierDerivative(toVec3(p0), toVec3(p1), toVec3(p2), toVec3(p3), t);
        return new Vector(d.x(), d.y(), d.z());
    }

    private static Location lerpLocation(Location a, Location b, double t) {
        Vec3 pt = toVec3(a).lerp(toVec3(b), t);
        return new Location(a.getWorld(), pt.x(), pt.y(), pt.z());
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private void spawnFlameTrenchPlume(World world, Location padBase, double heightAbovePad) {
        spawnFlameTrenchPlume(world, padBase, heightAbovePad, 42.0);
    }

    private void spawnFlameTrenchPlume(World world, Location padBase, double heightAbovePad, double maxHeight) {
        if (world == null || padBase == null || heightAbovePad > maxHeight) {
            return;
        }
        double intensity = Math.max(0.0, 1.0 - (heightAbovePad / Math.max(10.0, maxHeight)));
        int rays = intensity > 0.45 ? 12 : 7;
        double speed = 0.36 + 0.42 * intensity;
        double baseY = padBase.getY() + 0.45;
        for (int i = 0; i < rays; i++) {
            double ang = (Math.PI * 2.0 * i) / rays + (globalTickCounter * 0.13);
            double ringR = 1.0 + (1.0 - intensity) * 2.6;
            double ox = Math.cos(ang) * ringR;
            double oz = Math.sin(ang) * ringR;
            world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE,
                    padBase.getX() + ox, baseY, padBase.getZ() + oz,
                    0, Math.cos(ang) * speed, 0.06 + 0.08 * intensity, Math.sin(ang) * speed, 1.0);
            if (i % 2 == 0) {
                world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE,
                        padBase.getX() + ox * 0.75, baseY + 0.2, padBase.getZ() + oz * 0.75,
                        0, Math.cos(ang) * (speed * 0.92), 0.05, Math.sin(ang) * (speed * 0.92), 1.0);
            }
            if (intensity > 0.28) {
                world.spawnParticle(Particle.FLAME,
                        padBase.getX() + ox * 0.50, baseY + 0.15, padBase.getZ() + oz * 0.50,
                        0, Math.cos(ang) * (speed * 0.78), 0.04, Math.sin(ang) * (speed * 0.78), 1.0);
            }
        }
        if (intensity > 0.35 && globalTickCounter % 2L == 0L) {
            world.spawnParticle(Particle.LAVA, padBase.getX(), baseY + 0.4, padBase.getZ(), 8, 2.2, 0.45, 2.2, 0.09);
            world.spawnParticle(Particle.CLOUD, padBase.getX(), baseY + 0.3, padBase.getZ(), 10, 3.6, 0.4, 3.6, 0.08);
        }
    }

    private void updateTerminalDiveEffects(ActiveFlight f, Location noseLoc, Vector tangent, int ticksLeft) {
        if (f.world == null || noseLoc == null || tangent == null) {
            return;
        }
        double diveProg = Math.max(0.0, Math.min(1.0, 1.0 - (ticksLeft / 76.0)));
        Vector dir = tangent.lengthSquared() > 1.0e-5 ? tangent.clone().normalize() : new Vector(0.0, -1.0, 0.0);
        Location shieldLoc = noseLoc.clone().add(dir.clone().multiply(0.55));

        if (f.reentryPlasma == null) {
            f.reentryPlasma = RocketModelRig.spawnReentryPlasma(plugin, shieldLoc, 2.45f);
        }
        if (f.reentryPlasma != null && f.reentryPlasma.isAlive()) {
            float scale = 2.15f + 0.85f * (float) diveProg + 0.10f * (float) Math.sin(f.tick * 0.6);
            Vector3f dir3 = new Vector3f((float) dir.getX(), (float) dir.getY(), (float) dir.getZ());
            Quaternionf rot = RocketModelRig.orientationFromDirection(dir3, f.tick * 0.36f);
            f.reentryPlasma.updatePose(shieldLoc, scale, scale, scale, rot, 2);
        }

        // Cinematic reentry bolide visible from 200+ blocks
        f.world.spawnParticle(Particle.FLAME, shieldLoc, 14, 0.55, 0.55, 0.55, 0.08);
        f.world.spawnParticle(Particle.LAVA, noseLoc, 7, 0.45, 0.45, 0.45, 0.07);
        f.world.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, noseLoc, 5, 0.45, 0.45, 0.45, 0.03);
        f.world.spawnParticle(Particle.END_ROD, shieldLoc, 4, 0.35, 0.35, 0.35, 0.05);
        if (f.tick % 6 == 0) {
            Color glintColor = (f.type == WarheadClass.EMP || f.type == WarheadClass.CRYO || f.type == WarheadClass.KINETIC)
                    ? Color.fromRGB(169, 223, 255)
                    : Color.fromRGB(255, 224, 130);
            RocketModelRig.spawnFlash(f.world, shieldLoc, 2, 0.3, 0.3, 0.3, glintColor);
        }

        // Contracting ground impact warning ring during final 2.5s (50 ticks)
        if (ticksLeft <= 50 && f.targetLoc != null && f.tick % 2 == 0) {
            double ringProg = 1.0 - (ticksLeft / 50.0);
            double ringR = Math.max(1.8, 16.0 * (1.0 - ringProg * 0.82));
            for (int i = 0; i < 20; i++) {
                double ang = (Math.PI * 2.0 * i) / 20.0 + ringProg * 2.8;
                f.world.spawnParticle(Particle.DUST,
                        f.targetLoc.getX() + Math.cos(ang) * ringR,
                        f.targetLoc.getY() + 0.30,
                        f.targetLoc.getZ() + Math.sin(ang) * ringR,
                        1, 0.0, 0.0, 0.0, 0.0, LASER_CORAL_DUST);
            }
        }

        double warnRadius = Math.max(120.0, plugin.getWarheadRadius(f.type) * 4.5);
        if (!f.reentryRoarPlayed) {
            f.reentryRoarPlayed = true;
            plugin.getSoundUtil().playReentryRoar(noseLoc, Math.max(220.0, warnRadius));
        } else if (ticksLeft == 36) {
            plugin.getSoundUtil().playReentryRoar(noseLoc, Math.max(210.0, warnRadius));
        }

        if (ticksLeft >= 6 && (f.tick - f.lastWhistleTick) >= 16) {
            f.lastWhistleTick = f.tick;
            plugin.getSoundUtil().playTerminalApproach(f.targetLoc, noseLoc, warnRadius, (float) diveProg);
        }

        // Minimalist ActionBar warning (excluding missile riders)
        if (f.tick % 5 == 0 && f.targetLoc != null) {
            double warnRadSq = warnRadius * warnRadius;
            double sec = ticksLeft / 20.0;
            for (Player p : f.world.getPlayers()) {
                if (isRidingRocket(p.getUniqueId())) {
                    continue;
                }
                if (p.getLocation().distanceSquared(f.targetLoc) <= warnRadSq) {
                    Component bar = Component.text(tr(p, "⚠ Missile Incoming ", "⚠ Сближение цели "), ChatUi.CORAL)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(String.format(Locale.US, tr(p, "%.1fs", "%.1f с"), sec), ChatUi.GOLD));
                    p.sendActionBar(bar);
                }
            }
        }
    }

    private static String formatSpacedInt(int value) {
        String digits = Integer.toString(Math.abs(value));
        StringBuilder sb = new StringBuilder(digits.length() + 4);
        if (value < 0) {
            sb.append('-');
        }
        int len = digits.length();
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) {
                sb.append(' ');
            }
            sb.append(digits.charAt(i));
        }
        return sb.toString();
    }

    private static void spawnDragonBreath(World world, Location loc, int count, double ox, double oy, double oz, double extra) {
        if (world == null || loc == null) {
            return;
        }
        if (Particle.DRAGON_BREATH.getDataType() == Float.class) {
            world.spawnParticle(Particle.DRAGON_BREATH, loc, count, ox, oy, oz, extra, 1.0f);
        } else {
            world.spawnParticle(Particle.DRAGON_BREATH, loc, count, ox, oy, oz, extra);
        }
    }

    private void spawnRocketExhaust(ActiveFlight f, Location nozzle, Vector dir) {
        World w = f.world;
        Vector back = dir.lengthSquared() > 1.0e-5 ? dir.clone().normalize().multiply(-1.0) : new Vector(0.0, -1.0, 0.0);

        // High-altitude contrail above Y=140
        if (nozzle.getY() > 140.0) {
            Location contrailPos = nozzle.clone().add(back.clone().multiply(1.4));
            w.spawnParticle(Particle.CLOUD, contrailPos, 5, 0.24, 0.24, 0.24, 0.0);
            if (f.tick % 2 == 0) {
                w.spawnParticle(Particle.END_ROD, contrailPos, 2, 0.16, 0.16, 0.16, 0.0);
            }
        }

        // Supersonic Mach shock diamonds
        if (f.machConeTriggered) {
            Particle diamondParticle = (f.type == WarheadClass.CRYO || f.type == WarheadClass.EMP || f.type == WarheadClass.KINETIC)
                    ? Particle.SOUL_FIRE_FLAME
                    : Particle.END_ROD;
            for (int node = 1; node <= 3; node++) {
                Location dLoc = nozzle.clone().add(back.clone().multiply(node * 0.92));
                w.spawnParticle(diamondParticle, dLoc, 2, 0.06, 0.06, 0.06, 0.0);
            }
        }

        switch (f.type) {
            case SINGULARITY -> {
                spawnDragonBreath(w, nozzle, 5, 0.25, 0.25, 0.25, 0.03);
                w.spawnParticle(Particle.PORTAL, nozzle, 10, 0.45, 0.45, 0.45, 0.15);
                w.spawnParticle(Particle.END_ROD, nozzle, 2, 0.2, 0.2, 0.2, 0.02);
            }
            case EMP -> {
                w.spawnParticle(Particle.ELECTRIC_SPARK, nozzle, 12, 0.32, 0.32, 0.32, 0.12);
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, nozzle, 6, 0.22, 0.22, 0.22, 0.04);
                w.spawnParticle(Particle.WAX_ON, nozzle, 4, 0.25, 0.25, 0.25, 0.03);
            }
            case CRYO -> {
                w.spawnParticle(Particle.SNOWFLAKE, nozzle, 12, 0.30, 0.30, 0.30, 0.05);
                w.spawnParticle(Particle.CLOUD, nozzle, 5, 0.25, 0.25, 0.25, 0.03);
                w.spawnParticle(Particle.END_ROD, nozzle, 3, 0.20, 0.20, 0.20, 0.02);
            }
            case INTERCEPTOR -> {
                w.spawnParticle(Particle.FIREWORK, nozzle, 7, 0.18, 0.18, 0.18, 0.08);
                w.spawnParticle(Particle.END_ROD, nozzle, 5, 0.14, 0.14, 0.14, 0.03);
                w.spawnParticle(Particle.FLAME, nozzle, 5, 0.16, 0.16, 0.16, 0.04);
            }
            case SUPERNOVA -> {
                w.spawnParticle(Particle.FIREWORK, nozzle, 6, 0.25, 0.25, 0.25, 0.08);
                w.spawnParticle(Particle.END_ROD, nozzle, 5, 0.2, 0.2, 0.2, 0.05);
                w.spawnParticle(Particle.WAX_ON, nozzle, 4, 0.3, 0.3, 0.3, 0.02);
            }
            case THERMOBARIC -> {
                w.spawnParticle(Particle.FLAME, nozzle, 12, 0.32, 0.32, 0.32, 0.06);
                w.spawnParticle(Particle.LAVA, nozzle, 5, 0.25, 0.25, 0.25, 0.05);
                w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, nozzle, 5, 0.35, 0.35, 0.35, 0.02);
            }
            case TSAR -> {
                w.spawnParticle(Particle.FLAME, nozzle, 18, 0.45, 0.45, 0.45, 0.09);
                w.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, nozzle, 9, 0.55, 0.55, 0.55, 0.04);
                w.spawnParticle(Particle.LAVA, nozzle, 7, 0.40, 0.40, 0.40, 0.07);
                w.spawnParticle(Particle.END_ROD, nozzle, 4, 0.30, 0.30, 0.30, 0.04);
            }
            case CRUISE -> {
                w.spawnParticle(Particle.FLAME, nozzle, 6, 0.16, 0.16, 0.16, 0.04);
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, nozzle, 4, 0.14, 0.14, 0.14, 0.03);
                w.spawnParticle(Particle.SMOKE, nozzle, 6, 0.22, 0.22, 0.22, 0.02);
            }
            case BUNKER_BUSTER -> {
                w.spawnParticle(Particle.FLAME, nozzle, 12, 0.28, 0.28, 0.28, 0.07);
                w.spawnParticle(Particle.END_ROD, nozzle, 6, 0.20, 0.20, 0.20, 0.05);
                w.spawnParticle(Particle.ELECTRIC_SPARK, nozzle, 6, 0.25, 0.25, 0.25, 0.08);
            }
            case CLUSTER, INCENDIARY -> {
                w.spawnParticle(Particle.FLAME, nozzle, 12, 0.30, 0.30, 0.30, 0.07);
                w.spawnParticle(Particle.LAVA, nozzle, 5, 0.25, 0.25, 0.25, 0.05);
                w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, nozzle, 6, 0.35, 0.35, 0.35, 0.025);
            }
            case SPACECRAFT -> {
                if (!f.stage1Detached) {
                    w.spawnParticle(Particle.FLAME, nozzle, 12, 0.35, 0.25, 0.35, 0.07);
                    w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, nozzle, 6, 0.45, 0.25, 0.45, 0.04);
                    w.spawnParticle(Particle.LAVA, nozzle, 3, 0.3, 0.2, 0.3, 0.04);
                } else {
                    w.spawnParticle(Particle.SOUL_FIRE_FLAME, nozzle, 11, 0.26, 0.26, 0.26, 0.06);
                    w.spawnParticle(Particle.END_ROD, nozzle, 6, 0.38, 0.3, 0.38, 0.07);
                }
            }
            default -> {
                w.spawnParticle(Particle.FLAME, nozzle, 9, 0.26, 0.26, 0.26, 0.05);
                w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, nozzle, 5, 0.35, 0.35, 0.35, 0.025);
                if (f.tick % 2 == 0) {
                    w.spawnParticle(Particle.DUST, nozzle, 3, 0.25, 0.25, 0.25, 0.0, LASER_CORAL_DUST);
                }
            }
        }
    }

    private void notifyTargetZone(ActiveFlight f) {
        if (f.world == null || f.targetLoc == null) {
            return;
        }
        double radSq = 110.0 * 110.0;
        for (Player p : f.world.getPlayers()) {
            if (p.getLocation().distanceSquared(f.targetLoc) <= radSq) {
                String shortName = plugin.getMessageService().warheadShortTitle(p, f.type);
                Component alert = Component.text(tr(p, "⚠ Air Raid Alert ", "⚠ Воздушная тревога "), ChatUi.CORAL)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(
                                tr(p, "Incoming " + shortName, "Подлёт «" + shortName + "»"),
                                ChatUi.GOLD
                        ));
                p.sendActionBar(alert);
            }
        }
    }

    private void sendCrewNotice(ActiveFlight f, String messageEn, String messageRu) {
        for (RideBinding rb : f.rides) {
            Player p = Bukkit.getPlayer(rb.playerUuid);
            if (p != null && p.isOnline()) {
                p.sendMessage(Component.text(tr(p, messageEn, messageRu), ChatUi.CYAN));
            }
        }
    }

    private static void setTransientModifier(
            Player player,
            Attribute attribute,
            NamespacedKey key,
            double amount,
            AttributeModifier.Operation op
    ) {
        if (player == null || attribute == null || key == null) {
            return;
        }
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
        if (player == null || attribute == null || key == null) {
            return;
        }
        try {
            AttributeInstance inst = player.getAttribute(attribute);
            if (inst != null) {
                inst.removeModifier(key);
            }
        } catch (Throwable ignored) {
        }
    }
}
