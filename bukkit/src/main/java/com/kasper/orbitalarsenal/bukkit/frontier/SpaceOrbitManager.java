package com.kasper.orbitalarsenal.bukkit.frontier;

import com.kasper.orbitalarsenal.api.OrbitTransferEvent;
import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketDataStore;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketFlightEngine;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketItemCatalog;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketModelRig;
import com.kasper.orbitalarsenal.bukkit.compat.CompatGameRules;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import com.kasper.orbitalarsenal.common.model.Vec3;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.DragonBattle;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Runtime manager for the Space Orbit &amp; 20,000x20,000 Open Space Frontier dimension.
 * <ul>
 *   <li>Zero hard dependencies: boots natively via {@code WorldBridgeAdapter} and
 *       {@link SpaceFrontierChunkGenerator}, with optional WorldGuard &amp; Multiverse-Core synergy
 *       and full built-in Hub/Frontier anti-grief listeners.</li>
 *   <li>3-mode orbital gravity ({@code 1.0g} pressurized station &amp; Eden-9 biodome,
 *       {@code 0.22g} major planetoid gravity wells, {@code 0.0g} zero-G EVA with deep-vacuum
 *       cruise boost and deterministic comet dust streams).</li>
 *   <li>4-layer satellite anti-cloning ({@code satelliteSlots}, {@code EntitiesLoadEvent} orphan
 *       reconciliation, {@code ChunkUnloadEvent} cleanup, and Moonrise-safe {@code safeRemoveEntity}).</li>
 *   <li>All 9 orbital landmarks, 11 Orbit Atlas entries, Apollo 10-ring EVA race + live leaderboard,
 *       18 gravity catapults / Frontier Gateways, Evac Beacons, Astro Scanner, Drop Pods, and
 *       physical Frontier expedition caches.</li>
 * </ul>
 */
public final class SpaceOrbitManager implements Listener {

    private static final String ORBIT_FX_TAG = "orbitalarsenal_orbit_fx";
    private static final String FRONTIER_GENERATOR_ID = "OrbitalArsenal:space_frontier";
    private static final long PERPETUAL_NEW_MOON_MIDNIGHT = 114000L;
    private static final double ORBIT_WORLD_BORDER_SIZE = 20_000.0;
    private static final int ORBIT_VIEW_DISTANCE = 20;
    private static final int ORBIT_SEND_VIEW_DISTANCE = 21;
    private static final int ORBIT_SIMULATION_DISTANCE = 6;

    public static final String GRAVITY_NORMAL = "NORMAL";
    public static final String GRAVITY_LUNAR = "LUNAR";
    public static final String GRAVITY_ZERO_G = "ZERO_G";

    private static final double POI_ACTIVE_RADIUS_SQ = 96.0 * 96.0;
    private static final double POI_DESPAWN_RADIUS_SQ = 128.0 * 128.0;

    private static final double ZERO_G_SCALAR = -0.94;
    private static final double LUNAR_G_SCALAR = -0.78;
    private static final double LUNAR_JUMP_BONUS = 0.16;
    private static final double SAFE_FALL_BONUS = 500.0;
    private static final long RCS_COOLDOWN_MS = 450L;
    private static final double RCS_MAX_SPEED = 0.78;
    private static final double RCS_CRUISE_MAX_SPEED = 1.26;
    private static final double COMET_STREAM_MAX_SPEED = 1.34;
    private static final double RING_BOOST_SPEED = 1.08;
    private static final double RING_MAX_SPEED = 1.15;
    private static final long RING_COOLDOWN_MS = 1400L;
    private static final double CATAPULT_SPEED = 1.32;
    private static final double CATAPULT_MAX_SPEED = 1.35;
    private static final long CATAPULT_COOLDOWN_MS = 2000L;
    private static final double VOID_FLOOR_RESCUE_Y = 10.0;
    private static final double FRONTIER_BORDER_RESCUE_RADIUS = 9950.0;
    private static final double ANALOG_SCANNER_RANGE = 380.0;
    private static final long PASSIVE_SCANNER_INTERVAL_MS = 750L;
    private static final long EVAC_BEACON_COOLDOWN_MS = 45_000L;
    private static final long INTERACT_DEBOUNCE_MS = 250L;
    private static final long SCANNER_COOLDOWN_MS = 950L;
    private static final long GEODE_HARMONY_WINDOW_MS = 45_000L;
    private static final long GEODE_CORE_CLAIM_WINDOW_MS = 35_000L;
    private static final long ZARYA_POWER_WINDOW_MS = 90_000L;
    private static final long ZARYA_VAULT_UNLOCK_MS = 60_000L;
    private static final long ECHO_PUZZLE_TIMEOUT_MS = 90_000L;
    private static final long RACE_TIMEOUT_MS = 180_000L;
    private static final long RACE_REWARD_COOLDOWN_MS = 5L * 60_000L;
    private static final long VOID_ANOMALY_COOLDOWN_MS = 20L * 60_000L;

    private static final String ACT_GEODE_PUZZLE = "geode_puzzle";
    private static final String ACT_CRATER7_DRILL = "crater7_drill";
    private static final String ACT_KRYOS_BEACON = "kryos_beacon";
    private static final String ACT_VOID_ANOMALY = "void_anomaly";
    private static final String ACT_APOLLO_RACE_REWARD = "apollo_race_reward";
    private static final String ACT_EDEN_POLLINATION = "eden_pollination";
    private static final String ACT_ZARYA_VAULT = "zarya_vault";
    private static final String ACT_ECHO_MONOLITH = "echo_monolith";

    private static final int SATELLITE_COUNT = 3;
    private static final double SATELLITE_ORBIT_RADIUS = 39.0;

    private static final Attribute OPTIONAL_CAMERA_DISTANCE = resolveOptionalAttribute("CAMERA_DISTANCE");

    private static final Color PANEL_BG = Color.fromARGB(215, 14, 13, 19);
    private static final Color DRUSE_BG = Color.fromARGB(175, 16, 17, 24);
    private static final Color DRUSE_GLOW_COLOR = Color.fromRGB(0xD8B4F8);
    private static final Color GEODE_GLOW_COLOR = Color.fromRGB(0xFFE082);
    private static final Color CYAN_GLOW_COLOR = Color.fromRGB(0xA9DFFF);
    private static final Color MINT_GLOW_COLOR = Color.fromRGB(0x6EE7B7);
    private static final TextColor PODIUM_GOLD = TextColor.color(0xFFE082);
    private static final TextColor PODIUM_SILVER = TextColor.color(0xE2E8F0);
    private static final TextColor PODIUM_BRONZE = TextColor.color(0xE09F67);
    private static final Particle.DustOptions SCANNER_DUST = new Particle.DustOptions(Color.fromRGB(0xA9DFFF), 1.15f);
    private static final Particle.DustOptions ANOMALY_DUST = new Particle.DustOptions(Color.fromRGB(0xD8B4F8), 1.35f);
    private static final Particle.DustOptions DRILL_DUST = new Particle.DustOptions(Color.fromRGB(0xFF8A3D), 1.35f);
    private static final Particle.DustOptions[] ECHO_OBELISK_DUSTS = {
            new Particle.DustOptions(Color.fromRGB(0xFFE082), 1.55f),
            new Particle.DustOptions(Color.fromRGB(0xA9DFFF), 1.55f),
            new Particle.DustOptions(Color.fromRGB(0x6EE7B7), 1.55f),
            new Particle.DustOptions(Color.fromRGB(0xD8B4F8), 1.55f)
    };
    private static final float[] ECHO_OBELISK_PITCHES = {0.79f, 1.00f, 1.19f, 1.50f};

    private static final List<LandmarkTarget> LANDMARK_TARGETS = List.of(
            new LandmarkTarget(RocketDataStore.OrbitLandmark.STATION, 0.5, 140.0, 0.5, 32.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.GEODE, OrbitalSectorBuilder.GEODE_X + 0.5, OrbitalSectorBuilder.GEODE_Y, OrbitalSectorBuilder.GEODE_Z + 0.5, 34.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.CRATER7_DRILL, OrbitalSectorBuilder.CRATER7_X + 0.5, OrbitalSectorBuilder.CRATER7_Y + 9.0, OrbitalSectorBuilder.CRATER7_Z + 0.5, 34.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.KRYOS_COMET, OrbitalSectorBuilder.KRYOS_X + 0.5, OrbitalSectorBuilder.KRYOS_Y + 5.0, OrbitalSectorBuilder.KRYOS_Z + 0.5, 34.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.VOID_ANOMALY, OrbitalSectorBuilder.ANOMALY_CORE_X, OrbitalSectorBuilder.ANOMALY_CORE_Y, OrbitalSectorBuilder.ANOMALY_CORE_Z, 34.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.APOLLO_RANGE, OrbitalSectorBuilder.APOLLO_X + 0.5, OrbitalSectorBuilder.APOLLO_Y + 3.0, OrbitalSectorBuilder.APOLLO_Z + 0.5, 34.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.EDEN_BIODOME, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Y + 4.0, OrbitalSectorBuilder.EDEN_Z + 0.5, 38.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.ZARYA_CRUISER, OrbitalSectorBuilder.ZARYA_X + 0.5, OrbitalSectorBuilder.ZARYA_Y, OrbitalSectorBuilder.ZARYA_Z + 0.5, 40.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.ECHO_MONOLITH, OrbitalSectorBuilder.ECHO_MONOLITH_X, OrbitalSectorBuilder.ECHO_MONOLITH_Y, OrbitalSectorBuilder.ECHO_MONOLITH_Z, 36.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.MIRROR_OBSERVATORY, OrbitalSectorBuilder.MIRROR_X + 0.5, OrbitalSectorBuilder.MIRROR_Y + 4.0, OrbitalSectorBuilder.MIRROR_Z + 0.5, 36.0),
            new LandmarkTarget(RocketDataStore.OrbitLandmark.SATURN_VISTA, OrbitalSectorBuilder.SATURN_X + 0.5, OrbitalSectorBuilder.SATURN_Y, OrbitalSectorBuilder.SATURN_Z + 0.5, 105.0)
    );

    private final OrbitalArsenalPlugin plugin;
    private final OrbitalSectorBuilder sectorBuilder;
    private final NamespacedKey zeroGravityKey;
    private final NamespacedKey lunarJumpKey;
    private final NamespacedKey safeFallKey;
    private final NamespacedKey frontierLootedKey;
    private final String pluginNamespace;

    // Player runtime state in orbit
    private final Set<UUID> zeroGravityPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> lastGravityZone = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastRcsImpulseMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastInteractMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastScannerPulseMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastPassivePingMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastEvacBeaconMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> suppressTelemetryUntilMs = new ConcurrentHashMap<>();
    private final Map<String, Long> boostRingCooldowns = new ConcurrentHashMap<>();
    private final Map<String, Long> catapultCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveRaceRun> activeRaces = new ConcurrentHashMap<>();
    private final Map<UUID, GeodePuzzleState> geodePuzzleStates = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> kryosCollectedBoxes = new ConcurrentHashMap<>();
    private final Map<UUID, ZaryaPowerState> zaryaPowerStates = new ConcurrentHashMap<>();
    private final Map<UUID, EchoPuzzleState> echoPuzzleStates = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveEvacBeacon> activeEvacBeacons = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveEvacBeacon> evacCapsuleInteractions = new ConcurrentHashMap<>();

    // Non-persistent 3D entities for station, asteroid belt, and 9 mega-landmarks
    private final List<RocketModelRig.DropPodStationVisual> dropPodVisuals = new ArrayList<>();
    private final Set<UUID> dropPodInteractions = ConcurrentHashMap.newKeySet();
    private final Map<String, MeteorDruseVisual> meteorDruses = new HashMap<>();
    private final Map<UUID, OrbitalSectorBuilder.AsteroidPlacement> meteorInteractions = new ConcurrentHashMap<>();
    private final Map<String, PoiCrystalVisual> geodeResonatorVisuals = new HashMap<>();
    private final Map<UUID, OrbitalSectorBuilder.PoiNodeSpec> geodeResonatorInteractions = new ConcurrentHashMap<>();
    private final Map<String, PoiCrystalVisual> kryosBlackBoxVisuals = new HashMap<>();
    private final Map<UUID, OrbitalSectorBuilder.PoiNodeSpec> kryosBlackBoxInteractions = new ConcurrentHashMap<>();
    private final Map<String, InteractiveStationRig> echoObeliskVisuals = new HashMap<>();
    private final Map<UUID, OrbitalSectorBuilder.PoiNodeSpec> echoObeliskInteractions = new ConcurrentHashMap<>();
    private final Map<String, org.bukkit.entity.TextDisplay> catapultSigns = new HashMap<>();
    private final Map<String, RocketModelRig.FxMeshHandle> catapultRingHandles = new HashMap<>();
    private final RocketModelRig.OrbitalSatelliteVisual[] satelliteSlots = new RocketModelRig.OrbitalSatelliteVisual[SATELLITE_COUNT];
    private final List<ShootingStar> activeShootingStars = new ArrayList<>();

    private RocketModelRig.ReactorCoreVisual reactorCoreVisual;
    private org.bukkit.entity.TextDisplay reactorLabelDisplay;
    private RocketModelRig.HologlobeVisual hologlobeVisual;
    private InteractiveStationRig bridgeConsoleRig;
    private InteractiveStationRig astroForgeRig;
    private InteractiveStationRig cargoTerminalRig;
    private InteractiveStationRig atlasTerminalRig;

    private InteractiveStationRig geodeCoreRig;
    private InteractiveStationRig craterDrillConsoleRig;
    private InteractiveStationRig kryosBeaconRig;
    private InteractiveStationRig pioneerProbeRig;
    private InteractiveStationRig voidAnomalyConsoleRig;
    private InteractiveStationRig apolloReturnConsoleRig;

    private InteractiveStationRig edenConsoleRig;
    private InteractiveStationRig zaryaBreaker1Rig;
    private InteractiveStationRig zaryaBreaker2Rig;
    private InteractiveStationRig zaryaVaultRig;
    private InteractiveStationRig echoAltarRig;
    private InteractiveStationRig mirrorEyepieceRig;

    private RocketModelRig.FxMeshHandle voidAnomalyCoreHandle;
    private RocketModelRig.FxMeshHandle echoMonolithHandle;
    private ActiveDrillSequence activeDrillSequence;
    private ActiveEdenCycle activeEdenCycle;

    private org.bukkit.entity.TextDisplay dockingConsoleDisplay;
    private org.bukkit.entity.TextDisplay airlockSignDisplay;
    private org.bukkit.entity.TextDisplay transitSignDisplay;
    private org.bukkit.entity.TextDisplay raceStartSignDisplay;
    private org.bukkit.entity.TextDisplay apolloFinishSignDisplay;
    private org.bukkit.entity.TextDisplay apolloLeaderboardDisplay;

    private BukkitTask evaMonitorTask;
    private BukkitTask visualAnimTask;
    private int animStep = 0;

    public SpaceOrbitManager(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
        this.sectorBuilder = new OrbitalSectorBuilder(plugin);
        this.zeroGravityKey = new NamespacedKey(plugin, "space_zero_g");
        this.lunarJumpKey = new NamespacedKey(plugin, "space_lunar_jump");
        this.safeFallKey = new NamespacedKey(plugin, "space_safe_fall");
        this.frontierLootedKey = new NamespacedKey(plugin, "frontier_looted");
        this.pluginNamespace = plugin.getName().toLowerCase(Locale.ROOT);
    }

    private static Attribute resolveOptionalAttribute(String fieldName) {
        try {
            Field f = Attribute.class.getField(fieldName);
            Object val = f.get(null);
            return (val instanceof Attribute attr) ? attr : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Localization helpers
    // ─────────────────────────────────────────────────────────────────────

    private boolean isRu(CommandSender viewer) {
        return plugin.getMessageService() != null && plugin.getMessageService().isRussian(viewer);
    }

    private String tr(CommandSender viewer, String en, String ru) {
        return isRu(viewer) ? ru : en;
    }

    private String trWorld(String en, String ru) {
        return isRu(null) ? ru : en;
    }

    private String stationName() {
        return plugin.getStationName();
    }

    private String landmarkTitle(CommandSender viewer, RocketDataStore.OrbitLandmark lm) {
        return plugin.getMessageService().raw(viewer, "frontier.landmarks." + lm.id());
    }

    private String landmarkDescription(CommandSender viewer, RocketDataStore.OrbitLandmark lm) {
        String st = stationName();
        return switch (lm) {
            case STATION -> tr(viewer,
                    "Three-deck orbital command hub '" + st + "' with Drop Pods, Astro-Forge, and Helios Reactor.",
                    "Трёхпалубный орбитальный хаб «" + st + "» со спускаемыми капсулами, Астро-кузней и реактором «Гелиос».");
            case GEODE -> tr(viewer,
                    "Hollow crystal asteroid housing three harmonic resonators and a high-yield Resonance Core.",
                    "Полый кристальный мега-астероид с тремя резонаторами и богатым Резонансным Ядром.");
            case CRATER7_DRILL -> tr(viewer,
                    "Automated industrial crater quarry equipped with a high-energy orbital plasma drill.",
                    "Промышленный кратерный карьер с плазменным орбитальным буром и лунным ровером.");
            case KRYOS_COMET -> tr(viewer,
                    "Glacial comet with glowing ice tunnels, telemetry black boxes, Cryo Beacon, and Pioneer-1 probe.",
                    "Ледяная комета со сквозным туннелем, чёрными ящиками, Крио-маяком и зондом «Пионер-1».");
            case VOID_ANOMALY -> tr(viewer,
                    "Fractured obsidian cluster suspending a spinning gravitational singularity core.",
                    "Расколотый обсидиановый кластер вокруг вращающегося ядра гравитационной аномалии.");
            case APOLLO_RANGE -> tr(viewer,
                    "10-ring zero-G EVA proving course ending at the Apollo finish arch and live Top-5 leaderboard.",
                    "Десятикольцевая трасса пилотажа EVA с золотой финишной аркой и рейтингом Топ-5.");
            case EDEN_BIODOME -> tr(viewer,
                    "Pressurized 1.0g orbital greenhouse sheltering a cherry Tree of Life and cascading waterfall.",
                    "Герметичный орбитальный сад с 1g-гравитацией, вишнёвым Древом Жизни и водопадом.");
            case ZARYA_CRUISER -> tr(viewer,
                    "Split 44-block starship hull with two emergency power breakers and the Captain's Vault.",
                    "Расколотый звездолёт длиной 44 блока с двумя рубильниками питания и сейфом Капитана.");
            case ECHO_MONOLITH -> tr(viewer,
                    "Floating obsidian temple with four harmonic obelisks guarding a spinning ancient monolith.",
                    "Парящий храм с четырьмя цветными обелисками вокруг вращающегося Древнего Монолита.");
            case MIRROR_OBSERVATORY -> tr(viewer,
                    "Open-dome orbital observatory with a 15-block telescope aimed straight at the Ringed Giant.",
                    "Астрономический купол с 15-блочным телескопом, наведённым на Кольцевого Гиганта.");
            case SATURN_VISTA -> tr(viewer,
                    "Colossal golden ringed gas giant with Cassini division dominating the northern skyline.",
                    "Колоссальный золотой газовый гигант с кольцами и щелью Кассини на северном горизонте.");
        };
    }

    private String echoObeliskName(CommandSender viewer, int idx) {
        return switch (idx) {
            case 0 -> tr(viewer, "Gold Obelisk", "Золотой обелиск");
            case 1 -> tr(viewer, "Cyan Obelisk", "Циановый обелиск");
            case 2 -> tr(viewer, "Emerald Obelisk", "Изумрудный обелиск");
            default -> tr(viewer, "Amethyst Obelisk", "Аметистовый обелиск");
        };
    }

    private String catapultLabel(CommandSender viewer, OrbitalSectorBuilder.CatapultSpec cat) {
        String st = stationName();
        if (cat.targetsStation()) {
            return tr(viewer, st + " Station", "Станция «" + st + "»");
        }
        return switch (cat.id()) {
            case "cat_st_crater7", "cat_mirror_crater7" -> tr(viewer, "Crater-7 Drill", "Буровая «Кратер-7»");
            case "cat_st_kryos", "cat_echo_kryos" -> tr(viewer, "Kryos Comet", "Комета «Криос»");
            case "cat_st_anomaly" -> tr(viewer, "Void Anomaly", "Осколок Пустоты");
            case "cat_st_eden" -> tr(viewer, "Eden-9 Biodome", "Био-Купол «Эдем-9»");
            case "cat_st_zarya" -> tr(viewer, "Zarya Cruiser", "Крейсер «Заря»");
            case "cat_crater7_mirror" -> tr(viewer, "Mirror Observatory", "Обсерватория «Зеркало»");
            case "cat_kryos_echo" -> tr(viewer, "Echo Monolith", "Монолит «Эхо»");
            case "cat_frontier_east" -> tr(viewer, "Outer Frontier · East", "Внешний Пояс · Восток");
            case "cat_frontier_west" -> tr(viewer, "Outer Frontier · West", "Внешний Пояс · Запад");
            case "cat_frontier_south" -> tr(viewer, "Outer Frontier · South", "Внешний Пояс · Юг");
            case "cat_frontier_north" -> tr(viewer, "Outer Frontier · North", "Внешний Пояс · Север");
            default -> cat.label().replace("{station}", st);
        };
    }

    private String poiLabel(CommandSender viewer, OrbitalSectorBuilder.PoiNodeSpec node) {
        return switch (node.id()) {
            case "geode_res_1" -> tr(viewer, "Resonator I · Note C", "Резонатор I · Нота До");
            case "geode_res_2" -> tr(viewer, "Resonator II · Note E", "Резонатор II · Нота Ми");
            case "geode_res_3" -> tr(viewer, "Resonator III · Note G", "Резонатор III · Нота Соль");
            case "kryos_box_1" -> tr(viewer, "Black Box #1 · Entry Telemetry", "Чёрный ящик №1 · Телеметрия входа");
            case "kryos_box_2" -> tr(viewer, "Black Box #2 · Crystal Grotto", "Чёрный ящик №2 · Кристальный грот");
            case "kryos_box_3" -> tr(viewer, "Black Box #3 · Southern Rift", "Чёрный ящик №3 · Южный разлом");
            case "echo_obelisk_gold" -> tr(viewer, "Gold Obelisk · Note C", "Золотой обелиск · Нота До");
            case "echo_obelisk_cyan" -> tr(viewer, "Cyan Obelisk · Note E", "Циановый обелиск · Нота Ми");
            case "echo_obelisk_emerald" -> tr(viewer, "Emerald Obelisk · Note G", "Изумрудный обелиск · Нота Соль");
            case "echo_obelisk_amethyst" -> tr(viewer, "Amethyst Obelisk · Note B", "Аметистовый обелиск · Нота Си");
            default -> node.label();
        };
    }

    private String formatDuration(CommandSender viewer, long millis) {
        long totalSec = Math.max(1L, (millis + 999L) / 1000L);
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        if (isRu(viewer)) {
            if (min > 0L) {
                return sec > 0L ? (min + " мин. " + sec + " сек.") : (min + " мин.");
            }
            return sec + " сек.";
        }
        if (min > 0L) {
            return sec > 0L ? (min + "m " + sec + "s") : (min + "m");
        }
        return sec + "s";
    }

    private static String formatRaceTime(long millis) {
        long clamped = Math.max(0L, millis);
        long totalSec = clamped / 1000L;
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        long hundredths = (clamped % 1000L) / 10L;
        if (min > 0L) {
            return String.format(Locale.US, "%d:%02d.%02d", min, sec, hundredths);
        }
        return String.format(Locale.US, "%d.%02ds", sec, hundredths);
    }

    private static String pluralShardsRu(int count) {
        int mod100 = Math.abs(count) % 100;
        int mod10 = mod100 % 10;
        if (mod100 >= 11 && mod100 <= 19) {
            return "осколков";
        }
        if (mod10 == 1) {
            return "осколок";
        }
        if (mod10 >= 2 && mod10 <= 4) {
            return "осколка";
        }
        return "осколков";
    }

    private static void giveOrDropItem(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir()) {
            return;
        }
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack);
        if (!leftover.isEmpty()) {
            for (ItemStack extra : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────────────

    public void start() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            stripSpaceModifiers(online, true);
        }

        World preloaded = getOrbitWorld();
        if (preloaded != null) {
            suppressEnderDragonFight(preloaded);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!plugin.isEnabled()) {
                return;
            }
            ensureOrbitWorldReady();
        }, 20L);

        // 5-tick EVA gravity, RCS, race timer, and safety tether monitor
        this.evaMonitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOrbitEnvironment, 5L, 5L);

        // 2-tick live orbital animation, race rings, catapults, drill, biodome, evac beacons & meteors
        this.visualAnimTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOrbitVisualsAndCourse, 10L, 2L);
    }

    public void shutdown() {
        if (evaMonitorTask != null) {
            evaMonitorTask.cancel();
            evaMonitorTask = null;
        }
        if (visualAnimTask != null) {
            visualAnimTask.cancel();
            visualAnimTask = null;
        }
        sectorBuilder.cancelBuild();

        clearOrbitVisuals();
        activeShootingStars.clear();
        World orbitWorld = getOrbitWorld();
        if (orbitWorld != null) {
            purgeOrbitTaggedEntities(orbitWorld);
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            stripSpaceModifiers(online, true);
        }
        zeroGravityPlayers.clear();
        lastGravityZone.clear();
        lastRcsImpulseMs.clear();
        lastInteractMs.clear();
        lastScannerPulseMs.clear();
        lastPassivePingMs.clear();
        lastEvacBeaconMs.clear();
        suppressTelemetryUntilMs.clear();
        boostRingCooldowns.clear();
        catapultCooldowns.clear();
        activeRaces.clear();
        geodePuzzleStates.clear();
        kryosCollectedBoxes.clear();
        zaryaPowerStates.clear();
        echoPuzzleStates.clear();
        clearActiveEvacBeacons();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Space Orbit World Initialization (Zero Hard Dependencies)
    // ─────────────────────────────────────────────────────────────────────

    public World getOrbitWorld() {
        return Bukkit.getWorld(plugin.getOrbitWorldName());
    }

    public boolean isInOrbitWorld(Player player) {
        return player != null && isInOrbitWorld(player.getWorld());
    }

    public boolean isInOrbitWorld(World world) {
        return world != null && plugin.getOrbitWorldName().equalsIgnoreCase(world.getName());
    }

    public World ensureOrbitWorldReady() {
        String worldName = plugin.getOrbitWorldName();
        World existingBefore = Bukkit.getWorld(worldName);

        World world = plugin.getWorldBridgeAdapter().loadOrCreateSpaceWorld(
                worldName,
                plugin.getMainSurvivalWorldName(),
                FRONTIER_GENERATOR_ID,
                plugin.getFrontierChunkGenerator(),
                SpaceFrontierChunkGenerator.VOID_BIOME_PROVIDER,
                () -> prepareMigrationFromWrongEnvironment(existingBefore)
        );
        if (world == null) {
            plugin.getLogger().severe("[SpaceOrbit] Failed to load or create space world '" + worldName + "'!");
            return null;
        }

        plugin.getWorldBridgeAdapter().configureSpaceWorldProperties(
                world, getDockingSpawnLocation(world), FRONTIER_GENERATOR_ID);
        suppressEnderDragonFight(world);
        applyOrbitWorldRuntimeSettings(world);
        plugin.getRegionProtectionAdapter().applyOrbitWorldFlags(
                plugin, world, OrbitalSectorBuilder.HUB_PROTECT_RADIUS);

        int builtVersion = plugin.getDataStore().getOrbitBuildVersion();
        boolean needsBuild = builtVersion < OrbitalSectorBuilder.ORBIT_BUILD_VERSION || isStationMissing(world);

        if (needsBuild) {
            final World targetWorld = world;
            final boolean clearUpgrade = builtVersion > 0 && builtVersion < OrbitalSectorBuilder.ORBIT_BUILD_VERSION;
            if (!sectorBuilder.isBuilding()) {
                clearOrbitVisuals();
                purgeOrbitTaggedEntities(targetWorld);
                sectorBuilder.buildSector(targetWorld, clearUpgrade, () -> {
                    plugin.getDataStore().setOrbitBuildVersion(OrbitalSectorBuilder.ORBIT_BUILD_VERSION);
                    plugin.getDataStore().saveStateSync();
                    respawnAllOrbitVisuals(targetWorld);
                });
            }
        } else if (dropPodVisuals.isEmpty() && dockingConsoleDisplay == null) {
            respawnAllOrbitVisuals(world);
        }

        return world;
    }

    private void prepareMigrationFromWrongEnvironment(World oldWorld) {
        if (oldWorld == null) {
            return;
        }
        plugin.getLogger().info("[SpaceOrbit] Migrating world '" + oldWorld.getName() + "' from "
                + oldWorld.getEnvironment() + " to THE_END (starry void sky without sun/clouds)...");
        World safeEarth = findMainSurfaceWorld();
        for (Player p : new ArrayList<>(oldWorld.getPlayers())) {
            if (p != null && p.isOnline() && safeEarth != null) {
                stripSpaceModifiers(p, true);
                plugin.allowOrbitExit(p.getUniqueId(), 15_000L);
                p.teleport(safeEarth.getSpawnLocation());
            }
        }
        clearOrbitVisuals();
        purgeOrbitTaggedEntities(oldWorld);
    }

    private World findMainSurfaceWorld() {
        World main = Bukkit.getWorld(plugin.getMainSurvivalWorldName());
        if (main != null && !isInOrbitWorld(main)) {
            return main;
        }
        for (World w : Bukkit.getWorlds()) {
            if (!isInOrbitWorld(w) && w.getEnvironment() == World.Environment.NORMAL) {
                return w;
            }
        }
        return null;
    }

    /**
     * Suppresses vanilla {@code EnderDragonFight} in the {@code THE_END} orbital dimension so no dragon,
     * boss bar, exit bedrock portal, end gateway, or obsidian pillars can ever spawn.
     */
    private void suppressEnderDragonFight(World world) {
        if (world == null || world.getEnvironment() != World.Environment.THE_END) {
            return;
        }
        try {
            DragonBattle battle = world.getEnderDragonBattle();
            if (battle != null) {
                if (battle.getBossBar() != null) {
                    battle.getBossBar().setVisible(false);
                    battle.getBossBar().removeAll();
                }
                EnderDragon dragon = battle.getEnderDragon();
                if (dragon != null && dragon.isValid()) {
                    RocketModelRig.safeRemoveEntity(dragon);
                }
            }
        } catch (Throwable ignored) {
        }

        try {
            Object serverLevel = world.getClass().getMethod("getHandle").invoke(world);
            if (serverLevel != null) {
                Method getFight = serverLevel.getClass().getMethod("getDragonFight");
                Object fight = getFight.invoke(serverLevel);
                if (fight != null) {
                    setBooleanFieldSafe(fight, "dragonKilled", true);
                    setBooleanFieldSafe(fight, "hasPreviouslyKilledDragon", true);
                    setBooleanFieldSafe(fight, "needsStateScanning", false);
                    try {
                        Field bossField = fight.getClass().getField("dragonEvent");
                        Object bossEvent = bossField.get(fight);
                        if (bossEvent != null) {
                            bossEvent.getClass().getMethod("setVisible", boolean.class).invoke(bossEvent, false);
                            bossEvent.getClass().getMethod("removeAllPlayers").invoke(bossEvent);
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        fight.getClass().getMethod("setDirty").invoke(fight);
                    } catch (Throwable ignored) {
                    }
                    Class<?> fightClass = getFight.getReturnType();
                    Method setFight = serverLevel.getClass().getMethod("setDragonFight", fightClass);
                    setFight.invoke(serverLevel, new Object[]{null});
                }
            }
        } catch (Throwable ex) {
            plugin.getLogger().fine("[SpaceOrbit] Could not clear NMS EnderDragonFight for "
                    + world.getName() + ": " + ex.getMessage());
        }

        for (Entity e : world.getEntities()) {
            EntityType et = e.getType();
            if (et == EntityType.ENDER_DRAGON || et == EntityType.END_CRYSTAL
                    || et == EntityType.ENDERMAN || et == EntityType.ENDERMITE || et == EntityType.SHULKER) {
                RocketModelRig.safeRemoveEntity(e);
            }
        }
    }

    private static void setBooleanFieldSafe(Object target, String fieldName, boolean value) {
        try {
            Field f = target.getClass().getDeclaredField(fieldName);
            f.setAccessible(true);
            f.setBoolean(target, value);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWorldLoad(WorldLoadEvent event) {
        if (isInOrbitWorld(event.getWorld())) {
            suppressEnderDragonFight(event.getWorld());
        }
    }

    private void applyOrbitWorldRuntimeSettings(World world) {
        suppressEnderDragonFight(world);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setFullTime(PERPETUAL_NEW_MOON_MIDNIGHT);
        world.setStorm(false);
        world.setThundering(false);
        world.setSpawnLocation(getDockingSpawnLocation(world));

        try {
            if (world.getViewDistance() < ORBIT_VIEW_DISTANCE) {
                world.setViewDistance(ORBIT_VIEW_DISTANCE);
            }
            if (world.getSendViewDistance() < ORBIT_SEND_VIEW_DISTANCE) {
                world.setSendViewDistance(ORBIT_SEND_VIEW_DISTANCE);
            }
            if (world.getSimulationDistance() > ORBIT_SIMULATION_DISTANCE) {
                world.setSimulationDistance(ORBIT_SIMULATION_DISTANCE);
            }
        } catch (Throwable ignored) {
        }

        try {
            double borderSize = Math.max(ORBIT_WORLD_BORDER_SIZE, plugin.getFrontierRadius() * 2.0);
            WorldBorder border = world.getWorldBorder();
            border.setCenter(0.5, 0.5);
            border.setSize(borderSize);
        } catch (Throwable ignored) {
        }

        CompatGameRules.applySpaceOrbitGameRules(world, plugin.getLogger());
    }

    private static boolean isStationMissing(World world) {
        Chunk centerChunk = world.getChunkAt(0, 0);
        if (!centerChunk.isLoaded()) {
            centerChunk.load(true);
        }
        return world.getBlockAt(OrbitalSectorBuilder.STATION_X, OrbitalSectorBuilder.STATION_Y - 1, OrbitalSectorBuilder.STATION_Z)
                .getType()
                .isAir();
    }

    private static Location getDockingSpawnLocation(World world) {
        return new Location(
                world,
                OrbitalSectorBuilder.DOCKING_SPAWN_X,
                OrbitalSectorBuilder.DOCKING_SPAWN_Y,
                OrbitalSectorBuilder.DOCKING_SPAWN_Z,
                OrbitalSectorBuilder.DOCKING_SPAWN_YAW,
                0.0f
        );
    }

    private static Location getAirlockReturnLocation(World world) {
        return new Location(
                world,
                OrbitalSectorBuilder.AIRLOCK_RETURN_X,
                OrbitalSectorBuilder.AIRLOCK_RETURN_Y,
                OrbitalSectorBuilder.AIRLOCK_RETURN_Z,
                OrbitalSectorBuilder.AIRLOCK_RETURN_YAW,
                0.0f
        );
    }

    private static void ensureTemporaryDockingPadFloor(World world) {
        Chunk ch = world.getChunkAt(0, 1);
        if (!ch.isLoaded()) {
            ch.load(true);
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = 15; z <= 17; z++) {
                if (world.getBlockAt(x, 139, z).getType().isAir()) {
                    world.getBlockAt(x, 139, z).setType(
                            (x == 0 && z == 16) ? Material.GOLD_BLOCK : Material.POLISHED_DEEPSLATE,
                            false
                    );
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Crew Arrival, Transfers & Admin Operations (Fires OrbitTransferEvent)
    // ─────────────────────────────────────────────────────────────────────

    public void arriveFromLaunch(List<Player> crew, Location launchOrigin) {
        if (crew == null || crew.isEmpty()) {
            return;
        }
        World orbitWorld = ensureOrbitWorldReady();
        if (orbitWorld == null) {
            for (Player member : crew) {
                if (member != null && member.isOnline()) {
                    stripSpaceModifiers(member, true);
                    member.sendMessage(Component.text(tr(member,
                            "✖ Failed to open the orbital sector. Contact a server administrator.",
                            "✖ Не удалось открыть орбитальный сектор. Обратитесь к администрации."), ChatUi.CORAL));
                }
            }
            return;
        }

        if (sectorBuilder.isBuilding() || isStationMissing(orbitWorld)) {
            ensureTemporaryDockingPadFloor(orbitWorld);
        } else {
            Chunk ch0 = orbitWorld.getChunkAt(0, 0);
            Chunk ch1 = orbitWorld.getChunkAt(0, 1);
            if (!ch0.isLoaded()) ch0.load(true);
            if (!ch1.isLoaded()) ch1.load(true);
        }

        Location baseSpawn = getDockingSpawnLocation(orbitWorld);
        boolean saveOrigin = launchOrigin != null && launchOrigin.getWorld() != null && !isInOrbitWorld(launchOrigin.getWorld());
        String st = stationName();
        String returnPrice = plugin.formatCurrency(plugin.getOrbitTransferReturnCost());
        String toOrbitPrice = plugin.formatCurrency(plugin.getOrbitTransferToCost());

        int idx = 0;
        for (Player member : crew) {
            if (member == null || !member.isOnline()) {
                continue;
            }
            Location slot = baseSpawn.clone();
            if (crew.size() > 1) {
                double angle = (2.0 * Math.PI * idx) / crew.size();
                slot.add(Math.cos(angle) * 0.9, 0.0, Math.sin(angle) * 0.9);
            }

            OrbitTransferEvent transferEvent = new OrbitTransferEvent(
                    member,
                    OrbitTransferEvent.Direction.TO_ORBIT,
                    OrbitTransferEvent.TransferMethod.SPACECRAFT,
                    slot,
                    0.0
            );
            Bukkit.getPluginManager().callEvent(transferEvent);
            if (transferEvent.isCancelled()) {
                idx++;
                continue;
            }
            Location finalDest = transferEvent.getDestination() != null ? transferEvent.getDestination() : slot;

            if (member.isInsideVehicle()) {
                member.leaveVehicle();
            }
            if (saveOrigin) {
                plugin.getDataStore().setOrbitOrigin(member.getUniqueId(), launchOrigin);
            }
            plugin.getDataStore().incrementOrbitVisits(member.getUniqueId());

            stripSpaceModifiers(member, true);
            activeRaces.remove(member.getUniqueId());
            member.setFallDistance(0.0f);
            member.setVelocity(new Vector(0.0, 0.0, 0.0));

            plugin.allowOrbitEntry(member.getUniqueId(), 5_000L);
            member.teleport(finalDest);
            member.showTitle(Title.title(
                    Component.text(tr(member, "✦ Orbital Station ✦", "✦ Орбитальная станция ✦"), ChatUi.GOLD),
                    Component.text(tr(member, "Welcome aboard " + st, "Добро пожаловать на борт «" + st + "»"), ChatUi.SAND),
                    Title.Times.times(Duration.ofMillis(400), Duration.ofMillis(3200), Duration.ofMillis(900))
            ));
            plugin.getSoundUtil().playDocking(member);

            boolean firstOrbitKit = plugin.getDataStore().claimFirstOrbitKit(member.getUniqueId());
            if (firstOrbitKit) {
                giveOrDropItem(member, plugin.getItemCatalog().createEvacBeacon(1));
                giveOrDropItem(member, plugin.getItemCatalog().createAstroScanner());
                member.playSound(finalDest, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.35f);
                member.sendMessage(ChatUi.header("✦",
                        tr(member, st + " Orbital Station", "Орбитальная станция «" + st + "»"),
                        tr(member, "First Orbital Arrival", "Первый выход на орбиту")));
                member.sendMessage(ChatUi.rail(
                        tr(member, "Starter Kit", "Стартовый набор"),
                        tr(member, "Evac Landing Beacon & Astro Scanner", "Посадочный маяк эвакуации и Космический сканер"),
                        ChatUi.MINT));
                member.sendMessage(ChatUi.rail(
                        tr(member, "Free Return", "Бесплатный возврат"),
                        tr(member, "Drop Pods in the (-Z) bay or an Evac Beacon on any frontier moon",
                                "капсулы в отсеке (-Z) станции или Маяк на любой луне"),
                        ChatUi.GOLD));
                member.sendMessage(ChatUi.rail(
                        tr(member, "Express Exit", "Быстрый выход"),
                        tr(member, "/orbit return (" + returnPrice + ")", "/orbit return (" + returnPrice + ")"),
                        ChatUi.CYAN));
                member.sendMessage(ChatUi.rail(
                        tr(member, "Frontier Bases", "База в космосе"),
                        tr(member, "Beyond 385 blocks, mine & build freely (express entry · " + toOrbitPrice + ")",
                                "за 385 бл. можно добывать и строить (трансфер · " + toOrbitPrice + ")"),
                        ChatUi.SAND));
            } else {
                member.sendMessage(ChatUi.header("✦",
                        tr(member, st + " Orbital Station", "Орбитальная станция «" + st + "»"),
                        tr(member, "Docking Complete", "Стыковка завершена")));
                member.sendMessage(ChatUi.rail(
                        tr(member, "Return Home", "Возврат домой"),
                        tr(member, "Free from the Drop Pod bay (-Z) or Evac Beacon · /orbit return (" + returnPrice + ")",
                                "бесплатно из отсека капсул (-Z) или Маяком на луне · /orbit return (" + returnPrice + ")"),
                        ChatUi.GOLD));
            }
            idx++;
        }

        for (int i = 0; i < 24; i++) {
            double angle = (2.0 * Math.PI * i) / 24.0;
            Location ringPos = baseSpawn.clone().add(Math.cos(angle) * 2.4, 0.35, Math.sin(angle) * 2.4);
            orbitWorld.spawnParticle(Particle.END_ROD, ringPos, 1, 0.05, 0.15, 0.05, 0.02);
            if ((i & 1) == 0) {
                orbitWorld.spawnParticle(Particle.CLOUD, ringPos, 1, 0.12, 0.05, 0.12, 0.01);
            }
        }

        ensureOrbitVisualsAlive(orbitWorld);
        updateDockingConsoleText(orbitWorld);
        plugin.getDataStore().saveIfDirtySync();
    }

    public void teleportToOrbitExpress(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        World orbitWorld = ensureOrbitWorldReady();
        if (orbitWorld == null) {
            player.sendMessage(Component.text(tr(player,
                    "✖ The orbital sector is currently unavailable. Try again later.",
                    "✖ Орбитальный сектор сейчас недоступен. Попробуйте позже."), ChatUi.CORAL));
            return;
        }
        if (sectorBuilder.isBuilding() || isStationMissing(orbitWorld)) {
            ensureTemporaryDockingPadFloor(orbitWorld);
        } else {
            Chunk ch0 = orbitWorld.getChunkAt(0, 0);
            Chunk ch1 = orbitWorld.getChunkAt(0, 1);
            if (!ch0.isLoaded()) ch0.load(true);
            if (!ch1.isLoaded()) ch1.load(true);
        }

        Location dock = getDockingSpawnLocation(orbitWorld);
        OrbitTransferEvent transferEvent = new OrbitTransferEvent(
                player,
                OrbitTransferEvent.Direction.TO_ORBIT,
                OrbitTransferEvent.TransferMethod.EXPRESS,
                dock,
                plugin.getOrbitTransferToCost()
        );
        Bukkit.getPluginManager().callEvent(transferEvent);
        if (transferEvent.isCancelled()) {
            return;
        }
        Location finalDest = transferEvent.getDestination() != null ? transferEvent.getDestination() : dock;

        if (!isInOrbitWorld(player) && player.getLocation().getWorld() != null) {
            plugin.getDataStore().setOrbitOrigin(player.getUniqueId(), player.getLocation());
        }
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        stripSpaceModifiers(player, true);
        activeRaces.remove(player.getUniqueId());
        lastGravityZone.remove(player.getUniqueId());
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));

        plugin.allowOrbitEntry(player.getUniqueId(), 5_000L);
        player.teleport(finalDest);
        plugin.getSoundUtil().playDocking(player);
        orbitWorld.spawnParticle(Particle.END_ROD, finalDest.clone().add(0.0, 1.0, 0.0), 26, 0.9, 0.8, 0.9, 0.05);

        String st = stationName();
        player.showTitle(Title.title(
                Component.text(tr(player, "✦ Orbital Station ✦", "✦ Орбитальная станция ✦"), ChatUi.GOLD),
                Component.text(tr(player, "Express docking at " + st, "Экспресс-стыковка с «" + st + "»"), ChatUi.CYAN),
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2400), Duration.ofMillis(700))
        ));
        ensureOrbitVisualsAlive(orbitWorld);
        updateDockingConsoleText(orbitWorld);
        plugin.getDataStore().saveIfDirtySync();
    }

    public void teleportToOrbitLocation(Player player, Location targetLoc) {
        if (player == null || !player.isOnline()) {
            return;
        }
        World orbitWorld = ensureOrbitWorldReady();
        if (orbitWorld == null) {
            player.sendMessage(Component.text(tr(player,
                    "✖ The orbital sector is currently unavailable. Try again later.",
                    "✖ Орбитальный сектор сейчас недоступен. Попробуйте позже."), ChatUi.CORAL));
            return;
        }

        Location dest;
        if (targetLoc != null && targetLoc.getWorld() != null && isInOrbitWorld(targetLoc.getWorld())) {
            dest = targetLoc.clone();
            dest.setWorld(orbitWorld);
            double minSafeY = Math.max(VOID_FLOOR_RESCUE_Y + 2.0, orbitWorld.getMinHeight() + 2.0);
            double maxSafeY = orbitWorld.getMaxHeight() - 2.0;
            if (dest.getY() < minSafeY) {
                dest.setY(minSafeY);
            } else if (dest.getY() > maxSafeY) {
                dest.setY(maxSafeY);
            }
        } else {
            dest = getDockingSpawnLocation(orbitWorld);
        }

        OrbitTransferEvent transferEvent = new OrbitTransferEvent(
                player,
                OrbitTransferEvent.Direction.TO_ORBIT,
                OrbitTransferEvent.TransferMethod.EXPRESS,
                dest,
                plugin.getOrbitTransferToCost()
        );
        Bukkit.getPluginManager().callEvent(transferEvent);
        if (transferEvent.isCancelled()) {
            return;
        }
        Location finalDest = transferEvent.getDestination() != null ? transferEvent.getDestination() : dest;

        if (Math.hypot(finalDest.getX(), finalDest.getZ()) <= 32.0 && (sectorBuilder.isBuilding() || isStationMissing(orbitWorld))) {
            ensureTemporaryDockingPadFloor(orbitWorld);
        } else {
            Chunk ch = orbitWorld.getChunkAt(finalDest.getBlockX() >> 4, finalDest.getBlockZ() >> 4);
            if (!ch.isLoaded()) {
                ch.load(true);
            }
        }

        UUID pid = player.getUniqueId();
        if (!isInOrbitWorld(player) && player.getLocation().getWorld() != null) {
            plugin.getDataStore().setOrbitOrigin(pid, player.getLocation());
        }
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        stripSpaceModifiers(player, true);
        zeroGravityPlayers.remove(pid);
        activeRaces.remove(pid);
        lastGravityZone.remove(pid);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));

        plugin.allowOrbitEntry(pid, 5_000L);
        player.teleport(finalDest);

        String zone = getGravityZone(finalDest);
        lastGravityZone.put(pid, zone);
        if (GRAVITY_LUNAR.equals(zone)) {
            applyLunarGravityModifiers(player);
        } else if (GRAVITY_ZERO_G.equals(zone)) {
            applyZeroGravityModifiers(player);
            zeroGravityPlayers.add(pid);
        }

        plugin.getSoundUtil().playDocking(player);
        orbitWorld.spawnParticle(Particle.END_ROD, finalDest.clone().add(0.0, 1.0, 0.0), 24, 0.75, 0.8, 0.75, 0.04);

        String sector = getSectorName(finalDest, player);
        player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                .append(Component.text(tr(player, "Orbital transfer complete · ", "Орбитальный трансфер завершён · "), ChatUi.SAND))
                .append(Component.text(sector, ChatUi.GOLD))
                .append(Component.text(" (" + finalDest.getBlockX() + ", " + finalDest.getBlockY() + ", " + finalDest.getBlockZ() + ")", ChatUi.MUTED)));
        ensureOrbitVisualsAlive(orbitWorld);
        updateDockingConsoleText(orbitWorld);
        plugin.getDataStore().saveIfDirtySync();
    }

    public void teleportReturnExpress(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Location savedOrigin = plugin.getDataStore().getOrbitOrigin(player.getUniqueId());
        World targetWorld = (savedOrigin != null && savedOrigin.getWorld() != null
                && !isInOrbitWorld(savedOrigin.getWorld())
                && savedOrigin.getWorld().getEnvironment() == World.Environment.NORMAL)
                ? savedOrigin.getWorld()
                : findMainSurfaceWorld();
        if (targetWorld == null) {
            player.sendMessage(Component.text(tr(player,
                    "✖ Surface return world is currently unavailable.",
                    "✖ Мир для возврата сейчас недоступен."), ChatUi.CORAL));
            return;
        }

        Location dest;
        if (savedOrigin != null && targetWorld.equals(savedOrigin.getWorld())) {
            Chunk ch = targetWorld.getChunkAt(savedOrigin.getBlockX() >> 4, savedOrigin.getBlockZ() >> 4);
            if (!ch.isLoaded()) ch.load(true);
            int safeY = Math.max(savedOrigin.getBlockY(), targetWorld.getHighestBlockYAt(savedOrigin.getBlockX(), savedOrigin.getBlockZ()) + 1);
            dest = new Location(targetWorld, savedOrigin.getBlockX() + 0.5, safeY, savedOrigin.getBlockZ() + 0.5, savedOrigin.getYaw(), 0.0f);
        } else {
            dest = targetWorld.getSpawnLocation().clone();
            Chunk ch = targetWorld.getChunkAt(dest.getBlockX() >> 4, dest.getBlockZ() >> 4);
            if (!ch.isLoaded()) ch.load(true);
        }

        OrbitTransferEvent transferEvent = new OrbitTransferEvent(
                player,
                OrbitTransferEvent.Direction.TO_SURFACE,
                OrbitTransferEvent.TransferMethod.EXPRESS,
                dest,
                plugin.getOrbitTransferReturnCost()
        );
        Bukkit.getPluginManager().callEvent(transferEvent);
        if (transferEvent.isCancelled()) {
            return;
        }
        Location finalDest = transferEvent.getDestination() != null ? transferEvent.getDestination() : dest;

        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        stripSpaceModifiers(player, true);
        UUID id = player.getUniqueId();
        zeroGravityPlayers.remove(id);
        lastGravityZone.remove(id);
        activeRaces.remove(id);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        plugin.allowOrbitExit(id, 15_000L);
        player.teleport(finalDest);
        player.playSound(finalDest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.25f);
        if (finalDest.getWorld() != null) {
            finalDest.getWorld().spawnParticle(Particle.END_ROD, finalDest.clone().add(0.0, 1.0, 0.0), 22, 0.6, 0.7, 0.6, 0.04);
        }
        player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                .append(Component.text(tr(player,
                        "Express orbital return complete. Welcome back to the surface!",
                        "Экстренный орбитальный возврат завершён. Добро пожаловать на Землю!"), ChatUi.SAND)));
    }

    public void teleportAdminToStation(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        World orbitWorld = ensureOrbitWorldReady();
        if (orbitWorld == null) {
            player.sendMessage(Component.text(tr(player,
                    "✖ Failed to load space world '" + plugin.getOrbitWorldName() + "'.",
                    "✖ Не удалось загрузить космический мир '" + plugin.getOrbitWorldName() + "'."), ChatUi.CORAL));
            return;
        }
        if (sectorBuilder.isBuilding() || isStationMissing(orbitWorld)) {
            ensureTemporaryDockingPadFloor(orbitWorld);
        }
        if (!isInOrbitWorld(player) && player.getLocation().getWorld() != null) {
            plugin.getDataStore().setOrbitOrigin(player.getUniqueId(), player.getLocation());
        }
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        stripSpaceModifiers(player, true);
        activeRaces.remove(player.getUniqueId());
        lastGravityZone.remove(player.getUniqueId());
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        plugin.allowOrbitEntry(player.getUniqueId(), 5_000L);
        player.teleport(getDockingSpawnLocation(orbitWorld));
        plugin.getSoundUtil().playDocking(player);
        ensureOrbitVisualsAlive(orbitWorld);
        updateDockingConsoleText(orbitWorld);
        player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                .append(Component.text(tr(player,
                        "Teleported to " + stationName() + " Orbital Station.",
                        "Вы перемещены на Орбитальную станцию «" + stationName() + "»."), ChatUi.SAND)));
    }

    public void rebuildOrbitalSector(CommandSender sender) {
        World orbitWorld = ensureOrbitWorldReady();
        if (orbitWorld == null) {
            if (sender != null) {
                sender.sendMessage(Component.text(tr(sender,
                        "✖ Failed to load world '" + plugin.getOrbitWorldName() + "'.",
                        "✖ Не удалось загрузить мир '" + plugin.getOrbitWorldName() + "'."), ChatUi.CORAL));
            }
            return;
        }
        if (sectorBuilder.isBuilding()) {
            if (sender != null) {
                sender.sendMessage(Component.text(tr(sender,
                        "⚠ Orbital sector rebuild is already in progress.",
                        "⚠ Перестройка орбитального сектора уже выполняется."), ChatUi.GOLD));
            }
            return;
        }

        clearOrbitVisuals();
        purgeOrbitTaggedEntities(orbitWorld);

        String st = stationName();
        if (sender != null) {
            sender.sendMessage(Component.text("▸ ", ChatUi.GOLD)
                    .append(Component.text(tr(sender,
                            "Started batched rebuild of '" + st + "' Orbital Hub v" + OrbitalSectorBuilder.ORBIT_BUILD_VERSION
                                    + " (station, Ringed Giant, 9 mega-landmarks, 60 asteroids, and Apollo course)...",
                            "Запущена пошаговая перестройка орбитального хаба «" + st + "» v"
                                    + OrbitalSectorBuilder.ORBIT_BUILD_VERSION
                                    + " (станция, Кольцевой Гигант, 9 мега-локаций, 60 астероидов и трасса «Аполлон»)..."), ChatUi.SAND)));
        }

        sectorBuilder.buildSector(orbitWorld, true, () -> {
            plugin.getDataStore().setOrbitBuildVersion(OrbitalSectorBuilder.ORBIT_BUILD_VERSION);
            plugin.getDataStore().saveStateSync();
            respawnAllOrbitVisuals(orbitWorld);
            if (sender != null) {
                sender.sendMessage(Component.text("✔ ", ChatUi.MINT)
                        .append(Component.text(tr(sender,
                                "Orbital Hub '" + st + "' v" + OrbitalSectorBuilder.ORBIT_BUILD_VERSION + " rebuilt and ready.",
                                "Орбитальный хаб «" + st + "» v" + OrbitalSectorBuilder.ORBIT_BUILD_VERSION
                                        + " полностью перестроен и готов к работе."), ChatUi.SAND)));
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    // Pressurized 1.0g Zones, 0.22g Lunar Wells, 0.0g Vacuum & Sector Names
    // ─────────────────────────────────────────────────────────────────────

    public boolean isInsideEdenBiodome(Location loc) {
        if (loc == null || loc.getWorld() == null || !isInOrbitWorld(loc.getWorld())) {
            return false;
        }
        double x = loc.getX();
        double y = loc.getY();
        double z = loc.getZ();
        if (y < 146.5 || y > 164.5) {
            return false;
        }
        if (x >= OrbitalSectorBuilder.EDEN_X - 2.9 && x <= OrbitalSectorBuilder.EDEN_X + 3.9
                && y <= 152.5
                && z >= OrbitalSectorBuilder.EDEN_Z + 13.5 && z <= OrbitalSectorBuilder.EDEN_Z + 23.8) {
            return true;
        }
        double dx = x - (OrbitalSectorBuilder.EDEN_X + 0.5);
        double dy = y - OrbitalSectorBuilder.EDEN_Y;
        double dz = z - (OrbitalSectorBuilder.EDEN_Z + 0.5);
        return dx * dx + dy * dy + dz * dz <= 15.65 * 15.65;
    }

    public boolean isInsidePressurizedZone(Location loc) {
        return isInsideStation(loc) || isInsideEdenBiodome(loc);
    }

    public boolean isInsideFrontier(Location loc) {
        if (loc == null || loc.getWorld() == null || !isInOrbitWorld(loc.getWorld())) {
            return false;
        }
        return Math.hypot(loc.getX() - 0.5, loc.getZ() - 0.5) >= SpaceFrontierField.HUB_SAFE_RADIUS;
    }

    public String getGravityZone(Location loc) {
        if (loc == null || loc.getWorld() == null || !isInOrbitWorld(loc.getWorld())) {
            return GRAVITY_NORMAL;
        }
        if (isInsidePressurizedZone(loc)) {
            return GRAVITY_NORMAL;
        }
        if (isInsideFrontier(loc)
                && SpaceFrontierField.findGravityWell(loc.getX(), loc.getY(), loc.getZ()) != null) {
            return GRAVITY_LUNAR;
        }
        return GRAVITY_ZERO_G;
    }

    public boolean isInsideStation(Location loc) {
        if (loc == null || loc.getWorld() == null || !isInOrbitWorld(loc.getWorld())) {
            return false;
        }
        double x = loc.getX();
        double y = loc.getY();
        double z = loc.getZ();

        // 1. Upper Command Bridge, foyer, and north glazed staircase
        if (y >= 145.0 && y <= 152.5 && x >= -6.2 && x <= 7.2 && z >= -22.2 && z <= -10.5) {
            return true;
        }
        if (y >= 145.0 && y <= 151.0 && x >= -15.2 && x <= -5.5 && z >= -13.2 && z <= -9.5) {
            return true;
        }
        if (y >= 139.0 && y <= 150.5 && x >= -15.2 && x <= -11.0 && z >= -10.0 && z <= -2.5) {
            return true;
        }

        // 2. Lower Helios Reactor hall, Astro-Forge, and south glazed staircase
        if (y >= 131.0 && y <= 137.8 && x >= -15.2 && x <= -5.5 && z >= -3.2 && z <= 15.2) {
            return true;
        }
        if (y >= 131.0 && y <= 145.0 && x >= -15.2 && x <= -11.0 && z >= 2.5 && z <= 12.2) {
            return true;
        }

        // 3. Main Deck (Y = 138..151)
        if (y < 137.5 || y > 151.0) {
            return false;
        }
        double dx = x - 0.5;
        double dz = z - 0.5;
        if (dx * dx + dz * dz <= 11.6 * 11.6) {
            return true;
        }
        if (x >= -6.2 && x <= 7.2 && z >= 9.5 && z <= 24.2 && y <= 146.0) {
            return true;
        }
        if (x >= -8.2 && x <= 9.2 && z >= -24.2 && z <= -8.8 && y <= 146.0) {
            return true;
        }
        if (x >= -15.2 && x <= -9.5 && z >= -3.2 && z <= 4.2 && y <= 145.0) {
            return true;
        }
        return x >= 9.5 && x <= 17.95 && z >= -3.2 && z <= 4.2 && y <= 145.0;
    }

    public String getSectorName(Location loc) {
        return getSectorName(loc, null);
    }

    public String getSectorName(Location loc, CommandSender viewer) {
        if (loc == null || loc.getWorld() == null || !isInOrbitWorld(loc.getWorld())) {
            return tr(viewer, "Surface", "Поверхность");
        }
        if (isInsideFrontier(loc)) {
            SpaceFrontierField.FrontierBiome biome = SpaceFrontierField.getBiome(loc.getX(), loc.getZ());
            if (biome != null) {
                return plugin.getMessageService().biomeName(viewer, biome);
            }
        }
        if (isInsideStation(loc)) {
            if (loc.getY() >= 145.0 && loc.getZ() <= -9.0) {
                return tr(viewer, "Command Bridge", "Командный мостик");
            }
            if (loc.getY() <= 137.9) {
                return tr(viewer, "Reactor Deck", "Зал реактора");
            }
            return tr(viewer, stationName() + " Station", "Станция «" + stationName() + "»");
        }

        if (isInsideEdenBiodome(loc)
                || isWithinSphere(loc, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Y + 4.0, OrbitalSectorBuilder.EDEN_Z + 0.5, 28.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.EDEN_BIODOME);
        }
        if (loc.getX() >= 186.0 && loc.getX() <= 246.0
                && loc.getY() >= 148.0 && loc.getY() <= 174.0
                && loc.getZ() >= -160.0 && loc.getZ() <= -130.0) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.ZARYA_CRUISER);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.ECHO_X + 0.5, OrbitalSectorBuilder.ECHO_Y + 4.0, OrbitalSectorBuilder.ECHO_Z + 0.5, 28.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.ECHO_MONOLITH);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.MIRROR_X + 0.5, OrbitalSectorBuilder.MIRROR_Y + 4.0, OrbitalSectorBuilder.MIRROR_Z + 0.5, 28.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.MIRROR_OBSERVATORY);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.GEODE_X + 0.5, OrbitalSectorBuilder.GEODE_Y, OrbitalSectorBuilder.GEODE_Z + 0.5, 26.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.GEODE);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.CRATER7_X + 0.5, OrbitalSectorBuilder.CRATER7_Y + 6.0, OrbitalSectorBuilder.CRATER7_Z + 0.5, 28.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.CRATER7_DRILL);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.KRYOS_X + 0.5, OrbitalSectorBuilder.KRYOS_Y + 4.0, OrbitalSectorBuilder.KRYOS_Z + 0.5, 30.0)
                || isWithinSphere(loc, OrbitalSectorBuilder.KRYOS_X - 24.0, OrbitalSectorBuilder.KRYOS_Y + 6.0, OrbitalSectorBuilder.KRYOS_Z + 24.0, 22.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.KRYOS_COMET);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.VOID_ANOMALY_X + 0.5, OrbitalSectorBuilder.VOID_ANOMALY_Y, OrbitalSectorBuilder.VOID_ANOMALY_Z + 0.5, 26.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.VOID_ANOMALY);
        }
        if (isWithinSphere(loc, OrbitalSectorBuilder.APOLLO_X + 0.5, OrbitalSectorBuilder.APOLLO_Y + 4.0, OrbitalSectorBuilder.APOLLO_Z + 0.5, 26.0)) {
            return landmarkTitle(viewer, RocketDataStore.OrbitLandmark.APOLLO_RANGE);
        }

        double horizDist = Math.hypot(loc.getX() - 0.5, loc.getZ() - 0.5);
        if (horizDist >= 42.0 && horizDist <= 330.0) {
            return tr(viewer, "Asteroid Belt", "Пояс астероидов");
        }
        return tr(viewer, "Open Space", "Открытый космос");
    }

    private static boolean isWithinSphere(Location loc, double cx, double cy, double cz, double radius) {
        double dx = loc.getX() - cx;
        double dy = loc.getY() - cy;
        double dz = loc.getZ() - cz;
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    public boolean isZeroGravity(UUID playerId) {
        return playerId != null && zeroGravityPlayers.contains(playerId);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3-Mode Physics (1.0g / 0.22g / 0.0g), Deep-Vacuum Cruise, Comet Streams
    // ─────────────────────────────────────────────────────────────────────

    private void tickOrbitEnvironment() {
        World orbitWorld = getOrbitWorld();
        if (orbitWorld == null) {
            return;
        }
        List<Player> players = orbitWorld.getPlayers();
        if (players.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        boolean telemetryTick = ((animStep & 3) == 0);
        double maxBorderRadius = Math.max(FRONTIER_BORDER_RESCUE_RADIUS, plugin.getFrontierRadius() - 50.0);

        for (Player player : players) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            UUID uuid = player.getUniqueId();
            Location loc = player.getLocation();

            if (loc.getY() < VOID_FLOOR_RESCUE_Y) {
                rescueFromVoidFloor(player, orbitWorld);
                continue;
            }
            double radialDist = Math.hypot(loc.getX() - 0.5, loc.getZ() - 0.5);
            if (radialDist > maxBorderRadius) {
                nudgeInsideFrontierBorder(player, loc, radialDist, maxBorderRadius);
                continue;
            }

            boolean insideStation = isInsideStation(loc);
            boolean insideEden = !insideStation && isInsideEdenBiodome(loc);
            String zone = getGravityZone(loc);
            String prevZone = lastGravityZone.put(uuid, zone);

            if (GRAVITY_NORMAL.equals(zone)) {
                if (activeRaces.remove(uuid) != null) {
                    player.sendActionBar(Component.text(tr(player,
                            "▸ Apollo EVA run reset upon entering a pressurized deck",
                            "▸ Заезд «Аполлон» сброшен при входе в герметичный отсек"), ChatUi.MUTED));
                }
                if ((prevZone != null && !GRAVITY_NORMAL.equals(prevZone)) || hasSpaceGravityModifier(player)) {
                    stripSpaceModifiers(player, false);
                    zeroGravityPlayers.remove(uuid);
                    if (prevZone != null && !GRAVITY_NORMAL.equals(prevZone)) {
                        player.sendActionBar(Component.text(
                                insideEden
                                        ? tr(player, "✦ Eden-9 Biodome · Gravity 1.0g", "✦ Био-Купол «Эдем-9» · Гравитация 1g")
                                        : tr(player, "✦ Airlock Pressurized · Gravity 1.0g", "✦ Шлюз герметизирован · Гравитация 1g"),
                                ChatUi.MINT
                        ));
                        player.playSound(loc, Sound.BLOCK_IRON_DOOR_CLOSE, 0.35f, 1.35f);
                    }
                }
                continue;
            }

            if (GRAVITY_LUNAR.equals(zone)) {
                applyLunarGravityModifiers(player);
                zeroGravityPlayers.remove(uuid);
                if (!GRAVITY_LUNAR.equals(prevZone)) {
                    suppressTelemetryUntilMs.put(uuid, now + 2_600L);
                    player.sendActionBar(Component.text(tr(player,
                            "✦ Planetoid Gravity Well · 0.22g",
                            "✦ Гравитация планетоида · 0.22g"), ChatUi.GOLD));
                    player.playSound(loc, Sound.BLOCK_BEACON_AMBIENT, 0.35f, 0.72f);
                }
            } else {
                applyZeroGravityModifiers(player);
                zeroGravityPlayers.add(uuid);
                if (GRAVITY_LUNAR.equals(prevZone)) {
                    suppressTelemetryUntilMs.put(uuid, now + 2_600L);
                    player.sendActionBar(Component.text(tr(player,
                            "✦ Entering Zero-G Vacuum · 0.0g",
                            "✦ Выход в невесомость · 0g"), ChatUi.CYAN));
                    player.playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, 0.40f, 0.92f);
                } else if (prevZone == null || GRAVITY_NORMAL.equals(prevZone)) {
                    player.sendActionBar(Component.text(tr(player,
                            "✦ Open Space · Zero-G · Sneak for RCS thruster burst",
                            "✦ Открытый космос · Невесомость · Shift — импульс RCS"), ChatUi.CYAN));
                    player.playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, 0.45f, 0.85f);
                }
            }

            spawnAmbientStarlight(player, loc);

            // Deterministic comet dust streams in deep Frontier vacuum (R >= 420)
            boolean inCometStream = false;
            if (GRAVITY_ZERO_G.equals(zone) && radialDist >= 420.0 && canUseRcs(player)) {
                Vec3 streamVec = SpaceFrontierField.getCometStreamBoost(new Vec3(loc.getX(), loc.getY(), loc.getZ()));
                if (streamVec != null) {
                    inCometStream = true;
                    Vector stream = new Vector(streamVec.x(), streamVec.y(), streamVec.z());
                    Vector vel = player.getVelocity().multiply(0.86).add(stream);
                    double spd = vel.length();
                    if (spd > COMET_STREAM_MAX_SPEED) {
                        vel.multiply(COMET_STREAM_MAX_SPEED / spd);
                    }
                    player.setFallDistance(0.0f);
                    player.setVelocity(vel);
                    Location streamPt = loc.clone().add(stream.clone().normalize().multiply(3.5)).add(0.0, 1.0, 0.0);
                    player.spawnParticle(Particle.END_ROD, streamPt, 4, 1.4, 0.9, 1.4, 0.04);
                    player.spawnParticle(Particle.CLOUD, loc.clone().add(0.0, 0.9, 0.0), 3, 1.2, 0.6, 1.2, 0.02);
                    if (telemetryTick && now >= suppressTelemetryUntilMs.getOrDefault(uuid, 0L)) {
                        player.sendActionBar(Component.text(tr(player,
                                "✦ Comet Slipstream · Velocity Boost",
                                "✦ Попутный кометный поток · Ускорение"), ChatUi.CYAN));
                    }
                }
            }

            // Passive analog direction-finder when holding Astro Scanner in Frontier
            if (radialDist >= SpaceFrontierField.HUB_SAFE_RADIUS && isHoldingAstroScanner(player)) {
                long lastPing = lastPassivePingMs.getOrDefault(uuid, 0L);
                if (now - lastPing >= PASSIVE_SCANNER_INTERVAL_MS) {
                    lastPassivePingMs.put(uuid, now);
                    pulseAnalogDirectionFinder(player, false);
                }
            }

            // RCS thruster pulse
            if (player.isSneaking() && canUseRcs(player)) {
                long last = lastRcsImpulseMs.getOrDefault(uuid, 0L);
                if (now - last >= RCS_COOLDOWN_MS) {
                    fireRcsImpulse(player, now);
                    continue;
                }
            }

            // Live Apollo EVA race timer
            ActiveRaceRun run = activeRaces.get(uuid);
            if (run != null) {
                long elapsed = now - run.startMs;
                if (elapsed > RACE_TIMEOUT_MS) {
                    activeRaces.remove(uuid);
                    player.sendActionBar(Component.text(tr(player,
                            "⚠ Apollo EVA run timed out — restart from Ring #1",
                            "⚠ Время заезда «Аполлон» истекло — начните с кольца #1"), ChatUi.GOLD));
                } else {
                    int totalRings = OrbitalSectorBuilder.getRaceRings().size();
                    int cleared = Math.min(totalRings, run.nextExpectedRing - 1);
                    String stageText = (cleared >= totalRings)
                            ? tr(player, "Finish Arch!", "Финишная арка!")
                            : tr(player, "Ring " + cleared + "/" + totalRings, "Кольцо " + cleared + "/" + totalRings);
                    player.sendActionBar(Component.text(tr(player, "⌚ Apollo Course ", "⌚ Трасса «Аполлон» "), ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(stageText + " ", ChatUi.CYAN))
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(formatRaceTime(elapsed), ChatUi.MINT)));
                }
                continue;
            }

            // Background EVA telemetry
            if (!inCometStream && telemetryTick && now >= suppressTelemetryUntilMs.getOrDefault(uuid, 0L)
                    && !(radialDist >= SpaceFrontierField.HUB_SAFE_RADIUS && isHoldingAstroScanner(player))) {
                long last = lastRcsImpulseMs.getOrDefault(uuid, 0L);
                boolean rcsReady = (now - last) >= RCS_COOLDOWN_MS;
                boolean lunar = GRAVITY_LUNAR.equals(zone);
                Component bar = Component.text(
                                lunar ? tr(player, "✦ Lunar 0.22g ", "✦ Лунная 0.22g ") : "✦ EVA ",
                                lunar ? ChatUi.GOLD : ChatUi.CYAN)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(
                                lunar ? tr(player, "Surface ", "Поверхность ") : tr(player, "Zero-G ", "Невесомость "),
                                ChatUi.SAND))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(rcsReady
                                ? Component.text(tr(player, "RCS Ready", "Импульс RCS готов"), ChatUi.MINT)
                                : Component.text(tr(player, "RCS Recharging", "Перезарядка RCS"), ChatUi.GOLD));
                player.sendActionBar(bar);
            }
        }
    }

    private boolean isHoldingAstroScanner(Player player) {
        RocketItemCatalog cat = plugin.getItemCatalog();
        if (cat == null) {
            return false;
        }
        return RocketItemCatalog.KIND_ASTRO_SCANNER.equals(cat.getKind(player.getInventory().getItemInMainHand()))
                || RocketItemCatalog.KIND_ASTRO_SCANNER.equals(cat.getKind(player.getInventory().getItemInOffHand()));
    }

    private void rescueFromVoidFloor(Player player, World orbitWorld) {
        Location loc = player.getLocation();
        if (!isInsideFrontier(loc)) {
            tetherBackToAirlock(player, orbitWorld);
            return;
        }
        SpaceFrontierField.PlanetoidInfo near = SpaceFrontierField.findNearestMajorPlanetoid(loc.getX(), 130.0, loc.getZ(), 260.0);
        Location safeLoc;
        if (near != null) {
            double topY = Math.min(275.0, near.cy() + near.radius() * near.sy() + 8.0);
            safeLoc = new Location(orbitWorld, near.cx() + 0.5, topY, near.cz() + 0.5, loc.getYaw(), 0.0f);
        } else {
            safeLoc = new Location(orbitWorld, loc.getX(), 124.0, loc.getZ(), loc.getYaw(), 0.0f);
        }
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.35, 0.0));
        player.teleport(safeLoc);
        orbitWorld.spawnParticle(Particle.END_ROD, safeLoc.clone().add(0.0, 0.8, 0.0), 22, 0.7, 0.6, 0.7, 0.05);
        plugin.getSoundUtil().playRcsPuff(player);
        player.sendActionBar(Component.text(tr(player,
                "✦ Emergency Thruster Boost · Returned to safe orbital altitude",
                "✦ Аварийный подъём ранца · Возврат на безопасную орбиту"), ChatUi.CYAN));
    }

    private void nudgeInsideFrontierBorder(Player player, Location loc, double radialDist, double maxBorderRadius) {
        double scale = (maxBorderRadius - 12.0) / Math.max(1.0, radialDist);
        Location clamped = new Location(
                loc.getWorld(),
                0.5 + (loc.getX() - 0.5) * scale,
                Math.max(40.0, Math.min(280.0, loc.getY())),
                0.5 + (loc.getZ() - 0.5) * scale,
                loc.getYaw(),
                loc.getPitch()
        );
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(-loc.getX(), 0.0, -loc.getZ()).normalize().multiply(0.45));
        player.teleport(clamped);
        player.sendActionBar(Component.text(tr(player,
                "⚠ You reached the edge of charted space (10,000 blocks)",
                "⚠ Вы достигли границы изученного космоса (10 000 бл.)"), ChatUi.GOLD));
    }

    private void checkEvaRaceAndFinish(World orbitWorld) {
        List<OrbitalSectorBuilder.BoostRingSpec> rings = OrbitalSectorBuilder.getRaceRings();
        int totalRings = rings.size();
        long now = System.currentTimeMillis();

        for (Player player : orbitWorld.getPlayers()) {
            if (!canUseRcs(player) || !zeroGravityPlayers.contains(player.getUniqueId())) {
                continue;
            }
            UUID uuid = player.getUniqueId();
            Location eye = player.getLocation().add(0.0, 0.9, 0.0);

            ActiveRaceRun run = activeRaces.get(uuid);
            if (run != null && run.nextExpectedRing > totalRings) {
                double fx = Math.abs(eye.getX() - OrbitalSectorBuilder.APOLLO_FINISH_X);
                double fy = Math.abs(eye.getY() - OrbitalSectorBuilder.APOLLO_FINISH_Y);
                double fz = Math.abs(eye.getZ() - OrbitalSectorBuilder.APOLLO_FINISH_Z);
                if (fx <= 2.45 && fy <= 4.6 && fz <= 4.6) {
                    completeApolloRace(player, orbitWorld, run, now);
                    continue;
                }
            }

            for (OrbitalSectorBuilder.BoostRingSpec ring : rings) {
                double dx = eye.getX() - ring.x();
                double dy = eye.getY() - ring.y();
                double dz = eye.getZ() - ring.z();
                if (dx * dx + dy * dy + dz * dz > 3.25 * 3.25) {
                    continue;
                }
                String cdKey = uuid + ":" + ring.index();
                Long lastMs = boostRingCooldowns.get(cdKey);
                if (lastMs != null && (now - lastMs) < RING_COOLDOWN_MS) {
                    continue;
                }
                boostRingCooldowns.put(cdKey, now);

                Vector ringForward = new Vector(ring.dirX(), ring.dirY(), ring.dirZ());
                Vector look = player.getLocation().getDirection();
                if (look.dot(ringForward) < -0.25) {
                    ringForward.multiply(-1.0);
                }
                Vector boostDir = ringForward.multiply(0.70).add(look.multiply(0.30));
                if (boostDir.lengthSquared() < 1e-4) {
                    boostDir = new Vector(1.0, 0.0, 0.0);
                } else {
                    boostDir.normalize();
                }

                Vector boosted = boostDir.multiply(RING_BOOST_SPEED);
                if (boosted.length() > RING_MAX_SPEED) {
                    boosted.normalize().multiply(RING_MAX_SPEED);
                }
                player.setFallDistance(0.0f);
                player.setVelocity(boosted);

                Location ringCenter = ring.toCenterLocation(orbitWorld);
                float pitch = Math.min(2.0f, 0.88f + ring.index() * 0.11f);
                orbitWorld.playSound(ringCenter, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.MASTER, 1.1f, pitch);
                orbitWorld.playSound(ringCenter, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1.0f, pitch);
                orbitWorld.playSound(ringCenter, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.PLAYERS, 0.65f, 1.45f);
                orbitWorld.spawnParticle(Particle.END_ROD, ringCenter, 22, 1.25, 1.25, 1.25, 0.06);
                orbitWorld.spawnParticle(Particle.WAX_ON, ringCenter, 12, 1.0, 1.0, 1.0, 0.03);

                if (ring.index() == 1) {
                    activeRaces.put(uuid, new ActiveRaceRun(now, 2));
                    player.sendActionBar(Component.text(tr(player, "✦ Apollo Race Started ", "✦ Старт гонки «Аполлон» "), ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(tr(player, "Ring 1/" + totalRings + " · 0.00s", "Кольцо 1/" + totalRings + " · 0.00 с"), ChatUi.MINT)));
                } else {
                    ActiveRaceRun cur = activeRaces.get(uuid);
                    if (cur != null && ring.index() == cur.nextExpectedRing) {
                        cur.nextExpectedRing++;
                        String split = formatRaceTime(now - cur.startMs);
                        if (cur.nextExpectedRing > totalRings) {
                            player.sendActionBar(Component.text(tr(player, "✦ Ring " + totalRings + "/" + totalRings + " ", "✦ Кольцо " + totalRings + "/" + totalRings + " "), ChatUi.GOLD)
                                    .append(Component.text("· ", ChatUi.RAIL))
                                    .append(Component.text(split + tr(player, " · Finish Ahead!", " · Финиш впереди!"), ChatUi.MINT)));
                        } else {
                            player.sendActionBar(Component.text(tr(player, "✦ Apollo Race ", "✦ Гонка «Аполлон» "), ChatUi.GOLD)
                                    .append(Component.text("· ", ChatUi.RAIL))
                                    .append(Component.text(tr(player, "Ring ", "Кольцо ") + ring.index() + "/" + totalRings + " · " + split, ChatUi.CYAN)));
                        }
                    } else if (cur != null && ring.index() > cur.nextExpectedRing) {
                        suppressTelemetryUntilMs.put(uuid, now + 2_200L);
                        player.sendActionBar(Component.text(tr(player,
                                "⚠ Missed Ring #" + cur.nextExpectedRing + " · loop back or restart from #1",
                                "⚠ Пропущено кольцо #" + cur.nextExpectedRing + " · вернитесь или начните с #1"), ChatUi.GOLD));
                    } else {
                        suppressTelemetryUntilMs.put(uuid, now + 1_600L);
                        player.sendActionBar(Component.text(tr(player, "✦ EVA Ring #" + ring.index() + "/" + totalRings + " ", "✦ Кольцо пилотажа #" + ring.index() + "/" + totalRings + " "), ChatUi.GOLD)
                                .append(Component.text("· ", ChatUi.RAIL))
                                .append(Component.text(tr(player, "Boost Impulse", "Импульс ускорения"), ChatUi.MINT)));
                    }
                }
                break;
            }
        }
    }

    private void completeApolloRace(Player player, World orbitWorld, ActiveRaceRun run, long now) {
        UUID uuid = player.getUniqueId();
        activeRaces.remove(uuid);
        suppressTelemetryUntilMs.put(uuid, now + 4_000L);

        long elapsedMs = Math.max(100L, now - run.startMs);
        String formattedTime = formatRaceTime(elapsedMs);

        RocketDataStore store = plugin.getDataStore();
        List<RocketDataStore.RaceEntry> topBefore = store.getTopRaceEntries(1);
        long prevBestServer = topBefore.isEmpty() ? Long.MAX_VALUE : topBefore.get(0).bestMillis();
        boolean newPb = store.recordRaceTime(uuid, player.getName(), elapsedMs);
        boolean newServerRecord = elapsedMs < prevBestServer;

        int rank = computeRaceRank(store, uuid);
        long bestMs = computeBestRaceMillis(store, uuid, elapsedMs);

        if (newPb) {
            store.saveIfDirtySync();
        }
        refreshApolloLeaderboard();

        Location archLoc = new Location(orbitWorld, OrbitalSectorBuilder.APOLLO_FINISH_X, OrbitalSectorBuilder.APOLLO_FINISH_Y, OrbitalSectorBuilder.APOLLO_FINISH_Z);
        orbitWorld.spawnParticle(Particle.FIREWORK, archLoc, 34, 1.5, 1.8, 2.2, 0.14);
        orbitWorld.spawnParticle(Particle.END_ROD, archLoc, 28, 1.4, 1.6, 2.0, 0.08);
        orbitWorld.spawnParticle(Particle.WAX_ON, archLoc, 18, 1.2, 1.4, 1.8, 0.05);
        player.playSound(archLoc, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 0.95f, 1.15f);
        plugin.getSoundUtil().playUiSuccess(player);

        String titleHeading = newServerRecord
                ? tr(player, "★ Orbital Record! ★", "★ Рекорд Орбиты! ★")
                : (newPb
                        ? tr(player, "✦ Personal Best! ✦", "✦ Личный рекорд! ✦")
                        : tr(player, "✦ Apollo Course Complete ✦", "✦ Финиш трассы «Аполлон» ✦"));
        player.showTitle(Title.title(
                Component.text(titleHeading, ChatUi.GOLD),
                Component.text(tr(player, "Run Time · ", "Время заезда · ") + formattedTime, newPb ? ChatUi.MINT : ChatUi.CYAN),
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2800), Duration.ofMillis(700))
        ));

        player.sendMessage(ChatUi.header("✦", tr(player, "Apollo EVA Proving Course", "Трасса пилотов EVA «Аполлон»"), tr(player, "Finish", "Финиш")));
        player.sendMessage(ChatUi.rail(tr(player, "Run Time", "Время заезда"), formattedTime, newPb ? ChatUi.MINT : NamedTextColor.WHITE));
        player.sendMessage(ChatUi.rail(tr(player, "Leaderboard Rank", "Место в рейтинге"),
                "#" + Math.max(1, rank) + tr(player, " (best: ", " (лучший результат: ") + formatRaceTime(bestMs) + ")", ChatUi.GOLD));

        boolean restrictedCreative = !plugin.isAdmin(player) && plugin.getRestrictionAdapter().isRestrictedCreative(player);
        long rewardCd = store.getActivityCooldownRemainingMillis(uuid, ACT_APOLLO_RACE_REWARD);
        if (!restrictedCreative && rewardCd <= 0L) {
            store.setActivityCooldown(uuid, ACT_APOLLO_RACE_REWARD, RACE_REWARD_COOLDOWN_MS);
            giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(1));
            store.incrementMeteorsMined(uuid, 1);
            player.sendMessage(ChatUi.rail(tr(player, "Pilot Reward", "Награда пилота"),
                    tr(player, "+1 Orbital Meteor Shard", "+1 Осколок орбитального метеорита"), ChatUi.CYAN));
        } else if (rewardCd > 0L) {
            player.sendMessage(ChatUi.rail(tr(player, "Pilot Reward", "Награда пилота"),
                    tr(player, "Available in ", "Доступна через ") + formatDuration(player, rewardCd), ChatUi.MUTED));
        }

        if (newServerRecord && !topBefore.isEmpty()) {
            for (Player online : orbitWorld.getPlayers()) {
                if (!online.equals(player)) {
                    online.sendMessage(ChatUi.rail(
                            tr(online, "Orbital Record", "Рекорд Орбиты"),
                            tr(online, player.getName() + " set a new Apollo EVA record: " + formattedTime + "!",
                                    player.getName() + " обновил рекорд трассы EVA «Аполлон»: " + formattedTime + "!"),
                            ChatUi.GOLD
                    ));
                }
            }
        }
    }

    private static int computeRaceRank(RocketDataStore store, UUID uuid) {
        List<RocketDataStore.RaceEntry> all = store.getTopRaceEntries(1000);
        for (int i = 0; i < all.size(); i++) {
            if (uuid.equals(all.get(i).playerUuid())) {
                return i + 1;
            }
        }
        return all.size() + 1;
    }

    private static long computeBestRaceMillis(RocketDataStore store, UUID uuid, long fallback) {
        List<RocketDataStore.RaceEntry> all = store.getTopRaceEntries(1000);
        for (RocketDataStore.RaceEntry e : all) {
            if (uuid.equals(e.playerUuid())) {
                return e.bestMillis();
            }
        }
        return fallback;
    }

    private void checkGravityCatapults(World orbitWorld) {
        List<OrbitalSectorBuilder.CatapultSpec> catapults = OrbitalSectorBuilder.getCatapults();
        long now = System.currentTimeMillis();

        for (Player player : orbitWorld.getPlayers()) {
            if (!canUseRcs(player)) {
                continue;
            }
            UUID uuid = player.getUniqueId();
            Location eye = player.getLocation().add(0.0, 0.9, 0.0);

            for (OrbitalSectorBuilder.CatapultSpec cat : catapults) {
                double dx = eye.getX() - cat.x();
                double dy = eye.getY() - cat.y();
                double dz = eye.getZ() - cat.z();
                double triggerR = cat.isFrontierGateway() ? 4.10 : 3.45;
                if (dx * dx + dy * dy + dz * dz > triggerR * triggerR) {
                    continue;
                }
                String cdKey = uuid + ":" + cat.id();
                Long lastMs = catapultCooldowns.get(cdKey);
                if (lastMs != null && (now - lastMs) < CATAPULT_COOLDOWN_MS) {
                    continue;
                }
                catapultCooldowns.put(cdKey, now);
                activeRaces.remove(uuid);
                suppressTelemetryUntilMs.put(uuid, now + 3_400L);

                double speedTarget = cat.isFrontierGateway() ? CATAPULT_MAX_SPEED : CATAPULT_SPEED;
                Vector launchVec = new Vector(cat.dirX(), cat.dirY() + 0.03, cat.dirZ());
                if (launchVec.lengthSquared() < 1e-4) {
                    launchVec = new Vector(1.0, 0.0, 0.0);
                } else {
                    launchVec.normalize().multiply(speedTarget);
                }
                if (launchVec.length() > CATAPULT_MAX_SPEED) {
                    launchVec.normalize().multiply(CATAPULT_MAX_SPEED);
                }
                player.setFallDistance(0.0f);
                player.setVelocity(launchVec);

                Location gateLoc = cat.toCenterLocation(orbitWorld);
                plugin.getSoundUtil().playCatapultWarp(gateLoc, cat.isFrontierGateway() ? 64.0 : 48.0);
                orbitWorld.spawnParticle(Particle.END_ROD, gateLoc, 30, 1.4, 1.4, 1.4, 0.09);
                orbitWorld.spawnParticle(Particle.ELECTRIC_SPARK, gateLoc, 20, 1.2, 1.2, 1.2, 0.08);
                orbitWorld.spawnParticle(Particle.CLOUD, gateLoc, 10, 0.7, 0.7, 0.7, 0.04);

                String destName = catapultLabel(player, cat);
                if (cat.isFrontierGateway()) {
                    player.sendActionBar(Component.text(tr(player, "✦ Frontier Gateway ", "✦ Врата во Внешний Пояс "), ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(destName + " ", ChatUi.CYAN))
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(tr(player, "Cruise Flight", "Крейсерский полёт"), ChatUi.MINT)));
                } else {
                    player.sendActionBar(Component.text(tr(player, "✦ Gravity Catapult ", "✦ Грави-катапульта "), ChatUi.CYAN)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(tr(player, "Heading: ", "Курс: ") + destName + " ", ChatUi.GOLD))
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(tr(player, "Sneak to adjust", "Shift для коррекции"), ChatUi.SAND)));
                }
                break;
            }
        }
    }

    private void tetherBackToAirlock(Player player, World orbitWorld) {
        stripSpaceModifiers(player, false);
        zeroGravityPlayers.remove(player.getUniqueId());
        activeRaces.remove(player.getUniqueId());
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));

        Location airlock = getAirlockReturnLocation(orbitWorld);
        player.teleport(airlock);

        orbitWorld.spawnParticle(Particle.END_ROD, airlock.clone().add(0.0, 1.0, 0.0), 18, 0.5, 0.7, 0.5, 0.04);
        orbitWorld.spawnParticle(Particle.CLOUD, airlock.clone().add(0.0, 0.8, 0.0), 10, 0.4, 0.3, 0.4, 0.02);
        player.playSound(airlock, Sound.ENTITY_ENDERMAN_TELEPORT, 0.65f, 1.35f);
        player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                .append(Component.text(tr(player,
                        "Safety tether pulled you back into the " + stationName() + " airlock.",
                        "Страховочный трос вернул вас в шлюз станции «" + stationName() + "»."), ChatUi.SAND)));
        player.sendActionBar(Component.text(tr(player,
                "✦ Safety Tether · Returned to EVA Airlock",
                "✦ Страховочный трос · Возврат на шлюзовую палубу"), ChatUi.CYAN));
    }

    private static void spawnAmbientStarlight(Player player, Location loc) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < 3; i++) {
            double ox = rnd.nextDouble(-7.5, 7.5);
            double oy = rnd.nextDouble(-3.5, 5.5);
            double oz = rnd.nextDouble(-7.5, 7.5);
            player.spawnParticle(Particle.END_ROD, loc.getX() + ox, loc.getY() + oy, loc.getZ() + oz, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private boolean canUseRcs(Player player) {
        if (player == null || !player.isOnline() || player.isDead()) {
            return false;
        }
        if (player.getGameMode() == GameMode.SPECTATOR || player.isFlying() || player.isInsideVehicle()) {
            return false;
        }
        return isInOrbitWorld(player) && !isInsidePressurizedZone(player.getLocation());
    }

    private void fireRcsImpulse(Player player, long nowMs) {
        lastRcsImpulseMs.put(player.getUniqueId(), nowMs);

        Location loc = player.getLocation();
        Vector dir = loc.getDirection();
        if (dir.lengthSquared() < 1e-6) {
            dir = new Vector(1.0, 0.0, 0.0);
        } else {
            dir.normalize();
        }

        boolean deepCruise = GRAVITY_ZERO_G.equals(getGravityZone(loc))
                && SpaceFrontierField.isDeepVacuum(loc.getX(), loc.getY(), loc.getZ());
        double keepFactor = deepCruise ? 0.72 : 0.62;
        double pushImpulse = deepCruise ? 0.64 : 0.46;
        double maxSpeed = deepCruise ? RCS_CRUISE_MAX_SPEED : RCS_MAX_SPEED;

        Vector next = player.getVelocity().multiply(keepFactor).add(dir.clone().multiply(pushImpulse));
        double speed = next.length();
        if (speed > maxSpeed) {
            next.multiply(maxSpeed / speed);
        }
        player.setFallDistance(0.0f);
        player.setVelocity(next);

        Location nozzlePos = loc.clone().add(0.0, 1.0, 0.0).subtract(dir.clone().multiply(0.55));
        World w = player.getWorld();
        w.spawnParticle(Particle.CLOUD, nozzlePos, deepCruise ? 10 : 7, 0.16, 0.16, 0.16, 0.035);
        w.spawnParticle(Particle.END_ROD, nozzlePos, deepCruise ? 6 : 3, 0.14, 0.14, 0.14, 0.02);
        plugin.getSoundUtil().playRcsPuff(player);

        if (!activeRaces.containsKey(player.getUniqueId())
                && nowMs >= suppressTelemetryUntilMs.getOrDefault(player.getUniqueId(), 0L)
                && !(isInsideFrontier(loc) && isHoldingAstroScanner(player))) {
            if (deepCruise) {
                player.sendActionBar(Component.text(tr(player, "✦ Cruise Mode ", "✦ Крейсерский режим "), ChatUi.GOLD)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(tr(player, "Deep Vacuum ", "Глубокий вакуум "), ChatUi.CYAN))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(tr(player, "Boost Active", "Ускорение активно"), ChatUi.MINT)));
            } else {
                player.sendActionBar(Component.text("✦ EVA ", ChatUi.CYAN)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(tr(player, "RCS Burst ", "Импульс RCS "), ChatUi.GOLD))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(tr(player, "Vector Locked", "Курс задан"), ChatUi.SAND)));
            }
        }
    }

    private void applyZeroGravityModifiers(Player player) {
        removeModifierSafe(player, Attribute.JUMP_STRENGTH, lunarJumpKey);
        AttributeInstance grav = player.getAttribute(Attribute.GRAVITY);
        if (grav != null) {
            AttributeModifier cur = grav.getModifier(zeroGravityKey);
            if (cur == null || Math.abs(cur.getAmount() - ZERO_G_SCALAR) > 1e-4) {
                if (cur != null) {
                    grav.removeModifier(cur);
                }
                grav.addTransientModifier(new AttributeModifier(
                        zeroGravityKey,
                        ZERO_G_SCALAR,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                        EquipmentSlotGroup.ANY
                ));
            }
        }
        ensureSafeFallModifier(player);
    }

    private void applyLunarGravityModifiers(Player player) {
        AttributeInstance grav = player.getAttribute(Attribute.GRAVITY);
        if (grav != null) {
            AttributeModifier cur = grav.getModifier(zeroGravityKey);
            if (cur == null || Math.abs(cur.getAmount() - LUNAR_G_SCALAR) > 1e-4) {
                if (cur != null) {
                    grav.removeModifier(cur);
                }
                grav.addTransientModifier(new AttributeModifier(
                        zeroGravityKey,
                        LUNAR_G_SCALAR,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                        EquipmentSlotGroup.ANY
                ));
            }
        }
        AttributeInstance jump = player.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null && jump.getModifier(lunarJumpKey) == null) {
            jump.addTransientModifier(new AttributeModifier(
                    lunarJumpKey,
                    LUNAR_JUMP_BONUS,
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.ANY
            ));
        }
        ensureSafeFallModifier(player);
    }

    private void ensureSafeFallModifier(Player player) {
        AttributeInstance safeFall = player.getAttribute(Attribute.SAFE_FALL_DISTANCE);
        if (safeFall != null && safeFall.getModifier(safeFallKey) == null) {
            safeFall.addTransientModifier(new AttributeModifier(
                    safeFallKey,
                    SAFE_FALL_BONUS,
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.ANY
            ));
        }
    }

    private boolean hasSpaceGravityModifier(Player player) {
        AttributeInstance grav = player.getAttribute(Attribute.GRAVITY);
        AttributeInstance jump = player.getAttribute(Attribute.JUMP_STRENGTH);
        return (grav != null && grav.getModifier(zeroGravityKey) != null)
                || (jump != null && jump.getModifier(lunarJumpKey) != null);
    }

    private void stripSpaceModifiers(Player player, boolean includeCameraAndForeignRocketKeys) {
        if (player == null) {
            return;
        }
        removeModifierSafe(player, Attribute.GRAVITY, zeroGravityKey);
        removeModifierSafe(player, Attribute.JUMP_STRENGTH, lunarJumpKey);
        removeModifierSafe(player, Attribute.SAFE_FALL_DISTANCE, safeFallKey);

        if (includeCameraAndForeignRocketKeys) {
            boolean riding = plugin.getFlightEngine() != null && plugin.getFlightEngine().isRidingRocket(player.getUniqueId());
            if (!riding) {
                if (OPTIONAL_CAMERA_DISTANCE != null) {
                    removeNamespaceModifiers(player, OPTIONAL_CAMERA_DISTANCE);
                }
                removeNamespaceModifiers(player, Attribute.GRAVITY);
                removeNamespaceModifiers(player, Attribute.JUMP_STRENGTH);
                removeNamespaceModifiers(player, Attribute.SAFE_FALL_DISTANCE);
            }
        }
    }

    private static void removeModifierSafe(Player player, Attribute attribute, NamespacedKey key) {
        if (attribute == null || key == null) {
            return;
        }
        try {
            AttributeInstance inst = player.getAttribute(attribute);
            if (inst != null && inst.getModifier(key) != null) {
                inst.removeModifier(key);
            }
        } catch (Throwable ignored) {
        }
    }

    private void removeNamespaceModifiers(Player player, Attribute attribute) {
        if (attribute == null) {
            return;
        }
        try {
            AttributeInstance inst = player.getAttribute(attribute);
            if (inst == null) {
                return;
            }
            List<AttributeModifier> toRemove = new ArrayList<>();
            for (AttributeModifier mod : inst.getModifiers()) {
                NamespacedKey key = mod.getKey();
                if (key != null && pluginNamespace.equalsIgnoreCase(key.getNamespace())) {
                    toRemove.add(mod);
                }
            }
            for (AttributeModifier mod : toRemove) {
                inst.removeModifier(mod);
            }
        } catch (Throwable ignored) {
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Astro Scanner, Analog Frontier Direction-Finder & 11-Landmark Atlas
    // ─────────────────────────────────────────────────────────────────────

    public void handleAstroScannerUse(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }

        if (player.isSneaking()) {
            plugin.getGuiManager().openOrbitAtlasMenu(player);
            return;
        }

        if (!isInOrbitWorld(player)) {
            player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                    .append(Component.text(tr(player,
                            "The Astro Scanner operates inside Space Orbit. Travel to " + stationName()
                                    + " or Sneak + Right-Click to open your Orbit Atlas.",
                            "Космический сканер работает на Орбите. Отправьтесь на станцию «" + stationName()
                                    + "» или нажмите Shift + ПКМ для открытия Атласа."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastScannerPulseMs.get(uuid);
        if (last != null && (now - last) < SCANNER_COOLDOWN_MS) {
            return;
        }
        lastScannerPulseMs.put(uuid, now);

        if (isInsideFrontier(player.getLocation())) {
            suppressTelemetryUntilMs.put(uuid, now + 3_000L);
            pulseAnalogDirectionFinder(player, true);
            return;
        }

        suppressTelemetryUntilMs.put(uuid, now + 4_200L);

        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector look = eye.getDirection().normalize();

        for (int i = 0; i < 16; i++) {
            double ang = (2.0 * Math.PI * i) / 16.0;
            Location ringPt = eye.clone().add(Math.cos(ang) * 1.45, -0.25, Math.sin(ang) * 1.45);
            world.spawnParticle(Particle.DUST, ringPt, 1, 0.0, 0.0, 0.0, 0.0, SCANNER_DUST);
            if ((i & 1) == 0) {
                world.spawnParticle(Particle.END_ROD, ringPt, 1, 0.02, 0.02, 0.02, 0.01);
            }
        }

        RocketDataStore store = plugin.getDataStore();
        double cfgRange = Math.max(28.0, plugin.getScannerRange());

        LandmarkTarget newlyDiscovered = null;
        for (LandmarkTarget target : LANDMARK_TARGETS) {
            if (store.isLandmarkDiscovered(uuid, target.landmark.id())) {
                continue;
            }
            if (isLandmarkInScanRange(player, eye, look, target, cfgRange)) {
                newlyDiscovered = target;
                break;
            }
        }

        if (newlyDiscovered != null) {
            discoverLandmark(player, newlyDiscovered.landmark);
            return;
        }

        plugin.getSoundUtil().playScannerPing(player, false);

        LandmarkTarget nearest = findNearestUndiscoveredLandmark(uuid, eye);
        int totalLandmarks = RocketDataStore.OrbitLandmark.totalCount();
        if (nearest == null) {
            player.sendActionBar(Component.text(tr(player, "✦ Scanner ", "✦ Сканер "), ChatUi.CYAN)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player,
                            "Orbit Atlas complete (" + totalLandmarks + "/" + totalLandmarks + ") · Sneak + Right-Click",
                            "Атлас Орбиты полностью изучен (" + totalLandmarks + "/" + totalLandmarks + ") · Shift + ПКМ"), ChatUi.MINT)));
            return;
        }

        Vector toTarget = new Vector(nearest.x - eye.getX(), nearest.y - eye.getY(), nearest.z - eye.getZ());
        double dist = toTarget.length();
        Vector dirNorm = dist > 0.01 ? toTarget.clone().normalize() : new Vector(0.0, 0.0, -1.0);

        for (int step = 2; step <= 8; step++) {
            Location pt = eye.clone().add(dirNorm.clone().multiply(step * 0.95));
            world.spawnParticle(Particle.DUST, pt, 1, 0.02, 0.02, 0.02, 0.0, SCANNER_DUST);
            if ((step & 1) == 0) {
                world.spawnParticle(Particle.END_ROD, pt, 1, 0.01, 0.01, 0.01, 0.0);
            }
        }

        String nearestName = landmarkTitle(player, nearest.landmark);
        if (nearest.landmark == RocketDataStore.OrbitLandmark.SATURN_VISTA) {
            player.sendActionBar(Component.text(tr(player, "✦ Scanner ", "✦ Сканер "), ChatUi.CYAN)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(computeRelativeArrow(eye, nearest) + " " + nearestName + " ", ChatUi.GOLD))
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player, "Look toward the Ringed Giant (North)", "Наведите взгляд на Кольцевого Гиганта (север)"), ChatUi.SAND)));
            return;
        }

        String arrow = computeRelativeArrow(eye, nearest);
        String vertHint = "";
        double dy = nearest.y - eye.getY();
        if (dy > 12.0) {
            vertHint = " ▲";
        } else if (dy < -12.0) {
            vertHint = " ▼";
        }

        Component distPart = Component.text(Math.round(dist) + tr(player, "m", " бл."), ChatUi.MINT);
        if (dist > 130.0) {
            OrbitalSectorBuilder.CatapultSpec bestCat = findHelpfulCatapult(eye, nearest, dist);
            if (bestCat != null) {
                long catDist = Math.round(dist3d(eye.getX(), eye.getY(), eye.getZ(), bestCat.x(), bestCat.y(), bestCat.z()));
                distPart = distPart
                        .append(Component.text(" · ", ChatUi.RAIL))
                        .append(Component.text(tr(player, "Catapult " + catDist + "m", "Катапульта " + catDist + " бл."), ChatUi.CYAN));
            }
        }
        player.sendActionBar(Component.text(tr(player, "✦ Scanner ", "✦ Сканер "), ChatUi.CYAN)
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(arrow + vertHint + " " + nearestName + " ", ChatUi.GOLD))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(distPart));
    }

    private void pulseAnalogDirectionFinder(Player player, boolean activeClick) {
        Location eye = player.getEyeLocation();
        if (activeClick) {
            World world = player.getWorld();
            for (int i = 0; i < 12; i++) {
                double ang = (2.0 * Math.PI * i) / 12.0;
                Location ringPt = eye.clone().add(Math.cos(ang) * 1.25, -0.20, Math.sin(ang) * 1.25);
                world.spawnParticle(Particle.DUST, ringPt, 1, 0.0, 0.0, 0.0, 0.0, SCANNER_DUST);
            }
        }

        Vector look = eye.getDirection();
        SpaceFrontierField.SignalBearing sig = SpaceFrontierField.findNearestSignal(
                new Vec3(eye.getX(), eye.getY(), eye.getZ()),
                new Vec3(look.getX(), look.getY(), look.getZ()),
                ANALOG_SCANNER_RANGE
        );
        if (sig == null) {
            if (activeClick) {
                plugin.getSoundUtil().playScannerPing(player, 0.65f, 0.35f);
            }
            player.sendActionBar(Component.text(tr(player, "✦ Direction Finder ", "✦ Пеленгатор "), ChatUi.CYAN)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text("▯▯▯▯▯▯▯▯ ", ChatUi.MUTED))
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player, "No Signal", "Нет сигнала"), ChatUi.MUTED)));
            return;
        }

        int bars = Math.max(1, Math.min(8, (int) Math.round(sig.strength() * 8.0)));
        String meter = "▮".repeat(bars) + "▯".repeat(8 - bars);
        TextColor meterColor = (bars >= 6) ? ChatUi.MINT : ((bars >= 4) ? ChatUi.GOLD : ChatUi.CYAN);
        long approxDist = Math.max(5L, Math.round(sig.distance() / 5.0) * 5L);

        float pitch = (float) (0.72 + sig.strength() * 0.96);
        float vol = (float) (activeClick ? (0.45 + sig.strength() * 0.55) : (0.24 + sig.strength() * 0.50));
        plugin.getSoundUtil().playScannerPing(player, pitch, vol);

        player.sendActionBar(Component.text(tr(player, "✦ Direction Finder ", "✦ Пеленгатор "), ChatUi.CYAN)
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(meter + " ", meterColor))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text("~" + approxDist + tr(player, "m", " м"), ChatUi.SAND)));
    }

    private static OrbitalSectorBuilder.CatapultSpec findHelpfulCatapult(Location eye, LandmarkTarget target, double currentDist) {
        List<OrbitalSectorBuilder.CatapultSpec> cats = OrbitalSectorBuilder.getCatapults();
        OrbitalSectorBuilder.CatapultSpec best = null;
        double bestTotal = currentDist * 0.78;
        for (OrbitalSectorBuilder.CatapultSpec cat : cats) {
            double dStart = dist3d(eye.getX(), eye.getY(), eye.getZ(), cat.x(), cat.y(), cat.z());
            if (dStart > 110.0) {
                continue;
            }
            double ex = cat.targetX();
            double ey = cat.targetY();
            double ez = cat.targetZ();

            double directTotal = dStart + dist3d(ex, ey, ez, target.x, target.y, target.z);
            if (directTotal < bestTotal) {
                bestTotal = directTotal;
                best = cat;
            }

            for (OrbitalSectorBuilder.CatapultSpec hop : cats) {
                if (hop == cat) {
                    continue;
                }
                double transfer = dist3d(ex, ey, ez, hop.x(), hop.y(), hop.z());
                if (transfer > 75.0) {
                    continue;
                }
                double twoHopTotal = dStart + transfer + dist3d(hop.targetX(), hop.targetY(), hop.targetZ(), target.x, target.y, target.z);
                if (twoHopTotal < bestTotal) {
                    bestTotal = twoHopTotal;
                    best = cat;
                }
            }
        }
        return best;
    }

    private static double dist3d(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = ax - bx;
        double dy = ay - by;
        double dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private boolean isLandmarkInScanRange(Player player, Location eye, Vector look, LandmarkTarget target, double cfgRange) {
        if (target.landmark == RocketDataStore.OrbitLandmark.STATION && isInsideStation(player.getLocation())) {
            return true;
        }
        if (target.landmark == RocketDataStore.OrbitLandmark.EDEN_BIODOME && isInsideEdenBiodome(player.getLocation())) {
            return true;
        }
        if (target.landmark == RocketDataStore.OrbitLandmark.SATURN_VISTA) {
            double dist = dist3d(eye.getX(), eye.getY(), eye.getZ(), target.x, target.y, target.z);
            if (dist <= target.scanRadius) {
                return true;
            }
            boolean onBridge = isInsideStation(player.getLocation())
                    && player.getLocation().getY() >= 145.0
                    && player.getLocation().getZ() <= -11.0;
            boolean inEva = !isInsideStation(player.getLocation());
            if (onBridge || inEva) {
                Vector toSaturn = new Vector(target.x - eye.getX(), target.y - eye.getY(), target.z - eye.getZ()).normalize();
                return look.dot(toSaturn) >= 0.89;
            }
            return false;
        }

        double effectiveRadius = Math.max(cfgRange, target.scanRadius);
        double dx = eye.getX() - target.x;
        double dy = eye.getY() - target.y;
        double dz = eye.getZ() - target.z;
        return dx * dx + dy * dy + dz * dz <= effectiveRadius * effectiveRadius;
    }

    private boolean discoverLandmark(Player player, RocketDataStore.OrbitLandmark landmark) {
        if (player == null || landmark == null) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        RocketDataStore store = plugin.getDataStore();
        if (!store.markLandmarkDiscovered(uuid, landmark.id())) {
            return false;
        }

        int discovered = countDiscoveredLandmarks(store, uuid);
        int total = RocketDataStore.OrbitLandmark.totalCount();
        boolean restrictedCreative = !plugin.isAdmin(player) && plugin.getRestrictionAdapter().isRestrictedCreative(player);

        if (!restrictedCreative) {
            giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(2));
            store.incrementMeteorsMined(uuid, 2);
        }
        store.saveIfDirtySync();

        plugin.getSoundUtil().playScannerPing(player, true);
        Location fxPos = player.getLocation().add(0.0, 1.2, 0.0);
        player.getWorld().spawnParticle(Particle.END_ROD, fxPos, 28, 0.9, 0.8, 0.9, 0.07);
        player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, fxPos, 20, 0.8, 0.7, 0.8, 0.06);

        String title = landmarkTitle(player, landmark);
        player.showTitle(Title.title(
                Component.text(tr(player, "✦ Landmark Discovered ✦", "✦ Объект изучен ✦"), ChatUi.CYAN),
                Component.text(title, ChatUi.GOLD),
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2800), Duration.ofMillis(700))
        ));

        player.sendMessage(ChatUi.header("✦", tr(player, "Orbit Atlas", "Атлас Орбиты"), tr(player, "New Discovery", "Новое открытие")));
        player.sendMessage(ChatUi.rail(tr(player, "Landmark", "Объект"), title, ChatUi.GOLD));
        player.sendMessage(ChatUi.rail(tr(player, "Notes", "Заметка"), landmarkDescription(player, landmark), ChatUi.SAND));
        if (!restrictedCreative) {
            player.sendMessage(ChatUi.rail(tr(player, "Reward", "Награда"),
                    tr(player, "+2 Orbital Meteor Shards", "+2 Осколка орбитального метеорита"), ChatUi.MINT));
        }
        player.sendMessage(ChatUi.rail(tr(player, "Atlas Progress", "Прогресс Атласа"), discovered + " / " + total, ChatUi.CYAN));
        if (discovered >= total && !store.hasClaimedAtlasCompletion(uuid)) {
            player.sendMessage(ChatUi.rail(tr(player, "Completion", "Завершение"),
                    tr(player, "All " + total + " landmarks discovered! Claim your reward in /arsenal orbit atlas",
                            "Все " + total + " объектов открыты! Заберите награду в /arsenal orbit atlas"), ChatUi.GOLD));
        }
        return true;
    }

    private static int countDiscoveredLandmarks(RocketDataStore store, UUID uuid) {
        int count = 0;
        for (RocketDataStore.OrbitLandmark lm : RocketDataStore.OrbitLandmark.values()) {
            if (store.isLandmarkDiscovered(uuid, lm.id())) {
                count++;
            }
        }
        return count;
    }

    private LandmarkTarget findNearestUndiscoveredLandmark(UUID uuid, Location from) {
        RocketDataStore store = plugin.getDataStore();
        LandmarkTarget best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LandmarkTarget target : LANDMARK_TARGETS) {
            if (store.isLandmarkDiscovered(uuid, target.landmark.id())) {
                continue;
            }
            double dx = target.x - from.getX();
            double dy = target.y - from.getY();
            double dz = target.z - from.getZ();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = target;
            }
        }
        return best;
    }

    private static String computeRelativeArrow(Location eye, LandmarkTarget target) {
        double dx = target.x - eye.getX();
        double dz = target.z - eye.getZ();
        double targetAngleDeg = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = (targetAngleDeg - eye.getYaw()) % 360.0;
        if (rel > 180.0) rel -= 360.0;
        if (rel < -180.0) rel += 360.0;

        if (rel >= -22.5 && rel < 22.5) return "↑";
        if (rel >= 22.5 && rel < 67.5) return "↗";
        if (rel >= 67.5 && rel < 112.5) return "→";
        if (rel >= 112.5 && rel < 157.5) return "↘";
        if (rel >= 157.5 || rel < -157.5) return "↓";
        if (rel >= -157.5 && rel < -112.5) return "↙";
        if (rel >= -112.5 && rel < -67.5) return "←";
        return "↖";
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3D Station / Landmark Visuals & 4-Layer Satellite Anti-Cloning
    // ─────────────────────────────────────────────────────────────────────

    private void respawnAllOrbitVisuals(World world) {
        if (world == null) {
            return;
        }
        clearOrbitVisuals();
        purgeOrbitTaggedEntities(world);

        spawnDropPodVisuals(world);
        spawnCargoTerminalVisual(world, true);
        spawnAtlasTerminalVisual(world, true);
        spawnStationInfoDisplays(world);
        spawnReactorAndForgeVisuals(world, true);
        spawnBridgeVisuals(world, true);
        spawnSatellites(world);

        ensureFarPoiVisualsLoaded(world);
    }

    private void ensureOrbitVisualsAlive(World world) {
        if (world == null || sectorBuilder.isBuilding()) {
            return;
        }
        List<Player> players = world.getPlayers();
        boolean nearStation = isNearAnyPlayer(players, 0.5, 0.5, POI_ACTIVE_RADIUS_SQ);

        if (nearStation) {
            boolean podsAlive = dropPodVisuals.size() == OrbitalSectorBuilder.getDropPodBays().size();
            if (podsAlive) {
                for (RocketModelRig.DropPodStationVisual v : dropPodVisuals) {
                    if (v == null || !v.isAlive()) {
                        podsAlive = false;
                        break;
                    }
                }
            }
            if (!podsAlive && world.isChunkLoaded(0, -2) && world.isChunkLoaded(-1, -2)) {
                removeDropPodVisuals();
                spawnDropPodVisuals(world);
            }

            if ((cargoTerminalRig == null || !cargoTerminalRig.isAlive()) && world.isChunkLoaded(0, -2)) {
                spawnCargoTerminalVisual(world, false);
            }
            if ((atlasTerminalRig == null || !atlasTerminalRig.isAlive()) && world.isChunkLoaded(0, 0)) {
                spawnAtlasTerminalVisual(world, false);
            }
            if ((dockingConsoleDisplay == null || !dockingConsoleDisplay.isValid()) && world.isChunkLoaded(0, 1)) {
                spawnDockingConsoleDisplay(world);
            }
            if ((airlockSignDisplay == null || !airlockSignDisplay.isValid()) && world.isChunkLoaded(1, 0)) {
                spawnAirlockSignDisplay(world);
            }
            if ((transitSignDisplay == null || !transitSignDisplay.isValid()) && world.isChunkLoaded(-1, 0)) {
                spawnTransitSignDisplay(world);
            }
            if ((raceStartSignDisplay == null || !raceStartSignDisplay.isValid()) && world.isChunkLoaded(2, -1)) {
                spawnRaceStartSignDisplay(world);
            }

            if ((reactorCoreVisual == null || !reactorCoreVisual.isAlive()
                    || astroForgeRig == null || !astroForgeRig.isAlive())
                    && world.isChunkLoaded(-1, 0)) {
                spawnReactorAndForgeVisuals(world, false);
            }

            if ((hologlobeVisual == null || !hologlobeVisual.isAlive()
                    || bridgeConsoleRig == null || !bridgeConsoleRig.isAlive())
                    && world.isChunkLoaded(0, -1) && world.isChunkLoaded(0, -2)) {
                spawnBridgeVisuals(world, false);
            }

            ensureSatellitesForStation(world);
        } else if (!isNearAnyPlayer(players, 0.5, 0.5, POI_DESPAWN_RADIUS_SQ)) {
            if (hasAnySatelliteSlot()) {
                removeSatellites();
            }
            purgeOrbitSatelliteEntities(world);
        }

        ensureFarPoiVisualsLoaded(world);
    }

    private static boolean isNearAnyPlayer(List<Player> players, double x, double z, double maxDistSq) {
        if (players == null || players.isEmpty()) {
            return false;
        }
        for (Player p : players) {
            if (p == null || !p.isOnline()) {
                continue;
            }
            Location pl = p.getLocation();
            double dx = pl.getX() - x;
            double dz = pl.getZ() - z;
            if (dx * dx + dz * dz <= maxDistSq) {
                return true;
            }
        }
        return false;
    }

    private void ensureFarPoiVisualsLoaded(World world) {
        List<Player> players = world.getPlayers();
        spawnMeteorDruseVisuals(world, players);
        spawnCatapultVisuals(world, players);
        spawnGreatGeodeVisuals(world, players);
        spawnCrater7Visuals(world, players);
        spawnKryosCometVisuals(world, players);
        spawnVoidAnomalyVisuals(world, players);
        spawnApolloProvingGroundVisuals(world, players);
        spawnEden9Visuals(world, players);
        spawnZaryaCruiserVisuals(world, players);
        spawnEchoMonolithVisuals(world, players);
        spawnMirrorObservatoryVisuals(world, players);
    }

    private void spawnDropPodVisuals(World world) {
        for (OrbitalSectorBuilder.DropPodBaySpec spec : OrbitalSectorBuilder.getDropPodBays()) {
            Location loc = spec.toLocation(world);
            Chunk ch = world.getChunkAt(loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
            if (!ch.isLoaded()) {
                ch.load(true);
            }
            RocketModelRig.DropPodStationVisual visual = RocketModelRig.DropPodStationVisual.spawn(loc, spec.yaw(), spec.index());
            dropPodVisuals.add(visual);
            UUID interId = visual.getInteractionUuid();
            if (interId != null) {
                dropPodInteractions.add(interId);
            }
        }
    }

    private void spawnCargoTerminalVisual(World world, boolean forceLoad) {
        if (cargoTerminalRig != null) {
            cargoTerminalRig.remove();
            cargoTerminalRig = null;
        }
        int cx = Location.locToBlock(OrbitalSectorBuilder.CARGO_TERMINAL_X) >> 4;
        int cz = Location.locToBlock(OrbitalSectorBuilder.CARGO_TERMINAL_Z) >> 4;
        if (!forceLoad && !world.isChunkLoaded(cx, cz)) {
            return;
        }
        Chunk ch = world.getChunkAt(cx, cz);
        if (!ch.isLoaded()) ch.load(true);

        Location base = new Location(world, OrbitalSectorBuilder.CARGO_TERMINAL_X, OrbitalSectorBuilder.CARGO_TERMINAL_Y, OrbitalSectorBuilder.CARGO_TERMINAL_Z);
        Location holoLoc = new Location(world, OrbitalSectorBuilder.CARGO_TERMINAL_X, OrbitalSectorBuilder.CARGO_TERMINAL_Y + 1.38, OrbitalSectorBuilder.CARGO_TERMINAL_Z);
        RocketModelRig.FxMeshHandle holo = RocketModelRig.spawnConsoleHolo(plugin, holoLoc, 0.0f, 1.05f);
        Interaction hitbox = spawnTaggedInteraction(world, base, 1.7f, 2.5f);
        org.bukkit.entity.TextDisplay label = spawnStationLabel(
                world,
                base.clone().add(0.0, 3.05, 0.0),
                Component.text(trWorld("✦ Cargo Bay · Orbit -> Surface", "✦ Грузовой шлюз «Орбита → Земля»"), ChatUi.GOLD)
                        .append(Component.newline())
                        .append(Component.text(trWorld("▶ Right-Click · Send Cargo Pod", "▶ ПКМ · Отправить капсулу игроку"), ChatUi.CYAN)),
                250
        );
        this.cargoTerminalRig = new InteractiveStationRig(null, holo, hitbox, label);
    }

    private void spawnAtlasTerminalVisual(World world, boolean forceLoad) {
        if (atlasTerminalRig != null) {
            atlasTerminalRig.remove();
            atlasTerminalRig = null;
        }
        int cx = Location.locToBlock(OrbitalSectorBuilder.ATLAS_TERMINAL_X) >> 4;
        int cz = Location.locToBlock(OrbitalSectorBuilder.ATLAS_TERMINAL_Z) >> 4;
        if (!forceLoad && !world.isChunkLoaded(cx, cz)) {
            return;
        }
        Chunk ch = world.getChunkAt(cx, cz);
        if (!ch.isLoaded()) ch.load(true);

        Location base = new Location(world, OrbitalSectorBuilder.ATLAS_TERMINAL_X, OrbitalSectorBuilder.ATLAS_TERMINAL_Y, OrbitalSectorBuilder.ATLAS_TERMINAL_Z);
        Location holoLoc = new Location(world, OrbitalSectorBuilder.ATLAS_TERMINAL_X, OrbitalSectorBuilder.ATLAS_TERMINAL_Y + 1.38, OrbitalSectorBuilder.ATLAS_TERMINAL_Z);
        RocketModelRig.FxMeshHandle holo = RocketModelRig.spawnConsoleHolo(plugin, holoLoc, 45.0f, 1.05f);
        Interaction hitbox = spawnTaggedInteraction(world, base, 1.8f, 2.5f);
        org.bukkit.entity.TextDisplay label = spawnStationLabel(
                world,
                base.clone().add(0.0, 3.05, 0.0),
                Component.text(trWorld("✦ Orbit Atlas & Scanner", "✦ Атлас и Сканер Орбиты"), ChatUi.CYAN)
                        .append(Component.newline())
                        .append(Component.text(trWorld("▶ Right-Click · Atlas (11 landmarks) & Scanner", "▶ ПКМ · Атлас (11 объектов) и сканер"), ChatUi.GOLD)),
                260
        );
        this.atlasTerminalRig = new InteractiveStationRig(null, holo, hitbox, label);
    }

    private void spawnReactorAndForgeVisuals(World world, boolean forceLoad) {
        int rCx = Location.locToBlock(OrbitalSectorBuilder.REACTOR_CORE_X) >> 4;
        int rCz = Location.locToBlock(OrbitalSectorBuilder.REACTOR_CORE_Z) >> 4;
        int fCx = Location.locToBlock(OrbitalSectorBuilder.ASTRO_FORGE_X) >> 4;
        int fCz = Location.locToBlock(OrbitalSectorBuilder.ASTRO_FORGE_Z) >> 4;

        if (forceLoad || world.isChunkLoaded(rCx, rCz)) {
            if (reactorCoreVisual != null) {
                reactorCoreVisual.remove();
            }
            reactorLabelDisplay = disposeDisplay(reactorLabelDisplay);
            Chunk ch = world.getChunkAt(rCx, rCz);
            if (!ch.isLoaded()) ch.load(true);
            Location coreLoc = new Location(world, OrbitalSectorBuilder.REACTOR_CORE_X, OrbitalSectorBuilder.REACTOR_CORE_Y, OrbitalSectorBuilder.REACTOR_CORE_Z);
            this.reactorCoreVisual = RocketModelRig.ReactorCoreVisual.spawn(coreLoc);
            this.reactorLabelDisplay = spawnStationLabel(
                    world,
                    coreLoc.clone().add(0.0, 1.85, 0.0),
                    Component.text(trWorld("✦ Helios Fusion Reactor", "✦ Термоядерный реактор «Гелиос»"), ChatUi.CYAN)
                            .append(Component.newline())
                            .append(Component.text(trWorld("│ Magnetic Containment · 100%", "│ Магнитное удержание · 100%"), ChatUi.MINT)),
                    250
            );
        }

        if (forceLoad || world.isChunkLoaded(fCx, fCz)) {
            astroForgeRig = disposeRig(astroForgeRig);
            Chunk ch = world.getChunkAt(fCx, fCz);
            if (!ch.isLoaded()) ch.load(true);
            Location forgeLoc = new Location(world, OrbitalSectorBuilder.ASTRO_FORGE_X, OrbitalSectorBuilder.ASTRO_FORGE_Y, OrbitalSectorBuilder.ASTRO_FORGE_Z);
            Location holoLoc = new Location(world, OrbitalSectorBuilder.ASTRO_FORGE_X, OrbitalSectorBuilder.ASTRO_FORGE_Y + 1.02, OrbitalSectorBuilder.ASTRO_FORGE_Z);
            RocketModelRig.FxMeshHandle holo = RocketModelRig.spawnConsoleHolo(plugin, holoLoc, 0.0f, 1.05f);
            Interaction hitbox = spawnTaggedInteraction(world, forgeLoc, 1.8f, 2.5f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    forgeLoc.clone().add(0.0, 2.70, 0.0),
                    Component.text(trWorld("✦ Orbital Astro-Forge", "✦ Орбитальный синтезатор"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Craft & Recharge Modules", "▶ ПКМ · Ковка и зарядка модулей"), ChatUi.CYAN)),
                    260
            );
            this.astroForgeRig = new InteractiveStationRig(null, holo, hitbox, label);
        }
    }

    private void spawnBridgeVisuals(World world, boolean forceLoad) {
        int gCx = Location.locToBlock(OrbitalSectorBuilder.HOLOGLOBE_X) >> 4;
        int gCz = Location.locToBlock(OrbitalSectorBuilder.HOLOGLOBE_Z) >> 4;
        int bCx = Location.locToBlock(OrbitalSectorBuilder.BRIDGE_CONSOLE_X) >> 4;
        int bCz = Location.locToBlock(OrbitalSectorBuilder.BRIDGE_CONSOLE_Z) >> 4;

        if (forceLoad || world.isChunkLoaded(gCx, gCz)) {
            if (hologlobeVisual != null) {
                hologlobeVisual.remove();
            }
            Chunk ch = world.getChunkAt(gCx, gCz);
            if (!ch.isLoaded()) ch.load(true);
            this.hologlobeVisual = RocketModelRig.HologlobeVisual.spawn(
                    new Location(world, OrbitalSectorBuilder.HOLOGLOBE_X, OrbitalSectorBuilder.HOLOGLOBE_Y + 0.30, OrbitalSectorBuilder.HOLOGLOBE_Z)
            );
        }

        if (forceLoad || world.isChunkLoaded(bCx, bCz)) {
            bridgeConsoleRig = disposeRig(bridgeConsoleRig);
            Chunk ch = world.getChunkAt(bCx, bCz);
            if (!ch.isLoaded()) ch.load(true);
            Location bridgeLoc = new Location(world, OrbitalSectorBuilder.BRIDGE_CONSOLE_X, OrbitalSectorBuilder.BRIDGE_CONSOLE_Y, OrbitalSectorBuilder.BRIDGE_CONSOLE_Z);
            Location holoLoc = new Location(world, OrbitalSectorBuilder.BRIDGE_CONSOLE_X, OrbitalSectorBuilder.BRIDGE_CONSOLE_Y + 1.38, OrbitalSectorBuilder.BRIDGE_CONSOLE_Z);
            RocketModelRig.FxMeshHandle holo = RocketModelRig.spawnConsoleHolo(plugin, holoLoc, 0.0f, 1.15f);
            Interaction hitbox = spawnTaggedInteraction(world, bridgeLoc, 2.1f, 2.5f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    bridgeLoc.clone().add(0.0, 3.20, 0.0),
                    Component.text(trWorld("▋ " + stationName() + " Command Console", "▋ Пульт ЦУП «" + stationName() + "»"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Telemetry, Atlas & Salute", "▶ ПКМ · Телеметрия, Атлас и салют"), ChatUi.CYAN)),
                    270
            );
            this.bridgeConsoleRig = new InteractiveStationRig(null, holo, hitbox, label);
        }
    }

    private void spawnGreatGeodeVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.GEODE_X + 0.5, OrbitalSectorBuilder.GEODE_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.GEODE_X + 0.5, OrbitalSectorBuilder.GEODE_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                for (PoiCrystalVisual v : new ArrayList<>(geodeResonatorVisuals.values())) {
                    removePoiCrystal(v, geodeResonatorInteractions);
                }
                geodeResonatorVisuals.clear();
                geodeCoreRig = disposeRig(geodeCoreRig);
            }
            return;
        }
        for (OrbitalSectorBuilder.PoiNodeSpec res : OrbitalSectorBuilder.getGeodeResonators()) {
            PoiCrystalVisual existing = geodeResonatorVisuals.get(res.id());
            if (existing != null && existing.isAlive()) {
                continue;
            }
            int cx = res.blockX() >> 4;
            int cz = res.blockZ() >> 4;
            if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }
            if (existing != null) {
                removePoiCrystal(existing, geodeResonatorInteractions);
            }
            Location loc = res.toLocation(world);
            BlockDisplay crystal = spawnDruseCrystal(world, loc.clone().add(0.0, 0.10, 0.0), 1.15f, DRUSE_GLOW_COLOR, 2.2f);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.75f, 2.2f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.35, 0.0),
                    Component.text("✦ " + poiLabel(null, res), ChatUi.CYAN)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Tune Crystal", "▶ ПКМ · Настроить кристалл"), ChatUi.GOLD)),
                    230
            );
            PoiCrystalVisual vis = new PoiCrystalVisual(res, crystal, hitbox, label);
            geodeResonatorVisuals.put(res.id(), vis);
            geodeResonatorInteractions.put(hitbox.getUniqueId(), res);
        }

        int coreCx = Location.locToBlock(OrbitalSectorBuilder.GEODE_CORE_X) >> 4;
        int coreCz = Location.locToBlock(OrbitalSectorBuilder.GEODE_CORE_Z) >> 4;
        if ((geodeCoreRig == null || !geodeCoreRig.isAlive()) && world.isChunkLoaded(coreCx, coreCz)) {
            geodeCoreRig = disposeRig(geodeCoreRig);
            Location loc = new Location(world, OrbitalSectorBuilder.GEODE_CORE_X, OrbitalSectorBuilder.GEODE_CORE_Y, OrbitalSectorBuilder.GEODE_CORE_Z);
            BlockDisplay crystal = spawnDruseCrystal(world, loc.clone().add(0.0, 0.14, 0.0), 1.62f, GEODE_GLOW_COLOR, 2.6f);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 2.1f, 2.5f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.75, 0.0),
                    Component.text(trWorld("✦ Geode Resonance Core", "✦ Резонансное Ядро Жеоды"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Harvest 3–4 Shards (3 resonators)", "▶ ПКМ · Сбор 3–4 осколков (3 резонатора)"), ChatUi.MINT)),
                    260
            );
            this.geodeCoreRig = new InteractiveStationRig(crystal, hitbox, label);
        }
    }

    private void spawnCrater7Visuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.DRILL_CONSOLE_X, OrbitalSectorBuilder.DRILL_CONSOLE_Z, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.DRILL_CONSOLE_X, OrbitalSectorBuilder.DRILL_CONSOLE_Z, POI_DESPAWN_RADIUS_SQ)) {
                craterDrillConsoleRig = disposeRig(craterDrillConsoleRig);
            }
            return;
        }
        int cx = Location.locToBlock(OrbitalSectorBuilder.DRILL_CONSOLE_X) >> 4;
        int cz = Location.locToBlock(OrbitalSectorBuilder.DRILL_CONSOLE_Z) >> 4;
        if ((craterDrillConsoleRig == null || !craterDrillConsoleRig.isAlive()) && world.isChunkLoaded(cx, cz)) {
            craterDrillConsoleRig = disposeRig(craterDrillConsoleRig);
            Location loc = new Location(world, OrbitalSectorBuilder.DRILL_CONSOLE_X, OrbitalSectorBuilder.DRILL_CONSOLE_Y, OrbitalSectorBuilder.DRILL_CONSOLE_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.GOLD_BLOCK, 0.44f, GEODE_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.85f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Crater-7 Drill Terminal", "✦ Терминал Бура «Кратер-7»"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Fire Plasma Drill", "▶ ПКМ · Запустить плазменный бур"), ChatUi.CYAN)),
                    260
            );
            this.craterDrillConsoleRig = new InteractiveStationRig(prop, hitbox, label);
        }
    }

    private void spawnKryosCometVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.KRYOS_X + 0.5, OrbitalSectorBuilder.KRYOS_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.KRYOS_X + 0.5, OrbitalSectorBuilder.KRYOS_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                for (PoiCrystalVisual v : new ArrayList<>(kryosBlackBoxVisuals.values())) {
                    removePoiCrystal(v, kryosBlackBoxInteractions);
                }
                kryosBlackBoxVisuals.clear();
                kryosBeaconRig = disposeRig(kryosBeaconRig);
                pioneerProbeRig = disposeRig(pioneerProbeRig);
            }
            return;
        }
        for (OrbitalSectorBuilder.PoiNodeSpec box : OrbitalSectorBuilder.getKryosBlackBoxes()) {
            PoiCrystalVisual existing = kryosBlackBoxVisuals.get(box.id());
            if (existing != null && existing.isAlive()) {
                continue;
            }
            int cx = box.blockX() >> 4;
            int cz = box.blockZ() >> 4;
            if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }
            if (existing != null) {
                removePoiCrystal(existing, kryosBlackBoxInteractions);
            }
            Location loc = box.toLocation(world);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 0.65, 0.0), Material.GOLD_BLOCK, 0.44f, CYAN_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.6f, 2.0f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 1.75, 0.0),
                    Component.text("✦ " + poiLabel(null, box), ChatUi.CYAN)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Read Telemetry", "▶ ПКМ · Считать телеметрию"), ChatUi.GOLD)),
                    240
            );
            PoiCrystalVisual vis = new PoiCrystalVisual(box, prop, hitbox, label);
            kryosBlackBoxVisuals.put(box.id(), vis);
            kryosBlackBoxInteractions.put(hitbox.getUniqueId(), box);
        }

        int bCx = Location.locToBlock(OrbitalSectorBuilder.CRYO_BEACON_X) >> 4;
        int bCz = Location.locToBlock(OrbitalSectorBuilder.CRYO_BEACON_Z) >> 4;
        if ((kryosBeaconRig == null || !kryosBeaconRig.isAlive()) && world.isChunkLoaded(bCx, bCz)) {
            kryosBeaconRig = disposeRig(kryosBeaconRig);
            Location loc = new Location(world, OrbitalSectorBuilder.CRYO_BEACON_X, OrbitalSectorBuilder.CRYO_BEACON_Y, OrbitalSectorBuilder.CRYO_BEACON_Z);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 2.0f, 3.6f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 4.50, 0.0),
                    Component.text(trWorld("✦ Kryos Cryo-Beacon", "✦ Крио-маяк кометы «Криос»"), ChatUi.CYAN)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Trigger Cryo Pulse", "▶ ПКМ · Активировать ледяной импульс"), ChatUi.MINT)),
                    250
            );
            this.kryosBeaconRig = new InteractiveStationRig(null, hitbox, label);
        }

        int pCx = Location.locToBlock(OrbitalSectorBuilder.PROBE_CONSOLE_X) >> 4;
        int pCz = Location.locToBlock(OrbitalSectorBuilder.PROBE_CONSOLE_Z) >> 4;
        if ((pioneerProbeRig == null || !pioneerProbeRig.isAlive()) && world.isChunkLoaded(pCx, pCz)) {
            pioneerProbeRig = disposeRig(pioneerProbeRig);
            Location loc = new Location(world, OrbitalSectorBuilder.PROBE_CONSOLE_X, OrbitalSectorBuilder.PROBE_CONSOLE_Y, OrbitalSectorBuilder.PROBE_CONSOLE_Z);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 2.2f, 3.6f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 4.50, 0.0),
                    Component.text(trWorld("✦ Pioneer-1 Probe · Archive", "✦ Зонд «Пионер-1» · Архив"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Decrypt Flight Log", "▶ ПКМ · Расшифровать бортовой журнал"), ChatUi.CYAN)),
                    250
            );
            this.pioneerProbeRig = new InteractiveStationRig(null, hitbox, label);
        }
    }

    private void spawnVoidAnomalyVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.ANOMALY_CORE_X, OrbitalSectorBuilder.ANOMALY_CORE_Z, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.ANOMALY_CORE_X, OrbitalSectorBuilder.ANOMALY_CORE_Z, POI_DESPAWN_RADIUS_SQ)) {
                if (voidAnomalyCoreHandle != null) {
                    voidAnomalyCoreHandle.remove();
                    voidAnomalyCoreHandle = null;
                }
                voidAnomalyConsoleRig = disposeRig(voidAnomalyConsoleRig);
            }
            return;
        }
        int coreCx = Location.locToBlock(OrbitalSectorBuilder.ANOMALY_CORE_X) >> 4;
        int coreCz = Location.locToBlock(OrbitalSectorBuilder.ANOMALY_CORE_Z) >> 4;
        if ((voidAnomalyCoreHandle == null || !voidAnomalyCoreHandle.isAlive()) && world.isChunkLoaded(coreCx, coreCz)) {
            if (voidAnomalyCoreHandle != null) {
                voidAnomalyCoreHandle.remove();
                voidAnomalyCoreHandle = null;
            }
            Location coreLoc = new Location(world, OrbitalSectorBuilder.ANOMALY_CORE_X, OrbitalSectorBuilder.ANOMALY_CORE_Y, OrbitalSectorBuilder.ANOMALY_CORE_Z);
            this.voidAnomalyCoreHandle = RocketModelRig.FxMeshHandle.spawn(
                    plugin,
                    coreLoc,
                    RocketModelRig.FX_ANOMALY_CORE,
                    Material.CRYING_OBSIDIAN,
                    2.55f,
                    true,
                    6.5f,
                    4
            );
        }

        int cCx = Location.locToBlock(OrbitalSectorBuilder.ANOMALY_CONSOLE_X) >> 4;
        int cCz = Location.locToBlock(OrbitalSectorBuilder.ANOMALY_CONSOLE_Z) >> 4;
        if ((voidAnomalyConsoleRig == null || !voidAnomalyConsoleRig.isAlive()) && world.isChunkLoaded(cCx, cCz)) {
            voidAnomalyConsoleRig = disposeRig(voidAnomalyConsoleRig);
            Location loc = new Location(world, OrbitalSectorBuilder.ANOMALY_CONSOLE_X, OrbitalSectorBuilder.ANOMALY_CONSOLE_Y, OrbitalSectorBuilder.ANOMALY_CONSOLE_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.AMETHYST_BLOCK, 0.44f, DRUSE_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.85f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Anomaly Sensor Console", "✦ Консоль замера Аномалии"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Sample Void Field", "▶ ПКМ · Снять показания Пустоты"), ChatUi.CYAN)),
                    255
            );
            this.voidAnomalyConsoleRig = new InteractiveStationRig(prop, hitbox, label);
        }
    }

    private void spawnApolloProvingGroundVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.APOLLO_X + 0.5, OrbitalSectorBuilder.APOLLO_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.APOLLO_X + 0.5, OrbitalSectorBuilder.APOLLO_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                apolloFinishSignDisplay = disposeDisplay(apolloFinishSignDisplay);
                apolloLeaderboardDisplay = disposeDisplay(apolloLeaderboardDisplay);
                apolloReturnConsoleRig = disposeRig(apolloReturnConsoleRig);
            }
            return;
        }
        int fCx = Location.locToBlock(OrbitalSectorBuilder.APOLLO_FINISH_X) >> 4;
        int fCz = Location.locToBlock(OrbitalSectorBuilder.APOLLO_FINISH_Z) >> 4;
        if ((apolloFinishSignDisplay == null || !apolloFinishSignDisplay.isValid()) && world.isChunkLoaded(fCx, fCz)) {
            apolloFinishSignDisplay = disposeDisplay(apolloFinishSignDisplay);
            Location archTop = new Location(world, OrbitalSectorBuilder.APOLLO_FINISH_X, 155.4, OrbitalSectorBuilder.APOLLO_FINISH_Z);
            this.apolloFinishSignDisplay = spawnStationLabel(
                    world,
                    archTop,
                    Component.text(trWorld("★ Apollo EVA Finish Arch", "★ Финиш трассы EVA «Аполлон»"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("│ Fly through the golden arch", "│ Пролетите сквозь золотую арку"), ChatUi.CYAN)),
                    260
            );
        }

        int bCx = Location.locToBlock(OrbitalSectorBuilder.APOLLO_BOARD_X) >> 4;
        int bCz = Location.locToBlock(OrbitalSectorBuilder.APOLLO_BOARD_Z) >> 4;
        if ((apolloLeaderboardDisplay == null || !apolloLeaderboardDisplay.isValid()) && world.isChunkLoaded(bCx, bCz)) {
            apolloLeaderboardDisplay = disposeDisplay(apolloLeaderboardDisplay);
            Location boardLoc = new Location(
                    world,
                    OrbitalSectorBuilder.APOLLO_BOARD_X,
                    OrbitalSectorBuilder.APOLLO_BOARD_Y,
                    OrbitalSectorBuilder.APOLLO_BOARD_Z,
                    90.0f,
                    0.0f
            );
            this.apolloLeaderboardDisplay = world.spawn(boardLoc, org.bukkit.entity.TextDisplay.class, td -> {
                td.setPersistent(false);
                td.addScoreboardTag(RocketModelRig.FX_TAG);
                td.addScoreboardTag(ORBIT_FX_TAG);
                td.setBillboard(Display.Billboard.FIXED);
                td.setBackgroundColor(PANEL_BG);
                td.setShadowed(true);
                td.setLineWidth(310);
                td.setViewRange(2.4f);
                td.setBrightness(new Display.Brightness(15, 15));
                td.setTransformation(new Transformation(
                        new Vector3f(0.0f, 0.0f, 0.0f),
                        new Quaternionf(),
                        new Vector3f(1.05f, 1.05f, 1.05f),
                        new Quaternionf()
                ));
            });
            refreshApolloLeaderboard();
        }

        int rCx = Location.locToBlock(OrbitalSectorBuilder.APOLLO_RETURN_CONSOLE_X) >> 4;
        int rCz = Location.locToBlock(OrbitalSectorBuilder.APOLLO_RETURN_CONSOLE_Z) >> 4;
        if ((apolloReturnConsoleRig == null || !apolloReturnConsoleRig.isAlive()) && world.isChunkLoaded(rCx, rCz)) {
            apolloReturnConsoleRig = disposeRig(apolloReturnConsoleRig);
            Location loc = new Location(
                    world,
                    OrbitalSectorBuilder.APOLLO_RETURN_CONSOLE_X,
                    OrbitalSectorBuilder.APOLLO_RETURN_CONSOLE_Y,
                    OrbitalSectorBuilder.APOLLO_RETURN_CONSOLE_Z
            );
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.SEA_LANTERN, 0.42f, CYAN_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.8f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Return to Station Airlock", "✦ Возврат на шлюз станции"), ChatUi.CYAN)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Retry Apollo Course", "▶ ПКМ · Повторить заезд «Аполлон»"), ChatUi.GOLD)),
                    255
            );
            this.apolloReturnConsoleRig = new InteractiveStationRig(prop, hitbox, label);
        }
    }

    public void refreshApolloLeaderboard() {
        if (apolloLeaderboardDisplay == null || !apolloLeaderboardDisplay.isValid()) {
            return;
        }
        List<RocketDataStore.RaceEntry> top = plugin.getDataStore().getTopRaceEntries(5);
        Component text = Component.text(trWorld("▋ Top-5 Orbital Pilots · Apollo", "▋ Топ-5 пилотов Орбиты · «Аполлон»"), ChatUi.GOLD);
        if (top.isEmpty()) {
            text = text.append(Component.newline())
                    .append(Component.text("│ ", ChatUi.RAIL))
                    .append(Component.text(trWorld("No recorded runs yet", "Пока нет зафиксированных заездов"), ChatUi.MUTED))
                    .append(Component.newline())
                    .append(Component.text("│ ", ChatUi.RAIL))
                    .append(Component.text(trWorld("Start at Ring #1 outside the EVA Airlock!", "Начните с Кольца #1 у шлюза EVA!"), ChatUi.CYAN));
        } else {
            for (int i = 0; i < top.size(); i++) {
                RocketDataStore.RaceEntry entry = top.get(i);
                TextColor medalColor = switch (i) {
                    case 0 -> PODIUM_GOLD;
                    case 1 -> PODIUM_SILVER;
                    case 2 -> PODIUM_BRONZE;
                    default -> ChatUi.SAND;
                };
                text = text.append(Component.newline())
                        .append(Component.text("│ ", ChatUi.RAIL))
                        .append(Component.text("#" + (i + 1) + " ", medalColor))
                        .append(Component.text(entry.playerName() + " ", NamedTextColor.WHITE))
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(formatRaceTime(entry.bestMillis()), ChatUi.MINT));
            }
        }
        apolloLeaderboardDisplay.text(text);
    }

    private void spawnEden9Visuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                edenConsoleRig = disposeRig(edenConsoleRig);
            }
            return;
        }
        int cx = Location.locToBlock(OrbitalSectorBuilder.EDEN_CONSOLE_X) >> 4;
        int cz = Location.locToBlock(OrbitalSectorBuilder.EDEN_CONSOLE_Z) >> 4;
        if ((edenConsoleRig == null || !edenConsoleRig.isAlive()) && world.isChunkLoaded(cx, cz)) {
            edenConsoleRig = disposeRig(edenConsoleRig);
            Location loc = new Location(world, OrbitalSectorBuilder.EDEN_CONSOLE_X, OrbitalSectorBuilder.EDEN_CONSOLE_Y, OrbitalSectorBuilder.EDEN_CONSOLE_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.EMERALD_BLOCK, 0.44f, MINT_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.9f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Eden-9 Ark Bio-Console", "✦ Био-консоль Ковчега «Эдем-9»"), ChatUi.MINT)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Run Photosynthesis Cycle", "▶ ПКМ · Запустить фотосинтез и нектар"), ChatUi.GOLD)),
                    270
            );
            this.edenConsoleRig = new InteractiveStationRig(prop, hitbox, label);
        }
    }

    private void spawnZaryaCruiserVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.ZARYA_X + 0.5, OrbitalSectorBuilder.ZARYA_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.ZARYA_X + 0.5, OrbitalSectorBuilder.ZARYA_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                zaryaBreaker1Rig = disposeRig(zaryaBreaker1Rig);
                zaryaBreaker2Rig = disposeRig(zaryaBreaker2Rig);
                zaryaVaultRig = disposeRig(zaryaVaultRig);
            }
            return;
        }
        int b1Cx = Location.locToBlock(OrbitalSectorBuilder.ZARYA_BREAKER1_X) >> 4;
        int b1Cz = Location.locToBlock(OrbitalSectorBuilder.ZARYA_BREAKER1_Z) >> 4;
        if ((zaryaBreaker1Rig == null || !zaryaBreaker1Rig.isAlive()) && world.isChunkLoaded(b1Cx, b1Cz)) {
            zaryaBreaker1Rig = disposeRig(zaryaBreaker1Rig);
            Location loc = new Location(world, OrbitalSectorBuilder.ZARYA_BREAKER1_X, OrbitalSectorBuilder.ZARYA_BREAKER1_Y, OrbitalSectorBuilder.ZARYA_BREAKER1_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.GOLD_BLOCK, 0.40f, GEODE_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.85f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("⚡ Breaker #1 · Forward Bridge", "⚡ Рубильник №1 · Носовой отсек"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Route Emergency Power", "▶ ПКМ · Подать аварийное питание"), ChatUi.CYAN)),
                    260
            );
            this.zaryaBreaker1Rig = new InteractiveStationRig(prop, hitbox, label);
        }

        int b2Cx = Location.locToBlock(OrbitalSectorBuilder.ZARYA_BREAKER2_X) >> 4;
        int b2Cz = Location.locToBlock(OrbitalSectorBuilder.ZARYA_BREAKER2_Z) >> 4;
        if ((zaryaBreaker2Rig == null || !zaryaBreaker2Rig.isAlive()) && world.isChunkLoaded(b2Cx, b2Cz)) {
            zaryaBreaker2Rig = disposeRig(zaryaBreaker2Rig);
            Location loc = new Location(world, OrbitalSectorBuilder.ZARYA_BREAKER2_X, OrbitalSectorBuilder.ZARYA_BREAKER2_Y, OrbitalSectorBuilder.ZARYA_BREAKER2_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.WAXED_CUT_COPPER, 0.40f, CYAN_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.85f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("⚡ Breaker #2 · Aft Reactor", "⚡ Рубильник №2 · Кормовой реактор"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Close Thruster Bus", "▶ ПКМ · Замкнуть контур дюз"), ChatUi.CYAN)),
                    260
            );
            this.zaryaBreaker2Rig = new InteractiveStationRig(prop, hitbox, label);
        }

        int vCx = Location.locToBlock(OrbitalSectorBuilder.ZARYA_VAULT_X) >> 4;
        int vCz = Location.locToBlock(OrbitalSectorBuilder.ZARYA_VAULT_Z) >> 4;
        if ((zaryaVaultRig == null || !zaryaVaultRig.isAlive()) && world.isChunkLoaded(vCx, vCz)) {
            zaryaVaultRig = disposeRig(zaryaVaultRig);
            Location loc = new Location(world, OrbitalSectorBuilder.ZARYA_VAULT_X, OrbitalSectorBuilder.ZARYA_VAULT_Y, OrbitalSectorBuilder.ZARYA_VAULT_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.DIAMOND_BLOCK, 0.44f, GEODE_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 2.0f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Zarya Captain's Vault", "✦ Бортовой сейф Капитана «Зари»"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Power both breakers first", "▶ ПКМ · Включите оба рубильника"), ChatUi.MINT)),
                    265
            );
            this.zaryaVaultRig = new InteractiveStationRig(prop, hitbox, label);
        }
    }

    private void spawnEchoMonolithVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.ECHO_X + 0.5, OrbitalSectorBuilder.ECHO_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.ECHO_X + 0.5, OrbitalSectorBuilder.ECHO_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                if (echoMonolithHandle != null) {
                    echoMonolithHandle.remove();
                    echoMonolithHandle = null;
                }
                echoAltarRig = disposeRig(echoAltarRig);
                for (InteractiveStationRig rig : echoObeliskVisuals.values()) {
                    disposeRig(rig);
                }
                echoObeliskVisuals.clear();
                echoObeliskInteractions.clear();
            }
            return;
        }
        int mCx = Location.locToBlock(OrbitalSectorBuilder.ECHO_MONOLITH_X) >> 4;
        int mCz = Location.locToBlock(OrbitalSectorBuilder.ECHO_MONOLITH_Z) >> 4;
        if ((echoMonolithHandle == null || !echoMonolithHandle.isAlive()) && world.isChunkLoaded(mCx, mCz)) {
            if (echoMonolithHandle != null) {
                echoMonolithHandle.remove();
            }
            Location mLoc = new Location(world, OrbitalSectorBuilder.ECHO_MONOLITH_X, OrbitalSectorBuilder.ECHO_MONOLITH_Y, OrbitalSectorBuilder.ECHO_MONOLITH_Z);
            this.echoMonolithHandle = RocketModelRig.FxMeshHandle.spawn(
                    plugin,
                    mLoc,
                    RocketModelRig.FX_MONOLITH,
                    Material.CRYING_OBSIDIAN,
                    2.65f,
                    true,
                    6.5f,
                    4
            );
        }

        int aCx = Location.locToBlock(OrbitalSectorBuilder.ECHO_ALTAR_X) >> 4;
        int aCz = Location.locToBlock(OrbitalSectorBuilder.ECHO_ALTAR_Z) >> 4;
        if ((echoAltarRig == null || !echoAltarRig.isAlive()) && world.isChunkLoaded(aCx, aCz)) {
            echoAltarRig = disposeRig(echoAltarRig);
            Location loc = new Location(world, OrbitalSectorBuilder.ECHO_ALTAR_X, OrbitalSectorBuilder.ECHO_ALTAR_Y, OrbitalSectorBuilder.ECHO_ALTAR_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.AMETHYST_BLOCK, 0.44f, DRUSE_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.9f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Echo Monolith Altar", "✦ Алтарь Монолита «Эхо»"), ChatUi.GOLD)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Begin Echo Memory Trial", "▶ ПКМ · Начать испытание «Эхо Пустоты»"), ChatUi.CYAN)),
                    270
            );
            this.echoAltarRig = new InteractiveStationRig(prop, hitbox, label);
        }

        for (OrbitalSectorBuilder.PoiNodeSpec ob : OrbitalSectorBuilder.getEchoObelisks()) {
            InteractiveStationRig existing = echoObeliskVisuals.get(ob.id());
            if (existing != null && existing.isAlive()) {
                continue;
            }
            int ox = ob.blockX() >> 4;
            int oz = ob.blockZ() >> 4;
            if (!world.isChunkLoaded(ox, oz)) {
                continue;
            }
            if (existing != null) {
                if (existing.hitbox != null) {
                    echoObeliskInteractions.remove(existing.hitbox.getUniqueId());
                }
                existing.remove();
            }
            Location loc = ob.toLocation(world);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.9f, 5.2f);
            TextColor titleColor = echoColorForIndex(ob.nodeIndex());
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 5.85, 0.0),
                    Component.text("✦ " + poiLabel(null, ob), titleColor)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Activate Obelisk", "▶ ПКМ · Активировать обелиск"), ChatUi.SAND)),
                    240
            );
            InteractiveStationRig rig = new InteractiveStationRig(null, hitbox, label);
            echoObeliskVisuals.put(ob.id(), rig);
            echoObeliskInteractions.put(hitbox.getUniqueId(), ob);
        }
    }

    private void spawnMirrorObservatoryVisuals(World world, List<Player> players) {
        if (!isNearAnyPlayer(players, OrbitalSectorBuilder.MIRROR_X + 0.5, OrbitalSectorBuilder.MIRROR_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            if (!isNearAnyPlayer(players, OrbitalSectorBuilder.MIRROR_X + 0.5, OrbitalSectorBuilder.MIRROR_Z + 0.5, POI_DESPAWN_RADIUS_SQ)) {
                mirrorEyepieceRig = disposeRig(mirrorEyepieceRig);
            }
            return;
        }
        int cx = Location.locToBlock(OrbitalSectorBuilder.MIRROR_EYEPIECE_X) >> 4;
        int cz = Location.locToBlock(OrbitalSectorBuilder.MIRROR_EYEPIECE_Z) >> 4;
        if ((mirrorEyepieceRig == null || !mirrorEyepieceRig.isAlive()) && world.isChunkLoaded(cx, cz)) {
            mirrorEyepieceRig = disposeRig(mirrorEyepieceRig);
            Location loc = new Location(world, OrbitalSectorBuilder.MIRROR_EYEPIECE_X, OrbitalSectorBuilder.MIRROR_EYEPIECE_Y, OrbitalSectorBuilder.MIRROR_EYEPIECE_Z);
            BlockDisplay prop = spawnSpinningCubeProp(world, loc.clone().add(0.0, 1.80, 0.0), Material.DIAMOND_BLOCK, 0.44f, CYAN_GLOW_COLOR);
            Interaction hitbox = spawnTaggedInteraction(world, loc, 1.9f, 2.3f);
            org.bukkit.entity.TextDisplay label = spawnStationLabel(
                    world,
                    loc.clone().add(0.0, 2.55, 0.0),
                    Component.text(trWorld("✦ Mirror Telescope Eyepiece", "✦ Окуляр Телескопа «Зеркало»"), ChatUi.CYAN)
                            .append(Component.newline())
                            .append(Component.text(trWorld("▶ Right-Click · Observe Surface & Meteor Shower", "▶ ПКМ · Наблюдение Земли и звездопад"), ChatUi.GOLD)),
                    270
            );
            this.mirrorEyepieceRig = new InteractiveStationRig(prop, hitbox, label);
        }
    }

    private void spawnCatapultVisuals(World world, List<Player> players) {
        for (OrbitalSectorBuilder.CatapultSpec cat : OrbitalSectorBuilder.getCatapults()) {
            double gx = cat.x();
            double gz = cat.z();
            boolean near = isNearAnyPlayer(players, gx, gz, POI_ACTIVE_RADIUS_SQ);
            if (!near) {
                if (!isNearAnyPlayer(players, gx, gz, POI_DESPAWN_RADIUS_SQ)) {
                    disposeDisplay(catapultSigns.remove(cat.id()));
                    RocketModelRig.FxMeshHandle oldRing = catapultRingHandles.remove(cat.id());
                    if (oldRing != null) oldRing.remove();
                }
                continue;
            }
            int cx = cat.blockX() >> 4;
            int cz = cat.blockZ() >> 4;
            if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }

            boolean isGateway = cat.isFrontierGateway();
            float ringScale = isGateway ? 3.65f : 3.25f;
            RocketModelRig.FxMeshHandle existingRing = catapultRingHandles.get(cat.id());
            if (existingRing == null || !existingRing.isAlive()) {
                if (existingRing != null) {
                    existingRing.remove();
                }
                Location center = cat.toCenterLocation(world);
                RocketModelRig.FxMeshHandle ring = RocketModelRig.FxMeshHandle.spawn(
                        plugin,
                        center,
                        RocketModelRig.FX_CATAPULT_RING,
                        isGateway ? Material.GOLD_BLOCK : Material.LIGHT_BLUE_STAINED_GLASS,
                        ringScale,
                        true,
                        6.0f,
                        4
                );
                if (ring != null) {
                    Quaternionf q = RocketModelRig.orientationFromDirection(
                            new Vector3f((float) cat.dirX(), (float) cat.dirY(), (float) cat.dirZ()),
                            0.0f
                    );
                    ring.updatePose(center, ringScale, q);
                    catapultRingHandles.put(cat.id(), ring);
                }
            }

            org.bukkit.entity.TextDisplay existing = catapultSigns.get(cat.id());
            if (existing == null || !existing.isValid()) {
                disposeDisplay(existing);
                Location signLoc = new Location(world, gx, cat.blockY() + (isGateway ? 4.95 : 4.45), gz);
                String lbl = catapultLabel(null, cat);
                Component signText = isGateway
                        ? Component.text(trWorld("✦ Outer Frontier Gateway", "✦ Врата во Внешний Пояс"), ChatUi.GOLD)
                                .append(Component.newline())
                                .append(Component.text("▶ " + lbl, ChatUi.CYAN))
                        : Component.text(trWorld("✦ Gravity Catapult", "✦ Грави-катапульта"), ChatUi.CYAN)
                                .append(Component.newline())
                                .append(Component.text(trWorld("▶ Heading · ", "▶ Курс · ") + lbl, ChatUi.GOLD));
                org.bukkit.entity.TextDisplay td = spawnStationLabel(world, signLoc, signText, 250);
                catapultSigns.put(cat.id(), td);
            }
        }
    }

    // 4-Layer Satellite Anti-Cloning: Layer 1 (fixed slot array) + Layer 2 (chunk-gated reconciliation & orphan sweep)
    private void spawnSatellites(World world) {
        removeSatellites();
        if (world == null || !isNearAnyPlayer(world.getPlayers(), 0.5, 0.5, POI_ACTIVE_RADIUS_SQ)) {
            return;
        }
        purgeOrbitSatelliteEntities(world);
        for (int i = 0; i < SATELLITE_COUNT; i++) {
            Location pos = computeSatelliteLocation(world, i, animStep);
            if (!world.isChunkLoaded(pos.getBlockX() >> 4, pos.getBlockZ() >> 4)) {
                continue;
            }
            satelliteSlots[i] = RocketModelRig.OrbitalSatelliteVisual.spawn(pos);
        }
    }

    private void ensureSatellitesForStation(World world) {
        if (world == null) {
            return;
        }
        boolean anyTrackedAlive = false;
        for (int i = 0; i < SATELLITE_COUNT; i++) {
            if (satelliteSlots[i] != null && satelliteSlots[i].isAlive()) {
                anyTrackedAlive = true;
                break;
            }
        }
        if (!anyTrackedAlive) {
            removeSatellites();
            purgeOrbitSatelliteEntities(world);
        } else {
            sweepOrphanSatellites(world);
        }
        for (int i = 0; i < SATELLITE_COUNT; i++) {
            Location pos = computeSatelliteLocation(world, i, animStep);
            boolean chunkLoaded = world.isChunkLoaded(pos.getBlockX() >> 4, pos.getBlockZ() >> 4);
            RocketModelRig.OrbitalSatelliteVisual sat = satelliteSlots[i];
            if (!chunkLoaded) {
                if (sat != null) {
                    sat.remove();
                    satelliteSlots[i] = null;
                }
                continue;
            }
            if (sat == null || !sat.isAlive()) {
                if (sat != null) {
                    sat.remove();
                }
                satelliteSlots[i] = RocketModelRig.OrbitalSatelliteVisual.spawn(pos);
            }
        }
    }

    private void sweepOrphanSatellites(World world) {
        Set<UUID> tracked = new HashSet<>();
        for (RocketModelRig.OrbitalSatelliteVisual sat : satelliteSlots) {
            if (sat != null && sat.isAlive()) {
                sat.collectEntityUuids(tracked);
            }
        }
        for (Entity entity : world.getEntities()) {
            if (entity.getScoreboardTags().contains(RocketModelRig.ORBIT_SAT_TAG)
                    && !tracked.contains(entity.getUniqueId())) {
                RocketModelRig.safeRemoveEntity(entity);
            }
        }
    }

    private boolean hasAnySatelliteSlot() {
        for (RocketModelRig.OrbitalSatelliteVisual s : satelliteSlots) {
            if (s != null) {
                return true;
            }
        }
        return false;
    }

    private static Location computeSatelliteLocation(World world, int index, int step) {
        double angle = step * 0.014 + (index * 2.0 * Math.PI / SATELLITE_COUNT);
        double x = 0.5 + Math.cos(angle) * SATELLITE_ORBIT_RADIUS;
        double z = 0.5 + Math.sin(angle) * SATELLITE_ORBIT_RADIUS;
        double y = 159.0 + 3.0 * Math.sin(angle * 2.0 + index);
        return new Location(world, x, y, z);
    }

    private void spawnStationInfoDisplays(World world) {
        spawnDockingConsoleDisplay(world);
        spawnAirlockSignDisplay(world);
        spawnTransitSignDisplay(world);
        if (world.isChunkLoaded(2, -1)) {
            spawnRaceStartSignDisplay(world);
        }
    }

    private void spawnDockingConsoleDisplay(World world) {
        dockingConsoleDisplay = disposeDisplay(dockingConsoleDisplay);
        Chunk ch = world.getChunkAt(0, 1);
        if (!ch.isLoaded()) ch.load(true);
        Location loc = new Location(
                world,
                OrbitalSectorBuilder.CONSOLE_DISPLAY_X,
                OrbitalSectorBuilder.CONSOLE_DISPLAY_Y,
                OrbitalSectorBuilder.CONSOLE_DISPLAY_Z,
                180.0f,
                0.0f
        );
        this.dockingConsoleDisplay = world.spawn(loc, org.bukkit.entity.TextDisplay.class, td -> {
            td.setPersistent(false);
            td.addScoreboardTag(RocketModelRig.FX_TAG);
            td.addScoreboardTag(ORBIT_FX_TAG);
            td.setBillboard(Display.Billboard.FIXED);
            td.setBackgroundColor(PANEL_BG);
            td.setShadowed(true);
            td.setLineWidth(340);
            td.setViewRange(1.8f);
            td.setBrightness(new Display.Brightness(15, 15));
            td.setTransformation(new Transformation(
                    new Vector3f(0.0f, 0.0f, 0.0f),
                    new Quaternionf(),
                    new Vector3f(0.82f, 0.82f, 0.82f),
                    new Quaternionf()
            ));
        });
        updateDockingConsoleText(world);
    }

    private void updateDockingConsoleText(World world) {
        if (dockingConsoleDisplay == null || !dockingConsoleDisplay.isValid() || world == null) {
            return;
        }
        int crewCount = world.getPlayers().size();
        int evacCost = plugin.getForgeCostEvacBeacon();
        String st = stationName();
        Component text = Component.text(trWorld("▋ " + st + " Orbital Station", "▋ Орбитальная станция «" + st + "»"), ChatUi.GOLD)
                .append(Component.newline())
                .append(Component.text("│ ", ChatUi.RAIL))
                .append(Component.text(trWorld("In Orbit ", "На орбите "), ChatUi.SAND))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(crewCount + trWorld(" crew", " чел."), NamedTextColor.WHITE))
                .append(Component.newline())
                .append(Component.text("│ ", ChatUi.RAIL))
                .append(Component.text(trWorld("Drop Pod Bay (-Z) ", "Отсек капсул (-Z) "), ChatUi.SAND))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(trWorld("Free Surface Return", "Бесплатный возврат на Землю"), ChatUi.MINT))
                .append(Component.newline())
                .append(Component.text("│ ", ChatUi.RAIL))
                .append(Component.text(trWorld("Evac Beacon ", "Маяк возврата "), ChatUi.SAND))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(trWorld(
                        "Astro-Forge (Lower Deck · " + evacCost + " shards)",
                        "Астро-кузня (Нижняя палуба · " + evacCost + " " + pluralShardsRu(evacCost) + ")"), ChatUi.GOLD))
                .append(Component.newline())
                .append(Component.text("│ ", ChatUi.RAIL))
                .append(Component.text(trWorld("EVA Airlock (+X) ", "Шлюз EVA (+X) "), ChatUi.SAND))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(trWorld("Catapults, 9 Landmarks & Frontier", "Катапульты, 9 локаций и Фронтир"), ChatUi.CYAN))
                .append(Component.newline())
                .append(Component.text("│ ", ChatUi.RAIL))
                .append(Component.text(trWorld("Open Frontier ", "Базы во Фронтире "), ChatUi.SAND))
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(trWorld("R >= 385 · 20,000x20,000 Space Belt", "R >= 385 · 20 000×20 000 Фронтир"), NamedTextColor.WHITE));
        dockingConsoleDisplay.text(text);
    }

    private void spawnAirlockSignDisplay(World world) {
        airlockSignDisplay = disposeDisplay(airlockSignDisplay);
        Chunk ch = world.getChunkAt(1, 0);
        if (!ch.isLoaded()) ch.load(true);
        Location loc = new Location(world, OrbitalSectorBuilder.AIRLOCK_SIGN_X, OrbitalSectorBuilder.AIRLOCK_SIGN_Y, OrbitalSectorBuilder.AIRLOCK_SIGN_Z);
        this.airlockSignDisplay = spawnStationLabel(
                world,
                loc,
                Component.text(trWorld("✦ Open Space EVA Airlock", "✦ Шлюз в открытый космос"), ChatUi.CYAN)
                        .append(Component.newline())
                        .append(Component.text(trWorld("▶ Sneak — RCS Pack · Catapults ahead", "▶ Shift — ранец RCS · Катапульты вокруг"), ChatUi.GOLD)),
                280
        );
    }

    private void spawnTransitSignDisplay(World world) {
        transitSignDisplay = disposeDisplay(transitSignDisplay);
        Chunk ch = world.getChunkAt(-1, 0);
        if (!ch.isLoaded()) ch.load(true);
        Location loc = new Location(world, OrbitalSectorBuilder.TRANSIT_SIGN_X, OrbitalSectorBuilder.TRANSIT_SIGN_Y, OrbitalSectorBuilder.TRANSIT_SIGN_Z);
        this.transitSignDisplay = spawnStationLabel(
                world,
                loc,
                Component.text(trWorld("▋ Station Decks", "▋ Палубы станции"), ChatUi.GOLD)
                        .append(Component.newline())
                        .append(Component.text(trWorld("▲ North · Command Bridge", "▲ Север · Командный мостик ЦУП"), ChatUi.CYAN))
                        .append(Component.newline())
                        .append(Component.text(trWorld("▼ South · Reactor & Astro-Forge", "▼ Юг · Реактор и Астро-кузня"), ChatUi.MINT)),
                260
        );
    }

    private void spawnRaceStartSignDisplay(World world) {
        raceStartSignDisplay = disposeDisplay(raceStartSignDisplay);
        List<OrbitalSectorBuilder.BoostRingSpec> rings = OrbitalSectorBuilder.getRaceRings();
        if (rings.isEmpty()) {
            return;
        }
        OrbitalSectorBuilder.BoostRingSpec first = rings.get(0);
        Location loc = new Location(world, first.x(), first.blockY() + 4.35, first.z());
        this.raceStartSignDisplay = spawnStationLabel(
                world,
                loc,
                Component.text(trWorld("✦ Apollo EVA Race Start", "✦ Старт трассы «Аполлон»"), ChatUi.GOLD)
                        .append(Component.newline())
                        .append(Component.text(trWorld("▶ Fly through 10 rings on the clock", "▶ Пролетите 10 колец на время"), ChatUi.MINT)),
                245
        );
    }

    private static BlockDisplay spawnSpinningCubeProp(World world, Location loc, Material mat, float scale, Color glowColor) {
        return world.spawn(loc, BlockDisplay.class, bd -> {
            bd.setBlock(Bukkit.createBlockData(mat));
            bd.setPersistent(false);
            bd.addScoreboardTag(RocketModelRig.FX_TAG);
            bd.addScoreboardTag(ORBIT_FX_TAG);
            bd.setBrightness(new Display.Brightness(15, 15));
            bd.setInterpolationDuration(4);
            if (glowColor != null) {
                bd.setGlowing(true);
                bd.setGlowColorOverride(glowColor);
            }
            bd.setTransformation(buildCenteredCubeTransform(scale, 0.0f, 0.0f));
        });
    }

    private static BlockDisplay spawnDruseCrystal(World world, Location loc, float scale, Color glowColor, float viewRange) {
        return world.spawn(loc, BlockDisplay.class, bd -> {
            bd.setBlock(Bukkit.createBlockData(Material.AMETHYST_CLUSTER));
            bd.setPersistent(false);
            bd.addScoreboardTag(RocketModelRig.FX_TAG);
            bd.addScoreboardTag(ORBIT_FX_TAG);
            bd.setGlowing(true);
            bd.setGlowColorOverride(glowColor);
            bd.setBrightness(new Display.Brightness(15, 15));
            bd.setViewRange(viewRange);
            bd.setInterpolationDuration(4);
            bd.setTransformation(buildDruseTransformation(scale, 0.0f, 0.0f));
        });
    }

    private static Interaction spawnTaggedInteraction(World world, Location loc, float width, float height) {
        return world.spawn(loc, Interaction.class, inter -> {
            inter.setPersistent(false);
            inter.addScoreboardTag(RocketModelRig.FX_TAG);
            inter.addScoreboardTag(ORBIT_FX_TAG);
            inter.setInteractionWidth(width);
            inter.setInteractionHeight(height);
            inter.setResponsive(true);
        });
    }

    private static org.bukkit.entity.TextDisplay spawnStationLabel(World world, Location loc, Component text, int lineWidth) {
        return world.spawn(loc, org.bukkit.entity.TextDisplay.class, td -> {
            td.setPersistent(false);
            td.addScoreboardTag(RocketModelRig.FX_TAG);
            td.addScoreboardTag(ORBIT_FX_TAG);
            td.setBillboard(Display.Billboard.CENTER);
            td.setBackgroundColor(PANEL_BG);
            td.setShadowed(true);
            td.setLineWidth(lineWidth);
            td.setViewRange(1.75f);
            td.setBrightness(new Display.Brightness(15, 15));
            td.setTransformation(new Transformation(
                    new Vector3f(0.0f, 0.0f, 0.0f),
                    new Quaternionf(),
                    new Vector3f(0.80f, 0.80f, 0.80f),
                    new Quaternionf()
            ));
            td.text(text);
        });
    }

    private void spawnMeteorDruseVisuals(World world, List<Player> players) {
        BlockData clusterData = Bukkit.createBlockData(Material.AMETHYST_CLUSTER);
        for (OrbitalSectorBuilder.AsteroidPlacement node : OrbitalSectorBuilder.getFeaturedMeteorNodes()) {
            double nx = node.druseX() + 0.5;
            double nz = node.druseZ() + 0.5;
            if (!isNearAnyPlayer(players, nx, nz, POI_ACTIVE_RADIUS_SQ)) {
                if (!isNearAnyPlayer(players, nx, nz, POI_DESPAWN_RADIUS_SQ)) {
                    MeteorDruseVisual old = meteorDruses.remove(node.nodeId());
                    if (old != null) {
                        removeMeteorDruse(old);
                    }
                }
                continue;
            }
            MeteorDruseVisual existing = meteorDruses.get(node.nodeId());
            if (existing != null && existing.isAlive()) {
                continue;
            }
            int cx = node.druseX() >> 4;
            int cz = node.druseZ() >> 4;
            if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }
            if (existing != null) {
                removeMeteorDruse(existing);
            }

            Location base = node.toDruseLocation(world);
            BlockDisplay crystal = world.spawn(base.clone().add(0.0, 0.12, 0.0), BlockDisplay.class, bd -> {
                bd.setBlock(clusterData);
                bd.setPersistent(false);
                bd.addScoreboardTag(RocketModelRig.FX_TAG);
                bd.addScoreboardTag(ORBIT_FX_TAG);
                bd.setGlowing(true);
                bd.setGlowColorOverride(DRUSE_GLOW_COLOR);
                bd.setBrightness(new Display.Brightness(15, 15));
                bd.setViewRange(2.4f);
                bd.setInterpolationDuration(4);
                bd.setTransformation(buildDruseTransformation(1.25f, 0.0f, 0.0f));
            });

            Interaction hitbox = spawnTaggedInteraction(world, base, 1.65f, 1.95f);

            org.bukkit.entity.TextDisplay label = world.spawn(base.clone().add(0.0, 2.05, 0.0), org.bukkit.entity.TextDisplay.class, td -> {
                td.setPersistent(false);
                td.addScoreboardTag(RocketModelRig.FX_TAG);
                td.addScoreboardTag(ORBIT_FX_TAG);
                td.setBillboard(Display.Billboard.CENTER);
                td.setBackgroundColor(DRUSE_BG);
                td.setShadowed(true);
                td.setLineWidth(220);
                td.setViewRange(1.4f);
                td.setBrightness(new Display.Brightness(15, 15));
                td.setTransformation(new Transformation(
                        new Vector3f(0.0f, 0.0f, 0.0f),
                        new Quaternionf(),
                        new Vector3f(0.76f, 0.76f, 0.76f),
                        new Quaternionf()
                ));
                td.text(Component.text(trWorld("✦ Meteorite Crystal Druse", "✦ Метеоритная друза"), ChatUi.CYAN)
                        .append(Component.newline())
                        .append(Component.text(trWorld("▶ Right-Click · Harvest Shard", "▶ ПКМ · Собрать осколок"), ChatUi.GOLD)));
            });

            MeteorDruseVisual visual = new MeteorDruseVisual(node, crystal, hitbox, label);
            meteorDruses.put(node.nodeId(), visual);
            meteorInteractions.put(hitbox.getUniqueId(), node);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Main 2-Tick & 4-Tick Animation Loop (0 CPU when world is empty)
    // ─────────────────────────────────────────────────────────────────────

    private void tickOrbitVisualsAndCourse() {
        animStep++;
        World orbitWorld = getOrbitWorld();
        if (orbitWorld == null) {
            return;
        }
        List<Player> players = orbitWorld.getPlayers();
        if (players.isEmpty()) {
            if (activeDrillSequence != null) {
                cancelActiveDrillSequence();
            }
            if (activeEdenCycle != null) {
                cancelActiveEdenCycle();
            }
            if (!activeEvacBeacons.isEmpty()) {
                clearActiveEvacBeacons();
            }
            if (!activeShootingStars.isEmpty()) {
                activeShootingStars.clear();
            }
            if (hasAnySatelliteSlot()) {
                removeSatellites();
                purgeOrbitSatelliteEntities(orbitWorld);
            }
            return;
        }

        checkEvaRaceAndFinish(orbitWorld);
        checkGravityCatapults(orbitWorld);
        tickActiveDrillSequence(orbitWorld);
        tickActiveEdenCycle(orbitWorld);
        tickActiveEvacBeacons(orbitWorld);
        tickShootingStars(orbitWorld);
        if (animStep % 240 == 0) {
            spawnShootingStarBurst(players);
        }

        if ((animStep & 1) != 0) {
            return;
        }

        int animFrame = animStep >> 1;
        if (animFrame % 5 == 0) {
            ensureOrbitVisualsAlive(orbitWorld);
        }
        if (animFrame % 10 == 0) {
            updateDockingConsoleText(orbitWorld);
        }

        float angleRad = animFrame * 0.11f;
        boolean nearStation = isNearAnyPlayer(players, 0.5, 0.5, POI_ACTIVE_RADIUS_SQ);

        if (nearStation) {
            if (reactorCoreVisual != null && reactorCoreVisual.isAlive()) {
                reactorCoreVisual.tickAnimation(angleRad);
                if ((animFrame % 4) == 0) {
                    Location core = reactorCoreVisual.getOrigin();
                    if (core != null) {
                        orbitWorld.spawnParticle(Particle.END_ROD, core, 2, 0.65, 0.65, 0.65, 0.015);
                        orbitWorld.spawnParticle(Particle.ELECTRIC_SPARK, core, 3, 0.55, 0.55, 0.55, 0.05);
                    }
                }
            }
            if (hologlobeVisual != null && hologlobeVisual.isAlive()) {
                hologlobeVisual.tickAnimation(angleRad);
            }

            for (int i = 0; i < SATELLITE_COUNT; i++) {
                RocketModelRig.OrbitalSatelliteVisual sat = satelliteSlots[i];
                if (sat == null) {
                    continue;
                }
                if (!sat.isAlive()) {
                    sat.remove();
                    satelliteSlots[i] = null;
                    continue;
                }
                Location curPos = computeSatelliteLocation(orbitWorld, i, animStep);
                if (!orbitWorld.isChunkLoaded(curPos.getBlockX() >> 4, curPos.getBlockZ() >> 4)) {
                    sat.remove();
                    satelliteSlots[i] = null;
                    continue;
                }
                Location nextPos = computeSatelliteLocation(orbitWorld, i, animStep + 4);
                Vector tangent = nextPos.toVector().subtract(curPos.toVector());
                float bank = 0.22f * (float) Math.sin(angleRad * 0.6f + i);
                boolean strobe = ((animFrame + i * 3) % 8) < 2;
                sat.updateOrbitPose(curPos, tangent, bank, strobe);
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.GEODE_X + 0.5, OrbitalSectorBuilder.GEODE_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            animateCrystalProp(geodeCoreRig, 1.62f, angleRad, 0.7f);
            int resIdx = 0;
            for (PoiCrystalVisual vis : geodeResonatorVisuals.values()) {
                if (vis.isAlive()) {
                    double ph = animFrame * 0.24 + resIdx * 1.1;
                    vis.prop.setInterpolationDelay(0);
                    vis.prop.setInterpolationDuration(4);
                    vis.prop.setTransformation(buildDruseTransformation(
                            1.15f + (float) (Math.sin(ph) * 0.12),
                            (float) (Math.sin(ph * 0.85) * 0.08),
                            (float) ((animFrame * 0.10 + resIdx) % (Math.PI * 2.0))
                    ));
                }
                resIdx++;
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.DRILL_CONSOLE_X, OrbitalSectorBuilder.DRILL_CONSOLE_Z, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(craterDrillConsoleRig, 0.44f, angleRad, 2.0f);
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.KRYOS_X + 0.5, OrbitalSectorBuilder.KRYOS_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            int boxIdx = 0;
            for (PoiCrystalVisual vis : kryosBlackBoxVisuals.values()) {
                if (vis.isAlive()) {
                    double ph = animFrame * 0.20 + boxIdx * 1.3;
                    vis.prop.setInterpolationDelay(0);
                    vis.prop.setInterpolationDuration(4);
                    vis.prop.setTransformation(buildCenteredCubeTransform(
                            0.44f,
                            (float) (Math.sin(ph) * 0.08),
                            (float) ((animFrame * 0.11 + boxIdx) % (Math.PI * 2.0))
                    ));
                }
                boxIdx++;
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.ANOMALY_CORE_X, OrbitalSectorBuilder.ANOMALY_CORE_Z, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(voidAnomalyConsoleRig, 0.44f, angleRad, 2.8f);
            if (voidAnomalyCoreHandle != null && voidAnomalyCoreHandle.isAlive()) {
                float pulse = 2.50f + 0.24f * (float) Math.sin(angleRad * 1.35f);
                Quaternionf q = new Quaternionf()
                        .rotateY(angleRad * 0.85f)
                        .rotateX(angleRad * 0.42f)
                        .rotateZ(0.35f * (float) Math.sin(angleRad * 0.5f));
                voidAnomalyCoreHandle.updatePose(null, pulse, q);
                if ((animFrame % 3) == 0) {
                    Location coreLoc = voidAnomalyCoreHandle.getLocation();
                    if (coreLoc != null) {
                        orbitWorld.spawnParticle(Particle.REVERSE_PORTAL, coreLoc, 8, 2.2, 2.2, 2.2, 0.08);
                        orbitWorld.spawnParticle(Particle.DUST, coreLoc, 5, 2.4, 2.4, 2.4, 0.0, ANOMALY_DUST);
                        orbitWorld.spawnParticle(Particle.END_ROD, coreLoc, 3, 1.8, 1.8, 1.8, 0.02);
                    }
                }
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.APOLLO_X + 0.5, OrbitalSectorBuilder.APOLLO_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(apolloReturnConsoleRig, 0.42f, angleRad, 3.6f);
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(edenConsoleRig, 0.44f, angleRad, 4.1f);
            if ((animFrame % 4) == 0) {
                Location canopy = new Location(orbitWorld, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Y + 6.5, OrbitalSectorBuilder.EDEN_Z + 0.5);
                orbitWorld.spawnParticle(Particle.CHERRY_LEAVES, canopy, 4, 5.2, 1.6, 5.2, 0.02);
                orbitWorld.spawnParticle(Particle.SPORE_BLOSSOM_AIR, canopy, 2, 4.5, 1.2, 4.5, 0.01);
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.ZARYA_X + 0.5, OrbitalSectorBuilder.ZARYA_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(zaryaBreaker1Rig, 0.40f, angleRad, 4.7f);
            animateCubeProp(zaryaBreaker2Rig, 0.40f, angleRad, 5.2f);
            animateCubeProp(zaryaVaultRig, 0.44f, angleRad, 5.7f);
            if ((animFrame % 4) == 0) {
                Location breach = new Location(orbitWorld, OrbitalSectorBuilder.ZARYA_X + 0.5, OrbitalSectorBuilder.ZARYA_Y + 0.5, OrbitalSectorBuilder.ZARYA_Z + 0.5);
                orbitWorld.spawnParticle(Particle.ELECTRIC_SPARK, breach, 5, 2.5, 2.0, 2.5, 0.04);
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.ECHO_X + 0.5, OrbitalSectorBuilder.ECHO_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(echoAltarRig, 0.44f, angleRad, 6.2f);
            if (echoMonolithHandle != null && echoMonolithHandle.isAlive()) {
                double bobY = 0.24 * Math.sin(angleRad * 0.85f);
                float pulseScale = 2.65f + 0.08f * (float) Math.sin(angleRad * 1.15f);
                Location hoverLoc = new Location(
                        orbitWorld,
                        OrbitalSectorBuilder.ECHO_MONOLITH_X,
                        OrbitalSectorBuilder.ECHO_MONOLITH_Y + bobY,
                        OrbitalSectorBuilder.ECHO_MONOLITH_Z
                );
                Quaternionf q = new Quaternionf()
                        .rotateY(angleRad * 0.46f)
                        .rotateZ(0.05f * (float) Math.sin(angleRad * 0.6f));
                echoMonolithHandle.updatePose(hoverLoc, pulseScale, q);
                if ((animFrame % 3) == 0) {
                    orbitWorld.spawnParticle(Particle.REVERSE_PORTAL, hoverLoc, 6, 1.5, 2.4, 1.5, 0.06);
                    orbitWorld.spawnParticle(Particle.END_ROD, hoverLoc, 3, 1.4, 2.2, 1.4, 0.02);
                }
            }
        }

        if (isNearAnyPlayer(players, OrbitalSectorBuilder.MIRROR_X + 0.5, OrbitalSectorBuilder.MIRROR_Z + 0.5, POI_ACTIVE_RADIUS_SQ)) {
            animateCubeProp(mirrorEyepieceRig, 0.44f, angleRad, 6.8f);
        }

        int catIdx = 0;
        for (OrbitalSectorBuilder.CatapultSpec cat : OrbitalSectorBuilder.getCatapults()) {
            RocketModelRig.FxMeshHandle handle = catapultRingHandles.get(cat.id());
            if (handle != null && handle.isAlive()
                    && isNearAnyPlayer(players, cat.x(), cat.z(), POI_ACTIVE_RADIUS_SQ)) {
                float roll = angleRad * 0.72f + catIdx * 0.6f;
                Quaternionf q = RocketModelRig.orientationFromDirection(
                        new Vector3f((float) cat.dirX(), (float) cat.dirY(), (float) cat.dirZ()),
                        roll
                );
                handle.updatePose(null, cat.isFrontierGateway() ? 3.65f : 3.25f, q);
                if (((animFrame + catIdx) % 5) == 0) {
                    Location cLoc = cat.toCenterLocation(orbitWorld);
                    orbitWorld.spawnParticle(Particle.END_ROD, cLoc, 2, 1.4, 1.4, 1.4, 0.015);
                }
            }
            catIdx++;
        }

        double phase = animFrame * 0.22;
        int idx = 0;
        for (MeteorDruseVisual druse : meteorDruses.values()) {
            if (!druse.isAlive()
                    || !isNearAnyPlayer(players, druse.node.druseX() + 0.5, druse.node.druseZ() + 0.5, POI_ACTIVE_RADIUS_SQ)) {
                idx++;
                continue;
            }
            double localPhase = phase + idx * 0.7;
            float scale = 1.20f + (float) (Math.sin(localPhase) * 0.14);
            float bobY = (float) (Math.sin(localPhase * 0.85) * 0.09);
            float rotY = (float) ((animFrame * 0.09 + idx * 0.5) % (Math.PI * 2.0));
            druse.crystal.setInterpolationDelay(0);
            druse.crystal.setInterpolationDuration(4);
            druse.crystal.setTransformation(buildDruseTransformation(scale, bobY, rotY));

            if ((animFrame + idx) % 6 == 0) {
                Location sparkLoc = druse.node.toDruseLocation(orbitWorld).add(0.0, 0.85, 0.0);
                orbitWorld.spawnParticle(Particle.END_ROD, sparkLoc, 1, 0.45, 0.45, 0.45, 0.01);
            }
            idx++;
        }
    }

    private static void animateCubeProp(InteractiveStationRig rig, float scale, float angleRad, float phaseOffset) {
        if (rig == null || rig.prop == null || !rig.prop.isValid()) {
            return;
        }
        rig.prop.setInterpolationDelay(0);
        rig.prop.setInterpolationDuration(4);
        rig.prop.setTransformation(buildCenteredCubeTransform(
                scale,
                0.06f * (float) Math.sin(angleRad * 1.4f + phaseOffset),
                angleRad * 0.8f + phaseOffset
        ));
    }

    private static void animateCrystalProp(InteractiveStationRig rig, float baseScale, float angleRad, float phaseOffset) {
        if (rig == null || rig.prop == null || !rig.prop.isValid()) {
            return;
        }
        rig.prop.setInterpolationDelay(0);
        rig.prop.setInterpolationDuration(4);
        rig.prop.setTransformation(buildDruseTransformation(
                baseScale + 0.07f * (float) Math.sin(angleRad * 1.6f + phaseOffset),
                0.07f * (float) Math.sin(angleRad * 1.2f + phaseOffset),
                angleRad * 0.9f + phaseOffset
        ));
    }

    private void spawnShootingStarBurst(List<Player> players) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double anchorX = 0.0;
        double anchorZ = 0.0;
        if (players != null && !players.isEmpty()) {
            Player anchor = players.get(rnd.nextInt(players.size()));
            if (anchor != null && anchor.isOnline()) {
                anchorX = anchor.getLocation().getX();
                anchorZ = anchor.getLocation().getZ();
            }
        }
        int count = 1 + rnd.nextInt(3);
        for (int i = 0; i < count; i++) {
            double startAngle = rnd.nextDouble(0.0, Math.PI * 2.0);
            double dist = rnd.nextDouble(45.0, 140.0);
            double sx = anchorX + Math.cos(startAngle) * dist;
            double sz = anchorZ + Math.sin(startAngle) * dist;
            double sy = rnd.nextDouble(210.0, 240.0);
            double headAngle = startAngle + Math.PI + rnd.nextDouble(-0.45, 0.45);
            double speed = rnd.nextDouble(3.6, 4.9);
            activeShootingStars.add(new ShootingStar(
                    sx, sy, sz,
                    Math.cos(headAngle) * speed,
                    rnd.nextDouble(-0.35, -0.08),
                    Math.sin(headAngle) * speed,
                    18
            ));
        }
    }

    private void tickShootingStars(World world) {
        if (activeShootingStars.isEmpty()) {
            return;
        }
        Iterator<ShootingStar> it = activeShootingStars.iterator();
        while (it.hasNext()) {
            ShootingStar star = it.next();
            star.x += star.vx;
            star.y += star.vy;
            star.z += star.vz;
            star.stepsLeft--;

            for (int sub = 0; sub < 3; sub++) {
                double frac = sub / 3.0;
                double px = star.x - star.vx * frac;
                double py = star.y - star.vy * frac;
                double pz = star.z - star.vz * frac;
                world.spawnParticle(Particle.END_ROD, px, py, pz, 2, 0.08, 0.08, 0.08, 0.01);
                world.spawnParticle(Particle.FIREWORK, px, py, pz, 1, 0.05, 0.05, 0.05, 0.0);
            }
            if (star.stepsLeft <= 0) {
                it.remove();
            }
        }
    }

    private static Transformation buildDruseTransformation(float scale, float bobY, float rotY) {
        Quaternionf rot = new Quaternionf().rotateY(rotY);
        Vector3f half = new Vector3f(-0.5f * scale, 0.0f, -0.5f * scale);
        rot.transform(half);
        half.y += bobY;
        return new Transformation(half, rot, new Vector3f(scale, scale, scale), new Quaternionf());
    }

    private static Transformation buildCenteredCubeTransform(float scale, float bobY, float rotY) {
        Quaternionf rot = new Quaternionf().rotateY(rotY).rotateX(0.35f);
        Vector3f half = new Vector3f(-0.5f * scale, -0.5f * scale, -0.5f * scale);
        rot.transform(half);
        half.y += bobY;
        return new Transformation(half, rot, new Vector3f(scale, scale, scale), new Quaternionf());
    }

    private void removeDropPodVisuals() {
        for (RocketModelRig.DropPodStationVisual v : dropPodVisuals) {
            if (v != null) {
                UUID interId = v.getInteractionUuid();
                if (interId != null) {
                    dropPodInteractions.remove(interId);
                }
                v.remove();
            }
        }
        dropPodVisuals.clear();
        dropPodInteractions.clear();
    }

    private void removeSatellites() {
        for (int i = 0; i < SATELLITE_COUNT; i++) {
            RocketModelRig.OrbitalSatelliteVisual s = satelliteSlots[i];
            if (s != null) {
                s.remove();
                satelliteSlots[i] = null;
            }
        }
    }

    private void removeMeteorDruse(MeteorDruseVisual v) {
        if (v == null) {
            return;
        }
        if (v.hitbox != null) {
            meteorInteractions.remove(v.hitbox.getUniqueId());
            RocketModelRig.safeRemoveEntity(v.hitbox);
        }
        RocketModelRig.safeRemoveEntity(v.crystal);
        RocketModelRig.safeRemoveEntity(v.label);
    }

    private static void removePoiCrystal(PoiCrystalVisual v, Map<UUID, OrbitalSectorBuilder.PoiNodeSpec> lookup) {
        if (v == null) {
            return;
        }
        if (v.hitbox != null) {
            lookup.remove(v.hitbox.getUniqueId());
            RocketModelRig.safeRemoveEntity(v.hitbox);
        }
        RocketModelRig.safeRemoveEntity(v.prop);
        RocketModelRig.safeRemoveEntity(v.label);
    }

    private void cancelActiveDrillSequence() {
        ActiveDrillSequence seq = this.activeDrillSequence;
        this.activeDrillSequence = null;
        if (seq != null && seq.beamHandle != null) {
            seq.beamHandle.remove();
        }
    }

    private void cancelActiveEdenCycle() {
        this.activeEdenCycle = null;
    }

    private void clearOrbitVisuals() {
        cancelActiveDrillSequence();
        cancelActiveEdenCycle();
        clearActiveEvacBeacons();
        removeDropPodVisuals();
        removeSatellites();
        for (MeteorDruseVisual v : new ArrayList<>(meteorDruses.values())) {
            removeMeteorDruse(v);
        }
        meteorDruses.clear();
        meteorInteractions.clear();

        for (PoiCrystalVisual v : new ArrayList<>(geodeResonatorVisuals.values())) {
            removePoiCrystal(v, geodeResonatorInteractions);
        }
        geodeResonatorVisuals.clear();
        geodeResonatorInteractions.clear();

        for (PoiCrystalVisual v : new ArrayList<>(kryosBlackBoxVisuals.values())) {
            removePoiCrystal(v, kryosBlackBoxInteractions);
        }
        kryosBlackBoxVisuals.clear();
        kryosBlackBoxInteractions.clear();

        for (InteractiveStationRig rig : echoObeliskVisuals.values()) {
            disposeRig(rig);
        }
        echoObeliskVisuals.clear();
        echoObeliskInteractions.clear();

        for (org.bukkit.entity.TextDisplay td : catapultSigns.values()) {
            RocketModelRig.safeRemoveEntity(td);
        }
        catapultSigns.clear();

        for (RocketModelRig.FxMeshHandle handle : catapultRingHandles.values()) {
            if (handle != null) {
                handle.remove();
            }
        }
        catapultRingHandles.clear();

        if (voidAnomalyCoreHandle != null) {
            voidAnomalyCoreHandle.remove();
            voidAnomalyCoreHandle = null;
        }
        if (echoMonolithHandle != null) {
            echoMonolithHandle.remove();
            echoMonolithHandle = null;
        }
        if (reactorCoreVisual != null) {
            reactorCoreVisual.remove();
            reactorCoreVisual = null;
        }
        reactorLabelDisplay = disposeDisplay(reactorLabelDisplay);
        if (hologlobeVisual != null) {
            hologlobeVisual.remove();
            hologlobeVisual = null;
        }

        bridgeConsoleRig = disposeRig(bridgeConsoleRig);
        astroForgeRig = disposeRig(astroForgeRig);
        cargoTerminalRig = disposeRig(cargoTerminalRig);
        atlasTerminalRig = disposeRig(atlasTerminalRig);
        geodeCoreRig = disposeRig(geodeCoreRig);
        craterDrillConsoleRig = disposeRig(craterDrillConsoleRig);
        kryosBeaconRig = disposeRig(kryosBeaconRig);
        pioneerProbeRig = disposeRig(pioneerProbeRig);
        voidAnomalyConsoleRig = disposeRig(voidAnomalyConsoleRig);
        apolloReturnConsoleRig = disposeRig(apolloReturnConsoleRig);
        edenConsoleRig = disposeRig(edenConsoleRig);
        zaryaBreaker1Rig = disposeRig(zaryaBreaker1Rig);
        zaryaBreaker2Rig = disposeRig(zaryaBreaker2Rig);
        zaryaVaultRig = disposeRig(zaryaVaultRig);
        echoAltarRig = disposeRig(echoAltarRig);
        mirrorEyepieceRig = disposeRig(mirrorEyepieceRig);

        dockingConsoleDisplay = disposeDisplay(dockingConsoleDisplay);
        airlockSignDisplay = disposeDisplay(airlockSignDisplay);
        transitSignDisplay = disposeDisplay(transitSignDisplay);
        raceStartSignDisplay = disposeDisplay(raceStartSignDisplay);
        apolloFinishSignDisplay = disposeDisplay(apolloFinishSignDisplay);
        apolloLeaderboardDisplay = disposeDisplay(apolloLeaderboardDisplay);
    }

    private static InteractiveStationRig disposeRig(InteractiveStationRig rig) {
        if (rig != null) {
            rig.remove();
        }
        return null;
    }

    private static org.bukkit.entity.TextDisplay disposeDisplay(org.bukkit.entity.TextDisplay td) {
        if (td != null) {
            RocketModelRig.safeRemoveEntity(td);
        }
        return null;
    }

    private static void purgeOrbitTaggedEntities(World world) {
        if (world == null) {
            return;
        }
        for (Entity entity : world.getEntities()) {
            Set<String> tags = entity.getScoreboardTags();
            if (tags.contains(ORBIT_FX_TAG)
                    || tags.contains(RocketModelRig.FX_TAG)
                    || tags.contains(RocketModelRig.ORBIT_SAT_TAG)) {
                RocketModelRig.safeRemoveEntity(entity);
            }
        }
    }

    private static void purgeOrbitSatelliteEntities(World world) {
        if (world == null) {
            return;
        }
        for (Entity entity : world.getEntities()) {
            if (entity.getScoreboardTags().contains(RocketModelRig.ORBIT_SAT_TAG)) {
                RocketModelRig.safeRemoveEntity(entity);
            }
        }
    }

    private Set<UUID> collectAllTrackedOrbitEntityUuids() {
        Set<UUID> tracked = new HashSet<>();
        for (RocketModelRig.DropPodStationVisual v : dropPodVisuals) {
            if (v != null) {
                v.collectEntityUuids(tracked);
                UUID id = v.getInteractionUuid();
                if (id != null) tracked.add(id);
            }
        }
        for (RocketModelRig.OrbitalSatelliteVisual sat : satelliteSlots) {
            if (sat != null) sat.collectEntityUuids(tracked);
        }
        for (MeteorDruseVisual v : meteorDruses.values()) {
            if (v.crystal != null) tracked.add(v.crystal.getUniqueId());
            if (v.hitbox != null) tracked.add(v.hitbox.getUniqueId());
            if (v.label != null) tracked.add(v.label.getUniqueId());
        }
        for (PoiCrystalVisual v : geodeResonatorVisuals.values()) {
            if (v.prop != null) tracked.add(v.prop.getUniqueId());
            if (v.hitbox != null) tracked.add(v.hitbox.getUniqueId());
            if (v.label != null) tracked.add(v.label.getUniqueId());
        }
        for (PoiCrystalVisual v : kryosBlackBoxVisuals.values()) {
            if (v.prop != null) tracked.add(v.prop.getUniqueId());
            if (v.hitbox != null) tracked.add(v.hitbox.getUniqueId());
            if (v.label != null) tracked.add(v.label.getUniqueId());
        }
        for (InteractiveStationRig r : echoObeliskVisuals.values()) {
            r.collectUuids(tracked);
        }
        for (org.bukkit.entity.TextDisplay td : catapultSigns.values()) {
            if (td != null) tracked.add(td.getUniqueId());
        }
        for (RocketModelRig.FxMeshHandle h : catapultRingHandles.values()) {
            if (h != null) h.collectEntityUuids(tracked);
        }
        if (voidAnomalyCoreHandle != null) voidAnomalyCoreHandle.collectEntityUuids(tracked);
        if (echoMonolithHandle != null) echoMonolithHandle.collectEntityUuids(tracked);
        if (reactorCoreVisual != null) reactorCoreVisual.collectEntityUuids(tracked);
        if (hologlobeVisual != null) hologlobeVisual.collectEntityUuids(tracked);
        if (activeDrillSequence != null && activeDrillSequence.beamHandle != null) {
            activeDrillSequence.beamHandle.collectEntityUuids(tracked);
        }
        for (ActiveEvacBeacon evac : activeEvacBeacons.values()) {
            if (evac.beaconHandle != null) evac.beaconHandle.collectEntityUuids(tracked);
            if (evac.capsuleHandle != null) evac.capsuleHandle.collectEntityUuids(tracked);
            if (evac.plasmaHandle != null) evac.plasmaHandle.collectEntityUuids(tracked);
            if (evac.hitbox != null) tracked.add(evac.hitbox.getUniqueId());
            if (evac.label != null) tracked.add(evac.label.getUniqueId());
        }
        InteractiveStationRig[] rigs = {
                bridgeConsoleRig, astroForgeRig, cargoTerminalRig, atlasTerminalRig,
                geodeCoreRig, craterDrillConsoleRig, kryosBeaconRig, pioneerProbeRig,
                voidAnomalyConsoleRig, apolloReturnConsoleRig, edenConsoleRig,
                zaryaBreaker1Rig, zaryaBreaker2Rig, zaryaVaultRig, echoAltarRig, mirrorEyepieceRig
        };
        for (InteractiveStationRig r : rigs) {
            if (r != null) r.collectUuids(tracked);
        }
        org.bukkit.entity.TextDisplay[] displays = {
                reactorLabelDisplay, dockingConsoleDisplay, airlockSignDisplay,
                transitSignDisplay, raceStartSignDisplay, apolloFinishSignDisplay, apolloLeaderboardDisplay
        };
        for (org.bukkit.entity.TextDisplay td : displays) {
            if (td != null) tracked.add(td.getUniqueId());
        }
        return tracked;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Interactive Activities (Druses, Geode, Crater-7, Kryos, Anomaly, Eden, Zarya, Echo, Mirror)
    // ─────────────────────────────────────────────────────────────────────

    public boolean isDropPodInteraction(UUID interactionUuid) {
        return interactionUuid != null && dropPodInteractions.contains(interactionUuid);
    }

    public boolean isMeteorNodeInteraction(UUID interactionUuid) {
        return interactionUuid != null && meteorInteractions.containsKey(interactionUuid);
    }

    public boolean handleMeteorHarvest(Player player, UUID interactionUuid) {
        if (player == null || interactionUuid == null) {
            return false;
        }
        OrbitalSectorBuilder.AsteroidPlacement node = meteorInteractions.get(interactionUuid);
        if (node == null) {
            return false;
        }
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return true;
        }

        long remMs = plugin.getDataStore().getAsteroidCooldownRemainingMillis(player.getUniqueId(), node.nodeId());
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "This meteorite crystal druse is still regenerating. Wait ",
                            "Эта кристаллическая друза ещё восстанавливается. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return true;
        }

        long cooldownMs = plugin.getAsteroidCooldownMinutes() * 60_000L;
        plugin.getDataStore().setAsteroidCooldown(player.getUniqueId(), node.nodeId(), cooldownMs);

        int amount = (node.maxShards() > node.minShards())
                ? ThreadLocalRandom.current().nextInt(node.minShards(), node.maxShards() + 1)
                : Math.max(1, node.minShards());

        giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(amount));
        plugin.getDataStore().incrementMeteorsMined(player.getUniqueId(), amount);

        Location druseLoc = node.toDruseLocation(player.getWorld()).add(0.0, 0.7, 0.0);
        plugin.getSoundUtil().playMeteorChime(druseLoc);
        player.getWorld().spawnParticle(Particle.END_ROD, druseLoc, 24, 0.6, 0.6, 0.6, 0.06);
        player.getWorld().spawnParticle(Particle.WITCH, druseLoc, 16, 0.5, 0.5, 0.5, 0.04);
        player.getWorld().spawnParticle(Particle.BLOCK, druseLoc, 14, 0.35, 0.35, 0.35, 0.08,
                Bukkit.createBlockData(Material.AMETHYST_CLUSTER));

        String countSuffix = amount > 1 ? (" ×" + amount) : "";
        player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                .append(Component.text(tr(player, "Harvested ", "Вы добыли "), ChatUi.SAND))
                .append(Component.text(tr(player, "Orbital Meteor Shard", "Осколок орбитального метеорита") + countSuffix, ChatUi.CYAN))
                .append(Component.text("!", ChatUi.SAND)));
        return true;
    }

    private void handleGeodeResonatorClick(Player player, OrbitalSectorBuilder.PoiNodeSpec res) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_GEODE_PUZZLE);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "The Geode crystals are still recovering resonance. Wait ",
                            "Кристаллы Жеоды ещё восстанавливают резонанс. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        suppressTelemetryUntilMs.put(uuid, now + 3_500L);
        GeodePuzzleState state = geodePuzzleStates.get(uuid);
        if (state == null || now > state.windowExpiresMs) {
            state = new GeodePuzzleState(now + GEODE_HARMONY_WINDOW_MS);
            geodePuzzleStates.put(uuid, state);
        }

        state.activatedIds.add(res.id());
        World world = player.getWorld();
        Location resLoc = res.toLocation(world).add(0.0, 1.0, 0.0);
        Location coreLoc = new Location(world, OrbitalSectorBuilder.GEODE_CORE_X, OrbitalSectorBuilder.GEODE_CORE_Y + 1.2, OrbitalSectorBuilder.GEODE_CORE_Z);

        float pitch = switch (res.nodeIndex()) {
            case 1 -> 1.00f;
            case 2 -> 1.26f;
            default -> 1.50f;
        };
        world.playSound(resLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1.25f, pitch);
        world.playSound(resLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.MASTER, 1.15f, pitch);
        spawnParticleBeam(world, resLoc, coreLoc, Particle.END_ROD, 20);
        world.spawnParticle(Particle.WITCH, resLoc, 16, 0.45, 0.45, 0.45, 0.04);

        int count = state.activatedIds.size();
        int total = OrbitalSectorBuilder.getGeodeResonators().size();
        if (count >= total) {
            state.coreUnlockedUntilMs = now + GEODE_CORE_CLAIM_WINDOW_MS;
            state.windowExpiresMs = state.coreUnlockedUntilMs;
            for (OrbitalSectorBuilder.PoiNodeSpec allRes : OrbitalSectorBuilder.getGeodeResonators()) {
                spawnParticleBeam(world, allRes.toLocation(world).add(0.0, 1.0, 0.0), coreLoc, Particle.END_ROD, 24);
                spawnParticleBeam(world, allRes.toLocation(world).add(0.0, 1.0, 0.0), coreLoc, Particle.ELECTRIC_SPARK, 12);
            }
            world.playSound(coreLoc, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.2f, 1.35f);
            world.spawnParticle(Particle.END_ROD, coreLoc, 34, 0.9, 1.0, 0.9, 0.08);
            player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                    .append(Component.text(tr(player, "Geode harmony achieved (3/3)! Right-Click the central ",
                            "Гармония Великой Жеоды достигнута (3/3)! Нажмите ПКМ по центральному "), ChatUi.SAND))
                    .append(Component.text(tr(player, "Resonance Core", "Резонансному Ядру"), ChatUi.GOLD))
                    .append(Component.text(tr(player, " to harvest 3–4 shards!", ", чтобы собрать 3–4 осколка!"), ChatUi.SAND)));
            player.sendActionBar(Component.text(tr(player,
                    "✦ Harmony 3/3 · Right-Click the central Geode Core!",
                    "✦ Гармония 3/3 · Нажмите ПКМ по центральному Ядру Жеоды!"), ChatUi.GOLD));
        } else {
            long secLeft = Math.max(1L, (state.windowExpiresMs - now + 999L) / 1000L);
            player.sendActionBar(Component.text("✦ " + poiLabel(player, res) + " ", ChatUi.CYAN)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(player, "Tuned ", "Настроено ") + count + "/" + total
                            + " (" + secLeft + tr(player, "s)", " с)"), ChatUi.GOLD)));
        }
    }

    private void handleGeodeCoreClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_GEODE_PUZZLE);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "The Resonance Core is discharged. Next harvest in ",
                            "Резонансное Ядро уже разряжено. Следующий сбор через "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        GeodePuzzleState state = geodePuzzleStates.get(uuid);
        int total = OrbitalSectorBuilder.getGeodeResonators().size();
        if (state == null || state.activatedIds.size() < total || now > state.coreUnlockedUntilMs) {
            int cur = (state != null && now <= state.windowExpiresMs) ? state.activatedIds.size() : 0;
            player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                    .append(Component.text(tr(player,
                            "The Core is sealed. Tune all 3 crystal resonators around the chamber within 45s (currently " + cur + "/" + total + ").",
                            "Ядро запечатано. Активируйте все 3 кристальных резонатора по краям зала за 45 сек. (сейчас " + cur + "/" + total + ")."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        geodePuzzleStates.remove(uuid);
        long cooldownMs = plugin.getGeodePuzzleCooldownMinutes() * 60_000L;
        plugin.getDataStore().setActivityCooldown(uuid, ACT_GEODE_PUZZLE, cooldownMs);

        int shards = ThreadLocalRandom.current().nextInt(3, 5);
        giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(shards));
        plugin.getDataStore().incrementMeteorsMined(uuid, shards);
        plugin.getDataStore().saveIfDirtySync();

        World world = player.getWorld();
        Location coreLoc = new Location(world, OrbitalSectorBuilder.GEODE_CORE_X, OrbitalSectorBuilder.GEODE_CORE_Y + 1.2, OrbitalSectorBuilder.GEODE_CORE_Z);
        plugin.getSoundUtil().playMeteorChime(coreLoc);
        world.playSound(coreLoc, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.8f, 1.35f);
        world.spawnParticle(Particle.END_ROD, coreLoc, 40, 1.0, 1.1, 1.0, 0.10);
        world.spawnParticle(Particle.WAX_ON, coreLoc, 22, 0.85, 0.85, 0.85, 0.05);

        player.sendMessage(ChatUi.header("✦", landmarkTitle(player, RocketDataStore.OrbitLandmark.GEODE), tr(player, "Resonance Complete", "Резонанс завершён")));
        player.sendMessage(ChatUi.rail(tr(player, "Yield", "Добыча"),
                "+" + shards + tr(player, " Orbital Meteor Shards", " Осколка орбитального метеорита"), ChatUi.MINT));
        if (!plugin.getDataStore().isLandmarkDiscovered(uuid, RocketDataStore.OrbitLandmark.GEODE.id())) {
            player.sendMessage(ChatUi.rail(tr(player, "Atlas", "Атлас"),
                    tr(player, "Scan the chamber with your Astro Scanner to record it in the Atlas",
                            "Просканируйте зал Космическим сканером для отметки в Атласе"), ChatUi.CYAN));
        }
    }

    private void handleCraterDrillClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        if (activeDrillSequence != null) {
            player.sendMessage(Component.text("▸ ", ChatUi.GOLD)
                    .append(Component.text(tr(player,
                            "The Orbital Plasma Drill is already cycling — wait for completion.",
                            "Плазменный Орбитальный Бур уже выполняет цикл бурения — подождите завершения."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        UUID uuid = player.getUniqueId();
        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_CRATER7_DRILL);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "Crater-7 drill capacitors are cooling. Wait ",
                            "Конденсаторы бура «Кратер-7» остывают. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        World world = player.getWorld();
        long cooldownMs = plugin.getDrillCooldownMinutes() * 60_000L;
        plugin.getDataStore().setActivityCooldown(uuid, ACT_CRATER7_DRILL, cooldownMs);
        suppressTelemetryUntilMs.put(uuid, System.currentTimeMillis() + 9_000L);

        double centerY = (OrbitalSectorBuilder.DRILL_BEAM_TOP_Y + OrbitalSectorBuilder.DRILL_BEAM_BOTTOM_Y) * 0.5;
        Location beamCenter = new Location(world, OrbitalSectorBuilder.DRILL_BEAM_X, centerY, OrbitalSectorBuilder.DRILL_BEAM_Z);
        RocketModelRig.FxMeshHandle beam = RocketModelRig.FxMeshHandle.spawn(
                plugin,
                beamCenter,
                RocketModelRig.FX_DRILL_BEAM,
                Material.ORANGE_STAINED_GLASS,
                1.0f,
                true,
                6.5f,
                2
        );
        this.activeDrillSequence = new ActiveDrillSequence(uuid, beam, 0, 80);

        plugin.getSoundUtil().playLaserDrill(beamCenter, 54.0);
        player.sendMessage(Component.text("▸ ", ChatUi.GOLD)
                .append(Component.text(tr(player,
                        "Crater-7 Orbital Plasma Drill engaged! Core extraction takes 8 seconds.",
                        "Плазменный Орбитальный Бур «Кратер-7» запущен! Бурение породы займёт 8 сек."), ChatUi.SAND)));
    }

    private void tickActiveDrillSequence(World orbitWorld) {
        ActiveDrillSequence seq = this.activeDrillSequence;
        if (seq == null) {
            return;
        }
        seq.step++;

        double topY = OrbitalSectorBuilder.DRILL_BEAM_TOP_Y;
        double botY = OrbitalSectorBuilder.DRILL_BEAM_BOTTOM_Y;
        double fullSpan = topY - botY;
        float ramp = Math.min(1.0f, seq.step / 10.0f);
        float curSpan = Math.max(2.0f, (float) (fullSpan * ramp));
        float sy = curSpan / 3.0f;
        double curCenterY = topY - (curSpan * 0.5);
        float width = 1.65f + 0.28f * (float) Math.sin(seq.step * 0.55f);

        Location beamPos = new Location(orbitWorld, OrbitalSectorBuilder.DRILL_BEAM_X, curCenterY, OrbitalSectorBuilder.DRILL_BEAM_Z);
        if (seq.beamHandle != null && seq.beamHandle.isAlive()) {
            Quaternionf rot = new Quaternionf().rotateY(seq.step * 0.42f);
            seq.beamHandle.updatePose(beamPos, width, sy, width, rot, 2);
        }

        if (seq.step == 25 || seq.step == 52) {
            plugin.getSoundUtil().playLaserDrill(beamPos, 54.0);
        }

        Location pitLoc = new Location(orbitWorld, OrbitalSectorBuilder.DRILL_BEAM_X, botY - 0.5, OrbitalSectorBuilder.DRILL_BEAM_Z);
        orbitWorld.spawnParticle(Particle.LAVA, pitLoc, 5, 0.9, 0.4, 0.9, 0.08);
        orbitWorld.spawnParticle(Particle.FLAME, pitLoc.clone().add(0.0, 1.0, 0.0), 8, 0.85, 1.4, 0.85, 0.06);
        orbitWorld.spawnParticle(Particle.ELECTRIC_SPARK, beamPos, 10, 0.9, curSpan * 0.35, 0.9, 0.06);
        orbitWorld.spawnParticle(Particle.DUST, pitLoc.clone().add(0.0, 2.0, 0.0), 6, 1.1, 1.8, 1.1, 0.0, DRILL_DUST);
        if ((seq.step & 1) == 0) {
            orbitWorld.spawnParticle(Particle.BLOCK, pitLoc.clone().add(0.0, 0.8, 0.0), 10, 0.8, 0.5, 0.8, 0.12,
                    Bukkit.createBlockData(Material.DEEPSLATE));
        }

        Player initiator = Bukkit.getPlayer(seq.initiatorUuid);
        if (initiator != null && initiator.isOnline() && isInOrbitWorld(initiator)) {
            int pct = Math.min(100, (seq.step * 100) / seq.maxSteps);
            initiator.sendActionBar(Component.text(tr(initiator, "✦ Crater-7 Drill ", "✦ Бур «Кратер-7» "), ChatUi.GOLD)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(initiator, "Plasma Extraction · ", "Плазменное бурение · ") + pct + "%", ChatUi.CYAN)));
        }

        if (seq.step >= seq.maxSteps) {
            finishCraterDrillSequence(orbitWorld, seq);
        }
    }

    private void finishCraterDrillSequence(World orbitWorld, ActiveDrillSequence seq) {
        this.activeDrillSequence = null;
        if (seq.beamHandle != null) {
            seq.beamHandle.remove();
        }

        Location pitTop = new Location(orbitWorld, OrbitalSectorBuilder.DRILL_BEAM_X, 148.5, OrbitalSectorBuilder.DRILL_BEAM_Z);
        plugin.getSoundUtil().playStage(pitTop, 42.0);
        plugin.getSoundUtil().playMeteorChime(pitTop);
        orbitWorld.spawnParticle(Particle.END_ROD, pitTop, 36, 1.2, 1.8, 1.2, 0.12);
        orbitWorld.spawnParticle(Particle.FLAME, pitTop, 24, 1.0, 1.2, 1.0, 0.09);

        Player initiator = Bukkit.getPlayer(seq.initiatorUuid);
        if (initiator == null || !initiator.isOnline()) {
            return;
        }
        if (!isInOrbitWorld(initiator) || !checkBasicAccess(initiator)) {
            return;
        }

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int shards = rnd.nextInt(2, 4);
        giveOrDropItem(initiator, plugin.getItemCatalog().createMeteorShard(shards));
        plugin.getDataStore().incrementMeteorsMined(initiator.getUniqueId(), shards);

        int roll = rnd.nextInt(100);
        String bonusLabel;
        ItemStack bonusStack;
        if (roll < 15) {
            bonusStack = new ItemStack(Material.NETHERITE_SCRAP, 1);
            bonusLabel = tr(initiator, "1 Netherite Scrap", "1 Незеритовый лом");
        } else if (roll < 40) {
            bonusStack = plugin.getItemCatalog().createStarFlare(1);
            bonusLabel = tr(initiator, "1 Star Signal Flare", "1 Звёздная сигнальная ракета");
        } else if (roll < 68) {
            int cnt = rnd.nextInt(2, 5);
            bonusStack = new ItemStack(Material.DIAMOND, cnt);
            bonusLabel = cnt + tr(initiator, " Diamonds", " Алмаза");
        } else if (roll < 86) {
            int cnt = rnd.nextInt(5, 9);
            bonusStack = new ItemStack(Material.RAW_GOLD, cnt);
            bonusLabel = cnt + tr(initiator, " Raw Gold", " Рудного золота");
        } else {
            int cnt = rnd.nextInt(6, 11);
            bonusStack = new ItemStack(Material.RAW_IRON, cnt);
            bonusLabel = cnt + tr(initiator, " Raw Iron", " Рудного железа");
        }
        giveOrDropItem(initiator, bonusStack);
        plugin.getDataStore().saveIfDirtySync();

        initiator.sendMessage(ChatUi.header("✦", landmarkTitle(initiator, RocketDataStore.OrbitLandmark.CRATER7_DRILL),
                tr(initiator, "Extraction Complete", "Цикл бурения завершён")));
        initiator.sendMessage(ChatUi.rail(tr(initiator, "Meteorites", "Метеориты"),
                "+" + shards + tr(initiator, " Orbital Meteor Shards", " Осколка орбитального метеорита"), ChatUi.CYAN));
        initiator.sendMessage(ChatUi.rail(tr(initiator, "Core Ore", "Порода кратера"), bonusLabel, ChatUi.MINT));
    }

    private void handleKryosBlackBoxClick(Player player, OrbitalSectorBuilder.PoiNodeSpec box) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Set<String> found = kryosCollectedBoxes.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());
        boolean firstRead = found.add(box.id());
        int count = found.size();
        int total = OrbitalSectorBuilder.getKryosBlackBoxes().size();

        Location loc = box.toLocation(player.getWorld()).add(0.0, 0.7, 0.0);
        plugin.getSoundUtil().playLock(player, loc);
        player.getWorld().spawnParticle(Particle.SNOWFLAKE, loc, 20, 0.55, 0.55, 0.55, 0.04);
        player.getWorld().spawnParticle(Particle.END_ROD, loc, 14, 0.45, 0.45, 0.45, 0.04);

        String st = stationName();
        String excerpt = switch (box.nodeIndex()) {
            case 1 -> tr(player,
                    "\"Breaching the glacial comet shell. Sensors confirm anomalously pure blue ice.\"",
                    "«Входим в ледяную оболочку кометы. Датчики фиксируют аномально чистый синий лёд»");
            case 2 -> tr(player,
                    "\"Found a vertical ice shaft rising to the summit inside the grotto. Signal to " + st + " is fading.\"",
                    "«В центральном гроте обнаружен вертикальный колодец к вершине. Связь со станцией «" + st + "» слабеет»");
            default -> tr(player,
                    "\"Emergency deployment of Pioneer-1 completed on the comet ridge beside the Cryo-Beacon.\"",
                    "«Аварийный сброс зонда «Пионер-1» выполнен на вершине кометы рядом с Крио-маяком»");
        };
        player.sendMessage(ChatUi.header("✦", poiLabel(player, box), landmarkTitle(player, RocketDataStore.OrbitLandmark.KRYOS_COMET)));
        player.sendMessage(ChatUi.rail(tr(player, "Log", "Запись"), excerpt, ChatUi.SAND));
        player.sendMessage(ChatUi.rail(tr(player, "Archive Fragments", "Фрагменты архива"), count + " / " + total
                + (firstRead ? tr(player, " (new entry)", " (новое считывание)") : tr(player, " (already read)", " (уже считано)")), ChatUi.CYAN));
        if (count >= total) {
            player.sendMessage(ChatUi.rail(tr(player, "Next Step", "Следующий шаг"),
                    tr(player, "Ascend the ice shaft to the summit and inspect the Pioneer-1 probe!",
                            "Поднимитесь по ледяному колодцу на вершину к зонду «Пионер-1»!"), ChatUi.GOLD));
        }
    }

    private void handleKryosBeaconClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_KRYOS_BEACON);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "The Kryos Cryo-Beacon is recharging. Wait ",
                            "Крио-маяк кометы «Криос» накапливает заряд. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long cooldownMs = plugin.getCometCooldownMinutes() * 60_000L;
        plugin.getDataStore().setActivityCooldown(uuid, ACT_KRYOS_BEACON, cooldownMs);

        int shards = ThreadLocalRandom.current().nextInt(1, 3);
        giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(shards));
        plugin.getDataStore().incrementMeteorsMined(uuid, shards);
        plugin.getDataStore().saveIfDirtySync();

        World world = player.getWorld();
        Location base = new Location(world, OrbitalSectorBuilder.CRYO_BEACON_X, OrbitalSectorBuilder.CRYO_BEACON_Y + 3.5, OrbitalSectorBuilder.CRYO_BEACON_Z);
        plugin.getSoundUtil().playCryoFreeze(base, 48.0);
        for (int dy = 0; dy <= 22; dy += 2) {
            Location pt = base.clone().add(0.0, dy, 0.0);
            world.spawnParticle(Particle.SNOWFLAKE, pt, 10, 0.55, 0.4, 0.55, 0.03);
            world.spawnParticle(Particle.END_ROD, pt, 6, 0.35, 0.3, 0.35, 0.04);
        }

        player.sendMessage(ChatUi.header("✦", tr(player, "Kryos Cryo-Beacon", "Крио-маяк кометы «Криос»"),
                tr(player, "Pulse Transmitted", "Импульс отправлен")));
        player.sendMessage(ChatUi.rail(tr(player, "Yield", "Добыча"),
                "+" + shards + tr(player, " Orbital Meteor Shards from the cryo-condenser",
                        " Осколка орбитального метеорита из крио-конденсатора"), ChatUi.CYAN));
    }

    private void handlePioneerProbeInteract(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Set<String> boxes = kryosCollectedBoxes.getOrDefault(uuid, Set.of());
        int totalBoxes = OrbitalSectorBuilder.getKryosBlackBoxes().size();
        boolean fullArchive = boxes.size() >= totalBoxes;

        Location probeLoc = new Location(
                player.getWorld(),
                OrbitalSectorBuilder.PROBE_CONSOLE_X,
                OrbitalSectorBuilder.PROBE_CONSOLE_Y + 2.5,
                OrbitalSectorBuilder.PROBE_CONSOLE_Z
        );
        plugin.getSoundUtil().playLock(player, probeLoc);
        plugin.getSoundUtil().playMeteorChime(probeLoc);

        player.sendMessage(ChatUi.header("✦", tr(player, "Pioneer-1 Probe", "Аппарат «Пионер-1»"),
                tr(player, "Kryos Comet Archive", "Архив кометы «Криос»")));
        player.sendMessage(ChatUi.rail(tr(player, "Course", "Курс"),
                tr(player, "Reconnaissance of the Ringed Giant's golden rings",
                        "Разведка колец золотого Кольцевого Гиганта"), ChatUi.SAND));
        player.sendMessage(ChatUi.rail(tr(player, "Entry", "Запись"),
                tr(player, "\"Signal confirmed. Orbital corridor is clear for crewed craft.\"",
                        "«Сигнал принят. Путь для кораблей экипажа открыт»"), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(tr(player, "Black Boxes", "Чёрные ящики"), boxes.size() + " / " + totalBoxes
                + (fullArchive
                        ? tr(player, " (full decryption!)", " (полная расшифровка!)")
                        : tr(player, " (explore the ice tunnel below)", " (осмотрите ледяной туннель под вершиной)")), ChatUi.MINT));

        if (plugin.getDataStore().markClaimedProbe(uuid)) {
            int bonusShards = fullArchive ? 4 : 3;
            giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(bonusShards));
            giveOrDropItem(player, plugin.getItemCatalog().createStarFlare(2));
            plugin.getDataStore().incrementMeteorsMined(uuid, bonusShards);
            plugin.getDataStore().saveIfDirtySync();

            player.getWorld().spawnParticle(Particle.END_ROD, probeLoc, 30, 0.7, 0.7, 0.7, 0.08);
            player.getWorld().spawnParticle(Particle.WAX_ON, probeLoc, 16, 0.6, 0.6, 0.6, 0.05);
            player.sendMessage(ChatUi.rail(tr(player, "Recovered Cache", "Находка"),
                    tr(player, bonusShards + " Meteor Shards & 2 Star Signal Flares!",
                            bonusShards + " осколка метеорита и 2 звёздные сигнальные ракеты!"), ChatUi.GOLD));
        } else {
            player.sendMessage(ChatUi.rail(tr(player, "Cache", "Тайник"),
                    tr(player, "You have already claimed this pioneer's supply pod",
                            "Вы уже забрали памятный контейнер первопроходца"), ChatUi.MUTED));
        }
    }

    private void handleVoidAnomalyConsoleClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        discoverLandmark(player, RocketDataStore.OrbitLandmark.VOID_ANOMALY);

        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_VOID_ANOMALY);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "Void Shard Anomaly sensors are calibrating. Wait ",
                            "Датчики аномалии «Осколок Пустоты» калибруются. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        plugin.getDataStore().setActivityCooldown(uuid, ACT_VOID_ANOMALY, VOID_ANOMALY_COOLDOWN_MS);
        int shards = ThreadLocalRandom.current().nextInt(1, 3);
        giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(shards));
        plugin.getDataStore().incrementMeteorsMined(uuid, shards);
        plugin.getDataStore().saveIfDirtySync();

        World world = player.getWorld();
        Location consoleLoc = new Location(world, OrbitalSectorBuilder.ANOMALY_CONSOLE_X, OrbitalSectorBuilder.ANOMALY_CONSOLE_Y + 1.8, OrbitalSectorBuilder.ANOMALY_CONSOLE_Z);
        Location coreLoc = new Location(world, OrbitalSectorBuilder.ANOMALY_CORE_X, OrbitalSectorBuilder.ANOMALY_CORE_Y, OrbitalSectorBuilder.ANOMALY_CORE_Z);
        plugin.getSoundUtil().playScannerPing(player, true);
        world.playSound(coreLoc, Sound.BLOCK_CONDUIT_ACTIVATE, SoundCategory.MASTER, 1.15f, 0.85f);
        spawnParticleBeam(world, consoleLoc, coreLoc, Particle.END_ROD, 24);
        world.spawnParticle(Particle.REVERSE_PORTAL, coreLoc, 34, 2.2, 2.2, 2.2, 0.12);

        player.sendMessage(ChatUi.header("✦", landmarkTitle(player, RocketDataStore.OrbitLandmark.VOID_ANOMALY),
                tr(player, "Gravitational Field Sample", "Замер гравитационного поля")));
        player.sendMessage(ChatUi.rail(tr(player, "Distortion", "Искажение"),
                tr(player, "4.18 σ · Singularity contour stable", "4.18 σ · Сингулярный контур стабилен"), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(tr(player, "Condensate", "Конденсат"),
                "+" + shards + tr(player, " Orbital Meteor Shards", " Осколка орбитального метеорита"), ChatUi.MINT));
    }

    private void handleEdenConsoleClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        discoverLandmark(player, RocketDataStore.OrbitLandmark.EDEN_BIODOME);

        if (activeEdenCycle != null) {
            player.sendMessage(Component.text("▸ ", ChatUi.MINT)
                    .append(Component.text(tr(player,
                            "Eden-9 Bio-Console is already running a photosynthesis cycle — please wait.",
                            "Био-консоль «Эдем-9» уже выполняет цикл фотосинтеза — подождите завершения."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_EDEN_POLLINATION);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "The Eden-9 Tree of Life is replenishing nectar. Wait ",
                            "Древо жизни Ковчега «Эдем-9» восстанавливает соки. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long cooldownMs = plugin.getEdenCooldownMinutes() * 60_000L;
        plugin.getDataStore().setActivityCooldown(uuid, ACT_EDEN_POLLINATION, cooldownMs);
        suppressTelemetryUntilMs.put(uuid, System.currentTimeMillis() + 7_000L);
        this.activeEdenCycle = new ActiveEdenCycle(uuid, 0, 60);

        World world = player.getWorld();
        Location treeLoc = new Location(world, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Y + 4.0, OrbitalSectorBuilder.EDEN_Z + 0.5);
        world.playSound(treeLoc, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.05f, 1.35f);
        world.playSound(treeLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 1.1f, 1.25f);
        world.spawnParticle(Particle.CHERRY_LEAVES, treeLoc, 34, 6.0, 2.5, 6.0, 0.04);

        player.sendMessage(Component.text("▸ ", ChatUi.MINT)
                .append(Component.text(tr(player,
                        "Eden-9 photosynthesis cycle started! Nectar distillation takes 6 seconds.",
                        "Цикл фотосинтеза Ковчега «Эдем-9» запущен! Созревание нектара займёт 6 сек."), ChatUi.SAND)));
    }

    private void tickActiveEdenCycle(World orbitWorld) {
        ActiveEdenCycle seq = this.activeEdenCycle;
        if (seq == null) {
            return;
        }
        seq.step++;

        Location treeCenter = new Location(orbitWorld, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Y + 5.5, OrbitalSectorBuilder.EDEN_Z + 0.5);
        Location consoleLoc = new Location(orbitWorld, OrbitalSectorBuilder.EDEN_CONSOLE_X, OrbitalSectorBuilder.EDEN_CONSOLE_Y + 1.5, OrbitalSectorBuilder.EDEN_CONSOLE_Z);

        orbitWorld.spawnParticle(Particle.CHERRY_LEAVES, treeCenter, 12, 7.5, 3.2, 7.5, 0.03);
        orbitWorld.spawnParticle(Particle.SPORE_BLOSSOM_AIR, treeCenter, 8, 6.5, 2.5, 6.5, 0.02);
        orbitWorld.spawnParticle(Particle.END_ROD, treeCenter, 4, 2.4, 2.8, 2.4, 0.02);
        if ((seq.step & 1) == 0) {
            orbitWorld.spawnParticle(Particle.HAPPY_VILLAGER, consoleLoc, 5, 1.4, 0.9, 1.4, 0.02);
        }
        if (seq.step == 15 || seq.step == 30 || seq.step == 45) {
            float pitch = 0.95f + (seq.step / 45.0f) * 0.55f;
            orbitWorld.playSound(treeCenter, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.95f, pitch);
        }

        Player initiator = Bukkit.getPlayer(seq.initiatorUuid);
        if (initiator != null && initiator.isOnline() && isInOrbitWorld(initiator)) {
            int pct = Math.min(100, (seq.step * 100) / seq.maxSteps);
            initiator.sendActionBar(Component.text(tr(initiator, "✦ Eden-9 Ark ", "✦ Ковчег «Эдем-9» "), ChatUi.MINT)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(tr(initiator, "Photosynthesis · ", "Фотосинтез · ") + pct + "%", ChatUi.GOLD)));
        }

        if (seq.step >= seq.maxSteps) {
            finishEdenCycle(orbitWorld, seq);
        }
    }

    private void finishEdenCycle(World orbitWorld, ActiveEdenCycle seq) {
        this.activeEdenCycle = null;
        Location consoleLoc = new Location(orbitWorld, OrbitalSectorBuilder.EDEN_CONSOLE_X, OrbitalSectorBuilder.EDEN_CONSOLE_Y + 1.6, OrbitalSectorBuilder.EDEN_CONSOLE_Z);
        Location treeLoc = new Location(orbitWorld, OrbitalSectorBuilder.EDEN_X + 0.5, OrbitalSectorBuilder.EDEN_Y + 5.0, OrbitalSectorBuilder.EDEN_Z + 0.5);
        plugin.getSoundUtil().playMeteorChime(consoleLoc);
        orbitWorld.playSound(consoleLoc, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.85f, 1.35f);
        orbitWorld.spawnParticle(Particle.CHERRY_LEAVES, treeLoc, 48, 8.0, 3.5, 8.0, 0.05);
        orbitWorld.spawnParticle(Particle.END_ROD, consoleLoc, 28, 0.9, 1.1, 0.9, 0.08);
        orbitWorld.spawnParticle(Particle.WAX_ON, consoleLoc, 18, 0.8, 0.8, 0.8, 0.04);

        Player initiator = Bukkit.getPlayer(seq.initiatorUuid);
        if (initiator == null || !initiator.isOnline()) {
            return;
        }
        if (!isInOrbitWorld(initiator) || !checkBasicAccess(initiator)) {
            return;
        }

        giveOrDropItem(initiator, plugin.getItemCatalog().createSpaceNectar(2));
        giveOrDropItem(initiator, plugin.getItemCatalog().createMeteorShard(1));
        plugin.getDataStore().incrementMeteorsMined(initiator.getUniqueId(), 1);
        plugin.getDataStore().saveIfDirtySync();

        initiator.sendMessage(ChatUi.header("✦", landmarkTitle(initiator, RocketDataStore.OrbitLandmark.EDEN_BIODOME),
                tr(initiator, "Harvest Complete", "Урожай собран")));
        initiator.sendMessage(ChatUi.rail(tr(initiator, "Nectar", "Нектар"),
                tr(initiator, "+2 Space Nectar (EVA boost)", "+2 Космического нектара (усиление EVA)"), ChatUi.MINT));
        initiator.sendMessage(ChatUi.rail(tr(initiator, "Crystal", "Кристалл"),
                tr(initiator, "+1 Orbital Meteor Shard", "+1 Осколок орбитального метеорита"), ChatUi.CYAN));
    }

    private void handleZaryaBreakerClick(Player player, int breakerNum) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        discoverLandmark(player, RocketDataStore.OrbitLandmark.ZARYA_CRUISER);

        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_ZARYA_VAULT);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "Zarya Cruiser auxiliary generators are recharging. Wait ",
                            "Аварийные генераторы крейсера «Заря» перезаряжаются. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        suppressTelemetryUntilMs.put(uuid, now + 4_000L);
        ZaryaPowerState state = zaryaPowerStates.get(uuid);
        if (state == null || now > state.windowExpiresMs) {
            state = new ZaryaPowerState(now + ZARYA_POWER_WINDOW_MS);
            zaryaPowerStates.put(uuid, state);
        }

        boolean alreadyBoth = state.breaker1 && state.breaker2 && now <= state.vaultUnlockedUntilMs;
        if (breakerNum == 1) {
            state.breaker1 = true;
        } else {
            state.breaker2 = true;
        }

        World world = player.getWorld();
        Location brkLoc = (breakerNum == 1)
                ? new Location(world, OrbitalSectorBuilder.ZARYA_BREAKER1_X, OrbitalSectorBuilder.ZARYA_BREAKER1_Y + 1.2, OrbitalSectorBuilder.ZARYA_BREAKER1_Z)
                : new Location(world, OrbitalSectorBuilder.ZARYA_BREAKER2_X, OrbitalSectorBuilder.ZARYA_BREAKER2_Y + 1.2, OrbitalSectorBuilder.ZARYA_BREAKER2_Z);
        world.playSound(brkLoc, Sound.BLOCK_LEVER_CLICK, SoundCategory.MASTER, 1.15f, 1.35f);
        world.playSound(brkLoc, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.MASTER, 0.95f, 1.15f);
        world.spawnParticle(Particle.ELECTRIC_SPARK, brkLoc, 24, 0.65, 0.65, 0.65, 0.08);
        world.spawnParticle(Particle.END_ROD, brkLoc, 12, 0.45, 0.45, 0.45, 0.04);

        if (state.breaker1 && state.breaker2) {
            state.vaultUnlockedUntilMs = now + ZARYA_VAULT_UNLOCK_MS;
            state.windowExpiresMs = state.vaultUnlockedUntilMs;
            if (!alreadyBoth) {
                igniteZaryaAftEngines(world);
            }
            player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                    .append(Component.text(tr(player,
                            "Zarya emergency power restored (2/2)! Aft thrusters flared — open the ",
                            "Аварийное питание «Зари» восстановлено (2/2)! Дюзы вспыхнули — откройте "), ChatUi.SAND))
                    .append(Component.text(tr(player, "Captain's Vault", "Бортовой сейф Капитана"), ChatUi.GOLD))
                    .append(Component.text(tr(player, " in the bow section within 60s!", " в носовом отсеке за 60 сек.!"), ChatUi.SAND)));
            player.sendActionBar(Component.text(tr(player,
                    "⚡ Power 2/2 · Zarya Captain's Vault Unlocked!",
                    "⚡ Питание 2/2 · Сейф Капитана «Зари» разблокирован!"), ChatUi.GOLD));
        } else {
            long secLeft = Math.max(1L, (state.windowExpiresMs - now + 999L) / 1000L);
            String nextTarget = (breakerNum == 1)
                    ? tr(player, "Breaker #2 in the aft reactor", "Рубильник №2 в кормовом реакторе")
                    : tr(player, "Breaker #1 on the forward bridge", "Рубильник №1 на носовом мостике");
            player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                    .append(Component.text(tr(player, "Breaker #" + breakerNum + " closed (1/2). Activate ",
                            "Рубильник №" + breakerNum + " замкнут (1/2). Включите "), ChatUi.SAND))
                    .append(Component.text(nextTarget, ChatUi.GOLD))
                    .append(Component.text(tr(player, " within " + secLeft + "s.", " за " + secLeft + " сек."), ChatUi.SAND)));
            player.sendActionBar(Component.text(tr(player,
                    "⚡ Zarya Cruiser · Power 1/2 (" + secLeft + "s)",
                    "⚡ Крейсер «Заря» · Питание 1/2 (" + secLeft + " с)"), ChatUi.CYAN));
        }
    }

    private void igniteZaryaAftEngines(World world) {
        Location engineCenter = new Location(world, OrbitalSectorBuilder.ZARYA_ENGINE_X, OrbitalSectorBuilder.ZARYA_ENGINE_Y, OrbitalSectorBuilder.ZARYA_ENGINE_Z);
        plugin.getSoundUtil().playCatapultWarp(engineCenter, 68.0);
        world.playSound(engineCenter, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.25f, 1.15f);

        int[] nozzleZs = {
                OrbitalSectorBuilder.ZARYA_Z - 4,
                OrbitalSectorBuilder.ZARYA_Z,
                OrbitalSectorBuilder.ZARYA_Z + 4
        };
        for (int pulse = 0; pulse < 4; pulse++) {
            long delay = pulse * 8L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!plugin.isEnabled() || world.getPlayers().isEmpty()) {
                    return;
                }
                for (int nz : nozzleZs) {
                    for (int step = 0; step < 6; step++) {
                        Location plume = new Location(world, 239.5 + step * 1.4, OrbitalSectorBuilder.ZARYA_Y + 0.5, nz + 0.5);
                        world.spawnParticle(Particle.SOUL_FIRE_FLAME, plume, 10, 0.55, 0.55, 0.55, 0.08);
                        world.spawnParticle(Particle.ELECTRIC_SPARK, plume, 8, 0.65, 0.65, 0.65, 0.10);
                        world.spawnParticle(Particle.END_ROD, plume, 4, 0.40, 0.40, 0.40, 0.05);
                    }
                }
            }, delay);
        }
    }

    private void handleZaryaVaultClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        discoverLandmark(player, RocketDataStore.OrbitLandmark.ZARYA_CRUISER);

        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_ZARYA_VAULT);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "You have already looted the Zarya Captain's Vault. Wait ",
                            "Бортовой сейф крейсера «Заря» уже вскрыт вами. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        ZaryaPowerState state = zaryaPowerStates.get(uuid);
        if (state == null || !state.breaker1 || !state.breaker2 || now > state.vaultUnlockedUntilMs) {
            int activeCount = 0;
            if (state != null && now <= state.windowExpiresMs) {
                if (state.breaker1) activeCount++;
                if (state.breaker2) activeCount++;
            }
            player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                    .append(Component.text(tr(player,
                            "The Captain's Vault has no power. Close both breakers (bow bridge & aft reactor, currently " + activeCount + "/2).",
                            "Сейф Капитана обесточен. Подайте питание с обоих рубильников (носовой и кормовой отсеки, сейчас " + activeCount + "/2)."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        zaryaPowerStates.remove(uuid);
        long cooldownMs = plugin.getZaryaCooldownMinutes() * 60_000L;
        plugin.getDataStore().setActivityCooldown(uuid, ACT_ZARYA_VAULT, cooldownMs);

        giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(3));
        giveOrDropItem(player, plugin.getItemCatalog().createStarFlare(2));
        giveOrDropItem(player, plugin.getItemCatalog().createSpaceNectar(1));
        plugin.getDataStore().incrementMeteorsMined(uuid, 3);
        plugin.getDataStore().saveIfDirtySync();

        World world = player.getWorld();
        Location vaultLoc = new Location(world, OrbitalSectorBuilder.ZARYA_VAULT_X, OrbitalSectorBuilder.ZARYA_VAULT_Y + 1.3, OrbitalSectorBuilder.ZARYA_VAULT_Z);
        world.playSound(vaultLoc, Sound.BLOCK_IRON_DOOR_OPEN, SoundCategory.MASTER, 1.1f, 0.9f);
        plugin.getSoundUtil().playMeteorChime(vaultLoc);
        world.playSound(vaultLoc, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.85f, 1.25f);
        world.spawnParticle(Particle.END_ROD, vaultLoc, 34, 0.9, 1.0, 0.9, 0.09);
        world.spawnParticle(Particle.WAX_ON, vaultLoc, 22, 0.8, 0.8, 0.8, 0.05);

        player.sendMessage(ChatUi.header("✦", landmarkTitle(player, RocketDataStore.OrbitLandmark.ZARYA_CRUISER),
                tr(player, "Captain's Vault Unlocked", "Бортовой сейф открыт")));
        player.sendMessage(ChatUi.rail(tr(player, "Meteorites", "Метеориты"),
                tr(player, "+3 Orbital Meteor Shards", "+3 Осколка орбитального метеорита"), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(tr(player, "Gear", "Снаряжение"),
                tr(player, "+2 Star Flares & +1 Space Nectar", "+2 Звёздные ракеты и +1 Космический нектар"), ChatUi.GOLD));
    }

    private void handleEchoAltarClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        discoverLandmark(player, RocketDataStore.OrbitLandmark.ECHO_MONOLITH);

        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_ECHO_MONOLITH);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "The Echo Monolith is recharging resonance. Wait ",
                            "Древний Монолит «Эхо» восстанавливает резонанс. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        int[] seq = {0, 1, 2, 3};
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = seq.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int tmp = seq[i];
            seq[i] = seq[j];
            seq[j] = tmp;
        }

        long now = System.currentTimeMillis();
        EchoPuzzleState state = new EchoPuzzleState(seq, now + ECHO_PUZZLE_TIMEOUT_MS);
        echoPuzzleStates.put(uuid, state);
        suppressTelemetryUntilMs.put(uuid, now + 6_000L);

        World world = player.getWorld();
        Location monoLoc = new Location(world, OrbitalSectorBuilder.ECHO_MONOLITH_X, OrbitalSectorBuilder.ECHO_MONOLITH_Y, OrbitalSectorBuilder.ECHO_MONOLITH_Z);
        plugin.getSoundUtil().playMonolithChord(monoLoc, 54.0, 0.85f);
        world.spawnParticle(Particle.REVERSE_PORTAL, monoLoc, 30, 1.8, 2.4, 1.8, 0.10);

        player.sendMessage(ChatUi.header("✦", landmarkTitle(player, RocketDataStore.OrbitLandmark.ECHO_MONOLITH),
                tr(player, "Memory Trial", "Испытание памяти")));
        player.sendMessage(ChatUi.rail(tr(player, "Objective", "Задача"),
                tr(player, "Watch and repeat the sequence of the 4 colored obelisks",
                        "Запомните и повторите порядок 4 цветных обелисков"), ChatUi.CYAN));

        List<OrbitalSectorBuilder.PoiNodeSpec> obelisks = OrbitalSectorBuilder.getEchoObelisks();
        for (int step = 0; step < seq.length; step++) {
            final int stepNum = step;
            final int obIdx = seq[step];
            long delayTicks = 14L + step * 22L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!plugin.isEnabled() || !player.isOnline() || !isInOrbitWorld(player)) {
                    return;
                }
                if (echoPuzzleStates.get(uuid) != state) {
                    return;
                }
                OrbitalSectorBuilder.PoiNodeSpec ob = findEchoObeliskByIndex(obelisks, obIdx);
                if (ob == null) {
                    return;
                }
                World w = player.getWorld();
                Location mon = new Location(w, OrbitalSectorBuilder.ECHO_MONOLITH_X, OrbitalSectorBuilder.ECHO_MONOLITH_Y, OrbitalSectorBuilder.ECHO_MONOLITH_Z);
                emitEchoObeliskPulse(w, ob, mon);
                player.sendActionBar(Component.text(tr(player, "✦ Echo (", "✦ Эхо (") + (stepNum + 1) + "/4) ", ChatUi.GOLD)
                        .append(Component.text("· ", ChatUi.RAIL))
                        .append(Component.text(echoObeliskName(player, obIdx), echoColorForIndex(obIdx))));
            }, delayTicks);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!plugin.isEnabled() || echoPuzzleStates.get(uuid) != state) {
                return;
            }
            state.demoPlaying = false;
            if (player.isOnline() && isInOrbitWorld(player)) {
                player.sendActionBar(Component.text(tr(player,
                        "✦ Repeat the 4 obelisks in order (Right-Click)!",
                        "✦ Повторите 4 обелиска в том же порядке (ПКМ)!"), ChatUi.MINT));
            }
        }, 14L + seq.length * 22L + 4L);
    }

    private void handleEchoObeliskClick(Player player, OrbitalSectorBuilder.PoiNodeSpec ob) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !checkBasicAccess(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        discoverLandmark(player, RocketDataStore.OrbitLandmark.ECHO_MONOLITH);

        long remMs = plugin.getDataStore().getActivityCooldownRemainingMillis(uuid, ACT_ECHO_MONOLITH);
        if (remMs > 0L) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "The Echo Monolith is recharging resonance. Wait ",
                            "Древний Монолит «Эхо» восстанавливает резонанс. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, remMs), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        EchoPuzzleState state = echoPuzzleStates.get(uuid);
        if (state == null || now > state.expiresMs) {
            echoPuzzleStates.remove(uuid);
            player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                    .append(Component.text(tr(player, "Right-Click the ", "Сначала нажмите ПКМ по "), ChatUi.SAND))
                    .append(Component.text(tr(player, "Echo Monolith Altar", "Алтарю Монолита «Эхо»"), ChatUi.GOLD))
                    .append(Component.text(tr(player, " first to hear the sequence.", ", чтобы услышать последовательность."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        if (state.demoPlaying) {
            player.sendMessage(Component.text("▸ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "Wait for the Monolith melody to finish...",
                            "Дождитесь окончания мелодии Монолита..."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        World world = player.getWorld();
        Location monoLoc = new Location(world, OrbitalSectorBuilder.ECHO_MONOLITH_X, OrbitalSectorBuilder.ECHO_MONOLITH_Y, OrbitalSectorBuilder.ECHO_MONOLITH_Z);
        emitEchoObeliskPulse(world, ob, monoLoc);
        suppressTelemetryUntilMs.put(uuid, now + 3_500L);

        int expected = state.sequence[state.inputIndex];
        int obIdx = ob.nodeIndex();
        if (obIdx != expected) {
            state.inputIndex = 0;
            plugin.getSoundUtil().playUiError(player);
            player.sendMessage(Component.text("✖ ", ChatUi.CORAL)
                    .append(Component.text(tr(player,
                            "Wrong obelisk — sequence reset. Restart from note #1 or click the Altar to replay.",
                            "Неверный обелиск — последовательность сброшена. Начните с 1-й ноты или нажмите Алтарь для повтора."), ChatUi.SAND)));
            player.sendActionBar(Component.text(tr(player,
                    "✖ Wrong order · Restart from note #1!",
                    "✖ Неверный порядок · Повторите с 1-й ноты!"), ChatUi.CORAL));
            return;
        }

        state.inputIndex++;
        if (state.inputIndex < state.sequence.length) {
            player.sendActionBar(Component.text(tr(player, "✔ Correct (", "✔ Верно (") + state.inputIndex + "/" + state.sequence.length + ") ", ChatUi.MINT)
                    .append(Component.text("· ", ChatUi.RAIL))
                    .append(Component.text(echoObeliskName(player, obIdx), echoColorForIndex(obIdx))));
            return;
        }

        echoPuzzleStates.remove(uuid);
        long cooldownMs = plugin.getMonolithCooldownMinutes() * 60_000L;
        plugin.getDataStore().setActivityCooldown(uuid, ACT_ECHO_MONOLITH, cooldownMs);

        int shards = ThreadLocalRandom.current().nextInt(3, 5);
        giveOrDropItem(player, plugin.getItemCatalog().createMeteorShard(shards));
        giveOrDropItem(player, plugin.getItemCatalog().createStarFlare(1));
        plugin.getDataStore().incrementMeteorsMined(uuid, shards);
        plugin.getDataStore().saveIfDirtySync();

        for (OrbitalSectorBuilder.PoiNodeSpec allOb : OrbitalSectorBuilder.getEchoObelisks()) {
            spawnParticleBeam(world, allOb.toLocation(world).add(0.0, 3.2, 0.0), monoLoc, Particle.END_ROD, 22);
        }
        for (int dy = 0; dy <= 42; dy += 2) {
            Location beamPt = new Location(world, OrbitalSectorBuilder.ECHO_MONOLITH_X, 176.0 + dy, OrbitalSectorBuilder.ECHO_MONOLITH_Z);
            world.spawnParticle(Particle.END_ROD, beamPt, 6, 0.45, 0.35, 0.45, 0.03);
            world.spawnParticle(Particle.REVERSE_PORTAL, beamPt, 5, 0.65, 0.35, 0.65, 0.06);
            world.spawnParticle(Particle.DUST, beamPt, 4, 0.55, 0.25, 0.55, 0.0, ECHO_OBELISK_DUSTS[(dy / 2) % ECHO_OBELISK_DUSTS.length]);
        }
        world.spawnParticle(Particle.FIREWORK, monoLoc.clone().add(0.0, 4.0, 0.0), 36, 1.8, 2.5, 1.8, 0.14);
        plugin.getSoundUtil().playMonolithChord(monoLoc, 72.0, 1.00f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (plugin.isEnabled() && !world.getPlayers().isEmpty()) {
                plugin.getSoundUtil().playMonolithChord(monoLoc, 72.0, 1.33f);
            }
        }, 6L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (plugin.isEnabled() && !world.getPlayers().isEmpty()) {
                plugin.getSoundUtil().playMonolithChord(monoLoc, 72.0, 1.65f);
                world.playSound(monoLoc, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.25f, 1.35f);
            }
        }, 12L);
        world.playSound(monoLoc, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.9f, 1.35f);

        player.sendMessage(ChatUi.header("✦", landmarkTitle(player, RocketDataStore.OrbitLandmark.ECHO_MONOLITH),
                tr(player, "Harmony Restored", "Гармония восстановлена")));
        player.sendMessage(ChatUi.rail(tr(player, "Meteorites", "Метеориты"),
                "+" + shards + tr(player, " Orbital Meteor Shards", " Осколка орбитального метеорита"), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(tr(player, "Signal", "Сигнал"),
                tr(player, "+1 Star Signal Flare", "+1 Звёздная сигнальная ракета"), ChatUi.GOLD));
    }

    private void emitEchoObeliskPulse(World world, OrbitalSectorBuilder.PoiNodeSpec ob, Location monoLoc) {
        int idx = Math.max(0, Math.min(ECHO_OBELISK_DUSTS.length - 1, ob.nodeIndex()));
        Location base = ob.toLocation(world);
        plugin.getSoundUtil().playMonolithChord(base.clone().add(0.0, 2.5, 0.0), 54.0, ECHO_OBELISK_PITCHES[idx]);
        for (int dy = 1; dy <= 7; dy++) {
            Location pt = base.clone().add(0.0, dy, 0.0);
            world.spawnParticle(Particle.DUST, pt, 8, 0.45, 0.3, 0.45, 0.0, ECHO_OBELISK_DUSTS[idx]);
            world.spawnParticle(Particle.END_ROD, pt, 2, 0.25, 0.2, 0.25, 0.015);
        }
        spawnParticleBeam(world, base.clone().add(0.0, 3.2, 0.0), monoLoc, Particle.END_ROD, 18);
    }

    private static OrbitalSectorBuilder.PoiNodeSpec findEchoObeliskByIndex(List<OrbitalSectorBuilder.PoiNodeSpec> list, int idx) {
        for (OrbitalSectorBuilder.PoiNodeSpec ob : list) {
            if (ob.nodeIndex() == idx) {
                return ob;
            }
        }
        return null;
    }

    private static TextColor echoColorForIndex(int idx) {
        return switch (idx) {
            case 0 -> ChatUi.GOLD;
            case 1 -> ChatUi.CYAN;
            case 2 -> ChatUi.MINT;
            default -> ChatUi.VIOLET;
        };
    }

    private void handleMirrorEyepieceClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
            return;
        }
        discoverLandmark(player, RocketDataStore.OrbitLandmark.MIRROR_OBSERVATORY);
        discoverLandmark(player, RocketDataStore.OrbitLandmark.SATURN_VISTA);
        plugin.getGuiManager().openObservatoryMenu(player);
    }

    private void handleAtlasTerminalClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
            return;
        }
        boolean restrictedCreative = !plugin.isAdmin(player) && plugin.getRestrictionAdapter().isRestrictedCreative(player);
        if (!restrictedCreative && !plugin.getItemCatalog().hasAstroScanner(player)) {
            giveOrDropItem(player, plugin.getItemCatalog().createAstroScanner());
            plugin.getSoundUtil().playScannerPing(player, true);
            player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                    .append(Component.text(tr(player, "Granted a complimentary ", "Вам выдан бесплатный "), ChatUi.SAND))
                    .append(Component.text(tr(player, "Astro Scanner", "Космический сканер"), ChatUi.CYAN))
                    .append(Component.text(tr(player, "! Right-Click to scan all 11 orbital landmarks.",
                            "! Нажимайте ПКМ для поиска 11 объектов Орбиты."), ChatUi.SAND)));
        } else {
            plugin.getSoundUtil().playUiClick(player);
        }
        plugin.getGuiManager().openOrbitAtlasMenu(player);
    }

    private void handleApolloReturnClick(Player player) {
        if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
            return;
        }
        World orbitWorld = getOrbitWorld();
        if (orbitWorld == null) {
            return;
        }
        activeRaces.remove(player.getUniqueId());
        stripSpaceModifiers(player, false);
        zeroGravityPlayers.remove(player.getUniqueId());
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        Location airlock = getAirlockReturnLocation(orbitWorld);
        player.teleport(airlock);
        player.playSound(airlock, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.35f);
        orbitWorld.spawnParticle(Particle.END_ROD, airlock.clone().add(0.0, 1.0, 0.0), 20, 0.5, 0.6, 0.5, 0.04);
        player.sendMessage(Component.text("✔ ", ChatUi.MINT)
                .append(Component.text(tr(player,
                        "Returned to the " + stationName() + " airlock for another Apollo EVA run.",
                        "Вы возвращены к шлюзу станции «" + stationName() + "» на старт трассы «Аполлон»."), ChatUi.SAND)));
    }

    private void handleStationInteractiveClick(Player player, UUID interactionUuid) {
        if (bridgeConsoleRig != null && bridgeConsoleRig.matches(interactionUuid)) {
            if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
                return;
            }
            plugin.getSoundUtil().playUiClick(player);
            plugin.getGuiManager().openStationBridgeMenu(player);
            return;
        }
        if (astroForgeRig != null && astroForgeRig.matches(interactionUuid)) {
            if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
                return;
            }
            plugin.getSoundUtil().playUiClick(player);
            plugin.getGuiManager().openAstroForgeMenu(player);
            return;
        }
        if (cargoTerminalRig != null && cargoTerminalRig.matches(interactionUuid)) {
            if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
                return;
            }
            plugin.getSoundUtil().playUiClick(player);
            plugin.getGuiManager().openCargoPodSendMenu(player);
            return;
        }
        if (atlasTerminalRig != null && atlasTerminalRig.matches(interactionUuid)) {
            handleAtlasTerminalClick(player);
            return;
        }
        OrbitalSectorBuilder.PoiNodeSpec geodeRes = geodeResonatorInteractions.get(interactionUuid);
        if (geodeRes != null) {
            handleGeodeResonatorClick(player, geodeRes);
            return;
        }
        if (geodeCoreRig != null && geodeCoreRig.matches(interactionUuid)) {
            handleGeodeCoreClick(player);
            return;
        }
        if (craterDrillConsoleRig != null && craterDrillConsoleRig.matches(interactionUuid)) {
            handleCraterDrillClick(player);
            return;
        }
        OrbitalSectorBuilder.PoiNodeSpec kryosBox = kryosBlackBoxInteractions.get(interactionUuid);
        if (kryosBox != null) {
            handleKryosBlackBoxClick(player, kryosBox);
            return;
        }
        if (kryosBeaconRig != null && kryosBeaconRig.matches(interactionUuid)) {
            handleKryosBeaconClick(player);
            return;
        }
        if (pioneerProbeRig != null && pioneerProbeRig.matches(interactionUuid)) {
            handlePioneerProbeInteract(player);
            return;
        }
        if (voidAnomalyConsoleRig != null && voidAnomalyConsoleRig.matches(interactionUuid)) {
            handleVoidAnomalyConsoleClick(player);
            return;
        }
        if (apolloReturnConsoleRig != null && apolloReturnConsoleRig.matches(interactionUuid)) {
            handleApolloReturnClick(player);
            return;
        }
        if (edenConsoleRig != null && edenConsoleRig.matches(interactionUuid)) {
            handleEdenConsoleClick(player);
            return;
        }
        if (zaryaBreaker1Rig != null && zaryaBreaker1Rig.matches(interactionUuid)) {
            handleZaryaBreakerClick(player, 1);
            return;
        }
        if (zaryaBreaker2Rig != null && zaryaBreaker2Rig.matches(interactionUuid)) {
            handleZaryaBreakerClick(player, 2);
            return;
        }
        if (zaryaVaultRig != null && zaryaVaultRig.matches(interactionUuid)) {
            handleZaryaVaultClick(player);
            return;
        }
        if (echoAltarRig != null && echoAltarRig.matches(interactionUuid)) {
            handleEchoAltarClick(player);
            return;
        }
        OrbitalSectorBuilder.PoiNodeSpec echoOb = echoObeliskInteractions.get(interactionUuid);
        if (echoOb != null) {
            handleEchoObeliskClick(player, echoOb);
            return;
        }
        if (mirrorEyepieceRig != null && mirrorEyepieceRig.matches(interactionUuid)) {
            handleMirrorEyepieceClick(player);
        }
    }

    private boolean checkBasicAccess(Player player) {
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return false;
        }
        if (!plugin.isAdmin(player) && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
            player.sendMessage(Component.text(tr(player,
                    "✖ Orbital resource harvesting is disabled in Creative mode.",
                    "✖ Добыча космических ресурсов недоступна в творческом режиме."), ChatUi.CORAL));
            return false;
        }
        return true;
    }

    private static void spawnParticleBeam(World world, Location from, Location to, Particle particle, int steps) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) Math.max(1, steps);
            world.spawnParticle(particle, from.getX() + dx * t, from.getY() + dy * t, from.getZ() + dz * t, 1, 0.04, 0.04, 0.04, 0.0);
        }
    }

    public void openDropPodMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!acquireInteractDebounce(player.getUniqueId())) {
            return;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            return;
        }
        plugin.getSoundUtil().playUiClick(player);
        plugin.getGuiManager().openDropPodMenu(player);
    }

    private boolean isNearActiveEvacBeacon(Player player) {
        if (player == null || !isInOrbitWorld(player)) {
            return false;
        }
        Location pLoc = player.getLocation();
        for (ActiveEvacBeacon evac : activeEvacBeacons.values()) {
            if (evac.padLocation != null && evac.padLocation.getWorld() != null
                    && evac.padLocation.getWorld().equals(pLoc.getWorld())
                    && evac.padLocation.distanceSquared(pLoc) <= 16.0 * 16.0) {
                return true;
            }
        }
        return false;
    }

    public void triggerReturnPod(Player player, Location targetLoc) {
        if (player == null || !player.isOnline()) {
            return;
        }
        World targetWorld = (targetLoc != null) ? targetLoc.getWorld() : null;
        boolean useRequestedCoords = targetWorld != null
                && !isInOrbitWorld(targetWorld)
                && targetWorld.getEnvironment() == World.Environment.NORMAL;
        if (!useRequestedCoords) {
            targetWorld = findMainSurfaceWorld();
        }
        if (targetWorld == null) {
            player.sendMessage(Component.text(tr(player,
                    "✖ Target surface landing world is currently unavailable.",
                    "✖ Целевой мир для посадки сейчас недоступен."), ChatUi.CORAL));
            return;
        }

        double tx = useRequestedCoords ? targetLoc.getX() : targetWorld.getSpawnLocation().getX();
        double tz = useRequestedCoords ? targetLoc.getZ() : targetWorld.getSpawnLocation().getZ();

        Chunk destChunk = targetWorld.getChunkAt(Location.locToBlock(tx) >> 4, Location.locToBlock(tz) >> 4);
        if (!destChunk.isLoaded()) {
            destChunk.load(true);
        }

        int groundY = targetWorld.getHighestBlockYAt(Location.locToBlock(tx), Location.locToBlock(tz)) + 1;
        Location landingTarget = new Location(targetWorld, tx, groundY, tz);

        OrbitTransferEvent.TransferMethod method = isNearActiveEvacBeacon(player)
                ? OrbitTransferEvent.TransferMethod.EVAC_BEACON
                : OrbitTransferEvent.TransferMethod.DROP_POD;
        OrbitTransferEvent transferEvent = new OrbitTransferEvent(
                player,
                OrbitTransferEvent.Direction.TO_SURFACE,
                method,
                landingTarget,
                0.0
        );
        Bukkit.getPluginManager().callEvent(transferEvent);
        if (transferEvent.isCancelled()) {
            return;
        }
        if (transferEvent.getDestination() != null && transferEvent.getDestination().getWorld() != null) {
            landingTarget = transferEvent.getDestination();
            targetWorld = landingTarget.getWorld();
            tx = landingTarget.getX();
            tz = landingTarget.getZ();
            Chunk c = targetWorld.getChunkAt(Location.locToBlock(tx) >> 4, Location.locToBlock(tz) >> 4);
            if (!c.isLoaded()) c.load(true);
            groundY = Math.max(landingTarget.getBlockY(), targetWorld.getHighestBlockYAt(Location.locToBlock(tx), Location.locToBlock(tz)) + 1);
            landingTarget = new Location(targetWorld, tx, groundY, tz);
        }

        double entryY = Math.min(
                targetWorld.getMaxHeight() - 8.0,
                Math.max(plugin.getDropPodEntryY(), groundY + 70.0)
        );
        Location entryLoc = new Location(targetWorld, tx, entryY, tz, player.getLocation().getYaw(), 20.0f);

        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        stripSpaceModifiers(player, true);
        zeroGravityPlayers.remove(player.getUniqueId());
        activeRaces.remove(player.getUniqueId());
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));

        plugin.allowOrbitExit(player.getUniqueId(), 15_000L);
        player.teleport(entryLoc);
        plugin.getSoundUtil().playStage(entryLoc, 36.0);
        player.sendMessage(Component.text("▸ ", ChatUi.GOLD)
                .append(Component.text(tr(player,
                        "Drop Pod undocked! Atmospheric reentry initiated over ",
                        "Спускаемая капсула отстыковалась! Вход в атмосферу над точкой "), ChatUi.SAND))
                .append(Component.text(Location.locToBlock(tx) + ", " + Location.locToBlock(tz), ChatUi.CYAN))
                .append(Component.text(".", ChatUi.SAND)));

        RocketFlightEngine engine = plugin.getFlightEngine();
        if (engine != null) {
            engine.startDropPodDescent(player, landingTarget, true);
        }
    }

    private boolean acquireInteractDebounce(UUID playerUuid) {
        long now = System.currentTimeMillis();
        Long prev = lastInteractMs.get(playerUuid);
        if (prev != null && (now - prev) < INTERACT_DEBOUNCE_MS) {
            return false;
        }
        lastInteractMs.put(playerUuid, now);
        return true;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Evac Beacon Deployment & Descent Sequence
    // ─────────────────────────────────────────────────────────────────────

    public boolean deployEvacBeacon(Player player, Block clickedBlock) {
        if (player == null || !player.isOnline() || clickedBlock == null) {
            return false;
        }
        if (!isInOrbitWorld(player) || !isInOrbitWorld(clickedBlock.getWorld())) {
            player.sendMessage(Component.text(tr(player,
                    "✖ The Evac Landing Beacon only works inside Space Orbit.",
                    "✖ Посадочный маяк эвакуации работает только в космическом секторе «Орбита»."), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        if (!isInsideFrontier(clickedBlock.getLocation())) {
            player.sendMessage(Component.text("▸ ", ChatUi.CYAN)
                    .append(Component.text(tr(player,
                            "Inside the Station hub, return is free via the Drop Pod bay (-Z). Deploy the Evac Beacon in the Outer Frontier (R >= 385).",
                            "В секторе Станции спуск бесплатный через Капсульный отсек (-Z). Маяк нужен во Внешнем Фронтире (R >= 385)."), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        if (!checkBasicAccess(player)) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        if (activeEvacBeacons.containsKey(uuid)) {
            player.sendMessage(Component.text(tr(player,
                    "⚠ You already have an active Evac Beacon — wait for the pod to touch down.",
                    "⚠ У вас уже активен Посадочный маяк эвакуации — дождитесь посадки капсулы."), ChatUi.GOLD));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        long now = System.currentTimeMillis();
        long prev = lastEvacBeaconMs.getOrDefault(uuid, 0L);
        if (now - prev < EVAC_BEACON_COOLDOWN_MS) {
            player.sendMessage(Component.text("⚠ ", ChatUi.GOLD)
                    .append(Component.text(tr(player, "Emergency evacuation channel is resetting. Wait ",
                            "Канал экстренной эвакуации перезагружается. Подождите "), ChatUi.SAND))
                    .append(Component.text(formatDuration(player, EVAC_BEACON_COOLDOWN_MS - (now - prev)), ChatUi.CYAN))
                    .append(Component.text(".", ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }

        World world = clickedBlock.getWorld();
        int bx = clickedBlock.getX();
        int by = clickedBlock.getY();
        int bz = clickedBlock.getZ();
        if (world.getHighestBlockYAt(bx, bz) > by + 1) {
            player.sendMessage(Component.text(tr(player,
                    "✖ The evacuation pod requires clear open sky above the selected block.",
                    "✖ Для посадки эвакуационной капсулы нужно открытое небо над выбранным блоком."), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }

        lastEvacBeaconMs.put(uuid, now);
        suppressTelemetryUntilMs.put(uuid, now + 13_500L);

        Location padLoc = new Location(world, bx + 0.5, by + 1.0, bz + 0.5);
        Location beaconLoc = padLoc.clone().add(2.0, 0.0, 0.0);
        if (!world.getBlockAt(beaconLoc.getBlockX(), by, beaconLoc.getBlockZ()).getType().isSolid()) {
            beaconLoc = padLoc.clone();
        }

        RocketModelRig.FxMeshHandle beaconModel = RocketModelRig.spawnEvacBeaconModel(plugin, beaconLoc, 1.35f);
        ActiveEvacBeacon active = new ActiveEvacBeacon(uuid, padLoc, beaconLoc, beaconModel);
        activeEvacBeacons.put(uuid, active);

        plugin.getSoundUtil().playScannerPing(player, 1.25f, 0.90f);
        world.playSound(padLoc, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.15f, 1.30f);
        world.spawnParticle(Particle.END_ROD, beaconLoc.clone().add(0.0, 1.2, 0.0), 26, 0.5, 0.8, 0.5, 0.06);

        player.sendMessage(ChatUi.header("✦", tr(player, "Evac Landing Beacon", "Посадочный маяк эвакуации"),
                tr(player, "Signal Transmitted", "Сигнал передан")));
        player.sendMessage(ChatUi.rail(tr(player, "Orbit", "Орбита"),
                tr(player, "Evacuation pod touches down in 12s", "Эвакуационная капсула прибудет через 12 сек."), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(tr(player, "Boarding", "Посадка"),
                tr(player, "Stay near the beacon for a free return to the surface",
                        "Держитесь рядом с маяком для бесплатного возврата"), ChatUi.MINT));
        return true;
    }

    private void tickActiveEvacBeacons(World orbitWorld) {
        if (activeEvacBeacons.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ActiveEvacBeacon>> it = activeEvacBeacons.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveEvacBeacon> entry = it.next();
            ActiveEvacBeacon evac = entry.getValue();
            evac.step++;

            Location pad = evac.padLocation;
            if (pad.getWorld() == null || !pad.getWorld().equals(orbitWorld)) {
                disposeEvacBeacon(evac);
                it.remove();
                continue;
            }
            int chunkX = pad.getBlockX() >> 4;
            int chunkZ = pad.getBlockZ() >> 4;
            if (!orbitWorld.isChunkLoaded(chunkX, chunkZ)) {
                disposeEvacBeacon(evac);
                it.remove();
                continue;
            }

            Player owner = Bukkit.getPlayer(evac.ownerUuid);

            if (evac.step < 50) {
                if ((evac.step % 4) == 0) {
                    for (int dy = 1; dy <= 22; dy += 2) {
                        orbitWorld.spawnParticle(Particle.END_ROD, evac.beaconLocation.clone().add(0.0, dy, 0.0), 1, 0.08, 0.15, 0.08, 0.01);
                    }
                    orbitWorld.spawnParticle(Particle.ELECTRIC_SPARK, evac.beaconLocation.clone().add(0.0, 1.4, 0.0), 6, 0.35, 0.35, 0.35, 0.04);
                }
                if ((evac.step % 15) == 0 && owner != null && owner.isOnline() && isInOrbitWorld(owner)) {
                    plugin.getSoundUtil().playScannerPing(owner, 1.15f + (evac.step / 120.0f), 0.75f);
                    int secLeft = Math.max(1, (120 - evac.step) / 10);
                    owner.sendActionBar(Component.text(tr(owner, "✦ Evac Beacon ", "✦ Маяк эвакуации "), ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(tr(owner, "Pod inbound · " + secLeft + "s", "Сближение капсулы · " + secLeft + " с"), ChatUi.CYAN)));
                }
                continue;
            }

            if (evac.step == 50) {
                Location startHigh = pad.clone().add(0.0, 85.0, 0.0);
                evac.capsuleHandle = RocketModelRig.FxMeshHandle.spawn(
                        plugin,
                        startHigh,
                        RocketModelRig.FX_DROP_POD,
                        Material.IRON_BLOCK,
                        1.85f,
                        true,
                        6.0f,
                        2
                );
                evac.plasmaHandle = RocketModelRig.spawnReentryPlasma(plugin, startHigh.clone().add(0.0, -0.7, 0.0), 1.95f);
                plugin.getSoundUtil().playReentryRoar(pad, 78.0);
            }

            if (evac.step <= 120) {
                double frac = (evac.step - 50) / 70.0;
                double eased = 1.0 - Math.pow(1.0 - frac, 2.35);
                double curY = pad.getY() + 85.0 * (1.0 - eased);
                Location podPos = new Location(orbitWorld, pad.getX(), curY + 1.15, pad.getZ());

                if (evac.capsuleHandle != null && evac.capsuleHandle.isAlive()) {
                    evac.capsuleHandle.updatePose(podPos, 1.85f, new Quaternionf().rotateY((float) (evac.step * 0.05)));
                }
                if (evac.plasmaHandle != null && evac.plasmaHandle.isAlive()) {
                    float plasmaScale = (frac < 0.84) ? (1.95f - (float) frac * 0.45f) : Math.max(0.25f, (float) ((1.0 - frac) * 10.0));
                    Quaternionf downQ = RocketModelRig.orientationFromDirection(
                            new Vector3f(0.0f, -1.0f, 0.0f),
                            (float) (evac.step * 0.14)
                    );
                    evac.plasmaHandle.updatePose(podPos.clone().add(0.0, -0.55, 0.0), plasmaScale, downQ);
                }

                orbitWorld.spawnParticle(Particle.FLAME, podPos.clone().add(0.0, -0.9, 0.0), 8, 0.55, 0.35, 0.55, 0.06);
                orbitWorld.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, podPos.clone().add(0.0, 1.2, 0.0), 4, 0.4, 0.6, 0.4, 0.02);
                if (evac.step >= 108) {
                    orbitWorld.spawnParticle(Particle.CLOUD, pad.clone().add(0.0, 0.4, 0.0), 14, 2.2, 0.25, 2.2, 0.08);
                    orbitWorld.spawnParticle(Particle.FLAME, pad.clone().add(0.0, 0.6, 0.0), 10, 1.4, 0.3, 1.4, 0.06);
                }
                if ((evac.step % 10) == 0 && owner != null && owner.isOnline() && isInOrbitWorld(owner)) {
                    int alt = Math.max(1, (int) Math.round(curY - pad.getY()));
                    owner.sendActionBar(Component.text(tr(owner, "✦ Evac Pod ", "✦ Эвакуационная капсула "), ChatUi.GOLD)
                            .append(Component.text("· ", ChatUi.RAIL))
                            .append(Component.text(tr(owner, "Landing · Alt " + alt + "m", "Посадка · Высота " + alt + " м"), ChatUi.MINT)));
                }
            }

            if (evac.step == 120) {
                if (evac.plasmaHandle != null) {
                    evac.plasmaHandle.remove();
                    evac.plasmaHandle = null;
                }
                plugin.getSoundUtil().playSonicBoom(pad, 64.0);
                orbitWorld.playSound(pad, Sound.BLOCK_IRON_DOOR_OPEN, SoundCategory.MASTER, 1.15f, 0.9f);
                orbitWorld.spawnParticle(Particle.CLOUD, pad.clone().add(0.0, 0.4, 0.0), 34, 2.6, 0.35, 2.6, 0.10);
                orbitWorld.spawnParticle(Particle.END_ROD, pad.clone().add(0.0, 1.4, 0.0), 24, 1.2, 1.1, 1.2, 0.07);

                evac.hitbox = spawnTaggedInteraction(orbitWorld, pad, 2.4f, 2.7f);
                evac.label = spawnStationLabel(
                        orbitWorld,
                        pad.clone().add(0.0, 3.15, 0.0),
                        Component.text(trWorld("✦ Evacuation Pod", "✦ Эвакуационная капсула"), ChatUi.GOLD)
                                .append(Component.newline())
                                .append(Component.text(trWorld("▶ Right-Click · Free Return to Surface", "▶ ПКМ · Бесплатный возврат на Землю"), ChatUi.MINT)),
                        270
                );
                evacCapsuleInteractions.put(evac.hitbox.getUniqueId(), evac);

                if (owner != null && owner.isOnline() && isInOrbitWorld(owner)) {
                    owner.sendMessage(Component.text("✔ ", ChatUi.MINT)
                            .append(Component.text(tr(owner,
                                    "Evacuation pod has landed! Right-Click the hatch or step close (60s window).",
                                    "Эвакуационная капсула приземлилась! Нажмите ПКМ по люку или подойдите вплотную (60 сек.)."), ChatUi.SAND)));
                    owner.sendActionBar(Component.text(tr(owner,
                            "✔ Pod Landed · Right-Click to launch back to the surface",
                            "✔ Капсула на поверхности · ПКМ для посадки на Землю"), ChatUi.MINT));
                }
                continue;
            }

            if (evac.step > 120) {
                if (!evac.autoPrompted && owner != null && owner.isOnline() && isInOrbitWorld(owner)
                        && owner.getLocation().distanceSquared(pad) <= 2.6 * 2.6 && evac.step >= 132) {
                    evac.autoPrompted = true;
                    plugin.getSoundUtil().playUiClick(owner);
                    plugin.getGuiManager().openDropPodMenu(owner);
                }
                if (evac.step >= 720) {
                    disposeEvacBeacon(evac);
                    it.remove();
                }
            }
        }
    }

    private void handleEvacCapsuleInteract(Player player, UUID interactionUuid) {
        ActiveEvacBeacon evac = evacCapsuleInteractions.get(interactionUuid);
        if (evac == null) {
            return;
        }
        if (!acquireInteractDebounce(player.getUniqueId()) || !plugin.getRestrictionAdapter().isAuthenticated(player)) {
            return;
        }
        plugin.getSoundUtil().playUiClick(player);
        plugin.getGuiManager().openDropPodMenu(player);
    }

    private void disposeEvacBeacon(ActiveEvacBeacon evac) {
        if (evac == null) {
            return;
        }
        if (evac.beaconHandle != null) {
            evac.beaconHandle.remove();
            evac.beaconHandle = null;
        }
        if (evac.capsuleHandle != null) {
            evac.capsuleHandle.remove();
            evac.capsuleHandle = null;
        }
        if (evac.plasmaHandle != null) {
            evac.plasmaHandle.remove();
            evac.plasmaHandle = null;
        }
        if (evac.hitbox != null) {
            evacCapsuleInteractions.remove(evac.hitbox.getUniqueId());
            RocketModelRig.safeRemoveEntity(evac.hitbox);
            evac.hitbox = null;
        }
        if (evac.label != null) {
            RocketModelRig.safeRemoveEntity(evac.label);
            evac.label = null;
        }
    }

    private void clearActiveEvacBeacons() {
        for (ActiveEvacBeacon evac : new ArrayList<>(activeEvacBeacons.values())) {
            disposeEvacBeacon(evac);
        }
        activeEvacBeacons.clear();
        evacCapsuleInteractions.clear();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Bukkit Listeners: Interactions, Moonrise Entity Lifecycle, Built-In Hub/Frontier Protection
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (!isInOrbitWorld(player)) {
            return;
        }
        if (!(event.getRightClicked() instanceof Interaction interaction)) {
            return;
        }
        UUID id = interaction.getUniqueId();
        if (event.getHand() != EquipmentSlot.HAND) {
            if (isOrbitInteractiveEntity(id)) {
                event.setCancelled(true);
            }
            return;
        }
        dispatchOrbitEntityClick(player, id, event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPrePlayerAttackEntity(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!isInOrbitWorld(player)) {
            return;
        }
        if (!(event.getAttacked() instanceof Interaction interaction)) {
            return;
        }
        UUID id = interaction.getUniqueId();
        if (dropPodInteractions.contains(id)) {
            event.setCancelled(true);
            openDropPodMenu(player);
        } else if (evacCapsuleInteractions.containsKey(id)) {
            event.setCancelled(true);
            handleEvacCapsuleInteract(player, id);
        } else if (meteorInteractions.containsKey(id)) {
            event.setCancelled(true);
            handleMeteorHarvest(player, id);
        } else if (isCustomStationInteraction(id)) {
            event.setCancelled(true);
            handleStationInteractiveClick(player, id);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!isInOrbitWorld(event.getEntity().getWorld())) {
            return;
        }
        if (event.getDamager() instanceof Player player && event.getEntity() instanceof Interaction interaction) {
            UUID id = interaction.getUniqueId();
            if (dropPodInteractions.contains(id)) {
                event.setCancelled(true);
                openDropPodMenu(player);
                return;
            } else if (evacCapsuleInteractions.containsKey(id)) {
                event.setCancelled(true);
                handleEvacCapsuleInteract(player, id);
                return;
            } else if (meteorInteractions.containsKey(id)) {
                event.setCancelled(true);
                handleMeteorHarvest(player, id);
                return;
            } else if (isCustomStationInteraction(id)) {
                event.setCancelled(true);
                handleStationInteractiveClick(player, id);
                return;
            }
        }

        // Built-in non-PvP protection across Space Orbit (works without WorldGuard!)
        if (event.getEntity() instanceof Player) {
            Player attacker = null;
            if (event.getDamager() instanceof Player p) {
                attacker = p;
            } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
                attacker = p;
            }
            if (attacker != null && !attacker.equals(event.getEntity())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isInOrbitWorld(player)) {
            return;
        }
        // Always prevent fall damage in Space Orbit
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL) {
            event.setCancelled(true);
            return;
        }
        // Built-in Hub invincibility (R < 385) when WorldGuard is not installed
        if (!isInsideFrontier(player.getLocation()) && event.getCause() != EntityDamageEvent.DamageCause.VOID) {
            event.setCancelled(true);
        }
    }

    private void dispatchOrbitEntityClick(Player player, UUID id, PlayerInteractEntityEvent event) {
        if (dropPodInteractions.contains(id)) {
            event.setCancelled(true);
            openDropPodMenu(player);
        } else if (evacCapsuleInteractions.containsKey(id)) {
            event.setCancelled(true);
            handleEvacCapsuleInteract(player, id);
        } else if (meteorInteractions.containsKey(id)) {
            event.setCancelled(true);
            handleMeteorHarvest(player, id);
        } else if (isCustomStationInteraction(id)) {
            event.setCancelled(true);
            handleStationInteractiveClick(player, id);
        }
    }

    public boolean isOrbitInteractiveEntity(UUID id) {
        return id != null
                && (dropPodInteractions.contains(id)
                || evacCapsuleInteractions.containsKey(id)
                || meteorInteractions.containsKey(id)
                || isCustomStationInteraction(id));
    }

    private boolean isCustomStationInteraction(UUID id) {
        return (bridgeConsoleRig != null && bridgeConsoleRig.matches(id))
                || (astroForgeRig != null && astroForgeRig.matches(id))
                || (cargoTerminalRig != null && cargoTerminalRig.matches(id))
                || (atlasTerminalRig != null && atlasTerminalRig.matches(id))
                || geodeResonatorInteractions.containsKey(id)
                || (geodeCoreRig != null && geodeCoreRig.matches(id))
                || (craterDrillConsoleRig != null && craterDrillConsoleRig.matches(id))
                || kryosBlackBoxInteractions.containsKey(id)
                || (kryosBeaconRig != null && kryosBeaconRig.matches(id))
                || (pioneerProbeRig != null && pioneerProbeRig.matches(id))
                || (voidAnomalyConsoleRig != null && voidAnomalyConsoleRig.matches(id))
                || (apolloReturnConsoleRig != null && apolloReturnConsoleRig.matches(id))
                || (edenConsoleRig != null && edenConsoleRig.matches(id))
                || (zaryaBreaker1Rig != null && zaryaBreaker1Rig.matches(id))
                || (zaryaBreaker2Rig != null && zaryaBreaker2Rig.matches(id))
                || (zaryaVaultRig != null && zaryaVaultRig.matches(id))
                || (echoAltarRig != null && echoAltarRig.matches(id))
                || echoObeliskInteractions.containsKey(id)
                || (mirrorEyepieceRig != null && mirrorEyepieceRig.matches(id));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerToggleSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) {
            return;
        }
        Player player = event.getPlayer();
        if (!canUseRcs(player)) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = lastRcsImpulseMs.getOrDefault(player.getUniqueId(), 0L);
        if (now - last >= RCS_COOLDOWN_MS) {
            fireRcsImpulse(player, now);
        }
    }

    // 4-Layer Satellite & FX Anti-Cloning: Layer 3 (EntitiesLoadEvent orphan reconciliation)
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!isInOrbitWorld(event.getWorld())) {
            return;
        }
        Set<UUID> tracked = null;
        for (Entity entity : event.getEntities()) {
            Set<String> tags = entity.getScoreboardTags();
            if (tags.contains(RocketModelRig.ORBIT_SAT_TAG)
                    || tags.contains(ORBIT_FX_TAG)
                    || tags.contains(RocketModelRig.FX_TAG)) {
                if (tracked == null) {
                    tracked = collectAllTrackedOrbitEntityUuids();
                }
                if (!tracked.contains(entity.getUniqueId())) {
                    RocketModelRig.safeRemoveEntity(entity);
                }
            }
        }
    }

    // 4-Layer Satellite & FX Anti-Cloning: Layer 4 (ChunkUnloadEvent safe removal)
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        if (!isInOrbitWorld(event.getWorld())) {
            return;
        }
        for (Entity entity : event.getChunk().getEntities()) {
            Set<String> tags = entity.getScoreboardTags();
            if (tags.contains(RocketModelRig.FX_TAG)
                    || tags.contains(ORBIT_FX_TAG)
                    || tags.contains(RocketModelRig.ORBIT_SAT_TAG)) {
                RocketModelRig.safeRemoveEntity(entity);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isInOrbitWorld(block.getWorld())) {
            return;
        }
        Player player = event.getPlayer();
        if (!isInsideFrontier(block.getLocation()) && !plugin.isAdmin(player)) {
            event.setCancelled(true);
            player.sendMessage(Component.text("✖ ", ChatUi.CORAL)
                    .append(Component.text(tr(player,
                            "The Orbital Hub (R < 385) is protected. Mine freely in the Outer Frontier (R >= 385)!",
                            "Орбитальный хаб (R < 385) защищён. Свободная добыча открыта во Внешнем Фронтире (R >= 385)!"), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (!isInOrbitWorld(block.getWorld())) {
            return;
        }
        Player player = event.getPlayer();
        if (!isInsideFrontier(block.getLocation()) && !plugin.isAdmin(player)) {
            event.setCancelled(true);
            player.sendMessage(Component.text("✖ ", ChatUi.CORAL)
                    .append(Component.text(tr(player,
                            "Building is disabled inside the Orbital Hub (R < 385). Build freely in the Outer Frontier (R >= 385)!",
                            "Строительство в Орбитальном хабе (R < 385) запрещено. Стройте базы во Внешнем Фронтире (R >= 385)!"), ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        Material type = block.getType();
        if (type == Material.RESPAWN_ANCHOR || Tag.BEDS.isTagged(type)) {
            event.setCancelled(true);
            String msg = Tag.BEDS.isTagged(type)
                    ? tr(player, "Beds do not work in Space Orbit — use an Evac Beacon or Frontier base waypoint.",
                            "Кровати на орбите не работают · Используйте Маяк эвакуации или /sethome во Фронтире.")
                    : tr(player, "Respawn anchors do not work in Space Orbit.",
                            "Якоря возрождения на орбите не работают · Используйте /sethome во Фронтире.");
            player.sendMessage(Component.text("▸ ", ChatUi.GOLD).append(Component.text(msg, ChatUi.SAND)));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        if (type == Material.BARREL || type == Material.CHEST || type == Material.TRAPPED_CHEST) {
            if (block.getState() instanceof TileState tile) {
                tile.getPersistentDataContainer().set(frontierLootedKey, PersistentDataType.BYTE, (byte) 1);
                tile.update(false, false);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOrbitBedOrAnchorInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !isInOrbitWorld(block.getWorld())) {
            return;
        }
        Material mat = block.getType();
        if (mat == Material.RESPAWN_ANCHOR || Tag.BEDS.isTagged(mat)) {
            event.setCancelled(true);
            event.setUseInteractedBlock(Event.Result.DENY);
            if (event.getHand() == EquipmentSlot.HAND) {
                Player player = event.getPlayer();
                String msg = Tag.BEDS.isTagged(mat)
                        ? tr(player, "Beds do not work in Space Orbit.", "Кровати на орбите не работают.")
                        : tr(player, "Respawn anchors do not work in Space Orbit.", "Якоря возрождения на орбите не работают.");
                player.sendMessage(Component.text("▸ ", ChatUi.GOLD).append(Component.text(msg, ChatUi.SAND)));
                plugin.getSoundUtil().playUiError(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractBlock(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        Player player = event.getPlayer();
        if (block == null || !isInOrbitWorld(block.getWorld())) {
            return;
        }

        ItemStack item = event.getItem();
        Material mat = block.getType();

        if (item != null && item.getType() == Material.END_CRYSTAL) {
            event.setCancelled(true);
            player.sendMessage(Component.text(tr(player,
                    "✖ End Crystals cannot be placed in Space Orbit.",
                    "✖ Установка кристаллов Энда в космическом секторе запрещена."), ChatUi.CORAL));
            return;
        }
        if (mat == Material.RESPAWN_ANCHOR || Tag.BEDS.isTagged(mat)) {
            event.setCancelled(true);
            event.setUseInteractedBlock(Event.Result.DENY);
            return;
        }
        if (mat == Material.OBSIDIAN && item != null
                && (item.getType() == Material.FLINT_AND_STEEL || item.getType() == Material.FIRE_CHARGE)) {
            event.setCancelled(true);
            player.sendMessage(Component.text(tr(player,
                    "✖ Dimensional portals cannot be ignited in open space.",
                    "✖ Порталы измерений не открываются в открытом космосе."), ChatUi.CORAL));
            return;
        }

        if ((mat == Material.BARREL || mat == Material.CHEST) && isInsideFrontier(block.getLocation())) {
            if (!(block.getState() instanceof Container container) || !(container instanceof TileState tile)) {
                return;
            }
            PersistentDataContainer pdc = tile.getPersistentDataContainer();
            if (pdc.has(frontierLootedKey, PersistentDataType.BYTE)) {
                return;
            }
            if (!checkBasicAccess(player)) {
                event.setCancelled(true);
                return;
            }
            pdc.set(frontierLootedKey, PersistentDataType.BYTE, (byte) 1);
            tile.update(false, false);

            Inventory inv = container.getInventory();
            if (inv.isEmpty()) {
                populateFrontierCache(inv, block.getLocation(), player);
                plugin.getDataStore().recordFrontierCacheOpened(player.getUniqueId());
                plugin.getDataStore().saveIfDirtySync();
                plugin.getSoundUtil().playMeteorChime(block.getLocation().add(0.5, 0.7, 0.5));
                block.getWorld().spawnParticle(Particle.END_ROD, block.getLocation().add(0.5, 1.0, 0.5), 18, 0.45, 0.45, 0.45, 0.04);
                suppressTelemetryUntilMs.put(player.getUniqueId(), System.currentTimeMillis() + 3_000L);
                player.sendActionBar(Component.text(tr(player,
                        "✦ Expedition Supply Cache Discovered",
                        "✦ Обнаружен экспедиционный тайник"), ChatUi.GOLD));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!isInOrbitWorld(event.getBlock().getWorld())) {
            return;
        }
        if (plugin.isAdmin(event.getPlayer())) {
            return;
        }
        event.setCancelled(true);
        event.getPlayer().sendMessage(Component.text(tr(event.getPlayer(),
                "✖ Pouring liquids in open space is disabled.",
                "✖ Выливание жидкостей в открытом космосе запрещено."), ChatUi.CORAL));
        plugin.getSoundUtil().playUiError(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerBucketFill(PlayerBucketFillEvent event) {
        if (!isInOrbitWorld(event.getBlock().getWorld())) {
            return;
        }
        if (!isInsideFrontier(event.getBlock().getLocation()) && !plugin.isAdmin(event.getPlayer())) {
            event.setCancelled(true);
            plugin.getSoundUtil().playUiError(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        if (!isInOrbitWorld(event.getBlock().getWorld())) {
            return;
        }
        ItemStack dispensed = event.getItem();
        if (dispensed == null || dispensed.getType().isAir()) {
            return;
        }
        Material type = dispensed.getType();
        String name = type.name();
        boolean blockedBucket = name.endsWith("_BUCKET") && type != Material.BUCKET && type != Material.MILK_BUCKET;
        if (blockedBucket || type == Material.TNT || type == Material.FLINT_AND_STEEL || type == Material.FIRE_CHARGE) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFromTo(BlockFromToEvent event) {
        if (isInsideFrontier(event.getToBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!isInOrbitWorld(event.getLocation().getWorld())) {
            return;
        }
        EntityType et = event.getEntityType();
        if (et == EntityType.ENDER_DRAGON || et == EntityType.ENDERMAN || et == EntityType.ENDERMITE
                || et == EntityType.SHULKER || et == EntityType.WITHER
                || et == EntityType.IRON_GOLEM || et == EntityType.SNOW_GOLEM || et == EntityType.END_CRYSTAL) {
            event.setCancelled(true);
            return;
        }
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason == CreatureSpawnEvent.SpawnReason.NATURAL
                || "CHUNK_GEN".equals(reason.name())
                || reason == CreatureSpawnEvent.SpawnReason.PATROL
                || reason == CreatureSpawnEvent.SpawnReason.DEFAULT) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntitySpawn(EntitySpawnEvent event) {
        if (!isInOrbitWorld(event.getLocation().getWorld())) {
            return;
        }
        EntityType et = event.getEntityType();
        if (et == EntityType.ENDER_DRAGON || et == EntityType.END_CRYSTAL) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortalCreate(PortalCreateEvent event) {
        if (isInOrbitWorld(event.getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (isInOrbitWorld(event.getLocation().getWorld())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (isInOrbitWorld(event.getBlock().getWorld())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOrbitPearlOrChorusTeleport(PlayerTeleportEvent event) {
        if (!isInOrbitWorld(event.getFrom().getWorld())) {
            return;
        }
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (isBlockedOrbitTeleportCause(cause) && !plugin.isAdmin(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    private static boolean isBlockedOrbitTeleportCause(PlayerTeleportEvent.TeleportCause cause) {
        if (cause == null) {
            return false;
        }
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            return true;
        }
        // Paper 1.21.4 reports CHORUS_FRUIT; Paper 1.21.5+ / 26.x reports CONSUMABLE_EFFECT.
        String name = cause.name();
        return "CHORUS_FRUIT".equals(name) || "CONSUMABLE_EFFECT".equals(name);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Frontier Expedition Caches & Bilingual Lore Books
    // ─────────────────────────────────────────────────────────────────────

    private void populateFrontierCache(Inventory inv, Location loc, Player opener) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double dist = Math.hypot(loc.getX(), loc.getZ());
        SpaceFrontierField.FrontierBiome biome = SpaceFrontierField.getBiome(loc.getX(), loc.getZ());
        SpaceFrontierField.PlanetoidInfo well = SpaceFrontierField.findGravityWell(loc.getX(), loc.getY(), loc.getZ());
        boolean mega = (well != null && well.megaMoon());

        int tier = (dist >= 3000.0) ? 4 : ((dist >= 2100.0) ? 3 : ((dist >= 1100.0) ? 2 : 1));
        if (mega) {
            tier = 5;
        }

        List<ItemStack> loot = new ArrayList<>();
        int shards = (tier >= 5) ? rnd.nextInt(3, 5) : ((tier >= 3) ? rnd.nextInt(2, 4) : rnd.nextInt(1, 3));
        loot.add(plugin.getItemCatalog().createMeteorShard(shards));

        if (biome == SpaceFrontierField.FrontierBiome.ICE_RING) {
            loot.add(new ItemStack(Material.BLUE_ICE, rnd.nextInt(4, 11)));
            loot.add(new ItemStack(Material.PRISMARINE_CRYSTALS, rnd.nextInt(4, 10)));
        } else if (biome == SpaceFrontierField.FrontierBiome.PYROCLASTIC_RIFT) {
            loot.add(new ItemStack(Material.GOLD_INGOT, rnd.nextInt(4, 10)));
            loot.add(new ItemStack(Material.GILDED_BLACKSTONE, rnd.nextInt(2, 6)));
            if (rnd.nextInt(100) < 35) {
                loot.add(new ItemStack(Material.ANCIENT_DEBRIS, 1));
            }
        } else if (biome == SpaceFrontierField.FrontierBiome.DEEP_ABYSS || biome == SpaceFrontierField.FrontierBiome.FAR_REACH) {
            loot.add(new ItemStack(Material.DIAMOND, rnd.nextInt(2, 5 + (mega ? 3 : 0))));
            loot.add(new ItemStack(Material.AMETHYST_SHARD, rnd.nextInt(6, 14)));
            if (mega || rnd.nextInt(100) < 38) {
                loot.add(new ItemStack(Material.ANCIENT_DEBRIS, mega ? rnd.nextInt(1, 3) : 1));
            }
        } else {
            loot.add(new ItemStack(Material.IRON_INGOT, rnd.nextInt(6, 15)));
            loot.add(new ItemStack(Material.COPPER_INGOT, rnd.nextInt(8, 17)));
            if (rnd.nextInt(100) < 42) {
                loot.add(new ItemStack(Material.DIAMOND, rnd.nextInt(1, 3)));
            }
        }

        if (rnd.nextInt(100) < 55) {
            loot.add(plugin.getItemCatalog().createStarFlare(rnd.nextInt(1, 3)));
        }
        if (rnd.nextInt(100) < 48) {
            loot.add(plugin.getItemCatalog().createSpaceNectar(1));
        }
        int evacChance = mega ? 65 : ((tier >= 3) ? 30 : ((tier >= 2) ? 18 : 10));
        if (rnd.nextInt(100) < evacChance) {
            loot.add(plugin.getItemCatalog().createEvacBeacon(1));
        }
        if (mega || rnd.nextInt(100) < 42) {
            int logIdx = (int) (Math.abs(SpaceFrontierField.mix64(
                    (loc.getBlockX() * 73856093L) ^ (loc.getBlockY() * 19349663L) ^ (loc.getBlockZ() * 83492791L)
            )) % EXPEDITION_LOGS_EN.length);
            loot.add(createExpeditionLogBook(logIdx, isRu(opener)));
        }

        int size = inv.getSize();
        for (ItemStack stack : loot) {
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            for (int tries = 0; tries < 12; tries++) {
                int slot = rnd.nextInt(size);
                if (inv.getItem(slot) == null) {
                    inv.setItem(slot, stack);
                    break;
                }
            }
        }
    }

    private static final String[][] EXPEDITION_LOGS_EN = {
            {"Flight Log #01", "Eng. A. Mercer",
                    "Rocky Archipelago, Day 4.\n\nWe exited the hub through the Eastern Gateway. Out here silence rules: no beacons, only basalt crunching softly under boots in 0.22g lunar gravity.",
                    "Deep inside the crater we uncovered a crystal seam. Take whatever supplies remain in this barrel — we are heading for the Ice Ring."},
            {"Flight Log #02", "Nav. E. Vance",
                    "Rocky Archipelago, Day 9.\n\nOur direction-finder picked up a faint signal 280 meters north. In deep vacuum the RCS pack slips smoothly into cruise speed — just watch your braking distance.",
                    "We planted a copper survey mast on the upper ridge so the next crew can verify their vector."},
            {"Flight Log #03", "Capt. D. Vance",
                    "Ice Ring, Day 14.\n\nHelmet exterior thermals dropped off the scale. Beneath the blue ice crust we broke into a cavern lit naturally by prismarine and sea lanterns.",
                    "Half our shuttle fuselage froze into the ridge. Calling an Evac Pod home and leaving our spare cargo here."},
            {"Flight Log #04", "Geol. I. Chen",
                    "Ice Ring, Day 18.\n\nFound pristine crystal clusters inside a glacial core. Breathing feels remarkably calm out here surrounded only by starlight and glowing frost.",
                    "Explorer tip: listen to your analog direction-finder pitch — the sharper the chime, the closer your aim is to the signal."},
            {"Flight Log #05", "Mech. S. Koval",
                    "Pyroclastic Rift, Day 22.\n\nIn the southeast sector the stones still radiate heat from ancient eruptions. Rich veins of gold and ancient debris lie buried inside the basalt.",
                    "Careful while deep-drilling: sealed magma pockets lurk near the core. Our derrick warped, but this supply stash held."},
            {"Flight Log #06", "Pilot M. Alvarez",
                    "Pyroclastic Rift, Day 25.\n\nCaught a silver comet dust stream along the belt boundary. It carried us four hundred meters effortlessly without spending a single thruster charge.",
                    "If you brought Space Nectar from Eden-9, drink it before diving into dark rifts — night vision down here is priceless."},
            {"Flight Log #07", "Biol. O. Sato",
                    "Deep Abyss, Day 31.\n\nPast two thousand meters the belt turns eerie. Hollow planetoids wrapped in sculk and crying obsidian drift in total darkness.",
                    "Yet we found a natural Quartz Oasis: a sealed glass dome sheltering living moss and a fresh spring in the middle of vacuum."},
            {"Flight Log #08", "Comms N. Brooks",
                    "Deep Abyss, Day 36.\n\nInspected a shattered hull module wedged into an obsidian cliff. Its reactor went cold long ago, yet the rooftop beacon still flickers faintly.",
                    "No idea which station lost this module, so we stowed spare shards and star flares inside its cargo alcove."},
            {"Flight Log #09", "Scout V. Orlov",
                    "Far Reach, Day 44.\n\nThree thousand meters out from {station}. Even optical telescopes can no longer resolve the hub. Rocky, glacial, and volcanic worlds alternate unpredictably.",
                    "No signs exist out here — only your compass bearing, your instinct, and a spare Evac Beacon in your pack."},
            {"Flight Log #10", "Capt. R. Hale",
                    "Far Reach · Mega-Moon.\n\nThe direction-finder went wild three hundred meters before this colossus. Twin cavern tiers, a central shaft, and a sealed ancient vault at the heart of the moon.",
                    "We took only core samples. The vault belongs to whoever dares fly out here after us."},
            {"Flight Log #11", "Nav. T. Rivera",
                    "Deep Vacuum, 4,200m Mark.\n\nReminder to every explorer: never cross past the outer belt without an Evac Landing Beacon or reserve funds for an express return.",
                    "Still, the view of the starfield from this far out is worth every meter."},
            {"Flight Log #12", "{station} Archivist",
                    "Mission Control Bulletin for Frontier Crews.\n\nOpen space extends ten thousand blocks in every direction beyond the hub. Every planetoid can be mined, mapped, and settled.",
                    "Safe flying, pioneer. {station} Station is always waiting for your return."}
    };

    private static final String[][] EXPEDITION_LOGS_RU = {
            {"Бортовой журнал №01", "Инженер А. Морозов",
                    "Каменный Архипелаг, день 4.\n\nМы вышли за пределы хаба через восточные Врата. Здесь царит удивительная тишина: никаких табло, только мягкий хруст базальта под сапогами в лунной гравитации 0.22g.",
                    "В глубине кратера нашли кристаллическую жилу. Если вы читаете эту запись — берите припасы из бочки, мы движемся к Ледяному Кольцу."},
            {"Бортовой журнал №02", "Штурман Е. Соколова",
                    "Каменный Архипелаг, день 9.\n\nНаш пеленгатор поймал слабый отклик в 280 метрах к северу. В глубоком вакууме ранец легко выходит на крейсерский ход — главное не промахнуться мимо планетоида.",
                    "Оставили на гребне медную мачту с лампой, чтобы следующая экспедиция могла сверить курс."},
            {"Бортовой журнал №03", "Капитан Д. Громов",
                    "Ледяное Кольцо, день 14.\n\nТемпература за стеклом шлема опустилась ниже предела шкалы. Под толщей синего льда мы вскрыли грот, освещённый призмарином и морскими фонарями.",
                    "Половина корпуса нашего челнока вмёрзла в склон. Мы вызываем капсулу по Посадочному маяку эвакуации. Остатки груза оставляем вам."},
            {"Бортовой журнал №04", "Геолог И. Волкова",
                    "Ледяное Кольцо, день 18.\n\nВнутри кометного ядра нашли чистейшие друзы. Удивительно, как спокойно здесь дышится в скафандре, когда вокруг лишь звёздная пыль и сияющий лёд.",
                    "Совет путешественнику: прислушивайтесь к тональности радиопеленгатора — чем выше звук, тем точнее вы держите курс."},
            {"Бортовой журнал №05", "Механик С. Ковалёв",
                    "Пирокластический Разлом, день 22.\n\nВ юго-восточном секторе камни ещё тёплые от древних извержений. В недрах чёрного базальта попадаются жилы золота и незеритовых обломков.",
                    "Будьте осторожны при глубоком бурении: внутри ядра скрыты раскалённые полости. Нашу вышку оплавило, но тайник уцелел."},
            {"Бортовой журнал №06", "Пилот М. Белова",
                    "Пирокластический Разлом, день 25.\n\nПоймали серебристый кометный поток на границе пояса. Он буквально подхватил нас и пронёс четыреста метров без единой траты заряда.",
                    "Если у вас есть Космический нектар «Эдема», выпейте его перед спуском в пещеры — ночное зрение в разломах бесценно."},
            {"Бортовой журнал №07", "Биолог О. Крылова",
                    "Глубокая Бездна, день 31.\n\nЗа отметкой в две тысячи метров начинается странный пояс. Планетоиды здесь полые, поросшие скалком и плачущим обсидианом.",
                    "Но самое невероятное — естественные Кварцевые Оазисы: стеклянные купола с живым мхом и чистым родником посреди абсолютного вакуума."},
            {"Бортовой журнал №08", "Связист Н. Титов",
                    "Глубокая Бездна, день 36.\n\nМы осмотрели обломок старого модуля, застрявший в скале. Реактор давно погас, а маяк наверху всё ещё слабо мерцает в темноте.",
                    "Никто не знает, какой станции принадлежал этот отсек, но в его грузовой нише мы оставили часть наших осколков и сигнальных ракет."},
            {"Бортовой журнал №09", "Исследователь В. Орлов",
                    "Дальний Предел, день 44.\n\nТри тысячи метров от станции «{station}». Хаб уже не виден даже в оптический прицел. Вокруг меняются каменные, ледяные и вулканические миры.",
                    "Здесь нет ни одного указателя — только ваша интуиция, пеленгатор и запасной маяк эвакуации в рюкзаке."},
            {"Бортовой журнал №10", "Капитан Р. Савин",
                    "Дальний Предел · Мега-Луна.\n\nПеленгатор сошёл с ума за триста метров до этого гиганта. Два яруса пещер, вертикальный колодец и запечатанное древнее хранилище в самом сердце луны.",
                    "Мы взяли лишь образцы породы. Сокровищница принадлежит тем, кто рискнёт долететь сюда вслед за нами."},
            {"Бортовой журнал №11", "Навигатор Т. Зайцева",
                    "Глубокий вакуум, отметка 4 200 м.\n\nНапоминание каждому исследователю: никогда не выходите за пределы пояса без Посадочного маяка эвакуации или запаса средств для экстренного возврата.",
                    "Впрочем, вид на млечную пустоту отсюда стоит любого пути."},
            {"Бортовой журнал №12", "Архивариус «{station}»",
                    "Сводка ЦУП для экипажей Фронтира.\n\nОткрытый космос простирается на десять тысяч метров во все стороны от хаба. Каждый планетоид можно исследовать, бурить и обустраивать лагеря.",
                    "Удачного полёта, первопроходец. Станция «{station}» всегда ждёт вашего возвращения."}
    };

    private ItemStack createExpeditionLogBook(int index, boolean russian) {
        String[][] table = russian ? EXPEDITION_LOGS_RU : EXPEDITION_LOGS_EN;
        int safeIdx = Math.floorMod(index, table.length);
        String[] data = table[safeIdx];
        String st = stationName();
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK, 1);
        if (book.getItemMeta() instanceof BookMeta meta) {
            String title = data[0].replace("{station}", st);
            String author = data[1].replace("{station}", st);
            meta.setTitle(title);
            meta.setAuthor(author);
            meta.setGeneration(BookMeta.Generation.ORIGINAL);
            meta.displayName(ChatUi.clean(Component.text("✦ " + title, ChatUi.GOLD)));
            List<Component> pages = new ArrayList<>();
            for (int i = 2; i < data.length; i++) {
                pages.add(Component.text(data[i].replace("{station}", st), NamedTextColor.BLACK));
            }
            meta.pages(pages);
            book.setItemMeta(meta);
        }
        return book;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Player Lifecycle Cleanup (Guaranteed Gravity/Attribute Restoration)
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (!isInOrbitWorld(player)) {
            stripSpaceModifiers(player, true);
            zeroGravityPlayers.remove(id);
            lastGravityZone.remove(id);
            lastRcsImpulseMs.remove(id);
            lastPassivePingMs.remove(id);
            activeRaces.remove(id);
            geodePuzzleStates.remove(id);
            zaryaPowerStates.remove(id);
            echoPuzzleStates.remove(id);
            suppressTelemetryUntilMs.remove(id);
        } else {
            World orbitWorld = player.getWorld();
            ensureOrbitVisualsAlive(orbitWorld);
            updateDockingConsoleText(orbitWorld);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        stripSpaceModifiers(player, true);
        zeroGravityPlayers.remove(id);
        lastGravityZone.remove(id);
        lastRcsImpulseMs.remove(id);
        lastInteractMs.remove(id);
        lastScannerPulseMs.remove(id);
        lastPassivePingMs.remove(id);
        suppressTelemetryUntilMs.remove(id);
        activeRaces.remove(id);
        geodePuzzleStates.remove(id);
        kryosCollectedBoxes.remove(id);
        zaryaPowerStates.remove(id);
        echoPuzzleStates.remove(id);
        String prefix = id + ":";
        boostRingCooldowns.keySet().removeIf(k -> k.startsWith(prefix));
        catapultCooldowns.keySet().removeIf(k -> k.startsWith(prefix));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        UUID id = player.getUniqueId();
        stripSpaceModifiers(player, true);
        zeroGravityPlayers.remove(id);
        lastGravityZone.remove(id);
        activeRaces.remove(id);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        stripSpaceModifiers(player, true);
        zeroGravityPlayers.remove(player.getUniqueId());
        lastGravityZone.remove(player.getUniqueId());
        if (isInOrbitWorld(player)) {
            ensureOrbitVisualsAlive(player.getWorld());
            updateDockingConsoleText(player.getWorld());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        stripSpaceModifiers(player, false);
        zeroGravityPlayers.remove(id);
        lastGravityZone.remove(id);
        activeRaces.remove(id);
        World orbitWorld = getOrbitWorld();
        if (orbitWorld != null && isInOrbitWorld(event.getRespawnLocation().getWorld())) {
            event.setRespawnLocation(getDockingSpawnLocation(orbitWorld));
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Internal State Records & Visual Holders
    // ─────────────────────────────────────────────────────────────────────

    private record LandmarkTarget(
            RocketDataStore.OrbitLandmark landmark,
            double x,
            double y,
            double z,
            double scanRadius
    ) {
    }

    private static final class ActiveRaceRun {
        final long startMs;
        int nextExpectedRing;

        ActiveRaceRun(long startMs, int nextExpectedRing) {
            this.startMs = startMs;
            this.nextExpectedRing = nextExpectedRing;
        }
    }

    private static final class GeodePuzzleState {
        final Set<String> activatedIds = new HashSet<>();
        long windowExpiresMs;
        long coreUnlockedUntilMs;

        GeodePuzzleState(long windowExpiresMs) {
            this.windowExpiresMs = windowExpiresMs;
        }
    }

    private static final class ActiveDrillSequence {
        final UUID initiatorUuid;
        final RocketModelRig.FxMeshHandle beamHandle;
        int step;
        final int maxSteps;

        ActiveDrillSequence(UUID initiatorUuid, RocketModelRig.FxMeshHandle beamHandle, int step, int maxSteps) {
            this.initiatorUuid = initiatorUuid;
            this.beamHandle = beamHandle;
            this.step = step;
            this.maxSteps = maxSteps;
        }
    }

    private static final class ActiveEdenCycle {
        final UUID initiatorUuid;
        int step;
        final int maxSteps;

        ActiveEdenCycle(UUID initiatorUuid, int step, int maxSteps) {
            this.initiatorUuid = initiatorUuid;
            this.step = step;
            this.maxSteps = maxSteps;
        }
    }

    private static final class ActiveEvacBeacon {
        final UUID ownerUuid;
        final Location padLocation;
        final Location beaconLocation;
        RocketModelRig.FxMeshHandle beaconHandle;
        RocketModelRig.FxMeshHandle capsuleHandle;
        RocketModelRig.FxMeshHandle plasmaHandle;
        Interaction hitbox;
        org.bukkit.entity.TextDisplay label;
        int step = 0;
        boolean autoPrompted = false;

        ActiveEvacBeacon(UUID ownerUuid, Location padLocation, Location beaconLocation, RocketModelRig.FxMeshHandle beaconHandle) {
            this.ownerUuid = ownerUuid;
            this.padLocation = padLocation;
            this.beaconLocation = beaconLocation;
            this.beaconHandle = beaconHandle;
        }
    }

    private static final class ZaryaPowerState {
        boolean breaker1;
        boolean breaker2;
        long windowExpiresMs;
        long vaultUnlockedUntilMs;

        ZaryaPowerState(long windowExpiresMs) {
            this.windowExpiresMs = windowExpiresMs;
        }
    }

    private static final class EchoPuzzleState {
        final int[] sequence;
        int inputIndex;
        boolean demoPlaying = true;
        final long expiresMs;

        EchoPuzzleState(int[] sequence, long expiresMs) {
            this.sequence = sequence;
            this.expiresMs = expiresMs;
        }
    }

    private record MeteorDruseVisual(
            OrbitalSectorBuilder.AsteroidPlacement node,
            BlockDisplay crystal,
            Interaction hitbox,
            org.bukkit.entity.TextDisplay label
    ) {
        boolean isAlive() {
            return crystal != null && crystal.isValid()
                    && hitbox != null && hitbox.isValid()
                    && label != null && label.isValid();
        }
    }

    private record PoiCrystalVisual(
            OrbitalSectorBuilder.PoiNodeSpec node,
            BlockDisplay prop,
            Interaction hitbox,
            org.bukkit.entity.TextDisplay label
    ) {
        boolean isAlive() {
            return prop != null && prop.isValid()
                    && hitbox != null && hitbox.isValid()
                    && label != null && label.isValid();
        }
    }

    private record InteractiveStationRig(
            BlockDisplay prop,
            RocketModelRig.FxMeshHandle holo,
            Interaction hitbox,
            org.bukkit.entity.TextDisplay label
    ) {
        InteractiveStationRig(BlockDisplay prop, Interaction hitbox, org.bukkit.entity.TextDisplay label) {
            this(prop, null, hitbox, label);
        }

        boolean matches(UUID id) {
            return id != null && hitbox != null && id.equals(hitbox.getUniqueId());
        }

        boolean isAlive() {
            return hitbox != null && hitbox.isValid()
                    && label != null && label.isValid()
                    && (prop == null || prop.isValid())
                    && (holo == null || holo.isAlive());
        }

        void collectUuids(Set<UUID> out) {
            if (prop != null) out.add(prop.getUniqueId());
            if (holo != null) holo.collectEntityUuids(out);
            if (hitbox != null) out.add(hitbox.getUniqueId());
            if (label != null) out.add(label.getUniqueId());
        }

        void remove() {
            RocketModelRig.safeRemoveEntity(prop);
            if (holo != null) holo.remove();
            RocketModelRig.safeRemoveEntity(hitbox);
            RocketModelRig.safeRemoveEntity(label);
        }
    }

    private static final class ShootingStar {
        double x;
        double y;
        double z;
        final double vx;
        final double vy;
        final double vz;
        int stepsLeft;

        ShootingStar(double x, double y, double z, double vx, double vy, double vz, int stepsLeft) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.stepsLeft = stepsLeft;
        }
    }
}
