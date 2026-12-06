package de.eddi.transferItem.command;

import de.eddi.transferItem.gui.PortalMenuRenderer;
import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.FilterMode;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.service.PortalActionResult;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.WireframeService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Handles /portal [inventory|list|info|delete|modify|preview].
 */
public class PortalCommand implements CommandExecutor {

    private final PortalService portalService;
    private final WireframeService wireframeService;
    private final PortalMenuRenderer menuRenderer;

    public PortalCommand(
            PortalService portalService,
            WireframeService wireframeService,
            PortalMenuRenderer menuRenderer
    ) {
        this.portalService = portalService;
        this.wireframeService = wireframeService;
        this.menuRenderer = menuRenderer;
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

        String subCommand = args[0].toLowerCase(Locale.ROOT);
        switch (subCommand) {
            case "gui" -> menuRenderer.openPortalList(player);
            case "create" -> handleCreate(player, args);
            case "list" -> handleList(player);
            case "info" -> handleInfo(player, args);
            case "delete" -> handleDelete(player, args);
            case "preview" -> handlePreview(player, args);
            case "modify" -> handleModify(player, args);
            default -> sendHelpMessage(player);
        }
        return true;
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

    private void handleList(Player player) {
        List<Portal> playerPortals = portalService.getPlayerPortals(player.getUniqueId());
        if (playerPortals.isEmpty()) {
            CommandMessages.sendError(player, "Du besitzt keine Portale!");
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
        player.sendMessage(labeledLine("Welt 1: ", portal.world1()));
        if (portal.isCrossWorld()) {
            player.sendMessage(labeledLine("Welt 2: ", portal.world2()));
        }
        player.sendMessage(labeledLine("Startposition: ", portal.pos1().formatted()));
        player.sendMessage(labeledLine("Endposition: ", portal.pos2().formatted()));
        player.sendMessage(labeledLine("Übertragene Items: ", String.valueOf(portal.transferredItems())));
        player.sendMessage(labeledLine("Filter-Modus: ", portal.filterMode().name() + " (" + portal.itemFilter().size() + " Items)"));
        player.sendMessage(labeledLine("Breite (X): ", portal.width() + " (" + min.x() + " bis " + max.x() + ")"));
        player.sendMessage(labeledLine("Höhe (Y): ", portal.height() + " (" + min.y() + " bis " + max.y() + ")"));
        player.sendMessage(labeledLine("Tiefe (Z): ", portal.depth() + " (" + min.z() + " bis " + max.z() + ")"));
    }

    private void handleDelete(Player player, String[] args) {
        if (args.length < 2) {
            CommandMessages.sendError(player, "Verwendung: /portal delete <Name>");
            return;
        }

        PortalActionResult result = portalService.deletePortal(player.getUniqueId(), args[1]);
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
                PortalActionResult result = portalService.updatePos1(player.getUniqueId(), portalName, worldName, pos.get());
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
                PortalActionResult result = portalService.updatePos2(player.getUniqueId(), portalName, worldName, pos.get());
                CommandMessages.sendResult(player, result);
            }
            case "rename" -> {
                if (args.length < 4) {
                    CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " rename <neuerName>");
                    return;
                }
                PortalActionResult result = portalService.renamePortal(player.getUniqueId(), portalName, args[3]);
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
                        player.getUniqueId(), portalName, worldName, pos1.get(), pos2.get()
                );
                CommandMessages.sendResult(player, result);
            }
            case "toggle" -> handleToggle(player, portalName, args);
            case "filter" -> handleFilter(player, portalName, args);
            default -> CommandMessages.sendError(player, "Unbekannter Modus! Verfügbare Modi: setpos1, setpos2, rename, bounds, toggle, filter");
        }
    }

    private void handleToggle(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " toggle <enabled|items|redstone|bidirectional>");
            return;
        }
        String flag = args[3].toLowerCase(Locale.ROOT);
        PortalActionResult result = switch (flag) {
            case "enabled" -> portalService.toggleEnabled(player.getUniqueId(), portalName);
            case "items" -> portalService.toggleTransferItems(player.getUniqueId(), portalName);
            case "redstone" -> portalService.toggleTransferRedstone(player.getUniqueId(), portalName);
            case "bidirectional" -> portalService.toggleBidirectional(player.getUniqueId(), portalName);
            default -> PortalActionResult.error("Unbekannte Option! Nutze: enabled, items, redstone, bidirectional");
        };
        CommandMessages.sendResult(player, result);
    }

    private void handleFilter(Player player, String portalName, String[] args) {
        if (args.length < 4) {
            CommandMessages.sendError(player, "Verwendung: /portal modify " + portalName + " filter <add|remove|clear|mode> [<Material|whitelist|blacklist>]");
            return;
        }
        String action = args[3].toLowerCase(Locale.ROOT);
        if (action.equals("clear")) {
            CommandMessages.sendResult(player, portalService.clearFilter(player.getUniqueId(), portalName));
            return;
        }
        if (action.equals("mode")) {
            if (args.length < 5) {
                CommandMessages.sendResult(player, portalService.toggleFilterMode(player.getUniqueId(), portalName));
                return;
            }
            try {
                FilterMode mode = FilterMode.valueOf(args[4].toUpperCase(Locale.ROOT));
                CommandMessages.sendResult(player, portalService.setFilterMode(player.getUniqueId(), portalName, mode));
            } catch (IllegalArgumentException e) {
                CommandMessages.sendError(player, "Unbekannter Modus! Nutze: whitelist oder blacklist");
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
            case "add" -> portalService.addFilterMaterial(player.getUniqueId(), portalName, material);
            case "remove" -> portalService.removeFilterMaterial(player.getUniqueId(), portalName, material);
            default -> PortalActionResult.error("Unbekannte Filter-Aktion! Nutze: add, remove, clear, mode");
        };
        CommandMessages.sendResult(player, result);
    }

    private Optional<Portal> requireOwnedPortal(Player player, String portalName, String actionVerb) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty()) {
            CommandMessages.sendError(player, "Portal '" + portalName + "' existiert nicht!");
            return Optional.empty();
        }
        Portal portal = portalOpt.get();
        if (!portal.isOwnedBy(player.getUniqueId())) {
            CommandMessages.sendError(player, "Du bist nicht berechtigt, dieses Portal " + actionVerb + "!");
            return Optional.empty();
        }
        return Optional.of(portal);
    }

    private void sendHelpMessage(Player player) {
        player.sendMessage(Component.text("===== Portal Manager =====", NamedTextColor.GOLD));
        player.sendMessage(helpLine("/portal [gui]", "Öffnet das Portal-Menü"));
        player.sendMessage(helpLine("/portal create <Name> <X1> <Y1> <Z1> [<X2> <Y2> <Z2>]", "Erstellt ein Portal"));
        player.sendMessage(helpLine("/portal list", "Zeigt alle deine Portale"));
        player.sendMessage(helpLine("/portal info <Name>", "Zeigt Details eines Portals"));
        player.sendMessage(helpLine("/portal preview <Name> [pos1|pos2|box]", "Zeigt die Wireframe-Vorschau"));
        player.sendMessage(helpLine("/portal delete <Name>", "Löscht ein Portal"));
        player.sendMessage(helpLine("/portal modify <Name> <Modus>", "Ändert Positionen, Namen oder Filter"));
        player.sendMessage(Component.text("Modi für 'modify': setpos1, setpos2, rename, bounds, toggle, filter", NamedTextColor.GRAY));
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

