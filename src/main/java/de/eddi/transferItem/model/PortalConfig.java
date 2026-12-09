package de.eddi.transferItem.model;

import org.bukkit.Material;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Serializable configuration and portal persistence model.
 * Preserves backwards-compatible field names for existing data.json files.
 */
public class PortalConfig {

    private boolean debugWireframe = true;
    private long wireframeDurationTicks = 100L;
    private long transferPeriodTicks = 2L;
    private int maxTemporaryLoadedChunks = PluginConstants.DEFAULT_MAX_TEMP_LOADED_CHUNKS;
    private int maxItemsPerCycleCap = PluginConstants.DEFAULT_MAX_ITEMS_PER_CYCLE_CAP;
    private Map<String, PortalEntry> portals = new HashMap<>();
    private Map<String, List<String>> players = new HashMap<>();
    private Map<String, FilterPresetEntry> filterPresets = new HashMap<>();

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

    public int getMaxTemporaryLoadedChunks() {
        return maxTemporaryLoadedChunks > 0 ? maxTemporaryLoadedChunks : PluginConstants.DEFAULT_MAX_TEMP_LOADED_CHUNKS;
    }

    public void setMaxTemporaryLoadedChunks(int maxTemporaryLoadedChunks) {
        this.maxTemporaryLoadedChunks = Math.max(1, maxTemporaryLoadedChunks);
    }

    public int getMaxItemsPerCycleCap() {
        return Math.max(0, maxItemsPerCycleCap);
    }

    public void setMaxItemsPerCycleCap(int maxItemsPerCycleCap) {
        this.maxItemsPerCycleCap = Math.max(0, maxItemsPerCycleCap);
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

    public Map<String, FilterPresetEntry> getFilterPresets() {
        if (filterPresets == null) {
            filterPresets = new HashMap<>();
        }
        return filterPresets;
    }

    public void setFilterPresets(Map<String, FilterPresetEntry> filterPresets) {
        this.filterPresets = filterPresets != null ? filterPresets : new HashMap<>();
    }

    public record TargetEntry(
            String world,
            int x,
            int y,
            int z,
            Integer weight,
            Integer targetSlot,
            FilterMode filterMode,
            Set<org.bukkit.Material> filterMaterials,
            Integer sourceSlot,
            Integer routeToIndex,
            String label
    ) {
        public PortalTarget toPortalTarget() {
            return new PortalTarget(
                    world,
                    new BlockPos(x, y, z),
                    weight != null ? Math.max(1, weight) : 1,
                    targetSlot,
                    filterMode,
                    filterMaterials,
                    sourceSlot,
                    routeToIndex,
                    label
            );
        }

        public static TargetEntry fromPortalTarget(PortalTarget target) {
            return new TargetEntry(
                    target.world(),
                    target.pos().x(),
                    target.pos().y(),
                    target.pos().z(),
                    target.weight(),
                    target.targetSlot(),
                    target.filterMode(),
                    target.filterMaterials().isEmpty() ? null : target.filterMaterials(),
                    target.sourceSlot(),
                    target.routeToIndex(),
                    target.label()
            );
        }
    }

    public record FilterPresetEntry(
            String filterMode,
            List<String> itemFilter,
            List<String> tagFilters,
            Boolean matchNbt,
            List<String> nbtFilters
    ) {
        public FilterPresetEntry(String filterMode, List<String> itemFilter, List<String> tagFilters, Boolean matchNbt) {
            this(filterMode, itemFilter, tagFilters, matchNbt, List.of());
        }

        public FilterPreset toFilterPreset(String name) {
            FilterMode mode = FilterMode.WHITELIST;
            if (filterMode != null) {
                try {
                    mode = FilterMode.valueOf(filterMode);
                } catch (IllegalArgumentException ignored) {
                }
            }
            Set<Material> mats = new HashSet<>();
            if (itemFilter != null) {
                for (String raw : itemFilter) {
                    Material m = raw != null ? Material.matchMaterial(raw) : null;
                    if (m != null) mats.add(m);
                }
            }
            Set<String> tags = tagFilters != null ? Set.copyOf(tagFilters) : Set.of();
            Set<String> nbt = nbtFilters != null ? Set.copyOf(nbtFilters) : Set.of();
            return new FilterPreset(name, mode, mats, tags, nbt, matchNbt != null && matchNbt);
        }

        public static FilterPresetEntry fromFilterPreset(FilterPreset preset) {
            return new FilterPresetEntry(
                    preset.filterMode().name(),
                    preset.itemFilter().stream().map(Material::name).sorted().toList(),
                    preset.tagFilters().stream().sorted().toList(),
                    preset.matchNbt(),
                    preset.nbtFilters().stream().sorted().toList()
            );
        }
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
            Long transferredItems,
            List<String> tagFilters,
            Boolean matchNbt,
            Integer minTransferAmount,
            Integer keepInSource,
            List<TargetEntry> extraTargets,
            String routingMode,
            Boolean transferMinecarts,
            Boolean transferXpOrbs,
            String channel,
            String gateWorld,
            Integer gateX, Integer gateY, Integer gateZ,
            List<String> nbtFilters,
            String overflowMode,
            Integer maxItemsPerCycle,
            List<String> trustedPlayers,
            String durabilityFilter,
            Boolean requireEnchanted,
            String nameLoreRegex
    ) {
        public static PortalEntry fromPortal(Portal portal) {
            List<String> filterNames = portal.itemFilter().stream()
                    .map(Material::name)
                    .sorted()
                    .toList();
            List<String> tagNames = portal.tagFilters().stream()
                    .sorted()
                    .toList();
            List<TargetEntry> extra = portal.extraTargets().stream()
                    .map(TargetEntry::fromPortalTarget)
                    .toList();
            List<String> nbtNames = portal.nbtFilters().stream()
                    .sorted()
                    .toList();
            List<String> trusted = portal.trustedPlayers().stream()
                    .map(UUID::toString)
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
                    portal.transferredItems(),
                    tagNames,
                    portal.matchNbt(),
                    portal.minTransferAmount(),
                    portal.keepInSource(),
                    extra,
                    portal.routingMode().name(),
                    portal.transferMinecarts(),
                    portal.transferXpOrbs(),
                    portal.channel(),
                    portal.gateWorld(),
                    portal.gatePos() != null ? portal.gatePos().x() : null,
                    portal.gatePos() != null ? portal.gatePos().y() : null,
                    portal.gatePos() != null ? portal.gatePos().z() : null,
                    nbtNames,
                    portal.overflowMode().name(),
                    portal.maxItemsPerCycle(),
                    trusted,
                    portal.durabilityFilter().name(),
                    portal.requireEnchanted(),
                    portal.nameLoreRegex()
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

        public Set<String> toTagFilterSet() {
            return tagFilters == null || tagFilters.isEmpty() ? Set.of() : Set.copyOf(tagFilters);
        }

        public boolean isMatchNbtOrDefault() {
            return matchNbt != null && matchNbt;
        }

        public int minTransferAmountOrDefault() {
            return minTransferAmount != null ? Math.max(1, minTransferAmount) : 1;
        }

        public int keepInSourceOrDefault() {
            return keepInSource != null ? Math.max(0, keepInSource) : 0;
        }

        public List<PortalTarget> toExtraTargetsList() {
            if (extraTargets == null || extraTargets.isEmpty()) {
                return List.of();
            }
            return extraTargets.stream()
                    .filter(t -> t != null && t.world() != null)
                    .map(TargetEntry::toPortalTarget)
                    .toList();
        }

        public RoutingMode routingModeOrDefault() {
            return RoutingMode.fromString(routingMode);
        }

        public boolean isTransferMinecartsOrDefault() {
            return transferMinecarts != null && transferMinecarts;
        }

        public boolean isTransferXpOrbsOrDefault() {
            return transferXpOrbs != null && transferXpOrbs;
        }

        public BlockPos toGatePos() {
            if (gateWorld == null || gateX == null || gateY == null || gateZ == null) {
                return null;
            }
            return new BlockPos(gateX, gateY, gateZ);
        }

        public Set<String> toNbtFilterSet() {
            return nbtFilters == null || nbtFilters.isEmpty() ? Set.of() : Set.copyOf(nbtFilters);
        }

        public OverflowMode overflowModeOrDefault() {
            return OverflowMode.fromString(overflowMode);
        }

        public int maxItemsPerCycleOrDefault() {
            return maxItemsPerCycle != null ? Math.max(0, maxItemsPerCycle) : 0;
        }

        public Set<UUID> toTrustedPlayersSet() {
            if (trustedPlayers == null || trustedPlayers.isEmpty()) {
                return Set.of();
            }
            Set<UUID> result = new HashSet<>();
            for (String raw : trustedPlayers) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                try {
                    result.add(UUID.fromString(raw));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return Set.copyOf(result);
        }

        public DurabilityFilter durabilityFilterOrDefault() {
            return DurabilityFilter.fromString(durabilityFilter);
        }

        public boolean isRequireEnchantedOrDefault() {
            return requireEnchanted != null && requireEnchanted;
        }
    }
}
