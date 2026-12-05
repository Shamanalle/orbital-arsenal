package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshot;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshotCodec;
import com.kasper.orbitalarsenal.common.rollback.OverlappingRollbackOwnership;
import com.kasper.orbitalarsenal.common.rollback.SavedBlockState;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

/**
 * Thread-safe persistent state store for OrbitalArsenal:
 * <ul>
 *   <li>{@code pads.yml} — deployed launch pads, ABM auto-defense flags, and single-use anti-dupe UUID tokens.</li>
 *   <li>{@code orbit-state.yml} — orbital sector build version, launch origin coordinates, asteroid &amp; activity
 *       cooldowns, Pioneer probe claims, first-orbit kit claims, Orbit Atlas discoveries/rewards, and Apollo EVA race records.</li>
 *   <li>{@code player-stats.yml} — personal and global astronaut statistics and Frontier cache counters.</li>
 *   <li>{@code cargo-deliveries.yml} — crash-safe serialized orbital cargo pod deliveries.</li>
 *   <li>{@code crater-snapshots.bin.gz} — high-speed binary GZIP palette crater snapshots via {@link CraterSnapshotCodec}
 *       (magic {@code 0x4F415253} {@code "OARS"}).</li>
 * </ul>
 */
public final class RocketDataStore {

    public static final int MAX_SNAPSHOTS = 10;
    public static final int MAX_PENDING_ROLLBACK_SNAPSHOTS = OverlappingRollbackOwnership.MAX_PENDING_ROLLBACK_SNAPSHOTS;

    private final Object lock = new Object();
    private final File dataFolder;
    private final File padsFile;
    private final File orbitStateFile;
    private final File playerStatsFile;
    private final File cargoDeliveriesFile;
    private final Path snapshotsPath;
    private final Logger logger;

    private final Map<String, PadRecord> pads = new LinkedHashMap<>();
    private final Map<UUID, TokenRecord> tokens = new LinkedHashMap<>();
    private final Map<UUID, StoredLocation> orbitOrigins = new HashMap<>();
    private final Map<String, Long> asteroidCooldowns = new HashMap<>();
    private final Map<String, Long> activityCooldowns = new HashMap<>();
    private final Map<UUID, PlayerRocketStats> playerStats = new HashMap<>();
    private final Map<UUID, Integer> frontierCachesOpened = new HashMap<>();
    private final Set<UUID> claimedProbes = new HashSet<>();
    private final Set<UUID> claimedFirstOrbitKits = new HashSet<>();
    private final Map<UUID, Set<String>> atlasDiscovered = new HashMap<>();
    private final Set<UUID> atlasClaimed = new HashSet<>();
    private final Map<UUID, RaceEntry> raceRecords = new HashMap<>();
    private final Map<String, CargoDelivery> cargoDeliveries = new LinkedHashMap<>();
    private final Map<String, CraterSnapshot> snapshots = new LinkedHashMap<>();

    private int orbitBuildVersion = 0;
    private boolean stateDirty = false;
    private boolean snapshotsDirty = false;

    public RocketDataStore(File dataFolder, Logger logger) {
        this.dataFolder = dataFolder;
        this.padsFile = new File(dataFolder, "pads.yml");
        this.orbitStateFile = new File(dataFolder, "orbit-state.yml");
        this.playerStatsFile = new File(dataFolder, "player-stats.yml");
        this.cargoDeliveriesFile = new File(dataFolder, "cargo-deliveries.yml");
        this.snapshotsPath = new File(dataFolder, "crater-snapshots.bin.gz").toPath();
        this.logger = logger;
    }

    // ─── Data Models ───

    public static final class PadRecord {
        private final String id;
        private final UUID ownerUuid;
        private final String ownerName;
        private final String worldName;
        private final int blockX;
        private final int blockY;
        private final int blockZ;
        private final float yaw;
        private final long createdAt;

        private WarheadClass loadedRocket;
        private ImpactMode impactMode = ImpactMode.SAFE;
        private UUID loadedTokenId;
        private boolean autoDefense = true;

        private boolean hasTarget;
        private String targetWorldName;
        private double targetX;
        private double targetY;
        private double targetZ;
        private String targetLabel;
        private UUID targetPlayerUuid;

        public PadRecord(
                String id,
                UUID ownerUuid,
                String ownerName,
                String worldName,
                int blockX,
                int blockY,
                int blockZ,
                float yaw,
                long createdAt
        ) {
            this.id = id;
            this.ownerUuid = ownerUuid;
            this.ownerName = (ownerName != null && !ownerName.isBlank()) ? ownerName : "Unknown";
            this.worldName = worldName;
            this.blockX = blockX;
            this.blockY = blockY;
            this.blockZ = blockZ;
            this.yaw = yaw;
            this.createdAt = createdAt;
        }

        public String id() { return id; }
        public UUID ownerUuid() { return ownerUuid; }
        public String ownerName() { return ownerName; }
        public String worldName() { return worldName; }
        public int blockX() { return blockX; }
        public int blockY() { return blockY; }
        public int blockZ() { return blockZ; }
        public float yaw() { return yaw; }
        public long createdAt() { return createdAt; }

        public WarheadClass loadedRocket() { return loadedRocket; }
        public void setLoadedRocket(WarheadClass loadedRocket) { this.loadedRocket = loadedRocket; }

        public ImpactMode impactMode() { return impactMode != null ? impactMode : ImpactMode.SAFE; }
        public void setImpactMode(ImpactMode mode) { this.impactMode = mode != null ? mode : ImpactMode.SAFE; }

        public UUID loadedTokenId() { return loadedTokenId; }
        public void setLoadedTokenId(UUID tokenId) { this.loadedTokenId = tokenId; }

        public boolean autoDefense() { return autoDefense; }
        public void setAutoDefense(boolean autoDefense) { this.autoDefense = autoDefense; }

        public boolean hasTarget() { return hasTarget; }
        public String targetWorldName() { return targetWorldName; }
        public double targetX() { return targetX; }
        public double targetY() { return targetY; }
        public double targetZ() { return targetZ; }
        public String targetLabel() { return targetLabel; }
        public UUID targetPlayerUuid() { return targetPlayerUuid; }

        public void setTarget(String worldName, double x, double y, double z, String label, UUID playerUuid) {
            this.hasTarget = worldName != null && !worldName.isBlank();
            this.targetWorldName = worldName;
            this.targetX = x;
            this.targetY = y;
            this.targetZ = z;
            this.targetLabel = label;
            this.targetPlayerUuid = playerUuid;
        }

        public void clearTarget() {
            this.hasTarget = false;
            this.targetWorldName = null;
            this.targetX = 0.0;
            this.targetY = 0.0;
            this.targetZ = 0.0;
            this.targetLabel = null;
            this.targetPlayerUuid = null;
        }

        public Location getOriginLocation() {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                return null;
            }
            return new Location(world, blockX + 0.5, blockY, blockZ + 0.5, yaw, 0.0f);
        }

        public Location getTargetLocation() {
            if (!hasTarget || targetWorldName == null) {
                return null;
            }
            World world = Bukkit.getWorld(targetWorldName);
            if (world == null) {
                return null;
            }
            return new Location(world, targetX, targetY, targetZ);
        }

        public String coordsSummary() {
            return worldName + " (" + blockX + ", " + blockY + ", " + blockZ + ")";
        }
    }

    public record PlayerRocketStats(
            int launches,
            int orbitVisits,
            int meteorsMined,
            int intercepts,
            int gadgetsCrafted
    ) {
        public static final PlayerRocketStats EMPTY = new PlayerRocketStats(0, 0, 0, 0, 0);
    }

    /**
     * Eleven cosmic landmarks in the Orbital Atlas.
     */
    public enum OrbitLandmark {
        STATION(
                "station",
                "Orbital Hub Station",
                "Sector Center (0, 140, 0)",
                "Three-deck orbital complex with Helios reactor, Bridge, Astro-Forge, and drop pod docks",
                Material.BEACON
        ),
        GEODE(
                "geode",
                "Great Crystal Geode",
                "Northeast (+95, 146, -68)",
                "Giant amethyst megalith housing three harmonic crystal resonators",
                Material.AMETHYST_CLUSTER
        ),
        CRATER7_DRILL(
                "crater7_drill",
                "Crater-7 Drill Base",
                "Northwest (-118, 138, -82)",
                "Industrial asteroid outpost equipped with an orbital plasma mining drill",
                Material.HOPPER
        ),
        KRYOS_COMET(
                "kryos_comet",
                "Kryos Ice Comet",
                "Southwest (-96, 158, +108)",
                "Ancient glacial comet with an ice tunnel, cryo-beacon, and Pioneer-1 probe cache",
                Material.BLUE_ICE
        ),
        VOID_ANOMALY(
                "void_anomaly",
                "Void Shard Anomaly",
                "Southeast (+116, 156, +102)",
                "Fractured asteroid suspending a spinning 3D gravitational singularity core",
                Material.CRYING_OBSIDIAN
        ),
        APOLLO_RANGE(
                "apollo_range",
                "Apollo EVA Range",
                "East (+155, 144, +6)",
                "Finish deck of the 10-ring zero-G EVA speedrun course and pilot leaderboard",
                Material.ELYTRA
        ),
        EDEN_BIODOME(
                "eden_biodome",
                "Eden-9 Biodome",
                "Far West (-215, 148, +22)",
                "Pressurized 1.0g botanical dome cradling the Tree of Life and Cosmic Nectar",
                Material.CHERRY_SAPLING
        ),
        ZARYA_CRUISER(
                "zarya_cruiser",
                "Zarya Cruiser Wreck",
                "Far Northeast (+215, 160, -145)",
                "Broken starship hull with emergency power breakers and the Captain's vault",
                Material.COPPER_BULB
        ),
        ECHO_MONOLITH(
                "echo_monolith",
                "Echo Monolith Temple",
                "Far South (+18, 174, +238)",
                "Ancient orbital temple with 4 resonance obelisks and the Echo of the Void puzzle",
                Material.GILDED_BLACKSTONE
        ),
        MIRROR_OBSERVATORY(
                "mirror_observatory",
                "Mirror Observatory",
                "Far Northwest (-168, 176, -210)",
                "Orbital telescope overlooking the ringed gas giant with meteor shower control",
                Material.SPYGLASS
        ),
        SATURN_VISTA(
                "saturn_vista",
                "Ringed Giant Vista",
                "Far North (0, 196, -310)",
                "Monumental ringed planet looming over the Observatory and Station Bridge",
                Material.SUNFLOWER
        );

        private final String id;
        private final String title;
        private final String directionHint;
        private final String description;
        private final Material icon;

        OrbitLandmark(String id, String title, String directionHint, String description, Material icon) {
            this.id = id;
            this.title = title;
            this.directionHint = directionHint;
            this.description = description;
            this.icon = icon;
        }

        public String id() { return id; }
        public String title() { return title; }
        public String directionHint() { return directionHint; }
        public String description() { return description; }
        public Material icon() { return icon; }

        public static int totalCount() {
            return values().length;
        }

        public static OrbitLandmark fromId(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String norm = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
            for (OrbitLandmark lm : values()) {
                if (lm.id.equals(norm)) {
                    return lm;
                }
            }
            return null;
        }
    }

    public record RaceEntry(UUID playerUuid, String playerName, long bestMillis) {
    }

    public static final class CargoDelivery {
        private final String id;
        private final UUID senderUuid;
        private final String senderName;
        private final UUID recipientUuid;
        private final String recipientName;
        private String worldName;
        private double x;
        private double y;
        private double z;
        private final long createdAtMs;
        private final List<ItemStack> items;
        private boolean claimed;

        public CargoDelivery(
                String id,
                UUID senderUuid,
                String senderName,
                UUID recipientUuid,
                String recipientName,
                String worldName,
                double x,
                double y,
                double z,
                long createdAtMs,
                List<ItemStack> items
        ) {
            this(id, senderUuid, senderName, recipientUuid, recipientName, worldName, x, y, z, createdAtMs, items, false);
        }

        public CargoDelivery(
                String id,
                UUID senderUuid,
                String senderName,
                UUID recipientUuid,
                String recipientName,
                String worldName,
                double x,
                double y,
                double z,
                long createdAtMs,
                List<ItemStack> items,
                boolean claimed
        ) {
            this.id = id;
            this.senderUuid = senderUuid;
            this.senderName = (senderName != null && !senderName.isBlank()) ? senderName : "Astronaut";
            this.recipientUuid = recipientUuid;
            this.recipientName = (recipientName != null && !recipientName.isBlank()) ? recipientName : "Player";
            this.worldName = (worldName != null && !worldName.isBlank()) ? worldName : "world";
            this.x = x;
            this.y = y;
            this.z = z;
            this.createdAtMs = createdAtMs;
            List<ItemStack> cloned = new ArrayList<>();
            if (items != null) {
                for (ItemStack it : items) {
                    if (it != null && !it.getType().isAir() && it.getAmount() > 0) {
                        cloned.add(it.clone());
                    }
                }
            }
            this.items = Collections.unmodifiableList(cloned);
            this.claimed = claimed;
        }

        public String id() { return id; }
        public UUID senderUuid() { return senderUuid; }
        public String senderName() { return senderName; }
        public UUID recipientUuid() { return recipientUuid; }
        public String recipientName() { return recipientName; }
        public String worldName() { return worldName; }
        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        public long createdAtMs() { return createdAtMs; }
        public boolean isClaimed() { return claimed; }

        public List<ItemStack> items() {
            List<ItemStack> copy = new ArrayList<>(items.size());
            for (ItemStack it : items) {
                copy.add(it.clone());
            }
            return copy;
        }

        public Location targetLocation() {
            World w = Bukkit.getWorld(worldName);
            return w != null ? new Location(w, x, y, z) : null;
        }
    }

    public record TokenRecord(
            UUID tokenId,
            String kind,
            String warheadClassId,
            String impactModeId,
            UUID issuedTo,
            long issuedAt,
            boolean consumed,
            long consumedAt
    ) {
        public String rocketTypeId() {
            return warheadClassId;
        }
    }

    private record StoredLocation(String worldName, double x, double y, double z, float yaw, float pitch) {
        Location toBukkit() {
            World w = Bukkit.getWorld(worldName);
            return w != null ? new Location(w, x, y, z, yaw, pitch) : null;
        }
    }

    // ─── Load & Atomic Save ───

    public void load() {
        synchronized (lock) {
            if (!dataFolder.exists()) {
                dataFolder.mkdirs();
            }
            clearInMemoryStateLocked();
            loadPadsAndTokensLocked();
            loadOrbitStateLocked();
            loadPlayerStatsLocked();
            loadCargoDeliveriesLocked();
            loadSnapshotsLocked();
            stateDirty = false;
            snapshotsDirty = false;
        }
    }

    private void clearInMemoryStateLocked() {
        pads.clear();
        tokens.clear();
        orbitOrigins.clear();
        asteroidCooldowns.clear();
        activityCooldowns.clear();
        playerStats.clear();
        frontierCachesOpened.clear();
        claimedProbes.clear();
        claimedFirstOrbitKits.clear();
        atlasDiscovered.clear();
        atlasClaimed.clear();
        raceRecords.clear();
        cargoDeliveries.clear();
        orbitBuildVersion = 0;
    }

    private void loadPadsAndTokensLocked() {
        if (!padsFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(padsFile);
        ConfigurationSection padsSec = yaml.getConfigurationSection("pads");
        if (padsSec != null) {
            for (String padId : padsSec.getKeys(false)) {
                ConfigurationSection s = padsSec.getConfigurationSection(padId);
                if (s == null) {
                    continue;
                }
                String worldName = s.getString("world");
                if (worldName == null || worldName.isBlank()) {
                    continue;
                }
                UUID ownerUuid = parseUuid(s.getString("owner-uuid"));
                String ownerName = s.getString("owner-name", "Player");
                PadRecord rec = new PadRecord(
                        padId,
                        ownerUuid,
                        ownerName,
                        worldName,
                        s.getInt("x"),
                        s.getInt("y"),
                        s.getInt("z"),
                        (float) s.getDouble("yaw", 0.0),
                        s.getLong("created-at", System.currentTimeMillis())
                );
                rec.setLoadedRocket(WarheadClass.fromId(s.getString("loaded-rocket")));
                rec.setImpactMode(ImpactMode.fromId(s.getString("impact-mode"), ImpactMode.SAFE));
                rec.setLoadedTokenId(parseUuid(s.getString("loaded-token-id")));
                rec.setAutoDefense(s.getBoolean("auto-defense", true));
                if (s.getBoolean("has-target", false)) {
                    rec.setTarget(
                            s.getString("target-world"),
                            s.getDouble("target-x"),
                            s.getDouble("target-y"),
                            s.getDouble("target-z"),
                            s.getString("target-label"),
                            parseUuid(s.getString("target-player-uuid"))
                    );
                }
                pads.put(padId, rec);
            }
        }

        ConfigurationSection tokSec = yaml.getConfigurationSection("tokens");
        if (tokSec != null) {
            for (String rawId : tokSec.getKeys(false)) {
                UUID id = parseUuid(rawId);
                ConfigurationSection s = tokSec.getConfigurationSection(rawId);
                if (id == null || s == null) {
                    continue;
                }
                tokens.put(id, new TokenRecord(
                        id,
                        s.getString("kind", ""),
                        s.getString("warhead-class", s.getString("rocket-type", "")),
                        s.getString("impact-mode", ImpactMode.SAFE.id()),
                        parseUuid(s.getString("issued-to")),
                        s.getLong("issued-at", 0L),
                        s.getBoolean("consumed", false),
                        s.getLong("consumed-at", 0L)
                ));
            }
        }
    }

    private void loadOrbitStateLocked() {
        if (!orbitStateFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(orbitStateFile);
        orbitBuildVersion = yaml.getInt("orbit-build-version", 0);

        ConfigurationSection originsSec = yaml.getConfigurationSection("orbit-origins");
        if (originsSec != null) {
            for (String rawUuid : originsSec.getKeys(false)) {
                UUID pid = parseUuid(rawUuid);
                ConfigurationSection s = originsSec.getConfigurationSection(rawUuid);
                if (pid == null || s == null) {
                    continue;
                }
                String w = s.getString("world");
                if (w == null || w.isBlank()) {
                    continue;
                }
                orbitOrigins.put(pid, new StoredLocation(
                        w,
                        s.getDouble("x"),
                        s.getDouble("y"),
                        s.getDouble("z"),
                        (float) s.getDouble("yaw", 0.0),
                        (float) s.getDouble("pitch", 0.0)
                ));
            }
        }

        long now = System.currentTimeMillis();
        ConfigurationSection cdSec = yaml.getConfigurationSection("asteroid-cooldowns");
        if (cdSec != null) {
            for (String key : cdSec.getKeys(false)) {
                long expiresAt = cdSec.getLong(key, 0L);
                if (expiresAt > now) {
                    asteroidCooldowns.put(key, expiresAt);
                }
            }
        }

        ConfigurationSection actCdSec = yaml.getConfigurationSection("activity-cooldowns");
        if (actCdSec != null) {
            for (String key : actCdSec.getKeys(false)) {
                long expiresAt = actCdSec.getLong(key, 0L);
                if (expiresAt > now) {
                    activityCooldowns.put(key, expiresAt);
                }
            }
        }

        for (String rawUuid : yaml.getStringList("claimed-probes")) {
            UUID pid = parseUuid(rawUuid);
            if (pid != null) {
                claimedProbes.add(pid);
            }
        }

        for (String rawUuid : yaml.getStringList("first-orbit-kits")) {
            UUID pid = parseUuid(rawUuid);
            if (pid != null) {
                claimedFirstOrbitKits.add(pid);
            }
        }

        ConfigurationSection atlasSec = yaml.getConfigurationSection("atlas-discovered");
        if (atlasSec != null) {
            for (String rawUuid : atlasSec.getKeys(false)) {
                UUID pid = parseUuid(rawUuid);
                if (pid == null) {
                    continue;
                }
                Set<String> ids = new LinkedHashSet<>();
                for (String rawId : atlasSec.getStringList(rawUuid)) {
                    if (rawId != null && !rawId.isBlank()) {
                        ids.add(rawId.trim().toLowerCase(Locale.ROOT));
                    }
                }
                if (!ids.isEmpty()) {
                    atlasDiscovered.put(pid, ids);
                }
            }
        }

        for (String rawUuid : yaml.getStringList("atlas-claimed")) {
            UUID pid = parseUuid(rawUuid);
            if (pid != null) {
                atlasClaimed.add(pid);
            }
        }

        ConfigurationSection raceSec = yaml.getConfigurationSection("eva-race-records");
        if (raceSec != null) {
            for (String rawUuid : raceSec.getKeys(false)) {
                UUID pid = parseUuid(rawUuid);
                ConfigurationSection s = raceSec.getConfigurationSection(rawUuid);
                if (pid == null || s == null) {
                    continue;
                }
                long bestMs = s.getLong("best-ms", 0L);
                if (bestMs <= 0L) {
                    continue;
                }
                String name = s.getString("name", "Pilot");
                raceRecords.put(pid, new RaceEntry(pid, (name != null && !name.isBlank()) ? name : "Pilot", bestMs));
            }
        }
    }

    private void loadPlayerStatsLocked() {
        if (!playerStatsFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(playerStatsFile);
        ConfigurationSection statsSec = yaml.getConfigurationSection("player-stats");
        if (statsSec != null) {
            for (String rawUuid : statsSec.getKeys(false)) {
                UUID pid = parseUuid(rawUuid);
                ConfigurationSection s = statsSec.getConfigurationSection(rawUuid);
                if (pid == null || s == null) {
                    continue;
                }
                playerStats.put(pid, new PlayerRocketStats(
                        Math.max(0, s.getInt("launches", 0)),
                        Math.max(0, s.getInt("orbit-visits", 0)),
                        Math.max(0, s.getInt("meteors-mined", 0)),
                        Math.max(0, s.getInt("intercepts", 0)),
                        Math.max(0, s.getInt("gadgets-crafted", 0))
                ));
                int fc = Math.max(0, s.getInt("frontier-caches", 0));
                if (fc > 0) {
                    frontierCachesOpened.put(pid, fc);
                }
            }
        }
    }

    private void loadCargoDeliveriesLocked() {
        if (!cargoDeliveriesFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(cargoDeliveriesFile);
        ConfigurationSection cargoSec = yaml.getConfigurationSection("cargo-deliveries");
        if (cargoSec == null) {
            return;
        }
        Base64.Decoder decoder = Base64.getDecoder();
        for (String id : cargoSec.getKeys(false)) {
            ConfigurationSection s = cargoSec.getConfigurationSection(id);
            if (s == null || s.getBoolean("claimed", false)) {
                continue;
            }
            List<ItemStack> items = new ArrayList<>();
            for (String b64 : s.getStringList("items-b64")) {
                if (b64 == null || b64.isBlank()) {
                    continue;
                }
                try {
                    ItemStack restored = ItemStack.deserializeBytes(decoder.decode(b64));
                    if (restored != null && !restored.getType().isAir() && restored.getAmount() > 0) {
                        items.add(restored);
                    }
                } catch (Throwable ex) {
                    if (logger != null) {
                        logger.warning("[DataStore] Failed to restore cargo item for " + id + ": " + ex.getMessage());
                    }
                }
            }
            if (items.isEmpty()) {
                continue;
            }
            CargoDelivery del = new CargoDelivery(
                    id,
                    parseUuid(s.getString("sender-uuid")),
                    s.getString("sender-name", "Astronaut"),
                    parseUuid(s.getString("recipient-uuid")),
                    s.getString("recipient-name", "Player"),
                    s.getString("world", "world"),
                    s.getDouble("x"),
                    s.getDouble("y"),
                    s.getDouble("z"),
                    s.getLong("created-at", System.currentTimeMillis()),
                    items,
                    false
            );
            cargoDeliveries.put(id, del);
        }
    }

    private void loadSnapshotsLocked() {
        snapshots.clear();
        try {
            for (CraterSnapshot snap : CraterSnapshotCodec.load(snapshotsPath)) {
                snapshots.put(snap.id(), snap);
            }
        } catch (IOException ex) {
            if (logger != null) {
                logger.warning("[DataStore] Failed to load crater snapshots: " + ex.getMessage());
            }
        }
    }

    public void saveIfDirtySync() {
        synchronized (lock) {
            if (stateDirty) {
                saveStateLocked();
            }
            if (snapshotsDirty) {
                saveSnapshotsLocked();
            }
        }
    }

    public void saveAllSync() {
        synchronized (lock) {
            saveStateLocked();
            saveSnapshotsLocked();
        }
    }

    public void saveStateSync() {
        synchronized (lock) {
            saveStateLocked();
        }
    }

    public void saveSnapshotsSync() {
        synchronized (lock) {
            saveSnapshotsLocked();
        }
    }

    public void saveSnapshotsIfDirtySync() {
        synchronized (lock) {
            if (snapshotsDirty) {
                saveSnapshotsLocked();
            }
        }
    }

    private void saveStateLocked() {
        savePadsAndTokensLocked();
        saveOrbitStateLocked();
        savePlayerStatsLocked();
        saveCargoDeliveriesLocked();
        stateDirty = false;
    }

    private void savePadsAndTokensLocked() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (PadRecord p : pads.values()) {
            String base = "pads." + p.id();
            yaml.set(base + ".owner-uuid", p.ownerUuid() != null ? p.ownerUuid().toString() : null);
            yaml.set(base + ".owner-name", p.ownerName());
            yaml.set(base + ".world", p.worldName());
            yaml.set(base + ".x", p.blockX());
            yaml.set(base + ".y", p.blockY());
            yaml.set(base + ".z", p.blockZ());
            yaml.set(base + ".yaw", p.yaw());
            yaml.set(base + ".created-at", p.createdAt());
            yaml.set(base + ".loaded-rocket", p.loadedRocket() != null ? p.loadedRocket().id() : null);
            yaml.set(base + ".impact-mode", p.impactMode().id());
            yaml.set(base + ".loaded-token-id", p.loadedTokenId() != null ? p.loadedTokenId().toString() : null);
            yaml.set(base + ".auto-defense", p.autoDefense());
            yaml.set(base + ".has-target", p.hasTarget());
            if (p.hasTarget()) {
                yaml.set(base + ".target-world", p.targetWorldName());
                yaml.set(base + ".target-x", p.targetX());
                yaml.set(base + ".target-y", p.targetY());
                yaml.set(base + ".target-z", p.targetZ());
                yaml.set(base + ".target-label", p.targetLabel());
                yaml.set(base + ".target-player-uuid", p.targetPlayerUuid() != null ? p.targetPlayerUuid().toString() : null);
            }
        }
        for (TokenRecord t : tokens.values()) {
            String base = "tokens." + t.tokenId();
            yaml.set(base + ".kind", t.kind());
            yaml.set(base + ".warhead-class", t.warheadClassId());
            yaml.set(base + ".impact-mode", t.impactModeId());
            yaml.set(base + ".issued-to", t.issuedTo() != null ? t.issuedTo().toString() : null);
            yaml.set(base + ".issued-at", t.issuedAt());
            yaml.set(base + ".consumed", t.consumed());
            yaml.set(base + ".consumed-at", t.consumedAt());
        }
        writeYamlAtomic(yaml, padsFile);
    }

    private void saveOrbitStateLocked() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("orbit-build-version", orbitBuildVersion);

        for (Map.Entry<UUID, StoredLocation> entry : orbitOrigins.entrySet()) {
            String base = "orbit-origins." + entry.getKey();
            StoredLocation loc = entry.getValue();
            yaml.set(base + ".world", loc.worldName());
            yaml.set(base + ".x", loc.x());
            yaml.set(base + ".y", loc.y());
            yaml.set(base + ".z", loc.z());
            yaml.set(base + ".yaw", loc.yaw());
            yaml.set(base + ".pitch", loc.pitch());
        }

        long now = System.currentTimeMillis();
        asteroidCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
        for (Map.Entry<String, Long> e : asteroidCooldowns.entrySet()) {
            yaml.set("asteroid-cooldowns." + e.getKey(), e.getValue());
        }

        activityCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
        for (Map.Entry<String, Long> e : activityCooldowns.entrySet()) {
            yaml.set("activity-cooldowns." + e.getKey(), e.getValue());
        }

        yaml.set("claimed-probes", claimedProbes.stream().map(UUID::toString).sorted().toList());
        yaml.set("first-orbit-kits", claimedFirstOrbitKits.stream().map(UUID::toString).sorted().toList());

        for (Map.Entry<UUID, Set<String>> e : atlasDiscovered.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) {
                yaml.set("atlas-discovered." + e.getKey(), new ArrayList<>(e.getValue()));
            }
        }
        yaml.set("atlas-claimed", atlasClaimed.stream().map(UUID::toString).sorted().toList());

        for (RaceEntry re : raceRecords.values()) {
            String base = "eva-race-records." + re.playerUuid();
            yaml.set(base + ".name", re.playerName());
            yaml.set(base + ".best-ms", re.bestMillis());
        }

        writeYamlAtomic(yaml, orbitStateFile);
    }

    private void savePlayerStatsLocked() {
        YamlConfiguration yaml = new YamlConfiguration();
        Set<UUID> allStatUuids = new LinkedHashSet<>(playerStats.keySet());
        allStatUuids.addAll(frontierCachesOpened.keySet());
        for (UUID pid : allStatUuids) {
            String base = "player-stats." + pid;
            PlayerRocketStats st = playerStats.getOrDefault(pid, PlayerRocketStats.EMPTY);
            yaml.set(base + ".launches", st.launches());
            yaml.set(base + ".orbit-visits", st.orbitVisits());
            yaml.set(base + ".meteors-mined", st.meteorsMined());
            yaml.set(base + ".intercepts", st.intercepts());
            yaml.set(base + ".gadgets-crafted", st.gadgetsCrafted());
            int fc = frontierCachesOpened.getOrDefault(pid, 0);
            if (fc > 0) {
                yaml.set(base + ".frontier-caches", fc);
            }
        }
        writeYamlAtomic(yaml, playerStatsFile);
    }

    private void saveCargoDeliveriesLocked() {
        YamlConfiguration yaml = new YamlConfiguration();
        Base64.Encoder encoder = Base64.getEncoder();
        for (CargoDelivery del : cargoDeliveries.values()) {
            if (del.claimed) {
                continue;
            }
            String base = "cargo-deliveries." + del.id();
            yaml.set(base + ".sender-uuid", del.senderUuid() != null ? del.senderUuid().toString() : null);
            yaml.set(base + ".sender-name", del.senderName());
            yaml.set(base + ".recipient-uuid", del.recipientUuid() != null ? del.recipientUuid().toString() : null);
            yaml.set(base + ".recipient-name", del.recipientName());
            yaml.set(base + ".world", del.worldName());
            yaml.set(base + ".x", del.x());
            yaml.set(base + ".y", del.y());
            yaml.set(base + ".z", del.z());
            yaml.set(base + ".created-at", del.createdAtMs());
            yaml.set(base + ".claimed", false);
            List<String> encodedItems = new ArrayList<>(del.items.size());
            for (ItemStack it : del.items) {
                try {
                    encodedItems.add(encoder.encodeToString(it.serializeAsBytes()));
                } catch (Throwable ex) {
                    if (logger != null) {
                        logger.warning("[DataStore] Failed to serialize cargo item for " + del.id() + ": " + ex.getMessage());
                    }
                }
            }
            yaml.set(base + ".items-b64", encodedItems);
        }
        writeYamlAtomic(yaml, cargoDeliveriesFile);
    }

    private void saveSnapshotsLocked() {
        try {
            CraterSnapshotCodec.saveAtomic(snapshotsPath, snapshots.values());
            snapshotsDirty = false;
        } catch (IOException ex) {
            if (logger != null) {
                logger.warning("[DataStore] Failed to save crater snapshots: " + ex.getMessage());
            }
        }
    }

    private void writeYamlAtomic(YamlConfiguration yaml, File target) {
        try {
            if (!dataFolder.exists()) {
                dataFolder.mkdirs();
            }
            File tmp = new File(dataFolder, target.getName() + ".tmp");
            yaml.save(tmp);
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicEx) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            if (logger != null) {
                logger.warning("[DataStore] Failed to save " + target.getName() + ": " + ex.getMessage());
            }
            try {
                yaml.save(target);
            } catch (IOException ignored) {
            }
        }
    }

    // ─── Launch Pads ───

    public String generatePadId() {
        synchronized (lock) {
            for (int i = 0; i < 64; i++) {
                String candidate = "pad-" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x100000, 0xFFFFFF));
                if (!pads.containsKey(candidate)) {
                    return candidate;
                }
            }
            return "pad-" + UUID.randomUUID().toString().substring(0, 8);
        }
    }

    public void putPad(PadRecord record) {
        if (record == null) {
            return;
        }
        synchronized (lock) {
            pads.put(record.id(), record);
            stateDirty = true;
        }
    }

    public PadRecord getPad(String padId) {
        if (padId == null) {
            return null;
        }
        synchronized (lock) {
            return pads.get(padId);
        }
    }

    public PadRecord removePad(String padId) {
        if (padId == null) {
            return null;
        }
        synchronized (lock) {
            PadRecord removed = pads.remove(padId);
            if (removed != null) {
                stateDirty = true;
            }
            return removed;
        }
    }

    public List<PadRecord> getAllPads() {
        synchronized (lock) {
            return new ArrayList<>(pads.values());
        }
    }

    public List<PadRecord> getPadsInWorld(String worldName) {
        if (worldName == null) {
            return List.of();
        }
        synchronized (lock) {
            List<PadRecord> out = new ArrayList<>();
            for (PadRecord p : pads.values()) {
                if (worldName.equals(p.worldName())) {
                    out.add(p);
                }
            }
            return out;
        }
    }

    public PadRecord findPadAtBlock(String worldName, int x, int y, int z) {
        if (worldName == null) {
            return null;
        }
        synchronized (lock) {
            for (PadRecord p : pads.values()) {
                if (worldName.equals(p.worldName())
                        && Math.abs(p.blockX() - x) <= 1 && Math.abs(p.blockZ() - z) <= 1
                        && y >= p.blockY() - 1 && y <= p.blockY() + 2) {
                    return p;
                }
            }
            return null;
        }
    }

    public void markStateDirty() {
        synchronized (lock) {
            stateDirty = true;
        }
    }

    // ─── Astronaut Stats & One-Time Claims ───

    public PlayerRocketStats getPlayerStats(UUID playerUuid) {
        if (playerUuid == null) {
            return PlayerRocketStats.EMPTY;
        }
        synchronized (lock) {
            return playerStats.getOrDefault(playerUuid, PlayerRocketStats.EMPTY);
        }
    }

    public PlayerRocketStats getGlobalStatsTotals() {
        synchronized (lock) {
            int l = 0;
            int o = 0;
            int m = 0;
            int i = 0;
            int g = 0;
            for (PlayerRocketStats st : playerStats.values()) {
                l += st.launches();
                o += st.orbitVisits();
                m += st.meteorsMined();
                i += st.intercepts();
                g += st.gadgetsCrafted();
            }
            return new PlayerRocketStats(l, o, m, i, g);
        }
    }

    public void incrementLaunches(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        synchronized (lock) {
            PlayerRocketStats cur = playerStats.getOrDefault(playerUuid, PlayerRocketStats.EMPTY);
            playerStats.put(playerUuid, new PlayerRocketStats(
                    cur.launches() + 1, cur.orbitVisits(), cur.meteorsMined(), cur.intercepts(), cur.gadgetsCrafted()));
            stateDirty = true;
        }
    }

    public void incrementOrbitVisits(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        synchronized (lock) {
            PlayerRocketStats cur = playerStats.getOrDefault(playerUuid, PlayerRocketStats.EMPTY);
            playerStats.put(playerUuid, new PlayerRocketStats(
                    cur.launches(), cur.orbitVisits() + 1, cur.meteorsMined(), cur.intercepts(), cur.gadgetsCrafted()));
            stateDirty = true;
        }
    }

    public void incrementMeteorsMined(UUID playerUuid) {
        incrementMeteorsMined(playerUuid, 1);
    }

    public void incrementMeteorsMined(UUID playerUuid, int delta) {
        if (playerUuid == null || delta <= 0) {
            return;
        }
        synchronized (lock) {
            PlayerRocketStats cur = playerStats.getOrDefault(playerUuid, PlayerRocketStats.EMPTY);
            playerStats.put(playerUuid, new PlayerRocketStats(
                    cur.launches(), cur.orbitVisits(), cur.meteorsMined() + delta, cur.intercepts(), cur.gadgetsCrafted()));
            stateDirty = true;
        }
    }

    public void incrementIntercepts(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        synchronized (lock) {
            PlayerRocketStats cur = playerStats.getOrDefault(playerUuid, PlayerRocketStats.EMPTY);
            playerStats.put(playerUuid, new PlayerRocketStats(
                    cur.launches(), cur.orbitVisits(), cur.meteorsMined(), cur.intercepts() + 1, cur.gadgetsCrafted()));
            stateDirty = true;
        }
    }

    public void incrementGadgetsCrafted(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        synchronized (lock) {
            PlayerRocketStats cur = playerStats.getOrDefault(playerUuid, PlayerRocketStats.EMPTY);
            playerStats.put(playerUuid, new PlayerRocketStats(
                    cur.launches(), cur.orbitVisits(), cur.meteorsMined(), cur.intercepts(), cur.gadgetsCrafted() + 1));
            stateDirty = true;
        }
    }

    public boolean hasFlownToOrbit(UUID playerUuid) {
        return getPlayerStats(playerUuid).orbitVisits() >= 1;
    }

    public void recordFrontierCacheOpened(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        synchronized (lock) {
            frontierCachesOpened.merge(playerUuid, 1, Integer::sum);
            stateDirty = true;
        }
    }

    public int getFrontierCachesOpened(UUID playerUuid) {
        if (playerUuid == null) {
            return 0;
        }
        synchronized (lock) {
            return frontierCachesOpened.getOrDefault(playerUuid, 0);
        }
    }

    public int getGlobalFrontierCachesOpened() {
        synchronized (lock) {
            int total = 0;
            for (int v : frontierCachesOpened.values()) {
                total += Math.max(0, v);
            }
            return total;
        }
    }

    public boolean hasClaimedProbe(UUID playerUuid) {
        if (playerUuid == null) {
            return true;
        }
        synchronized (lock) {
            return claimedProbes.contains(playerUuid);
        }
    }

    public boolean markClaimedProbe(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        synchronized (lock) {
            if (!claimedProbes.add(playerUuid)) {
                return false;
            }
            stateDirty = true;
            return true;
        }
    }

    public boolean hasClaimedFirstOrbitKit(UUID playerUuid) {
        if (playerUuid == null) {
            return true;
        }
        synchronized (lock) {
            return claimedFirstOrbitKits.contains(playerUuid);
        }
    }

    public boolean claimFirstOrbitKit(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        synchronized (lock) {
            if (!claimedFirstOrbitKits.add(playerUuid)) {
                return false;
            }
            stateDirty = true;
            saveOrbitStateLocked();
            return true;
        }
    }

    // ─── Crash-Safe Orbital Cargo Deliveries ───

    public CargoDelivery createCargoDelivery(
            UUID senderUuid,
            String senderName,
            UUID recipientUuid,
            String recipientName,
            Location targetLoc,
            List<ItemStack> items
    ) {
        if (items == null || items.isEmpty() || targetLoc == null || targetLoc.getWorld() == null) {
            return null;
        }
        String id = "cargo-" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x100000, 0xFFFFFF));
        CargoDelivery del = new CargoDelivery(
                id,
                senderUuid,
                senderName,
                recipientUuid,
                recipientName,
                targetLoc.getWorld().getName(),
                targetLoc.getX(),
                targetLoc.getY(),
                targetLoc.getZ(),
                System.currentTimeMillis(),
                items,
                false
        );
        if (del.items.isEmpty()) {
            return null;
        }
        synchronized (lock) {
            cargoDeliveries.put(id, del);
            stateDirty = true;
            saveCargoDeliveriesLocked();
        }
        return del;
    }

    public CargoDelivery getCargoDelivery(String id) {
        if (id == null) {
            return null;
        }
        synchronized (lock) {
            CargoDelivery del = cargoDeliveries.get(id);
            return (del != null && !del.claimed) ? del : null;
        }
    }

    public List<CargoDelivery> getPendingCargoDeliveries() {
        synchronized (lock) {
            List<CargoDelivery> out = new ArrayList<>();
            for (CargoDelivery del : cargoDeliveries.values()) {
                if (!del.claimed) {
                    out.add(del);
                }
            }
            return out;
        }
    }

    public void updateCargoDeliveryLocation(String id, Location landedLoc) {
        if (id == null || landedLoc == null || landedLoc.getWorld() == null) {
            return;
        }
        synchronized (lock) {
            CargoDelivery del = cargoDeliveries.get(id);
            if (del != null && !del.claimed) {
                del.worldName = landedLoc.getWorld().getName();
                del.x = landedLoc.getX();
                del.y = landedLoc.getY();
                del.z = landedLoc.getZ();
                stateDirty = true;
            }
        }
    }

    public List<ItemStack> claimCargoDelivery(String id) {
        if (id == null) {
            return List.of();
        }
        synchronized (lock) {
            CargoDelivery del = cargoDeliveries.remove(id);
            if (del == null || del.claimed) {
                return List.of();
            }
            del.claimed = true;
            stateDirty = true;
            saveCargoDeliveriesLocked();
            return del.items();
        }
    }

    // ─── Single-Use Anti-Dupe UUID Tokens ───

    public UUID issueToken(String kind, WarheadClass type, ImpactMode mode, UUID issuedTo) {
        UUID tokenId = UUID.randomUUID();
        TokenRecord rec = new TokenRecord(
                tokenId,
                kind != null ? kind : "",
                type != null ? type.id() : "",
                mode != null ? mode.id() : ImpactMode.SAFE.id(),
                issuedTo,
                System.currentTimeMillis(),
                false,
                0L
        );
        synchronized (lock) {
            tokens.put(tokenId, rec);
            stateDirty = true;
        }
        return tokenId;
    }

    public boolean isTokenValidAndUnused(UUID tokenId, String expectedKind) {
        if (tokenId == null) {
            return false;
        }
        synchronized (lock) {
            TokenRecord rec = tokens.get(tokenId);
            if (rec == null || rec.consumed()) {
                return false;
            }
            return expectedKind == null || expectedKind.isBlank() || expectedKind.equals(rec.kind());
        }
    }

    public boolean consumeToken(UUID tokenId, String expectedKind) {
        if (tokenId == null) {
            return false;
        }
        synchronized (lock) {
            TokenRecord rec = tokens.get(tokenId);
            if (rec == null || rec.consumed()) {
                return false;
            }
            if (expectedKind != null && !expectedKind.isBlank() && !expectedKind.equals(rec.kind())) {
                return false;
            }
            tokens.put(tokenId, new TokenRecord(
                    rec.tokenId(),
                    rec.kind(),
                    rec.warheadClassId(),
                    rec.impactModeId(),
                    rec.issuedTo(),
                    rec.issuedAt(),
                    true,
                    System.currentTimeMillis()
            ));
            stateDirty = true;
            return true;
        }
    }

    public void unconsumeToken(UUID tokenId) {
        if (tokenId == null) {
            return;
        }
        synchronized (lock) {
            TokenRecord rec = tokens.get(tokenId);
            if (rec == null || !rec.consumed()) {
                return;
            }
            tokens.put(tokenId, new TokenRecord(
                    rec.tokenId(),
                    rec.kind(),
                    rec.warheadClassId(),
                    rec.impactModeId(),
                    rec.issuedTo(),
                    rec.issuedAt(),
                    false,
                    0L
            ));
            stateDirty = true;
        }
    }

    public TokenRecord getToken(UUID tokenId) {
        if (tokenId == null) {
            return null;
        }
        synchronized (lock) {
            return tokens.get(tokenId);
        }
    }

    public int pruneOldConsumedTokens(long olderThanMillis) {
        long cutoff = System.currentTimeMillis() - Math.max(0L, olderThanMillis);
        int removed = 0;
        synchronized (lock) {
            var it = tokens.entrySet().iterator();
            while (it.hasNext()) {
                TokenRecord rec = it.next().getValue();
                if (rec.consumed() && rec.consumedAt() > 0L && rec.consumedAt() < cutoff) {
                    it.remove();
                    removed++;
                }
            }
            if (removed > 0) {
                stateDirty = true;
            }
        }
        return removed;
    }

    // ─── Binary GZIP Crater Snapshots (delegated to :common CraterSnapshotCodec) ───

    public String generateSnapshotId() {
        long now = System.currentTimeMillis();
        synchronized (lock) {
            for (int i = 0; i < 64; i++) {
                String candidate = "cr-" + Long.toString(now % 1_000_000L, 36).toLowerCase(Locale.ROOT)
                        + "-" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x100, 0xFFF));
                if (!snapshots.containsKey(candidate)) {
                    return candidate;
                }
            }
            return "cr-" + UUID.randomUUID().toString().substring(0, 8);
        }
    }

    public CraterSnapshot createSnapshot(
            String worldName,
            int centerX,
            int centerY,
            int centerZ,
            WarheadClass warheadClass,
            ImpactMode impactMode,
            String initiatorName,
            long autoRollbackDelaySeconds,
            List<SavedBlockState> blocks
    ) {
        long now = System.currentTimeMillis();
        long autoAt = (impactMode == ImpactMode.ROLLBACK && autoRollbackDelaySeconds > 0L)
                ? now + autoRollbackDelaySeconds * 1000L
                : 0L;
        return createSnapshotWithId(
                generateSnapshotId(),
                worldName,
                centerX,
                centerY,
                centerZ,
                warheadClass,
                impactMode,
                initiatorName,
                now,
                autoAt,
                blocks
        );
    }

    public CraterSnapshot createSnapshotWithId(
            String id,
            String worldName,
            int centerX,
            int centerY,
            int centerZ,
            WarheadClass warheadClass,
            ImpactMode impactMode,
            String initiatorName,
            long createdAtMillis,
            long autoRollbackAtMillis,
            List<SavedBlockState> blocks
    ) {
        String safeId = (id != null && !id.isBlank()) ? id : generateSnapshotId();
        CraterSnapshot rec = new CraterSnapshot(
                safeId,
                worldName,
                centerX,
                centerY,
                centerZ,
                warheadClass,
                impactMode,
                initiatorName,
                createdAtMillis,
                autoRollbackAtMillis,
                false,
                blocks
        );
        synchronized (lock) {
            evictIfFullLocked();
            snapshots.put(safeId, rec);
            snapshotsDirty = true;
            saveSnapshotsLocked();
        }
        return rec;
    }

    /**
     * Evicts ONLY already-restored snapshots or non-auto-rollback (DESTROY) snapshots.
     * Pending ROLLBACK snapshots are never silently discarded.
     */
    private void evictIfFullLocked() {
        while (snapshots.size() >= MAX_SNAPSHOTS) {
            String candidateId = null;
            for (CraterSnapshot rec : snapshots.values()) {
                if (rec.isRestored()) {
                    candidateId = rec.id();
                    break;
                }
            }
            if (candidateId == null) {
                for (CraterSnapshot rec : snapshots.values()) {
                    if (rec.autoRollbackAtMillis() <= 0L) {
                        candidateId = rec.id();
                        break;
                    }
                }
            }
            if (candidateId != null) {
                snapshots.remove(candidateId);
            } else {
                break;
            }
        }
    }

    public CraterSnapshot findOldestPendingRollbackIfOverCap() {
        synchronized (lock) {
            int pendingCount = 0;
            CraterSnapshot oldest = null;
            for (CraterSnapshot rec : snapshots.values()) {
                if (!rec.isRestored() && rec.autoRollbackAtMillis() > 0L) {
                    pendingCount++;
                    if (oldest == null || rec.createdAtMillis() < oldest.createdAtMillis()) {
                        oldest = rec;
                    }
                }
            }
            return pendingCount >= MAX_PENDING_ROLLBACK_SNAPSHOTS ? oldest : null;
        }
    }

    public CraterSnapshot getSnapshot(String id) {
        if (id == null) {
            return null;
        }
        synchronized (lock) {
            return snapshots.get(id);
        }
    }

    public CraterSnapshot getLatestActiveSnapshot() {
        synchronized (lock) {
            CraterSnapshot latest = null;
            for (CraterSnapshot rec : snapshots.values()) {
                if (!rec.isRestored()) {
                    if (latest == null || rec.createdAtMillis() >= latest.createdAtMillis()) {
                        latest = rec;
                    }
                }
            }
            return latest;
        }
    }

    public int getActiveSnapshotCount() {
        synchronized (lock) {
            int count = 0;
            for (CraterSnapshot snap : snapshots.values()) {
                if (!snap.isRestored()) {
                    count++;
                }
            }
            return count;
        }
    }

    public List<CraterSnapshot> getAllSnapshots() {
        synchronized (lock) {
            List<CraterSnapshot> out = new ArrayList<>(snapshots.values());
            out.sort(Comparator.comparingLong(CraterSnapshot::createdAtMillis).reversed());
            return out;
        }
    }

    public List<CraterSnapshot> getAllActiveSnapshotsOldestFirst() {
        synchronized (lock) {
            List<CraterSnapshot> out = new ArrayList<>();
            for (CraterSnapshot rec : snapshots.values()) {
                if (!rec.isRestored()) {
                    out.add(rec);
                }
            }
            out.sort(Comparator.comparingLong(CraterSnapshot::createdAtMillis));
            return out;
        }
    }

    public List<CraterSnapshot> getPendingRollbackSnapshots() {
        synchronized (lock) {
            List<CraterSnapshot> out = new ArrayList<>();
            for (CraterSnapshot rec : snapshots.values()) {
                if (!rec.isRestored() && rec.autoRollbackAtMillis() > 0L) {
                    out.add(rec);
                }
            }
            out.sort(Comparator.comparingLong(CraterSnapshot::createdAtMillis));
            return out;
        }
    }

    public void updateSnapshotAutoRollbackAt(String id, long newAutoRollbackAtMillis) {
        if (id == null) {
            return;
        }
        synchronized (lock) {
            CraterSnapshot rec = snapshots.get(id);
            if (rec != null && !rec.isRestored() && rec.autoRollbackAtMillis() != newAutoRollbackAtMillis) {
                rec.setAutoRollbackAtMillis(newAutoRollbackAtMillis);
                snapshotsDirty = true;
            }
        }
    }

    public void updateSnapshotBlocks(String id, List<SavedBlockState> canonicalBlocks) {
        if (id == null) {
            return;
        }
        synchronized (lock) {
            CraterSnapshot rec = snapshots.get(id);
            if (rec != null && !rec.isRestored()) {
                rec.setBlocks(canonicalBlocks);
                snapshotsDirty = true;
            }
        }
    }

    public void markSnapshotRestored(String id) {
        if (id == null) {
            return;
        }
        synchronized (lock) {
            CraterSnapshot rec = snapshots.get(id);
            if (rec != null && !rec.isRestored()) {
                rec.setRestored(true);
                snapshotsDirty = true;
            }
        }
    }

    public void removeSnapshot(String id) {
        if (id == null) {
            return;
        }
        synchronized (lock) {
            if (snapshots.remove(id) != null) {
                snapshotsDirty = true;
            }
        }
    }

    // ─── Orbit Origins, Cooldowns, Atlas & Apollo EVA Race ───

    public int getOrbitBuildVersion() {
        synchronized (lock) {
            return orbitBuildVersion;
        }
    }

    public void setOrbitBuildVersion(int version) {
        synchronized (lock) {
            if (this.orbitBuildVersion != version) {
                this.orbitBuildVersion = version;
                stateDirty = true;
            }
        }
    }

    public void setOrbitOrigin(UUID playerUuid, Location loc) {
        if (playerUuid == null || loc == null || loc.getWorld() == null) {
            return;
        }
        synchronized (lock) {
            orbitOrigins.put(playerUuid, new StoredLocation(
                    loc.getWorld().getName(),
                    loc.getX(),
                    loc.getY(),
                    loc.getZ(),
                    loc.getYaw(),
                    loc.getPitch()
            ));
            stateDirty = true;
        }
    }

    public Location getOrbitOrigin(UUID playerUuid) {
        if (playerUuid == null) {
            return null;
        }
        synchronized (lock) {
            StoredLocation sl = orbitOrigins.get(playerUuid);
            return sl != null ? sl.toBukkit() : null;
        }
    }

    public void clearOrbitOrigin(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        synchronized (lock) {
            if (orbitOrigins.remove(playerUuid) != null) {
                stateDirty = true;
            }
        }
    }

    public long getAsteroidCooldownRemainingMillis(UUID playerUuid, String nodeId) {
        if (playerUuid == null || nodeId == null) {
            return 0L;
        }
        String key = cooldownKey(playerUuid, nodeId);
        synchronized (lock) {
            Long expires = asteroidCooldowns.get(key);
            if (expires == null) {
                return 0L;
            }
            long rem = expires - System.currentTimeMillis();
            if (rem <= 0L) {
                asteroidCooldowns.remove(key);
                stateDirty = true;
                return 0L;
            }
            return rem;
        }
    }

    public void setAsteroidCooldown(UUID playerUuid, String nodeId, long durationMillis) {
        if (playerUuid == null || nodeId == null || durationMillis <= 0L) {
            return;
        }
        synchronized (lock) {
            asteroidCooldowns.put(cooldownKey(playerUuid, nodeId), System.currentTimeMillis() + durationMillis);
            stateDirty = true;
        }
    }

    public long getActivityCooldownRemainingMillis(UUID playerUuid, String activityKey) {
        if (playerUuid == null || activityKey == null || activityKey.isBlank()) {
            return 0L;
        }
        String key = cooldownKey(playerUuid, activityKey.trim().toLowerCase(Locale.ROOT));
        synchronized (lock) {
            Long expires = activityCooldowns.get(key);
            if (expires == null) {
                return 0L;
            }
            long rem = expires - System.currentTimeMillis();
            if (rem <= 0L) {
                activityCooldowns.remove(key);
                stateDirty = true;
                return 0L;
            }
            return rem;
        }
    }

    public void setActivityCooldown(UUID playerUuid, String activityKey, long durationMs) {
        if (playerUuid == null || activityKey == null || activityKey.isBlank() || durationMs <= 0L) {
            return;
        }
        synchronized (lock) {
            activityCooldowns.put(
                    cooldownKey(playerUuid, activityKey.trim().toLowerCase(Locale.ROOT)),
                    System.currentTimeMillis() + durationMs
            );
            stateDirty = true;
        }
    }

    public void clearActivityCooldown(UUID playerUuid, String activityKey) {
        if (playerUuid == null || activityKey == null || activityKey.isBlank()) {
            return;
        }
        synchronized (lock) {
            if (activityCooldowns.remove(cooldownKey(playerUuid, activityKey.trim().toLowerCase(Locale.ROOT))) != null) {
                stateDirty = true;
            }
        }
    }

    public Set<String> getDiscoveredLandmarks(UUID playerUuid) {
        if (playerUuid == null) {
            return Set.of();
        }
        synchronized (lock) {
            Set<String> set = atlasDiscovered.get(playerUuid);
            if (set == null || set.isEmpty()) {
                return Set.of();
            }
            return Collections.unmodifiableSet(new LinkedHashSet<>(set));
        }
    }

    public int getDiscoveredLandmarkCount(UUID playerUuid) {
        if (playerUuid == null) {
            return 0;
        }
        synchronized (lock) {
            Set<String> set = atlasDiscovered.get(playerUuid);
            return set != null ? set.size() : 0;
        }
    }

    public boolean isLandmarkDiscovered(UUID playerUuid, String id) {
        if (playerUuid == null || id == null || id.isBlank()) {
            return false;
        }
        String norm = id.trim().toLowerCase(Locale.ROOT);
        synchronized (lock) {
            Set<String> set = atlasDiscovered.get(playerUuid);
            return set != null && set.contains(norm);
        }
    }

    public boolean markLandmarkDiscovered(UUID playerUuid, String id) {
        if (playerUuid == null || id == null || id.isBlank()) {
            return false;
        }
        String norm = id.trim().toLowerCase(Locale.ROOT);
        synchronized (lock) {
            Set<String> set = atlasDiscovered.computeIfAbsent(playerUuid, k -> new LinkedHashSet<>());
            if (!set.add(norm)) {
                return false;
            }
            stateDirty = true;
            return true;
        }
    }

    public boolean hasClaimedAtlasCompletion(UUID playerUuid) {
        if (playerUuid == null) {
            return true;
        }
        synchronized (lock) {
            return atlasClaimed.contains(playerUuid);
        }
    }

    public boolean markAtlasCompletionClaimed(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        synchronized (lock) {
            if (!atlasClaimed.add(playerUuid)) {
                return false;
            }
            stateDirty = true;
            saveOrbitStateLocked();
            return true;
        }
    }

    public boolean recordRaceTime(UUID playerUuid, String playerName, long millis) {
        if (playerUuid == null || millis <= 0L) {
            return false;
        }
        String safeName = (playerName != null && !playerName.isBlank()) ? playerName : "Pilot";
        synchronized (lock) {
            RaceEntry prev = raceRecords.get(playerUuid);
            if (prev == null || millis < prev.bestMillis()) {
                raceRecords.put(playerUuid, new RaceEntry(playerUuid, safeName, millis));
                stateDirty = true;
                return true;
            }
            if (!safeName.equals(prev.playerName())) {
                raceRecords.put(playerUuid, new RaceEntry(playerUuid, safeName, prev.bestMillis()));
                stateDirty = true;
            }
            return false;
        }
    }

    public List<RaceEntry> getTopRaceEntries(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        synchronized (lock) {
            if (raceRecords.isEmpty()) {
                return List.of();
            }
            List<RaceEntry> list = new ArrayList<>(raceRecords.values());
            list.sort(Comparator.comparingLong(RaceEntry::bestMillis).thenComparing(RaceEntry::playerName));
            if (list.size() > limit) {
                return Collections.unmodifiableList(new ArrayList<>(list.subList(0, limit)));
            }
            return Collections.unmodifiableList(list);
        }
    }

    public long getPlayerBestRaceMillis(UUID playerUuid) {
        if (playerUuid == null) {
            return 0L;
        }
        synchronized (lock) {
            RaceEntry entry = raceRecords.get(playerUuid);
            return entry != null ? entry.bestMillis() : 0L;
        }
    }

    public int getPlayerRaceRank(UUID playerUuid) {
        if (playerUuid == null) {
            return 0;
        }
        synchronized (lock) {
            if (!raceRecords.containsKey(playerUuid)) {
                return 0;
            }
            List<RaceEntry> list = new ArrayList<>(raceRecords.values());
            list.sort(Comparator.comparingLong(RaceEntry::bestMillis).thenComparing(RaceEntry::playerName));
            for (int i = 0; i < list.size(); i++) {
                if (playerUuid.equals(list.get(i).playerUuid())) {
                    return i + 1;
                }
            }
            return 0;
        }
    }

    public static String formatRaceMillis(long millis) {
        if (millis <= 0L) {
            return "—";
        }
        double totalSeconds = millis / 1000.0;
        if (totalSeconds < 60.0) {
            return String.format(Locale.US, "%.2fs", totalSeconds);
        }
        long mins = millis / 60_000L;
        double remSec = (millis % 60_000L) / 1000.0;
        return String.format(Locale.US, "%d:%05.2f", mins, remSec);
    }

    private static String cooldownKey(UUID playerUuid, String nodeId) {
        String safeNode = nodeId.replace('.', '_').replace(':', '_');
        return playerUuid + "__" + safeNode;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
