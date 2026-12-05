package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.api.OrbitTransferEvent;
import com.kasper.orbitalarsenal.bukkit.OrbitalArsenalPlugin;
import com.kasper.orbitalarsenal.bukkit.compat.PlayerRestrictionAdapter;
import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import com.kasper.orbitalarsenal.common.model.ImpactMode;
import com.kasper.orbitalarsenal.common.model.WarheadClass;
import com.kasper.orbitalarsenal.common.model.WarheadProfile;
import com.kasper.orbitalarsenal.common.rollback.CraterSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * Command controller and tab completer for {@code /arsenal} (aliases: {@code orbitalarsenal},
 * {@code rockets}, {@code rocket}, {@code missile}, {@code icbm}, {@code space}, etc.)
 * and {@code /orbit}.
 */
public final class RocketCommandController implements CommandExecutor, TabCompleter {

    public static final String ORBIT_FREE_PERMISSION = "orbitalarsenal.orbit.free";

    private static final long TRANSFER_CONFIRM_WINDOW_MS = 15_000L;
    private static final Set<String> ARENA_WORLDS = Set.of(
            "events", "duel_arena", "pvp_arena", "ffa_arena"
    );

    private static final List<String> GIVE_KEYS = List.of(
            "pad", "designator", "tablet", "shard",
            "jet_module", "chute_pack", "gravity_grapple", "space_nectar",
            "star_flare", "cargo_beacon", "evac_beacon", "astro_scanner", "kit",
            "nuke", "tsar", "mirv", "thermobaric", "kinetic", "singularity",
            "emp", "cryo", "cruise", "bunker_buster", "cluster", "incendiary",
            "supernova", "interceptor", "spacecraft"
    );
    private static final Set<String> KNOWN_NON_WARHEAD_GIVE_KEYS = Set.of(
            "kit", "комплект",
            "pad", "launch_pad", "launchpad", "стол", "комплекс",
            "designator", "laser", "spyglass", "целеуказатель", "лазер",
            "tablet", "pult", "console", "пульт", "планшет",
            "shard", "meteor", "meteor_shard", "осколок", "метеорит",
            "jet", "jet_module", "jetpack", "гравимодуль", "модуль",
            "chute", "chute_pack", "parachute", "ранец", "парашют",
            "flare", "star_flare", "сигнал", "ракетница",
            "beacon", "cargo_beacon", "cargo", "маяк", "доставка",
            "scanner", "astro_scanner", "сканер",
            "nectar", "space_nectar", "нектар",
            "grapple", "gravity_grapple", "гарпун", "трос",
            "evac", "evac_beacon", "evacuation", "маяк_эвакуации", "эвакуация"
    );
    private static final List<String> STRIKE_TYPES = List.of(
            "nuke", "tsar", "mirv", "thermobaric", "kinetic", "singularity",
            "emp", "cryo", "cruise", "bunker_buster", "cluster", "incendiary", "supernova"
    );
    private static final List<String> MODE_KEYS = List.of("safe", "rollback", "destroy");
    private static final List<String> AMOUNT_SUGGESTIONS = List.of("1", "2", "4", "8", "16");

    private enum TransferKind {
        TO_ORBIT,
        RETURN_FROM_ORBIT
    }

    private record PendingTransfer(
            TransferKind kind,
            String deferredCommand,
            Location targetLocation,
            long expiresAtMs
    ) {}

    private final OrbitalArsenalPlugin plugin;
    private final Map<UUID, PendingTransfer> pendingTransfers = new ConcurrentHashMap<>();
    private final Set<UUID> returnCommandBypass = ConcurrentHashMap.newKeySet();

    public RocketCommandController(OrbitalArsenalPlugin plugin) {
        this.plugin = plugin;
    }

    private String tr(CommandSender viewer, String en, String ru) {
        return plugin.getMessageService().isRussian(viewer) ? ru : en;
    }

    private boolean hasFreeOrbitTransfer(Player player) {
        return player != null && (plugin.isAdmin(player) || player.hasPermission(ORBIT_FREE_PERMISSION));
    }

    private double effectiveTransferCost(Player player, double configuredCost) {
        if (configuredCost <= 0.0 || hasFreeOrbitTransfer(player)) {
            return 0.0;
        }
        // Zero-hard-dependency fallback: when Vault is not installed on bare Paper, transfers are free.
        // When Vault IS enabled, enforce the Vault economy provider (fail-closed if provider missing).
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return 0.0;
        }
        return configuredCost;
    }

    public void shutdown() {
        pendingTransfers.clear();
        returnCommandBypass.clear();
    }

    public void clearPlayer(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        pendingTransfers.remove(playerUuid);
        returnCommandBypass.remove(playerUuid);
    }

    public boolean isReturnCommandBypassed(UUID playerUuid) {
        return playerUuid != null && returnCommandBypass.contains(playerUuid);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Direct /orbit (/орбита) command
        if ("orbit".equalsIgnoreCase(command.getName())) {
            if (args.length >= 1) {
                String arg0 = args[0].toLowerCase(Locale.ROOT);
                if ("race".equals(arg0) || "leaderboard".equals(arg0) || "гонка".equals(arg0)
                        || "аполлон".equals(arg0) || "apollo".equals(arg0)) {
                    sendRaceLeaderboard(plugin, sender);
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                if ("confirm".equals(arg0) || "подтвердить".equals(arg0) || "yes".equals(arg0) || "да".equals(arg0)) {
                    handleOrbitTransferRequest(player, true);
                    return true;
                }
                if ("cancel".equals(arg0) || "отмена".equals(arg0)) {
                    handleCancelTransfer(player);
                    return true;
                }
                if ("return".equals(arg0) || "возврат".equals(arg0) || "выход".equals(arg0)) {
                    handlePaidReturnCommand(player, false);
                    return true;
                }
            }
            if (!(sender instanceof Player player)) {
                plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                return true;
            }
            handleOrbitTransferRequest(player, false);
            return true;
        }

        // /arsenal (and aliases: orbitalarsenal, rockets, rocket, missile, icbm, space, etc.)
        if (args.length >= 1) {
            String first = args[0].toLowerCase(Locale.ROOT);

            // Resource pack toggle (/arsenal pack [on|off|local|status])
            if ("pack".equals(first) || "пак".equals(first) || "resourcepack".equals(first) || "ресурспак".equals(first)) {
                String[] tail = args.length > 1 ? Arrays.copyOfRange(args, 1, args.length) : new String[0];
                return plugin.getPackVisuals().handlePackCommand(sender, tail);
            }

            // Orbit hub subcommand (/arsenal orbit [confirm|cancel|return|station|rebuild|race|leaderboard|atlas|forge|bridge|observatory])
            if ("orbit".equals(first) || "орбита".equals(first) || "transfer".equals(first) || "трансфер".equals(first)) {
                handleOrbitSubcommand(sender, args);
                return true;
            }

            if ("confirmorbit".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                handleOrbitTransferRequest(player, true);
                return true;
            }

            if ("return".equals(first) || "возврат".equals(first) || "выход".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                handlePaidReturnCommand(player, false);
                return true;
            }

            if ("confirmreturn".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                handlePaidReturnCommand(player, true);
                return true;
            }

            if ("canceltransfer".equals(first)) {
                if (sender instanceof Player player) {
                    handleCancelTransfer(player);
                }
                return true;
            }

            if ("eject".equals(first) || "катапульта".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                if (!plugin.getFlightEngine().isRidingRocket(player.getUniqueId())) {
                    player.sendMessage(Component.text(tr(
                            player,
                            "✖ You are not currently aboard a rocket.",
                            "✖ Вы сейчас не находитесь на борту ракеты."
                    ), ChatUi.CORAL));
                    return true;
                }
                plugin.getFlightEngine().deployEmergencyParachute(player);
                return true;
            }

            if ("stats".equals(first) || "статистика".equals(first)) {
                handleStats(sender, args);
                return true;
            }

            if ("forge".equals(first) || "синтезатор".equals(first) || "кузня".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                plugin.getGuiManager().openAstroForgeMenu(player);
                return true;
            }

            if ("bridge".equals(first) || "цуп".equals(first) || "мостик".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                plugin.getGuiManager().openStationBridgeMenu(player);
                return true;
            }

            if ("cargo".equals(first) || "груз".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                plugin.getGuiManager().openCargoPodSendMenu(player);
                return true;
            }

            if ("atlas".equals(first) || "атлас".equals(first) || "explorer".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                plugin.getGuiManager().openOrbitAtlasMenu(player);
                return true;
            }

            if ("race".equals(first) || "leaderboard".equals(first) || "гонка".equals(first)
                    || "аполлон".equals(first) || "apollo".equals(first)) {
                sendRaceLeaderboard(plugin, sender);
                return true;
            }

            if ("observatory".equals(first) || "обсерватория".equals(first) || "зеркало".equals(first)) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return true;
                }
                plugin.getGuiManager().openObservatoryMenu(player);
                return true;
            }

            if ("help".equals(first) || "помощь".equals(first) || "?".equals(first)) {
                if (plugin.isAdmin(sender)) {
                    sendAdminHelp(sender);
                } else {
                    sendPlayerOverview(sender);
                }
                return true;
            }

            if ("gui".equals(first) || "menu".equals(first) || "panel".equals(first)
                    || "пульт".equals(first) || "меню".equals(first)) {
                if (plugin.isAdmin(sender)) {
                    if (sender instanceof Player player) {
                        plugin.getGuiManager().openAdminPanel(player);
                    } else {
                        sendAdminHelp(sender);
                    }
                } else {
                    sendPlayerOverview(sender);
                }
                return true;
            }
        }

        // Non-admin handling
        if (!plugin.isAdmin(sender)) {
            if (sender instanceof Player player && args.length == 0) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (plugin.getItemCatalog().isTablet(hand)) {
                    String padId = plugin.getItemCatalog().getLinkedPadId(hand);
                    if (padId != null && plugin.getDataStore().getPad(padId) != null) {
                        plugin.getGuiManager().openPadMenu(player, padId);
                        return true;
                    }
                }
            }
            if (args.length > 0) {
                plugin.getMessageService().send(sender, "errors.no_permission", ChatUi.CORAL);
                return true;
            }
            sendPlayerOverview(sender);
            return true;
        }

        // Admin with no args -> open Admin Panel GUI (or help in console)
        if (args.length == 0) {
            if (sender instanceof Player player) {
                plugin.getGuiManager().openAdminPanel(player);
            } else {
                sendAdminHelp(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "give", "выдать" -> handleGive(sender, args);
            case "strike", "launch", "удар", "пуск" -> handleStrike(sender, args);
            case "status", "статус" -> handleStatus(sender);
            case "pads", "столы" -> handlePads(sender);
            case "space", "космос" -> handleSpace(sender, args);
            case "undo", "rollback", "откат" -> handleUndo(sender, args);
            case "abort", "stop", "отмена" -> handleAbort(sender);
            case "reload", "перезагрузка" -> handleReload(sender);
            default -> sender.sendMessage(Component.text(tr(
                    sender,
                    "✖ Unknown subcommand \"" + args[0] + "\". Use /arsenal help.",
                    "✖ Неизвестная подкоманда «" + args[0] + "». Используйте /arsenal help."
            ), ChatUi.CORAL));
        }
        return true;
    }

    private void handleOrbitSubcommand(CommandSender sender, String[] args) {
        if (args.length < 2) {
            if (!(sender instanceof Player player)) {
                plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                return;
            }
            handleOrbitTransferRequest(player, false);
            return;
        }

        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "confirm", "подтвердить", "yes", "да" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                handleOrbitTransferRequest(player, true);
            }
            case "cancel", "отмена" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                handleCancelTransfer(player);
            }
            case "return", "возврат", "выход" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                handlePaidReturnCommand(player, false);
            }
            case "station", "станция" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                if (plugin.isAdmin(player)) {
                    plugin.allowOrbitEntry(player.getUniqueId(), 5_000L);
                    plugin.getSpaceOrbitManager().teleportAdminToStation(player);
                } else {
                    handleOrbitTransferRequest(player, false);
                }
            }
            case "rebuild", "перестроить" -> {
                if (!plugin.isAdmin(sender)) {
                    plugin.getMessageService().send(sender, "errors.no_permission", ChatUi.CORAL);
                    return;
                }
                plugin.getSpaceOrbitManager().rebuildOrbitalSector(sender);
            }
            case "race", "leaderboard", "гонка", "аполлон", "apollo" -> sendRaceLeaderboard(plugin, sender);
            case "atlas", "атлас", "explorer" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                plugin.getGuiManager().openOrbitAtlasMenu(player);
            }
            case "forge", "синтезатор", "кузня" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                plugin.getGuiManager().openAstroForgeMenu(player);
            }
            case "bridge", "цуп", "мостик" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                plugin.getGuiManager().openStationBridgeMenu(player);
            }
            case "observatory", "обсерватория", "зеркало" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                plugin.getGuiManager().openObservatoryMenu(player);
            }
            default -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().send(sender, "commands.player_only", ChatUi.CORAL);
                    return;
                }
                handleOrbitTransferRequest(player, false);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Express Orbital Transfer & Emergency Return (with Vault + orbit.free bypass)
    // ─────────────────────────────────────────────────────────────────────

    public void handleOrbitTransferRequest(Player player, boolean explicitConfirm) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID pid = player.getUniqueId();
        String station = plugin.getStationName();
        String craft = plugin.getCraftName();

        if (plugin.isAdmin(player)) {
            pendingTransfers.remove(pid);
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Admin access: free express transfer to " + station + " Station.",
                    "▸ Админ-доступ: бесплатный трансфер на станцию «" + station + "»."
            ), ChatUi.CYAN));
            plugin.allowOrbitEntry(pid, 5_000L);
            plugin.getSpaceOrbitManager().teleportToOrbitExpress(player);
            return;
        }

        if (plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ You are already in the Orbit sector. Use a Drop Pod, Evac Beacon, or /arsenal return to descend.",
                    "▸ Вы уже находитесь в секторе «Орбита». Для возврата используйте капсулу станции, маяк эвакуации или /arsenal return."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiClick(player);
            return;
        }

        if (!checkTransferRestrictions(player, true)) {
            return;
        }

        if (!plugin.getDataStore().hasFlownToOrbit(pid)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Express orbit transfer unlocks after your first flight aboard " + craft + ".",
                    "✖ Быстрый трансфер на орбиту открывается после первого самостоятельного полёта на корабле «" + craft + "»."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        double cost = effectiveTransferCost(player, plugin.getOrbitTransferToCost());
        String costText = cost > 0.0
                ? plugin.formatCurrency(cost)
                : tr(player, "Free", "Бесплатно");

        if (cost <= 0.0) {
            PendingTransfer existing = getActivePending(pid);
            pendingTransfers.remove(pid);
            Location customTarget = (existing != null && existing.kind() == TransferKind.TO_ORBIT)
                    ? existing.targetLocation()
                    : null;
            executeOrbitEntryTransfer(player, customTarget, 0.0, costText);
            return;
        }

        if (!plugin.isEconomyAvailable()) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Economy service is temporarily unavailable. Please try again later.",
                    "✖ Служба оплаты временно недоступна. Повторите попытку позже."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        double balance = plugin.getPlayerBalance(player);
        if (balance < cost) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Insufficient funds for orbital transfer: required " + costText + ", you have " + plugin.formatCurrency(balance) + ".",
                    "✖ Недостаточно средств для трансфера на орбиту: нужно " + costText + ", у вас " + plugin.formatCurrency(balance) + "."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        PendingTransfer existing = getActivePending(pid);
        boolean matchesPending = existing != null
                && existing.kind() == TransferKind.TO_ORBIT
                && (explicitConfirm || existing.targetLocation() == null);
        if (matchesPending) {
            pendingTransfers.remove(pid);
            if (!plugin.withdrawCurrency(player, cost)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Failed to charge " + costText + ". Please check your balance.",
                        "✖ Не удалось списать " + costText + ". Проверьте ваш баланс."
                ), ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            executeOrbitEntryTransfer(player, existing.targetLocation(), cost, costText);
            return;
        }

        if (explicitConfirm) {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Transfer confirmation expired (15s). Please repeat the command.",
                    "▸ Срок подтверждения трансфера истёк (15 сек.). Повторите команду."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiClick(player);
            return;
        }

        pendingTransfers.put(pid, new PendingTransfer(
                TransferKind.TO_ORBIT,
                null,
                null,
                System.currentTimeMillis() + TRANSFER_CONFIRM_WINDOW_MS
        ));
        player.sendMessage(ChatUi.header("", tr(player, "Express Orbit Transfer", "Быстрый трансфер на Орбиту"), costText));
        player.sendMessage(ChatUi.rail(
                tr(player, "Route", "Маршрут"),
                tr(player, station + " Station Docking Bay", "Стыковочный шлюз станции «" + station + "»"),
                ChatUi.CYAN
        ));
        player.sendMessage(ChatUi.rail(tr(player, "Fee", "Стоимость"), costText, ChatUi.GOLD));
        player.sendMessage(ChatUi.rail(tr(player, "Balance", "Баланс"), plugin.formatCurrency(balance), ChatUi.MINT));
        player.sendMessage(ChatUi.railText(tr(
                player,
                "Click Confirm below or repeat /orbit within 15s.",
                "Нажмите кнопку ниже или повторите /orbit за 15 сек."
        ), ChatUi.SAND));
        player.sendMessage(ChatUi.actions(
                ChatUi.pillRun(
                        tr(player, "Confirm · " + costText, "Подтвердить · " + costText),
                        ChatUi.MINT,
                        "/arsenal confirmorbit",
                        tr(player, "Pay " + costText + " and transfer to the station", "Списать " + costText + " и перелететь на станцию")
                ),
                ChatUi.pillRun(
                        tr(player, "Cancel", "Отмена"),
                        ChatUi.CORAL,
                        "/arsenal canceltransfer",
                        tr(player, "Cancel orbital transfer", "Отменить орбитальный трансфер")
                )
        ));
        plugin.getSoundUtil().playUiClick(player);
    }

    private void executeOrbitEntryTransfer(Player player, Location customTarget, double chargedCost, String costText) {
        UUID pid = player.getUniqueId();
        String station = plugin.getStationName();
        plugin.allowOrbitEntry(pid, 5_000L);
        String arrivalSummary;
        if (customTarget != null && customTarget.getWorld() != null) {
            plugin.getSpaceOrbitManager().teleportToOrbitLocation(player, customTarget);
            String sector = plugin.getSpaceOrbitManager().getSectorName(customTarget);
            arrivalSummary = sector + " (" + customTarget.getBlockX() + ", " + customTarget.getBlockY() + ", " + customTarget.getBlockZ() + ")";
        } else {
            plugin.getSpaceOrbitManager().teleportToOrbitExpress(player);
            arrivalSummary = tr(
                    player,
                    station + " Station · Orbit Sector",
                    "Станция «" + station + "» · Сектор «Орбита»"
            );
        }
        player.sendMessage(ChatUi.header("", tr(player, "Orbital Transfer", "Орбитальный трансфер"), tr(player, "Complete", "Выполнен")));
        if (chargedCost > 0.0) {
            player.sendMessage(ChatUi.rail(tr(player, "Charged", "Списано"), costText, ChatUi.GOLD));
            player.sendMessage(ChatUi.rail(tr(player, "Balance", "Баланс"), plugin.formatCurrency(plugin.getPlayerBalance(player)), ChatUi.MINT));
        }
        player.sendMessage(ChatUi.rail(tr(player, "Arrival", "Прибытие"), arrivalSummary, ChatUi.CYAN));
    }

    /**
     * Prompts confirmation for a paid transfer to a specific location in the Orbit world (e.g., a lunar base /home).
     */
    public void requestPaidEntryToLocation(Player player, Location targetLoc) {
        if (player == null || !player.isOnline() || targetLoc == null || targetLoc.getWorld() == null) {
            return;
        }
        UUID pid = player.getUniqueId();

        if (plugin.isAdmin(player)) {
            pendingTransfers.remove(pid);
            plugin.allowOrbitEntry(pid, 5_000L);
            plugin.getSpaceOrbitManager().teleportToOrbitLocation(player, targetLoc);
            return;
        }

        if (!checkTransferRestrictions(player, true)) {
            return;
        }

        if (!plugin.getDataStore().hasFlownToOrbit(pid)) {
            String craft = plugin.getCraftName();
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Teleporting into space unlocks after your first flight aboard " + craft + ".",
                    "✖ Телепортация в космос открывается после первого самостоятельного полёта на корабле «" + craft + "»."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        double cost = effectiveTransferCost(player, plugin.getOrbitTransferToCost());
        String costText = cost > 0.0 ? plugin.formatCurrency(cost) : tr(player, "Free", "Бесплатно");
        if (cost <= 0.0) {
            pendingTransfers.remove(pid);
            executeOrbitEntryTransfer(player, targetLoc, 0.0, costText);
            return;
        }

        if (!plugin.isEconomyAvailable()) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Economy service is temporarily unavailable. Please try again later.",
                    "✖ Служба оплаты временно недоступна. Повторите попытку позже."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        double balance = plugin.getPlayerBalance(player);
        if (balance < cost) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Insufficient funds for space transfer: required " + costText + ", you have " + plugin.formatCurrency(balance) + ".",
                    "✖ Недостаточно средств для перелёта в космос: нужно " + costText + ", у вас " + plugin.formatCurrency(balance) + "."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        pendingTransfers.put(pid, new PendingTransfer(
                TransferKind.TO_ORBIT,
                null,
                targetLoc.clone(),
                System.currentTimeMillis() + TRANSFER_CONFIRM_WINDOW_MS
        ));
        String sector = plugin.getSpaceOrbitManager().getSectorName(targetLoc);
        String targetSummary = sector + " (" + targetLoc.getBlockX() + ", " + targetLoc.getBlockY() + ", " + targetLoc.getBlockZ() + ")";
        player.sendMessage(ChatUi.header("", tr(player, "Orbital Transfer", "Орбитальный трансфер"), costText));
        player.sendMessage(ChatUi.rail(tr(player, "Destination", "Пункт прибытия"), targetSummary, ChatUi.CYAN));
        player.sendMessage(ChatUi.rail(tr(player, "Fee", "Стоимость"), costText, ChatUi.GOLD));
        player.sendMessage(ChatUi.rail(tr(player, "Balance", "Баланс"), plugin.formatCurrency(balance), ChatUi.MINT));
        player.sendMessage(ChatUi.railText(tr(
                player,
                "Confirm within 15s to authorize the transfer.",
                "Подтвердите в течение 15 сек., чтобы оплатить перелёт."
        ), ChatUi.SAND));
        player.sendMessage(ChatUi.actions(
                ChatUi.pillRun(
                        tr(player, "Confirm · " + costText, "Подтвердить · " + costText),
                        ChatUi.MINT,
                        "/arsenal confirmorbit",
                        tr(player, "Pay " + costText + " and travel to this Orbit location", "Списать " + costText + " и перелететь в указанную точку Орбиты")
                ),
                ChatUi.pillRun(
                        tr(player, "Cancel", "Отмена"),
                        ChatUi.CORAL,
                        "/arsenal canceltransfer",
                        tr(player, "Cancel orbital transfer", "Отменить орбитальный трансфер")
                )
        ));
        plugin.getSoundUtil().playUiClick(player);
    }

    /**
     * Prompts confirmation for a paid exit from Orbit to a specific surface destination (e.g., from a /homes GUI).
     */
    public void requestPaidExitToLocation(Player player, Location targetLoc) {
        if (player == null || !player.isOnline() || targetLoc == null || targetLoc.getWorld() == null) {
            return;
        }
        UUID pid = player.getUniqueId();

        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            return;
        }
        if (plugin.isAdmin(player)) {
            pendingTransfers.remove(pid);
            plugin.allowOrbitExit(pid, 15_000L);
            player.teleport(targetLoc);
            return;
        }
        if (!checkTransferRestrictions(player, false)) {
            return;
        }

        double cost = effectiveTransferCost(player, plugin.getOrbitTransferReturnCost());
        if (cost <= 0.0) {
            pendingTransfers.remove(pid);
            performCustomSurfaceExit(player, targetLoc, 0.0, false);
            return;
        }

        String costText = plugin.formatCurrency(cost);
        if (!plugin.isEconomyAvailable()) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Economy service is temporarily unavailable. Use a station Drop Pod or Evac Beacon.",
                    "✖ Служба оплаты временно недоступна. Используйте спускаемую капсулу или маяк эвакуации."
            ), ChatUi.CORAL));
            sendNoSoftlockStationDirections(player);
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        String destSummary = formatWorldName(player, targetLoc.getWorld())
                + " (" + targetLoc.getBlockX() + ", " + targetLoc.getBlockY() + ", " + targetLoc.getBlockZ() + ")";
        player.sendMessage(ChatUi.header("", tr(player, "Emergency Orbit Return", "Экстренный возврат с Орбиты"), costText));
        player.sendMessage(ChatUi.rail(
                tr(player, "Free Return", "Бесплатно"),
                tr(player, "Station Drop Pod Bay (-Z) or Evac Beacon", "Спускаемая капсула на станции (-Z) или Посадочный маяк"),
                ChatUi.MINT
        ));
        player.sendMessage(ChatUi.rail(
                tr(player, "Destination", "Точка выхода"),
                destSummary + " · " + costText,
                ChatUi.GOLD
        ));
        double bal = plugin.getPlayerBalance(player);
        player.sendMessage(ChatUi.rail(
                tr(player, "Balance", "Баланс"),
                plugin.formatCurrency(bal),
                bal >= cost ? ChatUi.CYAN : ChatUi.CORAL
        ));
        if (bal < cost) {
            pendingTransfers.remove(pid);
            sendNoSoftlockStationDirections(player);
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        pendingTransfers.put(pid, new PendingTransfer(
                TransferKind.RETURN_FROM_ORBIT,
                null,
                targetLoc.clone(),
                System.currentTimeMillis() + TRANSFER_CONFIRM_WINDOW_MS
        ));
        player.sendMessage(ChatUi.railText(tr(
                player,
                "Confirm within 15s to authorize the emergency return.",
                "Подтвердите в течение 15 сек., чтобы списать оплату."
        ), ChatUi.SAND));
        player.sendMessage(ChatUi.actions(
                ChatUi.pillRun(
                        tr(player, "Confirm · " + costText, "Подтвердить · " + costText),
                        ChatUi.MINT,
                        "/arsenal confirmreturn",
                        tr(player, "Pay " + costText + " and return to the surface immediately", "Списать " + costText + " и немедленно перелететь на планету")
                ),
                ChatUi.pillRun(
                        tr(player, "Cancel", "Отмена"),
                        ChatUi.CORAL,
                        "/arsenal canceltransfer",
                        tr(player, "Cancel emergency return", "Отменить экстренный возврат")
                )
        ));
        plugin.getSoundUtil().playUiClick(player);
    }

    /**
     * Prompts confirmation for a paid emergency return from Orbit.
     * Invoked from {@code /arsenal return} ({@code deferredCommand == null}) and intercepted commands
     * ({@code /spawn}, {@code /home}, {@code /tpa}, {@code /warp}, {@code /back}, {@code /rtp}).
     */
    public void requestPaidReturn(Player player, String deferredCommand) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID pid = player.getUniqueId();

        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Emergency return is only available inside the Orbit sector.",
                    "✖ Экстренный возврат доступен только в секторе «Орбита»."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        if (plugin.isAdmin(player)) {
            pendingTransfers.remove(pid);
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Admin access: free surface return.",
                    "▸ Админ-доступ: бесплатный возврат на поверхность."
            ), ChatUi.CYAN));
            if (deferredCommand != null && !deferredCommand.isBlank()) {
                executeDeferredReturnCommand(player, deferredCommand);
            } else {
                plugin.getSpaceOrbitManager().teleportReturnExpress(player);
            }
            return;
        }

        if (!checkTransferRestrictions(player, false)) {
            return;
        }

        double cost = effectiveTransferCost(player, plugin.getOrbitTransferReturnCost());
        if (cost <= 0.0) {
            pendingTransfers.remove(pid);
            if (deferredCommand != null && !deferredCommand.isBlank()) {
                executeDeferredReturnCommand(player, deferredCommand);
            } else {
                plugin.getSpaceOrbitManager().teleportReturnExpress(player);
            }
            return;
        }

        String costText = plugin.formatCurrency(cost);
        if (!plugin.isEconomyAvailable()) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Economy service is temporarily unavailable. Use a station Drop Pod or Evac Beacon.",
                    "✖ Служба оплаты временно недоступна. Используйте спускаемую капсулу станции или маяк эвакуации."
            ), ChatUi.CORAL));
            sendNoSoftlockStationDirections(player);
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        String normalizedCmd = (deferredCommand != null && !deferredCommand.isBlank()) ? deferredCommand.trim() : null;
        player.sendMessage(ChatUi.header("", tr(player, "Emergency Orbit Return", "Экстренный возврат с Орбиты"), costText));
        player.sendMessage(ChatUi.rail(
                tr(player, "Free Return", "Бесплатно"),
                tr(player, "Station Drop Pod Bay (-Z) or Evac Beacon", "Спускаемая капсула на станции (-Z) или Посадочный маяк"),
                ChatUi.MINT
        ));
        player.sendMessage(ChatUi.rail(
                tr(player, "Instant Exit", "Мгновенный выход"),
                costText + (normalizedCmd != null
                        ? " (/" + normalizedCmd + ")"
                        : tr(player, " (surface return)", " (возврат на поверхность)")),
                ChatUi.GOLD
        ));
        double bal = plugin.getPlayerBalance(player);
        player.sendMessage(ChatUi.rail(
                tr(player, "Balance", "Баланс"),
                plugin.formatCurrency(bal),
                bal >= cost ? ChatUi.CYAN : ChatUi.CORAL
        ));
        if (bal < cost) {
            pendingTransfers.remove(pid);
            sendNoSoftlockStationDirections(player);
            plugin.getSoundUtil().playUiError(player);
            return;
        }
        pendingTransfers.put(pid, new PendingTransfer(
                TransferKind.RETURN_FROM_ORBIT,
                normalizedCmd,
                null,
                System.currentTimeMillis() + TRANSFER_CONFIRM_WINDOW_MS
        ));
        player.sendMessage(ChatUi.railText(tr(
                player,
                "Confirm within 15s to authorize the emergency return.",
                "Подтвердите в течение 15 сек., чтобы списать оплату."
        ), ChatUi.SAND));
        player.sendMessage(ChatUi.actions(
                ChatUi.pillRun(
                        tr(player, "Confirm · " + costText, "Подтвердить · " + costText),
                        ChatUi.MINT,
                        "/arsenal confirmreturn",
                        tr(player, "Pay " + costText + " and return to the surface immediately", "Списать " + costText + " и немедленно вернуться на планету")
                ),
                ChatUi.pillRun(
                        tr(player, "Cancel", "Отмена"),
                        ChatUi.CORAL,
                        "/arsenal canceltransfer",
                        tr(player, "Cancel emergency return", "Отменить экстренный возврат")
                )
        ));
        plugin.getSoundUtil().playUiClick(player);
    }

    private void handlePaidReturnCommand(Player player, boolean explicitConfirm) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID pid = player.getUniqueId();

        if (!plugin.getSpaceOrbitManager().isInOrbitWorld(player)) {
            pendingTransfers.remove(pid);
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Emergency return is only available inside the Orbit sector.",
                    "✖ Экстренный возврат доступен только в секторе «Орбита»."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return;
        }

        if (plugin.isAdmin(player)) {
            pendingTransfers.remove(pid);
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Admin access: free surface return.",
                    "▸ Админ-доступ: бесплатный возврат на поверхность."
            ), ChatUi.CYAN));
            plugin.getSpaceOrbitManager().teleportReturnExpress(player);
            return;
        }

        PendingTransfer existing = getActivePending(pid);
        if (existing != null && existing.kind() == TransferKind.RETURN_FROM_ORBIT) {
            if (!checkTransferRestrictions(player, false)) {
                return;
            }
            double cost = effectiveTransferCost(player, plugin.getOrbitTransferReturnCost());
            Location customExit = existing.targetLocation();
            String deferred = existing.deferredCommand();

            if (customExit != null && customExit.getWorld() != null) {
                pendingTransfers.remove(pid);
                performCustomSurfaceExit(player, customExit, cost, true);
                return;
            }

            if (cost > 0.0) {
                String costText = plugin.formatCurrency(cost);
                if (!plugin.isEconomyAvailable()) {
                    player.sendMessage(Component.text(tr(
                            player,
                            "✖ Economy service is temporarily unavailable.",
                            "✖ Служба оплаты временно недоступна."
                    ), ChatUi.CORAL));
                    sendNoSoftlockStationDirections(player);
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                double balance = plugin.getPlayerBalance(player);
                if (balance < cost) {
                    player.sendMessage(Component.text(tr(
                            player,
                            "✖ Insufficient funds: required " + costText + ", you have " + plugin.formatCurrency(balance) + ".",
                            "✖ Недостаточно средств: нужно " + costText + ", у вас " + plugin.formatCurrency(balance) + "."
                    ), ChatUi.CORAL));
                    sendNoSoftlockStationDirections(player);
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                if (!plugin.withdrawCurrency(player, cost)) {
                    player.sendMessage(Component.text(tr(
                            player,
                            "✖ Failed to charge " + costText + ". Please check your balance.",
                            "✖ Не удалось списать " + costText + ". Проверьте ваш баланс."
                    ), ChatUi.CORAL));
                    plugin.getSoundUtil().playUiError(player);
                    return;
                }
                player.sendMessage(Component.text(tr(
                        player,
                        "✔ Charged " + costText + " for emergency Orbit return.",
                        "✔ Списано " + costText + " за экстренный возврат с Орбиты."
                ), ChatUi.MINT));
            }
            pendingTransfers.remove(pid);
            if (deferred != null && !deferred.isBlank()) {
                executeDeferredReturnCommand(player, deferred);
            } else {
                plugin.getSpaceOrbitManager().teleportReturnExpress(player);
            }
            return;
        }

        if (explicitConfirm) {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Return confirmation expired (15s). Run /arsenal return again.",
                    "▸ Срок подтверждения возврата истёк (15 сек.). Введите /arsenal return повторно."
            ), ChatUi.GOLD));
            plugin.getSoundUtil().playUiClick(player);
            return;
        }

        requestPaidReturn(player, null);
    }

    private void performCustomSurfaceExit(Player player, Location customExit, double initialCost, boolean announceCharge) {
        UUID pid = player.getUniqueId();
        OrbitTransferEvent transferEvent = new OrbitTransferEvent(
                player,
                OrbitTransferEvent.Direction.TO_SURFACE,
                OrbitTransferEvent.TransferMethod.EXPRESS,
                customExit,
                initialCost
        );
        Bukkit.getPluginManager().callEvent(transferEvent);
        if (transferEvent.isCancelled()) {
            return;
        }
        Location dest = transferEvent.getDestination();
        if (dest == null || dest.getWorld() == null) {
            return;
        }
        double finalCost = transferEvent.getCost();
        if (finalCost > 0.0) {
            String costText = plugin.formatCurrency(finalCost);
            if (!plugin.isEconomyAvailable()) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Economy service is temporarily unavailable.",
                        "✖ Служба оплаты временно недоступна."
                ), ChatUi.CORAL));
                sendNoSoftlockStationDirections(player);
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            double balance = plugin.getPlayerBalance(player);
            if (balance < finalCost) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Insufficient funds: required " + costText + ", you have " + plugin.formatCurrency(balance) + ".",
                        "✖ Недостаточно средств: нужно " + costText + ", у вас " + plugin.formatCurrency(balance) + "."
                ), ChatUi.CORAL));
                sendNoSoftlockStationDirections(player);
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            if (!plugin.withdrawCurrency(player, finalCost)) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✖ Failed to charge " + costText + ". Please check your balance.",
                        "✖ Не удалось списать " + costText + ". Проверьте ваш баланс."
                ), ChatUi.CORAL));
                plugin.getSoundUtil().playUiError(player);
                return;
            }
            if (announceCharge) {
                player.sendMessage(Component.text(tr(
                        player,
                        "✔ Charged " + costText + " for emergency Orbit return.",
                        "✔ Списано " + costText + " за экстренный возврат с Орбиты."
                ), ChatUi.MINT));
            }
        }
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        plugin.getFlightEngine().cleanupPlayerModifiers(player);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        Location safeExit = dest.clone();
        safeExit.getWorld().getChunkAt(safeExit);
        plugin.allowOrbitExit(pid, 15_000L);
        player.teleport(safeExit);
        player.playSound(safeExit, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.25f);
    }

    private void sendNoSoftlockStationDirections(Player player) {
        Location loc = player.getLocation();
        double dx = -loc.getX();
        double dz = -loc.getZ();
        long dist = Math.round(Math.hypot(dx, dz));
        String station = plugin.getStationName();
        String stationLabel = tr(player, station + " Station", "Станция «" + station + "»");
        if (dist <= 35L) {
            player.sendMessage(ChatUi.rail(
                    stationLabel,
                    tr(player, "You are right next to the station — head to the Drop Pod Bay (-Z)", "Вы рядом со станцией — пройдите в отсек капсул (-Z)"),
                    ChatUi.CYAN
            ));
        } else {
            String dir = compassDirection(player, dx, dz);
            player.sendMessage(ChatUi.rail(
                    stationLabel,
                    tr(
                            player,
                            dist + " blocks " + dir + " · (0, 140, 0) · free drop pods (-Z)",
                            dist + " бл. " + dir + " · (0, 140, 0) · бесплатные капсулы (-Z)"
                    ),
                    ChatUi.CYAN
            ));
        }
        player.sendMessage(ChatUi.rail(
                tr(player, "Evac Beacon", "Маяк эвакуации"),
                tr(
                        player,
                        "Deploy an Evacuation Beacon on a moon (craft: " + plugin.getForgeCostEvacBeacon() + " shards in Astro-Forge)",
                        "Разверните Посадочный маяк на луне (крафт: " + plugin.getForgeCostEvacBeacon() + " осколка в Синтезаторе)"
                ),
                ChatUi.MINT
        ));
    }

    private String formatWorldName(CommandSender viewer, World world) {
        if (world == null) {
            return tr(viewer, "World", "Мир");
        }
        String name = world.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equalsIgnoreCase(plugin.getOrbitWorldName())) {
            return tr(viewer, "Orbit Sector", "Сектор «Орбита»");
        }
        return switch (lower) {
            case "world" -> tr(viewer, "Overworld", "Обычный мир");
            case "world_nether" -> tr(viewer, "The Nether", "Незер");
            case "world_the_end" -> tr(viewer, "The End", "Энд");
            case "spawn" -> tr(viewer, "Spawn", "Спавн");
            default -> name;
        };
    }

    private String compassDirection(CommandSender viewer, double dx, double dz) {
        double deg = (Math.toDegrees(Math.atan2(-dx, dz)) + 360.0) % 360.0;
        int sector = (int) Math.floor((deg + 22.5) / 45.0) % 8;
        boolean ru = plugin.getMessageService().isRussian(viewer);
        return switch (sector) {
            case 0 -> ru ? "на юг (+Z)" : "south (+Z)";
            case 1 -> ru ? "на юго-запад (-X, +Z)" : "southwest (-X, +Z)";
            case 2 -> ru ? "на запад (-X)" : "west (-X)";
            case 3 -> ru ? "на северо-запад (-X, -Z)" : "northwest (-X, -Z)";
            case 4 -> ru ? "на север (-Z)" : "north (-Z)";
            case 5 -> ru ? "на северо-восток (+X, -Z)" : "northeast (+X, -Z)";
            case 6 -> ru ? "на восток (+X)" : "east (+X)";
            default -> ru ? "на юго-восток (+X, +Z)" : "southeast (+X, +Z)";
        };
    }

    private void executeDeferredReturnCommand(Player player, String commandWithoutSlash) {
        UUID pid = player.getUniqueId();
        String firstTok = commandWithoutSlash.trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        int colon = firstTok.indexOf(':');
        String cmdName = colon >= 0 ? firstTok.substring(colon + 1) : firstTok;
        boolean isTpa = "tpa".equals(cmdName) || "etpa".equals(cmdName);
        plugin.allowOrbitExit(pid, isTpa ? 125_000L : 15_000L);
        returnCommandBypass.add(pid);
        try {
            player.performCommand(commandWithoutSlash);
        } finally {
            Bukkit.getScheduler().runTask(plugin, () -> returnCommandBypass.remove(pid));
        }
    }

    private void handleCancelTransfer(Player player) {
        PendingTransfer removed = pendingTransfers.remove(player.getUniqueId());
        if (removed != null) {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ Orbital transfer request cancelled.",
                    "▸ Запрос на орбитальный трансфер отменён."
            ), ChatUi.GOLD));
        } else {
            player.sendMessage(Component.text(tr(
                    player,
                    "▸ You have no pending transfer requests.",
                    "▸ Активных запросов на трансфер сейчас нет."
            ), ChatUi.MUTED));
        }
        plugin.getSoundUtil().playUiClick(player);
    }

    private PendingTransfer getActivePending(UUID playerUuid) {
        PendingTransfer pt = pendingTransfers.get(playerUuid);
        if (pt == null) {
            return null;
        }
        if (System.currentTimeMillis() > pt.expiresAtMs()) {
            pendingTransfers.remove(playerUuid, pt);
            return null;
        }
        return pt;
    }

    private boolean checkTransferRestrictions(Player player, boolean toOrbit) {
        PlayerRestrictionAdapter guard = plugin.getRestrictionAdapter();
        if (!guard.isAuthenticated(player)) {
            plugin.getMessageService().send(player, "restrictions.not_authenticated", ChatUi.CORAL);
            return false;
        }
        if (!guard.isBypassed(player) && guard.isInPvpCombat(player)) {
            plugin.getMessageService().send(player, "restrictions.in_combat", ChatUi.CORAL);
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        String wLower = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (toOrbit && isArenaWorld(wLower)) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Orbit transfer is disabled from arenas and minigames.",
                    "✖ Из арен и мини-игр трансфер на орбиту недоступен."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        if (guard.isRestrictedCreative(player)) {
            plugin.getMessageService().send(player, "restrictions.creative_blocked", ChatUi.CORAL);
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        if (plugin.getFlightEngine().isRidingRocket(player.getUniqueId())) {
            player.sendMessage(Component.text(tr(
                    player,
                    "✖ Cannot initiate transfer while riding a rocket or capsule.",
                    "✖ Нельзя использовать трансфер во время полёта в ракете или капсуле."
            ), ChatUi.CORAL));
            plugin.getSoundUtil().playUiError(player);
            return false;
        }
        return true;
    }

    private static boolean isArenaWorld(String worldLower) {
        return ARENA_WORLDS.contains(worldLower)
                || worldLower.startsWith("bw_")
                || worldLower.startsWith("bedwars_");
    }

    // ─────────────────────────────────────────────────────────────────────
    // Statistics, EVA Race Leaderboard & Admin Commands
    // ─────────────────────────────────────────────────────────────────────

    private void handleStats(CommandSender sender, String[] args) {
        UUID targetUuid;
        String targetName;

        if (args.length >= 2) {
            Player online = Bukkit.getPlayerExact(args[1]);
            if (online != null) {
                targetUuid = online.getUniqueId();
                targetName = online.getName();
            } else {
                OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (cached == null) {
                    sender.sendMessage(Component.text(tr(
                            sender,
                            "✖ Player \"" + args[1] + "\" not found.",
                            "✖ Игрок «" + args[1] + "» не найден."
                    ), ChatUi.CORAL));
                    return;
                }
                targetUuid = cached.getUniqueId();
                targetName = cached.getName() != null ? cached.getName() : args[1];
            }
        } else if (sender instanceof Player p) {
            targetUuid = p.getUniqueId();
            targetName = p.getName();
        } else {
            RocketDataStore.PlayerRocketStats global = plugin.getDataStore().getGlobalStatsTotals();
            int globalCaches = plugin.getDataStore().getGlobalFrontierCachesOpened();
            sender.sendMessage(ChatUi.header(
                    "",
                    tr(sender, "OrbitalArsenal Telemetry", "Космонавтика OrbitalArsenal"),
                    tr(sender, "Global Summary", "Суммарная сводка")
            ));
            sender.sendMessage(ChatUi.rail(tr(sender, "Missile Launches", "Пусков ракет"), String.valueOf(global.launches()), ChatUi.GOLD));
            sender.sendMessage(ChatUi.rail(tr(sender, "Orbit Expeditions", "Выходов на орбиту"), String.valueOf(global.orbitVisits()), ChatUi.CYAN));
            sender.sendMessage(ChatUi.rail(tr(sender, "Meteor Shards Mined", "Добыто осколков"), String.valueOf(global.meteorsMined()), ChatUi.MINT));
            sender.sendMessage(ChatUi.rail(tr(sender, "ABM Intercepts", "Перехватов ПВО"), String.valueOf(global.intercepts()), ChatUi.GOLD));
            sender.sendMessage(ChatUi.rail(tr(sender, "Modules Forged", "Создано модулей"), String.valueOf(global.gadgetsCrafted()), ChatUi.CYAN));
            sender.sendMessage(ChatUi.rail(tr(sender, "Frontier Caches", "Тайников Фронтира"), String.valueOf(globalCaches), ChatUi.MINT));
            return;
        }

        RocketDataStore.PlayerRocketStats st = plugin.getDataStore().getPlayerStats(targetUuid);
        int atlasFound = plugin.getDataStore().getDiscoveredLandmarkCount(targetUuid);
        int frontierCaches = plugin.getDataStore().getFrontierCachesOpened(targetUuid);
        long bestRaceMs = plugin.getDataStore().getPlayerBestRaceMillis(targetUuid);
        int raceRank = plugin.getDataStore().getPlayerRaceRank(targetUuid);

        sender.sendMessage(ChatUi.header("", tr(sender, "Flight Log", "Журнал полётов"), targetName));
        sender.sendMessage(ChatUi.rail(tr(sender, "Missile Launches", "Пусков ракет"), String.valueOf(st.launches()), ChatUi.GOLD));
        sender.sendMessage(ChatUi.rail(tr(sender, "Orbit Expeditions", "Экспедиций на орбиту"), String.valueOf(st.orbitVisits()), ChatUi.CYAN));
        sender.sendMessage(ChatUi.rail(tr(sender, "Meteors Harvested", "Добыто метеоритов"), String.valueOf(st.meteorsMined()), ChatUi.MINT));
        sender.sendMessage(ChatUi.rail(tr(sender, "ABM Intercepts", "Сбито целей ПВО"), String.valueOf(st.intercepts()), ChatUi.GOLD));
        sender.sendMessage(ChatUi.rail(tr(sender, "Modules Forged", "Синтезировано модулей"), String.valueOf(st.gadgetsCrafted()), ChatUi.CYAN));
        sender.sendMessage(ChatUi.rail(tr(sender, "Frontier Caches", "Тайников Фронтира"), String.valueOf(frontierCaches), ChatUi.MINT));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Orbit Atlas", "Атлас Орбиты"),
                atlasFound + " / " + RocketDataStore.OrbitLandmark.totalCount(),
                ChatUi.MINT
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Apollo EVA Course", "Трасса «Аполлон»"),
                bestRaceMs > 0L
                        ? RocketDataStore.formatRaceMillis(bestRaceMs) + (raceRank > 0 ? " (#" + raceRank + ")" : "")
                        : tr(sender, "no finish yet", "нет зачёта"),
                bestRaceMs > 0L ? ChatUi.GOLD : ChatUi.MUTED
        ));
    }

    public static void sendRaceLeaderboard(OrbitalArsenalPlugin plugin, CommandSender sender) {
        if (plugin == null || sender == null) {
            return;
        }
        boolean ru = plugin.getMessageService().isRussian(sender);
        RocketDataStore store = plugin.getDataStore();
        List<RocketDataStore.RaceEntry> top = store.getTopRaceEntries(5);
        sender.sendMessage(ChatUi.header(
                "",
                ru ? "Трасса пилотов EVA" : "Apollo EVA Pilot Course",
                ru ? "Полигон «Аполлон»" : "Top 5 Leaderboard"
        ));
        if (top.isEmpty()) {
            sender.sendMessage(ChatUi.railText(
                    ru ? "Рекорды трассы ещё не установлены — станьте первым пилотом!" : "No course records yet — be the first pilot to finish!",
                    ChatUi.SAND
            ));
        } else {
            for (int i = 0; i < top.size(); i++) {
                RocketDataStore.RaceEntry entry = top.get(i);
                var color = switch (i) {
                    case 0 -> ChatUi.GOLD;
                    case 1 -> ChatUi.CYAN;
                    case 2 -> ChatUi.AMBER;
                    default -> ChatUi.SAND;
                };
                sender.sendMessage(ChatUi.rail(
                        "#" + (i + 1) + " · " + entry.playerName(),
                        RocketDataStore.formatRaceMillis(entry.bestMillis()),
                        color
                ));
            }
        }
        if (sender instanceof Player player) {
            long bestMs = store.getPlayerBestRaceMillis(player.getUniqueId());
            int rank = store.getPlayerRaceRank(player.getUniqueId());
            sender.sendMessage(ChatUi.rail(
                    ru ? "Ваш рекорд" : "Your Best",
                    bestMs > 0L
                            ? RocketDataStore.formatRaceMillis(bestMs)
                                    + (rank > 0 ? (ru ? " (место #" + rank + ")" : " (rank #" + rank + ")") : "")
                            : (ru ? "ещё нет финиша" : "no finish yet"),
                    bestMs > 0L ? ChatUi.MINT : ChatUi.MUTED
            ));
        }
    }

    private void handleGive(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text(tr(
                    sender,
                    "⚠ Usage: /arsenal give [player] <item|warhead|kit> [safe|rollback|destroy] [amount]",
                    "⚠ Использование: /arsenal give [игрок] <предмет|ракета|kit> [safe|rollback|destroy] [количество]"
            ), ChatUi.CORAL));
            return;
        }

        // Support BOTH `/arsenal give <player> <item> [mode] [amount]` AND `/arsenal give <item> [mode] [amount]` (self)
        Player target;
        int itemIdx;
        Player exactPlayer = Bukkit.getPlayerExact(args[1]);
        if (exactPlayer != null && args.length >= 3) {
            target = exactPlayer;
            itemIdx = 2;
        } else if (sender instanceof Player self && isKnownGiveKey(args[1])) {
            target = self;
            itemIdx = 1;
        } else if (args.length >= 3) {
            Player fuzzy = exactPlayer != null ? exactPlayer : Bukkit.getPlayer(args[1]);
            if (fuzzy == null || !fuzzy.isOnline()) {
                sender.sendMessage(Component.text(tr(
                        sender,
                        "✖ Player \"" + args[1] + "\" is not online.",
                        "✖ Игрок «" + args[1] + "» не найден в сети."
                ), ChatUi.CORAL));
                return;
            }
            target = fuzzy;
            itemIdx = 2;
        } else {
            sender.sendMessage(Component.text(tr(
                    sender,
                    "⚠ Usage: /arsenal give [player] <item|warhead|kit> [safe|rollback|destroy] [amount]",
                    "⚠ Использование: /arsenal give [игрок] <предмет|ракета|kit> [safe|rollback|destroy] [количество]"
            ), ChatUi.CORAL));
            return;
        }

        String itemKey = args[itemIdx].toLowerCase(Locale.ROOT);
        ImpactMode mode = ImpactMode.SAFE;
        Integer explicitAmount = null;

        if (args.length > itemIdx + 1) {
            String opt1 = args[itemIdx + 1];
            Integer asInt = tryParsePositiveInt(opt1);
            if (asInt != null) {
                explicitAmount = asInt;
                if (args.length > itemIdx + 2) {
                    ImpactMode parsedMode = ImpactMode.fromId(args[itemIdx + 2]);
                    if (parsedMode != null) {
                        mode = parsedMode;
                    }
                }
            } else {
                mode = ImpactMode.fromId(opt1, ImpactMode.SAFE);
                if (args.length > itemIdx + 2) {
                    explicitAmount = tryParsePositiveInt(args[itemIdx + 2]);
                }
            }
        }

        RocketItemCatalog cat = plugin.getItemCatalog();

        if ("kit".equals(itemKey) || "комплект".equals(itemKey)) {
            int kitCount = explicitAmount != null ? Math.max(1, Math.min(4, explicitAmount)) : 1;
            for (int i = 0; i < kitCount; i++) {
                UUID padTok = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_LAUNCH_PAD, null, null, target.getUniqueId());
                UUID shipTok = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_MISSILE, WarheadClass.SPACECRAFT, ImpactMode.SAFE, target.getUniqueId());
                RocketItemCatalog.giveOrDrop(target, cat.createLaunchPad(padTok));
                RocketItemCatalog.giveOrDrop(target, cat.createDesignator(null, null));
                RocketItemCatalog.giveOrDrop(target, cat.createTablet(null));
                RocketItemCatalog.giveOrDrop(target, cat.createMissile(WarheadClass.SPACECRAFT, ImpactMode.SAFE, shipTok));
            }
            sender.sendMessage(Component.text(tr(
                    sender,
                    "✔ Gave " + target.getName() + " the full astronaut starter kit" + (kitCount > 1 ? " ×" + kitCount : "") + ".",
                    "✔ Игроку " + target.getName() + " выдан полный стартовый комплект космонавта" + (kitCount > 1 ? " ×" + kitCount : "") + "."
            ), ChatUi.MINT));
            if (!sender.equals(target)) {
                target.sendMessage(Component.text(tr(
                        target,
                        "▸ You received an OrbitalArsenal astronaut starter kit.",
                        "▸ Вам выдан стартовый комплект ракетного комплекса OrbitalArsenal."
                ), ChatUi.GOLD));
            }
            return;
        }

        // Stackable consumables/resources
        if (isStackableGiveKey(itemKey)) {
            int total = explicitAmount != null ? Math.max(1, Math.min(64, explicitAmount)) : defaultBundleAmount(itemKey);
            giveStackableBundle(target, cat, itemKey, total);
            sender.sendMessage(Component.text(tr(
                    sender,
                    "✔ Gave " + target.getName() + " \"" + itemKey + "\" ×" + total + ".",
                    "✔ Игроку " + target.getName() + " выдан предмет «" + itemKey + "» ×" + total + "."
            ), ChatUi.MINT));
            if (!sender.equals(target)) {
                target.sendMessage(Component.text(tr(
                        target,
                        "▸ You received OrbitalArsenal equipment.",
                        "▸ Вы получили снаряжение OrbitalArsenal."
                ), ChatUi.GOLD));
            }
            return;
        }

        // Single-item gadgets, pads, cargo beacons, or missiles (issue unique anti-dupe tokens per unit)
        int count = explicitAmount != null ? Math.max(1, Math.min(16, explicitAmount)) : 1;
        ItemStack firstCheck = buildSingleGiveItem(target, cat, itemKey, mode);
        if (firstCheck == null) {
            sender.sendMessage(Component.text(tr(
                    sender,
                    "✖ Unknown item \"" + args[itemIdx] + "\". Available: " + String.join(", ", GIVE_KEYS),
                    "✖ Неизвестный предмет «" + args[itemIdx] + "». Доступны: " + String.join(", ", GIVE_KEYS)
            ), ChatUi.CORAL));
            return;
        }
        RocketItemCatalog.giveOrDrop(target, firstCheck);
        for (int i = 1; i < count; i++) {
            ItemStack next = buildSingleGiveItem(target, cat, itemKey, mode);
            if (next != null) {
                RocketItemCatalog.giveOrDrop(target, next);
            }
        }

        sender.sendMessage(Component.text(tr(
                sender,
                "✔ Gave " + target.getName() + " \"" + itemKey + "\"" + (count > 1 ? " ×" + count : "") + ".",
                "✔ Игроку " + target.getName() + " выдан предмет «" + itemKey + "»" + (count > 1 ? " ×" + count : "") + "."
        ), ChatUi.MINT));
        if (!sender.equals(target)) {
            target.sendMessage(Component.text(tr(
                    target,
                    "▸ You received an OrbitalArsenal module.",
                    "▸ Вы получили элемент ракетного комплекса OrbitalArsenal."
            ), ChatUi.GOLD));
        }
    }

    private boolean isStackableGiveKey(String itemKey) {
        return switch (itemKey) {
            case "shard", "meteor", "meteor_shard", "осколок", "метеорит",
                 "nectar", "space_nectar", "нектар",
                 "flare", "star_flare", "сигнал", "ракетница",
                 "evac", "evac_beacon", "evacuation", "маяк_эвакуации", "эвакуация" -> true;
            default -> false;
        };
    }

    private int defaultBundleAmount(String itemKey) {
        return switch (itemKey) {
            case "nectar", "space_nectar", "нектар" -> 3;
            case "flare", "star_flare", "сигнал", "ракетница" -> plugin.getForgeStarFlareBundleAmount();
            default -> 1;
        };
    }

    private void giveStackableBundle(Player target, RocketItemCatalog cat, String itemKey, int total) {
        int maxStack = switch (itemKey) {
            case "shard", "meteor", "meteor_shard", "осколок", "метеорит" -> 64;
            case "evac", "evac_beacon", "evacuation", "маяк_эвакуации", "эвакуация" -> 4;
            default -> 16;
        };
        int remaining = total;
        while (remaining > 0) {
            int chunk = Math.min(remaining, maxStack);
            remaining -= chunk;
            ItemStack stack = switch (itemKey) {
                case "shard", "meteor", "meteor_shard", "осколок", "метеорит" -> cat.createMeteorShard(chunk);
                case "nectar", "space_nectar", "нектар" -> cat.createSpaceNectar(chunk);
                case "flare", "star_flare", "сигнал", "ракетница" -> cat.createStarFlare(chunk);
                case "evac", "evac_beacon", "evacuation", "маяк_эвакуации", "эвакуация" -> cat.createEvacBeacon(chunk);
                default -> null;
            };
            if (stack != null) {
                RocketItemCatalog.giveOrDrop(target, stack);
            }
        }
    }

    private ItemStack buildSingleGiveItem(Player target, RocketItemCatalog cat, String itemKey, ImpactMode mode) {
        UUID tokenId = null;
        ImpactMode effectiveMode = mode;
        if ("pad".equals(itemKey) || "launch_pad".equals(itemKey) || "launchpad".equals(itemKey)
                || "стол".equals(itemKey) || "комплекс".equals(itemKey)) {
            tokenId = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_LAUNCH_PAD, null, null, target.getUniqueId());
        } else if ("beacon".equals(itemKey) || "cargo_beacon".equals(itemKey) || "cargo".equals(itemKey)
                || "маяк".equals(itemKey) || "доставка".equals(itemKey)) {
            tokenId = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_CARGO_BEACON, null, null, target.getUniqueId());
        } else {
            WarheadClass type = WarheadClass.fromId(itemKey);
            if (type != null) {
                effectiveMode = type.effectiveMode(mode);
                tokenId = plugin.getDataStore().issueToken(RocketItemCatalog.KIND_MISSILE, type, effectiveMode, target.getUniqueId());
            }
        }
        return switch (itemKey) {
            case "jet", "jet_module", "jetpack", "гравимодуль", "модуль" ->
                    cat.createJetModule(plugin.getJetModuleMaxCharges());
            case "chute", "chute_pack", "parachute", "ранец", "парашют" ->
                    cat.createChutePack(plugin.getChutePackMaxCharges());
            case "grapple", "gravity_grapple", "гарпун", "трос" ->
                    cat.createGravityGrapple(plugin.getGrappleMaxCharges());
            default -> cat.createByKey(itemKey, effectiveMode, tokenId);
        };
    }

    private static boolean isKnownGiveKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return KNOWN_NON_WARHEAD_GIVE_KEYS.contains(norm) || WarheadClass.fromId(norm) != null;
    }

    private void handleStrike(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text(tr(
                    sender,
                    "⚠ Usage: /arsenal strike <warhead> [safe|rollback|destroy] [here|player|x z]",
                    "⚠ Использование: /arsenal strike <тип> [safe|rollback|destroy] [here|игрок|x z]"
            ), ChatUi.CORAL));
            return;
        }
        WarheadClass type = WarheadClass.fromId(args[1]);
        if (type == null || type.isCrewed() || type.isInterceptor()) {
            sender.sendMessage(Component.text(tr(
                    sender,
                    "✖ Choose a strike or show warhead: " + String.join(", ", STRIKE_TYPES) + ".",
                    "✖ Для орбитального удара выберите боевую или шоу-ракету: " + String.join(", ", STRIKE_TYPES) + "."
            ), ChatUi.CORAL));
            return;
        }

        WarheadProfile profile = plugin.getConfigService().getWarheadProfile(type);
        if (!profile.enabled()) {
            plugin.getMessageService().send(sender, "errors.warhead_disabled", ChatUi.CORAL);
            return;
        }

        Player initiator = sender instanceof Player p ? p : null;
        ImpactMode requestedMode = ImpactMode.SAFE;
        int targetIdx = 2;

        // Support both `/arsenal strike <warhead> [mode] [target]` and `/arsenal strike <warhead> <target> [mode]`
        if (args.length >= 3) {
            ImpactMode modeAt2 = ImpactMode.fromId(args[2]);
            if (modeAt2 != null && Bukkit.getPlayerExact(args[2]) == null) {
                requestedMode = modeAt2;
                targetIdx = 3;
            }
        }

        Location targetLoc;
        UUID targetPlayerUuid = null;

        if (args.length <= targetIdx) {
            if (initiator == null) {
                sender.sendMessage(Component.text(tr(
                        sender,
                        "✖ From console, specify a player name or X Z coordinates.",
                        "✖ Из консоли укажите ник игрока или координаты X Z."
                ), ChatUi.CORAL));
                return;
            }
            targetLoc = initiator.getLocation();
        } else if ("here".equalsIgnoreCase(args[targetIdx]) || "тут".equalsIgnoreCase(args[targetIdx])) {
            if (initiator == null) {
                sender.sendMessage(Component.text(tr(
                        sender,
                        "✖ From console, specify a player name or X Z coordinates.",
                        "✖ Из консоли укажите ник игрока или координаты X Z."
                ), ChatUi.CORAL));
                return;
            }
            targetLoc = initiator.getLocation();
            if (args.length > targetIdx + 1) {
                requestedMode = ImpactMode.fromId(args[targetIdx + 1], requestedMode);
            }
        } else {
            Double parsedX = tryParseDouble(args[targetIdx]);
            Double parsedZ = args.length > targetIdx + 1 ? tryParseDouble(args[targetIdx + 1]) : null;
            if (parsedX != null && parsedZ != null) {
                World world = initiator != null
                        ? initiator.getWorld()
                        : Bukkit.getWorld(plugin.getMainSurvivalWorldName());
                if (world == null && !Bukkit.getWorlds().isEmpty()) {
                    world = Bukkit.getWorlds().get(0);
                }
                if (world == null) {
                    sender.sendMessage(Component.text(tr(
                            sender,
                            "✖ Could not resolve target world.",
                            "✖ Не удалось определить целевой мир."
                    ), ChatUi.CORAL));
                    return;
                }
                double y = world.isChunkLoaded((int) Math.floor(parsedX) >> 4, (int) Math.floor(parsedZ) >> 4)
                        ? world.getHighestBlockYAt((int) Math.floor(parsedX), (int) Math.floor(parsedZ)) + 1
                        : Math.max(64.0, world.getSpawnLocation().getY());
                targetLoc = new Location(world, parsedX, y, parsedZ);
                if (args.length > targetIdx + 2) {
                    requestedMode = ImpactMode.fromId(args[targetIdx + 2], requestedMode);
                }
            } else {
                Player targetPlayer = Bukkit.getPlayerExact(args[targetIdx]);
                if (targetPlayer == null) {
                    targetPlayer = Bukkit.getPlayer(args[targetIdx]);
                }
                if (targetPlayer == null || !targetPlayer.isOnline()) {
                    sender.sendMessage(Component.text(tr(
                            sender,
                            "✖ Player \"" + args[targetIdx] + "\" not found. Specify a player, here, or X Z.",
                            "✖ Игрок «" + args[targetIdx] + "» не найден. Укажите ник, here или X Z."
                    ), ChatUi.CORAL));
                    return;
                }
                targetLoc = targetPlayer.getLocation();
                targetPlayerUuid = targetPlayer.getUniqueId();
                if (args.length > targetIdx + 1) {
                    requestedMode = ImpactMode.fromId(args[targetIdx + 1], requestedMode);
                }
            }
        }

        ImpactMode effMode = type.effectiveMode(requestedMode);
        plugin.getFlightEngine().launchOrbitalStrike(initiator, type, effMode, targetLoc, targetPlayerUuid);

        String warheadTitle = plugin.getMessageService().warheadShortTitle(sender, type);
        String modeTitle = plugin.getMessageService().impactModeName(sender, effMode);
        String worldName = targetLoc.getWorld() != null ? targetLoc.getWorld().getName() : "world";
        sender.sendMessage(Component.text(tr(
                sender,
                String.format(Locale.US, "✔ Orbital strike %s (%s) launched toward %s (%.0f, %.0f).",
                        warheadTitle, modeTitle, worldName, targetLoc.getX(), targetLoc.getZ()),
                String.format(Locale.US, "✔ Орбитальный удар %s (%s) направлен в %s (%.0f, %.0f).",
                        warheadTitle, modeTitle, worldName, targetLoc.getX(), targetLoc.getZ())
        ), ChatUi.parseColor(type.accentHex(), ChatUi.GOLD)));
    }

    private void handleStatus(CommandSender sender) {
        int activeMissiles = plugin.getFlightEngine().getActiveFlightCount();
        int maxMissiles = plugin.getMaxActiveRockets();
        int activeCraters = plugin.getDataStore().getActiveSnapshotCount();
        int padsCount = plugin.getDataStore().getAllPads().size();
        int orbitVer = plugin.getDataStore().getOrbitBuildVersion();
        World orbitWorld = plugin.getSpaceOrbitManager().getOrbitWorld();
        String ecoStatus = plugin.getEconomyAdapter().getProviderName()
                + " (" + (plugin.isEconomyAvailable()
                ? tr(sender, "active", "активна")
                : tr(sender, "inactive", "неактивна")) + ")";
        String wgStatus = plugin.getRegionProtectionAdapter().isAvailable()
                ? tr(sender, "WorldGuard + Built-in", "WorldGuard + встроенная")
                : tr(sender, "Built-in standalone", "Встроенная автономная");
        String bridgeStatus = plugin.getWorldBridgeAdapter().getName();
        String packStatus = plugin.getPackVisuals().isRemotePackConfigured()
                ? tr(sender, "Remote + DualVisual fallback", "Удалённый + ванильный DualVisual")
                : tr(sender, "Vanilla DualVisual", "Ванильный DualVisual");

        sender.sendMessage(ChatUi.header(
                "",
                "OrbitalArsenal v" + plugin.getPluginMeta().getVersion(),
                tr(sender, "System Status", "Статус системы")
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Active Missiles", "Активных ракет"),
                activeMissiles + " / " + maxMissiles,
                activeMissiles > 0 ? ChatUi.GOLD : ChatUi.MINT
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Active Craters", "Активных кратеров"),
                String.valueOf(activeCraters),
                activeCraters > 0 ? ChatUi.AMBER : ChatUi.MINT
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Launch Pads", "Пусковых столов"),
                String.valueOf(padsCount),
                ChatUi.CYAN
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Orbit World", "Мир Орбиты"),
                plugin.getOrbitWorldName() + " · v" + orbitVer + " ("
                        + (orbitWorld != null ? tr(sender, "loaded", "загружен") : tr(sender, "standby", "ожидание")) + ")",
                orbitWorld != null ? ChatUi.CYAN : ChatUi.MUTED
        ));
        sender.sendMessage(ChatUi.rail(tr(sender, "Station / Craft", "Станция / Корабль"),
                plugin.getStationName() + " / " + plugin.getCraftName(), ChatUi.SAND));
        sender.sendMessage(ChatUi.rail(tr(sender, "Economy", "Экономика"), ecoStatus,
                plugin.isEconomyAvailable() ? ChatUi.MINT : ChatUi.MUTED));
        sender.sendMessage(ChatUi.rail(tr(sender, "Region Guard", "Защита регионов"), wgStatus, ChatUi.SAND));
        sender.sendMessage(ChatUi.rail(tr(sender, "World Bridge", "Мост миров"), bridgeStatus, ChatUi.SAND));
        sender.sendMessage(ChatUi.rail(tr(sender, "Visuals Pack", "Ресурспак"), packStatus, ChatUi.CYAN));
    }

    private void handlePads(CommandSender sender) {
        if (sender instanceof Player player) {
            plugin.getGuiManager().openPadsList(player);
            return;
        }
        List<RocketDataStore.PadRecord> pads = plugin.getDataStore().getAllPads();
        sender.sendMessage(ChatUi.header(
                "",
                tr(sender, "Active Launch Pads", "Активные пусковые столы"),
                pads.size() + tr(sender, " total", " шт.")
        ));
        if (pads.isEmpty()) {
            sender.sendMessage(ChatUi.railText(tr(
                    sender,
                    "No launch pads are currently deployed.",
                    "Установленных столов сейчас нет."
            ), ChatUi.MUTED));
            return;
        }
        for (RocketDataStore.PadRecord pad : pads) {
            String rocket = pad.loadedRocket() != null
                    ? plugin.getMessageService().warheadShortTitle(sender, pad.loadedRocket())
                    : tr(sender, "empty", "пусто");
            sender.sendMessage(ChatUi.rail(
                    pad.id(),
                    pad.coordsSummary() + " · " + rocket + " (" + pad.ownerName() + ")",
                    ChatUi.SAND
            ));
        }
    }

    private void handleSpace(CommandSender sender, String[] args) {
        if (args.length >= 2 && ("rebuild".equalsIgnoreCase(args[1]) || "перестроить".equalsIgnoreCase(args[1]))) {
            plugin.getSpaceOrbitManager().rebuildOrbitalSector(sender);
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text(tr(
                    sender,
                    "✖ Station teleport is in-game only. To rebuild the orbital sector: /arsenal space rebuild",
                    "✖ Телепортация на станцию доступна только в игре. Для перестройки: /arsenal space rebuild"
            ), ChatUi.CORAL));
            return;
        }
        plugin.allowOrbitEntry(player.getUniqueId(), 5_000L);
        plugin.getSpaceOrbitManager().teleportAdminToStation(player);
    }

    private void handleUndo(CommandSender sender, String[] args) {
        if (args.length < 2 || "last".equalsIgnoreCase(args[1]) || "последний".equalsIgnoreCase(args[1])) {
            plugin.getWarheadEngine().rollbackLatest(sender);
            return;
        }
        if ("all".equalsIgnoreCase(args[1]) || "все".equalsIgnoreCase(args[1])) {
            plugin.getWarheadEngine().rollbackAll(sender);
            return;
        }
        plugin.getWarheadEngine().rollbackSnapshot(args[1], sender);
    }

    private void handleAbort(CommandSender sender) {
        plugin.getLaunchPadManager().abortAllCountdowns();
        plugin.getFlightEngine().abortAllFlights();
        sender.sendMessage(Component.text(tr(
                sender,
                "✔ All active launch countdowns and missile flights have been aborted.",
                "✔ Все активные предстартовые отсчёты и полёты прерваны."
        ), ChatUi.GOLD));
    }

    private void handleReload(CommandSender sender) {
        plugin.reloadPluginConfig();
        plugin.getMessageService().send(sender, "commands.reloaded", ChatUi.MINT);
    }

    private void sendPlayerOverview(CommandSender sender) {
        Player p = sender instanceof Player pl ? pl : null;
        double effTo = p != null ? effectiveTransferCost(p, plugin.getOrbitTransferToCost()) : plugin.getOrbitTransferToCost();
        double effRet = p != null ? effectiveTransferCost(p, plugin.getOrbitTransferReturnCost()) : plugin.getOrbitTransferReturnCost();
        String toCost = effTo > 0.0 ? plugin.formatCurrency(effTo) : tr(sender, "Free", "Бесплатно");
        String retCost = effRet > 0.0 ? plugin.formatCurrency(effRet) : tr(sender, "Free", "Бесплатно");

        sender.sendMessage(ChatUi.header("", "OrbitalArsenal", tr(sender, "Player Guide", "Справка пилота")));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Launch Pad", "Пусковой стол"),
                tr(sender, "Deploy on a flat 3×3 pad and load any warhead or ABM Dome", "Поставьте на площадку 3×3 и зарядите ракету или ПВО «Купол»"),
                ChatUi.SAND
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Open Frontier", "Фронтир Орбиты"),
                tr(sender, "20,000×20,000 · 5 belts, asteroid mining & radio bearings", "20 000×20 000 · 5 поясов, добыча и пеленгатор"),
                ChatUi.CYAN
        ));
        sender.sendMessage(ChatUi.rail(
                tr(sender, "Eject", "Катапульта"),
                tr(sender, "Shift mid-flight, /arsenal eject, or Parachute Pack", "Shift в полёте, /arsenal eject или Парашютный ранец"),
                ChatUi.GOLD
        ));
        sender.sendMessage(ChatUi.helpLine("/orbit", tr(
                sender,
                "express transfer to Orbit (" + toCost + ", unlocks after 1st flight)",
                "быстрый трансфер на Орбиту (" + toCost + ", после 1 полёта)"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal return", tr(
                sender,
                "emergency return from Orbit (" + retCost + ")",
                "экстренный возврат с Орбиты (" + retCost + ")"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal pack", tr(
                sender,
                "toggle optional 3D models & spatial audio pack",
                "управление опциональным 3D и аудио ресурспаком"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal atlas", tr(
                sender,
                "open Orbit Atlas (11 landmarks & Open Frontier)",
                "открыть Атлас Орбиты (11 объектов и Фронтир)"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal race", tr(
                sender,
                "Apollo EVA pilot course leaderboard",
                "таблица рекордов трассы пилотов «Аполлон»"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal stats", tr(
                sender,
                "view your flight, mining & intercept stats",
                "посмотреть вашу статистику полётов и добычи"
        )));
    }

    private void sendAdminHelp(CommandSender sender) {
        String station = plugin.getStationName();
        sender.sendMessage(ChatUi.header("", "OrbitalArsenal", tr(sender, "Admin Commands", "Команды администратора")));
        sender.sendMessage(ChatUi.helpLine("/arsenal gui", tr(
                sender,
                "open Admin Control Panel (27 items · 15 warhead classes)",
                "открыть админ-пульт (27 предметов · 15 классов ракет)"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal pack [on|off|local|status]", tr(
                sender,
                "manage optional 3D & spatial audio resource pack",
                "управление опциональным 3D и аудио ресурспаком"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal give [player] <item|warhead|kit> [mode] [amount]", tr(
                sender,
                "give pad, warhead (tsar/cruise/cluster/...), gadget, or kit",
                "выдать стол, ракету (tsar/cruise/cluster/...), гаджет или kit"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal strike <warhead> [mode] [here|player|x z]", tr(
                sender,
                "call an orbital strike (13 combat & show warheads)",
                "удар с неба (13 боевых и шоу-ракет)"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal status", tr(
                sender,
                "live telemetry: active flights, craters, pads & integrations",
                "телеметрия: активные полёты, кратеры, столы и интеграции"
        )));
        sender.sendMessage(ChatUi.helpLine("/orbit", tr(
                sender,
                "express transfer to " + station + " Station (free for admin)",
                "быстрый трансфер на станцию «" + station + "» (бесплатно для админа)"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal orbit [return|station|rebuild|race|atlas|forge|bridge|observatory]", tr(
                sender,
                "orbit travel, menus, leaderboard & station rebuild",
                "перелёты, меню станции, рекорды и перестройка сектора"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal stats [player]", tr(
                sender,
                "flight, orbit, Frontier & Atlas telemetry",
                "статистика пусков, орбиты, Фронтира и Атласа"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal pads", tr(
                sender,
                "list or open GUI for active launch pads",
                "список активных пусковых столов"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal undo [last|all|<id>]", tr(
                sender,
                "trigger radial rollback of active crater snapshots",
                "откат кратера из буфера снимков"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal abort", tr(
                sender,
                "abort all active countdowns and flights",
                "экстренная отмена всех пусков"
        )));
        sender.sendMessage(ChatUi.helpLine("/arsenal reload", tr(
                sender,
                "reload config.yml, warheads.yml, recipes.yml & lang files",
                "перезагрузить config.yml, warheads.yml, recipes.yml и языки"
        )));
    }

    // ─────────────────────────────────────────────────────────────────────
    // Tab Completion
    // ─────────────────────────────────────────────────────────────────────

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if ("orbit".equalsIgnoreCase(command.getName())) {
            if (args.length == 1) {
                return filterPrefix(List.of("confirm", "cancel", "return", "race"), args[0]);
            }
            return List.of();
        }

        boolean admin = plugin.isAdmin(sender);
        if (!admin) {
            if (args.length == 1) {
                return filterPrefix(List.of(
                        "pack", "orbit", "return", "atlas", "race", "stats",
                        "eject", "forge", "bridge", "cargo", "observatory", "help"
                ), args[0]);
            }
            String sub = args[0].toLowerCase(Locale.ROOT);
            if ("pack".equals(sub) && args.length == 2) {
                return plugin.getPackVisuals().tabCompletePack(sender, new String[]{args[1]});
            }
            if ("orbit".equals(sub) && args.length == 2) {
                return filterPrefix(List.of(
                        "confirm", "cancel", "return", "station", "race",
                        "leaderboard", "atlas", "forge", "bridge", "observatory"
                ), args[1]);
            }
            if ("stats".equals(sub) && args.length == 2) {
                return filterPrefix(onlinePlayerNames(), args[1]);
            }
            return List.of();
        }

        if (args.length == 1) {
            return filterPrefix(List.of(
                    "gui", "menu", "panel", "pack", "give", "launch", "strike", "status",
                    "orbit", "return", "atlas", "observatory", "race", "stats",
                    "forge", "bridge", "cargo", "pads", "space", "undo", "abort",
                    "reload", "eject", "help"
            ), args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "pack" -> {
                if (args.length == 2) {
                    return plugin.getPackVisuals().tabCompletePack(sender, new String[]{args[1]});
                }
            }
            case "orbit" -> {
                if (args.length == 2) {
                    return filterPrefix(List.of(
                            "confirm", "cancel", "return", "station", "rebuild",
                            "race", "leaderboard", "atlas", "forge", "bridge", "observatory"
                    ), args[1]);
                }
            }
            case "stats" -> {
                if (args.length == 2) {
                    return filterPrefix(onlinePlayerNames(), args[1]);
                }
            }
            case "give" -> {
                if (args.length == 2) {
                    Set<String> merged = new LinkedHashSet<>(onlinePlayerNames());
                    merged.addAll(GIVE_KEYS);
                    return filterPrefix(new ArrayList<>(merged), args[1]);
                }
                boolean selfGive = isKnownGiveKey(args[1]) && Bukkit.getPlayerExact(args[1]) == null;
                if (args.length == 3) {
                    if (selfGive) {
                        List<String> opts = new ArrayList<>(MODE_KEYS);
                        opts.addAll(AMOUNT_SUGGESTIONS);
                        return filterPrefix(opts, args[2]);
                    }
                    return filterPrefix(GIVE_KEYS, args[2]);
                }
                if (args.length == 4) {
                    if (selfGive) {
                        return filterPrefix(AMOUNT_SUGGESTIONS, args[3]);
                    }
                    List<String> opts = new ArrayList<>(MODE_KEYS);
                    opts.addAll(AMOUNT_SUGGESTIONS);
                    return filterPrefix(opts, args[3]);
                }
                if (args.length == 5 && !selfGive) {
                    return filterPrefix(AMOUNT_SUGGESTIONS, args[4]);
                }
            }
            case "strike", "launch" -> {
                if (args.length == 2) {
                    return filterPrefix(STRIKE_TYPES, args[1]);
                }
                if (args.length == 3) {
                    List<String> opts = new ArrayList<>(MODE_KEYS);
                    opts.add("here");
                    opts.addAll(onlinePlayerNames());
                    if (sender instanceof Player p) {
                        opts.add(String.valueOf(p.getLocation().getBlockX()));
                    }
                    return filterPrefix(opts, args[2]);
                }
                boolean modeFirst = ImpactMode.fromId(args[2]) != null && Bukkit.getPlayerExact(args[2]) == null;
                if (args.length == 4) {
                    if (modeFirst) {
                        List<String> targets = new ArrayList<>();
                        targets.add("here");
                        targets.addAll(onlinePlayerNames());
                        if (sender instanceof Player p) {
                            targets.add(String.valueOf(p.getLocation().getBlockX()));
                        }
                        return filterPrefix(targets, args[3]);
                    }
                    if (tryParseDouble(args[2]) != null && sender instanceof Player p) {
                        return filterPrefix(List.of(String.valueOf(p.getLocation().getBlockZ())), args[3]);
                    }
                    return filterPrefix(MODE_KEYS, args[3]);
                }
                if (args.length == 5) {
                    if (modeFirst && tryParseDouble(args[3]) != null && sender instanceof Player p) {
                        return filterPrefix(List.of(String.valueOf(p.getLocation().getBlockZ())), args[4]);
                    }
                    if (!modeFirst && tryParseDouble(args[2]) != null) {
                        return filterPrefix(MODE_KEYS, args[4]);
                    }
                }
            }
            case "space" -> {
                if (args.length == 2) {
                    return filterPrefix(List.of("rebuild"), args[1]);
                }
            }
            case "undo", "rollback" -> {
                if (args.length == 2) {
                    List<String> opts = new ArrayList<>();
                    opts.add("last");
                    opts.add("all");
                    for (CraterSnapshot snap : plugin.getDataStore().getAllSnapshots()) {
                        if (!snap.isRestored()) {
                            opts.add(snap.id());
                        }
                    }
                    return filterPrefix(opts, args[1]);
                }
            }
            default -> {}
        }
        return List.of();
    }

    private static List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            names.add(p.getName());
        }
        return names;
    }

    private static List<String> filterPrefix(List<String> source, String prefix) {
        String low = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String s : source) {
            if (s.toLowerCase(Locale.ROOT).startsWith(low)) {
                out.add(s);
            }
        }
        return out;
    }

    private static Double tryParseDouble(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            double v = Double.parseDouble(raw.trim().replace(',', '.'));
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Integer tryParsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int v = Integer.parseInt(raw.trim());
            return v > 0 ? v : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
