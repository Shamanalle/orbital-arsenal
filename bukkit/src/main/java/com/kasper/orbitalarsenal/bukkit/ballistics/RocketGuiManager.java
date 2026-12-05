package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.compat.PaperDialogBridge;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.bukkit.visual.PackVisuals;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/**
 * Full 54-slot GUI suite and Paper Dialog Bridge coordinate input manager for OrbitalArsenal:
 * <ul>
 *   <li>Admin Arsenal Selector (all enabled warheads, 12 gadgets/beacons/tools, ABM Dome, crater rollback, station controls)</li>
 *   <li>Launch Pad Control Panel (warhead loading, player/coordinate targeting, ABM auto-intercept, crew/rider, quick transfer, launch)</li>
 *   <li>Astro-Forge Orbital Synthesizer (forging modules, gravity grapple, evacuation beacon, and gadget recharging)</li>
 *   <li>Orbital Cargo Pod Terminal (sending up to 7 physical item stacks with zero-loss/zero-dupe atomic evacuation)</li>
 *   <li>Station Mission Control Bridge (live telemetry, server-wide Orbital Salute, Orbit Atlas, cargo terminal)</li>
 *   <li>Orbit Atlas (11 core landmarks + Open Frontier telemetry + 11/11 completion reward + Apollo EVA leaderboard)</li>
 *   <li>Mirror Observatory (surface &amp; orbit telemetry, Ringed Giant optical channel, orbital meteor shower)</li>
 *   <li>Drop Pod Descent Menu, Active Launch Pads List, and Native Paper 1.21.6+ Dialogs with chat fallback</li>
 * </ul>
 */
public final class RocketGuiManager implements Listener {

    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int[] ATLAS_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22
    };
    private static final int[] CARGO_INPUT_SLOTS = {19, 20, 21, 22, 23, 24, 25};
    private static final String ACTIVITY_OBSERVATORY_SHOWER = "observatory_shower";
    private static final long GLOBAL_SHOWER_ANTI_OVERLAP_MS = 45_000L;

    private final OrbitalArsenalPlugin plugin;
    private final Map<UUID, ImpactMode> adminSelectedMode = new ConcurrentHashMap<>();
    private final Map<UUID, PendingCoordInput> pendingCoordInputs = new ConcurrentHashMap<>();
    private volatile long lastBridgeSaluteMs = 0L;
    private volatile long lastObservatoryShowerMs = 0L;

    private enum MenuType {
        ADMIN_PANEL,
        PAD_MENU,
        MISSILE_LOAD,
        TARGET_PLAYER,
        STRIKE_TARGET_PLAYER,
        PADS_LIST,
        DROP_POD_MENU,
        ASTRO_FORGE,
        CARGO_RECIPIENT,
        CARGO_LOAD,
        STATION_BRIDGE,
        ORBIT_ATLAS,
        OBSERVATORY
    }

    private enum CoordPurpose {
        PAD_TARGET,
        ADMIN_STRIKE,
        DROP_POD_LANDING
    }

    private record PendingCoordInput(
            CoordPurpose purpose,
            String padId,
            WarheadClass strikeType,
            ImpactMode strikeMode,
            String worldName,
            long expiresAtMillis
    ) {}

    private static final class RocketGuiHolder implements InventoryHolder {
        private final MenuType type;
        private final String padId;
        private final WarheadClass strikeType;
        private final UUID cargoRecipientUuid;
        private final String cargoRecipientName;
        private final Map<Integer, String> slotActions = new HashMap<>();
        private Inventory inventory;
        private boolean cargoHandled = false;

        private RocketGuiHolder(MenuType type, String padId, WarheadClass strikeType) {
            this(type, padId, strikeType, null, null);
        }

        private RocketGuiHolder(
                MenuType type,
                String padId,
                WarheadClass strikeType,
                UUID cargoRecipientUuid,
                String cargoRecipientName
        ) {
            this.type = type;
            this.padId = padId;
            this.strikeType = strikeType;
            this.cargoRecipientUuid = cargoRecipientUuid;
            this.cargoRecipientName = cargoRecipientName;
        }

        private MenuType type() { return type; }
        private String padId() { return padId; }
        private WarheadClass strikeType() { return strikeType; }
        private UUID cargoRecipientUuid() { return cargoRecipientUuid; }
        private String cargoRecipientName() { return cargoRecipientName; }
        private void bindAction(int slot, String payload) { slotActions.put(slot, payload); }
        private String action(int slot) { return slotActions.get(slot); }
        private void setInventory(Inventory inventory) { this.inventory = inventory; }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public RocketGuiManager(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        pendingCoordInputs.clear();
        adminSelectedMode.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof RocketGuiHolder holder) {
                evacuateCargoHolder(p, holder);
                p.closeInventory();
            }
        }
    }

    private ImpactMode getAdminMode(Player player) {
        return adminSelectedMode.getOrDefault(player.getUniqueId(), ImpactMode.SAFE);
    }

    private static boolean isCargoInputSlot(int rawSlot) {
        return rawSlot >= 19 && rawSlot <= 25;
    }

    private static void shiftMoveIntoCargoSlots(Inventory bottomInv, int bottomSlot, Inventory topInv) {
        if (bottomInv == null || topInv == null) {
            return;
        }
        ItemStack source = bottomInv.getItem(bottomSlot);
        if (source == null || source.getType().isAir() || source.getAmount() <= 0) {
            return;
        }

        int remaining = source.getAmount();
        int maxStack = source.getMaxStackSize();

        // 1. Merge into compatible partial stacks in cargo slots 19..25
        for (int slot : CARGO_INPUT_SLOTS) {
            if (remaining <= 0) {
                break;
            }
            ItemStack existing = topInv.getItem(slot);
            if (existing != null && existing.isSimilar(source) && existing.getAmount() < maxStack) {
                int space = maxStack - existing.getAmount();
                int add = Math.min(space, remaining);
                existing.setAmount(existing.getAmount() + add);
                topInv.setItem(slot, existing);
                remaining -= add;
            }
        }
        // 2. Place remaining items into empty slots 19..25
        for (int slot : CARGO_INPUT_SLOTS) {
            if (remaining <= 0) {
                break;
            }
            ItemStack existing = topInv.getItem(slot);
            if (existing == null || existing.getType().isAir()) {
                int place = Math.min(maxStack, remaining);
                ItemStack copy = source.clone();
                copy.setAmount(place);
                topInv.setItem(slot, copy);
                remaining -= place;
            }
        }

        if (remaining <= 0) {
            bottomInv.setItem(bottomSlot, null);
        } else if (remaining != source.getAmount()) {
            source.setAmount(remaining);
            bottomInv.setItem(bottomSlot, source);
        }
    }

    /**
     * Idempotently returns every item inside an open cargo loading bay back to its owner on close,
     * disconnect, or server shutdown (zero risk of item loss or duplicate return).
     */
    private void evacuateCargoHolder(Player player, RocketGuiHolder holder) {
        if (holder == null || holder.type() != MenuType.CARGO_LOAD || holder.cargoHandled) {
            return;
        }
        holder.cargoHandled = true;
        Inventory inv = holder.getInventory();
        if (inv == null || player == null) {
            return;
        }
        boolean returnedAny = false;
        for (int slot : CARGO_INPUT_SLOTS) {
            ItemStack st = inv.getItem(slot);
            inv.setItem(slot, null);
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                RocketItemCatalog.giveOrDrop(player, st);
                returnedAny = true;
            }
        }
        if (returnedAny && player.isOnline()) {
            player.sendMessage(Component.text(
                    tr(player,
                            "▸ Items from the cargo airlock were returned to your inventory.",
                            "▸ Предметы из грузового шлюза возвращены в ваш инвентарь."),
                    ChatUi.GOLD
            ));
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // 1. Admin Arsenal Selector (/arsenal)
    // ─────────────────────────────────────────────────────────────────────

    public void openAdminPanel(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.isAdmin(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ The Arsenal Command Panel is restricted to server staff.",
                            "✖ Админ-пульт доступен только персоналу сервера."),
                    ChatUi.CORAL
            ));
            return;
        }

        RocketGuiHolder holder = new RocketGuiHolder(MenuType.ADMIN_PANEL, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Orbital Arsenal", "Ракетный комплекс"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        ImpactMode mode = getAdminMode(player);
        String lmb = tr(player, "LMB", "ЛКМ");
        String rmb = tr(player, "RMB", "ПКМ");
        String blocksUnit = tr(player, " blocks", " бл.");

        // Grid of enabled warheads & spacecraft: row 1 (10..16), row 2 (19..25), row 3 slot 28
        int[] rocketSlots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28};
        int slotIdx = 0;
        for (WarheadClass type : WarheadClass.values()) {
            if (!plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                continue;
            }
            if (slotIdx >= rocketSlots.length) {
                break;
            }
            int slot = rocketSlots[slotIdx++];
            ImpactMode eff = type.effectiveMode(mode);
            List<Component> lore = new ArrayList<>();
            lore.add(ChatUi.loreRail(tr(player, "Class", "Класс"), warheadCat(player, type), ChatUi.SAND));
            if (type.isCrewed()) {
                lore.add(ChatUi.loreRail(
                        tr(player, "Crew", "Экипаж"),
                        tr(player, "1–4 astronauts · stratosphere & Orbit", "1–4 космонавта · стратосфера и Орбита"),
                        ChatUi.MINT
                ));
            } else if (type.isInterceptor()) {
                lore.add(ChatUi.loreRail(
                        tr(player, "ABM Radar", "Радар ПВО"),
                        tr(player, "Intercepts within " + plugin.getAbmDefenseRadius() + " blocks",
                                "Перехват в радиусе " + plugin.getAbmDefenseRadius() + " бл."),
                        ChatUi.MINT
                ));
            } else {
                lore.add(ChatUi.loreRail(
                        tr(player, "Radius", "Радиус"),
                        plugin.getWarheadRadius(type) + blocksUnit,
                        ChatUi.GOLD
                ));
                lore.add(ChatUi.loreRail(
                        tr(player, "Mode", "Режим"),
                        modeName(player, eff),
                        modeColor(eff)
                ));
            }
            lore.add(ChatUi.loreRail(tr(player, "Summary", "Описание"), warheadDesc(player, type), ChatUi.MUTED));
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(lmb, tr(player, "give missile to inventory", "выдать ракету в инвентарь")));
            if (type.isCrewed() || type.isInterceptor()) {
                lore.add(ChatUi.loreSecondaryAction(rmb, tr(player, "give full launch kit with pad", "выдать полный комплект со столом")));
            } else {
                lore.add(ChatUi.loreSecondaryAction(rmb, tr(player, "instant orbital strike (pick target)", "мгновенный удар с неба (выбор цели)")));
            }

            ItemStack icon = PackVisuals.mark(
                    ChatUi.guiButton(
                            warheadIcon(type),
                            Component.text(warheadName(player, type), warheadColor(type)),
                            lore,
                            true
                    ),
                    type.packMarker()
            );
            inv.setItem(slot, icon);
            holder.bindAction(slot, "rocket:" + type.id());
        }

        // Row 3 (slots 29..34): all 12 tactical & orbital items (6 dual LMB/RMB buttons)
        inv.setItem(29, PackVisuals.mark(ChatUi.guiButton(
                Material.LODESTONE,
                Component.text(tr(player, "Launch Pad · Tactical Tablet", "Пусковой комплекс · Пульт"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Launch Pad", "Комплекс"),
                                tr(player, "3×3 platform with retracting service tower", "Площадка 3×3 с отводящейся мачтой"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Tablet", "Пульт"),
                                tr(player, "Remote pad control & /orbit transfer", "Удалённое управление и трансфер /orbit"), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "give Launch Pad", "выдать Пусковой комплекс")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give Tactical Launch Tablet", "выдать Тактический пульт пуска"))
                ),
                true
        ), RocketItemCatalog.MARKER_LAUNCH_PAD));
        holder.bindAction(29, "pad_or_tablet");

        inv.setItem(30, PackVisuals.mark(ChatUi.guiButton(
                Material.SPYGLASS,
                Component.text(tr(player, "Laser Designator · Shards (×4)", "Целеуказатель · Осколки (×4)"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Laser", "Лазер"),
                                tr(player, "Line-of-sight lock up to " + plugin.getDesignatorMaxRange() + " blocks",
                                        "Наведение на дистанции до " + plugin.getDesignatorMaxRange() + " бл."), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Shards", "Осколки"),
                                tr(player, "Crafting & recharge fuel in Astro-Forge", "Ресурс ковки и зарядки в Синтезаторе"), ChatUi.GOLD),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "give Laser Designator", "выдать Лазерный целеуказатель")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give 4 Orbital Meteor Shards", "выдать 4 Осколка метеорита"))
                ),
                true
        ), RocketItemCatalog.MARKER_DESIGNATOR));
        holder.bindAction(30, "designator_or_shard");

        inv.setItem(31, PackVisuals.mark(ChatUi.guiButton(
                Material.BREEZE_ROD,
                Component.text(tr(player, "Gravity Module · Chute Pack", "Грави-модуль · Парашютный ранец"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Gravity Module", "Грави-модуль"),
                                tr(player, plugin.getJetModuleMaxCharges() + " ion thrusts & glide",
                                        plugin.getJetModuleMaxCharges() + " импульсов и планирование"), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Chute Pack", "Ранец"),
                                tr(player, plugin.getChutePackMaxCharges() + " deploys (auto >18 blocks)",
                                        plugin.getChutePackMaxCharges() + " раскрытий (авто >18 бл.)"), ChatUi.GOLD),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "give Ion Gravity Module", "выдать Ионный грави-модуль")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give Astronaut Chute Pack", "выдать Парашютный ранец космонавта"))
                ),
                true
        ), RocketItemCatalog.MARKER_JET_MODULE));
        holder.bindAction(31, "jet_or_chute");

        inv.setItem(32, PackVisuals.mark(ChatUi.guiButton(
                Material.PRISMARINE_SHARD,
                Component.text(tr(player, "Gravity Grapple · Space Nectar", "Грави-гарпун · Нектар «Эдема»"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Grapple", "Гарпун-трос"),
                                tr(player, "Up to " + plugin.getGrappleMaxRange() + " blocks, " + plugin.getGrappleMaxCharges() + " charges",
                                        "До " + plugin.getGrappleMaxRange() + " бл., " + plugin.getGrappleMaxCharges() + " зарядов"), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Nectar (×3)", "Нектар (×3)"),
                                tr(player, "Night Vision, Speed & Slow Falling", "Ночное зрение, Скорость и лёгкость"), ChatUi.GOLD),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "give Gravity Grapple", "выдать Гравитационный гарпун-трос")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give 3 bottles of Space Nectar", "выдать 3 флакона Космического нектара"))
                ),
                true
        ), RocketItemCatalog.MARKER_GRAVITY_GRAPPLE));
        holder.bindAction(32, "grapple_or_nectar");

        inv.setItem(33, PackVisuals.mark(ChatUi.guiButton(
                Material.ECHO_SHARD,
                Component.text(tr(player, "Cargo & Evacuation Beacons", "Маяки доставки и эвакуации"), ChatUi.MINT),
                List.of(
                        ChatUi.loreRail(tr(player, "Cargo Drop", "Доставка"),
                                tr(player, "Calls down a 3D orbital supply pod", "Сброс грузовой 3D-капсулы снабжения"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Evacuation", "Эвакуация"),
                                tr(player, "Emergency rescue pod from Frontier (R ≥ 385)", "Спасательная капсула из Фронтира (R ≥ 385 бл.)"), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "give Orbital Cargo Beacon", "выдать Маяк орбитальной доставки")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give Evacuation Landing Beacon", "выдать Посадочный маяк эвакуации"))
                ),
                true
        ), RocketItemCatalog.MARKER_CARGO_BEACON));
        holder.bindAction(33, "beacons_dual");

        int flareAmt = plugin.getForgeStarFlareBundleAmount();
        inv.setItem(34, PackVisuals.mark(ChatUi.guiButton(
                Material.COMPASS,
                Component.text(tr(player, "Astro Scanner · Star Flares (×" + flareAmt + ")",
                        "Космический сканер · Сигнал (×" + flareAmt + ")"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Scanner", "Сканер"),
                                tr(player, "11 core landmarks & " + formatFrontierExtent(player) + " Frontier bearing",
                                        "11 объектов и пеленг Фронтира " + formatFrontierExtent(player)), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Star Flare", "Сигнал"),
                                tr(player, "Mini rocket blooming a 3D ringed planet", "Мини-ракета с 3D-кольцом Сатурна"), ChatUi.GOLD),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "give Astro Scanner", "выдать Космический сканер")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give Star Signal Flares bundle", "выдать набор Звёздных сигнальных ракет"))
                ),
                true
        ), RocketItemCatalog.MARKER_ASTRO_SCANNER));
        holder.bindAction(34, "scanner_or_flare");

        // Row 4 (slots 37..43): mode/kit, pads, forge/atlas, bridge/observatory, station, rollback, abort/reload
        inv.setItem(37, ChatUi.guiButton(
                modeIcon(mode),
                Component.text(tr(player, "Mode · ", "Режим · ") + modeName(player, mode), modeColor(mode)),
                List.of(
                        ChatUi.loreRail(tr(player, "Summary", "Описание"), modeDesc(player, mode), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Auto-Rollback", "Авто-откат"),
                                tr(player, plugin.getRollbackDelaySeconds() + "s in auto-rollback mode",
                                        plugin.getRollbackDelaySeconds() + " сек. в режиме с авто-откатом"), ChatUi.MUTED),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "cycle impact mode for items & strikes", "переключить режим выдачи и ударов")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "give Astronaut Starter Kit", "выдать Стартовый комплект космонавта"))
                ),
                true
        ));
        holder.bindAction(37, "mode_or_kit");

        int padCount = plugin.getDataStore().getAllPads().size();
        inv.setItem(38, ChatUi.guiButton(
                Material.BEACON,
                Component.text(tr(player, "Active Launch Pads", "Активные столы"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Deployed", "Установлено"),
                                padCount + tr(player, " pads", " шт."), ChatUi.MINT),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open active launch pads list", "открыть список пусковых комплексов"))
                ),
                false
        ));
        holder.bindAction(38, "open_pads");

        int discoveredCount = plugin.getDataStore().getDiscoveredLandmarkCount(player.getUniqueId());
        inv.setItem(39, ChatUi.guiButton(
                Material.SMITHING_TABLE,
                Component.text(tr(player, "Astro-Forge · Orbit Atlas", "Синтезатор · Атлас Орбиты"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Astro-Forge", "Синтезатор"),
                                tr(player, "Craft orbital modules, beacons & recharge", "Ковка модулей, маяков и перезарядка"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Your Atlas", "Ваш Атлас"),
                                discoveredCount + " / " + RocketDataStore.OrbitLandmark.totalCount()
                                        + tr(player, " landmarks", " объектов"), ChatUi.MINT),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open Orbital Astro-Forge", "открыть Орбитальный синтезатор")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "open Orbit Explorer Atlas", "открыть Атлас Орбиты"))
                ),
                false
        ));
        holder.bindAction(39, "forge_or_atlas");

        inv.setItem(40, ChatUi.guiButton(
                Material.ENCHANTING_TABLE,
                Component.text(tr(player, "Mission Bridge · Observatory", "Пульт ЦУП · Обсерватория"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Bridge", "Мостик ЦУП"),
                                tr(player, "Telemetry, Orbital Salute & cargo airlock", "Сводка полётов, салют и грузовой шлюз"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Observatory", "Обсерватория"),
                                tr(player, "Mirror Telescope & orbital meteor shower", "Телескоп «Зеркало» и орбитальный звездопад"), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open Mission Control Bridge", "открыть пульт командного мостика ЦУП")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "open Mirror Observatory", "открыть Обсерваторию «Зеркало»"))
                ),
                false
        ));
        holder.bindAction(40, "bridge_or_observatory");

        inv.setItem(41, ChatUi.guiButton(
                Material.END_PORTAL_FRAME,
                Component.text(tr(player, "Orbital Station · " + plugin.getStationName(),
                        "Орбитальная станция «" + plugin.getStationName() + "»"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "World", "Мир"), plugin.getOrbitWorldName(), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Frontier", "Фронтир"),
                                tr(player, formatFrontierExtent(player) + " · Station hub & 5 space belts",
                                        formatFrontierExtent(player) + " · Ядро станции и 5 поясов космоса"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "teleport to Orbital Station", "телепортироваться на станцию")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "rebuild orbital sector hub", "перестроить орбитальный сектор"))
                ),
                true
        ));
        holder.bindAction(41, "space_station");

        int activeSnapshots = plugin.getDataStore().getActiveSnapshotCount();
        inv.setItem(42, ChatUi.guiButton(
                Material.CLOCK,
                Component.text(tr(player, "Crater Rollback", "Откат кратеров"), ChatUi.AMBER),
                List.of(
                        ChatUi.loreRail(tr(player, "Active Snapshots", "Активных снимков"),
                                activeSnapshots + " / " + RocketDataStore.MAX_SNAPSHOTS, ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "rollback latest crater", "откатить последний кратер")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "rollback all active craters", "откатить все активные кратеры"))
                ),
                activeSnapshots > 0
        ));
        holder.bindAction(42, "undo_snapshots");

        int activeFlights = plugin.getFlightEngine().getActiveFlightCount();
        inv.setItem(43, ChatUi.guiButton(
                Material.REDSTONE_BLOCK,
                Component.text(tr(player, "Abort Launches · Reload Config", "Отмена пусков · Конфиг"), ChatUi.CORAL),
                List.of(
                        ChatUi.loreRail(tr(player, "In Flight", "В воздухе"),
                                activeFlights + " / " + plugin.getMaxActiveRockets(), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Config", "Файл"), "plugins/OrbitalArsenal/config.yml", ChatUi.MUTED),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "abort all countdowns & active flights", "прервать все отсчёты и активные полёты")),
                        ChatUi.loreSecondaryAction(rmb, tr(player, "reload configuration without restart", "перезагрузить конфигурацию без рестарта"))
                ),
                activeFlights > 0
        ));
        holder.bindAction(43, "abort_or_reload");

        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 2. Launch Pad Control Panel (PAD_MENU) — including ABM Dome
    // ─────────────────────────────────────────────────────────────────────

    public void openPadMenu(Player player, String padId) {
        if (player == null || !player.isOnline() || padId == null) {
            return;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ That launch pad no longer exists.",
                            "✖ Указанный пусковой комплекс больше не существует."),
                    ChatUi.CORAL
            ));
            return;
        }

        boolean isAdmin = plugin.isAdmin(player);
        boolean canManage = canManagePad(player, pad);
        boolean countdownActive = plugin.getLaunchPadManager().isCountdownActive(padId);
        WarheadClass loaded = pad.loadedRocket();
        String lmb = tr(player, "LMB", "ЛКМ");
        String rmb = tr(player, "RMB", "ПКМ");
        String blocksUnit = tr(player, " blocks", " бл.");

        RocketGuiHolder holder = new RocketGuiHolder(MenuType.PAD_MENU, padId, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Launch Pad Control", "Пусковой стол"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        // Slot 11: Load / change missile
        inv.setItem(11, ChatUi.guiButton(
                Material.HOPPER,
                Component.text(loaded == null
                        ? tr(player, "Load Missile", "Зарядить ракету")
                        : tr(player, "Change Missile", "Сменить ракету"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Pad ID", "Стол"), pad.id(), ChatUi.MUTED),
                        ChatUi.loreRail(tr(player, "Owner", "Владелец"), pad.ownerName(), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Location", "Координаты"), pad.coordsSummary(), ChatUi.SAND),
                        Component.empty(),
                        canManage
                                ? ChatUi.loreAction(lmb, isAdmin
                                        ? tr(player, "pick any enabled warhead class", "выбрать любой доступный класс ракет")
                                        : tr(player, "select a missile from your inventory", "выбрать ракету из инвентаря"))
                                : ChatUi.loreRail(tr(player, "Access", "Доступ"),
                                        tr(player, "Owner or server staff only", "Только владелец стола или персонал"), ChatUi.MUTED)
                ),
                loaded == null
        ));
        holder.bindAction(11, "open_load");

        // Slot 13: Currently loaded missile
        if (loaded != null) {
            List<Component> missileLore = new ArrayList<>();
            missileLore.add(ChatUi.loreRail(tr(player, "Class", "Класс"), warheadCat(player, loaded), ChatUi.SAND));
            missileLore.add(ChatUi.loreRail(
                    tr(player, "Model Height", "Высота модели"),
                    String.format(Locale.US, "%.1f", loaded.heightBlocks()) + blocksUnit,
                    ChatUi.SAND
            ));
            if (loaded.isCrewed()) {
                missileLore.add(ChatUi.loreRail(
                        tr(player, "Destination", "Назначение"),
                        tr(player, "Orbital Station " + plugin.getStationName(),
                                "Орбитальная станция «" + plugin.getStationName() + "»"),
                        ChatUi.CYAN
                ));
            } else if (loaded.isInterceptor()) {
                missileLore.add(ChatUi.loreRail(
                        tr(player, "ABM Radar", "Радар ПВО"),
                        pad.autoDefense()
                                ? tr(player, "Auto-intercept enabled", "Автоперехват включён")
                                : tr(player, "Manual launch only", "Ручной режим"),
                        pad.autoDefense() ? ChatUi.MINT : ChatUi.GOLD
                ));
            } else {
                ImpactMode eff = loaded.effectiveMode(pad.impactMode());
                missileLore.add(ChatUi.loreRail(tr(player, "Mode", "Режим"), modeName(player, eff), modeColor(eff)));
                missileLore.add(ChatUi.loreRail(
                        tr(player, "Blast Radius", "Радиус зоны"),
                        plugin.getWarheadRadius(loaded) + blocksUnit,
                        ChatUi.GOLD
                ));
            }
            if (canManage) {
                missileLore.add(Component.empty());
                missileLore.add(ChatUi.loreSecondaryAction(rmb, tr(player, "unload launch pad", "разрядить пусковой стол")));
            }
            inv.setItem(13, PackVisuals.mark(ChatUi.guiButton(
                    warheadIcon(loaded),
                    Component.text(warheadName(player, loaded), warheadColor(loaded)),
                    missileLore,
                    true
            ), loaded.packMarker()));
            holder.bindAction(13, "loaded_missile");
        } else {
            inv.setItem(13, ChatUi.guiButton(
                    Material.GRAY_CONCRETE,
                    Component.text(tr(player, "No Missile Loaded", "Ракета не установлена"), ChatUi.MUTED),
                    List.of(
                            ChatUi.loreRail(tr(player, "Status", "Статус"),
                                    tr(player, "Awaiting warhead or spacecraft", "Ожидает зарядки боеголовки или корабля"), ChatUi.SAND),
                            Component.empty(),
                            ChatUi.loreAction(tr(player, "Tip", "Совет"),
                                    tr(player, "right-click pad with a missile or load on the left",
                                            "нажмите ПКМ ракетой по столу или выберите слева"))
                    ),
                    false
            ));
        }

        // Slot 15: Spacecraft crew or missile rider
        if (loaded != null && loaded.isCrewed()) {
            List<Player> crew = plugin.getLaunchPadManager().getPadCrew(padId);
            int crewSize = crew != null ? crew.size() : 0;
            List<Component> crewLore = new ArrayList<>();
            crewLore.add(ChatUi.loreRail(tr(player, "Seats Filled", "Мест занято"), crewSize + " / 4", crewSize > 0 ? ChatUi.MINT : ChatUi.GOLD));
            if (crew != null && !crew.isEmpty()) {
                String names = crew.stream().map(Player::getName).reduce((a, b) -> a + ", " + b).orElse("");
                crewLore.add(ChatUi.loreRail(tr(player, "Aboard", "На борту"), names, ChatUi.CYAN));
            }
            crewLore.add(Component.empty());
            crewLore.add(ChatUi.loreAction(lmb, tr(player, "board or exit spacecraft cabin", "занять или покинуть кресло в кабине")));
            inv.setItem(15, ChatUi.guiButton(
                    Material.MINECART,
                    Component.text(tr(player, "Spacecraft Crew", "Экипаж корабля"), ChatUi.CYAN),
                    crewLore,
                    crewSize > 0
            ));
            holder.bindAction(15, "toggle_ride");
        } else if (loaded != null && loaded.isInterceptor()) {
            inv.setItem(15, ChatUi.guiButton(
                    Material.DAYLIGHT_DETECTOR,
                    Component.text(tr(player, "Autonomous Seeker", "Автоматическая ГСН"), ChatUi.MINT),
                    List.of(
                            ChatUi.loreRail(tr(player, "Type", "Тип"),
                                    tr(player, "Unmanned hypersonic ABM interceptor", "Беспилотный скоростной перехватчик"), ChatUi.SAND),
                            ChatUi.loreRail(tr(player, "Dome Zone", "Зона ПВО"),
                                    tr(player, plugin.getAbmDefenseRadius() + " blocks around pad",
                                            plugin.getAbmDefenseRadius() + " блоков вокруг комплекса"), ChatUi.CYAN)
                    ),
                    true
            ));
        } else if (loaded != null) {
            Player rider = plugin.getLaunchPadManager().getPadRider(padId);
            List<Component> riderLore = new ArrayList<>();
            riderLore.add(ChatUi.loreRail(
                    tr(player, "Rider", "Всадник"),
                    rider != null ? rider.getName() : tr(player, "Seat open", "Место свободно"),
                    rider != null ? ChatUi.MINT : ChatUi.SAND
            ));
            riderLore.add(ChatUi.loreRail(
                    tr(player, "Eject", "Катапульта"),
                    tr(player, "Press Shift mid-flight to deploy 3D parachute", "Shift в полёте раскроет 3D-парашют"),
                    ChatUi.CYAN
            ));
            riderLore.add(Component.empty());
            riderLore.add(ChatUi.loreAction(lmb, tr(player, "mount or dismount missile", "оседлать ракету или слезть")));
            inv.setItem(15, ChatUi.guiButton(
                    Material.SADDLE,
                    Component.text(tr(player, "Ride Missile", "Полёт верхом на ракете"), ChatUi.AMBER),
                    riderLore,
                    rider != null
            ));
            holder.bindAction(15, "toggle_ride");
        } else {
            inv.setItem(15, ChatUi.guiButton(
                    Material.SADDLE,
                    Component.text(tr(player, "Boarding Unavailable", "Посадка недоступна"), ChatUi.MUTED),
                    List.of(ChatUi.loreRail(
                            tr(player, "Requirement", "Условие"),
                            tr(player, "Load a missile or spacecraft first", "Сначала зарядите ракету или корабль"),
                            ChatUi.SAND
                    )),
                    false
            ));
        }

        // Row 2: Targeting / Orbital course / ABM Dome auto-defense
        if (loaded != null && loaded.isCrewed()) {
            inv.setItem(22, ChatUi.guiButton(
                    Material.ENDER_PEARL,
                    Component.text(tr(player, "Course · Orbital Station", "Курс · Орбитальная станция"), ChatUi.CYAN),
                    List.of(
                            ChatUi.loreRail(tr(player, "Destination", "Назначение"),
                                    tr(player, plugin.getStationName() + " Docking Airlock",
                                            "Стыковочный шлюз «" + plugin.getStationName() + "»"), ChatUi.MINT),
                            ChatUi.loreRail(tr(player, "Trajectory", "Траектория"),
                                    tr(player, "Vertical orbital ascent with 2-stage separation",
                                            "Вертикальный вывод с отстрелом 2 ступеней"), ChatUi.SAND)
                    ),
                    true
            ));
        } else if (loaded != null && loaded.isInterceptor()) {
            boolean armed = pad.autoDefense();
            List<Component> abmLore = new ArrayList<>();
            abmLore.add(ChatUi.loreRail(
                    tr(player, "Radar Status", "Статус радара"),
                    armed
                            ? tr(player, "Active (combat standby)", "Включён (боевое дежурство)")
                            : tr(player, "Offline (manual launch only)", "Выключен (только ручной пуск)"),
                    armed ? ChatUi.MINT : ChatUi.CORAL
            ));
            abmLore.add(ChatUi.loreRail(
                    tr(player, "Dome Radius", "Радиус купола"),
                    plugin.getAbmDefenseRadius() + blocksUnit,
                    ChatUi.CYAN
            ));
            abmLore.add(ChatUi.loreRail(
                    tr(player, "Function", "Действие"),
                    tr(player, "Automatically shoots down incoming strike missiles",
                            "Автоматически сбивает ударные ракеты в небе"),
                    ChatUi.SAND
            ));
            if (canManage) {
                abmLore.add(Component.empty());
                abmLore.add(ChatUi.loreAction(lmb, armed
                        ? tr(player, "disable auto-intercept", "выключить автоперехват")
                        : tr(player, "enable auto-intercept", "включить автоперехват")));
            }
            inv.setItem(22, ChatUi.guiButton(
                    armed ? Material.SCULK_SENSOR : Material.CALIBRATED_SCULK_SENSOR,
                    Component.text(
                            tr(player, "ABM Dome · Auto-Intercept [", "Режим ПВО · Автоперехват [")
                                    + (armed ? tr(player, "ON", "Вкл") : tr(player, "OFF", "Выкл")) + "]",
                            armed ? ChatUi.MINT : ChatUi.GOLD
                    ),
                    abmLore,
                    armed
            ));
            holder.bindAction(22, "toggle_abm");
        } else {
            inv.setItem(20, ChatUi.guiButton(
                    Material.PLAYER_HEAD,
                    Component.text(tr(player, "Target · Online Player", "Цель · Онлайн-игрок"), ChatUi.GOLD),
                    List.of(
                            ChatUi.loreRail(tr(player, "Guidance", "Наведение"),
                                    tr(player, "Lock onto a player in this world", "Захват игрока в мире комплекса"), ChatUi.SAND),
                            Component.empty(),
                            canManage
                                    ? ChatUi.loreAction(lmb, tr(player, "open player target list", "открыть список игроков"))
                                    : ChatUi.loreRail(tr(player, "Access", "Доступ"),
                                            tr(player, "Pad owner only", "Только владелец стола"), ChatUi.MUTED)
                    ),
                    false
            ));
            holder.bindAction(20, "target_player");

            inv.setItem(22, ChatUi.guiButton(
                    Material.FILLED_MAP,
                    Component.text(tr(player, "Target · X & Z Coordinates", "Цель · Координаты X и Z"), ChatUi.CYAN),
                    List.of(
                            ChatUi.loreRail(tr(player, "Input", "Ввод"),
                                    supportsDialogs(player)
                                            ? tr(player, "Native coordinate dialog", "Нативный диалог координат")
                                            : tr(player, "Guided chat coordinate entry", "Удобный ввод координат в чат"),
                                    ChatUi.SAND),
                            ChatUi.loreRail(tr(player, "Target World", "Мир цели"), pad.worldName(), ChatUi.MUTED),
                            Component.empty(),
                            canManage
                                    ? ChatUi.loreAction(lmb, tr(player, "enter exact X and Z coordinates", "ввести точные координаты X и Z"))
                                    : ChatUi.loreRail(tr(player, "Access", "Доступ"),
                                            tr(player, "Pad owner only", "Только владелец стола"), ChatUi.MUTED)
                    ),
                    false
            ));
            holder.bindAction(22, "target_coords");

            String targetText;
            if (!pad.hasTarget()) {
                targetText = tr(player, "No target locked", "Цель не задана");
            } else if (pad.targetLabel() != null && !pad.targetLabel().isBlank()) {
                targetText = pad.targetLabel();
            } else if (!isAdmin && pad.targetPlayerUuid() != null) {
                targetText = tr(player, "Locked player beacon", "Захваченный игрок");
            } else {
                targetText = String.format(Locale.US, "X: %.0f, Z: %.0f", pad.targetX(), pad.targetZ());
            }
            List<Component> aimLore = new ArrayList<>();
            aimLore.add(ChatUi.loreRail(tr(player, "Current Target", "Текущая цель"), targetText, pad.hasTarget() ? ChatUi.MINT : ChatUi.CORAL));
            if (pad.hasTarget() && (isAdmin || pad.targetPlayerUuid() == null)) {
                double dist = Math.hypot(pad.targetX() - pad.blockX(), pad.targetZ() - pad.blockZ());
                aimLore.add(ChatUi.loreRail(
                        tr(player, "Distance", "Дистанция"),
                        String.format(Locale.US, "%.0f", dist) + blocksUnit,
                        ChatUi.GOLD
                ));
            }
            aimLore.add(ChatUi.loreRail(
                    tr(player, "Laser", "Лазер"),
                    tr(player, "Can also lock via Laser Designator", "Можно навести через Лазерный целеуказатель"),
                    ChatUi.MUTED
            ));
            inv.setItem(24, PackVisuals.mark(ChatUi.guiButton(
                    Material.SPYGLASS,
                    Component.text(tr(player, "Target Telemetry", "Телеметрия цели"), ChatUi.GOLD),
                    aimLore,
                    pad.hasTarget()
            ), RocketItemCatalog.MARKER_DESIGNATOR));
        }

        // Row 3: Impact Mode (29), Launch Button (31), Pack Up Pad (33)
        ImpactMode displayMode = loaded != null ? loaded.effectiveMode(pad.impactMode()) : pad.impactMode();
        List<Component> modeLore = new ArrayList<>();
        modeLore.add(ChatUi.loreRail(tr(player, "Active Mode", "Текущий режим"), modeName(player, displayMode), modeColor(displayMode)));
        modeLore.add(ChatUi.loreRail(tr(player, "Summary", "Описание"), modeDesc(player, displayMode), ChatUi.SAND));
        if (isAdmin && (loaded == null || !loaded.isAlwaysSafe())) {
            modeLore.add(Component.empty());
            modeLore.add(ChatUi.loreAction(lmb, tr(player, "cycle environmental impact mode", "переключить режим воздействия")));
        } else {
            modeLore.add(ChatUi.loreRail(
                    tr(player, "Access", "Доступ"),
                    tr(player, "Mode locked by warhead specifications", "Режим задан характеристиками ракеты"),
                    ChatUi.MUTED
            ));
        }
        inv.setItem(29, ChatUi.guiButton(
                modeIcon(displayMode),
                Component.text(tr(player, "Mode · ", "Режим · ") + modeName(player, displayMode), modeColor(displayMode)),
                modeLore,
                false
        ));
        if (isAdmin) {
            holder.bindAction(29, "cycle_pad_mode");
        }

        boolean ready = loaded != null && !countdownActive && (loaded.isCrewed() || loaded.isInterceptor() || pad.hasTarget());
        Material launchMat = countdownActive ? Material.GOLD_BLOCK : (ready ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK);
        String launchTitle = countdownActive
                ? tr(player, "Countdown In Progress", "Идёт предстартовый отсчёт")
                : (loaded != null && loaded.isInterceptor()
                        ? tr(player, "Manual Interceptor Launch", "Ручной пуск перехватчика")
                        : (ready ? tr(player, "Launch Missile", "Запуск ракеты") : tr(player, "Pad Not Ready", "Комплекс не готов к пуску")));
        List<Component> launchLore = new ArrayList<>();
        launchLore.add(ChatUi.loreRail(
                tr(player, "Warhead", "Боеголовка"),
                loaded != null ? warheadShort(player, loaded) : tr(player, "Not loaded", "Не заряжена"),
                loaded != null ? ChatUi.MINT : ChatUi.CORAL
        ));
        if (loaded != null && loaded.isCrewed()) {
            List<Player> crew = plugin.getLaunchPadManager().getPadCrew(padId);
            int c = crew != null ? crew.size() : 0;
            launchLore.add(ChatUi.loreRail(
                    tr(player, "Crew", "Экипаж"),
                    c + tr(player, " / 4 astronauts", " / 4 космонавтов"),
                    c > 0 ? ChatUi.MINT : ChatUi.GOLD
            ));
        } else if (loaded != null && loaded.isInterceptor()) {
            launchLore.add(ChatUi.loreRail(
                    tr(player, "ABM Lock", "Наведение ПВО"),
                    tr(player, "Intercepts nearest incoming strike missile", "Перехват ближайшей ударной ракеты в небе"),
                    ChatUi.CYAN
            ));
        } else {
            launchLore.add(ChatUi.loreRail(
                    tr(player, "Targeting", "Наведение"),
                    pad.hasTarget() ? tr(player, "Target locked", "Цель захвачена") : tr(player, "Target required", "Необходимо указать цель"),
                    pad.hasTarget() ? ChatUi.MINT : ChatUi.CORAL
            ));
        }
        launchLore.add(Component.empty());
        if (countdownActive) {
            launchLore.add(ChatUi.loreRail(
                    tr(player, "Status", "Статус"),
                    tr(player, "Clear the blast trench — engines spooling up", "Отойдите от газоотвода — двигатели прогреваются"),
                    ChatUi.GOLD
            ));
        } else if (ready) {
            launchLore.add(ChatUi.loreAction(lmb, loaded.isInterceptor()
                    ? tr(player, "fire ABM interceptor at aerial threat", "выпустить перехватчик по воздушной цели")
                    : tr(player, "initiate countdown and liftoff", "начать предстартовый отсчёт и пуск")));
        } else {
            launchLore.add(ChatUi.loreRail(
                    tr(player, "Action", "Действие"),
                    tr(player, "Load a missile and lock a target first", "Зарядите ракету и задайте точку удара"),
                    ChatUi.MUTED
            ));
        }
        inv.setItem(31, ChatUi.guiButton(
                launchMat,
                Component.text(launchTitle, countdownActive ? ChatUi.GOLD : (ready ? ChatUi.MINT : ChatUi.CORAL)),
                launchLore,
                ready
        ));
        holder.bindAction(31, "launch");

        if (canManage && !countdownActive) {
            inv.setItem(33, ChatUi.guiButton(
                    Material.PISTON,
                    Component.text(tr(player, "Dismantle Launch Pad", "Свернуть пусковой стол"), ChatUi.CORAL),
                    List.of(
                            ChatUi.loreRail(tr(player, "Notice", "Внимание"),
                                    tr(player, "Pad will be packed back into an item", "Стол будет демонтирован с площадки"), ChatUi.SAND),
                            Component.empty(),
                            ChatUi.loreAction(lmb, tr(player, "dismantle launch pad", "демонтировать комплекс"))
                    ),
                    false
            ));
            holder.bindAction(33, "pickup_pad");
        }

        if (isAdmin) {
            placeBackButton(player, inv, holder, "back:admin");
        }
        placeOrbitTransferButton(inv, holder, player);
        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 3. Missile Loader Menu (MISSILE_LOAD)
    // ─────────────────────────────────────────────────────────────────────

    private void openMissileLoadMenu(Player player, String padId) {
        if (player == null || !player.isOnline()) {
            return;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(tr(player, "✖ Launch pad not found.", "✖ Пусковой стол не найден."), ChatUi.CORAL));
            return;
        }
        if (!canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can load this launch pad.",
                            "✖ Заряжать этот пусковой стол может только его владелец или администратор."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        boolean isAdmin = plugin.isAdmin(player);
        String lmb = tr(player, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(MenuType.MISSILE_LOAD, padId, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Load Launch Pad", "Зарядка пускового стола"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        if (isAdmin) {
            ImpactMode mode = getAdminMode(player);
            int[] adminSlots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 31};
            int slotIdx = 0;
            for (WarheadClass type : WarheadClass.values()) {
                if (!plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                    continue;
                }
                if (slotIdx >= adminSlots.length) {
                    break;
                }
                ImpactMode eff = type.effectiveMode(mode);
                int slot = adminSlots[slotIdx++];
                ItemStack icon = PackVisuals.mark(ChatUi.guiButton(
                        warheadIcon(type),
                        Component.text(warheadName(player, type), warheadColor(type)),
                        List.of(
                                ChatUi.loreRail(tr(player, "Class", "Класс"), warheadCat(player, type), ChatUi.SAND),
                                ChatUi.loreRail(tr(player, "Mode", "Режим"), modeName(player, eff), modeColor(eff)),
                                ChatUi.loreRail(tr(player, "Summary", "Описание"), warheadDesc(player, type), ChatUi.MUTED),
                                Component.empty(),
                                ChatUi.loreAction(lmb, tr(player, "mount missile on launch pad", "установить ракету на стол"))
                        ),
                        true
                ), type.packMarker());
                inv.setItem(slot, icon);
                holder.bindAction(slot, "load_admin:" + type.id());
            }
        } else {
            RocketItemCatalog catalog = plugin.getItemCatalog();
            int idx = 0;
            ItemStack[] contents = player.getInventory().getContents();
            for (int invSlot = 0; invSlot < contents.length && idx < CONTENT_SLOTS.length; invSlot++) {
                ItemStack st = contents[invSlot];
                if (!catalog.isMissile(st)) {
                    continue;
                }
                WarheadClass type = catalog.getRocketType(st);
                if (type == null || !plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                    continue;
                }
                ImpactMode eff = type.effectiveMode(catalog.getImpactMode(st));
                int guiSlot = CONTENT_SLOTS[idx++];
                ItemStack icon = PackVisuals.mark(ChatUi.guiButton(
                        warheadIcon(type),
                        Component.text(warheadName(player, type), warheadColor(type)),
                        List.of(
                                ChatUi.loreRail(tr(player, "Class", "Класс"), warheadCat(player, type), ChatUi.SAND),
                                ChatUi.loreRail(tr(player, "Mode", "Режим"), modeName(player, eff), modeColor(eff)),
                                ChatUi.loreRail(tr(player, "Inventory Slot", "Слот инвентаря"), "#" + (invSlot + 1), ChatUi.MUTED),
                                Component.empty(),
                                ChatUi.loreAction(lmb, tr(player, "load this missile onto pad", "зарядить эту ракету на стол"))
                        ),
                        true
                ), type.packMarker());
                inv.setItem(guiSlot, icon);
                holder.bindAction(guiSlot, "load_inv:" + invSlot);
            }
            if (idx == 0) {
                inv.setItem(22, ChatUi.guiButton(
                        Material.BARRIER,
                        Component.text(tr(player, "No Missiles In Inventory", "В инвентаре нет ракет"), ChatUi.CORAL),
                        List.of(ChatUi.loreRail(
                                tr(player, "Hint", "Подсказка"),
                                tr(player, "Carry a missile in your inventory and reopen this menu",
                                        "Возьмите ракету в инвентарь и откройте меню снова"),
                                ChatUi.SAND
                        )),
                        false
                ));
            }
        }

        placeBackButton(player, inv, holder, "back:pad:" + padId);
        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 4. Astro-Forge Orbital Synthesizer — openAstroForgeMenu
    // ─────────────────────────────────────────────────────────────────────

    public void openAstroForgeMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean isAdmin = plugin.isAdmin(player);
        if (!isAdmin && !plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ The Astro-Forge is located on the lower deck of " + plugin.getStationName() + " Station.",
                            "✖ Орбитальный синтезатор расположен на нижней палубе станции «" + plugin.getStationName() + "»."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        if (!isAdmin && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Synthesizing orbital modules is disabled in Creative mode.",
                            "✖ Ковка космических модулей недоступна в творческом режиме."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        String lmb = tr(player, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(MenuType.ASTRO_FORGE, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Orbital Astro-Forge", "Орбитальный синтезатор"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        RocketItemCatalog cat = plugin.getItemCatalog();
        int shards = cat.countMeteorShards(player);

        // Slot 13: Meteor shard balance
        inv.setItem(13, PackVisuals.mark(ChatUi.guiButton(
                Material.AMETHYST_SHARD,
                Component.text(tr(player, "Your Meteor Shards · " + shards, "Ваши осколки · " + shards + " шт."), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Source", "Источник"),
                                tr(player, "Asteroid belt clusters & Great Crystal Geode", "Друзы пояса астероидов и Кристальная жеода"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Synthesized", "Синтез"),
                                tr(player, "Modules crafted: ", "Создано вами модулей: ")
                                        + plugin.getDataStore().getPlayerStats(player.getUniqueId()).gadgetsCrafted(), ChatUi.GOLD)
                ),
                shards > 0
        ), RocketItemCatalog.MARKER_METEOR_SHARD));

        int costJet = plugin.getForgeCostJetModule();
        inv.setItem(19, PackVisuals.mark(ChatUi.guiButton(
                Material.BREEZE_ROD,
                Component.text(tr(player, "Ion Gravity Module", "Ионный грави-модуль"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costJet), shards >= costJet ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Charges", "Заряды"), plugin.getJetModuleMaxCharges() + " / " + plugin.getJetModuleMaxCharges(), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Effect", "Действие"),
                                tr(player, "Ion burst thrust and 6s smooth glide", "Ионный рывок и 6 сек. плавного планирования"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Gravity Module", "синтезировать грави-модуль"))
                ),
                shards >= costJet
        ), RocketItemCatalog.MARKER_JET_MODULE));
        holder.bindAction(19, "forge:jet");

        int costChute = plugin.getForgeCostChutePack();
        inv.setItem(21, PackVisuals.mark(ChatUi.guiButton(
                Material.PHANTOM_MEMBRANE,
                Component.text(tr(player, "Astronaut Chute Pack", "Парашютный ранец космонавта"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costChute), shards >= costChute ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Charges", "Заряды"), plugin.getChutePackMaxCharges() + " / " + plugin.getChutePackMaxCharges(), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Effect", "Действие"),
                                tr(player, "Manual & automatic 3D canopy during high falls", "Ручной и автоматический 3D-купол при падении"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Chute Pack", "синтезировать парашютный ранец"))
                ),
                shards >= costChute
        ), RocketItemCatalog.MARKER_CHUTE_PACK));
        holder.bindAction(21, "forge:chute");

        int costGrapple = plugin.getForgeCostGrapple();
        inv.setItem(23, PackVisuals.mark(ChatUi.guiButton(
                Material.PRISMARINE_SHARD,
                Component.text(tr(player, "Gravity Grapple Tether", "Гравитационный гарпун-трос"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costGrapple), shards >= costGrapple ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Charges", "Заряды"), plugin.getGrappleMaxCharges() + " / " + plugin.getGrappleMaxCharges(), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Range", "Дальность"),
                                tr(player, "Up to " + plugin.getGrappleMaxRange() + " blocks (zero fall damage)",
                                        "До " + plugin.getGrappleMaxRange() + " бл. (притяжение без урона)"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Gravity Grapple", "синтезировать гравитационный гарпун-трос"))
                ),
                shards >= costGrapple
        ), RocketItemCatalog.MARKER_GRAVITY_GRAPPLE));
        holder.bindAction(23, "forge:grapple");

        int costBeacon = plugin.getForgeCostCargoBeacon();
        inv.setItem(25, PackVisuals.mark(ChatUi.guiButton(
                Material.ECHO_SHARD,
                Component.text(tr(player, "Orbital Cargo Beacon", "Маяк орбитальной доставки"), ChatUi.MINT),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costBeacon), shards >= costBeacon ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Effect", "Действие"),
                                tr(player, "Summons a 3D orbital supply drop pod", "Вызов грузовой 3D-капсулы с припасами"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Cargo Beacon", "синтезировать маяк доставки"))
                ),
                shards >= costBeacon
        ), RocketItemCatalog.MARKER_CARGO_BEACON));
        holder.bindAction(25, "forge:beacon");

        int costEvac = plugin.getForgeCostEvacBeacon();
        inv.setItem(28, PackVisuals.mark(ChatUi.guiButton(
                Material.SOUL_LANTERN,
                Component.text(tr(player, "Evacuation Landing Beacon", "Посадочный маяк эвакуации"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costEvac), shards >= costEvac ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Deploy Zone", "Зона вызова"),
                                tr(player, "Open Space Frontier (R ≥ 385 blocks)", "Открытый Фронтир Орбиты (R ≥ 385 бл.)"), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Effect", "Действие"),
                                tr(player, "Free rescue drop pod return to surface", "Бесплатная спускаемая капсула на Землю"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Evacuation Beacon", "синтезировать маяк эвакуации"))
                ),
                shards >= costEvac
        ), RocketItemCatalog.MARKER_EVAC_BEACON));
        holder.bindAction(28, "forge:evac");

        int costFlare = plugin.getForgeCostStarFlare();
        int flareAmt = plugin.getForgeStarFlareBundleAmount();
        inv.setItem(30, PackVisuals.mark(ChatUi.guiButton(
                Material.BLAZE_ROD,
                Component.text(tr(player, "Star Signal Flares (×" + flareAmt + ")", "Звёздная сигнальная ракета (×" + flareAmt + ")"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costFlare), shards >= costFlare ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Effect", "Действие"),
                                tr(player, "Hand-launched 3D ringed planet sky flare", "Ручной запуск 3D-кольца Сатурна в небо"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Star Flare bundle", "синтезировать набор ракет"))
                ),
                shards >= costFlare
        ), RocketItemCatalog.MARKER_STAR_FLARE));
        holder.bindAction(30, "forge:flare");

        int costScanner = plugin.getForgeCostAstroScanner();
        inv.setItem(32, PackVisuals.mark(ChatUi.guiButton(
                Material.COMPASS,
                Component.text(tr(player, "Astro Scanner", "Космический сканер"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costScanner), shards >= costScanner ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Free Copy", "Бесплатно"),
                                tr(player, "Also claimable at the Station Atlas terminal", "Также выдаётся на терминале Атласа станции"), ChatUi.MUTED),
                        ChatUi.loreRail(tr(player, "Effect", "Действие"),
                                tr(player, "11 core landmarks & analog Frontier bearing", "11 ориентиров ядра и аналоговый пеленгатор"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "synthesize Astro Scanner", "синтезировать Космический сканер"))
                ),
                shards >= costScanner
        ), RocketItemCatalog.MARKER_ASTRO_SCANNER));
        holder.bindAction(32, "forge:scanner");

        int costRecharge = plugin.getForgeCostRecharge();
        inv.setItem(34, ChatUi.guiButton(
                Material.RESPAWN_ANCHOR,
                Component.text(tr(player, "Recharge Cosmic Module", "Перезарядка космического модуля"), ChatUi.MINT),
                List.of(
                        ChatUi.loreRail(tr(player, "Cost", "Стоимость"), formatShardCost(player, costRecharge), shards >= costRecharge ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Supports", "Подходит"),
                                tr(player, "Gravity Module, Chute Pack, or Gravity Grapple", "Грави-модуль, Парашютный ранец или Грави-гарпун"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "refill first depleted module to 100%", "восполнить до максимума первый неполный модуль"))
                ),
                shards >= costRecharge
        ));
        holder.bindAction(34, "forge:recharge");

        int atlasCount = plugin.getDataStore().getDiscoveredLandmarkCount(player.getUniqueId());
        int atlasTotal = RocketDataStore.OrbitLandmark.totalCount();
        inv.setItem(40, ChatUi.guiButton(
                Material.FILLED_MAP,
                Component.text(tr(player, "Orbit Atlas · ", "Атлас Орбиты · ") + atlasCount + "/" + atlasTotal, ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Discovered", "Открыто"),
                                atlasCount + tr(player, " of ", " из ") + atlasTotal + tr(player, " landmarks", " объектов"), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Reward " + atlasTotal + "/" + atlasTotal, "Награда " + atlasTotal + "/" + atlasTotal),
                                tr(player, "Gravity Grapple, 4 shards & 3 Star Flares", "Грави-гарпун, 4 осколка и 3 ракеты"), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open Orbit Explorer Atlas", "открыть Атлас исследователя Орбиты"))
                ),
                atlasCount >= atlasTotal
        ));
        holder.bindAction(40, "forge:atlas");

        if (isAdmin) {
            placeBackButton(player, inv, holder, "back:admin");
        }
        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 5. Cargo Airlock "Orbit -> Surface" — openCargoPodSendMenu (0 loss / 0 dupe)
    // ─────────────────────────────────────────────────────────────────────

    public void openCargoPodSendMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ The Cargo Airlock is only accessible aboard " + plugin.getStationName() + " Station.",
                            "✖ Грузовой шлюз доступен только на борту Орбитальной станции."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        if (plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Dispatching orbital cargo is disabled in Creative mode.",
                            "✖ Отправка грузов на Землю недоступна в творческом режиме."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        boolean isAdmin = plugin.isAdmin(player);
        String lmb = tr(player, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(MenuType.CARGO_RECIPIENT, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Cargo Airlock · Recipient", "Грузовой шлюз · Получатель"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        List<Player> recipients = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (!isAdmin && isVanished(target)) {
                continue;
            }
            if (!isEligibleCargoRecipient(target)) {
                continue;
            }
            recipients.add(target);
        }
        recipients.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        int idx = 0;
        for (Player target : recipients) {
            if (idx >= CONTENT_SLOTS.length) {
                break;
            }
            int slot = CONTENT_SLOTS[idx++];
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta meta) {
                applySafePlayerHead(meta, target);
                meta.displayName(ChatUi.clean(Component.text(target.getName(), ChatUi.GOLD)));
                meta.lore(ChatUi.cleanLore(List.of(
                        ChatUi.loreRail(tr(player, "Landing World", "Мир посадки"), target.getWorld().getName(), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Delivery", "Доставка"),
                                tr(player, "3D parachute drop pod to player beacon", "3D-капсула на парашюте к маяку игрока"), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "load cargo items (up to 7 slots)", "перейти к погрузке предметов (до 7 слотов)"))
                )));
                applySkullFlags(meta);
                head.setItemMeta(meta);
            }
            inv.setItem(slot, head);
            holder.bindAction(slot, "cargo_to:" + target.getUniqueId());
        }

        if (idx == 0) {
            inv.setItem(22, ChatUi.guiButton(
                    Material.GRAY_CONCRETE,
                    Component.text(tr(player, "No Surface Recipients Online", "Нет получателей на Земле"), ChatUi.MUTED),
                    List.of(
                            ChatUi.loreRail(tr(player, "Requirement", "Условие"),
                                    tr(player, "Recipient must be in an Overworld survival dimension",
                                            "Получатель должен находиться в мире выживания"), ChatUi.SAND),
                            ChatUi.loreRail(tr(player, "Restriction", "Ограничение"),
                                    tr(player, "Cannot drop cargo into blocked/protected worlds",
                                            "Нельзя сбрасывать грузы в арены и на спавн"), ChatUi.MUTED)
                    ),
                    false
            ));
        }

        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    private void openCargoLoadMenu(Player sender, Player recipient) {
        if (sender == null || !sender.isOnline() || recipient == null || !recipient.isOnline()) {
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(sender)
                || plugin.getRestrictionAdapter().isRestrictedCreative(sender)) {
            return;
        }

        String lmb = tr(sender, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(
                MenuType.CARGO_LOAD,
                null,
                null,
                recipient.getUniqueId(),
                recipient.getName()
        );
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(sender, "Load Cargo Pod · ", "Погрузка капсулы · ") + recipient.getName(), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        // Unlock exactly 7 cargo bay slots (19..25)
        for (int slot : CARGO_INPUT_SLOTS) {
            inv.setItem(slot, null);
        }

        ItemStack recHead = new ItemStack(Material.PLAYER_HEAD);
        if (recHead.getItemMeta() instanceof SkullMeta meta) {
            applySafePlayerHead(meta, recipient);
            meta.displayName(ChatUi.clean(Component.text(tr(sender, "Recipient · ", "Получатель · ") + recipient.getName(), ChatUi.GOLD)));
            meta.lore(ChatUi.cleanLore(List.of(
                    ChatUi.loreRail(tr(sender, "Bay Slots", "Ячейки ниже"),
                            tr(sender, "Place 1 to 7 item stacks below to ship", "Положите от 1 до 7 стаков для отправки"), ChatUi.SAND),
                    ChatUi.loreRail(tr(sender, "Safety", "Сохранность"),
                            tr(sender, "Closing the menu returns all items to you", "При закрытии меню вещи вернутся к вам"), ChatUi.MINT),
                    Component.empty(),
                    ChatUi.loreAction(lmb, tr(sender, "change recipient", "сменить получателя"))
            )));
            applySkullFlags(meta);
            recHead.setItemMeta(meta);
        }
        inv.setItem(13, recHead);
        holder.bindAction(13, "cargo_change_recipient");

        inv.setItem(31, ChatUi.guiButton(
                Material.EMERALD_BLOCK,
                Component.text(tr(sender, "Dispatch Cargo Pod", "Отправить грузовую капсулу"), ChatUi.MINT),
                List.of(
                        ChatUi.loreRail(tr(sender, "Route", "Маршрут"),
                                plugin.getStationName() + " → " + recipient.getName(), ChatUi.CYAN),
                        ChatUi.loreRail(tr(sender, "Owner Lock", "Защита"),
                                tr(sender, "Personal pod lock for " + plugin.getCargoOwnerLockSeconds() + "s",
                                        "Персональный замок капсулы на " + plugin.getCargoOwnerLockSeconds() + " сек."), ChatUi.GOLD),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(sender, "seal cargo bay & drop pod to surface",
                                "запечатать отсек и сбросить капсулу на Землю"))
                ),
                true
        ));
        holder.bindAction(31, "cargo_dispatch");

        placeBackButton(sender, inv, holder, "back:cargo_recipient");
        placeCloseButton(sender, inv, holder);
        sender.openInventory(inv);
        plugin.getSoundUtil().playUiClick(sender);
    }

    private boolean isEligibleCargoRecipient(Player target) {
        if (target == null || !target.isOnline()) {
            return false;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(target)) {
            return false;
        }
        World w = target.getWorld();
        if (w == null || w.getEnvironment() != World.Environment.NORMAL) {
            return false;
        }
        if (plugin.getSpaceOrbitManager().isInOrbitWorld(target)) {
            return false;
        }
        return !plugin.isWorldBlockedForPads(w.getName());
    }

    // ─────────────────────────────────────────────────────────────────────
    // 6. Station Mission Control Bridge — openStationBridgeMenu
    // ─────────────────────────────────────────────────────────────────────

    public void openStationBridgeMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean isAdmin = plugin.isAdmin(player);
        if (!isAdmin && !plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Mission Control is located on the upper command bridge of " + plugin.getStationName() + " Station.",
                            "✖ Пульт ЦУП расположен на верхнем командном мостике станции «" + plugin.getStationName() + "»."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        String lmb = tr(player, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(MenuType.STATION_BRIDGE, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(
                        tr(player, "Mission Control · " + plugin.getStationName(), "Пульт ЦУП «" + plugin.getStationName() + "»"),
                        ChatUi.GUI_TITLE
                )
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        RocketDataStore.PlayerRocketStats personal = plugin.getDataStore().getPlayerStats(player.getUniqueId());
        RocketDataStore.PlayerRocketStats global = plugin.getDataStore().getGlobalStatsTotals();
        int atlasFound = plugin.getDataStore().getDiscoveredLandmarkCount(player.getUniqueId());
        int frontierCaches = plugin.getDataStore().getFrontierCachesOpened(player.getUniqueId());
        long bestRaceMs = plugin.getDataStore().getPlayerBestRaceMillis(player.getUniqueId());

        inv.setItem(19, ChatUi.guiButton(
                Material.SPYGLASS,
                Component.text(tr(player, "Astronautics Telemetry", "Телеметрия космонавтики"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Your Launches", "Ваши пуски"), String.valueOf(personal.launches()), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Orbit Expeditions", "Ваши экспедиции"), String.valueOf(personal.orbitVisits()), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Shards Mined", "Добыто осколков"), String.valueOf(personal.meteorsMined()), ChatUi.CYAN),
                        ChatUi.loreRail(tr(player, "Frontier Caches", "Тайников Фронтира"), String.valueOf(frontierCaches), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "ABM Intercepts", "Ваши перехваты ПВО"), String.valueOf(personal.intercepts()), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Orbit Atlas", "Атлас Орбиты"), atlasFound + " / " + RocketDataStore.OrbitLandmark.totalCount(), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Apollo Record", "Рекорд «Аполлон»"), RocketDataStore.formatRaceMillis(bestRaceMs), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreRail(tr(player, "Server Launches", "Всего пусков сервера"), String.valueOf(global.launches()), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Active Flights", "Активных полётов"),
                                plugin.getFlightEngine().getActiveFlightCount() + tr(player, " active", " шт."), ChatUi.SAND)
                ),
                true
        ));

        long remCdMs = Math.max(0L, (lastBridgeSaluteMs + plugin.getBridgeSaluteCooldownSeconds() * 1000L) - System.currentTimeMillis());
        boolean saluteReady = remCdMs == 0L;
        inv.setItem(21, PackVisuals.mark(ChatUi.guiButton(
                Material.FIREWORK_ROCKET,
                Component.text(tr(player, "Orbital Salute · Greetings from Orbit", "Орбитальный салют · Привет с Орбиты"),
                        saluteReady ? ChatUi.GOLD : ChatUi.MUTED),
                List.of(
                        ChatUi.loreRail(tr(player, "Effect", "Эффект"),
                                tr(player, "Safe Supernova firework cascade over spawn", "Праздничный залп Сверхновой в небе над спавном"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Broadcast", "Оповещение"),
                                tr(player, "Warm orbital greeting to every online player", "Тёплый сигнал с орбиты для всех игроков в сети"), ChatUi.CYAN),
                        ChatUi.loreRail(tr(player, "Status", "Готовность"),
                                saluteReady
                                        ? tr(player, "Ready to fire", "Готов к залпу")
                                        : tr(player, "Cooldown " + ((remCdMs + 999L) / 1000L) + "s",
                                                "Перезарядка " + ((remCdMs + 999L) / 1000L) + " сек."),
                                saluteReady ? ChatUi.MINT : ChatUi.CORAL),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "send greetings from orbit to the server",
                                "передать привет всему серверу с орбиты"))
                ),
                saluteReady
        ), WarheadClass.SUPERNOVA.packMarker()));
        holder.bindAction(21, "bridge:salute");

        inv.setItem(23, PackVisuals.mark(ChatUi.guiButton(
                Material.COMPASS,
                Component.text(tr(player, "Orbit Atlas & Apollo EVA Range", "Атлас Орбиты и трасса «Аполлон»"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Discovered", "Изучено объектов"),
                                atlasFound + " / " + RocketDataStore.OrbitLandmark.totalCount(), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "EVA Record", "Рекорд EVA"), RocketDataStore.formatRaceMillis(bestRaceMs), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Scanner", "Сканер"),
                                tr(player, "Free Astro Scanner claimable aboard station", "Бесплатная выдача Космического сканера на борту"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open Orbit Explorer Atlas", "открыть Атлас исследователя Орбиты"))
                ),
                true
        ), RocketItemCatalog.MARKER_ASTRO_SCANNER));
        holder.bindAction(23, "bridge:atlas");

        inv.setItem(25, ChatUi.guiButton(
                Material.CHEST,
                Component.text(tr(player, "Cargo Airlock · Orbit → Surface", "Грузовой шлюз «Орбита → Земля»"), ChatUi.MINT),
                List.of(
                        ChatUi.loreRail(tr(player, "Function", "Функция"),
                                tr(player, "Ship up to 7 stacks to a player on the surface", "Отправка до 7 предметов другу в мир выживания"), ChatUi.SAND),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open cargo pod terminal", "открыть терминал грузовой капсулы"))
                ),
                false
        ));
        holder.bindAction(25, "bridge:cargo");

        if (isAdmin) {
            inv.setItem(31, ChatUi.guiButton(
                    Material.NETHER_STAR,
                    Component.text(tr(player, "Orbital Strike Command", "Орбитальный удар с мостика"), ChatUi.CORAL),
                    List.of(
                            ChatUi.loreRail(tr(player, "Access", "Доступ"),
                                    tr(player, "Staff strategic command circuit", "Стратегический контур персонала"), ChatUi.GOLD),
                            Component.empty(),
                            ChatUi.loreAction(lmb, tr(player, "open full Admin Arsenal Panel", "открыть полный админ-пульт ракетного комплекса"))
                    ),
                    true
            ));
            holder.bindAction(31, "bridge:admin");
        }

        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 6B. Orbit Explorer Atlas (11 core landmarks + Frontier + Apollo EVA)
    // ─────────────────────────────────────────────────────────────────────

    public void openOrbitAtlasMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }

        RocketDataStore store = plugin.getDataStore();
        Set<String> discovered = store.getDiscoveredLandmarks(player.getUniqueId());
        int total = RocketDataStore.OrbitLandmark.totalCount();
        int foundCount = Math.min(total, discovered.size());
        boolean claimed = store.hasClaimedAtlasCompletion(player.getUniqueId());
        boolean inOrbit = plugin.getSpaceOrbitManager().isInOrbitWorld(player);
        boolean isAdmin = plugin.isAdmin(player);
        String lmb = tr(player, "LMB", "ЛКМ");

        RocketGuiHolder holder = new RocketGuiHolder(MenuType.ORBIT_ATLAS, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(
                        tr(player, "Orbit Atlas · ", "Атлас Орбиты · ") + foundCount + "/" + total,
                        ChatUi.GUI_TITLE
                )
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        // Two-row grid of all 11 core landmarks: slots 10..16 + 19..22
        RocketDataStore.OrbitLandmark[] landmarks = RocketDataStore.OrbitLandmark.values();
        for (int i = 0; i < landmarks.length && i < ATLAS_SLOTS.length; i++) {
            RocketDataStore.OrbitLandmark lm = landmarks[i];
            boolean found = discovered.contains(lm.id());
            List<Component> lore = new ArrayList<>();
            lore.add(ChatUi.loreRail(
                    tr(player, "Status", "Статус"),
                    found ? tr(player, "✔ Discovered", "✔ Объект изучен") : tr(player, "✖ Undiscovered", "✖ Не исследован"),
                    found ? ChatUi.MINT : ChatUi.MUTED
            ));
            lore.add(ChatUi.loreRail(tr(player, "Bearing", "Ориентир"), landmarkDirectionHint(player, lm), ChatUi.CYAN));
            lore.add(ChatUi.loreRail(tr(player, "Summary", "Описание"), landmarkDescription(player, lm), ChatUi.SAND));
            if (!found) {
                lore.add(Component.empty());
                lore.add(ChatUi.loreRail(
                        tr(player, "How To Scan", "Как открыть"),
                        tr(player, "Use Astro Scanner (RMB) near this landmark", "Наведите Космический сканер (ПКМ) в секторе"),
                        ChatUi.GOLD
                ));
            }
            inv.setItem(ATLAS_SLOTS[i], ChatUi.guiButton(
                    lm.icon(),
                    Component.text((found ? "✔ " : "✖ ") + landmarkName(player, lm), found ? ChatUi.MINT : ChatUi.MUTED),
                    lore,
                    found
            ));
        }

        // Slot 24: Open Space Frontier card
        int cachesOpened = store.getFrontierCachesOpened(player.getUniqueId());
        String extent = formatFrontierExtent(player);
        inv.setItem(24, PackVisuals.mark(ChatUi.guiButton(
                Material.SOUL_LANTERN,
                Component.text(tr(player, "Open Frontier · ", "Открытый Фронтир · ") + extent, ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Space Belts", "Пояса космоса"),
                                tr(player, "Archipelago, Ice Ring, Rift, Abyss, Far Reach",
                                        "Архипелаг, Кольцо, Разлом, Бездна, Предел"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Bearing", "Пеленгатор"),
                                tr(player, "Analog scanner lock on planetoids & caches",
                                        "Аналоговый поиск астероидов и тайников сканером"), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Mining", "Добыча"),
                                tr(player, "Free excavation of caves & ores beyond R ≥ 385",
                                        "Свободная проходка пещер и руд за R ≥ 385 бл."), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Your Caches", "Ваши тайники"),
                                cachesOpened + tr(player, " opened", " открыто"), ChatUi.CYAN),
                        ChatUi.loreRail(tr(player, "Evacuation", "Эвакуация"),
                                tr(player, "Evacuation Beacon (crafted in Astro-Forge)",
                                        "Посадочный маяк (Орбитальный синтезатор)"), ChatUi.MUTED)
                ),
                true
        ), RocketItemCatalog.MARKER_EVAC_BEACON));

        // Row 3 (slots 29, 31, 33): free scanner in orbit, 11/11 completion reward, Apollo EVA leaderboard
        boolean hasScanner = plugin.getItemCatalog().hasAstroScanner(player);
        List<Component> scannerLore = new ArrayList<>();
        scannerLore.add(ChatUi.loreRail(tr(player, "Purpose", "Назначение"),
                tr(player, "11 core landmarks & analog Frontier bearing", "11 ориентиров ядра и аналоговый пеленгатор"), ChatUi.SAND));
        scannerLore.add(ChatUi.loreRail(tr(player, "Frontier", "Фронтир"),
                tr(player, "Detects planetoids & loot caches (" + extent + ")",
                        "Ловит сигналы планетоидов и тайников (" + extent + ")"), ChatUi.CYAN));
        scannerLore.add(ChatUi.loreRail(tr(player, "Eligibility", "Условия"),
                (inOrbit || isAdmin)
                        ? tr(player, "Free claim aboard Orbital Station", "Бесплатная выдача на борту станции")
                        : tr(player, "Free when aboard Orbital Station", "Бесплатно на борту Орбитальной станции"),
                (inOrbit || isAdmin) ? ChatUi.MINT : ChatUi.GOLD));
        scannerLore.add(ChatUi.loreRail(tr(player, "Inventory", "В инвентаре"),
                hasScanner ? tr(player, "Already in your pack", "Уже имеется при вас") : tr(player, "Not carried", "Отсутствует"),
                hasScanner ? ChatUi.MINT : ChatUi.MUTED));
        scannerLore.add(Component.empty());
        scannerLore.add(ChatUi.loreAction(lmb, tr(player, "claim Astro Scanner", "взять Космический сканер")));
        inv.setItem(29, PackVisuals.mark(ChatUi.guiButton(
                Material.COMPASS,
                Component.text(tr(player, "Claim Astro Scanner", "Взять Космический сканер"), (inOrbit || isAdmin) ? ChatUi.CYAN : ChatUi.MUTED),
                scannerLore,
                !hasScanner && (inOrbit || isAdmin)
        ), RocketItemCatalog.MARKER_ASTRO_SCANNER));
        holder.bindAction(29, "atlas:get_scanner");

        if (claimed) {
            inv.setItem(31, ChatUi.guiButton(
                    Material.LIME_CONCRETE,
                    Component.text(tr(player, "✔ Explorer Reward Claimed", "✔ Награда исследователя получена"), ChatUi.MINT),
                    List.of(
                            ChatUi.loreRail(tr(player, "Progress", "Прогресс"),
                                    foundCount + " / " + total + tr(player, " landmarks scanned", " объектов изучено"), ChatUi.MINT),
                            ChatUi.loreRail(tr(player, "Title", "Титул"),
                                    tr(player, "Master Orbital Explorer", "Мастер-исследователь Орбиты"), ChatUi.GOLD),
                            ChatUi.loreRail(tr(player, "Status", "Статус"),
                                    tr(player, "Reward already claimed", "Награда уже выдана ранее"), ChatUi.MUTED)
                    ),
                    false
            ));
        } else if (foundCount >= total) {
            inv.setItem(31, ChatUi.guiButton(
                    Material.NETHER_STAR,
                    Component.text(tr(player, "✧ Claim Explorer Reward (", "✧ Забрать награду исследователя (")
                            + total + "/" + total + ")", ChatUi.GOLD),
                    List.of(
                            ChatUi.loreRail(tr(player, "Progress", "Прогресс"),
                                    tr(player, "All " + total + " orbital landmarks discovered!",
                                            "Все " + total + " космических объектов открыты!"), ChatUi.MINT),
                            ChatUi.loreRail(tr(player, "Reward", "Награда"),
                                    tr(player, "Gravity Grapple + 4 Meteor Shards + 3 Star Flares",
                                            "Грави-гарпун + 4 осколка + 3 Звёздные ракеты"), ChatUi.CYAN),
                            ChatUi.loreRail(tr(player, "Honor", "Почёт"),
                                    tr(player, "Server-wide Pathfinder announcement", "Объявление первооткрывателя на весь сервер"), ChatUi.GOLD),
                            Component.empty(),
                            ChatUi.loreAction(lmb, tr(player, "claim explorer reward", "получить награду исследователя"))
                    ),
                    true
            ));
            holder.bindAction(31, "atlas:claim_reward");
        } else {
            inv.setItem(31, ChatUi.guiButton(
                    Material.NETHER_STAR,
                    Component.text(tr(player, "Explorer Reward (", "Награда исследователя (")
                            + foundCount + "/" + total + ")", ChatUi.MUTED),
                    List.of(
                            ChatUi.loreRail(tr(player, "Remaining", "Осталось открыть"),
                                    (total - foundCount) + tr(player, " Atlas landmarks", " объектов Атласа"), ChatUi.GOLD),
                            ChatUi.loreRail(tr(player, "Reward " + total + "/" + total, "Награда за " + total + "/" + total),
                                    tr(player, "Gravity Grapple + 4 Shards + 3 Star Flares", "Грави-гарпун + 4 осколка + 3 ракеты"), ChatUi.CYAN),
                            ChatUi.loreRail(tr(player, "Tip", "Подсказка"),
                                    tr(player, "Each new discovery awards +2 Meteor Shards", "За каждое новое открытие даётся +2 осколка"), ChatUi.SAND)
                    ),
                    false
            ));
        }

        long bestMs = store.getPlayerBestRaceMillis(player.getUniqueId());
        int rank = store.getPlayerRaceRank(player.getUniqueId());
        List<RocketDataStore.RaceEntry> top3 = store.getTopRaceEntries(3);
        List<Component> raceLore = new ArrayList<>();
        raceLore.add(ChatUi.loreRail(
                tr(player, "Your Record", "Ваш рекорд"),
                bestMs > 0L
                        ? RocketDataStore.formatRaceMillis(bestMs) + (rank > 0 ? " (#" + rank + ")" : "")
                        : tr(player, "No finish yet", "Ещё нет финиша"),
                bestMs > 0L ? ChatUi.MINT : ChatUi.MUTED
        ));
        raceLore.add(ChatUi.loreRail(
                tr(player, "Course", "Трасса"),
                tr(player, plugin.getRaceRingCount() + " rings from east airlock to Apollo Range",
                        plugin.getRaceRingCount() + " колец от восточного шлюза до «Аполлона»"),
                ChatUi.SAND
        ));
        if (!top3.isEmpty()) {
            raceLore.add(Component.empty());
            for (int i = 0; i < top3.size(); i++) {
                RocketDataStore.RaceEntry entry = top3.get(i);
                TextColor medalColor = switch (i) {
                    case 0 -> ChatUi.GOLD;
                    case 1 -> ChatUi.CYAN;
                    default -> ChatUi.AMBER;
                };
                raceLore.add(ChatUi.loreRail(
                        "#" + (i + 1) + " " + entry.playerName(),
                        RocketDataStore.formatRaceMillis(entry.bestMillis()),
                        medalColor
                ));
            }
        }
        raceLore.add(Component.empty());
        raceLore.add(ChatUi.loreAction(lmb, tr(player, "print full Top-5 pilot leaderboard in chat", "показать полный Топ-5 пилотов в чате")));
        inv.setItem(33, ChatUi.guiButton(
                Material.ELYTRA,
                Component.text(tr(player, "Apollo EVA Pilot Course", "Трасса пилотов EVA «Аполлон»"), ChatUi.GOLD),
                raceLore,
                bestMs > 0L
        ));
        holder.bindAction(33, "atlas:race_info");

        if (isAdmin) {
            placeBackButton(player, inv, holder, "back:admin");
        } else if (inOrbit) {
            placeBackButton(player, inv, holder, "back:bridge");
        }
        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 6C. Mirror Observatory — Surface Telemetry & Orbital Meteor Shower
    // ─────────────────────────────────────────────────────────────────────

    public void openObservatoryMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        boolean isAdmin = plugin.isAdmin(player);
        boolean inOrbit = plugin.getSpaceOrbitManager().isInOrbitWorld(player);
        if (!isAdmin && !inOrbit) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ The Mirror Observatory telescope is located in the outer orbital hub.",
                            "✖ Телескоп Обсерватории «Зеркало» расположен в дальнем секторе Орбиты."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        String lmb = tr(player, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(MenuType.OBSERVATORY, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Mirror Observatory", "Обсерватория «Зеркало»"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        RocketDataStore store = plugin.getDataStore();
        RocketDataStore.PlayerRocketStats global = store.getGlobalStatsTotals();
        World survival = resolveMainSurvivalWorld();
        int earthPlayers = 0;
        if (survival != null) {
            for (Player p : survival.getPlayers()) {
                if (isAdmin || !isVanished(p)) {
                    earthPlayers++;
                }
            }
        }
        List<RocketDataStore.RaceEntry> top1 = store.getTopRaceEntries(1);
        String championText = top1.isEmpty()
                ? tr(player, "Unclaimed", "Ещё не определён")
                : top1.get(0).playerName() + " · " + RocketDataStore.formatRaceMillis(top1.get(0).bestMillis());

        inv.setItem(20, ChatUi.guiButton(
                Material.SPYGLASS,
                Component.text(tr(player, "Surface & Orbit Telemetry", "Телеметрия Земли и Орбиты"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Surface (" + plugin.getMainSurvivalWorldName() + ")",
                                "На Земле (" + plugin.getMainSurvivalWorldName() + ")"),
                                earthPlayers + tr(player, " players", " игроков"), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Active Pads", "Активных столов"),
                                store.getAllPads().size() + tr(player, " pads", " шт."), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "Missiles In Flight", "Ракет в воздухе"),
                                plugin.getFlightEngine().getActiveFlightCount() + tr(player, " active", " шт."), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Total Launches", "Всего пусков"), String.valueOf(global.launches()), ChatUi.GOLD),
                        ChatUi.loreRail(tr(player, "ABM Intercepts", "Перехватов ПВО"), String.valueOf(global.intercepts()), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Apollo Champion", "Лидер «Аполлона»"), championText, ChatUi.CYAN)
                ),
                true
        ));

        long playerRemMs = store.getActivityCooldownRemainingMillis(player.getUniqueId(), ACTIVITY_OBSERVATORY_SHOWER);
        long globalRemMs = Math.max(0L, (lastObservatoryShowerMs + GLOBAL_SHOWER_ANTI_OVERLAP_MS) - System.currentTimeMillis());
        long effectiveRemMs = isAdmin ? 0L : Math.max(playerRemMs, globalRemMs);
        boolean ready = effectiveRemMs <= 0L;
        String readyText = ready
                ? tr(player, "Ready to trigger", "Готов к запуску")
                : tr(player, "Cooldown " + formatDurationShort(player, effectiveRemMs),
                        "Перезарядка " + formatDurationShort(player, effectiveRemMs));

        inv.setItem(22, ChatUi.guiButton(
                Material.FIREWORK_STAR,
                Component.text(tr(player, "Trigger Orbital Meteor Shower", "Запустить орбитальный метеоритный дождь"),
                        ready ? ChatUi.GOLD : ChatUi.MUTED),
                List.of(
                        ChatUi.loreRail(tr(player, "Sky Show", "Шоу в небе"),
                                tr(player, "18 shooting stars streaking across the sky", "18 падающих звёзд над спавном или Землёй"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Safety", "Безопасность"),
                                tr(player, "100% safe celestial light show", "Полностью безопасное небесное представление"), ChatUi.MINT),
                        ChatUi.loreRail(tr(player, "Status", "Готовность"), readyText, ready ? ChatUi.MINT : ChatUi.CORAL),
                        ChatUi.loreRail(tr(player, "Cooldown", "Перезарядка"),
                                tr(player, plugin.getObservatoryShowerCooldownMinutes() + " min per astronaut",
                                        plugin.getObservatoryShowerCooldownMinutes() + " мин. для космонавта"), ChatUi.MUTED),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "launch orbital meteor shower", "запустить орбитальный звездопад"))
                ),
                ready
        ));
        holder.bindAction(22, "obs:meteor_shower");

        boolean obsFound = store.isLandmarkDiscovered(player.getUniqueId(), RocketDataStore.OrbitLandmark.MIRROR_OBSERVATORY.id());
        boolean saturnFound = store.isLandmarkDiscovered(player.getUniqueId(), RocketDataStore.OrbitLandmark.SATURN_VISTA.id());
        inv.setItem(24, ChatUi.guiButton(
                Material.SUNFLOWER,
                Component.text(tr(player, "Optical Feed · Ringed Giant", "Оптический канал · Кольцевой Гигант"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Telescope Target", "Цель телескопа"),
                                tr(player, "Ringed Gas Giant (0, 196, -310)", "Кольцевой Гигант (0, 196, -310)"), ChatUi.CYAN),
                        ChatUi.loreRail(tr(player, "Ring Span", "Кольца"),
                                tr(player, "Radius 35..64 blocks with Cassini division", "Радиус 35..64 бл. со щелью Кассини"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Observatory", "Обсерватория"),
                                obsFound ? tr(player, "✔ Logged in Atlas", "✔ Внесена в Атлас") : tr(player, "✖ Undiscovered", "✖ Не изучена"),
                                obsFound ? ChatUi.MINT : ChatUi.MUTED),
                        ChatUi.loreRail(tr(player, "Ringed Vista", "Панорама Гиганта"),
                                saturnFound ? tr(player, "✔ Logged in Atlas", "✔ Внесена в Атлас") : tr(player, "✖ Undiscovered", "✖ Не изучена"),
                                saturnFound ? ChatUi.MINT : ChatUi.MUTED)
                ),
                true
        ));

        int foundCount = store.getDiscoveredLandmarkCount(player.getUniqueId());
        int total = RocketDataStore.OrbitLandmark.totalCount();
        inv.setItem(31, PackVisuals.mark(ChatUi.guiButton(
                Material.COMPASS,
                Component.text(tr(player, "Orbit Atlas · ", "Атлас Орбиты · ") + foundCount + "/" + total, ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Explored", "Исследовано"),
                                foundCount + tr(player, " of ", " из ") + total + tr(player, " orbital landmarks", " космических объектов"), ChatUi.MINT),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "open Orbit Explorer Atlas", "открыть Атлас исследователя Орбиты"))
                ),
                false
        ), RocketItemCatalog.MARKER_ASTRO_SCANNER));
        holder.bindAction(31, "obs:atlas");

        if (isAdmin) {
            placeBackButton(player, inv, holder, "back:admin");
        } else if (inOrbit) {
            placeBackButton(player, inv, holder, "back:bridge");
        }
        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    // ─────────────────────────────────────────────────────────────────────
    // 7. Target Player Picker, Active Pads List, Drop Pod & Coordinate Input
    // ─────────────────────────────────────────────────────────────────────

    public void openTargetPlayerMenu(Player player, String padId) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            if (player != null) {
                player.sendMessage(Component.text(tr(player, "✖ Launch pad not found.", "✖ Пусковой стол не найден."), ChatUi.CORAL));
            }
            return;
        }
        if (!canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can aim this launch pad.",
                            "✖ Наводить этот пусковой стол может только его владелец или администратор."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        openPlayerSelectorInternal(player, MenuType.TARGET_PLAYER, padId, null);
    }

    private void openAdminStrikeTargetMenu(Player player, WarheadClass strikeType) {
        openPlayerSelectorInternal(player, MenuType.STRIKE_TARGET_PLAYER, null, strikeType);
    }

    private void openPlayerSelectorInternal(Player viewer, MenuType type, String padId, WarheadClass strikeType) {
        if (viewer == null || !viewer.isOnline()) {
            return;
        }
        boolean isAdmin = plugin.isAdmin(viewer);
        String requiredWorld = null;
        if (type == MenuType.TARGET_PLAYER) {
            RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
            if (pad == null) {
                viewer.sendMessage(Component.text(tr(viewer, "✖ Launch pad not found.", "✖ Пусковой стол не найден."), ChatUi.CORAL));
                return;
            }
            if (!canManagePad(viewer, pad)) {
                viewer.sendMessage(Component.text(
                        tr(viewer,
                                "✖ Only the pad owner or an administrator can aim this launch pad.",
                                "✖ Наводить этот пусковой стол может только его владелец или администратор."),
                        ChatUi.CORAL
                ));
                return;
            }
            requiredWorld = pad.worldName();
        }

        String lmb = tr(viewer, "LMB", "ЛКМ");
        String title = type == MenuType.STRIKE_TARGET_PLAYER
                ? tr(viewer, "Orbital Strike · Select Target", "Удар с неба · Выбор цели")
                : tr(viewer, "Target Online Player", "Выбор цели по игроку");
        RocketGuiHolder holder = new RocketGuiHolder(type, padId, strikeType);
        Inventory inv = Bukkit.createInventory(holder, 54, ChatUi.guiTitle(title, ChatUi.GUI_TITLE));
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        List<Player> candidates = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isAdmin && isVanished(p)) {
                continue;
            }
            if (requiredWorld != null && !p.getWorld().getName().equals(requiredWorld)) {
                continue;
            }
            candidates.add(p);
        }
        candidates.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        int idx = 0;
        for (Player target : candidates) {
            if (idx >= CONTENT_SLOTS.length) {
                break;
            }
            int slot = CONTENT_SLOTS[idx++];
            Location loc = target.getLocation();
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta meta) {
                applySafePlayerHead(meta, target);
                meta.displayName(ChatUi.clean(Component.text(target.getName(), ChatUi.GOLD)));
                List<Component> headLore = new ArrayList<>();
                headLore.add(ChatUi.loreRail(tr(viewer, "World", "Мир"),
                        loc.getWorld() != null ? loc.getWorld().getName() : "—", ChatUi.SAND));
                if (isAdmin) {
                    headLore.add(ChatUi.loreRail(tr(viewer, "Coords", "Координаты"),
                            loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ(), ChatUi.CYAN));
                } else {
                    headLore.add(ChatUi.loreRail(tr(viewer, "Guidance", "Наведение"),
                            tr(viewer, "Current beacon lock", "По текущему маяку"), ChatUi.CYAN));
                }
                headLore.add(Component.empty());
                headLore.add(ChatUi.loreAction(lmb, type == MenuType.STRIKE_TARGET_PLAYER
                        ? tr(viewer, "call instant orbital strike on player", "вызвать мгновенный удар по игроку")
                        : tr(viewer, "lock launch pad onto player", "навести пусковой стол на игрока")));
                meta.lore(ChatUi.cleanLore(headLore));
                applySkullFlags(meta);
                head.setItemMeta(meta);
            }
            inv.setItem(slot, head);
            holder.bindAction(slot, "pick_player:" + target.getUniqueId());
        }

        if (idx == 0) {
            inv.setItem(22, ChatUi.guiButton(
                    Material.GRAY_CONCRETE,
                    Component.text(tr(viewer, "No Available Targets", "Нет доступных целей"), ChatUi.MUTED),
                    List.of(ChatUi.loreRail(tr(viewer, "Status", "Статус"), requiredWorld != null
                            ? tr(viewer, "No eligible players in world " + requiredWorld, "В мире " + requiredWorld + " нет подходящих игроков")
                            : tr(viewer, "No players currently available", "Сейчас нет игроков для выбора"), ChatUi.SAND)),
                    false
            ));
        }

        if (type == MenuType.STRIKE_TARGET_PLAYER && strikeType != null) {
            inv.setItem(47, ChatUi.guiButton(
                    Material.FILLED_MAP,
                    Component.text(tr(viewer, "Enter X & Z Coordinates", "Ввести координаты X и Z"), ChatUi.CYAN),
                    List.of(ChatUi.loreAction(lmb, tr(viewer, "enter impact point manually", "задать точку удара вручную"))),
                    false
            ));
            holder.bindAction(47, "strike_coords");

            inv.setItem(51, ChatUi.guiButton(
                    Material.TARGET,
                    Component.text(tr(viewer, "Strike Your Position", "Удар в вашу точку"), ChatUi.CORAL),
                    List.of(
                            ChatUi.loreRail(tr(viewer, "Coords", "Координаты"),
                                    viewer.getLocation().getBlockX() + ", " + viewer.getLocation().getBlockZ(), ChatUi.SAND),
                            Component.empty(),
                            ChatUi.loreAction(lmb, tr(viewer, "call strike on your current location", "нанести удар по текущей позиции"))
                    ),
                    true
            ));
            holder.bindAction(51, "strike_here");
        }

        placeBackButton(viewer, inv, holder, type == MenuType.STRIKE_TARGET_PLAYER ? "back:admin" : "back:pad:" + padId);
        placeCloseButton(viewer, inv, holder);
        viewer.openInventory(inv);
        plugin.getSoundUtil().playUiClick(viewer);
    }

    public void openPadsList(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean isAdmin = plugin.isAdmin(player);
        String lmb = tr(player, "LMB", "ЛКМ");
        String rmb = tr(player, "RMB", "ПКМ");

        RocketGuiHolder holder = new RocketGuiHolder(MenuType.PADS_LIST, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Active Launch Pads", "Активные пусковые столы"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        List<RocketDataStore.PadRecord> pads = plugin.getDataStore().getAllPads();
        int idx = 0;
        for (RocketDataStore.PadRecord pad : pads) {
            if (!isAdmin && (pad.ownerUuid() == null || !pad.ownerUuid().equals(player.getUniqueId()))) {
                continue;
            }
            if (idx >= CONTENT_SLOTS.length) {
                break;
            }
            int slot = CONTENT_SLOTS[idx++];
            WarheadClass loaded = pad.loadedRocket();
            List<Component> lore = new ArrayList<>();
            lore.add(ChatUi.loreRail(tr(player, "Owner", "Владелец"), pad.ownerName(), ChatUi.SAND));
            lore.add(ChatUi.loreRail(tr(player, "Location", "Позиция"), pad.coordsSummary(), ChatUi.CYAN));
            lore.add(ChatUi.loreRail(
                    tr(player, "Missile", "Ракета"),
                    loaded != null ? warheadShort(player, loaded) : tr(player, "Unloaded", "Не заряжен"),
                    loaded != null ? warheadColor(loaded) : ChatUi.MUTED
            ));
            lore.add(ChatUi.loreRail(tr(player, "Mode", "Режим"), modeName(player, pad.impactMode()), modeColor(pad.impactMode())));
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(lmb, tr(player, "open launch pad control panel", "открыть пульт управления столом")));
            if (isAdmin) {
                lore.add(ChatUi.loreSecondaryAction(rmb, tr(player, "teleport to launch pad", "телепортироваться к столу")));
            }
            inv.setItem(slot, PackVisuals.mark(ChatUi.guiButton(
                    Material.LODESTONE,
                    Component.text(tr(player, "Pad · ", "Комплекс · ") + pad.id(), ChatUi.GOLD),
                    lore,
                    loaded != null
            ), RocketItemCatalog.MARKER_LAUNCH_PAD));
            holder.bindAction(slot, "pad_item:" + pad.id());
        }

        if (idx == 0) {
            inv.setItem(22, ChatUi.guiButton(
                    Material.GRAY_CONCRETE,
                    Component.text(tr(player, "No Active Pads", "Нет активных столов"), ChatUi.MUTED),
                    List.of(ChatUi.loreRail(
                            tr(player, "Status", "Статус"),
                            tr(player, "Deploy a Launch Pad in the world first", "Разверните пусковой комплекс в мире"),
                            ChatUi.SAND
                    )),
                    false
            ));
        }

        if (isAdmin) {
            placeBackButton(player, inv, holder, "back:admin");
        }
        placeOrbitTransferButton(inv, holder, player);
        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    public void openDropPodMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Drop pods can only be launched from " + plugin.getStationName() + " Station.",
                            "✖ Спускаемая капсула доступна только на Орбитальной станции."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        String lmb = tr(player, "LMB", "ЛКМ");
        RocketGuiHolder holder = new RocketGuiHolder(MenuType.DROP_POD_MENU, null, null);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                ChatUi.guiTitle(tr(player, "Drop Pod Descent", "Спускаемая капсула"), ChatUi.GUI_TITLE)
        );
        holder.setInventory(inv);
        ChatUi.fillOrangeGray54(inv);

        Location origin = plugin.getDataStore().getOrbitOrigin(player.getUniqueId());
        String originText = origin != null && origin.getWorld() != null
                ? origin.getWorld().getName() + " (" + origin.getBlockX() + ", " + origin.getBlockZ() + ")"
                : tr(player, "World spawn (launch origin not saved)", "Спавн мира (точка старта не сохранена)");

        inv.setItem(20, ChatUi.guiButton(
                Material.COMPASS,
                Component.text(tr(player, "Launch Origin", "Точка старта"), ChatUi.MINT),
                List.of(
                        ChatUi.loreRail(tr(player, "Coords", "Координаты"), originText, ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Descent", "Спуск"),
                                tr(player, "Atmospheric reentry & 3D parachute deployment", "Вход в атмосферу и раскрытие 3D-парашюта"), ChatUi.CYAN),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "descend to your launch origin", "начать спуск к точке вылета"))
                ),
                true
        ));
        holder.bindAction(20, "pod_origin");

        World mainWorld = resolveMainSurvivalWorld();
        String spawnText = mainWorld != null
                ? mainWorld.getName() + " (" + mainWorld.getSpawnLocation().getBlockX() + ", " + mainWorld.getSpawnLocation().getBlockZ() + ")"
                : plugin.getMainSurvivalWorldName();
        inv.setItem(22, ChatUi.guiButton(
                Material.BEACON,
                Component.text(tr(player, "Survival World Spawn", "Спавн мира выживания"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Landing", "Посадка"), spawnText, ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Safety", "Безопасность"),
                                tr(player, "Soft parachute touchdown", "Мягкое приземление на парашюте"), ChatUi.MINT),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "descend to world spawn", "начать спуск к спавну"))
                ),
                false
        ));
        holder.bindAction(22, "pod_spawn");

        int r = plugin.getDropPodRandomRadius();
        inv.setItem(24, ChatUi.guiButton(
                Material.ENDER_EYE,
                Component.text(tr(player, "Random Surface Sector", "Случайная точка в мире"), ChatUi.CYAN),
                List.of(
                        ChatUi.loreRail(tr(player, "Drop Zone", "Зона высадки"),
                                tr(player, "Within ±" + r + " blocks of world center", "В радиусе ±" + r + " блоков от центра"), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "World", "Мир"), plugin.getMainSurvivalWorldName(), ChatUi.MUTED),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "drop into a random sector", "десантироваться в случайный квадрат"))
                ),
                false
        ));
        holder.bindAction(24, "pod_random");

        inv.setItem(31, ChatUi.guiButton(
                Material.FILLED_MAP,
                Component.text(tr(player, "Exact X & Z Coordinates", "Координаты X и Z"), ChatUi.GOLD),
                List.of(
                        ChatUi.loreRail(tr(player, "Landing World", "Мир посадки"), plugin.getMainSurvivalWorldName(), ChatUi.SAND),
                        ChatUi.loreRail(tr(player, "Input", "Формат"),
                                supportsDialogs(player)
                                        ? tr(player, "Native coordinate dialog", "Нативный диалог ввода")
                                        : tr(player, "Chat X & Z input", "Ввод X и Z в чат"), ChatUi.MUTED),
                        Component.empty(),
                        ChatUi.loreAction(lmb, tr(player, "enter exact landing coordinates", "задать точные координаты посадки"))
                ),
                false
        ));
        holder.bindAction(31, "pod_coords");

        placeCloseButton(player, inv, holder);
        player.openInventory(inv);
        plugin.getSoundUtil().playUiClick(player);
    }

    public void openCoordsInput(Player player, String padId) {
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.sendMessage(Component.text(tr(player, "✖ Launch pad not found.", "✖ Пусковой стол не найден."), ChatUi.CORAL));
            return;
        }
        if (!canManagePad(player, pad)) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can aim this launch pad.",
                            "✖ Наводить этот пусковой стол может только его владелец или администратор."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        int defX = pad.hasTarget() ? (int) Math.round(pad.targetX()) : pad.blockX();
        int defZ = pad.hasTarget() ? (int) Math.round(pad.targetZ()) : pad.blockZ();
        requestCoords(
                player,
                new PendingCoordInput(CoordPurpose.PAD_TARGET, padId, null, null, pad.worldName(), 0L),
                tr(player, "Aim Launch Pad " + padId, "Наведение пускового стола " + padId),
                defX,
                defZ
        );
    }

    private void requestCoords(Player player, PendingCoordInput draft, String subtitle, int defaultX, int defaultZ) {
        if (player == null || !player.isOnline()) {
            return;
        }

        if (!supportsDialogs(player)) {
            startChatCoordsFallback(player, draft, subtitle);
            return;
        }

        InventoryType topType = player.getOpenInventory().getTopInventory().getType();
        boolean hasContainer = topType != InventoryType.CRAFTING && topType != InventoryType.CREATIVE;
        Runnable show = () -> {
            if (!player.isOnline()) {
                return;
            }
            Component desc = Component.text(tr(player, "Destination World: ", "Мир назначения: "), ChatUi.MUTED)
                    .append(Component.text(draft.worldName(), ChatUi.CYAN))
                    .append(Component.newline())
                    .append(Component.text(
                            tr(player,
                                    "Enter integer X and Z coordinates for trajectory calculation.",
                                    "Укажите целые координаты X и Z для расчёта траектории."),
                            ChatUi.SAND
                    ));

            boolean shown = PaperDialogBridge.showCoordinateDialog(
                    plugin,
                    player,
                    "OrbitalArsenal · " + subtitle,
                    desc,
                    tr(player, "Coordinate X", "Координата X"),
                    tr(player, "Coordinate Z", "Координата Z"),
                    defaultX,
                    defaultZ,
                    tr(player, "Confirm", "Применить"),
                    tr(player, "Confirm entered coordinates", "Подтвердить введённые координаты"),
                    tr(player, "Cancel", "Отмена"),
                    (rawX, rawZ) -> applyCoordStrings(player, draft, rawX, rawZ),
                    () -> reopenAfterCancel(player, draft)
            );
            if (shown) {
                plugin.getSoundUtil().playUiClick(player);
            } else {
                startChatCoordsFallback(player, draft, subtitle);
            }
        };

        if (hasContainer) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, show, 2L);
        } else {
            show.run();
        }
    }

    private void startChatCoordsFallback(Player player, PendingCoordInput draft, String subtitle) {
        player.closeInventory();
        PendingCoordInput timed = new PendingCoordInput(
                draft.purpose(),
                draft.padId(),
                draft.strikeType(),
                draft.strikeMode(),
                draft.worldName(),
                System.currentTimeMillis() + 45_000L
        );
        pendingCoordInputs.put(player.getUniqueId(), timed);
        player.sendMessage(ChatUi.header("", tr(player, "Coordinate Input", "Ввод координат"), subtitle));
        player.sendMessage(ChatUi.rail(tr(player, "World", "Мир"), draft.worldName(), ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(
                tr(player, "Format", "Формат"),
                tr(player, "Type two numbers in chat: X Z (example: 120 -340)",
                        "Напишите в чат два числа: X Z (например: 120 -340)"),
                ChatUi.SAND
        ));
        player.sendMessage(ChatUi.rail(
                tr(player, "Cancel", "Отмена"),
                tr(player, "Type \"cancel\" (45s timeout)", "Напишите «отмена» (таймаут 45 сек.)"),
                ChatUi.MUTED
        ));
        plugin.getSoundUtil().playUiClick(player);
    }

    private void applyCoordStrings(Player player, PendingCoordInput draft, String rawX, String rawZ) {
        if (!player.isOnline()) {
            return;
        }
        double x;
        double z;
        try {
            x = Double.parseDouble(rawX == null ? "" : rawX.trim().replace(',', '.'));
            z = Double.parseDouble(rawZ == null ? "" : rawZ.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Could not parse coordinates. Enter two valid numbers X and Z.",
                            "✖ Не удалось распознать координаты. Укажите два числа X и Z."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 29_000_000.0 || Math.abs(z) > 29_000_000.0) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Coordinates are outside world bounds.", "✖ Координаты выходят за пределы мира."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        World world = Bukkit.getWorld(draft.worldName());
        if (world == null) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ World \"" + draft.worldName() + "\" is currently unavailable.",
                            "✖ Мир «" + draft.worldName() + "» сейчас недоступен."),
                    ChatUi.CORAL
            ));
            return;
        }
        WorldBorder border = world.getWorldBorder();
        if (border != null && !border.isInside(new Location(world, x, world.getSpawnLocation().getY(), z))) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Entered coordinates lie outside the world border.",
                            "✖ Указанные координаты выходят за пределы границы мира."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        double y = resolveSafeSurfaceY(world, (int) Math.floor(x), (int) Math.floor(z));

        switch (draft.purpose()) {
            case PAD_TARGET -> {
                RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(draft.padId());
                if (pad == null) {
                    player.sendMessage(Component.text(
                            tr(player, "✖ That launch pad no longer exists.", "✖ Пусковой стол больше не существует."),
                            ChatUi.CORAL
                    ));
                    return;
                }
                if (!canManagePad(player, pad)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Only the pad owner or an administrator can aim this launch pad.",
                                    "✖ Наводить этот пусковой стол может только его владелец или администратор."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                plugin.getLaunchPadManager().setPadTargetCoords(draft.padId(), world, x, y, z);
                player.sendMessage(Component.text(
                        String.format(
                                Locale.US,
                                tr(player,
                                        "✔ Launch pad target locked: X %.0f, Z %.0f (%s).",
                                        "✔ Цель пускового стола задана: X %.0f, Z %.0f (%s)."),
                                x, z, world.getName()
                        ),
                        ChatUi.MINT
                ));
                plugin.getSoundUtil().playUiSuccess(player);
                Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, draft.padId()));
            }
            case ADMIN_STRIKE -> {
                if (!plugin.isAdmin(player)) {
                    return;
                }
                Location targetLoc = new Location(world, x, y, z);
                WarheadClass type = draft.strikeType() != null ? draft.strikeType() : WarheadClass.NUKE;
                if (!plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                    plugin.getMessageService().send(player, "errors.warhead_disabled", ChatUi.CORAL);
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                ImpactMode mode = type.effectiveMode(draft.strikeMode());
                plugin.getFlightEngine().launchOrbitalStrike(player, type, mode, targetLoc, null);
                player.sendMessage(Component.text(
                        String.format(
                                Locale.US,
                                tr(player,
                                        "✔ Orbital strike %s inbound at X %.0f, Z %.0f.",
                                        "✔ Орбитальный удар %s направлен в X %.0f, Z %.0f."),
                                warheadShort(player, type), x, z
                        ),
                        ChatUi.GOLD
                ));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case DROP_POD_LANDING -> {
                if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ You have already left the Orbital Station — drop pod launch cancelled.",
                                    "✖ Вы уже покинули Орбитальную станцию — запуск капсулы отменён."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                Location targetLoc = new Location(world, x, y, z);
                plugin.getSpaceOrbitManager().triggerReturnPod(player, targetLoc);
            }
        }
    }

    private void reopenAfterCancel(Player player, PendingCoordInput draft) {
        if (!player.isOnline()) {
            return;
        }
        switch (draft.purpose()) {
            case PAD_TARGET -> {
                if (draft.padId() != null) {
                    openPadMenu(player, draft.padId());
                }
            }
            case ADMIN_STRIKE -> openAdminPanel(player);
            case DROP_POD_LANDING -> openDropPodMenu(player);
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Inventory click/drag/close & chat coordinate event handlers
    // ─────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof RocketGuiHolder holder)) {
            return;
        }
        if (holder.type() == MenuType.CARGO_LOAD) {
            if (holder.cargoHandled) {
                event.setCancelled(true);
                return;
            }
            if (event.getWhoClicked() instanceof Player p && plugin.getRestrictionAdapter().isRestrictedCreative(p)) {
                event.setCancelled(true);
                return;
            }
            for (int rawSlot : event.getRawSlots()) {
                if (rawSlot >= 0 && rawSlot < 54 && !isCargoInputSlot(rawSlot)) {
                    event.setCancelled(true);
                    return;
                }
            }
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof RocketGuiHolder holder)) {
            return;
        }
        if (holder.type() == MenuType.CARGO_LOAD && event.getPlayer() instanceof Player player) {
            evacuateCargoHolder(player, holder);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof RocketGuiHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            event.setCancelled(true);
            return;
        }

        // Dedicated handling for CARGO_LOAD with unlocked bay slots 19..25
        if (holder.type() == MenuType.CARGO_LOAD) {
            if (holder.cargoHandled) {
                event.setCancelled(true);
                return;
            }
            if (plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
                event.setCancelled(true);
                player.closeInventory();
                return;
            }
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR || event.getClick() == ClickType.DOUBLE_CLICK) {
                event.setCancelled(true);
                return;
            }
            int rawSlot = event.getRawSlot();
            if (rawSlot >= 54 && event.isShiftClick()) {
                event.setCancelled(true);
                shiftMoveIntoCargoSlots(event.getClickedInventory(), event.getSlot(), holder.getInventory());
                return;
            }
            if (rawSlot < 0 || rawSlot >= 54) {
                return;
            }
            if (isCargoInputSlot(rawSlot)) {
                // Direct deposit/withdrawal in unlocked cargo bay slots 19..25
                return;
            }
            // Block moving decorative glass/buttons in top inventory
            event.setCancelled(true);
            String action = holder.action(rawSlot);
            if (action != null) {
                handleCargoLoadButton(player, holder, action);
            }
            return;
        }

        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        String action = holder.action(event.getSlot());
        if (action == null) {
            return;
        }

        if ("close".equals(action)) {
            player.closeInventory();
            plugin.getSoundUtil().playUiClick(player);
            return;
        }
        if (action.startsWith("back:")) {
            handleBack(player, holder, action);
            return;
        }

        boolean rightClick = event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT;

        switch (holder.type()) {
            case ADMIN_PANEL -> handleAdminPanelClick(player, action, rightClick);
            case PAD_MENU -> handlePadMenuClick(player, holder.padId(), action, rightClick);
            case MISSILE_LOAD -> handleMissileLoadClick(player, holder.padId(), action);
            case TARGET_PLAYER -> handleTargetPlayerClick(player, holder.padId(), action);
            case STRIKE_TARGET_PLAYER -> handleStrikeTargetClick(player, holder.strikeType(), action);
            case PADS_LIST -> handlePadsListClick(player, action, rightClick);
            case DROP_POD_MENU -> handleDropPodClick(player, action);
            case ASTRO_FORGE -> handleAstroForgeClick(player, action);
            case CARGO_RECIPIENT -> handleCargoRecipientClick(player, action);
            case STATION_BRIDGE -> handleStationBridgeClick(player, action);
            case ORBIT_ATLAS -> handleOrbitAtlasClick(player, action);
            case OBSERVATORY -> handleObservatoryClick(player, action);
            default -> {}
        }
    }

    private void handleBack(Player player, RocketGuiHolder holder, String action) {
        if ("back:admin".equals(action)) {
            Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
        } else if ("back:bridge".equals(action)) {
            Bukkit.getScheduler().runTask(plugin, () -> openStationBridgeMenu(player));
        } else if (action.startsWith("back:pad:")) {
            String padId = action.substring("back:pad:".length());
            Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
        } else if ("back:cargo_recipient".equals(action)) {
            evacuateCargoHolder(player, holder);
            Bukkit.getScheduler().runTask(plugin, () -> openCargoPodSendMenu(player));
        }
    }

    private void handleAdminPanelClick(Player player, String action, boolean rightClick) {
        if (!plugin.isAdmin(player)) {
            player.closeInventory();
            return;
        }
        ImpactMode mode = getAdminMode(player);

        if (action.startsWith("rocket:")) {
            WarheadClass type = WarheadClass.fromId(action.substring("rocket:".length()));
            if (type == null) {
                return;
            }
            if (!plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                plugin.getMessageService().send(player, "errors.warhead_disabled", ChatUi.CORAL);
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            if (rightClick) {
                if (type.isCrewed() || type.isInterceptor()) {
                    giveStarterKit(player, type, mode);
                } else {
                    Bukkit.getScheduler().runTask(plugin, () -> openAdminStrikeTargetMenu(player, type));
                }
            } else {
                UUID token = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_MISSILE, type, type.effectiveMode(mode), player.getUniqueId());
                RocketItemCatalog.giveOrDrop(player, plugin.getItemCatalog().createMissile(type, mode, token));
                player.sendMessage(Component.text(
                        tr(player, "✔ Issued missile: ", "✔ Выдана ракета: ")
                                + warheadName(player, type) + " (" + modeName(player, type.effectiveMode(mode)) + ").",
                        ChatUi.MINT
                ));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            return;
        }

        RocketItemCatalog cat = plugin.getItemCatalog();
        switch (action) {
            case "give:pad" -> {
                UUID token = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_LAUNCH_PAD, null, null, player.getUniqueId());
                RocketItemCatalog.giveOrDrop(player, cat.createLaunchPad(token));
                player.sendMessage(Component.text(tr(player, "✔ Issued Launch Pad.", "✔ Выдан Пусковой комплекс."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:designator" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createDesignator(null, null));
                player.sendMessage(Component.text(tr(player, "✔ Issued Laser Designator.", "✔ Выдан Лазерный целеуказатель."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:tablet" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createTablet(null));
                player.sendMessage(Component.text(tr(player, "✔ Issued Tactical Launch Tablet.", "✔ Выдан Тактический пульт пуска."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:shard" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createMeteorShard(4));
                player.sendMessage(Component.text(tr(player, "✔ Issued Orbital Meteor Shards (×4).", "✔ Выданы Осколки орбитального метеорита (×4)."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:jet_module" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createJetModule(plugin.getJetModuleMaxCharges()));
                player.sendMessage(Component.text(tr(player, "✔ Issued Ion Gravity Module.", "✔ Выдан Ионный грави-модуль."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:chute_pack" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createChutePack(plugin.getChutePackMaxCharges()));
                player.sendMessage(Component.text(tr(player, "✔ Issued Astronaut Chute Pack.", "✔ Выдан Парашютный ранец космонавта."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:gravity_grapple" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createGravityGrapple(plugin.getGrappleMaxCharges()));
                player.sendMessage(Component.text(tr(player, "✔ Issued Gravity Grapple Tether.", "✔ Выдан Гравитационный гарпун-трос."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:space_nectar" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createSpaceNectar(3));
                player.sendMessage(Component.text(tr(player, "✔ Issued Eden Space Nectar (×3).", "✔ Выдан Космический нектар «Эдема» (×3)."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:star_flare" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createStarFlare(plugin.getForgeStarFlareBundleAmount()));
                player.sendMessage(Component.text(tr(player, "✔ Issued Star Signal Flares.", "✔ Выданы Звёздные сигнальные ракеты."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "pad_or_tablet" -> {
                if (rightClick) {
                    RocketItemCatalog.giveOrDrop(player, cat.createTablet(null));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Tactical Launch Tablet.", "✔ Выдан Тактический пульт пуска."), ChatUi.MINT));
                } else {
                    UUID token = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_LAUNCH_PAD, null, null, player.getUniqueId());
                    RocketItemCatalog.giveOrDrop(player, cat.createLaunchPad(token));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Launch Pad.", "✔ Выдан Пусковой комплекс."), ChatUi.MINT));
                }
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "designator_or_shard" -> {
                if (rightClick) {
                    RocketItemCatalog.giveOrDrop(player, cat.createMeteorShard(4));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Orbital Meteor Shards (×4).", "✔ Выданы Осколки орбитального метеорита (×4)."), ChatUi.MINT));
                } else {
                    RocketItemCatalog.giveOrDrop(player, cat.createDesignator(null, null));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Laser Designator.", "✔ Выдан Лазерный целеуказатель."), ChatUi.MINT));
                }
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "jet_or_chute" -> {
                if (rightClick) {
                    RocketItemCatalog.giveOrDrop(player, cat.createChutePack(plugin.getChutePackMaxCharges()));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Astronaut Chute Pack.", "✔ Выдан Парашютный ранец космонавта."), ChatUi.MINT));
                } else {
                    RocketItemCatalog.giveOrDrop(player, cat.createJetModule(plugin.getJetModuleMaxCharges()));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Ion Gravity Module.", "✔ Выдан Ионный грави-модуль."), ChatUi.MINT));
                }
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "grapple_or_nectar" -> {
                if (rightClick) {
                    RocketItemCatalog.giveOrDrop(player, cat.createSpaceNectar(3));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Eden Space Nectar (×3).", "✔ Выдан Космический нектар «Эдема» (×3)."), ChatUi.MINT));
                } else {
                    RocketItemCatalog.giveOrDrop(player, cat.createGravityGrapple(plugin.getGrappleMaxCharges()));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Gravity Grapple Tether.", "✔ Выдан Гравитационный гарпун-трос."), ChatUi.MINT));
                }
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "scanner_or_flare" -> {
                if (rightClick) {
                    RocketItemCatalog.giveOrDrop(player, cat.createStarFlare(plugin.getForgeStarFlareBundleAmount()));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Star Signal Flares.", "✔ Выданы Звёздные сигнальные ракеты."), ChatUi.MINT));
                } else {
                    RocketItemCatalog.giveOrDrop(player, cat.createAstroScanner());
                    player.sendMessage(Component.text(tr(player, "✔ Issued Astro Scanner.", "✔ Выдан Космический сканер."), ChatUi.MINT));
                }
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "forge_or_atlas" -> {
                if (rightClick) {
                    Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
                } else {
                    Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
                }
            }
            case "beacons_dual" -> {
                if (rightClick) {
                    RocketItemCatalog.giveOrDrop(player, cat.createEvacBeacon());
                    player.sendMessage(Component.text(tr(player, "✔ Issued Evacuation Landing Beacon.", "✔ Выдан Посадочный маяк эвакуации."), ChatUi.MINT));
                    plugin.getSoundUtil().playUiSuccess(player);
                } else {
                    UUID token = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_CARGO_BEACON, null, null, player.getUniqueId());
                    RocketItemCatalog.giveOrDrop(player, cat.createCargoBeacon(token));
                    player.sendMessage(Component.text(tr(player, "✔ Issued Orbital Cargo Beacon.", "✔ Выдан Маяк орбитальной доставки."), ChatUi.MINT));
                    plugin.getSoundUtil().playUiSuccess(player);
                }
            }
            case "give:cargo_beacon" -> {
                UUID token = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_CARGO_BEACON, null, null, player.getUniqueId());
                RocketItemCatalog.giveOrDrop(player, cat.createCargoBeacon(token));
                player.sendMessage(Component.text(tr(player, "✔ Issued Orbital Cargo Beacon.", "✔ Выдан Маяк орбитальной доставки."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "give:evac_beacon" -> {
                RocketItemCatalog.giveOrDrop(player, cat.createEvacBeacon());
                player.sendMessage(Component.text(tr(player, "✔ Issued Evacuation Landing Beacon.", "✔ Выдан Посадочный маяк эвакуации."), ChatUi.MINT));
                plugin.getSoundUtil().playUiSuccess(player);
            }
            case "mode_or_kit" -> {
                if (rightClick) {
                    giveStarterKit(player, WarheadClass.SPACECRAFT, mode);
                } else {
                    ImpactMode next = mode.next();
                    adminSelectedMode.put(player.getUniqueId(), next);
                    Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
                }
            }
            case "toggle_mode" -> {
                ImpactMode next = mode.next();
                adminSelectedMode.put(player.getUniqueId(), next);
                Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
            }
            case "give_kit" -> giveStarterKit(player, WarheadClass.SPACECRAFT, mode);
            case "space_station" -> {
                player.closeInventory();
                if (rightClick) {
                    plugin.getSpaceOrbitManager().rebuildOrbitalSector(player);
                } else {
                    plugin.getSpaceOrbitManager().teleportAdminToStation(player);
                }
            }
            case "open_pads" -> Bukkit.getScheduler().runTask(plugin, () -> openPadsList(player));
            case "open_forge" -> Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            case "open_bridge" -> Bukkit.getScheduler().runTask(plugin, () -> openStationBridgeMenu(player));
            case "bridge_or_observatory" -> {
                if (rightClick) {
                    Bukkit.getScheduler().runTask(plugin, () -> openObservatoryMenu(player));
                } else {
                    Bukkit.getScheduler().runTask(plugin, () -> openStationBridgeMenu(player));
                }
            }
            case "scanner_or_atlas" -> {
                if (rightClick) {
                    Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
                } else {
                    RocketItemCatalog.giveOrDrop(player, cat.createAstroScanner());
                    player.sendMessage(Component.text(tr(player, "✔ Issued Astro Scanner.", "✔ Выдан Космический сканер."), ChatUi.MINT));
                    plugin.getSoundUtil().playUiSuccess(player);
                }
            }
            case "undo_snapshots" -> {
                if (rightClick) {
                    plugin.getWarheadEngine().rollbackAll(player);
                } else {
                    plugin.getWarheadEngine().rollbackLatest(player);
                }
                Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
            }
            case "undo_last" -> {
                plugin.getWarheadEngine().rollbackLatest(player);
                Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
            }
            case "undo_all" -> {
                plugin.getWarheadEngine().rollbackAll(player);
                Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
            }
            case "abort_or_reload" -> {
                if (rightClick) {
                    plugin.reloadPluginConfig();
                    plugin.getMessageService().send(player, "commands.reloaded", ChatUi.MINT);
                    plugin.getSoundUtil().playUiSuccess(player);
                    Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
                } else {
                    plugin.getLaunchPadManager().abortAllCountdowns();
                    plugin.getFlightEngine().abortAllFlights();
                    player.sendMessage(Component.text(
                            tr(player, "✔ All active countdowns and flights aborted.", "✔ Все активные отсчёты и полёты прерваны."),
                            ChatUi.GOLD
                    ));
                    plugin.getSoundUtil().playUiSuccess(player);
                    Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
                }
            }
            case "abort_all" -> {
                plugin.getLaunchPadManager().abortAllCountdowns();
                plugin.getFlightEngine().abortAllFlights();
                player.sendMessage(Component.text(
                        tr(player, "✔ All active countdowns and flights aborted.", "✔ Все активные отсчёты и полёты прерваны."),
                        ChatUi.GOLD
                ));
                plugin.getSoundUtil().playUiSuccess(player);
                Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
            }
            case "reload" -> {
                plugin.reloadPluginConfig();
                plugin.getMessageService().send(player, "commands.reloaded", ChatUi.MINT);
                plugin.getSoundUtil().playUiSuccess(player);
                Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
            }
            default -> {}
        }
    }

    private void giveStarterKit(Player player, WarheadClass rocketType, ImpactMode mode) {
        UUID padTok = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_LAUNCH_PAD, null, null, player.getUniqueId());
        UUID misTok = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_MISSILE, rocketType, rocketType.effectiveMode(mode), player.getUniqueId());
        RocketItemCatalog cat = plugin.getItemCatalog();
        RocketItemCatalog.giveOrDrop(player, cat.createLaunchPad(padTok));
        RocketItemCatalog.giveOrDrop(player, cat.createDesignator(null, null));
        RocketItemCatalog.giveOrDrop(player, cat.createTablet(null));
        RocketItemCatalog.giveOrDrop(player, cat.createMissile(rocketType, mode, misTok));
        player.sendMessage(Component.text(
                tr(player,
                        "✔ Issued full launch kit: pad, laser designator, tablet & " + warheadShort(player, rocketType) + ".",
                        "✔ Выдан полный комплект: стол, целеуказатель, пульт и " + warheadShort(player, rocketType) + "."),
                ChatUi.MINT
        ));
        plugin.getSoundUtil().playUiSuccess(player);
    }

    private void handlePadMenuClick(Player player, String padId, String action, boolean rightClick) {
        if (padId == null) {
            return;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.closeInventory();
            player.sendMessage(Component.text(
                    tr(player, "✖ That launch pad no longer exists.", "✖ Пусковой стол больше не существует."),
                    ChatUi.CORAL
            ));
            return;
        }

        switch (action) {
            case "open_load" -> {
                if (!canManagePad(player, pad)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Only the pad owner or an administrator can load this pad.",
                                    "✖ Заряжать этот стол может только его владелец или администратор."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> openMissileLoadMenu(player, padId));
            }
            case "loaded_missile" -> {
                if (rightClick) {
                    if (!canManagePad(player, pad)) {
                        player.sendMessage(Component.text(
                                tr(player,
                                        "✖ Only the pad owner or an administrator can unload this pad.",
                                        "✖ Разряжать этот стол может только его владелец или администратор."),
                                ChatUi.CORAL
                        ));
                        plugin.getSoundUtil().playUiError(player);
                        return;
                    }
                    plugin.getLaunchPadManager().unloadMissile(player, padId);
                    Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
                }
            }
            case "toggle_ride" -> {
                plugin.getLaunchPadManager().toggleCrewOrRider(player, padId);
                Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
            }
            case "toggle_abm" -> {
                if (!canManagePad(player, pad)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Only the pad owner or an administrator can toggle ABM mode.",
                                    "✖ Настраивать режим ПВО может только владелец стола или администратор."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                plugin.getLaunchPadManager().setPadAutoDefense(player, padId, !pad.autoDefense());
                Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
            }
            case "target_player" -> {
                if (!canManagePad(player, pad)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Only the pad owner or an administrator can aim this pad.",
                                    "✖ Наводить этот стол может только его владелец или администратор."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> openTargetPlayerMenu(player, padId));
            }
            case "target_coords" -> {
                if (!canManagePad(player, pad)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Only the pad owner or an administrator can aim this pad.",
                                    "✖ Наводить этот стол может только его владелец или администратор."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                openCoordsInput(player, padId);
            }
            case "cycle_pad_mode" -> {
                if (plugin.isAdmin(player)) {
                    plugin.getLaunchPadManager().setPadImpactMode(padId, pad.impactMode().next());
                    Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
                }
            }
            case "launch" -> {
                player.closeInventory();
                plugin.getLaunchPadManager().startLaunchSequence(player, padId);
            }
            case "pickup_pad" -> {
                if (!canManagePad(player, pad)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Only the pad owner or an administrator can dismantle this pad.",
                                    "✖ Демонтировать этот стол может только его владелец или администратор."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                player.closeInventory();
                plugin.getLaunchPadManager().pickupPad(player, padId);
            }
            case "orbit_transfer" -> {
                player.closeInventory();
                plugin.getCommandController().handleOrbitTransferRequest(player, false);
            }
            default -> {}
        }
    }

    private void handleMissileLoadClick(Player player, String padId, String action) {
        if (padId == null) {
            return;
        }
        if (action.startsWith("load_admin:") && plugin.isAdmin(player)) {
            WarheadClass type = WarheadClass.fromId(action.substring("load_admin:".length()));
            if (type == null) {
                return;
            }
            if (!plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                plugin.getMessageService().send(player, "errors.warhead_disabled", ChatUi.CORAL);
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            ImpactMode eff = type.effectiveMode(getAdminMode(player));
            plugin.getLaunchPadManager().loadMissile(player, padId, type, eff, null);
            Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
            return;
        }
        if (action.startsWith("load_inv:")) {
            int invSlot;
            try {
                invSlot = Integer.parseInt(action.substring("load_inv:".length()));
            } catch (NumberFormatException ignored) {
                return;
            }
            ItemStack st = player.getInventory().getItem(invSlot);
            RocketItemCatalog cat = plugin.getItemCatalog();
            if (!cat.isMissile(st)) {
                player.sendMessage(Component.text(
                        tr(player, "✖ That missile item was moved. Please try again.", "✖ Предмет ракеты был перемещён. Попробуйте снова."),
                        ChatUi.CORAL
                ));
                Bukkit.getScheduler().runTask(plugin, () -> openMissileLoadMenu(player, padId));
                return;
            }
            WarheadClass type = cat.getRocketType(st);
            if (type == null || !plugin.getConfigService().getWarheadCatalog().isEnabled(type)) {
                plugin.getMessageService().send(player, "errors.warhead_disabled", ChatUi.CORAL);
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            ImpactMode mode = cat.getImpactMode(st);
            UUID tokenId = cat.getTokenId(st);
            if (!plugin.isAdmin(player)) {
                if (plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
                    player.sendMessage(Component.text(
                            tr(player, "✖ Loading missiles is disabled in Creative mode.", "✖ Нельзя заряжать ракеты в творческом режиме."),
                            ChatUi.CORAL
                    ));
                    return;
                }
                if (tokenId == null || !plugin.getDataStore().isTokenValidAndUnused(tokenId, RocketItemCatalog.KIND_MISSILE)) {
                    player.sendMessage(Component.text(
                            tr(player, "✖ This missile instance is invalid or already consumed.", "✖ Этот экземпляр ракеты уже использован или недействителен."),
                            ChatUi.CORAL
                    ));
                    return;
                }
            }
            RocketDataStore.PadRecord before = plugin.getDataStore().getPad(padId);
            if (before == null) {
                player.closeInventory();
                player.sendMessage(Component.text(
                        tr(player, "✖ That launch pad no longer exists.", "✖ Пусковой стол больше не существует."),
                        ChatUi.CORAL
                ));
                return;
            }
            if (!canManagePad(player, before)) {
                player.closeInventory();
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ Only the pad owner or an administrator can load this pad.",
                                "✖ Заряжать этот стол может только его владелец или администратор."),
                        ChatUi.CORAL
                ));
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            if (before.loadedRocket() != null) {
                player.sendMessage(Component.text(
                        tr(player, "✖ Unload the currently mounted missile first.", "✖ Сначала разрядите уже установленную на стол ракету."),
                        ChatUi.CORAL
                ));
                Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
                return;
            }
            if (plugin.getLaunchPadManager().loadMissile(player, padId, type, mode, tokenId)) {
                if (st.getAmount() > 1) {
                    st.setAmount(st.getAmount() - 1);
                    player.getInventory().setItem(invSlot, st);
                } else {
                    player.getInventory().setItem(invSlot, null);
                }
            }
            Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
        }
    }

    private void handleAstroForgeClick(Player player, String action) {
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            player.closeInventory();
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        boolean isAdmin = plugin.isAdmin(player);
        if (!isAdmin && !plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.closeInventory();
            player.sendMessage(Component.text(
                    tr(player, "✖ You have left the Orbital Station.", "✖ Вы покинули Орбитальную станцию."),
                    ChatUi.CORAL
            ));
            return;
        }
        if (!isAdmin && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
            player.closeInventory();
            return;
        }

        RocketItemCatalog cat = plugin.getItemCatalog();
        switch (action) {
            case "forge:jet" -> {
                int cost = plugin.getForgeCostJetModule();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createJetModule(plugin.getJetModuleMaxCharges()));
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(tr(player, "✔ Synthesized Ion Gravity Module!", "✔ Синтезирован Ионный грави-модуль!"), ChatUi.MINT));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:chute" -> {
                int cost = plugin.getForgeCostChutePack();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createChutePack(plugin.getChutePackMaxCharges()));
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(tr(player, "✔ Synthesized Astronaut Chute Pack!", "✔ Синтезирован Парашютный ранец космонавта!"), ChatUi.MINT));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:grapple" -> {
                int cost = plugin.getForgeCostGrapple();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createGravityGrapple(plugin.getGrappleMaxCharges()));
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(tr(player, "✔ Synthesized Gravity Grapple Tether!", "✔ Синтезирован Гравитационный гарпун-трос!"), ChatUi.MINT));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:flare" -> {
                int cost = plugin.getForgeCostStarFlare();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                int amt = plugin.getForgeStarFlareBundleAmount();
                RocketItemCatalog.giveOrDrop(player, cat.createStarFlare(amt));
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(
                        tr(player, "✔ Synthesized Star Signal Flares (×" + amt + ")!", "✔ Синтезированы Звёздные сигнальные ракеты (×" + amt + ")!"),
                        ChatUi.MINT
                ));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:beacon" -> {
                int cost = plugin.getForgeCostCargoBeacon();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                UUID token = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_CARGO_BEACON, null, null, player.getUniqueId());
                RocketItemCatalog.giveOrDrop(player, cat.createCargoBeacon(token));
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(tr(player, "✔ Synthesized Orbital Cargo Beacon!", "✔ Синтезирован Маяк орбитальной доставки!"), ChatUi.MINT));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:evac" -> {
                int cost = plugin.getForgeCostEvacBeacon();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createEvacBeacon());
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(tr(player, "✔ Synthesized Evacuation Landing Beacon!", "✔ Синтезирован Посадочный маяк эвакуации!"), ChatUi.MINT));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:scanner" -> {
                int cost = plugin.getForgeCostAstroScanner();
                if (!cat.consumeMeteorShards(player, cost)) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createAstroScanner());
                plugin.getDataStore().incrementGadgetsCrafted(player.getUniqueId());
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(tr(player, "✔ Synthesized Astro Scanner!", "✔ Синтезирован Космический сканер!"), ChatUi.MINT));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            case "forge:atlas" -> Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
            case "forge:recharge" -> {
                int cost = plugin.getForgeCostRecharge();
                if (cat.countMeteorShards(player) < cost) {
                    sendNotEnoughShards(player, cost);
                    return;
                }
                ItemStack targetGadget = findDepletedGadget(player, cat);
                if (targetGadget == null) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "⚠ No Gravity Module, Chute Pack, or Gravity Grapple in your inventory needs recharging.",
                                    "⚠ В вашем инвентаре нет грави-модулей, ранцев или гарпунов, требующих подзарядки."),
                            ChatUi.GOLD
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!cat.consumeMeteorShards(player, cost)) {
                    return;
                }
                cat.rechargeFull(targetGadget);
                plugin.getSoundUtil().playForgeCraft(player);
                player.sendMessage(Component.text(
                        tr(player, "✔ Cosmic module power cells restored to 100%!", "✔ Энергоячейки космического модуля полностью восстановлены!"),
                        ChatUi.MINT
                ));
                Bukkit.getScheduler().runTask(plugin, () -> openAstroForgeMenu(player));
            }
            default -> {}
        }
    }

    private void sendNotEnoughShards(Player player, int cost) {
        player.sendMessage(Component.text(
                tr(player,
                        "✖ Not enough Orbital Meteor Shards (requires " + cost + ").",
                        "✖ Недостаточно осколков орбитального метеорита (нужно " + cost + " шт.)."),
                ChatUi.CORAL
        ));
        plugin.getSoundUtil().playUiError(player);
    }

    private static ItemStack findDepletedGadget(Player player, RocketItemCatalog cat) {
        ItemStack[] storage = player.getInventory().getStorageContents();
        for (ItemStack st : storage) {
            if (cat.isRechargeableGadget(st) && cat.getCharges(st) < cat.getMaxCharges(st)) {
                return st;
            }
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        if (cat.isRechargeableGadget(off) && cat.getCharges(off) < cat.getMaxCharges(off)) {
            return off;
        }
        return null;
    }

    private void handleCargoRecipientClick(Player sender, String action) {
        if (!action.startsWith("cargo_to:")) {
            return;
        }
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(sender)
                || plugin.getRestrictionAdapter().isRestrictedCreative(sender)) {
            sender.closeInventory();
            return;
        }
        UUID recUuid = parseUuid(action.substring("cargo_to:".length()));
        Player recipient = recUuid != null ? Bukkit.getPlayer(recUuid) : null;
        if (!isEligibleCargoRecipient(recipient) || (!plugin.isAdmin(sender) && isVanished(recipient))) {
            sender.sendMessage(Component.text(
                    tr(sender,
                            "✖ Selected recipient left the survival world or went offline.",
                            "✖ Выбранный получатель покинул мир выживания или вышел из сети."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(sender);
            Bukkit.getScheduler().runTask(plugin, () -> openCargoPodSendMenu(sender));
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> openCargoLoadMenu(sender, recipient));
    }

    private void handleCargoLoadButton(Player sender, RocketGuiHolder holder, String action) {
        if ("close".equals(action)) {
            evacuateCargoHolder(sender, holder);
            sender.closeInventory();
            plugin.getSoundUtil().playUiClick(sender);
            return;
        }
        if ("back:cargo_recipient".equals(action) || "cargo_change_recipient".equals(action)) {
            evacuateCargoHolder(sender, holder);
            Bukkit.getScheduler().runTask(plugin, () -> openCargoPodSendMenu(sender));
            return;
        }
        if (!"cargo_dispatch".equals(action) || holder.cargoHandled) {
            return;
        }

        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(sender)
                || plugin.getRestrictionAdapter().isRestrictedCreative(sender)) {
            evacuateCargoHolder(sender, holder);
            sender.closeInventory();
            sender.sendMessage(Component.text(
                    tr(sender,
                            "✖ Cargo dispatch cancelled — items returned to your inventory.",
                            "✖ Отправка груза прервана — вещи возвращены в инвентарь."),
                    ChatUi.CORAL
            ));
            return;
        }

        UUID recUuid = holder.cargoRecipientUuid();
        Player recipient = recUuid != null ? Bukkit.getPlayer(recUuid) : null;
        if (!isEligibleCargoRecipient(recipient) || (!plugin.isAdmin(sender) && isVanished(recipient))) {
            evacuateCargoHolder(sender, holder);
            sender.closeInventory();
            sender.sendMessage(Component.text(
                    tr(sender,
                            "✖ Recipient " + holder.cargoRecipientName() + " is unavailable — your items were returned.",
                            "✖ Получатель " + holder.cargoRecipientName() + " недоступен — ваши вещи возвращены."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(sender);
            return;
        }

        Location recLoc = recipient.getLocation();
        World recWorld = recLoc.getWorld();
        WorldBorder border = recWorld != null ? recWorld.getWorldBorder() : null;
        if (recWorld == null || (border != null && !border.isInside(recLoc))) {
            evacuateCargoHolder(sender, holder);
            sender.closeInventory();
            sender.sendMessage(Component.text(
                    tr(sender,
                            "✖ Cannot drop a cargo pod outside the world border.",
                            "✖ Невозможно сбросить капсулу за пределы границы мира."),
                    ChatUi.CORAL
            ));
            return;
        }

        Inventory inv = holder.getInventory();
        List<ItemStack> payload = new ArrayList<>();
        for (int slot : CARGO_INPUT_SLOTS) {
            ItemStack st = inv.getItem(slot);
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                payload.add(st.clone());
            }
        }
        if (payload.isEmpty()) {
            sender.sendMessage(Component.text(
                    tr(sender,
                            "⚠ Place at least one item in the central cargo bay row.",
                            "⚠ Положите хотя бы один предмет в центральный ряд грузового шлюза."),
                    ChatUi.GOLD
            ));
            plugin.getSoundUtil().playUiError(sender);
            return;
        }

        // Atomically mark bay handled and clear input slots BEFORE closing to prevent any double return
        holder.cargoHandled = true;
        for (int slot : CARGO_INPUT_SLOTS) {
            inv.setItem(slot, null);
        }

        Location dropTarget = recLoc.clone().add(1.5, 0.0, 1.5);
        if (border != null && !border.isInside(dropTarget)) {
            dropTarget = recLoc.clone();
        }
        RocketDataStore.CargoDelivery delivery = plugin.getDataStore().createCargoDelivery(
                sender.getUniqueId(),
                sender.getName(),
                recipient.getUniqueId(),
                recipient.getName(),
                dropTarget,
                payload
        );
        sender.closeInventory();

        if (delivery == null) {
            for (ItemStack st : payload) {
                RocketItemCatalog.giveOrDrop(sender, st);
            }
            sender.sendMessage(Component.text(
                    tr(sender,
                            "✖ Failed to seal cargo pod — items returned.",
                            "✖ Не удалось запечатать капсулу — предметы возвращены."),
                    ChatUi.CORAL
            ));
            return;
        }

        plugin.getFlightEngine().startCargoPodDrop(delivery, dropTarget);
        plugin.getSoundUtil().playStage(sender.getLocation(), 24.0);
        sender.sendMessage(ChatUi.header("", tr(sender, "Cargo Airlock", "Грузовой шлюз"), tr(sender, "Pod Dispatched", "Капсула отправлена")));
        sender.sendMessage(ChatUi.rail(tr(sender, "Recipient", "Получатель"), recipient.getName(), ChatUi.MINT));
        sender.sendMessage(ChatUi.rail(tr(sender, "Stacks", "Грузомест"), payload.size() + tr(sender, " stacks", " шт."), ChatUi.GOLD));

        if (!sender.getUniqueId().equals(recipient.getUniqueId())) {
            recipient.sendMessage(ChatUi.header(
                    "",
                    tr(recipient, "Orbital Delivery", "Орбитальная доставка"),
                    tr(recipient, plugin.getStationName() + " Station", "Станция «" + plugin.getStationName() + "»")
            ));
            recipient.sendMessage(ChatUi.rail(tr(recipient, "Sender", "Отправитель"), sender.getName(), ChatUi.CYAN));
            recipient.sendMessage(ChatUi.rail(
                    tr(recipient, "Touchdown", "Посадка"),
                    tr(recipient, "A 3D orbital cargo pod is descending on a parachute to your beacon!",
                            "К вам спускается грузовая 3D-капсула на парашюте!"),
                    ChatUi.MINT
            ));
            plugin.getSoundUtil().playLock(recipient, recipient.getLocation());
        }
    }

    private void handleStationBridgeClick(Player player, String action) {
        boolean isAdmin = plugin.isAdmin(player);
        if (!isAdmin && !plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.closeInventory();
            return;
        }

        switch (action) {
            case "bridge:salute" -> {
                long now = System.currentTimeMillis();
                long cdMs = plugin.getBridgeSaluteCooldownSeconds() * 1000L;
                long rem = (lastBridgeSaluteMs + cdMs) - now;
                if (rem > 0L && !isAdmin) {
                    long remSec = (rem + 999L) / 1000L;
                    player.sendMessage(Component.text(
                            tr(player,
                                    "⚠ Orbital Salute is recharging for " + remSec + "s.",
                                    "⚠ Орбитальный салют перезаряжается ещё " + remSec + " сек."),
                            ChatUi.GOLD
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                lastBridgeSaluteMs = now;
                player.closeInventory();
                fireOrbitalSalute(player);
            }
            case "bridge:atlas" -> Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
            case "bridge:cargo" -> {
                if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ The Cargo Airlock only operates directly aboard the Orbital Station.",
                                    "✖ Грузовой шлюз работает только непосредственно на станции."),
                            ChatUi.CORAL
                    ));
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> openCargoPodSendMenu(player));
            }
            case "bridge:admin" -> {
                if (isAdmin) {
                    Bukkit.getScheduler().runTask(plugin, () -> openAdminPanel(player));
                }
            }
            default -> {}
        }
    }

    private void handleOrbitAtlasClick(Player player, String action) {
        boolean isAdmin = plugin.isAdmin(player);
        boolean inOrbit = plugin.getSpaceOrbitManager().isInOrbitWorld(player);
        RocketItemCatalog cat = plugin.getItemCatalog();
        RocketDataStore store = plugin.getDataStore();

        switch (action) {
            case "atlas:get_scanner" -> {
                if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
                    player.closeInventory();
                    plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!inOrbit && !isAdmin) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ The free Astro Scanner can only be claimed aboard the Orbital Station.",
                                    "✖ Бесплатный Космический сканер выдаётся только на борту Орбитальной станции."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!isAdmin && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Claiming orbital gear is disabled in Creative mode.",
                                    "✖ Получение снаряжения недоступно в творческом режиме."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!isAdmin && cat.hasAstroScanner(player)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "▸ You already carry an Astro Scanner in your inventory.",
                                    "▸ Космический сканер уже находится в вашем инвентаре."),
                            ChatUi.GOLD
                    ));
                    plugin.getSoundUtil().playUiClick(player);
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createAstroScanner());
                plugin.getSoundUtil().playScannerPing(player, true);
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ You received an Astro Scanner. Right-click in Orbit to scan landmarks and Frontier signals!",
                                "✔ Вы получили Космический сканер. Нажимайте ПКМ в секторе Орбиты для изучения объектов!"),
                        ChatUi.MINT
                ));
                Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
            }
            case "atlas:claim_reward" -> {
                if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
                    player.closeInventory();
                    plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!isAdmin && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Claiming the explorer reward is disabled in Creative mode.",
                                    "✖ Получение награды исследователя недоступно в творческом режиме."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                World claimWorld = player.getWorld();
                if (!isAdmin && !inOrbit && (claimWorld == null || plugin.isWorldBlockedForPads(claimWorld.getName()))) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ You can only claim the Atlas reward in a survival world or aboard the Orbital Station.",
                                    "✖ Забрать награду Атласа можно только в мире выживания или на Орбитальной станции."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                int total = RocketDataStore.OrbitLandmark.totalCount();
                if (store.getDiscoveredLandmarkCount(player.getUniqueId()) < total) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Discover all " + total + " orbital landmarks first.",
                                    "✖ Сначала изучите все " + total + " космических объектов Орбиты."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!store.markAtlasCompletionClaimed(player.getUniqueId())) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "▸ You have already claimed the Orbit Atlas completion reward.",
                                    "▸ Награда за завершение Атласа Орбиты уже получена ранее."),
                            ChatUi.GOLD
                    ));
                    Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
                    return;
                }
                RocketItemCatalog.giveOrDrop(player, cat.createGravityGrapple(plugin.getGrappleMaxCharges()));
                RocketItemCatalog.giveOrDrop(player, cat.createMeteorShard(4));
                RocketItemCatalog.giveOrDrop(player, cat.createStarFlare(3));
                plugin.getSoundUtil().playForgeCraft(player);
                plugin.getSoundUtil().playMonolithChord(player.getLocation(), 28.0, 1.35f);
                player.showTitle(Title.title(
                        Component.text(tr(player, "✧ Orbit Atlas Complete", "✧ Атлас Орбиты завершён"), ChatUi.GOLD),
                        Component.text(
                                tr(player,
                                        "You discovered all " + total + " orbital landmarks!",
                                        "Вы изучили все " + total + " космических объектов Орбиты!"),
                                ChatUi.CYAN
                        ),
                        Title.Times.times(Duration.ofMillis(350), Duration.ofSeconds(3), Duration.ofMillis(700))
                ));
                player.sendMessage(ChatUi.header(
                        "",
                        tr(player, "Orbit Atlas Complete", "Атлас Орбиты завершён"),
                        tr(player, "Master Explorer", "Мастер-исследователь")
                ));
                player.sendMessage(ChatUi.rail(
                        tr(player, "Reward", "Награда"),
                        tr(player, "Gravity Grapple + 4 Meteor Shards + 3 Star Flares",
                                "Гравитационный гарпун + 4 осколка + 3 Звёздные ракеты"),
                        ChatUi.MINT
                ));
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!online.equals(player)) {
                        online.sendMessage(ChatUi.rail(
                                tr(online, "Pathfinder", "Первооткрыватель"),
                                tr(online,
                                        player.getName() + " completed the Orbit Explorer Atlas (" + total + "/" + total + ")!",
                                        player.getName() + " полностью исследовал Атлас Орбиты (" + total + "/" + total + ")!"),
                                ChatUi.GOLD
                        ));
                    }
                }
                Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
            }
            case "atlas:race_info" -> {
                player.closeInventory();
                RocketCommandController.sendRaceLeaderboard(plugin, player);
                plugin.getSoundUtil().playUiClick(player);
            }
            default -> {}
        }
    }

    private void handleObservatoryClick(Player player, String action) {
        if (!plugin.getRestrictionAdapter().isAuthenticated(player)) {
            player.closeInventory();
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return;
        }
        boolean isAdmin = plugin.isAdmin(player);
        boolean inOrbit = plugin.getSpaceOrbitManager().isInOrbitWorld(player);
        if (!isAdmin && !inOrbit) {
            player.closeInventory();
            player.sendMessage(Component.text(
                    tr(player, "✖ You have left the Mirror Observatory.", "✖ Вы покинули Обсерваторию «Зеркало»."),
                    ChatUi.CORAL
            ));
            return;
        }

        switch (action) {
            case "obs:atlas" -> Bukkit.getScheduler().runTask(plugin, () -> openOrbitAtlasMenu(player));
            case "obs:meteor_shower" -> {
                if (!isAdmin && plugin.getRestrictionAdapter().isRestrictedCreative(player)) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Triggering the meteor shower is disabled in Creative mode.",
                                    "✖ Запуск звездопада недоступен в творческом режиме."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                RocketDataStore store = plugin.getDataStore();
                long now = System.currentTimeMillis();
                if (!isAdmin) {
                    long playerRem = store.getActivityCooldownRemainingMillis(player.getUniqueId(), ACTIVITY_OBSERVATORY_SHOWER);
                    long globalRem = Math.max(0L, (lastObservatoryShowerMs + GLOBAL_SHOWER_ANTI_OVERLAP_MS) - now);
                    long rem = Math.max(playerRem, globalRem);
                    if (rem > 0L) {
                        player.sendMessage(Component.text(
                                tr(player,
                                        "⚠ Orbital meteor shower is recharging for " + formatDurationShort(player, rem) + ".",
                                        "⚠ Орбитальный звездопад перезаряжается ещё " + formatDurationShort(player, rem) + "."),
                                ChatUi.GOLD
                        ));
                        plugin.getSoundUtil().playUiError(player);
                        return;
                    }
                }

                World targetWorld = Bukkit.getWorld(plugin.getBridgeSaluteWorldName());
                if (targetWorld == null || targetWorld.getPlayers().isEmpty()) {
                    World survival = resolveMainSurvivalWorld();
                    if (survival != null && !survival.getPlayers().isEmpty()) {
                        targetWorld = survival;
                    } else if (targetWorld == null) {
                        targetWorld = survival;
                    }
                }
                if (targetWorld == null) {
                    player.sendMessage(Component.text(
                            tr(player,
                                    "✖ Target world for the meteor shower is currently unloaded.",
                                    "✖ Целевой мир для звездопада сейчас не загружен."),
                            ChatUi.CORAL
                    ));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }

                lastObservatoryShowerMs = now;
                if (!isAdmin) {
                    store.setActivityCooldown(
                            player.getUniqueId(),
                            ACTIVITY_OBSERVATORY_SHOWER,
                            plugin.getObservatoryShowerCooldownMinutes() * 60_000L
                    );
                }
                Location center = targetWorld.getSpawnLocation().clone().add(0.5, 0.0, 0.5);
                player.closeInventory();
                plugin.getFlightEngine().triggerMeteorShowerOverWorld(targetWorld, center, player);
                plugin.getSoundUtil().playMonolithChord(player.getLocation(), 32.0, 1.25f);
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Orbital meteor shower launched over world " + targetWorld.getName() + "!",
                                "✔ Орбитальный метеоритный дождь запущен над миром " + targetWorld.getName() + "!"),
                        ChatUi.MINT
                ));
            }
            default -> {}
        }
    }

    private void fireOrbitalSalute(Player sender) {
        String station = plugin.getStationName();
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(ChatUi.header(
                    "",
                    tr(p, "Signal From Orbit", "Сигнал с орбиты"),
                    tr(p, station + " Station", "Станция «" + station + "»")
            ));
            p.sendMessage(ChatUi.rail(
                    tr(p, "Astronaut", "Космонавт"),
                    tr(p,
                            sender.getName() + " sends greetings to the whole server from orbit!",
                            sender.getName() + " передаёт привет всему серверу с орбиты!"),
                    ChatUi.CYAN
            ));
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.85f, 1.35f);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.55f, 1.45f);
        }

        World saluteWorld = Bukkit.getWorld(plugin.getBridgeSaluteWorldName());
        if (saluteWorld == null) {
            saluteWorld = resolveMainSurvivalWorld();
        }
        if (saluteWorld != null && !saluteWorld.getPlayers().isEmpty()) {
            Location sp = saluteWorld.getSpawnLocation().clone().add(0.5, 28.0, 0.5);
            if (saluteWorld.isChunkLoaded(sp.getBlockX() >> 4, sp.getBlockZ() >> 4)) {
                plugin.getWarheadEngine().detonate(WarheadClass.SUPERNOVA, ImpactMode.SAFE, sp, sender);
            }
        }
    }

    private void handleTargetPlayerClick(Player player, String padId, String action) {
        if (padId == null || !action.startsWith("pick_player:")) {
            return;
        }
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            player.closeInventory();
            player.sendMessage(Component.text(
                    tr(player, "✖ That launch pad no longer exists.", "✖ Пусковой стол больше не существует."),
                    ChatUi.CORAL
            ));
            return;
        }
        if (!canManagePad(player, pad)) {
            player.closeInventory();
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Only the pad owner or an administrator can aim this pad.",
                            "✖ Наводить этот стол может только его владелец или администратор."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        UUID targetUuid = parseUuid(action.substring("pick_player:".length()));
        Player target = targetUuid != null ? Bukkit.getPlayer(targetUuid) : null;
        if (target == null || !target.isOnline() || (!plugin.isAdmin(player) && isVanished(target))) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Selected player is currently unavailable.", "✖ Выбранный игрок сейчас недоступен."),
                    ChatUi.CORAL
            ));
            Bukkit.getScheduler().runTask(plugin, () -> openTargetPlayerMenu(player, padId));
            return;
        }
        if (!target.getWorld().getName().equals(pad.worldName())) {
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Player \"" + target.getName() + "\" is in a different world.",
                            "✖ Игрок «" + target.getName() + "» находится в другом мире."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            Bukkit.getScheduler().runTask(plugin, () -> openTargetPlayerMenu(player, padId));
            return;
        }
        plugin.getLaunchPadManager().setPadTargetPlayer(padId, target);
        player.sendMessage(Component.text(
                tr(player,
                        "✔ Launch pad locked onto player " + target.getName() + ".",
                        "✔ Пусковой стол наведён на игрока " + target.getName() + "."),
                ChatUi.MINT
        ));
        plugin.getSoundUtil().playLock(player, target.getLocation());
        Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
    }

    private void handleStrikeTargetClick(Player player, WarheadClass strikeType, String action) {
        if (!plugin.isAdmin(player) || strikeType == null) {
            return;
        }
        if (!plugin.getConfigService().getWarheadCatalog().isEnabled(strikeType)) {
            plugin.getMessageService().send(player, "errors.warhead_disabled", ChatUi.CORAL);
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        ImpactMode eff = strikeType.effectiveMode(getAdminMode(player));

        if ("strike_here".equals(action)) {
            player.closeInventory();
            plugin.getFlightEngine().launchOrbitalStrike(player, strikeType, eff, player.getLocation(), null);
            player.sendMessage(Component.text(
                    tr(player,
                            "✔ Orbital strike " + warheadShort(player, strikeType) + " called on your position.",
                            "✔ Орбитальный удар " + warheadShort(player, strikeType) + " вызван на вашу позицию."),
                    ChatUi.GOLD
            ));
            plugin.getSoundUtil().playUiSuccess(player);
            return;
        }
        if ("strike_coords".equals(action)) {
            Location loc = player.getLocation();
            String worldName = loc.getWorld() != null ? loc.getWorld().getName() : plugin.getMainSurvivalWorldName();
            requestCoords(
                    player,
                    new PendingCoordInput(CoordPurpose.ADMIN_STRIKE, null, strikeType, eff, worldName, 0L),
                    tr(player, "Strike " + warheadShort(player, strikeType), "Удар " + warheadShort(player, strikeType)),
                    loc.getBlockX(),
                    loc.getBlockZ()
            );
            return;
        }
        if (action.startsWith("pick_player:")) {
            UUID targetUuid = parseUuid(action.substring("pick_player:".length()));
            Player target = targetUuid != null ? Bukkit.getPlayer(targetUuid) : null;
            if (target == null || !target.isOnline()) {
                player.sendMessage(Component.text(
                        tr(player, "✖ That player has already left the server.", "✖ Игрок уже покинул сервер."),
                        ChatUi.CORAL
                ));
                Bukkit.getScheduler().runTask(plugin, () -> openAdminStrikeTargetMenu(player, strikeType));
                return;
            }
            player.closeInventory();
            plugin.getFlightEngine().launchOrbitalStrike(player, strikeType, eff, target.getLocation(), target.getUniqueId());
            player.sendMessage(Component.text(
                    tr(player,
                            "✔ Orbital strike " + warheadShort(player, strikeType) + " directed at " + target.getName() + ".",
                            "✔ Орбитальный удар " + warheadShort(player, strikeType) + " направлен по игроку " + target.getName() + "."),
                    ChatUi.GOLD
            ));
            plugin.getSoundUtil().playUiSuccess(player);
        }
    }

    private void handlePadsListClick(Player player, String action, boolean rightClick) {
        if ("orbit_transfer".equals(action)) {
            player.closeInventory();
            plugin.getCommandController().handleOrbitTransferRequest(player, false);
            return;
        }
        if (!action.startsWith("pad_item:")) {
            return;
        }
        String padId = action.substring("pad_item:".length());
        RocketDataStore.PadRecord pad = plugin.getDataStore().getPad(padId);
        if (pad == null) {
            Bukkit.getScheduler().runTask(plugin, () -> openPadsList(player));
            return;
        }
        if (rightClick && plugin.isAdmin(player)) {
            Location origin = pad.getOriginLocation();
            if (origin != null) {
                player.closeInventory();
                player.teleport(origin.clone().add(2.5, 0.5, 0.0));
                player.sendMessage(Component.text(
                        tr(player,
                                "✔ Teleported to launch pad " + padId + ".",
                                "✔ Вы перемещены к пусковому комплексу " + padId + "."),
                        ChatUi.MINT
                ));
                plugin.getSoundUtil().playUiSuccess(player);
            }
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> openPadMenu(player, padId));
        }
    }

    private void handleDropPodClick(Player player, String action) {
        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.closeInventory();
            player.sendMessage(Component.text(
                    tr(player,
                            "✖ Drop pods can only be launched from the Orbital Station.",
                            "✖ Спускаемая капсула доступна только на Орбитальной станции."),
                    ChatUi.CORAL
            ));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        World mainWorld = resolveMainSurvivalWorld();
        if (mainWorld == null) {
            player.sendMessage(Component.text(
                    tr(player, "✖ Main survival world is not currently loaded.", "✖ Основной мир выживания сейчас не загружен."),
                    ChatUi.CORAL
            ));
            return;
        }
        switch (action) {
            case "pod_origin" -> {
                player.closeInventory();
                Location target = plugin.getDataStore().getOrbitOrigin(player.getUniqueId());
                if (target == null || target.getWorld() == null) {
                    target = mainWorld.getSpawnLocation();
                }
                plugin.getSpaceOrbitManager().triggerReturnPod(player, target);
            }
            case "pod_spawn" -> {
                player.closeInventory();
                plugin.getSpaceOrbitManager().triggerReturnPod(player, mainWorld.getSpawnLocation());
            }
            case "pod_random" -> {
                player.closeInventory();
                int r = plugin.getDropPodRandomRadius();
                WorldBorder border = mainWorld.getWorldBorder();
                int maxHalf = border != null
                        ? Math.max(64, (int) Math.floor(border.getSize() * 0.5) - 32)
                        : r;
                int effectiveRadius = Math.min(r, maxHalf);
                int centerX = border != null ? border.getCenter().getBlockX() : 0;
                int centerZ = border != null ? border.getCenter().getBlockZ() : 0;
                int rx = centerX + ThreadLocalRandom.current().nextInt(-effectiveRadius, effectiveRadius + 1);
                int rz = centerZ + ThreadLocalRandom.current().nextInt(-effectiveRadius, effectiveRadius + 1);
                double ry = resolveSafeSurfaceY(mainWorld, rx, rz);
                plugin.getSpaceOrbitManager().triggerReturnPod(player, new Location(mainWorld, rx + 0.5, ry, rz + 0.5));
            }
            case "pod_coords" -> {
                Location sp = mainWorld.getSpawnLocation();
                requestCoords(
                        player,
                        new PendingCoordInput(CoordPurpose.DROP_POD_LANDING, null, null, null, mainWorld.getName(), 0L),
                        tr(player, "Drop Pod Landing", "Посадка спускаемой капсулы"),
                        sp.getBlockX(),
                        sp.getBlockZ()
                );
            }
            default -> {}
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        PendingCoordInput pending = pendingCoordInputs.get(player.getUniqueId());
        if (pending == null) {
            return;
        }
        if (System.currentTimeMillis() > pending.expiresAtMillis()) {
            pendingCoordInputs.remove(player.getUniqueId());
            return;
        }
        event.setCancelled(true);
        pendingCoordInputs.remove(player.getUniqueId());
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            String lower = text.toLowerCase(Locale.ROOT);
            if ("cancel".equals(lower) || "stop".equals(lower) || "отмена".equals(lower) || "стоп".equals(lower)) {
                player.sendMessage(Component.text(
                        tr(player, "▸ Coordinate input cancelled.", "▸ Ввод координат отменён."),
                        ChatUi.GOLD
                ));
                reopenAfterCancel(player, pending);
                return;
            }
            String[] tokens = text.replace(',', ' ').replace(';', ' ').trim().split("\\s+");
            if (tokens.length < 2) {
                player.sendMessage(Component.text(
                        tr(player,
                                "✖ Enter two numbers separated by a space: X Z (example: 120 -340).",
                                "✖ Укажите два числа через пробел: X Z (например: 120 -340)."),
                        ChatUi.CORAL
                ));
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            applyCoordStrings(player, pending, tokens[0], tokens[1]);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getHolder() instanceof RocketGuiHolder holder) {
            evacuateCargoHolder(player, holder);
        }
        UUID id = player.getUniqueId();
        pendingCoordInputs.remove(id);
        adminSelectedMode.remove(id);
    }

    // ─────────────────────────────────────────────────────────────────────
    // Shared localization, UI, and utility helpers
    // ─────────────────────────────────────────────────────────────────────

    private String tr(CommandSender viewer, String en, String ru) {
        return plugin.getMessageService().isRussian(viewer) ? ru : en;
    }

    private String warheadName(CommandSender viewer, WarheadClass wc) {
        return plugin.getMessageService().warheadDisplayName(viewer, wc);
    }

    private String warheadShort(CommandSender viewer, WarheadClass wc) {
        return plugin.getMessageService().warheadShortTitle(viewer, wc);
    }

    private String warheadCat(CommandSender viewer, WarheadClass wc) {
        return plugin.getMessageService().warheadCategory(viewer, wc);
    }

    private String warheadDesc(CommandSender viewer, WarheadClass wc) {
        return plugin.getMessageService().warheadDescription(viewer, wc);
    }

    private String modeName(CommandSender viewer, ImpactMode mode) {
        return plugin.getMessageService().impactModeName(viewer, mode);
    }

    private String modeDesc(CommandSender viewer, ImpactMode mode) {
        return plugin.getMessageService().impactModeDescription(viewer, mode);
    }

    private String landmarkName(CommandSender viewer, RocketDataStore.OrbitLandmark lm) {
        return plugin.getMessageService().raw(viewer, "frontier.landmarks." + lm.id());
    }

    private String landmarkDirectionHint(CommandSender viewer, RocketDataStore.OrbitLandmark lm) {
        return switch (lm) {
            case STATION -> tr(viewer, "Sector Center (0, 140, 0)", "Центр сектора (0, 140, 0)");
            case GEODE -> tr(viewer, "Northeast (+95, 146, -68)", "Северо-восток (+95, 146, -68)");
            case CRATER7_DRILL -> tr(viewer, "Northwest (-118, 138, -82)", "Северо-запад (-118, 138, -82)");
            case KRYOS_COMET -> tr(viewer, "Southwest (-96, 158, +108)", "Юго-запад (-96, 158, +108)");
            case VOID_ANOMALY -> tr(viewer, "Southeast (+116, 156, +102)", "Юго-восток (+116, 156, +102)");
            case APOLLO_RANGE -> tr(viewer, "East (+155, 144, +6)", "Восток (+155, 144, +6)");
            case EDEN_BIODOME -> tr(viewer, "Far West (-215, 148, +22)", "Дальний запад (-215, 148, +22)");
            case ZARYA_CRUISER -> tr(viewer, "Far Northeast (+215, 160, -145)", "Дальний северо-восток (+215, 160, -145)");
            case ECHO_MONOLITH -> tr(viewer, "Far South (+18, 174, +238)", "Дальний юг (+18, 174, +238)");
            case MIRROR_OBSERVATORY -> tr(viewer, "Far Northwest (-168, 176, -210)", "Дальний северо-запад (-168, 176, -210)");
            case SATURN_VISTA -> tr(viewer, "Far North (0, 196, -310)", "Дальний север (0, 196, -310)");
        };
    }

    private String landmarkDescription(CommandSender viewer, RocketDataStore.OrbitLandmark lm) {
        return switch (lm) {
            case STATION -> tr(viewer,
                    "Three-deck orbital complex with Helios reactor, Bridge, Astro-Forge & drop pod docks",
                    "Трёхпалубный комплекс с реактором «Гелиос», ЦУП, синтезатором и доком капсул");
            case GEODE -> tr(viewer,
                    "Giant amethyst megalith housing three harmonic crystal resonators",
                    "Гигантский аметистовый мегалит с тремя кристальными резонаторами");
            case CRATER7_DRILL -> tr(viewer,
                    "Industrial asteroid outpost equipped with an orbital plasma mining drill",
                    "Промышленный астероид с плазменным орбитальным буром и куполом");
            case KRYOS_COMET -> tr(viewer,
                    "Ancient glacial comet with an ice tunnel, cryo-beacon & Pioneer-1 probe cache",
                    "Древняя комета с ледяным тоннелем, крио-маяком и зондом «Пионер-1»");
            case VOID_ANOMALY -> tr(viewer,
                    "Fractured asteroid suspending a spinning 3D gravitational singularity core",
                    "Расколотый астероид с вращающимся 3D-ядром гравитационной Пустоты");
            case APOLLO_RANGE -> tr(viewer,
                    "Finish deck of the zero-G EVA speedrun course and pilot leaderboard",
                    "Финишная палуба трассы EVA и табло лучших пилотов");
            case EDEN_BIODOME -> tr(viewer,
                    "Pressurized 1.0g botanical dome cradling the Tree of Life and Cosmic Nectar",
                    "Ботанический купол с 1g, Древом Жизни и космическим нектаром");
            case ZARYA_CRUISER -> tr(viewer,
                    "Broken starship hull with emergency power breakers and the Captain's vault",
                    "Расколотый звездолёт с аварийными рубильниками и сейфом Капитана");
            case ECHO_MONOLITH -> tr(viewer,
                    "Ancient orbital temple with 4 resonance obelisks and the Echo of the Void puzzle",
                    "Древний космический храм с 4 обелисками и загадкой «Эхо Пустоты»");
            case MIRROR_OBSERVATORY -> tr(viewer,
                    "Orbital telescope overlooking the Ringed Giant with meteor shower control",
                    "Орбитальный телескоп с видом на Кольцевого Гиганта и запуском звездопада");
            case SATURN_VISTA -> tr(viewer,
                    "Monumental ringed gas giant looming over the Observatory and Mission Bridge",
                    "Кольцевой гигант, видимый из Обсерватории и с командного мостика ЦУП");
        };
    }

    private String formatShardCost(CommandSender viewer, int cost) {
        if (!plugin.getMessageService().isRussian(viewer)) {
            return cost == 1 ? "1 meteor shard" : cost + " meteor shards";
        }
        int mod100 = cost % 100;
        int mod10 = cost % 10;
        if (mod100 >= 11 && mod100 <= 14) {
            return cost + " осколков метеорита";
        }
        return switch (mod10) {
            case 1 -> cost + " осколок метеорита";
            case 2, 3, 4 -> cost + " осколка метеорита";
            default -> cost + " осколков метеорита";
        };
    }

    private String formatDurationShort(CommandSender viewer, long millis) {
        long sec = Math.max(1L, (millis + 999L) / 1000L);
        if (sec < 60L) {
            return sec + tr(viewer, "s", " сек.");
        }
        long min = sec / 60L;
        long rem = sec % 60L;
        if (rem > 0L) {
            return min + tr(viewer, "m ", " мин. ") + rem + tr(viewer, "s", " сек.");
        }
        return min + tr(viewer, "m", " мин.");
    }

    private String formatFrontierExtent(CommandSender viewer) {
        int extent = plugin.getFrontierRadius() * 2;
        String raw = String.format(Locale.US, "%,d×%,d", extent, extent);
        return plugin.getMessageService().isRussian(viewer) ? raw.replace(',', ' ') : raw;
    }

    private static TextColor warheadColor(WarheadClass wc) {
        return wc != null ? ChatUi.parseColor(wc.accentHex(), ChatUi.GOLD) : ChatUi.GOLD;
    }

    private static Material warheadIcon(WarheadClass wc) {
        if (wc == null) {
            return Material.FIREWORK_ROCKET;
        }
        Material mat = Material.matchMaterial(wc.iconMaterialKey());
        return mat != null ? mat : Material.FIREWORK_ROCKET;
    }

    private static TextColor modeColor(ImpactMode mode) {
        return mode != null ? ChatUi.parseColor(mode.accentHex(), ChatUi.GOLD) : ChatUi.GOLD;
    }

    private static Material modeIcon(ImpactMode mode) {
        if (mode == null) {
            return Material.LIME_DYE;
        }
        Material mat = Material.matchMaterial(mode.iconMaterialKey());
        return mat != null ? mat : Material.LIME_DYE;
    }

    private static void applySafePlayerHead(SkullMeta meta, Player target) {
        if (meta == null || target == null) {
            return;
        }
        try {
            PlayerProfile profile = target.getPlayerProfile();
            if (profile != null && profile.hasTextures()) {
                meta.setPlayerProfile(profile);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void applySkullFlags(ItemMeta meta) {
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
    }

    private void placeBackButton(Player player, Inventory inv, RocketGuiHolder holder, String action) {
        inv.setItem(45, ChatUi.guiButton(
                Material.ARROW,
                Component.text(tr(player, "◀ Back", "◀ Назад"), ChatUi.GOLD),
                List.of(ChatUi.loreAction(tr(player, "LMB", "ЛКМ"), tr(player, "return to previous menu", "вернуться в предыдущий раздел"))),
                false
        ));
        holder.bindAction(45, action);
    }

    private void placeOrbitTransferButton(Inventory inv, RocketGuiHolder holder, Player player) {
        boolean isAdmin = plugin.isAdmin(player);
        boolean unlocked = isAdmin || plugin.getDataStore().hasFlownToOrbit(player.getUniqueId());
        double cost = plugin.getOrbitTransferToCost();
        String costText = cost > 0.0
                ? plugin.formatCurrency(cost)
                : tr(player, "Free", "Бесплатно");
        String station = plugin.getStationName();
        String craft = plugin.getCraftName();
        String lmb = tr(player, "LMB", "ЛКМ");
        List<Component> lore = new ArrayList<>();
        if (isAdmin) {
            lore.add(ChatUi.loreRail(tr(player, "Access", "Доступ"),
                    tr(player, "Staff access (free)", "Админ-доступ (бесплатно)"), ChatUi.MINT));
            lore.add(ChatUi.loreRail(tr(player, "Destination", "Пункт"),
                    tr(player, station + " Station · Frontier " + formatFrontierExtent(player),
                            "Станция «" + station + "» · Фронтир " + formatFrontierExtent(player)), ChatUi.SAND));
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(lmb, tr(player, "transfer to " + station + " Station",
                    "перелететь на станцию «" + station + "»")));
        } else if (unlocked) {
            double bal = plugin.getPlayerBalance(player);
            lore.add(ChatUi.loreRail(tr(player, "Fare", "Стоимость"), costText, ChatUi.GOLD));
            if (cost > 0.0 && plugin.isEconomyAvailable()) {
                lore.add(ChatUi.loreRail(tr(player, "Balance", "Баланс"), plugin.formatCurrency(bal),
                        bal >= cost ? ChatUi.MINT : ChatUi.CORAL));
            }
            lore.add(ChatUi.loreRail(tr(player, "Destination", "Пункт"),
                    tr(player, station + " Docking Airlock", "Стыковочный шлюз станции «" + station + "»"), ChatUi.SAND));
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(lmb, tr(player, "request express transfer confirmation (/orbit)",
                    "запросить подтверждение трансфера (/orbit)")));
        } else {
            lore.add(ChatUi.loreRail(tr(player, "Status", "Статус"),
                    tr(player, "Locked until your first flight aboard " + craft,
                            "Закрыто до первого полёта на «" + craft + "»"), ChatUi.CORAL));
            lore.add(ChatUi.loreRail(tr(player, "Fare", "Тариф"),
                    tr(player, costText + " after unlock", costText + " после открытия"), ChatUi.MUTED));
            lore.add(ChatUi.loreRail(tr(player, "Tip", "Подсказка"),
                    tr(player, "Launch a crewed " + craft + " spacecraft from a pad",
                            "Запустите пилотируемый корабль «" + craft + "»"), ChatUi.SAND));
        }
        inv.setItem(47, ChatUi.guiButton(
                Material.ENDER_EYE,
                Component.text(tr(player, "Express Orbit Transfer", "Быстрый трансфер на Орбиту"), unlocked ? ChatUi.CYAN : ChatUi.MUTED),
                lore,
                unlocked
        ));
        holder.bindAction(47, "orbit_transfer");
    }

    private void placeCloseButton(Player player, Inventory inv, RocketGuiHolder holder) {
        inv.setItem(49, ChatUi.guiButton(
                Material.BARRIER,
                Component.text(tr(player, "Close", "Закрыть"), ChatUi.CORAL),
                List.of(ChatUi.loreAction(tr(player, "LMB", "ЛКМ"), tr(player, "close menu", "закрыть меню"))),
                false
        ));
        holder.bindAction(49, "close");
    }

    private boolean canManagePad(Player player, RocketDataStore.PadRecord pad) {
        return player != null && pad != null
                && (plugin.isAdmin(player)
                || (pad.ownerUuid() != null && pad.ownerUuid().equals(player.getUniqueId())));
    }

    private World resolveMainSurvivalWorld() {
        World w = Bukkit.getWorld(plugin.getMainSurvivalWorldName());
        if (w != null) {
            return w;
        }
        return Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
    }

    private static double resolveSafeSurfaceY(World world, int x, int z) {
        if (world.isChunkLoaded(x >> 4, z >> 4)) {
            return Math.max(world.getMinHeight() + 4, world.getHighestBlockYAt(x, z) + 1);
        }
        return Math.max(64.0, world.getSpawnLocation().getY());
    }

    private boolean supportsDialogs(Player player) {
        return PaperDialogBridge.supportsDialogs(player, plugin.getProtocolAdapter());
    }

    private static final Method PLAYER_GET_METADATA_METHOD = findPlayerGetMetadataMethod();
    private static final Method METADATA_AS_BOOLEAN_METHOD = findMetadataAsBooleanMethod();

    private static boolean isVanished(Player player) {
        if (player == null || PLAYER_GET_METADATA_METHOD == null || METADATA_AS_BOOLEAN_METHOD == null) {
            return false;
        }
        try {
            Object raw = PLAYER_GET_METADATA_METHOD.invoke(player, "vanished");
            if (raw instanceof Iterable<?> values) {
                for (Object meta : values) {
                    if (meta != null && Boolean.TRUE.equals(METADATA_AS_BOOLEAN_METHOD.invoke(meta))) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Method findPlayerGetMetadataMethod() {
        try {
            return Player.class.getMethod("getMetadata", String.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMetadataAsBooleanMethod() {
        try {
            return Class.forName("org.bukkit.metadata.MetadataValue").getMethod("asBoolean");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
