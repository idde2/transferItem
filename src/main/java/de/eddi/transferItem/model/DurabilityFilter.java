package de.eddi.transferItem.model;

/**
 * Optional durability filter for damageable items.
 */
public enum DurabilityFilter {
    ANY,
    FULL_ONLY,
    DAMAGED_ONLY;

    public DurabilityFilter next() {
        DurabilityFilter[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static DurabilityFilter fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return ANY;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ANY;
        }
    }
}

