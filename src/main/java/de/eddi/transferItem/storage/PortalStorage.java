package de.eddi.transferItem.storage;

import de.eddi.transferItem.model.PortalConfig;

/**
 * Abstraction for loading and persisting portal configuration data.
 */
public interface PortalStorage {

    void load();

    void save();

    void saveSync();

    PortalConfig getConfig();
}

