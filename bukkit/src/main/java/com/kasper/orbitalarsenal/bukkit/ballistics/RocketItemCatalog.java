package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.i18n.MessageService;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.bukkit.visual.PackVisuals;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Physical item catalog for all 15 missile classes and 12 orbital/tactical gadgets with
 * DualVisual {@code orbitalarsenal:} resource-pack markers and single-use anti-dupe UUID tokens.
 */
public final class RocketItemCatalog {

    public static final String KEY_EVAC_BEACON = "evac_beacon";

    public static final String KIND_LAUNCH_PAD = "launch_pad";
    public static final String KIND_DESIGNATOR = "designator";
    public static final String KIND_TABLET = "tablet";
    public static final String KIND_METEOR_SHARD = "meteor_shard";
    public static final String KIND_MISSILE = "missile";
    public static final String KIND_JET_MODULE = "jet_module";
    public static final String KIND_CHUTE_PACK = "chute_pack";
    public static final String KIND_STAR_FLARE = "star_flare";
    public static final String KIND_CARGO_BEACON = "cargo_beacon";
    public static final String KIND_ASTRO_SCANNER = "astro_scanner";
    public static final String KIND_SPACE_NECTAR = "space_nectar";
    public static final String KIND_GRAVITY_GRAPPLE = "gravity_grapple";
    public static final String KIND_EVAC_BEACON = KEY_EVAC_BEACON;

    public static final String MARKER_LAUNCH_PAD = "rockets/launch_pad";
    public static final String MARKER_DESIGNATOR = "rockets/designator";
    public static final String MARKER_TABLET = "rockets/tablet";
    public static final String MARKER_METEOR_SHARD = "rockets/meteor_shard";
    public static final String MARKER_JET_MODULE = "rockets/jet_module";
    public static final String MARKER_CHUTE_PACK = "rockets/chute_pack";
    public static final String MARKER_STAR_FLARE = "rockets/star_flare";
    public static final String MARKER_CARGO_BEACON = "rockets/cargo_beacon";
    public static final String MARKER_ASTRO_SCANNER = "rockets/astro_scanner";
    public static final String MARKER_SPACE_NECTAR = "rockets/space_nectar";
    public static final String MARKER_GRAVITY_GRAPPLE = "rockets/gravity_grapple";
    public static final String MARKER_EVAC_BEACON = "rockets/evac_beacon";

    public static final int DEFAULT_JET_CHARGES = 12;
    public static final int DEFAULT_CHUTE_CHARGES = 8;
    public static final int DEFAULT_GRAPPLE_CHARGES = 12;

    private final OrbitalArsenalPlugin plugin;
    private final NamespacedKey kindKey;
    private final NamespacedKey rocketTypeKey;
    private final NamespacedKey impactModeKey;
    private final NamespacedKey linkedPadIdKey;
    private final NamespacedKey tokenIdKey;
    private final NamespacedKey chargesKey;
    private final NamespacedKey maxChargesKey;

    public RocketItemCatalog(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
        this.kindKey = new NamespacedKey(plugin, "kind");
        this.rocketTypeKey = new NamespacedKey(plugin, "rocket_type");
        this.impactModeKey = new NamespacedKey(plugin, "impact_mode");
        this.linkedPadIdKey = new NamespacedKey(plugin, "linked_pad_id");
        this.tokenIdKey = new NamespacedKey(plugin, "token_id");
        this.chargesKey = new NamespacedKey(plugin, "charges");
        this.maxChargesKey = new NamespacedKey(plugin, "max_charges");
    }

    private boolean isRu() {
        return plugin != null && plugin.getMessageService() != null && plugin.getMessageService().isRussian(null);
    }

    private String tr(String en, String ru) {
        return isRu() ? ru : en;
    }

    private String stationName() {
        return plugin != null ? plugin.getStationName() : "Vanguard-1";
    }

    private String craftName() {
        return plugin != null ? plugin.getCraftName() : "Vanguard-1";
    }

    public static TextColor warheadColor(WarheadClass wc) {
        return wc != null ? ChatUi.parseColor(wc.accentHex(), ChatUi.GOLD) : ChatUi.GOLD;
    }

    public static Material warheadIcon(WarheadClass wc) {
        if (wc == null) {
            return Material.FIREWORK_ROCKET;
        }
        Material mat = Material.matchMaterial(wc.iconMaterialKey());
        return mat != null ? mat : Material.FIREWORK_ROCKET;
    }

    public static TextColor impactColor(ImpactMode mode) {
        return mode != null ? ChatUi.parseColor(mode.accentHex(), ChatUi.GOLD) : ChatUi.MINT;
    }

    public static Material impactIcon(ImpactMode mode) {
        if (mode == null) {
            return Material.LIME_DYE;
        }
        Material mat = Material.matchMaterial(mode.iconMaterialKey());
        return mat != null ? mat : Material.ORANGE_DYE;
    }

    private static void applyStandardFlags(ItemMeta meta) {
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
    }

    // ─── Factories for All 27 Physical Items ───

    public ItemStack createLaunchPad(UUID tokenId) {
        ItemStack stack = new ItemStack(Material.LODESTONE, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Launch Pad Complex", "Пусковой комплекс"), ChatUi.GOLD)));
            List<Component> lore = new ArrayList<>();
            lore.add(ChatUi.loreRail(tr("Platform", "Площадка"),
                    tr("3x3 pad with retractable umbilical tower", "3×3 блока с отводящейся мачтой"), ChatUi.SAND));
            lore.add(ChatUi.loreRail(tr("Compatibility", "Совместимость"),
                    tr("All 13 warheads, Dome ABM & " + craftName(), "Все 13 боеголовок, ПВО «Купол» и «" + craftName() + "»"),
                    ChatUi.CYAN));
            if (tokenId != null) {
                lore.add(ChatUi.loreRail(tr("Serial", "Регистрация"),
                        tr("Single-use module #", "Одноразовый модуль #") + shortToken(tokenId), ChatUi.MUTED));
            }
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(tr("Right-Click Block", "ПКМ по блоку"), tr("deploy launch pad", "развернуть пусковой стол")));
            lore.add(ChatUi.loreSecondaryAction(tr("Shift + Left-Click", "Shift + ЛКМ"), tr("pack up deployed pad", "свернуть развёрнутый стол")));
            meta.lore(ChatUi.cleanLore(lore));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_LAUNCH_PAD);
            if (tokenId != null) {
                pdc.set(tokenIdKey, PersistentDataType.STRING, tokenId.toString());
            }
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_LAUNCH_PAD);
    }

    public ItemStack createDesignator(String linkedPadId, UUID tokenId) {
        ItemStack stack = new ItemStack(Material.SPYGLASS, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Laser Target Designator", "Лазерный целеуказатель"), ChatUi.CYAN)));
            meta.lore(ChatUi.cleanLore(buildDesignatorLore(linkedPadId, null)));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_DESIGNATOR);
            if (linkedPadId != null && !linkedPadId.isBlank()) {
                pdc.set(linkedPadIdKey, PersistentDataType.STRING, linkedPadId);
            }
            if (tokenId != null) {
                pdc.set(tokenIdKey, PersistentDataType.STRING, tokenId.toString());
            }
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_DESIGNATOR);
    }

    public ItemStack createTablet(String linkedPadId) {
        ItemStack stack = new ItemStack(Material.RECOVERY_COMPASS, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Tactical Launch Tablet", "Тактический пульт пуска"), ChatUi.GOLD)));
            meta.lore(ChatUi.cleanLore(buildTabletLore(linkedPadId, null)));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_TABLET);
            if (linkedPadId != null && !linkedPadId.isBlank()) {
                pdc.set(linkedPadIdKey, PersistentDataType.STRING, linkedPadId);
            }
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_TABLET);
    }

    public ItemStack createMeteorShard() {
        return createMeteorShard(1);
    }

    public ItemStack createMeteorShard(int amount) {
        ItemStack stack = new ItemStack(Material.AMETHYST_SHARD, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Orbital Meteor Shard", "Осколок орбитального метеорита"), ChatUi.CYAN)));
            meta.lore(ChatUi.cleanLore(List.of(
                    ChatUi.loreRail(tr("Origin", "Происхождение"), tr("Asteroid Belt in Space Orbit", "Пояс астероидов сектора «Орбита»"), ChatUi.SAND),
                    ChatUi.loreRail(tr("Astro-Forge", "Синтезатор"), tr("Synthesize cosmic gadgets & beacons", "Ковка космических модулей и маяков"), ChatUi.GOLD),
                    ChatUi.loreRail(tr("Energy", "Энергия"), tr("Recharge Ion Jet, Chute Pack & Grapple", "Подзарядка грави-модуля и парашютного ранца"), ChatUi.MINT),
                    Component.empty(),
                    ChatUi.loreAction(tr("At Station", "На станции"), tr("use at the Astro-Forge console", "используйте в Орбитальном синтезаторе"))
            )));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            applyStandardFlags(meta);
            meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, KIND_METEOR_SHARD);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_METEOR_SHARD);
    }

    public ItemStack createJetModule() {
        return createJetModule(plugin != null ? plugin.getJetModuleMaxCharges() : DEFAULT_JET_CHARGES);
    }

    public ItemStack createJetModule(int maxCharges) {
        int safeMax = Math.max(1, maxCharges);
        ItemStack stack = new ItemStack(Material.BREEZE_ROD, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Ion Grav-Jet Module", "Ионный грави-модуль"), ChatUi.CYAN)));
            meta.lore(ChatUi.cleanLore(buildJetModuleLore(safeMax, safeMax)));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_JET_MODULE);
            pdc.set(chargesKey, PersistentDataType.INTEGER, safeMax);
            pdc.set(maxChargesKey, PersistentDataType.INTEGER, safeMax);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_JET_MODULE);
    }

    public ItemStack createChutePack() {
        return createChutePack(plugin != null ? plugin.getChutePackMaxCharges() : DEFAULT_CHUTE_CHARGES);
    }

    public ItemStack createChutePack(int maxCharges) {
        int safeMax = Math.max(1, maxCharges);
        ItemStack stack = new ItemStack(Material.PHANTOM_MEMBRANE, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Astronaut Parachute Pack", "Парашютный ранец космонавта"), ChatUi.GOLD)));
            meta.lore(ChatUi.cleanLore(buildChutePackLore(safeMax, safeMax)));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_CHUTE_PACK);
            pdc.set(chargesKey, PersistentDataType.INTEGER, safeMax);
            pdc.set(maxChargesKey, PersistentDataType.INTEGER, safeMax);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_CHUTE_PACK);
    }

    public ItemStack createStarFlare() {
        return createStarFlare(1);
    }

    public ItemStack createStarFlare(int amount) {
        ItemStack stack = new ItemStack(Material.BLAZE_ROD, Math.max(1, Math.min(16, amount)));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Star Signal Flare", "Звёздная сигнальная ракета"), ChatUi.GOLD)));
            meta.lore(ChatUi.cleanLore(List.of(
                    ChatUi.loreRail(tr("Effect", "Эффект"), tr("Mini-rocket creating a 3D Saturn ring in the sky", "Мини-ракета с 3D-кольцом Сатурна в небе"), ChatUi.SAND),
                    ChatUi.loreRail(tr("Safety", "Режим"), tr("100% safe show pyrotechnics", "Полностью безопасная шоу-пиротехника"), ChatUi.MINT),
                    Component.empty(),
                    ChatUi.loreAction(tr("Right-Click", "ПКМ"), tr("launch signal flare skyward", "выпустить сигнальную ракету в зенит"))
            )));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(16);
            applyStandardFlags(meta);
            meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, KIND_STAR_FLARE);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_STAR_FLARE);
    }

    public ItemStack createCargoBeacon(UUID tokenId) {
        ItemStack stack = new ItemStack(Material.ECHO_SHARD, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Orbital Supply Beacon", "Маяк орбитальной доставки"), ChatUi.MINT)));
            List<Component> lore = new ArrayList<>();
            lore.add(ChatUi.loreRail(tr("Drop", "Вызов"), tr("Calls down a 3D orbital cargo capsule", "Сброс грузовой 3D-капсулы со станции"), ChatUi.SAND));
            lore.add(ChatUi.loreRail(tr("Payload", "Содержимое"), tr("Parachute-delivered cosmic supply cache", "Космический припас на парашюте"), ChatUi.CYAN));
            if (tokenId != null) {
                lore.add(ChatUi.loreRail(tr("Beacon Code", "Код маяка"), "#" + shortToken(tokenId), ChatUi.MUTED));
            }
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(tr("Right-Click Ground", "ПКМ по земле"), tr("call supply drop from orbit", "вызвать капсулу снабжения с орбиты")));
            meta.lore(ChatUi.cleanLore(lore));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_CARGO_BEACON);
            if (tokenId != null) {
                pdc.set(tokenIdKey, PersistentDataType.STRING, tokenId.toString());
            }
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_CARGO_BEACON);
    }

    public ItemStack createAstroScanner() {
        ItemStack stack = new ItemStack(Material.COMPASS, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Astro-Scanner", "Космический сканер"), ChatUi.CYAN)));
            meta.lore(ChatUi.cleanLore(List.of(
                    ChatUi.loreRail(tr("Purpose", "Назначение"), tr("Scan orbital landmarks & Frontier signals", "Поиск и изучение объектов Орбиты"), ChatUi.SAND),
                    ChatUi.loreRail(tr("Atlas", "Атлас"), tr("11 core landmarks & 20,000x20,000 Frontier", "11 ориентиров ядра и Фронтир 20 000×20 000"), ChatUi.GOLD),
                    ChatUi.loreRail(tr("Direction-Finder", "Пеленгатор"), tr("Analog bearing lock on planetoids & caches", "Аналоговый поиск астероидов и тайников"), ChatUi.MINT),
                    Component.empty(),
                    ChatUi.loreAction(tr("Right-Click", "ПКМ"), tr("scan sector & signal bearing", "просканировать сектор и пеленг")),
                    ChatUi.loreSecondaryAction(tr("Shift + Right-Click", "Shift + ПКМ"), tr("open Orbit Atlas", "открыть Атлас Орбиты"))
            )));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, KIND_ASTRO_SCANNER);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_ASTRO_SCANNER);
    }

    public ItemStack createSpaceNectar() {
        return createSpaceNectar(1);
    }

    public ItemStack createSpaceNectar(int amount) {
        ItemStack stack = new ItemStack(Material.HONEY_BOTTLE, Math.max(1, Math.min(16, amount)));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Eden Cosmic Nectar", "Космический нектар «Эдема»"), ChatUi.GOLD)));
            meta.lore(ChatUi.cleanLore(List.of(
                    ChatUi.loreRail(tr("Origin", "Происхождение"), tr("Eden-9 Biodome in deep orbit", "Био-Купол «Эдем-9» в дальнем космосе"), ChatUi.MINT),
                    ChatUi.loreRail(tr("Effects", "Эффект"), tr("Night Vision, Speed & Slow Falling (2 min)", "Ночное зрение, Скорость и лёгкость (2 мин)"), ChatUi.CYAN),
                    Component.empty(),
                    ChatUi.loreAction(tr("Right-Click (Drink)", "ПКМ (выпить)"), tr("consume cosmic elixir", "применить эликсир"))
            )));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(16);
            applyStandardFlags(meta);
            meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, KIND_SPACE_NECTAR);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_SPACE_NECTAR);
    }

    public ItemStack createGravityGrapple() {
        return createGravityGrapple(plugin != null ? plugin.getGrappleMaxCharges() : DEFAULT_GRAPPLE_CHARGES);
    }

    public ItemStack createGravityGrapple(int maxCharges) {
        int safeMax = Math.max(1, maxCharges);
        ItemStack stack = new ItemStack(Material.PRISMARINE_SHARD, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Gravity Grapple Tether", "Гравитационный гарпун-трос"), ChatUi.CYAN)));
            meta.lore(ChatUi.cleanLore(buildGravityGrappleLore(safeMax, safeMax)));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_GRAVITY_GRAPPLE);
            pdc.set(chargesKey, PersistentDataType.INTEGER, safeMax);
            pdc.set(maxChargesKey, PersistentDataType.INTEGER, safeMax);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_GRAVITY_GRAPPLE);
    }

    public ItemStack createEvacBeacon() {
        return createEvacBeacon(1);
    }

    public ItemStack createEvacBeacon(int amount) {
        ItemStack stack = new ItemStack(Material.SOUL_LANTERN, Math.max(1, Math.min(4, amount)));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ChatUi.clean(Component.text(tr("Evacuation Drop Beacon", "Посадочный маяк эвакуации"), ChatUi.CYAN)));
            meta.lore(ChatUi.cleanLore(List.of(
                    ChatUi.loreRail(tr("Zone", "Зона вызова"), tr("Open Space Frontier", "Открытый Фронтир сектора «Орбита»"), ChatUi.SAND),
                    ChatUi.loreRail(tr("Evacuation", "Эвакуация"), tr("Calls a rescue drop pod from orbit", "Спускает спасательную капсулу с орбиты"), ChatUi.MINT),
                    ChatUi.loreRail(tr("Landing", "Посадка"), tr("Return to launch origin or world spawn", "Возврат к точке старта или спавну"), ChatUi.GOLD),
                    Component.empty(),
                    ChatUi.loreAction(tr("Right-Click Asteroid", "ПКМ по астероиду"), tr("deploy evacuation beacon", "развернуть маяк эвакуации"))
            )));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(4);
            applyStandardFlags(meta);
            meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, KIND_EVAC_BEACON);
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, MARKER_EVAC_BEACON);
    }

    public ItemStack createMissile(WarheadClass type, ImpactMode requestedMode, UUID tokenId) {
        WarheadClass safeType = type != null ? type : WarheadClass.NUKE;
        ImpactMode effectiveMode = safeType.effectiveMode(requestedMode);
        MessageService msg = plugin != null ? plugin.getMessageService() : null;

        ItemStack stack = new ItemStack(warheadIcon(safeType), 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (meta instanceof FireworkMeta fw) {
                fw.clearEffects();
                fw.setPower(1);
            }
            String displayName = msg != null ? msg.warheadDisplayName(null, safeType) : safeType.id();
            String category = msg != null ? msg.warheadCategory(null, safeType) : safeType.id();
            String description = msg != null ? msg.warheadDescription(null, safeType) : "";
            String modeName = msg != null ? msg.impactModeName(null, effectiveMode) : effectiveMode.id();
            int configuredRadius = plugin != null ? plugin.getWarheadRadius(safeType) : safeType.defaultBlastRadius();
            int abmRadius = plugin != null ? plugin.getAbmDefenseRadius() : 220;

            meta.displayName(ChatUi.clean(Component.text(displayName, warheadColor(safeType))));
            List<Component> lore = new ArrayList<>();
            lore.add(ChatUi.loreRail(tr("Class", "Класс"), category, ChatUi.SAND));
            if (safeType.isCrewed()) {
                lore.add(ChatUi.loreRail(tr("Crew", "Экипаж"), tr("Up to 4 astronauts (orbital ascent)", "До 4 космонавтов (выход на орбиту)"), ChatUi.MINT));
                lore.add(ChatUi.loreRail(tr("Destination", "Назначение"), tr("Orbital Station " + stationName(), "Орбитальная станция «" + stationName() + "»"), ChatUi.CYAN));
            } else if (safeType.isInterceptor()) {
                lore.add(ChatUi.loreRail(tr("ABM Radar", "Радар ПВО"),
                        tr("Auto-intercepts warheads within " + abmRadius + " blocks", "Автоперехват боеголовок в радиусе " + abmRadius + " бл."), ChatUi.MINT));
                lore.add(ChatUi.loreRail(tr("Mode", "Режим"), tr("Mid-air intercept with zero terrain damage", "Чистый воздушный перехват без урона миру"), ChatUi.CYAN));
            } else if (safeType == WarheadClass.NUKE) {
                lore.add(ChatUi.loreRail(tr("Crater", "Воронка"),
                        configuredRadius + tr(" blk · Shockwave 115 blk", " бл. · Волна до 115 бл."), ChatUi.GOLD));
                lore.add(ChatUi.loreRail(tr("Yield", "Мощь"), tr("Up to 150 HP · 108-block mushroom cloud", "До 150 HP · 108-блоковый гриб"), ChatUi.AMBER));
                lore.add(ChatUi.loreRail(tr("Mode", "Режим"), modeName, impactColor(effectiveMode)));
            } else if (safeType == WarheadClass.TSAR) {
                lore.add(ChatUi.loreRail(tr("Crater", "Воронка"),
                        configuredRadius + tr(" blk (Ø " + (configuredRadius * 2) + ") · Wave 165 blk", " бл. (Ø " + (configuredRadius * 2) + ") · Волна до 165 бл."), ChatUi.GOLD));
                lore.add(ChatUi.loreRail(tr("Yield", "Мощь"), tr("Up to 400 HP · 180-block stratospheric cloud", "До 400 HP · 180-блоковый стратосферный гриб"), ChatUi.CORAL));
                lore.add(ChatUi.loreRail(tr("Mode", "Режим"), modeName, impactColor(effectiveMode)));
            } else {
                lore.add(ChatUi.loreRail(tr("Blast Radius", "Радиус зоны"), configuredRadius + tr(" blocks", " бл."), ChatUi.GOLD));
                lore.add(ChatUi.loreRail(tr("Mode", "Режим"), modeName, impactColor(effectiveMode)));
            }
            if (!description.isBlank()) {
                lore.add(ChatUi.loreRail(tr("Profile", "Описание"), description, ChatUi.MUTED));
            }
            if (tokenId != null) {
                lore.add(ChatUi.loreRail(tr("Serial", "Серийный код"), "#" + shortToken(tokenId), ChatUi.MUTED));
            }
            lore.add(Component.empty());
            lore.add(ChatUi.loreAction(tr("Right-Click Pad", "ПКМ по столу"), tr("mount missile on launch pad", "установить ракету на пусковой комплекс")));
            meta.lore(ChatUi.cleanLore(lore));
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            meta.setMaxStackSize(1);
            applyStandardFlags(meta);
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kindKey, PersistentDataType.STRING, KIND_MISSILE);
            pdc.set(rocketTypeKey, PersistentDataType.STRING, safeType.id());
            pdc.set(impactModeKey, PersistentDataType.STRING, effectiveMode.id());
            if (tokenId != null) {
                pdc.set(tokenIdKey, PersistentDataType.STRING, tokenId.toString());
            }
            stack.setItemMeta(meta);
        }
        return PackVisuals.mark(stack, safeType.packMarker());
    }

    public ItemStack createByKey(String key, ImpactMode mode, UUID tokenId) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "pad", "launch_pad", "launchpad", "стол", "комплекс" -> createLaunchPad(tokenId);
            case "designator", "laser", "spyglass", "целеуказатель", "лазер" -> createDesignator(null, tokenId);
            case "tablet", "pult", "console", "пульт", "планшет" -> createTablet(null);
            case "shard", "meteor", "meteor_shard", "осколок", "метеорит" -> createMeteorShard();
            case "jet", "jet_module", "jetpack", "гравимодуль", "модуль" -> createJetModule();
            case "chute", "chute_pack", "parachute", "ранец", "парашют" -> createChutePack();
            case "flare", "star_flare", "сигнал", "ракетница" -> createStarFlare();
            case "beacon", "cargo_beacon", "cargo", "маяк", "доставка" -> createCargoBeacon(tokenId);
            case "scanner", "astro_scanner", "сканер" -> createAstroScanner();
            case "nectar", "space_nectar", "нектар" -> createSpaceNectar();
            case "grapple", "gravity_grapple", "гарпун", "трос" -> createGravityGrapple();
            case "evac", "evac_beacon", "evacuation", "маяк_эвакуации", "эвакуация" -> createEvacBeacon();
            default -> {
                WarheadClass type = WarheadClass.fromId(norm);
                yield type != null ? createMissile(type, mode, tokenId) : null;
            }
        };
    }

    // ─── PDC Inspection, Charges & PackVisuals Resolver ───

    public String visualMarker(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String kind = pdc.get(kindKey, PersistentDataType.STRING);
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case KIND_LAUNCH_PAD -> MARKER_LAUNCH_PAD;
            case KIND_DESIGNATOR -> MARKER_DESIGNATOR;
            case KIND_TABLET -> MARKER_TABLET;
            case KIND_METEOR_SHARD -> MARKER_METEOR_SHARD;
            case KIND_JET_MODULE -> MARKER_JET_MODULE;
            case KIND_CHUTE_PACK -> MARKER_CHUTE_PACK;
            case KIND_STAR_FLARE -> MARKER_STAR_FLARE;
            case KIND_CARGO_BEACON -> MARKER_CARGO_BEACON;
            case KIND_ASTRO_SCANNER -> MARKER_ASTRO_SCANNER;
            case KIND_SPACE_NECTAR -> MARKER_SPACE_NECTAR;
            case KIND_GRAVITY_GRAPPLE -> MARKER_GRAVITY_GRAPPLE;
            case KIND_EVAC_BEACON -> MARKER_EVAC_BEACON;
            case KIND_MISSILE -> {
                WarheadClass type = WarheadClass.fromId(pdc.get(rocketTypeKey, PersistentDataType.STRING));
                yield type != null ? type.packMarker() : WarheadClass.NUKE.packMarker();
            }
            default -> null;
        };
    }

    public String getKind(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        return meta != null ? meta.getPersistentDataContainer().get(kindKey, PersistentDataType.STRING) : null;
    }

    public boolean isRocketPluginItem(ItemStack stack) { return getKind(stack) != null; }
    public boolean isLaunchPad(ItemStack stack) { return KIND_LAUNCH_PAD.equals(getKind(stack)); }
    public boolean isDesignator(ItemStack stack) { return KIND_DESIGNATOR.equals(getKind(stack)); }
    public boolean isTablet(ItemStack stack) { return KIND_TABLET.equals(getKind(stack)); }
    public boolean isMeteorShard(ItemStack stack) { return KIND_METEOR_SHARD.equals(getKind(stack)); }
    public boolean isJetModule(ItemStack stack) { return KIND_JET_MODULE.equals(getKind(stack)); }
    public boolean isChutePack(ItemStack stack) { return KIND_CHUTE_PACK.equals(getKind(stack)); }
    public boolean isStarFlare(ItemStack stack) { return KIND_STAR_FLARE.equals(getKind(stack)); }
    public boolean isCargoBeacon(ItemStack stack) { return KIND_CARGO_BEACON.equals(getKind(stack)); }
    public boolean isAstroScanner(ItemStack stack) { return KIND_ASTRO_SCANNER.equals(getKind(stack)); }
    public boolean isSpaceNectar(ItemStack stack) { return KIND_SPACE_NECTAR.equals(getKind(stack)); }
    public boolean isGravityGrapple(ItemStack stack) { return KIND_GRAVITY_GRAPPLE.equals(getKind(stack)); }
    public boolean isEvacBeacon(ItemStack stack) { return KIND_EVAC_BEACON.equals(getKind(stack)); }

    public boolean hasAstroScanner(Player player) {
        if (player == null) {
            return false;
        }
        for (ItemStack st : player.getInventory().getStorageContents()) {
            if (isAstroScanner(st)) {
                return true;
            }
        }
        return isAstroScanner(player.getInventory().getItemInOffHand());
    }

    public boolean isRechargeableGadget(ItemStack stack) {
        String k = getKind(stack);
        return KIND_JET_MODULE.equals(k) || KIND_CHUTE_PACK.equals(k) || KIND_GRAVITY_GRAPPLE.equals(k);
    }

    public boolean isMissile(ItemStack stack) {
        return KIND_MISSILE.equals(getKind(stack));
    }

    public WarheadClass getRocketType(ItemStack stack) {
        if (!isMissile(stack)) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        return WarheadClass.fromId(meta.getPersistentDataContainer().get(rocketTypeKey, PersistentDataType.STRING));
    }

    public ImpactMode getImpactMode(ItemStack stack) {
        if (!isMissile(stack)) {
            return ImpactMode.SAFE;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return ImpactMode.SAFE;
        }
        WarheadClass type = getRocketType(stack);
        ImpactMode raw = ImpactMode.fromId(meta.getPersistentDataContainer().get(impactModeKey, PersistentDataType.STRING), ImpactMode.SAFE);
        return type != null ? type.effectiveMode(raw) : raw;
    }

    public int getCharges(ItemStack stack) {
        if (!isRechargeableGadget(stack)) {
            return 0;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return 0;
        }
        Integer val = meta.getPersistentDataContainer().get(chargesKey, PersistentDataType.INTEGER);
        return val != null ? Math.max(0, val) : 0;
    }

    public int getMaxCharges(ItemStack stack) {
        if (!isRechargeableGadget(stack)) {
            return 0;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return 0;
        }
        Integer val = meta.getPersistentDataContainer().get(maxChargesKey, PersistentDataType.INTEGER);
        if (val != null && val > 0) {
            return val;
        }
        String kind = getKind(stack);
        if (KIND_JET_MODULE.equals(kind)) {
            return plugin != null ? plugin.getJetModuleMaxCharges() : DEFAULT_JET_CHARGES;
        }
        if (KIND_GRAVITY_GRAPPLE.equals(kind)) {
            return plugin != null ? plugin.getGrappleMaxCharges() : DEFAULT_GRAPPLE_CHARGES;
        }
        return plugin != null ? plugin.getChutePackMaxCharges() : DEFAULT_CHUTE_CHARGES;
    }

    public boolean consumeCharge(ItemStack stack) {
        int cur = getCharges(stack);
        if (cur <= 0) {
            return false;
        }
        return setCharges(stack, cur - 1);
    }

    public boolean rechargeFull(ItemStack stack) {
        if (!isRechargeableGadget(stack)) {
            return false;
        }
        int cur = getCharges(stack);
        int max = getMaxCharges(stack);
        if (cur >= max) {
            return false;
        }
        return setCharges(stack, max);
    }

    public boolean setCharges(ItemStack stack, int newCharges) {
        String kind = getKind(stack);
        if (!KIND_JET_MODULE.equals(kind) && !KIND_CHUTE_PACK.equals(kind) && !KIND_GRAVITY_GRAPPLE.equals(kind)) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        int max = getMaxCharges(stack);
        int clamped = Math.max(0, Math.min(max, newCharges));
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(chargesKey, PersistentDataType.INTEGER, clamped);
        pdc.set(maxChargesKey, PersistentDataType.INTEGER, max);
        List<Component> lore = switch (kind) {
            case KIND_JET_MODULE -> buildJetModuleLore(clamped, max);
            case KIND_GRAVITY_GRAPPLE -> buildGravityGrappleLore(clamped, max);
            default -> buildChutePackLore(clamped, max);
        };
        meta.lore(ChatUi.cleanLore(lore));
        meta.setEnchantmentGlintOverride(clamped > 0);
        stack.setItemMeta(meta);
        return true;
    }

    public int countMeteorShards(Player player) {
        if (player == null) {
            return 0;
        }
        int total = 0;
        for (ItemStack st : player.getInventory().getStorageContents()) {
            if (isMeteorShard(st)) {
                total += st.getAmount();
            }
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        if (isMeteorShard(off)) {
            total += off.getAmount();
        }
        return total;
    }

    public boolean consumeMeteorShards(Player player, int requiredAmount) {
        if (player == null || requiredAmount <= 0) {
            return requiredAmount <= 0;
        }
        if (countMeteorShards(player) < requiredAmount) {
            return false;
        }
        int left = requiredAmount;
        PlayerInventory inv = player.getInventory();
        ItemStack[] storage = inv.getStorageContents();
        for (int i = 0; i < storage.length && left > 0; i++) {
            ItemStack st = storage[i];
            if (!isMeteorShard(st)) {
                continue;
            }
            int take = Math.min(left, st.getAmount());
            left -= take;
            if (st.getAmount() <= take) {
                inv.setItem(i, null);
            } else {
                st.setAmount(st.getAmount() - take);
                inv.setItem(i, st);
            }
        }
        if (left > 0) {
            ItemStack off = inv.getItemInOffHand();
            if (isMeteorShard(off)) {
                int take = Math.min(left, off.getAmount());
                left -= take;
                if (off.getAmount() <= take) {
                    inv.setItemInOffHand(null);
                } else {
                    off.setAmount(off.getAmount() - take);
                    inv.setItemInOffHand(off);
                }
            }
        }
        return left == 0;
    }

    public String getLinkedPadId(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        return meta != null ? meta.getPersistentDataContainer().get(linkedPadIdKey, PersistentDataType.STRING) : null;
    }

    public boolean setLinkedPadId(ItemStack stack, String padId, String padSummary) {
        String kind = getKind(stack);
        if (!KIND_DESIGNATOR.equals(kind) && !KIND_TABLET.equals(kind)) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (padId == null || padId.isBlank()) {
            pdc.remove(linkedPadIdKey);
        } else {
            pdc.set(linkedPadIdKey, PersistentDataType.STRING, padId);
        }
        List<Component> lore = KIND_DESIGNATOR.equals(kind)
                ? buildDesignatorLore(padId, padSummary)
                : buildTabletLore(padId, padSummary);
        meta.lore(ChatUi.cleanLore(lore));
        stack.setItemMeta(meta);
        return true;
    }

    public UUID getTokenId(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        String raw = meta.getPersistentDataContainer().get(tokenIdKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private List<Component> buildJetModuleLore(int charges, int maxCharges) {
        String chargeText = charges > 0
                ? charges + " / " + maxCharges
                : "0 / " + maxCharges + tr(" (needs recharge)", " (нужна зарядка)");
        return List.of(
                ChatUi.loreRail(tr("Thruster", "Импульс"), tr("Ion leap & 6s controlled glide", "Реактивный рывок и 6 сек. плавного планирования"), ChatUi.SAND),
                ChatUi.loreRail(tr("Charges", "Заряды"), chargeText, charges > 0 ? ChatUi.MINT : ChatUi.CORAL),
                ChatUi.loreRail(tr("Recharge", "Перезарядка"), tr("1 Meteor Shard at Astro-Forge", "1 осколок метеорита в синтезаторе"), ChatUi.MUTED),
                Component.empty(),
                ChatUi.loreAction(tr("Right-Click", "ПКМ"), tr("activate ion thrust leap", "активировать ионный прыжок"))
        );
    }

    private List<Component> buildChutePackLore(int charges, int maxCharges) {
        String chargeText = charges > 0
                ? charges + " / " + maxCharges
                : "0 / " + maxCharges + tr(" (needs recharge)", " (нужна зарядка)");
        return List.of(
                ChatUi.loreRail(tr("Canopy", "Купол"), tr("Deploys 3D parachute for soft landing", "Раскрытие 3D-парашюта и мягкая посадка"), ChatUi.SAND),
                ChatUi.loreRail(tr("Auto-Deploy", "Автомат"), tr("Triggers automatically on >18 block fall", "Срабатывает при падении свыше 18 бл. (слот руки)"), ChatUi.CYAN),
                ChatUi.loreRail(tr("Charges", "Заряды"), chargeText, charges > 0 ? ChatUi.MINT : ChatUi.CORAL),
                Component.empty(),
                ChatUi.loreAction(tr("Right-Click Midair", "ПКМ в воздухе"), tr("open parachute canopy manually", "раскрыть купол парашюта вручную"))
        );
    }

    private List<Component> buildGravityGrappleLore(int charges, int maxCharges) {
        int range = plugin != null ? plugin.getGrappleMaxRange() : 38;
        String chargeText = charges > 0
                ? charges + " / " + maxCharges
                : "0 / " + maxCharges + tr(" (needs recharge)", " (нужна зарядка)");
        return List.of(
                ChatUi.loreRail(tr("Range", "Дальность"), tr("Up to " + range + " blocks (zero fall damage)", "До " + range + " бл. (притяжение без урона)"), ChatUi.SAND),
                ChatUi.loreRail(tr("Charges", "Заряды"), chargeText, charges > 0 ? ChatUi.MINT : ChatUi.CORAL),
                ChatUi.loreRail(tr("Recharge", "Перезарядка"), tr("1 Meteor Shard at Astro-Forge", "1 осколок метеорита в синтезаторе"), ChatUi.MUTED),
                Component.empty(),
                ChatUi.loreAction(tr("Right-Click", "ПКМ"), tr("fire tether toward target", "выстрелить тросом к цели"))
        );
    }

    private List<Component> buildDesignatorLore(String padId, String padSummary) {
        int range = plugin != null ? plugin.getDesignatorMaxRange() : 350;
        List<Component> lore = new ArrayList<>();
        lore.add(ChatUi.loreRail(tr("Range", "Дальность"), tr("Up to " + range + " blocks line-of-sight", "До " + range + " блоков по прямой видимости"), ChatUi.SAND));
        if (padId != null && !padId.isBlank()) {
            String text = (padSummary != null && !padSummary.isBlank()) ? padSummary : padId;
            lore.add(ChatUi.loreRail(tr("Linked Pad", "Привязан стол"), text, ChatUi.MINT));
        } else {
            lore.add(ChatUi.loreRail(tr("Linked Pad", "Привязан стол"), tr("Not linked", "Не привязан"), ChatUi.MUTED));
        }
        lore.add(Component.empty());
        lore.add(ChatUi.loreAction(tr("Right-Click Pad", "ПКМ по столу"), tr("link laser designator", "привязать целеуказатель")));
        lore.add(ChatUi.loreSecondaryAction(tr("Right-Click Target", "ПКМ вдаль"), tr("lock target coordinates", "захватить координаты цели")));
        return lore;
    }

    private List<Component> buildTabletLore(String padId, String padSummary) {
        List<Component> lore = new ArrayList<>();
        lore.add(ChatUi.loreRail(tr("Purpose", "Назначение"), tr("Remote launch pad command console", "Удалённое управление пусковым столом"), ChatUi.SAND));
        if (padId != null && !padId.isBlank()) {
            String text = (padSummary != null && !padSummary.isBlank()) ? padSummary : padId;
            lore.add(ChatUi.loreRail(tr("Linked Pad", "Привязан стол"), text, ChatUi.MINT));
        } else {
            lore.add(ChatUi.loreRail(tr("Linked Pad", "Привязан стол"), tr("Not linked", "Не привязан"), ChatUi.MUTED));
        }
        lore.add(Component.empty());
        lore.add(ChatUi.loreAction(tr("Right-Click", "ПКМ"), tr("open tactical launch menu", "открыть тактический интерфейс")));
        lore.add(ChatUi.loreSecondaryAction(tr("Right-Click Pad", "ПКМ по столу"), tr("link tablet to launch pad", "привязать пульт к столу")));
        return lore;
    }

    private static String shortToken(UUID id) {
        String s = id.toString().replace("-", "");
        return s.substring(0, Math.min(8, s.length())).toUpperCase(Locale.ROOT);
    }

    public static void giveOrDrop(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir()) {
            return;
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(stack);
        for (ItemStack overflow : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), overflow);
        }
    }
}
