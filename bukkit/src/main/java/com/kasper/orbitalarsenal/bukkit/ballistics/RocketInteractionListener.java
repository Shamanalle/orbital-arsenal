package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.compat.EssentialsHomeAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.PlayerRestrictionAdapter;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.frontier.SpaceFrontierField;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import io.papermc.paper.event.entity.EntityLoadCrossbowEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Physical interaction listener for all OrbitalArsenal items, 3D launch pads, cargo pods,
 * cosmic gadgets, bow/crossbow missile safety guards, seat ejection/fall immunity,
 * and orbital transfer/command guards.
 */
public final class RocketInteractionListener implements Listener {

    private static final Particle.DustOptions LASER_BEAM_DUST =
            new Particle.DustOptions(Color.fromRGB(255, 128, 128), 1.05f);
    private static final Particle.DustOptions LASER_ACCENT_DUST =
            new Particle.DustOptions(Color.fromRGB(169, 223, 255), 1.15f);
    private static final Set<String> ARENA_WORLDS = Set.of(
            "events", "duel_arena", "pvp_arena", "ffa_arena"
    );
    private static final Set<String> BLOCKED_ORBIT_WARP_SET_COMMANDS = Set.of(
            "setwarp", "esetwarp", "createwarp"
    );
    private static final Set<String> ORBIT_SETHOME_COMMANDS = Set.of(
            "sethome", "esethome", "createhome", "ecreatehome"
    );
    private static final Set<String> INTERCEPTED_ORBIT_RETURN_COMMANDS = Set.of(
            "spawn", "espawn",
            "tpa", "etpa", "tpaccept", "etpaccept", "tpyes", "etpyes",
            "warp", "ewarp", "warps", "ewarps", "pw", "pwarp", "playerwarp",
            "back", "eback",
            "rtp", "wild", "betterrtp",
            "mvtp"
    );

    private final OrbitalArsenalPlugin plugin;
    private final Map<UUID, Long> designatorCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> jetCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> flareCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> grappleCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> scannerCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> leftClickDebounceMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> interactEntityTickMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> teleportPromptDebounceMs = new ConcurrentHashMap<>();
    private final Map<UUID, LastLaserLock> recentLaserLocks = new ConcurrentHashMap<>();

    private record LastLaserLock(String linkedPadId, Location targetLoc, long lockedAtMs) {}

    public RocketInteractionListener(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    private String tr(CommandSender viewer, String en, String ru) {
        return plugin.getMessageService().isRussian(viewer) ? ru : en;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Vanilla placement & bow/crossbow missile safety guards
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (plugin.getItemCatalog().isRocketPluginItem(item)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityShootBow(EntityShootBowEvent event) {
        if (plugin.getItemCatalog().isRocketPluginItem(event.getConsumable())) {
            event.setCancelled(true);
            if (event.getEntity() instanceof Player player) {
                player.sendActionBar(Component.text(tr(
                        player,
                        "▸ Missiles cannot be fired from a bow — load them into a Launch Pad",
                        "▸ Боевую ракету нельзя выпускать из лука — зарядите её в Пусковой комплекс"
                ), ChatUi.GOLD));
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
                    player.sendActionBar(Component.text(tr(
                            player,
                            "▸ Missiles cannot be loaded into a crossbow — use a Launch Pad",
                            "▸ Боевую ракету нельзя заряжать в арбалет — используйте Пусковой комплекс"
                    ), ChatUi.GOLD));
                    return;
                }
            }
        }
        ItemStack selectedAmmo = findVanillaCrossbowAmmo(player, event.getHand());
        if (selectedAmmo != null && catalog.isRocketPluginItem(selectedAmmo)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text(tr(
                    player,
                    "▸ Missiles cannot be loaded into a crossbow — use a Launch Pad",
                    "▸ Боевую ракету нельзя заряжать в арбалет — используйте Пусковой комплекс"
            ), ChatUi.GOLD));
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
        return t == Material.ARROW
                || t == Material.SPECTRAL_ARROW
                || t == Material.TIPPED_ARROW;
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3D Launch Pad & Cargo Pod hitbox interactions
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        UUID clickedUuid = clicked.getUniqueId();

        boolean isOrbitInteractive = plugin.getSpaceOrbitManager() != null
                && plugin.getSpaceOrbitManager().isOrbitInteractiveEntity(clickedUuid);

        if (event.getHand() != EquipmentSlot.HAND) {
            if (plugin.getLaunchPadManager().findPadIdByInteraction(clickedUuid) != null
                    || plugin.getFlightEngine().isCargoPodInteraction(clickedUuid)
                    || isOrbitInteractive) {
                event.setCancelled(true);
            }
            return;
        }

        // 1. Landed orbital CargoPod claim
        if (plugin.getFlightEngine().isCargoPodInteraction(clickedUuid)) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            interactEntityTickMs.put(player.getUniqueId(), System.currentTimeMillis());
            plugin.getFlightEngine().tryClaimCargoPod(player, clickedUuid);
            return;
        }

        // 1.5. Orbit station interactive entities — delegate to SpaceOrbitManager and debounce item click
        if (isOrbitInteractive) {
            interactEntityTickMs.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
            return;
        }

        // 2. 3D Launch Pad interaction
        String padId = plugin.getLaunchPadManager().findPadIdByInteraction(clickedUuid);
        if (padId == null) {
            if (plugin.getLaunchPadManager().cleanupOrphanedPadInteraction(clicked)) {
                event.setCancelled(true);
            }
            return;
        }
        event.setCancelled(true);

        Player player = event.getPlayer();
        interactEntityTickMs.put(player.getUniqueId(), System.currentTimeMillis());

        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ This launch pad is no longer active.",
                    "✖ Этот пусковой комплекс больше не активен."
            ), ChatUi.CORAL));
            return;
        }

        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();
        if (!guard.isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        RocketItemCatalog catalog = plugin.getItemCatalog();

        if (catalog.isRocketPluginItem(hand) && !plugin.isAdmin(player) && guard.isRestrictedCreative(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Using rocket complex items in Creative mode is disallowed.",
                    "✖ Использование предметов ракетного комплекса в творческом режиме запрещено."
            ), ChatUi.CORAL));
            return;
        }

        if (catalog.isDesignator(hand) || catalog.isTablet(hand)) {
            if (!plugin.getLaunchPadManager().canManagePad(player, pad)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ You can only link tactical tools to your own launch pad.",
                        "✖ Вы можете привязывать приборы только к своему пусковому комплексу."
                ), ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            catalog.setLinkedPadId(hand, pad.id(), pad.id() + " · " + pad.coordsSummary());
            player.sendMessage(Component.text(tr(
                    player,
                    "✔ Device linked to launch pad " + pad.id() + ".",
                    "✔ Прибор привязан к пусковому комплексу " + pad.id() + "."
            ), ChatUi.MINT));
            plugin.getSoundUtil().playLock(player, pad.getOriginLocation());
            return;
        }

        if (catalog.isMissile(hand)) {
            WarheadClass type = catalog.getRocketType(hand);
            ImpactMode mode = catalog.getImpactMode(hand);
            UUID tokenId = catalog.getTokenId(hand);
            if (type == null) {
                return;
            }
            boolean loaded = plugin.getLaunchPadManager().loadMissile(player, pad.id(), type, mode, tokenId);
            if (loaded) {
                consumeMainHandItemIfNeeded(player, hand);
            }
            return;
        }

        if (player.isSneaking()) {
            plugin.getLaunchPadManager().toggleCrewOrRider(player, pad.id());
            return;
        }

        plugin.getGuiManager().openPadMenu(player, pad.id());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreAttackEntity(PrePlayerAttackEntityEvent event) {
        Entity attacked = event.getAttacked();
        UUID attackedUuid = attacked.getUniqueId();
        Player player = event.getPlayer();

        // Landed cargo pod: left-click also claims the delivery
        if (plugin.getFlightEngine().isCargoPodInteraction(attackedUuid)) {
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            Long prev = leftClickDebounceMs.put(player.getUniqueId(), now);
            if (prev == null || now - prev >= 180L) {
                plugin.getFlightEngine().tryClaimCargoPod(player, attackedUuid);
            }
            return;
        }

        String padId = plugin.getLaunchPadManager().findPadIdByInteraction(attackedUuid);
        if (padId == null) {
            // Orbit station interactables are handled by SpaceOrbitManager's own listener
            if (attacked.getScoreboardTags().contains(RocketModelRig.FX_TAG)) {
                event.setCancelled(true);
                plugin.getLaunchPadManager().cleanupOrphanedPadInteraction(attacked);
            }
            return;
        }
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        Long prev = leftClickDebounceMs.put(player.getUniqueId(), now);
        if (prev != null && now - prev < 180L) {
            return;
        }

        if (!plugin.isAdmin(player) && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Dismantling launch pads in Creative mode is disallowed.",
                    "✖ Демонтаж комплексов в творческом режиме недоступен."
            ), ChatUi.CORAL));
            return;
        }

        if (player.isSneaking()) {
            plugin.getLaunchPadManager().pickupPad(player, padId);
        } else {
            player.sendActionBar(Component.text(tr(
                    player,
                    "▸ Shift + Left-Click · Pick up pad  ·  Right-Click · Open console",
                    "▸ Shift + ЛКМ · Свернуть стол  ·  ПКМ · Открыть пульт"
            ), ChatUi.GOLD));
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // World right-click item & cosmic gadget handlers
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        RocketItemCatalog catalog = plugin.getItemCatalog();
        if (!catalog.isRocketPluginItem(item)) {
            return;
        }

        // Meteor shards have no right-click block action — prevent accidental placement
        if (catalog.isMeteorShard(item)) {
            if (action == Action.RIGHT_CLICK_BLOCK) {
                event.setCancelled(true);
            }
            return;
        }

        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();

        // Eden Space Nectar — consumable elixir (processed in PlayerItemConsumeEvent)
        if (catalog.isSpaceNectar(item)) {
            String wLower = player.getWorld().getName().toLowerCase(Locale.ROOT);
            if (!guard.isAuthenticated(player)
                    || isArenaWorld(wLower)
                    || (!plugin.isAdmin(player) && guard.isRestrictedCreative(player))) {
                event.setCancelled(true);
            }
            return;
        }

        if (event.getHand() != EquipmentSlot.HAND) {
            event.setCancelled(true);
            return;
        }

        Long lastEntityClick = interactEntityTickMs.get(player.getUniqueId());
        if (lastEntityClick != null && System.currentTimeMillis() - lastEntityClick < 80L) {
            event.setCancelled(true);
            return;
        }

        if (!plugin.isAdmin(player) && guard.isRestrictedCreative(player)) {
            event.setCancelled(true);
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Using rocket complex items in Creative mode is unavailable.",
                    "✖ Использование предметов ракетного комплекса в творческом режиме недоступно."
            ), ChatUi.CORAL));
            return;
        }

        // 1. Deploy 3D Launch Pad
        if (catalog.isLaunchPad(item)) {
            event.setCancelled(true);
            if (action != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
                player.sendMessage(Component.text(tr(
                        player,
                        "▸ Right-click a flat 3×3 pad area to deploy the launch complex.",
                        "▸ Нажмите ПКМ по ровной площадке 3×3, чтобы развернуть пусковой комплекс."
                ), ChatUi.GOLD));
                return;
            }
            Block clicked = event.getClickedBlock();
            Location placeLoc = clicked.isPassable()
                    ? clicked.getLocation()
                    : clicked.getRelative(event.getBlockFace()).getLocation();
            UUID tokenId = catalog.getTokenId(item);
            RocketDataStore.PadRecord created = plugin.getLaunchPadManager().placePad(player, placeLoc, tokenId);
            if (created != null) {
                consumeMainHandItemIfNeeded(player, item);
            }
            return;
        }

        // 2. Missiles cannot be fired as vanilla fireworks
        if (catalog.isMissile(item)) {
            event.setCancelled(true);
            if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
                Block b = event.getClickedBlock();
                RocketDataStore.PadRecord nearPad = plugin.getDataStore().findPadAtBlock(
                        b.getWorld().getName(), b.getX(), b.getY(), b.getZ()
                );
                if (nearPad != null) {
                    WarheadClass type = catalog.getRocketType(item);
                    ImpactMode mode = catalog.getImpactMode(item);
                    UUID tokenId = catalog.getTokenId(item);
                    if (type != null && plugin.getLaunchPadManager().loadMissile(player, nearPad.id(), type, mode, tokenId)) {
                        consumeMainHandItemIfNeeded(player, item);
                    }
                    return;
                }
            }
            player.sendActionBar(Component.text(tr(
                    player,
                    "▸ Load the missile by right-clicking a Launch Pad",
                    "▸ Зарядите ракету нажатием ПКМ по Пусковому комплексу"
            ), ChatUi.GOLD));
            return;
        }

        // 3. Tactical Launch Console (Tablet)
        if (catalog.isTablet(item)) {
            event.setCancelled(true);
            if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                    && tryLinkItemToPadBlock(player, item, event.getClickedBlock())) {
                return;
            }
            handleTabletUse(player, item);
            return;
        }

        // 4. Laser Target Designator
        if (catalog.isDesignator(item)) {
            event.setCancelled(true);
            if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                    && tryLinkItemToPadBlock(player, item, event.getClickedBlock())) {
                return;
            }
            handleDesignatorUse(player, item);
            return;
        }

        // 5. Ion Gravity Thruster (Jet Module)
        if (catalog.isJetModule(item)) {
            event.setCancelled(true);
            handleJetModuleUse(player, item);
            return;
        }

        // 6. Astronaut Parachute Pack (manual airborne deploy)
        if (catalog.isChutePack(item)) {
            event.setCancelled(true);
            handleChutePackUse(player, item);
            return;
        }

        // 7. Star Signal Flare
        if (catalog.isStarFlare(item)) {
            event.setCancelled(true);
            handleStarFlareUse(player, item);
            return;
        }

        // 8. Orbital Cargo Beacon
        if (catalog.isCargoBeacon(item)) {
            event.setCancelled(true);
            handleCargoBeaconUse(player, item, action, event.getClickedBlock(), event.getBlockFace());
            return;
        }

        // 9. Astro Scanner (Shift+Right-Click -> Orbit Atlas, Right-Click -> Sector Scan)
        if (catalog.isAstroScanner(item)) {
            event.setCancelled(true);
            handleAstroScannerClick(player);
            return;
        }

        // 10. Gravity Grapple Tether
        if (catalog.isGravityGrapple(item)) {
            event.setCancelled(true);
            handleGravityGrappleUse(player, item);
            return;
        }

        // 11. Frontier Evacuation Beacon
        if (catalog.isEvacBeacon(item)) {
            event.setCancelled(true);
            handleEvacBeaconUse(player, item, action, event.getClickedBlock());
        }
    }

    private void handleEvacBeaconUse(Player player, ItemStack item, Action action, Block clickedBlock) {
        if (!checkCanUseGadget(player, true)) {
            return;
        }
        if (action != Action.RIGHT_CLICK_BLOCK || clickedBlock == null || clickedBlock.isPassable()) {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Right-click a solid asteroid surface in the Open Space Frontier with the Evac Beacon.",
                    "▸ Нажмите ПКМ маяком по твёрдой поверхности астероида во Фронтире Орбиты."
            ), ChatUi.GOLD));
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ The Evacuation Beacon only operates inside the Open Space Frontier.",
                    "✖ Посадочный маяк эвакуации работает только в Открытом Фронтире сектора «Орбита»."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInsideFrontier(clickedBlock.getLocation())) {
            int hubRadius = (int) SpaceFrontierField.HUB_SAFE_RADIUS;
            String station = plugin.getStationName();
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Near " + station + " Station, use the Drop Pod Bay (Evac Beacon works in the Frontier, R ≥ " + hubRadius + " blocks).",
                    "✖ Вблизи станции «" + station + "» используйте док спускаемых капсул (маяк работает во Фронтире, R ≥ " + hubRadius + " бл.)."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        boolean deployed = plugin.getSpaceOrbitManager().deployEvacBeacon(player, clickedBlock);
        if (deployed) {
            consumeMainHandItemIfNeeded(player, item);
        }
    }

    private void handleGravityGrappleUse(Player player, ItemStack item) {
        if (!checkCanUseGadget(player, true)) {
            return;
        }
        RocketItemCatalog catalog = plugin.getItemCatalog();
        int charges = catalog.getCharges(item);
        int maxCharges = catalog.getMaxCharges(item);
        if (charges <= 0) {
            String station = plugin.getStationName();
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Gravity Grapple charges depleted (0 / " + maxCharges + "). Recharge it with a Meteor Shard at the Astro-Forge on " + station + " Station.",
                    "▸ Заряды грави-гарпуна иссякли (0 / " + maxCharges + "). Подзарядите его Осколком метеорита в Орбитальном синтезаторе станции «" + station + "»."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        Long last = grappleCooldownMs.get(player.getUniqueId());
        if (last != null && now - last < 1_800L) {
            double rem = (1_800L - (now - last)) / 1000.0;
            player.sendActionBar(Component.text(tr(
                    player,
                    String.format(Locale.US, "▸ Gravity Grapple recharging · %.1fs", rem),
                    String.format(Locale.US, "▸ Перезарядка грави-гарпуна · %.1f с", rem)
            ), ChatUi.MUTED));
            return;
        }

        int maxRange = Math.max(8, plugin.getGrappleMaxRange());
        Location eye = player.getEyeLocation();
        World world = eye.getWorld();
        if (world == null) {
            return;
        }
        Vector dir = eye.getDirection().normalize();
        RayTraceResult hit = world.rayTraceBlocks(eye, dir, maxRange, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitPosition() == null || hit.getHitBlock() == null || hit.getHitBlock().isPassable()) {
            player.sendActionBar(Component.text(tr(
                    player,
                    "✖ Surface out of Gravity Grapple range (max " + maxRange + " blocks)",
                    "✖ Поверхность вне дальности грави-гарпуна (макс. " + maxRange + " бл.)"
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        if (!catalog.consumeCharge(item)) {
            return;
        }
        player.getInventory().setItemInMainHand(item);
        grappleCooldownMs.put(player.getUniqueId(), now);

        Vector hp = hit.getHitPosition();
        Location hitLoc = new Location(world, hp.getX(), hp.getY(), hp.getZ());
        drawGrappleTether(eye.clone().add(0.0, -0.25, 0.0), hitLoc);
        world.spawnParticle(Particle.END_ROD, hitLoc, 14, 0.25, 0.25, 0.25, 0.05);
        world.spawnParticle(Particle.ELECTRIC_SPARK, hitLoc, 16, 0.3, 0.3, 0.3, 0.08);

        plugin.getFlightEngine().activateGravityGrapplePull(player, hitLoc);
        plugin.getSoundUtil().playCatapultWarp(player);

        int remCharges = catalog.getCharges(item);
        player.sendActionBar(Component.text(tr(
                        player,
                        "✦ Gravity Grapple · Pulling ",
                        "✦ Грави-гарпун · Притяжение "
                ), ChatUi.CYAN)
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(tr(
                        player,
                        "Charges " + remCharges + " / " + maxCharges,
                        "Заряды " + remCharges + " / " + maxCharges
                ), remCharges > 2 ? ChatUi.MINT : ChatUi.GOLD)));
    }

    private void drawGrappleTether(Location start, Location end) {
        World world = start.getWorld();
        if (world == null || !world.equals(end.getWorld())) {
            return;
        }
        Vector delta = end.toVector().subtract(start.toVector());
        double dist = delta.length();
        if (dist < 0.8) {
            return;
        }
        Vector stepDir = delta.normalize();
        double step = Math.max(0.55, dist / 46.0);
        int idx = 0;
        for (double d = 0.7; d <= dist; d += step) {
            Location pt = start.clone().add(stepDir.clone().multiply(d));
            if (idx % 3 == 0) {
                world.spawnParticle(Particle.END_ROD, pt, 1, 0.02, 0.02, 0.02, 0.0);
            } else if (idx % 3 == 1) {
                world.spawnParticle(Particle.ELECTRIC_SPARK, pt, 1, 0.04, 0.04, 0.04, 0.01);
            } else {
                world.spawnParticle(Particle.DUST, pt, 1, 0.0, 0.0, 0.0, 0.0, LASER_ACCENT_DUST);
            }
            idx++;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemConsume(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (!plugin.getItemCatalog().isSpaceNectar(item)) {
            return;
        }
        Player player = event.getPlayer();
        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();
        if (!guard.isAuthenticated(player)) {
            event.setCancelled(true);
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        String wLower = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (isArenaWorld(wLower)) {
            event.setCancelled(true);
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Cosmic elixirs are disabled inside arenas and minigames.",
                    "✖ В аренах и мини-играх космические эффекты отключены."
            ), ChatUi.CORAL));
            return;
        }
        if (!plugin.isAdmin(player) && guard.isRestrictedCreative(player)) {
            event.setCancelled(true);
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Using cosmic items in Creative mode is disallowed.",
                    "✖ Использование космических предметов в творческом режиме запрещено."
            ), ChatUi.CORAL));
            return;
        }

        int durationTicks = 120 * 20;
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, durationTicks, 0, true, false, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, durationTicks, 0, true, false, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, durationTicks, 0, true, false, true));

        Location loc = player.getLocation().add(0.0, 1.1, 0.0);
        World w = loc.getWorld();
        if (w != null) {
            w.spawnParticle(Particle.CHERRY_LEAVES, loc, 26, 0.75, 0.65, 0.75, 0.04);
            w.spawnParticle(Particle.END_ROD, loc, 18, 0.65, 0.65, 0.65, 0.05);
            w.spawnParticle(Particle.WAX_ON, loc, 14, 0.55, 0.55, 0.55, 0.04);
            w.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0f, 1.45f);
        }
        player.sendMessage(Component.text(tr(
                player,
                "✦ Eden Space Nectar fills you with stellar vitality for 2 minutes!",
                "✦ Космический нектар «Эдема» наполнил вас звёздной бодростью на 2 мин.!"
        ), ChatUi.MINT));
    }

    private void handleAstroScannerClick(Player player) {
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        long now = System.currentTimeMillis();
        Long last = scannerCooldownMs.get(player.getUniqueId());
        if (last != null && now - last < 450L) {
            return;
        }
        scannerCooldownMs.put(player.getUniqueId(), now);

        if (player.isSneaking()) {
            plugin.getGuiManager().openOrbitAtlasMenu(player);
        } else {
            plugin.getSpaceOrbitManager().handleAstroScannerUse(player);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Astro-Forge cosmic gadgets
    // ─────────────────────────────────────────────────────────────────────

    private boolean checkCanUseGadget(Player player, boolean allowInOrbit) {
        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();
        if (!guard.isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return false;
        }
        if (!guard.isBypassed(player) && guard.isInPvpCombat(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Cosmic modules cannot be used during PvP combat.",
                    "✖ Нельзя использовать космические модули во время боя."
            ), ChatUi.CORAL));
            return false;
        }
        String wLower = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (isArenaWorld(wLower)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Cosmic modules are disabled inside arenas and minigames.",
                    "✖ В аренах и мини-играх космические модули отключены."
            ), ChatUi.CORAL));
            return false;
        }
        if (!allowInOrbit && wLower.equalsIgnoreCase(plugin.getOrbitWorldName())) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ This module is designed for planetary atmosphere use.",
                    "✖ Этот модуль предназначен для использования в атмосфере планеты."
            ), ChatUi.CORAL));
            return false;
        }
        if (plugin.getFlightEngine().isRidingRocket(player.getUniqueId())) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ You are currently seated inside a rocket or capsule.",
                    "✖ Вы сейчас находитесь в кресле ракеты или капсулы."
            ), ChatUi.CORAL));
            return false;
        }
        return true;
    }

    private void handleJetModuleUse(Player player, ItemStack item) {
        if (!checkCanUseGadget(player, true)) {
            return;
        }
        RocketItemCatalog catalog = plugin.getItemCatalog();
        int charges = catalog.getCharges(item);
        int maxCharges = catalog.getMaxCharges(item);
        if (charges <= 0) {
            String station = plugin.getStationName();
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Ion Gravity Thruster charges depleted (0 / " + maxCharges + "). Recharge it with a Meteor Shard at the Astro-Forge on " + station + " Station.",
                    "▸ Заряды грави-модуля иссякли (0 / " + maxCharges + "). Подзарядите его Осколком метеорита в Орбитальном синтезаторе станции «" + station + "»."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        long now = System.currentTimeMillis();
        Long last = jetCooldownMs.get(player.getUniqueId());
        if (last != null && now - last < 2_500L) {
            double rem = (2_500L - (now - last)) / 1000.0;
            player.sendActionBar(Component.text(tr(
                    player,
                    String.format(Locale.US, "▸ Ion coils recharging · %.1fs", rem),
                    String.format(Locale.US, "▸ Перезарядка ионных катушек · %.1f с", rem)
            ), ChatUi.MUTED));
            return;
        }
        if (!catalog.consumeCharge(item)) {
            return;
        }
        player.getInventory().setItemInMainHand(item);
        jetCooldownMs.put(player.getUniqueId(), now);
        plugin.getFlightEngine().activateJetModuleLeap(player);

        int remCharges = catalog.getCharges(item);
        player.sendActionBar(Component.text(tr(
                        player,
                        "✦ Ion Pulse · Low-G glide 6s ",
                        "✦ Ионный импульс · Плавная гравитация 6 с "
                ), ChatUi.CYAN)
                .append(Component.text("· ", ChatUi.RAIL))
                .append(Component.text(tr(
                        player,
                        "Charges " + remCharges + " / " + maxCharges,
                        "Заряды " + remCharges + " / " + maxCharges
                ), remCharges > 2 ? ChatUi.MINT : ChatUi.GOLD)));
    }

    private void handleChutePackUse(Player player, ItemStack item) {
        if (!checkCanUseGadget(player, false)) {
            return;
        }
        if (plugin.getFlightEngine().isParachuting(player.getUniqueId())) {
            player.sendActionBar(Component.text(tr(
                    player,
                    "▸ 3D Parachute is already deployed",
                    "▸ 3D-парашют уже раскрыт"
            ), ChatUi.GOLD));
            return;
        }
        if (player.isFlying() || player.isGliding() || isPlayerWithinBlocksOfGround(player, 5)) {
            player.sendActionBar(Component.text(tr(
                    player,
                    "▸ Jump from >5 blocks high (auto-deploys when falling >18 blocks)",
                    "▸ Прыгните с высоты >5 бл. (при падении >18 бл. ранец раскроется сам)"
            ), ChatUi.GOLD));
            return;
        }

        RocketItemCatalog catalog = plugin.getItemCatalog();
        int charges = catalog.getCharges(item);
        int maxCharges = catalog.getMaxCharges(item);
        if (charges <= 0) {
            String station = plugin.getStationName();
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Parachute Pack charges depleted (0 / " + maxCharges + "). Recharge it at the Astro-Forge on " + station + " Station.",
                    "▸ Заряды парашютного ранца иссякли (0 / " + maxCharges + "). Подзарядите его в Орбитальном синтезаторе станции «" + station + "»."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        if (!catalog.consumeCharge(item)) {
            return;
        }
        player.getInventory().setItemInMainHand(item);
        plugin.getFlightEngine().deployEmergencyParachute(player);
    }

    private void handleStarFlareUse(Player player, ItemStack item) {
        if (!checkCanUseGadget(player, true)) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = flareCooldownMs.get(player.getUniqueId());
        if (last != null && now - last < 1_200L) {
            return;
        }
        flareCooldownMs.put(player.getUniqueId(), now);
        consumeMainHandItemIfNeeded(player, item);
        plugin.getFlightEngine().launchStarFlare(player, player.getEyeLocation());
        player.sendActionBar(Component.text(tr(
                player,
                "✦ Star Signal Flare launched skyward",
                "✦ Звёздная сигнальная ракета выпущена в зенит"
        ), ChatUi.GOLD));
    }

    private void handleCargoBeaconUse(
            Player player,
            ItemStack item,
            Action action,
            Block clickedBlock,
            BlockFace face
    ) {
        if (!checkCanUseGadget(player, false)) {
            return;
        }
        if (action != Action.RIGHT_CLICK_BLOCK || clickedBlock == null) {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Right-click open ground with the Cargo Beacon to call an orbital supply pod.",
                    "▸ Нажмите ПКМ маяком по открытой земле, чтобы вызвать грузовую капсулу с орбиты."
            ), ChatUi.GOLD));
            return;
        }

        World world = clickedBlock.getWorld();
        boolean isAdmin = plugin.isAdmin(player);
        if (!isAdmin && plugin.isWorldBlockedForPads(world.getName())) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Orbital cargo drops are only allowed in survival worlds.",
                    "✖ Вызов орбитальной доставки доступен только в мирах выживания."
            ), ChatUi.CORAL));
            return;
        }

        Block targetBlock = clickedBlock.isPassable() ? clickedBlock : clickedBlock.getRelative(face);
        Location dropLoc = new Location(world, targetBlock.getX() + 0.5, targetBlock.getY(), targetBlock.getZ() + 0.5);

        if (!world.getWorldBorder().isInside(dropLoc)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Cannot call a supply pod outside the world border.",
                    "✖ Нельзя вызывать капсулу снабжения за пределами границы мира."
            ), ChatUi.CORAL));
            return;
        }
        if (plugin.getDataStore().findPadAtBlock(world.getName(), targetBlock.getX(), targetBlock.getY(), targetBlock.getZ()) != null) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Step a few blocks away from the launch pad before calling a supply pod.",
                    "✖ Отойдите на пару шагов от пускового комплекса перед вызовом капсулы."
            ), ChatUi.CORAL));
            return;
        }

        if (!isAdmin && plugin.isWorldGuardCheckEnabled() && plugin.getRegionProtectionAdapter().isAvailable()) {
            if (!plugin.getRegionProtectionAdapter().canBuildAt(player, dropLoc)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Cannot call a supply pod inside another player's protected region.",
                        "✖ Нельзя вызывать капсулу снабжения на чужую защищённую территорию."
                ), ChatUi.CORAL));
                return;
            }
        }

        int highest = world.getHighestBlockYAt(targetBlock.getX(), targetBlock.getZ());
        if (highest > targetBlock.getY() + 2) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Open sky is required above the Orbital Cargo Beacon.",
                    "✖ Над маяком орбитальной доставки должно быть открытое небо."
            ), ChatUi.CORAL));
            return;
        }

        UUID tokenId = plugin.getItemCatalog().getTokenId(item);
        if (!isAdmin) {
            if (tokenId == null || !plugin.getDataStore().consumeToken(tokenId, RocketItemCatalog.KIND_CARGO_BEACON)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ This Orbital Cargo Beacon has already been activated or is invalid.",
                        "✖ Этот маяк орбитальной доставки уже был активирован или недействителен."
                ), ChatUi.CORAL));
                return;
            }
        } else if (tokenId != null) {
            plugin.getDataStore().consumeToken(tokenId, RocketItemCatalog.KIND_CARGO_BEACON);
        }

        consumeMainHandItemIfNeeded(player, item);

        RocketItemCatalog cat = plugin.getItemCatalog();
        List<ItemStack> carePackage = List.of(
                cat.createMeteorShard(2),
                cat.createStarFlare(3),
                new ItemStack(Material.GOLDEN_APPLE, 2),
                new ItemStack(Material.EXPERIENCE_BOTTLE, 8)
        );

        String depotName = tr(
                player,
                plugin.getStationName() + " Orbital Depot",
                "Орбитальный склад «" + plugin.getStationName() + "»"
        );
        RocketDataStore.CargoDelivery delivery = plugin.getDataStore().createCargoDelivery(
                null,
                depotName,
                player.getUniqueId(),
                player.getName(),
                dropLoc,
                carePackage
        );
        if (delivery == null) {
            return;
        }

        plugin.getSoundUtil().playLock(player, dropLoc);
        world.spawnParticle(Particle.END_ROD, dropLoc.clone().add(0.0, 1.0, 0.0), 26, 0.4, 2.0, 0.4, 0.05);
        plugin.getFlightEngine().startCargoPodDrop(delivery, dropLoc);
    }

    // Automatic Parachute Pack deployment from hotbar/offhand when falling > 18 blocks
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (player.getFallDistance() < 18.5f) {
            return;
        }
        if (event.getTo() == null || event.getTo().getY() >= event.getFrom().getY()) {
            return;
        }
        UUID pid = player.getUniqueId();
        if (player.isFlying() || player.isGliding() || ((Entity) player).isOnGround()
                || plugin.getFlightEngine().isParachuting(pid)
                || plugin.getFlightEngine().isRidingRocket(pid)) {
            return;
        }
        if (isPlayerWithinBlocksOfGround(player, 2) || !canAutoDeployChuteSilently(player)) {
            return;
        }
        ItemStack consumedFrom = tryConsumeChargedChuteFromHotbarOrOffhand(player);
        if (consumedFrom != null) {
            int rem = plugin.getItemCatalog().getCharges(consumedFrom);
            int max = plugin.getItemCatalog().getMaxCharges(consumedFrom);
            plugin.getFlightEngine().deployEmergencyParachute(player);
            player.sendMessage(Component.text(tr(
                    player,
                    "✦ Auto-chute deployed your 3D Parachute! (Charges: " + rem + " / " + max + ")",
                    "✦ Автоматика ранца раскрыла 3D-парашют! (Заряды: " + rem + " / " + max + ")"
            ), ChatUi.MINT));
        }
    }

    private boolean canAutoDeployChuteSilently(Player player) {
        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();
        if (!guard.isAuthenticated(player)) {
            return false;
        }
        if (!plugin.isAdmin(player) && guard.isRestrictedCreative(player)) {
            return false;
        }
        if (!guard.isBypassed(player) && guard.isInPvpCombat(player)) {
            return false;
        }
        String wLower = player.getWorld().getName().toLowerCase(Locale.ROOT);
        return !isArenaWorld(wLower) && !wLower.equalsIgnoreCase(plugin.getOrbitWorldName());
    }

    private ItemStack tryConsumeChargedChuteFromHotbarOrOffhand(Player player) {
        RocketItemCatalog cat = plugin.getItemCatalog();
        PlayerInventory inv = player.getInventory();
        ItemStack off = inv.getItemInOffHand();
        if (cat.isChutePack(off) && cat.getCharges(off) > 0 && cat.consumeCharge(off)) {
            inv.setItemInOffHand(off);
            return off;
        }
        for (int slot = 0; slot < 9; slot++) {
            ItemStack st = inv.getItem(slot);
            if (cat.isChutePack(st) && cat.getCharges(st) > 0 && cat.consumeCharge(st)) {
                inv.setItem(slot, st);
                return st;
            }
        }
        return null;
    }

    private static boolean isPlayerWithinBlocksOfGround(Player player, int blocks) {
        Location loc = player.getLocation();
        World w = loc.getWorld();
        if (w == null) {
            return true;
        }
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) {
            return true;
        }
        for (int dy = 0; dy <= blocks; dy++) {
            Block b = w.getBlockAt(bx, by - dy, bz);
            if (!b.isPassable() || b.isLiquid()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isArenaWorld(String worldLower) {
        return ARENA_WORLDS.contains(worldLower)
                || worldLower.startsWith("bw_")
                || worldLower.startsWith("bedwars_");
    }

    // ─────────────────────────────────────────────────────────────────────
    // Tactical Launch Console & Laser Target Designator
    // ─────────────────────────────────────────────────────────────────────

    private boolean tryLinkItemToPadBlock(Player player, ItemStack item, Block block) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().findPadAtBlock(
                block.getWorld().getName(), block.getX(), block.getY(), block.getZ()
        );
        if (pad == null) {
            return false;
        }
        if (!plugin.getLaunchPadManager().canManagePad(player, pad)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ You can only link tactical tools to your own launch pad.",
                    "✖ Вы можете привязывать приборы только к своему пусковому комплексу."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return true;
        }
        plugin.getItemCatalog().setLinkedPadId(item, pad.id(), pad.id() + " · " + pad.coordsSummary());
        player.sendMessage(Component.text(tr(
                player,
                "✔ Device linked to launch pad " + pad.id() + ".",
                "✔ Прибор привязан к пусковому комплексу " + pad.id() + "."
        ), ChatUi.MINT));
        plugin.getSoundUtil().playLock(player, pad.getOriginLocation());
        return true;
    }

    private void handleTabletUse(Player player, ItemStack tablet) {
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }

        String linkedPadId = plugin.getItemCatalog().getLinkedPadId(tablet);
        if (linkedPadId != null && plugin.getDataStore().getPad(linkedPadId) != null) {
            plugin.getGuiManager().openPadMenu(player, linkedPadId);
            return;
        }
        if (plugin.isAdmin(player)) {
            plugin.getGuiManager().openAdminPanel(player);
            return;
        }

        List<RocketDataStore.PadRecord> ownPads = new ArrayList<>();
        for (RocketDataStore.PadRecord p : plugin.getDataStore().getAllPads()) {
            if (player.getUniqueId().equals(p.ownerUuid())) {
                ownPads.add(p);
            }
        }
        if (ownPads.size() == 1) {
            plugin.getGuiManager().openPadMenu(player, ownPads.get(0).id());
        } else if (ownPads.size() > 1 || plugin.getDataStore().hasFlownToOrbit(player.getUniqueId())) {
            plugin.getGuiManager().openPadsList(player);
        } else {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Link the Tactical Console by right-clicking your launch pad.",
                    "▸ Привяжите Тактический пульт нажатием ПКМ по вашему пусковому комплексу."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiClick(player);
        }
    }

    private void handleDesignatorUse(Player player, ItemStack designator) {
        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();
        if (!guard.isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        if (!plugin.isAdmin(player) && !guard.isBypassed(player) && guard.isInPvpCombat(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Cannot use the Laser Designator during PvP combat.",
                    "✖ Нельзя использовать целеуказатель во время боя."
            ), ChatUi.CORAL));
            return;
        }

        long now = System.currentTimeMillis();
        Long lastUse = designatorCooldownMs.get(player.getUniqueId());
        if (lastUse != null && now - lastUse < 550L) {
            return;
        }
        designatorCooldownMs.put(player.getUniqueId(), now);

        int maxRange = plugin.getDesignatorMaxRange();
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World world = eye.getWorld();
        if (world == null) {
            return;
        }

        RayTraceResult hit = world.rayTrace(
                eye,
                dir,
                maxRange,
                FluidCollisionMode.NEVER,
                true,
                0.45,
                e -> !e.equals(player)
                        && !(e instanceof Display)
                        && !(e instanceof Interaction)
                        && !e.getScoreboardTags().contains(RocketModelRig.FX_TAG)
        );

        if (hit == null || hit.getHitPosition() == null) {
            player.sendActionBar(Component.text(tr(
                    player,
                    "✖ Target out of laser range (max " + maxRange + " blocks)",
                    "✖ Цель вне дальности лазерного луча (макс. " + maxRange + " бл.)"
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        Vector hp = hit.getHitPosition();
        Location hitLoc = new Location(world, hp.getX(), hp.getY(), hp.getZ());
        if (hit.getHitEntity() != null) {
            hitLoc = hit.getHitEntity().getLocation().clone();
        }

        drawLaserBeam(eye, hitLoc);
        spawnPulsingTargetRing(hitLoc);
        plugin.getSoundUtil().playLock(player, hitLoc);

        String linkedPadId = plugin.getItemCatalog().getLinkedPadId(designator);
        RocketDataStore.PadRecord pad = linkedPadId != null ? plugin.getDataStore().getPad(linkedPadId) : null;
        LastLaserLock prevLock = recentLaserLocks.get(player.getUniqueId());
        boolean quickDoubleTap = prevLock != null
                && (now - prevLock.lockedAtMs()) <= 6_000L
                && ((linkedPadId == null && prevLock.linkedPadId() == null)
                        || (linkedPadId != null && linkedPadId.equals(prevLock.linkedPadId())))
                && prevLock.targetLoc().getWorld() != null
                && prevLock.targetLoc().getWorld().equals(world)
                && prevLock.targetLoc().distanceSquared(hitLoc) <= 144.0;

        recentLaserLocks.put(player.getUniqueId(), new LastLaserLock(linkedPadId, hitLoc.clone(), now));

        if (pad != null) {
            if (!plugin.getLaunchPadManager().canManagePad(player, pad)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ You do not have permission to operate linked pad " + pad.id() + ".",
                        "✖ У вас нет прав на управление привязанным комплексом " + pad.id() + "."
                ), ChatUi.CORAL));
                return;
            }
            if (!world.getName().equals(pad.worldName())) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Target must be in the same world as linked pad (" + pad.worldName() + ").",
                        "✖ Цель должна находиться в том же мире, что и привязанный комплекс (" + pad.worldName() + ")."
                ), ChatUi.CORAL));
                return;
            }
            if (!world.getWorldBorder().isInside(hitLoc)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Locked coordinates are outside the world border.",
                        "✖ Захваченная точка находится за границей мира."
                ), ChatUi.CORAL));
                return;
            }
            plugin.getLaunchPadManager().setPadTargetCoords(pad.id(), world, hitLoc.getX(), hitLoc.getY(), hitLoc.getZ());
            String coords = String.format(Locale.US, "X %.0f, Y %.0f, Z %.0f", hitLoc.getX(), hitLoc.getY(), hitLoc.getZ());

            boolean canLaunchNow = pad.loadedRocket() != null
                    && !pad.loadedRocket().isCrewed()
                    && !pad.loadedRocket().isInterceptor()
                    && !plugin.getLaunchPadManager().isCountdownActive(pad.id());
            if (canLaunchNow && (player.isSneaking() || quickDoubleTap)) {
                recentLaserLocks.remove(player.getUniqueId());
                player.sendActionBar(Component.text(tr(
                        player,
                        "✔ Target confirmed (" + coords + ") · Launching missile!",
                        "✔ Цель подтверждена (" + coords + ") · Пуск ракеты!"
                ), ChatUi.MINT));
                plugin.getLaunchPadManager().startLaunchSequence(player, pad.id());
            } else if (canLaunchNow) {
                player.sendActionBar(Component.text(tr(
                        player,
                        "✔ Target locked · " + coords + " · Shift+Right-Click (or Right-Click again) to launch",
                        "✔ Цель захвачена · " + coords + " · Shift+ПКМ (или ПКМ ещё раз) для пуска"
                ), ChatUi.GOLD));
                player.sendMessage(Component.text(tr(
                        player,
                        "✔ Laser lock saved to pad " + pad.id() + ": " + coords + ". Shift + Right-Click to launch.",
                        "✔ Лазерный захват для стола " + pad.id() + ": " + coords + ". Нажмите Shift + ПКМ для запуска."
                ), ChatUi.MINT));
            } else {
                player.sendActionBar(Component.text(tr(
                        player,
                        "✔ Coordinates saved to pad " + pad.id() + " (" + coords + ")",
                        "✔ Координаты записаны в стол " + pad.id() + " (" + coords + ")"
                ), ChatUi.CYAN));
            }
            return;
        }

        if (plugin.isAdmin(player)) {
            String coords = String.format(Locale.US, "X %.0f, Y %.0f, Z %.0f", hitLoc.getX(), hitLoc.getY(), hitLoc.getZ());
            String spearName = plugin.getMessageService().warheadShortTitle(player, WarheadClass.KINETIC);
            String safeName = plugin.getMessageService().impactModeName(player, ImpactMode.SAFE);
            if (player.isSneaking() || quickDoubleTap) {
                recentLaserLocks.remove(player.getUniqueId());
                plugin.getFlightEngine().launchOrbitalStrike(player, WarheadClass.KINETIC, ImpactMode.SAFE, hitLoc, null);
                player.sendMessage(Component.text(tr(
                        player,
                        "✔ Orbital strike " + spearName + " (" + safeName + ") targeted at " + coords + ".",
                        "✔ Орбитальный лазерный удар " + spearName + " (" + safeName + ") направлен в " + coords + "."
                ), ChatUi.GOLD));
                player.sendActionBar(Component.text(tr(
                        player,
                        "✦ Orbital strike " + spearName + " inbound · " + coords,
                        "✦ Орбитальный удар " + spearName + " вызван · " + coords
                ), ChatUi.GOLD));
            } else {
                player.sendActionBar(Component.text(tr(
                        player,
                        "▸ Laser mark " + coords + " · Shift+Right-Click (or Right-Click again) for " + spearName + " strike",
                        "▸ Лазерная метка " + coords + " · Shift+ПКМ (или ПКМ ещё раз) — удар " + spearName
                ), ChatUi.CYAN));
            }
        } else {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Link the Laser Designator first by right-clicking your launch pad.",
                    "▸ Сначала привяжите Лазерный целеуказатель нажатием ПКМ по пусковому комплексу."
            ), ChatUi.GOLD));
        }
    }

    private void drawLaserBeam(Location start, Location end) {
        World world = start.getWorld();
        if (world == null || !world.equals(end.getWorld())) {
            return;
        }
        Vector delta = end.toVector().subtract(start.toVector());
        double dist = delta.length();
        if (dist < 1.0) {
            return;
        }
        Vector stepDir = delta.normalize();
        double step = Math.max(1.8, dist / 85.0);
        for (double d = 1.6; d < dist; d += step) {
            Location pt = start.clone().add(stepDir.clone().multiply(d));
            world.spawnParticle(Particle.DUST, pt, 1, 0.0, 0.0, 0.0, 0.0,
                    ((int) d % 4 == 0) ? LASER_ACCENT_DUST : LASER_BEAM_DUST);
        }
    }

    private void spawnPulsingTargetRing(Location target) {
        World world = target.getWorld();
        if (world == null) {
            return;
        }
        RocketModelRig.LaserRingVisual ring = RocketModelRig.LaserRingVisual.spawn(plugin, target, 80);
        if (ring == null) {
            return;
        }
        plugin.getFlightEngine().markTransientFxActivity();

        Location anchor = new Location(world, target.getX(), target.getY() + 0.14, target.getZ());
        final int[] pulse = {0};
        final BukkitTask[] holder = new BukkitTask[1];
        holder[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            pulse[0]++;
            if (pulse[0] > 18 || !ring.isAlive() || world != Bukkit.getWorld(world.getUID())) {
                if (holder[0] != null) {
                    holder[0].cancel();
                }
                return;
            }
            for (double y = 0.6; y <= 14.0; y += 2.2) {
                world.spawnParticle(Particle.END_ROD, anchor.getX(), anchor.getY() + y, anchor.getZ(), 1, 0.02, 0.02, 0.02, 0.0);
            }
        }, 2L, 4L);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Seat ejection, fall/firework protection & cleanup
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Entity dismounted = event.getDismounted();
        if (!plugin.getFlightEngine().isSeatEntity(dismounted.getUniqueId())) {
            return;
        }
        boolean shouldCancel = plugin.getFlightEngine().handleRiderDismount(player, dismounted);
        if (shouldCancel) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        Entity victim = event.getEntity();
        if (victim.getScoreboardTags().contains(RocketModelRig.FX_TAG)) {
            event.setCancelled(true);
            return;
        }

        if (victim instanceof Player player && event.getCause() == EntityDamageEvent.DamageCause.FALL) {
            if (plugin.getFlightEngine().hasFallImmunity(player.getUniqueId())) {
                event.setCancelled(true);
                player.setFallDistance(0.0f);
                return;
            }
            // Last-chance Parachute Pack auto-deploy on impact after >18 block fall
            if (player.getFallDistance() > 18.0f && canAutoDeployChuteSilently(player)) {
                ItemStack consumed = tryConsumeChargedChuteFromHotbarOrOffhand(player);
                if (consumed != null) {
                    event.setCancelled(true);
                    player.setFallDistance(0.0f);
                    plugin.getFlightEngine().grantFallImmunity(player.getUniqueId(), 3_500L);
                    Location loc = player.getLocation();
                    plugin.getSoundUtil().playStage(loc, 55.0);
                    World w = loc.getWorld();
                    if (w != null) {
                        w.spawnParticle(Particle.CLOUD, loc.clone().add(0.0, 0.4, 0.0), 22, 0.8, 0.3, 0.8, 0.05);
                        w.playSound(loc, Sound.BLOCK_WOOL_FALL, SoundCategory.PLAYERS, 1.0f, 0.95f);
                    }
                    int rem = plugin.getItemCatalog().getCharges(consumed);
                    int max = plugin.getItemCatalog().getMaxCharges(consumed);
                    player.sendMessage(Component.text(tr(
                            player,
                            "✦ Auto-chute cushioned your landing! (Charges: " + rem + " / " + max + ")",
                            "✦ Автоматика парашютного ранца погасила падение! (Заряды: " + rem + " / " + max + ")"
                    ), ChatUi.MINT));
                    return;
                }
            }
        }

        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Firework fw
                && fw.getScoreboardTags().contains(RocketModelRig.FX_TAG)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getFlightEngine().cleanupPlayerModifiers(player);
        plugin.getWarheadEngine().cleanupPlayer(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Orbital teleport & return command guards
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (plugin.isAdmin(player)) {
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            return;
        }
        String msg = event.getMessage();
        if (msg == null || msg.length() < 2 || msg.charAt(0) != '/') {
            return;
        }
        String rawNoSlash = msg.substring(1).trim();
        if (rawNoSlash.isEmpty()) {
            return;
        }
        String[] parts = rawNoSlash.split("\\s+");
        String baseToken = parts[0].toLowerCase(Locale.ROOT);
        int colon = baseToken.indexOf(':');
        String cmdName = colon >= 0 ? baseToken.substring(colon + 1) : baseToken;
        String rawArg1 = parts.length >= 2 ? parts[1] : "";
        String arg1 = rawArg1.toLowerCase(Locale.ROOT);

        // Creating warps is disallowed across the entire Orbit sector
        if (BLOCKED_ORBIT_WARP_SET_COMMANDS.contains(cmdName)
                || (("pw".equals(cmdName) || "pwarp".equals(cmdName) || "playerwarp".equals(cmdName))
                        && ("set".equals(arg1) || "create".equals(arg1) || "add".equals(arg1)))) {
            event.setCancelled(true);
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Creating warps inside the Orbit sector is disallowed.",
                    "✖ Устанавливать варпы в секторе «Орбита» запрещено."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        // /sethome is allowed in the Open Frontier (R >= 385), disallowed inside the station hub (< 385 blocks)
        if (ORBIT_SETHOME_COMMANDS.contains(cmdName)) {
            if (!plugin.getSpaceOrbitManager().isInsideFrontier(player.getLocation())) {
                int hubRadius = (int) SpaceFrontierField.HUB_SAFE_RADIUS;
                event.setCancelled(true);
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Cannot set home inside the station hub (< " + hubRadius + " blocks) — fly out into the Frontier (R ≥ " + hubRadius + ").",
                        "✖ Внутри станции и ближнего хаба (< " + hubRadius + " бл.) ставить точку дома нельзя — вылетите во Фронтир (R ≥ " + hubRadius + ")."
                ), ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(player);
            }
            return;
        }

        // Disallow summoning players directly to Orbit via /tpahere
        if ("tpahere".equals(cmdName) || "etpahere".equals(cmdName)) {
            event.setCancelled(true);
            String craft = plugin.getCraftName();
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Summoning players into the Orbit sector is disallowed — travel here aboard " + craft + " or via /orbit.",
                    "✖ Приглашать игроков в сектор «Орбита» запрещено — добраться сюда можно на корабле «" + craft + "» или через /orbit."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        // Smart /home [name] classification via reflection adapter: intra-orbit free, surface return charged
        if ("home".equals(cmdName) || "ehome".equals(cmdName)) {
            if (plugin.getCommandController().isReturnCommandBypassed(player.getUniqueId())) {
                return;
            }
            if (plugin.getEssentialsHomeAdapter().classifyHomeCommand(player, rawArg1, plugin.getOrbitWorldName())
                    == EssentialsHomeAdapter.HomeRoute.ALLOW_FREE) {
                return;
            }
            event.setCancelled(true);
            plugin.getCommandController().requestPaidReturn(player, rawNoSlash);
            return;
        }

        // Intercept free teleport-out commands from Orbit -> paid express return
        boolean isPlayerWarpNonTp = ("pw".equals(cmdName) || "pwarp".equals(cmdName) || "playerwarp".equals(cmdName))
                && ("list".equals(arg1) || "help".equals(arg1)
                        || "delete".equals(arg1) || "remove".equals(arg1) || "del".equals(arg1));
        boolean isMvTp = "mv".equals(cmdName) && "tp".equals(arg1);
        if ((INTERCEPTED_ORBIT_RETURN_COMMANDS.contains(cmdName) && !isPlayerWarpNonTp) || isMvTp) {
            if (plugin.getCommandController().isReturnCommandBypassed(player.getUniqueId())) {
                return;
            }
            event.setCancelled(true);
            plugin.getCommandController().requestPaidReturn(player, rawNoSlash);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) {
            return;
        }
        String orbitName = plugin.getOrbitWorldName();
        Location from = event.getFrom();
        boolean fromOrbit = from != null && from.getWorld() != null
                && from.getWorld().getName().equalsIgnoreCase(orbitName);
        boolean toOrbit = to.getWorld().getName().equalsIgnoreCase(orbitName);
        if (fromOrbit == toOrbit) {
            return;
        }

        Player player = event.getPlayer();
        if (plugin.isAdmin(player)) {
            return;
        }
        UUID pid = player.getUniqueId();

        if (!fromOrbit && toOrbit) {
            if (plugin.isOrbitEntryAllowed(pid) || plugin.getFlightEngine().isRidingRocket(pid)) {
                return;
            }
            event.setCancelled(true);
            if (passTeleportPromptDebounce(pid)) {
                plugin.getCommandController().requestPaidEntryToLocation(player, to);
            }
            return;
        }

        // Symmetric guard for exiting Orbit (e.g., /homes GUI, third-party teleporters)
        if (!plugin.getRestrictionAdapter().isAuthenticated(player) || plugin.isOrbitExitAllowed(pid)) {
            return;
        }
        event.setCancelled(true);
        if (passTeleportPromptDebounce(pid)) {
            plugin.getCommandController().requestPaidExitToLocation(player, to);
        }
    }

    private boolean passTeleportPromptDebounce(UUID pid) {
        long now = System.currentTimeMillis();
        Long prev = teleportPromptDebounceMs.put(pid, now);
        return prev == null || (now - prev) >= 350L;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID pid = player.getUniqueId();
        designatorCooldownMs.remove(pid);
        jetCooldownMs.remove(pid);
        flareCooldownMs.remove(pid);
        grappleCooldownMs.remove(pid);
        scannerCooldownMs.remove(pid);
        leftClickDebounceMs.remove(pid);
        interactEntityTickMs.remove(pid);
        teleportPromptDebounceMs.remove(pid);
        recentLaserLocks.remove(pid);

        plugin.getCommandController().clearPlayer(pid);
        plugin.clearOrbitEntryAllowance(pid);
        plugin.clearOrbitExitAllowance(pid);
        plugin.getLaunchPadManager().removePlayerFromAllPads(pid);
        plugin.getFlightEngine().handlePlayerQuitOrDeath(player);
        plugin.getWarheadEngine().cleanupPlayer(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        plugin.getLaunchPadManager().removePlayerFromAllPads(player.getUniqueId());
        plugin.getFlightEngine().handlePlayerQuitOrDeath(player);
        plugin.getWarheadEngine().cleanupPlayer(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (event.getFrom().getName().equalsIgnoreCase(plugin.getOrbitWorldName())) {
            plugin.clearOrbitExitAllowance(player.getUniqueId());
        }
        plugin.getWarheadEngine().cleanupPlayer(player);
        if (!plugin.getFlightEngine().isRidingRocket(player.getUniqueId())) {
            plugin.getFlightEngine().cleanupPlayerModifiers(player);
        }
    }

    private void consumeMainHandItemIfNeeded(Player player, ItemStack hand) {
        if (plugin.isAdmin(player) && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        if (hand.getAmount() > 1) {
            hand.setAmount(hand.getAmount() - 1);
            player.getInventory().setItemInMainHand(hand);
        } else {
            player.getInventory().setItemInMainHand(null);
        }
    }
}
