package de.eddi.transferItem.model;

import java.util.Objects;

/**
 * Represents a target endpoint (world + block position) for 1-to-N portal routing.
 */
public record PortalTarget(String world, BlockPos pos) {
    public PortalTarget {
        Objects.requireNonNull(world, "world must not be null");
        Objects.requireNonNull(pos, "pos must not be null");
    }
}

