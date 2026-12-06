package de.eddi.transferItem.command;

import de.eddi.transferItem.model.BlockPos;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Parses absolute and relative (~ / ~offset) block coordinates and builds tab suggestions.
 */
public final class CoordinateParser {

    private static final int MAX_TARGET_DISTANCE = 10;

    public enum Axis {
        X, Y, Z
    }

    private CoordinateParser() {
    }

    public static Optional<BlockPos> parsePos(String[] args, int startIndex, Location origin) {
        if (args.length < startIndex + 3) {
            return Optional.empty();
        }
        try {
            int x = parseCoordinate(args[startIndex], origin.getBlockX());
            int y = parseCoordinate(args[startIndex + 1], origin.getBlockY());
            int z = parseCoordinate(args[startIndex + 2], origin.getBlockZ());
            return Optional.of(new BlockPos(x, y, z));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public static int parseCoordinate(String token, int baseValue) {
        if (token == null || token.isEmpty()) {
            throw new NumberFormatException("Empty coordinate");
        }
        if (token.equals("~")) {
            return baseValue;
        }
        if (token.startsWith("~")) {
            int offset = Integer.parseInt(token.substring(1));
            return baseValue + offset;
        }
        return Integer.parseInt(token);
    }

    public static List<String> suggestForAxis(Player player, Axis axis) {
        List<String> options = new ArrayList<>(2);
        options.add("~");

        Block targetBlock = player.getTargetBlockExact(MAX_TARGET_DISTANCE);
        Location fallback = player.getLocation();
        int value = switch (axis) {
            case X -> targetBlock != null ? targetBlock.getX() : fallback.getBlockX();
            case Y -> targetBlock != null ? targetBlock.getY() : fallback.getBlockY();
            case Z -> targetBlock != null ? targetBlock.getZ() : fallback.getBlockZ();
        };
        options.add(String.valueOf(value));
        return options;
    }

    public static Axis axisForOffset(int zeroBasedCoordIndex) {
        return switch (Math.floorMod(zeroBasedCoordIndex, 3)) {
            case 0 -> Axis.X;
            case 1 -> Axis.Y;
            default -> Axis.Z;
        };
    }
}

