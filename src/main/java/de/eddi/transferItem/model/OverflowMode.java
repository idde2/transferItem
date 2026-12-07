package de.eddi.transferItem.model;

/**
 * Defines how a portal behaves when all target inventories are full.
 */
public enum OverflowMode {
    /**
     * Leave items in the source container or on the ground until space becomes available.
     */
    WAIT,
    /**
     * Drop overflowing items as item entities at the primary target location.
     */
    DROP,
    /**
     * Destroy overflowing items (void/trash behavior) when targets are full.
     */
    TRASH;

    public OverflowMode next() {
        OverflowMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static OverflowMode fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return WAIT;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return WAIT;
        }
    }
}

