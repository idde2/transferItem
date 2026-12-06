package de.eddi.transferItem.model;

import org.bukkit.Material;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Domain representation of a player-owned portal region.
 */
public record Portal(
        String name,
        UUID owner,
        String world1,
        String world2,
        BlockPos pos1,
        BlockPos pos2,
        boolean enabled,
        boolean bidirectional,
        boolean transferItems,
        boolean transferRedstone,
        FilterMode filterMode,
        Set<Material> itemFilter,
        long transferredItems
) {
    public Portal {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(world1, "world1 must not be null");
        world2 = (world2 == null || world2.isBlank()) ? world1 : world2;
        Objects.requireNonNull(pos1, "pos1 must not be null");
        Objects.requireNonNull(pos2, "pos2 must not be null");
        filterMode = filterMode == null ? FilterMode.WHITELIST : filterMode;
        itemFilter = itemFilter == null ? Set.of() : Set.copyOf(itemFilter);
        transferredItems = Math.max(0L, transferredItems);
    }

    public Portal(String name, UUID owner, String world, BlockPos pos1, BlockPos pos2) {
        this(name, owner, world, world, pos1, pos2, true, false, true, true, FilterMode.WHITELIST, Set.of(), 0L);
    }

    public BlockPos min() {
        return new BlockPos(
                Math.min(pos1.x(), pos2.x()),
                Math.min(pos1.y(), pos2.y()),
                Math.min(pos1.z(), pos2.z())
        );
    }

    public BlockPos max() {
        return new BlockPos(
                Math.max(pos1.x(), pos2.x()),
                Math.max(pos1.y(), pos2.y()),
                Math.max(pos1.z(), pos2.z())
        );
    }

    public int width() {
        return Math.abs(pos2.x() - pos1.x()) + 1;
    }

    public int height() {
        return Math.abs(pos2.y() - pos1.y()) + 1;
    }

    public int depth() {
        return Math.abs(pos2.z() - pos1.z()) + 1;
    }

    public boolean isSingleBlock() {
        return world1.equals(world2) && pos1.equals(pos2);
    }

    public boolean isCrossWorld() {
        return !world1.equals(world2);
    }

    public boolean isOwnedBy(UUID playerId) {
        return owner != null && owner.equals(playerId);
    }

    public boolean allowsItem(Material material) {
        if (itemFilter.isEmpty()) {
            return true;
        }
        return switch (filterMode) {
            case WHITELIST -> itemFilter.contains(material);
            case BLACKLIST -> !itemFilter.contains(material);
        };
    }

    public Portal withName(String newName) {
        return new Portal(newName, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withPos1(String newWorld1, BlockPos newPos1) {
        return new Portal(name, owner, newWorld1, world2, newPos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withPos2(String newWorld2, BlockPos newPos2) {
        return new Portal(name, owner, world1, newWorld2, pos1, newPos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withBounds(String newWorld, BlockPos newPos1, BlockPos newPos2) {
        return new Portal(name, owner, newWorld, newWorld, newPos1, newPos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withEnabled(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, value, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withBidirectional(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, value, transferItems, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withTransferItems(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, value, transferRedstone, filterMode, itemFilter, transferredItems);
    }

    public Portal withTransferRedstone(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, value, filterMode, itemFilter, transferredItems);
    }

    public Portal withFilterMode(FilterMode mode) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, mode, itemFilter, transferredItems);
    }

    public Portal withItemFilter(Set<Material> filter) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, filter, transferredItems);
    }

    public Portal withTransferredItems(long count) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, count);
    }
}
