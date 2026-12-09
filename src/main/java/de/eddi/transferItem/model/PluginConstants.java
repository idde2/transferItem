package de.eddi.transferItem.model;

/**
 * Shared plugin constants and permission nodes.
 */
public final class PluginConstants {

    public static final String ADMIN_PERMISSION = "pm.admin";
    public static final int DEFAULT_MAX_TEMP_LOADED_CHUNKS = 32;
    public static final int DEFAULT_MAX_ITEMS_PER_CYCLE_CAP = 0; // 0 = unlimited
    public static final int NBT_CACHE_MAX_SIZE = 512;
    /**
     * Set your bStats plugin ID from https://bstats.org to enable anonymous
     * metrics.
     */
    public static final int BSTATS_PLUGIN_ID = 35935;

    private PluginConstants() {
    }
}
