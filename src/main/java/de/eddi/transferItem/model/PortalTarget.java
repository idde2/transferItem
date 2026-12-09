package de.eddi.transferItem.model;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Objects;
import java.util.Set;

/**
 * Represents a target endpoint (world + block position + routing weight + optional slot & filter)
 * for 1-to-N portal routing.
 */
public record PortalTarget(
        String world,
        BlockPos pos,
        int weight,
        Integer targetSlot,
        FilterMode filterMode,
        Set<Material> filterMaterials,
        Integer sourceSlot,
        Integer routeToIndex,
        String label
) {
    public PortalTarget {
        Objects.requireNonNull(world, "world must not be null");
        Objects.requireNonNull(pos, "pos must not be null");
        weight = Math.max(1, weight);
        if (targetSlot != null && targetSlot < 0) {
            targetSlot = null;
        }
        if (sourceSlot != null && sourceSlot < 0) {
            sourceSlot = null;
        }
        filterMaterials = filterMaterials == null ? Set.of() : Set.copyOf(filterMaterials);
        if (label != null && label.isBlank()) {
            label = null;
        }
    }

    public PortalTarget(String world, BlockPos pos) {
        this(world, pos, 1, null, null, Set.of(), null, null, null);
    }

    public PortalTarget(String world, BlockPos pos, int weight) {
        this(world, pos, weight, null, null, Set.of(), null, null, null);
    }

    public PortalTarget(String world, BlockPos pos, int weight, Integer targetSlot, FilterMode filterMode, Set<Material> filterMaterials) {
        this(world, pos, weight, targetSlot, filterMode, filterMaterials, null, null, null);
    }

    public boolean hasCustomFilter() {
        return filterMode != null;
    }

    public boolean matchesFilter(ItemStack item) {
        if (filterMode == null || item == null) {
            return true;
        }
        Set<Material> mats = filterMaterials == null ? Set.of() : filterMaterials;
        boolean contains = mats.contains(item.getType());
        return filterMode == FilterMode.WHITELIST ? contains : !contains;
    }

    public PortalTarget withWeight(int newWeight) {
        return new PortalTarget(world, pos, Math.max(1, newWeight), targetSlot, filterMode, filterMaterials, sourceSlot, routeToIndex, label);
    }

    public PortalTarget withTargetSlot(Integer newTargetSlot) {
        return new PortalTarget(world, pos, weight, newTargetSlot, filterMode, filterMaterials, sourceSlot, routeToIndex, label);
    }

    public PortalTarget withFilter(FilterMode newFilterMode, Set<Material> newFilterMaterials) {
        return new PortalTarget(world, pos, weight, targetSlot, newFilterMode, newFilterMaterials, sourceSlot, routeToIndex, label);
    }

    public PortalTarget withSourceSlot(Integer newSourceSlot) {
        return new PortalTarget(world, pos, weight, targetSlot, filterMode, filterMaterials, newSourceSlot, routeToIndex, label);
    }

    public PortalTarget withRouteToIndex(Integer newRouteToIndex) {
        return new PortalTarget(world, pos, weight, targetSlot, filterMode, filterMaterials, sourceSlot, newRouteToIndex, label);
    }

    public PortalTarget withLabel(String newLabel) {
        return new PortalTarget(world, pos, weight, targetSlot, filterMode, filterMaterials, sourceSlot, routeToIndex, newLabel);
    }

    public String displayName(int oneBasedIndex) {
        return label != null ? label : "Ziel #" + oneBasedIndex;
    }
}
