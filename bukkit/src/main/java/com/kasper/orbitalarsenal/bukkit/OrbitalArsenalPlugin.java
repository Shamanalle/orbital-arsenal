package com.kasper.orbitalarsenal.bukkit;

import com.kasper.orbitalarsenal.api.OrbitalArsenalAPI;
import com.kasper.orbitalarsenal.bukkit.ballistics.LaunchPadManager;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketCommandController;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketDataStore;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketFlightEngine;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketGuiManager;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketInteractionListener;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketItemCatalog;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketModelRig;
import com.kasper.orbitalarsenal.bukkit.ballistics.RocketSoundUtil;
import com.kasper.orbitalarsenal.bukkit.ballistics.SurvivalRecipeRegistrar;
import com.kasper.orbitalarsenal.bukkit.ballistics.WarheadEffectEngine;
import com.kasper.orbitalarsenal.bukkit.compat.EconomyAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.EssentialsHomeAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.MultiverseWorldBridge;
import com.kasper.orbitalarsenal.bukkit.compat.NativeWorldBridge;
import com.kasper.orbitalarsenal.bukkit.compat.NoopEconomyAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.NoopRegionProtectionAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.PlaceholderApiExpansion;
import com.kasper.orbitalarsenal.bukkit.compat.PlayerRestrictionAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.ProtocolVersionAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.RegionProtectionAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.VaultEconomyAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.WorldBridgeAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.WorldGuardProtectionAdapter;
import com.kasper.orbitalarsenal.bukkit.config.ConfigService;
import com.kasper.orbitalarsenal.bukkit.frontier.SpaceFrontierChunkGenerator;
import com.kasper.orbitalarsenal.bukkit.frontier.SpaceOrbitManager;
import com.kasper.orbitalarsenal.bukkit.frontier.VoidChunkGenerator;
import com.kasper.orbitalarsenal.bukkit.i18n.MessageService;
import com.kasper.orbitalarsenal.bukkit.visual.PackVisuals;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadCatalog;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Main Paper/Purpur entrypoint for OrbitalArsenal ({@code load: STARTUP}).
 * Boots cleanly on bare Paper with ZERO hard dependencies while integrating built-in
 * Space Frontier world generation, DualVisual 3D resource pack fallback, Developer API,
 * and optional soft-depend adapters.
 */
public final class OrbitalArsenalPlugin extends JavaPlugin {

    public static final String ADMIN_PERMISSION = "orbitalarsenal.admin";
    public static final String USE_PERMISSION = "orbitalarsenal.use";
    public static final String BYPASS_RESTRICTIONS_PERMISSION = PlayerRestrictionAdapter.BYPASS_PERMISSION;

    private static volatile OrbitalArsenalPlugin instance;

    private final VoidChunkGenerator voidChunkGenerator = new VoidChunkGenerator();
    private final SpaceFrontierChunkGenerator frontierChunkGenerator = new SpaceFrontierChunkGenerator();

    private ConfigService configService;
    private MessageService messageService;
    private ProtocolVersionAdapter protocolAdapter;
    private PlayerRestrictionAdapter restrictionAdapter;
    private EssentialsHomeAdapter essentialsHomeAdapter;
    private EconomyAdapter economyAdapter;
    private RegionProtectionAdapter regionProtectionAdapter;
    private WorldBridgeAdapter worldBridgeAdapter;
    private PackVisuals packVisuals;

    private RocketDataStore dataStore;
    private RocketItemCatalog itemCatalog;
    private RocketSoundUtil soundUtil;
    private SurvivalRecipeRegistrar recipeRegistrar;
    private WarheadEffectEngine warheadEngine;
    private SpaceOrbitManager spaceOrbitManager;
    private RocketFlightEngine flightEngine;
    private LaunchPadManager launchPadManager;
    private RocketGuiManager guiManager;
    private RocketInteractionListener interactionListener;
    private RocketCommandController commandController;
    private OrbitalArsenalAPI api;
    private BukkitTask autosaveTask;
    private Object placeholderExpansionHandle;

    private final Map<UUID, Long> orbitEntryAllowedUntilMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> orbitExitAllowedUntilMs = new ConcurrentHashMap<>();

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        String orbitName = configService != null ? configService.getOrbitWorldName() : "space_orbit";
        if ("space_frontier".equalsIgnoreCase(id)
                || ((id == null || id.isBlank()) && orbitName.equalsIgnoreCase(worldName))) {
            return frontierChunkGenerator;
        }
        return voidChunkGenerator;
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(String worldName, String id) {
        String orbitName = configService != null ? configService.getOrbitWorldName() : "space_orbit";
        if ("space_frontier".equalsIgnoreCase(id)
                || ((id == null || id.isBlank()) && orbitName.equalsIgnoreCase(worldName))) {
            return SpaceFrontierChunkGenerator.VOID_BIOME_PROVIDER;
        }
        return null;
    }

    @Override
    public void onEnable() {
        instance = this;

        this.configService = new ConfigService(this);
        this.configService.load();

        this.messageService = new MessageService(this, configService);
        this.messageService.load();

        this.protocolAdapter = new ProtocolVersionAdapter();
        this.restrictionAdapter = new PlayerRestrictionAdapter(messageService);
        this.essentialsHomeAdapter = new EssentialsHomeAdapter();
        this.economyAdapter = resolveEconomyAdapter();
        this.regionProtectionAdapter = resolveRegionProtectionAdapter();
        this.worldBridgeAdapter = resolveWorldBridgeAdapter();

        this.packVisuals = new PackVisuals(this, configService, messageService, protocolAdapter, restrictionAdapter);

        this.dataStore = new RocketDataStore(getDataFolder(), getLogger());
        this.dataStore.load();

        this.itemCatalog = new RocketItemCatalog(this);
        this.soundUtil = new RocketSoundUtil(this);
        PackVisuals.registerResolver(this, itemCatalog::visualMarker);
        RocketModelRig.registerVisibilityListener(this);

        this.recipeRegistrar = new SurvivalRecipeRegistrar(this);
        this.recipeRegistrar.registerAll();

        this.warheadEngine = new WarheadEffectEngine(this);
        this.spaceOrbitManager = new SpaceOrbitManager(this);
        this.flightEngine = new RocketFlightEngine(this);
        this.launchPadManager = new LaunchPadManager(this);
        this.guiManager = new RocketGuiManager(this);
        this.interactionListener = new RocketInteractionListener(this);
        this.commandController = new RocketCommandController(this);

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(packVisuals, this);
        pm.registerEvents(guiManager, this);
        pm.registerEvents(interactionListener, this);
        pm.registerEvents(spaceOrbitManager, this);
        if (launchPadManager instanceof Listener l) {
            pm.registerEvents(l, this);
        }
        if (flightEngine instanceof Listener l) {
            pm.registerEvents(l, this);
        }
        if (warheadEngine instanceof Listener l) {
            pm.registerEvents(l, this);
        }

        this.spaceOrbitManager.start();
        this.warheadEngine.start();
        this.flightEngine.start();
        this.launchPadManager.start();

        this.autosaveTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (dataStore != null) {
                dataStore.pruneOldConsumedTokens(1000L * 60L * 60L * 24L * 14L);
                dataStore.saveIfDirtySync();
            }
        }, 20L * 60L, 20L * 60L);

        bindCommand("arsenal");
        bindCommand("orbit");

        this.api = new OrbitalArsenalApiImpl();
        OrbitalArsenalAPI.register(this.api);

        if (pm.isPluginEnabled("PlaceholderAPI")) {
            this.placeholderExpansionHandle = PlaceholderRegistrar.register(this);
        }

        getLogger().info("OrbitalArsenal v" + getPluginMeta().getVersion()
                + " enabled (economy=" + economyAdapter.getProviderName()
                + ", worldguard=" + regionProtectionAdapter.isAvailable()
                + ", worldBridge=" + worldBridgeAdapter.getName() + ").");
    }

    @Override
    public void onDisable() {
        orbitEntryAllowedUntilMs.clear();
        orbitExitAllowedUntilMs.clear();

        if (this.placeholderExpansionHandle != null) {
            PlaceholderRegistrar.unregister(this.placeholderExpansionHandle);
            this.placeholderExpansionHandle = null;
        }
        if (this.api != null) {
            OrbitalArsenalAPI.unregister(this.api);
            this.api = null;
        }
        if (recipeRegistrar != null) {
            safeShutdown("SurvivalRecipeRegistrar", recipeRegistrar::unregisterAll);
        }
        if (commandController != null) {
            safeShutdown("RocketCommandController", commandController::shutdown);
        }
        if (autosaveTask != null) {
            autosaveTask.cancel();
            autosaveTask = null;
        }
        if (guiManager != null) {
            safeShutdown("RocketGuiManager", guiManager::shutdown);
        }
        if (launchPadManager != null) {
            safeShutdown("LaunchPadManager", launchPadManager::shutdown);
        }
        if (flightEngine != null) {
            safeShutdown("RocketFlightEngine", flightEngine::shutdown);
        }
        if (warheadEngine != null) {
            safeShutdown("WarheadEffectEngine", warheadEngine::shutdown);
        }
        if (spaceOrbitManager != null) {
            safeShutdown("SpaceOrbitManager", spaceOrbitManager::shutdown);
        }
        if (packVisuals != null) {
            safeShutdown("PackVisuals", packVisuals::shutdown);
        }
        try {
            RocketModelRig.shutdownVisibilityListener();
            RocketModelRig.purgeAllTaggedEntities();
        } catch (Throwable ignored) {
        }
        if (dataStore != null) {
            dataStore.saveAllSync();
        }
        instance = null;
        getLogger().info("OrbitalArsenal disabled cleanly.");
    }

    public void reloadPluginConfig() {
        if (configService != null) {
            configService.reload();
        }
        if (messageService != null) {
            messageService.reload();
        }
        if (recipeRegistrar != null) {
            recipeRegistrar.reload();
        }
    }

    private void bindCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd != null && commandController != null) {
            cmd.setExecutor(commandController);
            cmd.setTabCompleter(commandController);
        }
    }

    private void safeShutdown(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable ex) {
            getLogger().warning("[OrbitalArsenal] Error shutting down " + name + ": " + ex.getMessage());
        }
    }

    private EconomyAdapter resolveEconomyAdapter() {
        if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            try {
                return new VaultEconomyAdapter();
            } catch (Throwable ignored) {
            }
        }
        return new NoopEconomyAdapter();
    }

    private RegionProtectionAdapter resolveRegionProtectionAdapter() {
        if (Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
            try {
                return new WorldGuardProtectionAdapter();
            } catch (Throwable ignored) {
            }
        }
        return new NoopRegionProtectionAdapter();
    }

    private WorldBridgeAdapter resolveWorldBridgeAdapter() {
        NativeWorldBridge nativeBridge = new NativeWorldBridge(getLogger());
        if (MultiverseWorldBridge.isMultiverseEnabled()) {
            return new MultiverseWorldBridge(getLogger(), nativeBridge);
        }
        return nativeBridge;
    }

    // ─── Accessors ───

    public static OrbitalArsenalPlugin getInstance() { return instance; }
    public ConfigService getConfigService() { return configService; }
    public MessageService getMessageService() { return messageService; }
    public ProtocolVersionAdapter getProtocolAdapter() { return protocolAdapter; }
    public PlayerRestrictionAdapter getRestrictionAdapter() { return restrictionAdapter; }
    public EssentialsHomeAdapter getEssentialsHomeAdapter() { return essentialsHomeAdapter; }
    public EconomyAdapter getEconomyAdapter() { return economyAdapter; }
    public RegionProtectionAdapter getRegionProtectionAdapter() { return regionProtectionAdapter; }
    public WorldBridgeAdapter getWorldBridgeAdapter() { return worldBridgeAdapter; }
    public PackVisuals getPackVisuals() { return packVisuals; }
    public VoidChunkGenerator getVoidChunkGenerator() { return voidChunkGenerator; }
    public SpaceFrontierChunkGenerator getFrontierChunkGenerator() { return frontierChunkGenerator; }

    public RocketDataStore getDataStore() { return dataStore; }
    public RocketItemCatalog getItemCatalog() { return itemCatalog; }
    public RocketSoundUtil getSoundUtil() { return soundUtil; }
    public SurvivalRecipeRegistrar getRecipeRegistrar() { return recipeRegistrar; }
    public WarheadEffectEngine getWarheadEngine() { return warheadEngine; }
    public SpaceOrbitManager getSpaceOrbitManager() { return spaceOrbitManager; }
    public RocketFlightEngine getFlightEngine() { return flightEngine; }
    public LaunchPadManager getLaunchPadManager() { return launchPadManager; }
    public RocketGuiManager getGuiManager() { return guiManager; }
    public RocketInteractionListener getInteractionListener() { return interactionListener; }
    public RocketCommandController getCommandController() { return commandController; }
    public OrbitalArsenalAPI getApi() { return api; }

    public boolean isAdmin(CommandSender sender) {
        return sender != null && (sender.isOp() || sender.hasPermission(ADMIN_PERMISSION));
    }

    // ─── Economy convenience delegates ───

    public boolean isEconomyAvailable() {
        return economyAdapter != null && economyAdapter.isAvailable();
    }

    public double getPlayerBalance(Player player) {
        return economyAdapter != null ? economyAdapter.getBalance(player) : 0.0;
    }

    public boolean withdrawCurrency(Player player, double amount) {
        return economyAdapter != null && economyAdapter.withdraw(player, amount);
    }

    public String formatCurrency(double amount) {
        return configService != null ? configService.formatCurrency(amount) : String.valueOf(amount);
    }

    // ─── Orbit entry/exit allowance tokens ───

    public void allowOrbitEntry(UUID playerUuid, long durationMs) {
        if (playerUuid == null || durationMs <= 0L) {
            return;
        }
        long expires = System.currentTimeMillis() + Math.max(500L, durationMs);
        orbitEntryAllowedUntilMs.merge(playerUuid, expires, Math::max);
    }

    public boolean isOrbitEntryAllowed(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        Long expires = orbitEntryAllowedUntilMs.get(playerUuid);
        if (expires == null) {
            return false;
        }
        if (System.currentTimeMillis() > expires) {
            orbitEntryAllowedUntilMs.remove(playerUuid, expires);
            return false;
        }
        return true;
    }

    public void clearOrbitEntryAllowance(UUID playerUuid) {
        if (playerUuid != null) {
            orbitEntryAllowedUntilMs.remove(playerUuid);
        }
    }

    public void allowOrbitExit(UUID playerUuid, long durationMs) {
        if (playerUuid == null || durationMs <= 0L) {
            return;
        }
        long expires = System.currentTimeMillis() + Math.max(500L, durationMs);
        orbitExitAllowedUntilMs.merge(playerUuid, expires, Math::max);
    }

    public boolean isOrbitExitAllowed(UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        Long expires = orbitExitAllowedUntilMs.get(playerUuid);
        if (expires == null) {
            return false;
        }
        if (System.currentTimeMillis() > expires) {
            orbitExitAllowedUntilMs.remove(playerUuid, expires);
            return false;
        }
        return true;
    }

    public void clearOrbitExitAllowance(UUID playerUuid) {
        if (playerUuid != null) {
            orbitExitAllowedUntilMs.remove(playerUuid);
        }
    }

    // ─── Config convenience delegates for managers ───

    public String getStationName() { return configService.getStationName(); }
    public String getCraftName() { return configService.getCraftName(); }
    public int getMaxActiveRockets() { return configService.getMaxActiveRockets(); }
    public int getDesignatorMaxRange() { return configService.getDesignatorMaxRange(); }
    public int getCountdownSeconds() { return configService.getCountdownSeconds(); }
    public int getQuickCountdownSeconds() { return configService.getQuickCountdownSeconds(); }
    public int getRollbackDelaySeconds() { return configService.getRollbackDelaySeconds(); }
    public boolean isWorldGuardCheckEnabled() { return configService.isWorldGuardCheckEnabled(); }
    public String getMainSurvivalWorldName() { return configService.getMainSurvivalWorldName(); }
    public String getOrbitWorldName() { return configService.getOrbitWorldName(); }
    public int getAbmDefenseRadius() { return configService.getAbmDefenseRadius(); }
    public double getAbmInterceptProbability() { return configService.getAbmInterceptProbability(); }
    public int getForgeCostJetModule() { return configService.getForgeCostJetModule(); }
    public int getForgeCostChutePack() { return configService.getForgeCostChutePack(); }
    public int getForgeCostStarFlare() { return configService.getForgeCostStarFlare(); }
    public int getForgeStarFlareBundleAmount() { return configService.getForgeStarFlareBundleAmount(); }
    public int getForgeCostCargoBeacon() { return configService.getForgeCostCargoBeacon(); }
    public int getForgeCostEvacBeacon() { return configService.getForgeCostEvacBeacon(); }
    public int getForgeCostAstroScanner() { return configService.getForgeCostAstroScanner(); }
    public int getForgeCostGrapple() { return configService.getForgeCostGrapple(); }
    public int getForgeCostRecharge() { return configService.getForgeCostRecharge(); }
    public int getJetModuleMaxCharges() { return configService.getJetModuleMaxCharges(); }
    public int getChutePackMaxCharges() { return configService.getChutePackMaxCharges(); }
    public int getGrappleMaxCharges() { return configService.getGrappleMaxCharges(); }
    public int getGrappleMaxRange() { return configService.getGrappleMaxRange(); }
    public double getOrbitTransferToCost() { return configService.getOrbitTransferToCost(); }
    public double getOrbitTransferReturnCost() { return configService.getOrbitTransferReturnCost(); }
    public int getFrontierRadius() { return configService.getFrontierRadius(); }
    public int getCargoOwnerLockSeconds() { return configService.getCargoOwnerLockSeconds(); }
    public int getCargoExpireSeconds() { return configService.getCargoExpireSeconds(); }
    public int getBridgeSaluteCooldownSeconds() { return configService.getBridgeSaluteCooldownSeconds(); }
    public String getBridgeSaluteWorldName() { return configService.getBridgeSaluteWorldName(); }
    public int getAsteroidCooldownMinutes() { return configService.getAsteroidCooldownMinutes(); }
    public int getDrillCooldownMinutes() { return configService.getDrillCooldownMinutes(); }
    public int getGeodePuzzleCooldownMinutes() { return configService.getGeodePuzzleCooldownMinutes(); }
    public int getCometCooldownMinutes() { return configService.getCometCooldownMinutes(); }
    public int getEdenCooldownMinutes() { return configService.getEdenCooldownMinutes(); }
    public int getZaryaCooldownMinutes() { return configService.getZaryaCooldownMinutes(); }
    public int getMonolithCooldownMinutes() { return configService.getMonolithCooldownMinutes(); }
    public int getObservatoryShowerCooldownMinutes() { return configService.getObservatoryShowerCooldownMinutes(); }
    public int getScannerRange() { return configService.getScannerRange(); }
    public int getRaceRingCount() { return configService.getRaceRingCount(); }
    public int getDropPodRandomRadius() { return configService.getDropPodRandomRadius(); }
    public int getDropPodEntryY() { return configService.getDropPodEntryY(); }
    public int getDropPodChuteY() { return configService.getDropPodChuteY(); }
    public boolean isWorldBlockedForPads(String worldName) { return configService.isWorldBlockedForPads(worldName); }
    public boolean isWorldForcedSafe(String worldName) { return configService.isWorldForcedSafe(worldName); }
    public int getWarheadRadius(WarheadClass type) { return configService.getWarheadRadius(type); }
    public double getWarheadPower(WarheadClass type) { return configService.getWarheadPower(type); }
    public int getWarheadMushroomHeight(WarheadClass type) { return configService.getWarheadMushroomHeight(type); }
    public double getWarheadFlightSeconds(WarheadClass type) { return configService.getWarheadFlightSeconds(type); }
    public int getMirvSubmunitionCount() { return configService.getMirvSubmunitionCount(); }
    public int getClusterSubmunitionCount() { return configService.getClusterSubmunitionCount(); }

    // ─── Developer API Implementation ───

    private final class OrbitalArsenalApiImpl implements OrbitalArsenalAPI {

        @Override
        public boolean launchMissile(
                Player initiator,
                WarheadClass warheadClass,
                ImpactMode mode,
                Location launchOrigin,
                Location targetLocation
        ) {
            if (warheadClass == null || launchOrigin == null || launchOrigin.getWorld() == null || flightEngine == null) {
                return false;
            }
            if (!configService.getWarheadCatalog().isEnabled(warheadClass)) {
                return false;
            }
            ImpactMode effMode = warheadClass.effectiveMode(mode);
            if (isWorldForcedSafe(launchOrigin.getWorld().getName())) {
                effMode = ImpactMode.SAFE;
            }
            flightEngine.launchFromPad(
                    null,
                    launchOrigin,
                    targetLocation != null ? targetLocation : launchOrigin,
                    null,
                    null,
                    null,
                    null,
                    warheadClass,
                    effMode,
                    initiator != null ? initiator.getUniqueId() : null
            );
            return true;
        }

        @Override
        public int getActiveMissileCount() {
            return flightEngine != null ? flightEngine.getActiveFlightCount() : 0;
        }

        @Override
        public int getActiveCraterCount() {
            return dataStore != null ? dataStore.getActiveSnapshotCount() : 0;
        }

        @Override
        public boolean isInOrbit(Player player) {
            return spaceOrbitManager != null && spaceOrbitManager.isInOrbitWorld(player);
        }

        @Override
        public double getEffectiveGravityG(Player player) {
            if (player == null || spaceOrbitManager == null || !spaceOrbitManager.isInOrbitWorld(player)) {
                return 1.0;
            }
            String zone = spaceOrbitManager.getGravityZone(player.getLocation());
            if (SpaceOrbitManager.GRAVITY_ZERO_G.equals(zone)) {
                return 0.0;
            }
            if (SpaceOrbitManager.GRAVITY_LUNAR.equals(zone)) {
                return 0.22;
            }
            return 1.0;
        }

        @Override
        public String getFrontierBeltName(Location location) {
            if (location == null || location.getWorld() == null) {
                return "Surface";
            }
            if (spaceOrbitManager == null || !spaceOrbitManager.isInOrbitWorld(location.getWorld())) {
                return "Surface";
            }
            SpaceFrontierField.FrontierBiome biome = SpaceFrontierField.getBiome(location.getX(), location.getZ());
            if (biome == null) {
                return messageService.rawForLocale(MessageService.LOCALE_EN, "frontier.biomes.hub");
            }
            return messageService.rawForLocale(MessageService.LOCALE_EN, "frontier.biomes." + biome.id());
        }

        @Override
        public WarheadCatalog getWarheadCatalog() {
            return configService.getWarheadCatalog();
        }
    }

    /**
     * Isolated static bridge so {@code PlaceholderExpansion} is only class-loaded when PlaceholderAPI is installed.
     */
    private static final class PlaceholderRegistrar {
        static Object register(OrbitalArsenalPlugin plugin) {
            try {
                PlaceholderApiExpansion exp = new PlaceholderApiExpansion(plugin);
                exp.register();
                return exp;
            } catch (Throwable ex) {
                plugin.getLogger().warning("[PlaceholderAPI] Failed to register expansion: " + ex.getMessage());
                return null;
            }
        }

        static void unregister(Object handle) {
            try {
                if (handle instanceof PlaceholderApiExpansion exp) {
                    exp.unregister();
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
