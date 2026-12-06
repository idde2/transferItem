package de.eddi.transferItem.service;

/**
 * Standardized outcome returned by {@link PortalService} mutations.
 */
public record PortalActionResult(boolean success, String message) {

    public static PortalActionResult ok(String message) {
        return new PortalActionResult(true, message);
    }

    public static PortalActionResult error(String message) {
        return new PortalActionResult(false, message);
    }
}

