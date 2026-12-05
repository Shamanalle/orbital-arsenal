package com.kasper.orbitalarsenal.bukkit.visual;

import com.kasper.orbitalarsenal.bukkit.compat.PlayerRestrictionAdapter;
import com.kasper.orbitalarsenal.bukkit.compat.ProtocolVersionAdapter;
import com.kasper.orbitalarsenal.bukkit.config.ConfigService;
import com.kasper.orbitalarsenal.bukkit.i18n.MessageService;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.net.URI;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Standalone DualVisual manager for OrbitalArsenal's optional 3D/audio resource pack.
 * Every 3D missile, warhead, FX mesh, and orbital prop degrades cleanly to vanilla Display Entities
 * whenever a player disables or declines the resource pack.
 */
public final class PackVisuals implements Listener {

    public static final int MODEL_SLOT = 7;
    public static final String PREFIX = "orbitalarsenal:";
    public static final int MIN_SUPPORTED_PROTOCOL = 769; // Minecraft 1.21.4+
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("orbitalarsenal-pack-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final long PACK_LOAD_TIMEOUT_TICKS = 20L * 180L;
    private static final Display.Brightness SHADER_SAFE_BRIGHTNESS = new Display.Brightness(13, 14);

    private static volatile Plugin ownerPlugin;
    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();
    private static final List<Resolver> RESOLVERS = new ArrayList<>();
    private static final Set<UUID> DETAILS = ConcurrentHashMap.newKeySet();

    private final JavaPlugin plugin;
    private final ConfigService config;
    private final MessageService messages;
    private final ProtocolVersionAdapter protocolAdapter;
    private final PlayerRestrictionAdapter restrictionAdapter;
    private final NamespacedKey optedOutKey;

    private final Map<UUID, BukkitTask> waitingForLogin = new HashMap<>();
    private final Map<UUID, BukkitTask> waitingForPack = new HashMap<>();
    private final Map<UUID, BukkitTask> retryTasks = new HashMap<>();
    private final Set<UUID> retriedDownload = new HashSet<>();
    private final Map<UUID, UUID> requests = new HashMap<>();
    private final Map<UUID, BitSet> dirtySlots = new HashMap<>();

    private record Resolver(Plugin owner, Function<ItemStack, String> identify) {
    }

    public PackVisuals(
            JavaPlugin plugin,
            ConfigService config,
            MessageService messages,
            ProtocolVersionAdapter protocolAdapter,
            PlayerRestrictionAdapter restrictionAdapter
    ) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.protocolAdapter = protocolAdapter;
        this.restrictionAdapter = restrictionAdapter;
        this.optedOutKey = new NamespacedKey(plugin, "pack_opt_out");
        ownerPlugin = plugin;
    }

    public static ItemStack mark(ItemStack stack, String id) {
        if (stack != null && !stack.getType().isAir() && id != null && !id.isBlank()) {
            writeMarker(stack, PREFIX + id);
        }
        return stack;
    }

    private static boolean writeMarker(ItemStack stack, String marker) {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        CustomModelDataComponent data = meta.getCustomModelDataComponent();
        List<String> values = data.getStrings();
        if (values.size() > MODEL_SLOT) {
            String old = values.get(MODEL_SLOT);
            if (old.equals(marker) || (!old.isEmpty() && !old.startsWith(PREFIX))) {
                return false;
            }
        }
        List<String> patched = new ArrayList<>(values);
        while (patched.size() <= MODEL_SLOT) {
            patched.add("");
        }
        patched.set(MODEL_SLOT, marker);
        data.setStrings(patched);
        meta.setCustomModelDataComponent(data);
        return stack.setItemMeta(meta);
    }

    public static void registerResolver(Plugin owner, Function<ItemStack, String> resolver) {
        if (owner != null && resolver != null) {
            RESOLVERS.add(new Resolver(owner, resolver));
        }
    }

    private static boolean restore(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return false;
        }
        for (Resolver resolver : RESOLVERS) {
            String id = resolver.identify.apply(stack);
            if (id != null && !id.isBlank()) {
                return writeMarker(stack, PREFIX + id);
            }
        }
        return false;
    }

    public static boolean enabled(Player viewer) {
        return viewer != null && ACTIVE.contains(viewer.getUniqueId());
    }

    /**
     * Applies shader-safe brightness and culling bounds to Display Entities without overriding explicit brightness.
     */
    public static void ensureShaderSafeDisplay(Display display) {
        if (display == null) {
            return;
        }
        if (display.getBrightness() == null) {
            display.setBrightness(SHADER_SAFE_BRIGHTNESS);
        }
        float maxScale = 1.0f;
        try {
            var scale = display.getTransformation().getScale();
            maxScale = Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
        } catch (Throwable ignored) {
        }
        float minCull = Math.max(1.5f, Math.min(32.0f, maxScale * 2.4f));
        if (display.getDisplayWidth() < minCull) {
            display.setDisplayWidth(minCull);
        }
        if (display.getDisplayHeight() < minCull) {
            display.setDisplayHeight(minCull);
        }
        display.setShadowRadius(0.0f);
        display.setShadowStrength(0.0f);
    }

    /**
     * Registers a resource-pack-only {@link ItemDisplay} detail entity, showing it exclusively to pack viewers.
     */
    public static void detail(ItemDisplay display) {
        if (display == null) {
            return;
        }
        ensureShaderSafeDisplay(display);
        display.setVisibleByDefault(false);
        DETAILS.add(display.getUniqueId());
        Plugin owner = ownerPlugin;
        if (owner == null || !owner.isEnabled()) {
            return;
        }
        for (Player viewer : display.getWorld().getPlayers()) {
            if (enabled(viewer)) {
                viewer.showEntity(owner, display);
            }
        }
    }

    public static final class ViewChanged extends PlayerEvent {
        private static final HandlerList HANDLERS = new HandlerList();

        private ViewChanged(Player player) {
            super(player);
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLERS;
        }

        public static HandlerList getHandlerList() {
            return HANDLERS;
        }
    }

    public boolean isRemotePackConfigured() {
        return config.isResourcePackEnabled()
                && !config.getResourcePackUrl().isBlank()
                && isValidSha1(config.getResourcePackSha1());
    }

    private static boolean isValidSha1(String hex) {
        return hex != null && hex.length() == 40 && hex.matches("[0-9a-fA-F]{40}");
    }

    private boolean isClientSupported(Player player) {
        return protocolAdapter.getClientProtocol(player) >= MIN_SUPPORTED_PROTOCOL;
    }

    private void change(Player player, boolean active) {
        boolean changed = active ? ACTIVE.add(player.getUniqueId()) : ACTIVE.remove(player.getUniqueId());
        if (!changed) {
            return;
        }
        refreshDetails(player, active);
        new ViewChanged(player).callEvent();
    }

    private void refreshDetails(Player player, boolean active) {
        for (UUID id : DETAILS) {
            Entity entity = player.getWorld().getEntity(id);
            if (entity == null) {
                continue;
            }
            if (active) {
                player.showEntity(plugin, entity);
            } else {
                player.hideEntity(plugin, entity);
            }
        }
    }

    public boolean handlePackCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            String urlInfo = isRemotePackConfigured() ? config.getResourcePackUrl() : "disabled (vanilla DualVisual fallback)";
            sender.sendMessage("OrbitalArsenal Resource Pack · " + urlInfo);
            return true;
        }
        String action = (args != null && args.length >= 1) ? args[0].toLowerCase(Locale.ROOT) : "status";
        switch (action) {
            case "on" -> {
                if (!restrictionAdapter.isAuthenticated(player)) {
                    messages.sendRail(player, "pack.auth_required", ChatUi.SAND);
                    return true;
                }
                if (!isRemotePackConfigured()) {
                    messages.sendRail(player, "pack.not_configured", ChatUi.GOLD);
                    return true;
                }
                UUID id = player.getUniqueId();
                if (enabled(player) && requests.containsKey(id)) {
                    messages.sendRail(player, "pack.already_loaded", ChatUi.MINT);
                } else if (requests.containsKey(id)) {
                    messages.sendRail(player, "pack.loading", ChatUi.SAND);
                } else {
                    cancelWait(retryTasks, id);
                    retriedDownload.remove(id);
                    if (!config.isResourcePackRequired()) {
                        player.getPersistentDataContainer().remove(optedOutKey);
                    }
                    if (enabled(player)) {
                        change(player, false);
                    }
                    requestPack(player, config.isResourcePackRequired() ? PACK_ID : UUID.randomUUID(), config.getResourcePackUrl());
                }
            }
            case "local", "off" -> {
                boolean local = "local".equals(action);
                if (config.isResourcePackRequired() && isRemotePackConfigured()) {
                    messages.sendRail(player, "pack.required_notice", ChatUi.CORAL);
                    return true;
                }
                if (local && !isClientSupported(player)) {
                    messages.sendRail(player, "pack.unsupported_client", ChatUi.CORAL);
                    return true;
                }
                UUID id = player.getUniqueId();
                cancelWait(waitingForLogin, id);
                cancelWait(retryTasks, id);
                retriedDownload.remove(id);
                if (!local) {
                    player.getPersistentDataContainer().set(optedOutKey, PersistentDataType.BYTE, (byte) 1);
                }
                UUID previous = requests.remove(id);
                if (previous != null) {
                    player.removeResourcePacks(previous);
                }
                change(player, local);
                messages.sendRail(player, local ? "pack.local_enabled" : "pack.disabled", local ? ChatUi.MINT : ChatUi.SAND);
            }
            default -> {
                player.sendMessage(messages.header(player, "pack.status_title", "pack.status_subtitle"));
                String statusKey = enabled(player)
                        ? "pack.state_enabled"
                        : (requests.containsKey(player.getUniqueId()) ? "pack.state_loading" : "pack.state_vanilla");
                player.sendMessage(messages.rail(player, "pack.status_label", messages.raw(player, statusKey), ChatUi.CYAN));
                if (!config.isResourcePackRequired()) {
                    player.sendMessage(ChatUi.actions(
                            ChatUi.pillRun(messages.raw(player, "pack.btn_on"), ChatUi.GOLD, "/arsenal pack on",
                                    messages.raw(player, "pack.btn_on_hover")),
                            ChatUi.pillRun(messages.raw(player, "pack.btn_local"), ChatUi.CYAN, "/arsenal pack local",
                                    messages.raw(player, "pack.btn_local_hover")),
                            ChatUi.pillRun(messages.raw(player, "pack.btn_off"), ChatUi.MUTED, "/arsenal pack off",
                                    messages.raw(player, "pack.btn_off_hover"))
                    ));
                }
            }
        }
        return true;
    }

    public List<String> tabCompletePack(CommandSender sender, String[] args) {
        List<String> options = config.isResourcePackRequired()
                ? List.of("on", "status")
                : List.of("on", "off", "local", "status");
        if (args == null || args.length == 0) {
            return options;
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.startsWith(prefix)).toList();
    }

    private void requestPack(Player player, UUID packId, String targetUrl) {
        UUID id = player.getUniqueId();
        cancelWait(waitingForLogin, id);
        if (!isClientSupported(player)) {
            if (config.isResourcePackRequired()) {
                player.kick(Component.text(messages.raw(player, "pack.unsupported_client"), ChatUi.CORAL));
            } else {
                messages.sendRail(player, "pack.unsupported_client", ChatUi.SAND);
            }
            return;
        }
        if (enabled(player) || requests.containsKey(id)) {
            return;
        }
        String effectiveUrl = (targetUrl != null && !targetUrl.isBlank()) ? targetUrl : config.getResourcePackUrl();
        String sha1Hex = config.getResourcePackSha1();
        if (effectiveUrl.isBlank() || !isValidSha1(sha1Hex)) {
            return;
        }

        requests.put(id, packId);
        boolean required = config.isResourcePackRequired();
        if (required) {
            waitingForPack.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
                waitingForPack.remove(id);
                requests.remove(id);
                if (player.isOnline()) {
                    player.kick(Component.text(messages.raw(player, "pack.timeout_kick"), ChatUi.CORAL));
                }
            }, PACK_LOAD_TIMEOUT_TICKS));
        }

        String promptText = !config.getResourcePackPrompt().isBlank()
                ? config.getResourcePackPrompt()
                : messages.raw(player, required ? "pack.prompt_required" : "pack.prompt_optional");

        ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(packId, URI.create(effectiveUrl), sha1Hex);
        ResourcePackRequest request = ResourcePackRequest.resourcePackRequest()
                .packs(info)
                .prompt(Component.text(promptText, ChatUi.SAND))
                .required(required)
                .build();
        player.sendResourcePacks(request);
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        UUID current = requests.get(id);
        if (current == null || !current.equals(event.getID())) {
            return;
        }
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> {
                cancelWait(waitingForPack, id);
                cancelWait(retryTasks, id);
                retriedDownload.remove(id);
                change(player, true);
            }
            case DECLINED, FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> {
                requests.remove(id);
                cancelWait(waitingForPack, id);
                change(player, false);
                if (event.getStatus() == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD
                        && retriedDownload.add(id)) {
                    cancelWait(retryTasks, id);
                    String retryUrl = !config.getResourcePackFallbackUrl().isBlank()
                            ? config.getResourcePackFallbackUrl()
                            : config.getResourcePackUrl();
                    retryTasks.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        retryTasks.remove(id);
                        if (!player.isOnline() || enabled(player) || requests.containsKey(id)
                                || !restrictionAdapter.isAuthenticated(player)) {
                            return;
                        }
                        requestPack(player, config.isResourcePackRequired() ? PACK_ID : UUID.randomUUID(), retryUrl);
                    }, 40L));
                    return;
                }
                if (!config.isResourcePackRequired()) {
                    if (event.getStatus() == PlayerResourcePackStatusEvent.Status.DECLINED) {
                        player.getPersistentDataContainer().set(optedOutKey, PersistentDataType.BYTE, (byte) 1);
                        messages.sendRail(player, "pack.declined_fallback", ChatUi.SAND);
                    } else {
                        messages.sendRail(player, "pack.failed_fallback", ChatUi.SAND);
                    }
                    return;
                }
                player.kick(Component.text(messages.raw(player, "pack.required_kick"), ChatUi.CORAL));
            }
            default -> {
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                refreshInventory(player.getInventory());
            }
        });
        if (!isRemotePackConfigured()) {
            return;
        }
        UUID id = player.getUniqueId();
        cancelWait(waitingForLogin, id);
        if (enabled(player) || requests.containsKey(id)
                || (!config.isResourcePackRequired()
                && player.getPersistentDataContainer().has(optedOutKey, PersistentDataType.BYTE))) {
            return;
        }
        waitingForLogin.put(id, Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                cancelWait(waitingForLogin, id);
            } else if (restrictionAdapter.isAuthenticated(player)) {
                requestPack(player, PACK_ID, config.getResourcePackUrl());
            }
        }, 1L, 20L));
    }

    @EventHandler
    public void onWorldChanged(PlayerChangedWorldEvent event) {
        Player viewer = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (viewer.isOnline()) {
                refreshDetails(viewer, enabled(viewer));
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        cancelWait(waitingForLogin, id);
        cancelWait(waitingForPack, id);
        cancelWait(retryTasks, id);
        retriedDownload.remove(id);
        requests.remove(id);
        ACTIVE.remove(id);
        dirtySlots.remove(id);
    }

    @EventHandler
    public void onDetailsLoaded(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!(entity instanceof ItemDisplay display) || !DETAILS.contains(display.getUniqueId())) {
                continue;
            }
            ensureShaderSafeDisplay(display);
            display.setVisibleByDefault(false);
            for (Player viewer : event.getWorld().getPlayers()) {
                if (enabled(viewer)) {
                    viewer.showEntity(plugin, display);
                } else {
                    viewer.hideEntity(plugin, display);
                }
            }
        }
    }

    @EventHandler
    public void onRemove(EntityRemoveEvent event) {
        if (event.getEntity() instanceof ItemDisplay display
                && (event.getCause() != EntityRemoveEvent.Cause.UNLOAD || !display.isPersistent())) {
            DETAILS.remove(display.getUniqueId());
        }
    }

    @EventHandler
    public void onOwnerDisabled(PluginDisableEvent event) {
        RESOLVERS.removeIf(resolver -> resolver.owner == event.getPlugin());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        Inventory inventory = event.getInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory().equals(inventory)) {
                refreshInventory(inventory);
            }
        });
    }

    @EventHandler
    public void onSlot(PlayerInventorySlotChangeEvent event) {
        Player player = event.getPlayer();
        int slot = event.getSlot();
        if (slot < 0 || slot >= player.getInventory().getSize() || !event.getNewItemStack().hasItemMeta()) {
            return;
        }
        UUID id = player.getUniqueId();
        BitSet slots = dirtySlots.get(id);
        if (slots == null) {
            slots = new BitSet();
            dirtySlots.put(id, slots);
            Bukkit.getScheduler().runTask(plugin, () -> {
                BitSet changes = dirtySlots.remove(id);
                if (changes == null || !player.isOnline()) {
                    return;
                }
                Inventory inventory = player.getInventory();
                for (int s = changes.nextSetBit(0); s >= 0; s = changes.nextSetBit(s + 1)) {
                    ItemStack stack = inventory.getItem(s);
                    if (restore(stack)) {
                        inventory.setItem(s, stack);
                    }
                }
            });
        }
        slots.set(slot);
    }

    private static void refreshInventory(Inventory inv) {
        for (int slot = 0; slot < inv.getSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            if (restore(stack)) {
                inv.setItem(slot, stack);
            }
        }
    }

    private static void cancelWait(Map<UUID, BukkitTask> tasks, UUID id) {
        BukkitTask task = tasks.remove(id);
        if (task != null) {
            task.cancel();
        }
    }

    public void shutdown() {
        waitingForLogin.values().forEach(BukkitTask::cancel);
        waitingForLogin.clear();
        waitingForPack.values().forEach(BukkitTask::cancel);
        waitingForPack.clear();
        retryTasks.values().forEach(BukkitTask::cancel);
        retryTasks.clear();
        retriedDownload.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            change(player, false);
        }
        requests.clear();
        ACTIVE.clear();
        RESOLVERS.clear();
        DETAILS.clear();
        dirtySlots.clear();
        ownerPlugin = null;
    }
}
