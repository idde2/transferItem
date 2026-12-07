package de.eddi.transferItem.model;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Domain representation of a player-owned portal region.
 */
public record Portal(
        String name,
        UUID owner,
        String world1,
        String world2,
        BlockPos pos1,
        BlockPos pos2,
        boolean enabled,
        boolean bidirectional,
        boolean transferItems,
        boolean transferRedstone,
        FilterMode filterMode,
        Set<Material> itemFilter,
        long transferredItems,
        // #2 Extended Item Filters
        Set<String> tagFilters,
        boolean matchNbt,
        int minTransferAmount,
        int keepInSource,
        // #1 1-to-N Routing
        List<PortalTarget> extraTargets,
        RoutingMode routingMode,
        // #6 Entity Transfer
        boolean transferMinecarts,
        boolean transferXpOrbs,
        // #9 Portal Groups / Channels
        String channel,
        // Redstone Gate
        String gateWorld,
        BlockPos gatePos,
        // Exact NBT / Component Filter items (Base64 ItemStack bytes)
        Set<String> nbtFilters
) {
    private static final Map<String, ItemStack> NBT_ITEM_CACHE = new ConcurrentHashMap<>();

    public Portal {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(world1, "world1 must not be null");
        world2 = (world2 == null || world2.isBlank()) ? world1 : world2;
        Objects.requireNonNull(pos1, "pos1 must not be null");
        Objects.requireNonNull(pos2, "pos2 must not be null");
        filterMode = filterMode == null ? FilterMode.WHITELIST : filterMode;
        itemFilter = itemFilter == null ? Set.of() : Set.copyOf(itemFilter);
        transferredItems = Math.max(0L, transferredItems);
        tagFilters = tagFilters == null ? Set.of() : Set.copyOf(tagFilters);
        minTransferAmount = Math.max(1, minTransferAmount);
        keepInSource = Math.max(0, keepInSource);
        extraTargets = extraTargets == null ? List.of() : List.copyOf(extraTargets);
        routingMode = routingMode == null ? RoutingMode.SINGLE : routingMode;
        channel = (channel == null || channel.isBlank()) ? null : channel.trim();
        nbtFilters = nbtFilters == null ? Set.of() : Set.copyOf(nbtFilters);
    }

    public Portal(String name, UUID owner, String world, BlockPos pos1, BlockPos pos2) {
        this(
                name, owner, world, world, pos1, pos2,
                true, false, true, true,
                FilterMode.WHITELIST, Set.of(), 0L,
                Set.of(), false, 1, 0,
                List.of(), RoutingMode.SINGLE,
                false, false,
                null,
                null, null,
                Set.of()
        );
    }

    public Portal(
            String name, UUID owner, String world1, String world2, BlockPos pos1, BlockPos pos2,
            boolean enabled, boolean bidirectional, boolean transferItems, boolean transferRedstone,
            FilterMode filterMode, Set<Material> itemFilter, long transferredItems,
            Set<String> tagFilters, boolean matchNbt, int minTransferAmount, int keepInSource,
            List<PortalTarget> extraTargets, RoutingMode routingMode,
            boolean transferMinecarts, boolean transferXpOrbs, String channel
    ) {
        this(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone,
                filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource,
                extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, null, null, Set.of());
    }

    public Portal(
            String name, UUID owner, String world1, String world2, BlockPos pos1, BlockPos pos2,
            boolean enabled, boolean bidirectional, boolean transferItems, boolean transferRedstone,
            FilterMode filterMode, Set<Material> itemFilter, long transferredItems,
            Set<String> tagFilters, boolean matchNbt, int minTransferAmount, int keepInSource,
            List<PortalTarget> extraTargets, RoutingMode routingMode,
            boolean transferMinecarts, boolean transferXpOrbs, String channel,
            String gateWorld, BlockPos gatePos
    ) {
        this(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone,
                filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource,
                extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, Set.of());
    }

    public List<PortalTarget> allTargets() {
        if (extraTargets.isEmpty()) {
            return List.of(new PortalTarget(world2, pos2));
        }
        List<PortalTarget> targets = new ArrayList<>(1 + extraTargets.size());
        targets.add(new PortalTarget(world2, pos2));
        targets.addAll(extraTargets);
        return targets;
    }

    public BlockPos min() {
        return new BlockPos(
                Math.min(pos1.x(), pos2.x()),
                Math.min(pos1.y(), pos2.y()),
                Math.min(pos1.z(), pos2.z())
        );
    }

    public BlockPos max() {
        return new BlockPos(
                Math.max(pos1.x(), pos2.x()),
                Math.max(pos1.y(), pos2.y()),
                Math.max(pos1.z(), pos2.z())
        );
    }

    public int width() {
        return Math.abs(pos2.x() - pos1.x()) + 1;
    }

    public int height() {
        return Math.abs(pos2.y() - pos1.y()) + 1;
    }

    public int depth() {
        return Math.abs(pos2.z() - pos1.z()) + 1;
    }

    public boolean isSingleBlock() {
        return world1.equals(world2) && pos1.equals(pos2) && extraTargets.isEmpty();
    }

    public boolean isCrossWorld() {
        if (!world1.equals(world2)) {
            return true;
        }
        return extraTargets.stream().anyMatch(t -> !t.world().equals(world1));
    }

    public boolean isOwnedBy(UUID playerId) {
        return owner != null && owner.equals(playerId);
    }

    public boolean hasAccess(UUID actor, boolean isAdmin) {
        return isAdmin || isOwnedBy(actor);
    }

    public boolean allowsItem(Material material) {
        if (itemFilter.isEmpty() && tagFilters.isEmpty() && nbtFilters.isEmpty()) {
            return true;
        }
        boolean matches = itemFilter.contains(material) || matchesAnyTag(material) || matchesNbtByType(material);
        return switch (filterMode) {
            case WHITELIST -> matches;
            case BLACKLIST -> !matches;
        };
    }

    public boolean allowsItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (itemFilter.isEmpty() && tagFilters.isEmpty() && nbtFilters.isEmpty()) {
            return true;
        }
        boolean matches;
        if (matchNbt) {
            matches = matchesExactNbt(stack)
                    || (!stack.hasItemMeta() && (itemFilter.contains(stack.getType()) || matchesAnyTag(stack.getType())));
        } else {
            matches = itemFilter.contains(stack.getType())
                    || matchesAnyTag(stack.getType())
                    || matchesNbtByType(stack.getType());
        }
        return switch (filterMode) {
            case WHITELIST -> matches;
            case BLACKLIST -> !matches;
        };
    }

    private boolean matchesExactNbt(ItemStack stack) {
        if (nbtFilters.isEmpty()) {
            return false;
        }
        for (String encoded : nbtFilters) {
            ItemStack ref = decodeItemStackTemplate(encoded);
            if (ref != null && ref.isSimilar(stack)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesNbtByType(Material material) {
        if (nbtFilters.isEmpty()) {
            return false;
        }
        for (String encoded : nbtFilters) {
            ItemStack ref = decodeItemStackTemplate(encoded);
            if (ref != null && ref.getType() == material) {
                return true;
            }
        }
        return false;
    }

    public static String encodeItemStack(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return null;
        }
        ItemStack normalized = stack.clone();
        normalized.setAmount(1);
        byte[] bytes = normalized.serializeAsBytes();
        String encoded = Base64.getEncoder().encodeToString(bytes);
        NBT_ITEM_CACHE.putIfAbsent(encoded, normalized);
        return encoded;
    }

    public static ItemStack decodeItemStack(String encoded) {
        ItemStack template = decodeItemStackTemplate(encoded);
        return template != null ? template.clone() : null;
    }

    private static ItemStack decodeItemStackTemplate(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        return NBT_ITEM_CACHE.computeIfAbsent(encoded, key -> {
            try {
                byte[] bytes = Base64.getDecoder().decode(key);
                return ItemStack.deserializeBytes(bytes);
            } catch (Exception e) {
                return null;
            }
        });
    }

    private boolean matchesAnyTag(Material material) {
        for (String rawTag : tagFilters) {
            String normalized = rawTag.startsWith("#") ? rawTag.substring(1) : rawTag;
            NamespacedKey key = NamespacedKey.fromString(normalized);
            if (key == null) {
                continue;
            }
            Tag<Material> tag = Bukkit.getTag(Tag.REGISTRY_ITEMS, key, Material.class);
            if (tag != null && tag.isTagged(material)) {
                return true;
            }
        }
        return false;
    }

    public Portal withName(String newName) {
        return new Portal(newName, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withPos1(String newWorld1, BlockPos newPos1) {
        return new Portal(name, owner, newWorld1, world2, newPos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withPos2(String newWorld2, BlockPos newPos2) {
        return new Portal(name, owner, world1, newWorld2, pos1, newPos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withBounds(String newWorld, BlockPos newPos1, BlockPos newPos2) {
        return new Portal(name, owner, newWorld, newWorld, newPos1, newPos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withEnabled(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, value, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withBidirectional(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, value, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withTransferItems(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, value, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withTransferRedstone(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, value, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withFilterMode(FilterMode mode) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, mode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withItemFilter(Set<Material> filter) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, filter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withTransferredItems(long count) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, count, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withTagFilters(Set<String> tags) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tags, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withMatchNbt(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, value, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withMinTransferAmount(int value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, value, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withKeepInSource(int value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, value, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withExtraTargets(List<PortalTarget> targets) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, targets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withRoutingMode(RoutingMode mode) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, mode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withTransferMinecarts(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, value, transferXpOrbs, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withTransferXpOrbs(boolean value) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, value, channel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withChannel(String newChannel) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, newChannel, gateWorld, gatePos, nbtFilters);
    }

    public Portal withGate(String newGateWorld, BlockPos newGatePos) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, newGateWorld, newGatePos, nbtFilters);
    }

    public Portal withNbtFilters(Set<String> newNbtFilters) {
        return new Portal(name, owner, world1, world2, pos1, pos2, enabled, bidirectional, transferItems, transferRedstone, filterMode, itemFilter, transferredItems, tagFilters, matchNbt, minTransferAmount, keepInSource, extraTargets, routingMode, transferMinecarts, transferXpOrbs, channel, gateWorld, gatePos, newNbtFilters);
    }
}
