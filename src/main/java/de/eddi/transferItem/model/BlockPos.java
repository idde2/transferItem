package de.eddi.transferItem.model;

import org.bukkit.Location;
import org.bukkit.World;

/**
 * Immutable 3D integer block coordinate.
 */
public record BlockPos(int x, int y, int z) {

    public static BlockPos fromLocation(Location location) {
        return new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public Location toLocation(World world) {
        return new Location(world, x, y, z);
    }

    public String formatted() {
        return x + ", " + y + ", " + z;
    }

    public String compact() {
        return x + "/" + y + "/" + z;
    }
}

