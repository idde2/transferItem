package de.eddi.transferItem.model;

import org.bukkit.Material;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Serializable configuration and portal persistence model.
 * Preserves backwards-compatible field names for existing data.json files.
 */
public class PortalConfig {

    private boolean debugWireframe = true;
    private long wireframeDurationTicks = 100L;
    private long transferPeriodTicks = 2L;
    private Map<String, PortalEntry> portals = new HashMap<>();
    private Map<String, List<String>> players = new HashMap<>();

    public boolean isDebugWireframe() {
        return debugWireframe;
    }

    public void setDebugWireframe(boolean debugWireframe) {
        this.debugWireframe = debugWireframe;
    }

    public long getWireframeDurationTicks() {
        return wireframeDurationTicks;
    }

    public void setWireframeDurationTicks(long wireframeDurationTicks) {
        this.wireframeDurationTicks = wireframeDurationTicks;
    }

    public long getTransferPeriodTicks() {
        return transferPeriodTicks > 0 ? transferPeriodTicks : 2L;
    }

    public void setTransferPeriodTicks(long transferPeriodTicks) {
        this.transferPeriodTicks = transferPeriodTicks > 0 ? transferPeriodTicks : 2L;
    }

    public Map<String, PortalEntry> getPortals() {
        if (portals == null) {
            portals = new HashMap<>();
        }
        return portals;
    }

    public void setPortals(Map<String, PortalEntry> portals) {
        this.portals = portals != null ? portals : new HashMap<>();
    }

    public Map<String, List<String>> getPlayers() {
        if (players == null) {
            players = new HashMap<>();
        }
        return players;
    }

    public void setPlayers(Map<String, List<String>> players) {
        this.players = players != null ? players : new HashMap<>();
    }

    public record PortalEntry(
            String world,
            String world2,
            int x1, int y1, int z1,
            int x2, int y2, int z2,
            Boolean enabled,
            Boolean bidirectional,
            Boolean transferItems,
            Boolean transferRedstone,
            String filterMode,
            List<String> itemFilter,
            Long transferredItems
    ) {
        public static PortalEntry fromPortal(Portal portal) {
            List<String> filterNames = portal.itemFilter().stream()
                    .map(Material::name)
                    .sorted()
                    .toList();
            return new PortalEntry(
                    portal.world1(),
                    portal.world2(),
                    portal.pos1().x(), portal.pos1().y(), portal.pos1().z(),
                    portal.pos2().x(), portal.pos2().y(), portal.pos2().z(),
                    portal.enabled(),
                    portal.bidirectional(),
                    portal.transferItems(),
                    portal.transferRedstone(),
                    portal.filterMode().name(),
                    filterNames,
                    portal.transferredItems()
            );
        }

        public String world2OrDefault() {
            return (world2 == null || world2.isBlank()) ? world : world2;
        }

        public FilterMode filterModeOrDefault() {
            if (filterMode == null) {
                return FilterMode.WHITELIST;
            }
            try {
                return FilterMode.valueOf(filterMode);
            } catch (IllegalArgumentException e) {
                return FilterMode.WHITELIST;
            }
        }

        public long transferredItemsOrDefault() {
            return transferredItems != null ? Math.max(0L, transferredItems) : 0L;
        }

        public BlockPos toPos1() {
            return new BlockPos(x1, y1, z1);
        }

        public BlockPos toPos2() {
            return new BlockPos(x2, y2, z2);
        }

        public boolean isEnabledOrDefault() {
            return enabled == null || enabled;
        }

        public boolean isBidirectionalOrDefault() {
            return bidirectional != null && bidirectional;
        }

        public boolean isTransferItemsOrDefault() {
            return transferItems == null || transferItems;
        }

        public boolean isTransferRedstoneOrDefault() {
            return transferRedstone == null || transferRedstone;
        }

        public Set<Material> toItemFilterSet() {
            if (itemFilter == null || itemFilter.isEmpty()) {
                return Set.of();
            }
            Set<Material> result = new HashSet<>();
            for (String raw : itemFilter) {
                if (raw == null) {
                    continue;
                }
                Material mat = Material.matchMaterial(raw);
                if (mat != null) {
                    result.add(mat);
                }
            }
            return Set.copyOf(result);
        }
    }
}
