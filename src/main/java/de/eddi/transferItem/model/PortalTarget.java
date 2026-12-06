package de.eddi.transferItem.model;

import java.util.Objects;

/**
 * Represents a target endpoint (world + block position + routing weight) for 1-to-N portal routing.
 */
public record PortalTarget(String world, BlockPos pos, int weight) {
    public PortalTarget {
        Objects.requireNonNull(world, "world must not be null");
        Objects.requireNonNull(pos, "pos must not be null");
        weight = Math.max(1, weight);
    }

    public PortalTarget(String world, BlockPos pos) {
        this(world, pos, 1);
    }
}
