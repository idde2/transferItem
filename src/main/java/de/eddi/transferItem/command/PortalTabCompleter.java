package de.eddi.transferItem.command;

import de.eddi.transferItem.gui.PortalMenuRenderer;
import de.eddi.transferItem.service.PortalService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * TabCompleter for /portal matching {@link PortalCommand}'s exact argument
 * layout.
 */
public class PortalTabCompleter implements TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "gui", "create", "list", "info", "delete", "clone", "modify", "preview", "preset", "monitor", "stats", "reload", "channel");
    private static final List<String> MODIFY_MODES = List.of(
            "setpos1", "setpos2", "rename", "bounds", "toggle", "filter", "target", "channel", "gate",
            "overflow", "ratelimit", "trust", "untrust", "durability", "enchanted", "regex");
    private static final List<String> TOGGLE_FLAGS = List.of(
            "enabled", "items", "redstone", "bidirectional", "minecarts", "xporbs", "nbt");
    private static final List<String> FILTER_ACTIONS = List.of(
            "add", "remove", "addnbt", "clearnbt", "clear", "mode", "addtag", "removetag", "min", "keep");
    private static final List<String> TARGET_ACTIONS = List.of(
            "add", "remove", "list", "clear", "mode");
    private static final List<String> ROUTING_MODES = List.of(
            "single", "round_robin", "weighted_round_robin", "priority_overflow");
    private static final List<String> PRESET_ACTIONS = List.of(
            "save", "apply", "list", "export", "import");
    private static final List<String> PREVIEW_MODES = List.of(
            "pos1", "pos2", "box");

    private final PortalService portalService;

    public PortalTabCompleter(PortalService portalService) {
        this.portalService = portalService;
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player) || args.length == 0) {
            return List.of();
        }

        List<String> suggestions = new ArrayList<>();
        String current = args[args.length - 1];

        if (args.length == 1) {
            StringUtil.copyPartialMatches(current, SUBCOMMANDS, suggestions);
            Collections.sort(suggestions);
            return suggestions;
        }

        List<String> portalNames = PortalMenuRenderer.isAdmin(player)
                ? portalService.getAllPortalNames()
                : portalService.getPlayerPortalNames(player.getUniqueId());

        String subCommand = args[0].toLowerCase(Locale.ROOT);
        switch (subCommand) {
            case "create" -> {
                if (args.length == 2) {
                    StringUtil.copyPartialMatches(current, List.of("<Name>"), suggestions);
                } else if (args.length >= 3 && args.length <= 8) {
                    CoordinateParser.Axis axis = CoordinateParser.axisForOffset(args.length - 3);
                    StringUtil.copyPartialMatches(current, CoordinateParser.suggestForAxis(player, axis), suggestions);
                }
            }
            case "list" -> {
                if (args.length == 2 && PortalMenuRenderer.isAdmin(player)) {
                    StringUtil.copyPartialMatches(current, List.of("all"), suggestions);
                }
            }
            case "info", "delete", "clone" -> {
                if (args.length == 2) {
                    StringUtil.copyPartialMatches(current, portalNames, suggestions);
                }
            }
            case "preview" -> {
                if (args.length == 2) {
                    StringUtil.copyPartialMatches(current, portalNames, suggestions);
                } else if (args.length == 3) {
                    StringUtil.copyPartialMatches(current, PREVIEW_MODES, suggestions);
                }
            }
            case "modify" -> completeModify(player, portalNames, args, current, suggestions);
            case "preset" -> completePreset(portalNames, args, current, suggestions);
            default -> {
            }
        }

        Collections.sort(suggestions);
        return suggestions;
    }

    private void completeModify(Player player, List<String> portalNames, String[] args, String current, List<String> suggestions) {
        if (args.length == 2) {
            StringUtil.copyPartialMatches(current, portalNames, suggestions);
            return;
        }
        if (args.length == 3) {
            StringUtil.copyPartialMatches(current, MODIFY_MODES, suggestions);
            return;
        }

        String mode = args[2].toLowerCase(Locale.ROOT);
        if (mode.equals("toggle") && args.length == 4) {
            StringUtil.copyPartialMatches(current, TOGGLE_FLAGS, suggestions);
            return;
        }
        if (mode.equals("filter")) {
            if (args.length == 4) {
                StringUtil.copyPartialMatches(current, FILTER_ACTIONS, suggestions);
            } else if (args.length == 5 && args[3].equalsIgnoreCase("mode")) {
                StringUtil.copyPartialMatches(current, List.of("whitelist", "blacklist"), suggestions);
            }
            return;
        }
        if (mode.equals("gate")) {
            if (args.length == 4) {
                List<String> opts = new ArrayList<>(CoordinateParser.suggestForAxis(player, CoordinateParser.Axis.X));
                opts.add("clear");
                StringUtil.copyPartialMatches(current, opts, suggestions);
            } else if (args.length >= 5 && args.length <= 6) {
                CoordinateParser.Axis axis = CoordinateParser.axisForOffset(args.length - 4);
                StringUtil.copyPartialMatches(current, CoordinateParser.suggestForAxis(player, axis), suggestions);
            }
            return;
        }
        if (mode.equals("target")) {
            if (args.length == 4) {
                StringUtil.copyPartialMatches(current, TARGET_ACTIONS, suggestions);
            } else if (args.length == 5 && args[3].equalsIgnoreCase("mode")) {
                StringUtil.copyPartialMatches(current, ROUTING_MODES, suggestions);
            } else if (args.length >= 5 && args.length <= 7 && args[3].equalsIgnoreCase("add")) {
                CoordinateParser.Axis axis = CoordinateParser.axisForOffset(args.length - 5);
                StringUtil.copyPartialMatches(current, CoordinateParser.suggestForAxis(player, axis), suggestions);
            }
            return;
        }
        if (mode.equals("channel") && args.length == 4) {
            StringUtil.copyPartialMatches(current, List.of("none"), suggestions);
            return;
        }
        if (mode.equals("overflow") && args.length == 4) {
            StringUtil.copyPartialMatches(current, List.of("wait", "drop", "trash"), suggestions);
            return;
        }
        if (mode.equals("durability") && args.length == 4) {
            StringUtil.copyPartialMatches(current, List.of("any", "full_only", "damaged_only"), suggestions);
            return;
        }
        if (mode.equals("ratelimit") && args.length == 4) {
            StringUtil.copyPartialMatches(current, List.of("0", "1", "8", "16", "64"), suggestions);
            return;
        }
        if (mode.equals("regex") && args.length == 4) {
            StringUtil.copyPartialMatches(current, List.of("clear"), suggestions);
            return;
        }
        if ((mode.equals("trust") || mode.equals("untrust")) && args.length == 4) {
            List<String> onlineNames = org.bukkit.Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .toList();
            StringUtil.copyPartialMatches(current, onlineNames, suggestions);
            return;
        }
        boolean isSinglePos = (mode.equals("setpos1") || mode.equals("setpos2")) && args.length >= 4
                && args.length <= 6;
        boolean isBounds = mode.equals("bounds") && args.length >= 4 && args.length <= 9;
        if (isSinglePos || isBounds) {
            CoordinateParser.Axis axis = CoordinateParser.axisForOffset(args.length - 4);
            StringUtil.copyPartialMatches(current, CoordinateParser.suggestForAxis(player, axis), suggestions);
        }
    }

    private void completePreset(List<String> portalNames, String[] args, String current, List<String> suggestions) {
        if (args.length == 2) {
            StringUtil.copyPartialMatches(current, PRESET_ACTIONS, suggestions);
        } else if (args.length == 3 && args[1].equalsIgnoreCase("export")) {
            StringUtil.copyPartialMatches(current, portalService.getFilterPresetNames(), suggestions);
        } else if (args.length == 3 && !args[1].equalsIgnoreCase("list") && !args[1].equalsIgnoreCase("import")) {
            StringUtil.copyPartialMatches(current, portalNames, suggestions);
        } else if (args.length == 4 && args[1].equalsIgnoreCase("apply")) {
            StringUtil.copyPartialMatches(current, portalService.getFilterPresetNames(), suggestions);
        }
    }
}
