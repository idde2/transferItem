package de.eddi.transferItem.command;

import de.eddi.transferItem.gui.PortalMenuRenderer;
import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.DurabilityFilter;
import de.eddi.transferItem.model.FilterMode;
import de.eddi.transferItem.model.OverflowMode;
import de.eddi.transferItem.model.PluginConstants;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.RoutingMode;
import de.eddi.transferItem.service.PortalActionResult;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.PortalTransferService;
import de.eddi.transferItem.service.WireframeService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * Handles /portal [inventory|list|info|delete|modify|preview].
 */
public class PortalCommand implements CommandExecutor {

    private final PortalService portalService;
    private final WireframeService wireframeService;
    private final PortalMenuRenderer menuRenderer;
    private final PortalTransferService transferService;
    private final Map<String, BiConsumer<Player, String[]>> subcommands = new HashMap<>();

    public PortalCommand(
            PortalService portalService,
            WireframeService wireframeService,
            PortalMenuRenderer menuRenderer,
            PortalTransferService transferService
    ) {
        this.portalService = portalService;
        this.wireframeService = wireframeService;
        this.menuRenderer = menuRenderer;
        this.transferService = transferService;
        registerSubcommands();
    }

    private void registerSubcommands() {
        subcommands.put("gui", (player, args) -> menuRenderer.openPortalList(player));
        subcommands.put("create", this::handleCreate);
        subcommands.put("list", this::handleList);
        subcommands.put("info", this::handleInfo);
        subcommands.put("delete", this::handleDelete);
        subcommands.put("clone", this::handleClone);
        subcommands.put("preview", this::handlePreview);
        subcommands.put("modify", this::handleModify);
        subcommands.put("preset", this::handlePreset);
        subcommands.put("monitor", (player, args) -> handleMonitor(player));
        subcommands.put("stats", (player, args) -> handleMonitor(player));
        subcommands.put("reload", (player, args) -> handleReload(player));
        subcommands.put("channel", this::handleChannelList);
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String @NotNull [] args
    ) {
        if (!(sender instanceof Player player)) {
            CommandMessages.sendPlayerOnly(sender);
            return true;
        }

        if (args.length == 0) {
            menuRenderer.openPortalList(player);
            return true;
        }

        BiConsumer<Player, String[]> handler = subcommands.get(args[0].toLowerCase(Locale.ROOT));
        if (handler != null) {
            handler.accept(player, args);
        } else {
            sendHelpMessage(player);
        }
        return true;
    }

    private void handleReload(Player player) {
        if (!isAdmin(player)) {
            CommandMessages.sendError(player, "Du benötigst '" + PluginConstants.ADMIN_PERMISSION + "' für /portal reload.");
            return;
        }
        portalService.reload();
        transferService.restart();
        CommandMessages.sendSuccess(player, "Konfiguration, Portale und Transfer-Task wurden neu geladen.");
    }

    private void handleClone(Player player, String[] args) {
        if (args.length < 3) {
            CommandMessages.sendError(player, "Verwendung: /portal clone <QuellPortal> <NeuerName>");
            return;
        }
        CommandMessages.sendResult(player, portalService.clonePortal(player.getUniqueId(), isAdmin(player), args[1], args[2]));
    }

    private static boolean isAdmin(Player player) {
        return PortalMenuRenderer.isAdmin(player);
    }

    private void handleCreate(Player player, String[] args) {
        if (args.length != 5 && args.length != 8) {
            CommandMessages.sendError(player, "Verwendung: /portal create <Name> <X1> <Y1> <Z1> [<X2> <Y2> <Z2>]");
            return;
        }

        String name = args[1];
        Optional<BlockPos> pos1 = CoordinateParser.parsePos(args, 2, player.getLocation());
        if (pos1.isEmpty()) {
            CommandMessages.sendError(player, "Ungültige Koordinaten für Startposition. Nutze ganze Zahlen oder '~'.");
            return;
        }

        BlockPos pos2;
        if (args.length == 8) {
            Optional<BlockPos> parsedPos2 = CoordinateParser.parsePos(args, 5, player.getLocation());
            if (parsedPos2.isEmpty()) {
                CommandMessages.sendError(player, "Ungültige Koordinaten für Endposition. Nutze ganze Zahlen oder '~'.");
                return;
            }
            pos2 = parsedPos2.get();
        } else {
            pos2 = pos1.get();
        }

        PortalActionResult result = portalService.createPortal(
                player.getUniqueId(),
                name,
                player.getWorld().getName(),
                pos1.get(),
                pos2
        );
        CommandMessages.sendResult(player, result);

        if (result.success() && portalService.isDebugWireframeEnabled()) {
            portalService.getPortal(name)
                    .ifPresent(portal -> wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.LIME));
        }
    }

    private void handleList(Player player, String[] args) {
        boolean admin = isAdmin(player);
        if (args.length >= 2 && args[1].equalsIgnoreCase("all")) {
            if (!admin) {
                CommandMessages.sendError(player, "Du benötigst die Berechtigung 'pm.admin', um alle Portale zu sehen.");
                return;
            }
            List<Portal> allPortals = portalService.getAllPortals().stream()
                    .sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
                    .toList();
            if (allPortals.isEmpty()) {
                CommandMessages.sendError(player, "Auf dem Server existieren keine Portale.");
                return;
            }
            player.sendMessage(Component.text("===== Alle Portale (Admin) =====", NamedTextColor.GOLD));
            for (Portal portal : allPortals) {
                String ownerName = portal.owner() != null
                        ? Optional.ofNullable(org.bukkit.Bukkit.getOfflinePlayer(portal.owner()).getName()).orElse(portal.owner().toString())
                        : "Unbekannt";
                player.sendMessage(Component.text("- " + portal.name() + " ", NamedTextColor.AQUA)
                        .append(Component.text("(" + ownerName + ")", NamedTextColor.GOLD)));
                player.sendMessage(Component.text("   Pos1: " + portal.world1() + " " + portal.pos1().compact()
                        + " | Pos2: " + portal.world2() + " " + portal.pos2().compact(), NamedTextColor.GRAY));
            }
            player.sendMessage(Component.text(allPortals.size() + " Portal(e) gefunden", NamedTextColor.GRAY));
            return;
        }

        List<Portal> playerPortals = portalService.getPlayerPortals(player.getUniqueId());
        if (playerPortals.isEmpty()) {
            CommandMessages.sendError(player, "Du besitzt keine Portale!");
            if (admin && portalService.getTotalPortalCount() > 0) {
                CommandMessages.sendInfo(player, "Admin-Hinweis: Nutze '/portal list all' für alle " + portalService.getTotalPortalCount() + " Server-Portale.");
            }
            return;
        }

        player.sendMessage(Component.text("===== Deine Portale =====", NamedTextColor.GOLD));
        for (Portal portal : playerPortals) {
            player.sendMessage(Component.text("- " + portal.name(), NamedTextColor.AQUA));
            player.sendMessage(Component.text("   Pos1: " + portal.world1() + " " + portal.pos1().compact()
                    + " | Pos2: " + portal.world2() + " " + portal.pos2().compact(), NamedTextColor.GRAY));
        }
        player.sendMessage(Component.text(playerPortals.size() + " Portal(e) gefunden", NamedTextColor.GRAY));
    }

    private void handleInfo(Player player, String[] args) {
        if (args.length < 2) {
            CommandMessages.sendError(player, "Verwendung: /portal info <Name>");
            return;
        }

        Optional<Portal> portalOpt = requireOwnedPortal(player, args[1], "anzusehen");
        if (portalOpt.isEmpty()) {
            return;
        }

        Portal portal = portalOpt.get();
        BlockPos min = portal.min();
        BlockPos max = portal.max();

        player.sendMessage(Component.text("===== Portal Info: " + portal.name() + " =====", NamedTextColor.GOLD));
        if (portal.owner() != null) {
            String ownerName = Optional.ofNullable(org.bukkit.Bukkit.getOfflinePlayer(portal.owner()).getName())
                    .orElse(portal.owner().toString());
            player.sendMessage(labeledLine("Besitzer: ", ownerName));
        }
        player.sendMessage(labeledLine("Status: ", (portal.enabled() ? "Aktiv" : "Pausiert")
                + (portal.bidirectional() ? " (Bidirektional)" : "")));
        player.sendMessage(labeledLine("Welt 1: ", portal.world1()));
        if (portal.isCrossWorld()) {
            player.sendMessage(labeledLine("Welt 2: ", portal.world2()));
        }
        player.sendMessage(labeledLine("Startposition: ", portal.pos1().formatted()));
        player.sendMessage(labeledLine("Endposition: ", portal.pos2().formatted()));
        if (portal.gatePos() != null) {
            player.sendMessage(labeledLine("Redstone-Gate: ", portal.gateWorld() + " " + portal.gatePos().compact()));
        }
        if (!portal.extraTargets().isEmpty()) {
            player.sendMessage(labeledLine("Routing: ", portal.routingMode().name() + " (+" + portal.extraTargets().size() + " Extra-Ziele)"));
        }
        if (portal.channel() != null) {
            player.sendMessage(labeledLine("Kanal: ", portal.channel()));
        }
        player.sendMessage(labeledLine("Übertragene Items: ", String.valueOf(portal.transferredItems())));
        player.sendMessage(labeledLine("Filter-Modus: ", portal.filterMode().name()
                + " (Mat: " + portal.itemFilter().size()
                + ", NBT: " + portal.nbtFilters().size() + (portal.matchNbt() ? " [AN]" : " [AUS]")
                + ", Tags: " + portal.tagFilters().size() + ")"));
        player.sendMessage(labeledLine("Breite (X): ", portal.width() + " (" + min.x() + " bis " + max.x() + ")"));
        player.sendMessage(labeledLine("Höhe (Y): ", portal.height() + " (" + min.y() + " bis " + max.y() + ")"));
        player.sendMessage(labeledLine("Tiefe (Z): ", portal.depth() + " (" + min.z() + " bis " + max.z() + ")"));
    }

    private void handleDelete(Player player, String[] args) {
        if (args.length < 2) {
            CommandMessages.sendError(player, "Verwendung: /portal delete <Name>");
            return;
        }

        PortalActionResult result = portalService.deletePortal(player.getUniqueId(), isAdmin(player), args[1]);
        CommandMessages.sendResult(player, result);
    }

    private void handlePreview(Player player, String[] args) {
        if (args.length < 2) {
            CommandMessages.sendError(player, "Verwendung: /portal preview <Name> [pos1|pos2|box]");
            return;
        }

        Optional<Portal> portalOpt = requireOwnedPortal(player, args[1], "anzusehen");
        if (portalOpt.isEmpty()) {
            return;
        }

        Portal portal = portalOpt.get();
        String mode = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "box";
        switch (mode) {
            case "pos1" -> wireframeService.showEndpointPreview(player.getUniqueId(), portal, 1, Color.YELLOW);
            case "pos2" -> wireframeService.showEndpointPreview(player.getUniqueId(), portal, 2, Color.AQUA);
            default -> wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.AQUA);
        }
        CommandMessages.sendSuccess(player, "Wireframe-Vorschau (" + mode + ") für '" + args[1] + "' aktiviert.");
    }

    private void handleModify(Player player, String[] args) {
        if (args.length < 3) {
            CommandMessages.sendError(player, "Verwendung: /portal modify <Name> <Modus>");
            CommandMessages.sendInfo(player, "Verfügbare Modi: setpos1, setpos2, rename, bounds");
            return;
        }

        String portalName = args[1];
        String modifier = args[2].toLowerCase(Locale.ROOT);
        String worldName = player.getWorld().getName();
        boolean admin = isAdmin(player);

        switch (modifier) {
            case "setpos1" -> {
                if (args.length < 6) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " setpos1 <X> <Y> <Z>");
                    return;
                }
                Optional<BlockPos> pos = CoordinateParser.parsePos(args, 3, player.getLocation());
                if (pos.isEmpty()) {
                    CommandMessages.sendError(player, "Ungültige Koordinaten! Benutze ganze Zahlen oder '~'.");
                    return;
                }
                PortalActionResult result = portalService.updatePos1(player.getUniqueId(), admin, portalName, worldName, pos.get());
                CommandMessages.sendResult(player, result);
            }
            case "setpos2" -> {
                if (args.length < 6) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " setpos2 <X> <Y> <Z>");
                    return;
                }
                Optional<BlockPos> pos = CoordinateParser.parsePos(args, 3, player.getLocation());
                if (pos.isEmpty()) {
                    CommandMessages.sendError(player, "Ungültige Koordinaten! Benutze ganze Zahlen oder '~'.");
                    return;
                }
                PortalActionResult result = portalService.updatePos2(player.getUniqueId(), admin, portalName, worldName, pos.get());
                CommandMessages.sendResult(player, result);
            }
            case "rename" -> {
                if (args.length < 4) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " rename <neuerName>");
                    return;
                }
                PortalActionResult result = portalService.renamePortal(player.getUniqueId(), admin, portalName, args[3]);
                CommandMessages.sendResult(player, result);
            }
            case "bounds" -> {
                if (args.length < 9) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " bounds <X1> <Y1> <Z1> <X2> <Y2> <Z2>");
                    return;
                }
                Optional<BlockPos> pos1 = CoordinateParser.parsePos(args, 3, player.getLocation());
                Optional<BlockPos> pos2 = CoordinateParser.parsePos(args, 6, player.getLocation());
                if (pos1.isEmpty() || pos2.isEmpty()) {
                    CommandMessages.sendError(player, "Ungültige Koordinaten! Benutze ganze Zahlen oder '~'.");
                    return;
                }
                PortalActionResult result = portalService.updateBounds(
                        player.getUniqueId(), admin, portalName, worldName, pos1.get(), pos2.get()
                );
                CommandMessages.sendResult(player, result);
            }
            case "toggle" -> handleToggle(player, portalName, args);
            case "filter" -> handleFilter(player, portalName, args);
            case "target" -> handleTarget(player, portalName, args);
            case "channel" -> handleChannel(player, portalName, args);
            case "gate" -> handleGate(player, portalName, args);
            case "overflow" -> handleOverflow(player, portalName, args);
            case "ratelimit" -> handleRateLimit(player, portalName, args);
            case "trust" -> handleTrust(player, portalName, args, true);
            case "untrust" -> handleTrust(player, portalName, args, false);
            case "durability" -> handleDurability(player, portalName, args);
            case "enchanted" -> CommandMessages.sendResult(player, portalService.toggleRequireEnchanted(player.getUniqueId(), admin, portalName));
            case "regex" -> handleRegex(player, portalName, args);
            default -> CommandMessages.sendError(player, "Unbekannter Modus! Verfügbare Modi: setpos1, setpos2, rename, bounds, toggle, filter, target, channel, gate, overflow, ratelimit, trust, untrust, durability, enchanted, regex");
        }
    }

    private void handleOverflow(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " overflow <wait|drop|trash>");
            return;
        }
        OverflowMode mode = OverflowMode.fromString(args[3]);
        CommandMessages.sendResult(player, portalService.setOverflowMode(player.getUniqueId(), isAdmin(player), portalName, mode));
    }

    private void handleRateLimit(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " ratelimit <ItemsProZyklus (0=Unbegrenzt)>");
            return;
        }
        try {
            int limit = Integer.parseInt(args[3]);
            CommandMessages.sendResult(player, portalService.setMaxItemsPerCycle(player.getUniqueId(), isAdmin(player), portalName, limit));
        } catch (NumberFormatException e) {
            CommandMessages.sendError(player, "Bitte gib eine gültige Ganzzahl an.");
        }
    }

    private void handleTrust(Player player, String portalName, String[] args, boolean add) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + (add ? " trust " : " untrust ") + "<Spieler>");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[3]);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            CommandMessages.sendError(player, "Spieler '" + args[3] + "' wurde nicht gefunden.");
            return;
        }
        PortalActionResult result = add
                ? portalService.addTrustedPlayer(player.getUniqueId(), isAdmin(player), portalName, target.getUniqueId())
                : portalService.removeTrustedPlayer(player.getUniqueId(), isAdmin(player), portalName, target.getUniqueId());
        CommandMessages.sendResult(player, result);
    }

    private void handleDurability(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " durability <any|full_only|damaged_only>");
            return;
        }
        DurabilityFilter filter = DurabilityFilter.fromString(args[3]);
        CommandMessages.sendResult(player, portalService.setDurabilityFilter(player.getUniqueId(), isAdmin(player), portalName, filter));
    }

    private void handleRegex(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " regex <Pattern|clear>");
            return;
        }
        String regex = args[3].equalsIgnoreCase("clear") ? null : String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length));
        CommandMessages.sendResult(player, portalService.setNameLoreRegex(player.getUniqueId(), isAdmin(player), portalName, regex));
    }

    private void handleToggle(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " toggle <enabled|items|redstone|bidirectional|minecarts|xporbs|nbt>");
            return;
        }
        boolean admin = isAdmin(player);
        String flag = args[3].toLowerCase(Locale.ROOT);
        PortalActionResult result = switch (flag) {
            case "enabled" -> portalService.toggleEnabled(player.getUniqueId(), admin, portalName);
            case "items" -> portalService.toggleTransferItems(player.getUniqueId(), admin, portalName);
            case "redstone" -> portalService.toggleTransferRedstone(player.getUniqueId(), admin, portalName);
            case "bidirectional" -> portalService.toggleBidirectional(player.getUniqueId(), admin, portalName);
            case "minecarts" -> portalService.toggleMinecarts(player.getUniqueId(), admin, portalName);
            case "xporbs" -> portalService.toggleXpOrbs(player.getUniqueId(), admin, portalName);
            case "nbt" -> portalService.toggleMatchNbt(player.getUniqueId(), admin, portalName);
            default -> PortalActionResult.error("Unbekannte Option! Nutze: enabled, items, redstone, bidirectional, minecarts, xporbs, nbt");
        };
        CommandMessages.sendResult(player, result);
    }

    private void handleFilter(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " filter <add|remove|addnbt|clearnbt|clear|mode|addtag|removetag|min|keep> [...]");
            return;
        }
        boolean admin = isAdmin(player);
        String action = args[3].toLowerCase(Locale.ROOT);
        if (action.equals("clear")) {
            CommandMessages.sendResult(player, portalService.clearFilter(player.getUniqueId(), admin, portalName));
            return;
        }
        if (action.equals("addnbt")) {
            var handItem = player.getInventory().getItemInMainHand();
            if (handItem.getType().isAir()) {
                CommandMessages.sendError(player, "Halte das gewünschte Item mit NBT/Components in deiner Haupthand!");
                return;
            }
            CommandMessages.sendResult(player, portalService.addNbtFilter(player.getUniqueId(), admin, portalName, handItem));
            return;
        }
        if (action.equals("clearnbt")) {
            CommandMessages.sendResult(player, portalService.clearNbtFilters(player.getUniqueId(), admin, portalName));
            return;
        }
        if (action.equals("mode")) {
            if (args.length < 5) {
                CommandMessages.sendResult(player, portalService.toggleFilterMode(player.getUniqueId(), admin, portalName));
                return;
            }
            try {
                FilterMode mode = FilterMode.valueOf(args[4].toUpperCase(Locale.ROOT));
                CommandMessages.sendResult(player, portalService.setFilterMode(player.getUniqueId(), admin, portalName, mode));
            } catch (IllegalArgumentException e) {
                CommandMessages.sendError(player, "Unbekannter Modus! Nutze: whitelist oder blacklist");
            }
            return;
        }
        if (action.equals("addtag")) {
            if (args.length < 5) {
                CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " filter addtag <#minecraft:logs>");
                return;
            }
            CommandMessages.sendResult(player, portalService.addTagFilter(player.getUniqueId(), admin, portalName, args[4]));
            return;
        }
        if (action.equals("removetag")) {
            if (args.length < 5) {
                CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " filter removetag <#minecraft:logs>");
                return;
            }
            CommandMessages.sendResult(player, portalService.removeTagFilter(player.getUniqueId(), admin, portalName, args[4]));
            return;
        }
        if (action.equals("min") || action.equals("keep")) {
            if (args.length < 5) {
                CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " filter " + action + " <Anzahl>");
                return;
            }
            try {
                int val = Integer.parseInt(args[4]);
                PortalActionResult res = action.equals("min")
                        ? portalService.setMinTransferAmount(player.getUniqueId(), admin, portalName, val)
                        : portalService.setKeepInSource(player.getUniqueId(), admin, portalName, val);
                CommandMessages.sendResult(player, res);
            } catch (NumberFormatException e) {
                CommandMessages.sendError(player, "Bitte gib eine gültige Zahl an.");
            }
            return;
        }
        if (args.length < 5) {
            CommandMessages.sendError(player, "Bitte gib ein Material an (z. B. DIAMOND, IRON_INGOT).");
            return;
        }
        Material material = Material.matchMaterial(args[4]);
        if (material == null || !material.isItem()) {
            CommandMessages.sendError(player, "Unbekanntes Item-Material: " + args[4]);
            return;
        }
        PortalActionResult result = switch (action) {
            case "add" -> portalService.addFilterMaterial(player.getUniqueId(), admin, portalName, material);
            case "remove" -> portalService.removeFilterMaterial(player.getUniqueId(), admin, portalName, material);
            default -> PortalActionResult.error("Unbekannte Filter-Aktion! Nutze: add, remove, addnbt, clearnbt, clear, mode, addtag, removetag, min, keep");
        };
        CommandMessages.sendResult(player, result);
    }

    private void handleTarget(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " target <add <X> <Y> <Z>|remove <Index>|list|clear|mode <single|round_robin|weighted_round_robin|priority_overflow>>");
            return;
        }
        boolean admin = isAdmin(player);
        String action = args[3].toLowerCase(Locale.ROOT);
        switch (action) {
            case "add" -> {
                if (args.length < 7) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " target add <X> <Y> <Z> [Gewicht]");
                    return;
                }
                Optional<BlockPos> pos = CoordinateParser.parsePos(args, 4, player.getLocation());
                if (pos.isEmpty()) {
                    CommandMessages.sendError(player, "Ungültige Koordinaten!");
                    return;
                }
                int weight = 1;
                if (args.length >= 8) {
                    try {
                        weight = Math.max(1, Integer.parseInt(args[7]));
                    } catch (NumberFormatException ignored) {
                    }
                }
                CommandMessages.sendResult(player, portalService.addExtraTarget(player.getUniqueId(), admin, portalName, player.getWorld().getName(), pos.get(), weight));
            }
            case "remove" -> {
                if (args.length < 5) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " target remove <Index>");
                    return;
                }
                try {
                    int idx = Integer.parseInt(args[4]);
                    CommandMessages.sendResult(player, portalService.removeExtraTarget(player.getUniqueId(), admin, portalName, idx));
                } catch (NumberFormatException e) {
                    CommandMessages.sendError(player, "Bitte gib einen gültigen Index an.");
                }
            }
            case "list" -> {
                Optional<Portal> p = requireOwnedPortal(player, portalName, "anzusehen");
                if (p.isEmpty()) {
                    return;
                }
                var extra = p.get().extraTargets();
                if (extra.isEmpty()) {
                    CommandMessages.sendInfo(player, "Keine Extra-Ziele für '" + portalName + "'.");
                    return;
                }
                CommandMessages.sendInfo(player, "Extra-Ziele für '" + portalName + "' (" + p.get().routingMode().name() + "):");
                for (int i = 0; i < extra.size(); i++) {
                    var t = extra.get(i);
                    CommandMessages.sendInfo(player, " [" + i + "] " + t.world() + " " + t.pos() + " (Gewicht: " + t.weight() + ")");
                }
            }
            case "clear" -> CommandMessages.sendResult(player, portalService.clearExtraTargets(player.getUniqueId(), admin, portalName));
            case "mode" -> {
                if (args.length < 5) {
                    CommandMessages.sendError(player, "Nutze: single, round_robin, weighted_round_robin oder priority_overflow");
                    return;
                }
                RoutingMode mode = RoutingMode.fromString(args[4]);
                CommandMessages.sendResult(player, portalService.setRoutingMode(player.getUniqueId(), admin, portalName, mode));
            }
            default -> CommandMessages.sendError(player, "Unbekannte Target-Aktion! Nutze: add, remove, list, clear, mode");
        }
    }

    private void handleChannel(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " channel <KanalName|none>");
            return;
        }
        String ch = args[3].equalsIgnoreCase("none") ? null : args[3];
        CommandMessages.sendResult(player, portalService.setChannel(player.getUniqueId(), isAdmin(player), portalName, ch));
    }

    private void handlePreset(Player player, String[] args) {
        if (args.length < 2) {
            CommandMessages.sendError(player, "Verwendung: /portal preset <save <Portal> <Preset>|apply <Portal> <Preset>|list|export <Preset>|import <Preset> <Code>>");
            return;
        }
        boolean admin = isAdmin(player);
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "list" -> {
                var names = portalService.getFilterPresetNames();
                CommandMessages.sendInfo(player, names.isEmpty() ? "Keine Presets gespeichert." : "Presets: " + String.join(", ", names));
            }
            case "save" -> {
                if (args.length < 4) {
                    CommandMessages.sendError(player, "Verwendung: /portal preset save <Portal> <PresetName>");
                    return;
                }
                CommandMessages.sendResult(player, portalService.saveFilterPreset(player.getUniqueId(), admin, args[2], args[3]));
            }
            case "apply" -> {
                if (args.length < 4) {
                    CommandMessages.sendError(player, "Verwendung: /portal preset apply <Portal> <PresetName>");
                    return;
                }
                CommandMessages.sendResult(player, portalService.applyFilterPreset(player.getUniqueId(), admin, args[2], args[3]));
            }
            case "export" -> {
                if (args.length < 3) {
                    CommandMessages.sendError(player, "Verwendung: /portal preset export <PresetName>");
                    return;
                }
                String code = portalService.exportFilterPreset(args[2]);
                if (code == null) {
                    CommandMessages.sendError(player, "Preset '" + args[2] + "' nicht gefunden.");
                    return;
                }
                player.sendMessage(Component.text("Preset-Code (klicken zum Kopieren):", NamedTextColor.GREEN));
                player.sendMessage(Component.text(code, NamedTextColor.AQUA)
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.copyToClipboard(code)));
            }
            case "import" -> {
                if (args.length < 4) {
                    CommandMessages.sendError(player, "Verwendung: /portal preset import <PresetName> <Code>");
                    return;
                }
                CommandMessages.sendResult(player, portalService.importFilterPreset(args[2], args[3]));
            }
            default -> CommandMessages.sendError(player, "Unbekannte Preset-Aktion! Nutze: save, apply, list, export, import");
        }
    }

    private void handleGate(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " gate <X> <Y> <Z> | clear");
            return;
        }
        boolean admin = isAdmin(player);
        if (args[3].equalsIgnoreCase("clear")) {
            CommandMessages.sendResult(player, portalService.clearGate(player.getUniqueId(), admin, portalName));
            return;
        }
        if (args.length < 6) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " gate <X> <Y> <Z>");
            return;
        }
        Optional<BlockPos> pos = CoordinateParser.parsePos(args, 3, player.getLocation());
        if (pos.isEmpty()) {
            CommandMessages.sendError(player, "Ungültige Koordinaten!");
            return;
        }
        CommandMessages.sendResult(player, portalService.setGate(player.getUniqueId(), admin, portalName, player.getWorld().getName(), pos.get()));
    }

    private void handleChannelList(Player player, String[] args) {
        if (args.length < 2) {
            CommandMessages.sendError(player, "Verwendung: /portal channel <KanalName>");
            return;
        }
        List<Portal> inChannel = portalService.getPortalsByChannel(args[1]);
        if (inChannel.isEmpty()) {
            CommandMessages.sendInfo(player, "Keine Portale im Kanal '" + args[1] + "'.");
            return;
        }
        CommandMessages.sendInfo(player, "Portale im Kanal '" + args[1] + "': " + inChannel.stream().map(Portal::name).collect(java.util.stream.Collectors.joining(", ")));
    }

    private void handleMonitor(Player player) {
        double tickMs = transferService.getLastTickDurationNanos() / 1_000_000.0;
        int total = portalService.getAllPortals().size();
        int sleeping = transferService.getSleepingPortalCount();
        int tempChunks = transferService.getTemporaryLoadedChunkCount();
        long totalChunks = transferService.getTotalChunkLoads();

        player.sendMessage(Component.text("===== Portal Monitor =====", NamedTextColor.GOLD));
        player.sendMessage(labeledLine("Letzter Tick: ", String.format(Locale.US, "%.3f ms", tickMs)));
        player.sendMessage(labeledLine("Portale (Schlafend / Gesamt): ", sleeping + " / " + total));
        player.sendMessage(labeledLine("Temp. geladene Chunks (Aktiv / Gesamt): ", tempChunks + " / " + totalChunks));

        List<Portal> top = portalService.getAllPortals().stream()
                .sorted((a, b) -> Long.compare(b.transferredItems(), a.transferredItems()))
                .limit(5)
                .toList();
        if (!top.isEmpty()) {
            player.sendMessage(Component.text("Top 5 aktivste Portale:", NamedTextColor.YELLOW));
            for (Portal p : top) {
                player.sendMessage(Component.text(" - " + p.name() + ": ", NamedTextColor.WHITE)
                        .append(Component.text(p.transferredItems() + " Items", NamedTextColor.AQUA)));
            }
        }
    }

    private Optional<Portal> requireOwnedPortal(Player player, String portalName, String actionVerb) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty()) {
            CommandMessages.sendError(player, "Portal '" + portalName + "' existiert nicht!");
            return Optional.empty();
        }
        Portal portal = portalOpt.get();
        if (!portal.hasAccess(player.getUniqueId(), isAdmin(player))) {
            CommandMessages.sendError(player, "Du bist nicht berechtigt, dieses Portal " + actionVerb + "!");
            return Optional.empty();
        }
        return Optional.of(portal);
    }

    private void sendHelpMessage(Player player) {
        player.sendMessage(Component.text("===== Portal Manager =====", NamedTextColor.GOLD));
        player.sendMessage(helpLine("/portal [gui]", "Öffnet das Portal-Menü"));
        player.sendMessage(helpLine("/portal create <Name> <X1> <Y1> <Z1> [<X2> <Y2> <Z2>]", "Erstellt ein Portal"));
        player.sendMessage(helpLine("/portal list" + (isAdmin(player) ? " [all]" : ""), "Zeigt deine Portale" + (isAdmin(player) ? " (oder alle mit 'all')" : "")));
        player.sendMessage(helpLine("/portal info <Name>", "Zeigt Details eines Portals"));
        player.sendMessage(helpLine("/portal preview <Name> [pos1|pos2|box]", "Zeigt die Wireframe-Vorschau"));
        player.sendMessage(helpLine("/portal delete <Name>", "Löscht ein Portal"));
        player.sendMessage(helpLine("/portal modify <Name> <Modus>", "Ändert Positionen, Namen, Filter, Targets, Gate oder Kanal"));
        player.sendMessage(helpLine("/portal preset <save|apply|list|export|import>", "Verwaltet Filter-Presets"));
        player.sendMessage(helpLine("/portal monitor", "Zeigt Performance & Top-Portale"));
        player.sendMessage(Component.text("Modi für 'modify': setpos1, setpos2, rename, bounds, toggle, filter, target, channel, gate", NamedTextColor.GRAY));
    }

    private static Component helpLine(String cmd, String description) {
        return Component.text(cmd, NamedTextColor.YELLOW)
                .append(Component.text(" - " + description, NamedTextColor.WHITE));
    }

    private static Component labeledLine(String label, String value) {
        return Component.text(label, NamedTextColor.WHITE)
                .append(Component.text(value, NamedTextColor.AQUA));
    }
}

