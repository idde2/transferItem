package de.eddi.transferItem.model;

/**
 * Defines how a portal distributes items across its target endpoints.
 */
public enum RoutingMode {
    SINGLE,
    ROUND_ROBIN,
    WEIGHTED_ROUND_ROBIN,
    PRIORITY_OVERFLOW;

    public static RoutingMode fromString(String value) {
        if (value == null || value.isBlank()) {
            return SINGLE;
        }
        try {
            return RoutingMode.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return SINGLE;
        }
    }
}

