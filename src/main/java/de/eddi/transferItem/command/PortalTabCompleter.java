package de.eddi.transferItem.command;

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
 * TabCompleter for /portal matching {@link PortalCommand}'s exact argument layout.
 */
public class PortalTabCompleter implements TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "gui", "create", "list", "info", "delete", "modify", "preview"
    );
    private static final List<String> MODIFY_MODES = List.of(
            "setpos1", "setpos2", "rename", "bounds", "toggle", "filter"
    );
    private static final List<String> TOGGLE_FLAGS = List.of(
            "enabled", "items", "redstone", "bidirectional"
    );
    private static final List<String> FILTER_ACTIONS = List.of(
            "add", "remove", "clear", "mode"
    );
    private static final List<String> PREVIEW_MODES = List.of(
            "pos1", "pos2", "box"
    );

    private final PortalService portalService;

    public PortalTabCompleter(PortalService portalService) {
        this.portalService = portalService;
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String @NotNull [] args
    ) {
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
            case "info", "delete" -> {
                if (args.length == 2) {
                    StringUtil.copyPartialMatches(current, portalService.getPlayerPortalNames(player.getUniqueId()), suggestions);
                }
            }
            case "preview" -> {
                if (args.length == 2) {
                    StringUtil.copyPartialMatches(current, portalService.getPlayerPortalNames(player.getUniqueId()), suggestions);
                } else if (args.length == 3) {
                    StringUtil.copyPartialMatches(current, PREVIEW_MODES, suggestions);
                }
            }
            case "modify" -> completeModify(player, args, current, suggestions);
            default -> { }
        }

        Collections.sort(suggestions);
        return suggestions;
    }

    private void completeModify(Player player, String[] args, String current, List<String> suggestions) {
        if (args.length == 2) {
            StringUtil.copyPartialMatches(current, portalService.getPlayerPortalNames(player.getUniqueId()), suggestions);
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
        if (mode.equals("filter") && args.length == 4) {
            StringUtil.copyPartialMatches(current, FILTER_ACTIONS, suggestions);
            return;
        }
        boolean isSinglePos = (mode.equals("setpos1") || mode.equals("setpos2")) && args.length >= 4 && args.length <= 6;
        boolean isBounds = mode.equals("bounds") && args.length >= 4 && args.length <= 9;
        if (isSinglePos || isBounds) {
            CoordinateParser.Axis axis = CoordinateParser.axisForOffset(args.length - 4);
            StringUtil.copyPartialMatches(current, CoordinateParser.suggestForAxis(player, axis), suggestions);
        }
    }
}

