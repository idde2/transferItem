package de.eddi.transferItem.model;

import org.bukkit.Material;

import java.util.Objects;
import java.util.Set;

/**
 * Reusable filter preset that can be applied to any portal.
 */
public record FilterPreset(
        String name,
        FilterMode filterMode,
        Set<Material> itemFilter,
        Set<String> tagFilters,
        boolean matchNbt
) {
    public FilterPreset {
        Objects.requireNonNull(name, "name must not be null");
        filterMode = filterMode == null ? FilterMode.WHITELIST : filterMode;
        itemFilter = itemFilter == null ? Set.of() : Set.copyOf(itemFilter);
        tagFilters = tagFilters == null ? Set.of() : Set.copyOf(tagFilters);
    }
}

