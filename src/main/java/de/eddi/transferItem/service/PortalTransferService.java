package de.eddi.transferItem.service;

import de.eddi.transferItem.event.PortalTransferItemEvent;
import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.OverflowMode;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.PortalTarget;
import de.eddi.transferItem.model.RoutingMode;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.AnaloguePowerable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.block.data.Powerable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Periodically transfers dropped items, container items, and redstone signals
 * between portal endpoints.
 * Target chunks are force-loaded on demand when an item arrives and unloaded
 * after 16 seconds of inactivity.
 */
public class PortalTransferService implements Listener {

    private static final long CHUNK_KEEP_ALIVE_MS = 16_000L;
    private static final long ITEM_COOLDOWN_MS = 1_500L;
    private static final long IDLE_SLEEP_MS = 500L;
    private static final long STATS_FLUSH_INTERVAL_MS = 30_000L;
    private static final BlockFace[] ADJACENT_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private final Plugin plugin;
    private final PortalService portalService;
    private final RegionProtectionService regionProtectionService;
    private final NamespacedKey itemCooldownKey;
    private final Map<String, Map<BlockKey, Integer>> activeRedstoneTargets = new HashMap<>();
    private final Map<String, RedstoneDirection> activeRedstoneDirection = new HashMap<>();
    private final Map<BlockKey, Integer> forcedRedstoneBlocks = new HashMap<>();
    private final java.util.Set<BlockKey> virtualRedstoneBlocks = new java.util.HashSet<>();
    private final Map<ChunkKey, Long> temporaryLoadedChunks = new HashMap<>();
    private final Map<String, Integer> roundRobinIndex = new HashMap<>();
    private final Map<String, Long> portalSleepUntil = new HashMap<>();
    private long lastTickDurationNanos = 0L;
    private long totalChunkLoads = 0L;
    private long lastStatsFlushMs = System.currentTimeMillis();
    private BukkitTask transferTask;

    public PortalTransferService(Plugin plugin, PortalService portalService) {
        this(plugin, portalService, new RegionProtectionService());
    }

    public PortalTransferService(Plugin plugin, PortalService portalService, RegionProtectionService regionProtectionService) {
        this.plugin = plugin;
        this.portalService = portalService;
        this.regionProtectionService = regionProtectionService;
        this.itemCooldownKey = new NamespacedKey(plugin, "portal_transfer_ts");
    }

    public void restart() {
        if (transferTask != null) {
            transferTask.cancel();
            transferTask = null;
        }
        start();
    }

    public void start() {
        if (transferTask != null) {
            return;
        }
        long period = portalService.getTransferPeriodTicks();
        transferTask = new BukkitRunnable() {
            @Override
            public void run() {
                tickAllPortals();
                cleanupExpiredChunks();
            }
        }.runTaskTimer(plugin, period, period);
    }

    public void shutdown() {
        if (transferTask != null) {
            transferTask.cancel();
            transferTask = null;
        }
        for (ChunkKey key : temporaryLoadedChunks.keySet()) {
            World world = Bukkit.getWorld(key.worldName());
            if (world != null) {
                world.setChunkForceLoaded(key.chunkX(), key.chunkZ(), false);
            }
        }
        for (String portalName : new ArrayList<>(activeRedstoneTargets.keySet())) {
            clearPortalRedstone(portalName);
        }
        temporaryLoadedChunks.clear();
        activeRedstoneTargets.clear();
        activeRedstoneDirection.clear();
        forcedRedstoneBlocks.clear();
        virtualRedstoneBlocks.clear();
        roundRobinIndex.clear();
        portalSleepUntil.clear();
    }

    public long getLastTickDurationNanos() {
        return lastTickDurationNanos;
    }

    public long getTotalChunkLoads() {
        return totalChunkLoads;
    }

    public int getTemporaryLoadedChunkCount() {
        return temporaryLoadedChunks.size();
    }

    public int getSleepingPortalCount() {
        long now = System.currentTimeMillis();
        return (int) portalSleepUntil.values().stream().filter(until -> until > now).count();
    }

    @EventHandler
    public void onItemSpawn(ItemSpawnEvent event) {
        if (!portalSleepUntil.isEmpty()) {
            wakePortalsNear(event.getLocation());
        }
    }

    @EventHandler
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (!portalSleepUntil.isEmpty() && event.getDestination().getLocation() != null) {
            wakePortalsNear(event.getDestination().getLocation());
        }
    }

    private void wakePortalsNear(Location loc) {
        if (loc.getWorld() == null)
            return;
        String worldName = loc.getWorld().getName();
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();
        for (Portal portal : portalService.getPortalsInChunk(worldName, x >> 4, z >> 4)) {
            if ((portal.world1().equals(worldName) && portal.pos1().x() == x && portal.pos1().y() == y
                    && portal.pos1().z() == z)
                    || (portal.bidirectional() && portal.world2().equals(worldName) && portal.pos2().x() == x
                            && portal.pos2().y() == y && portal.pos2().z() == z)) {
                portalSleepUntil.remove(portal.name());
            }
        }
    }

    @EventHandler
    public void onBlockRedstone(BlockRedstoneEvent event) {
        if (forcedRedstoneBlocks.isEmpty()) {
            return;
        }
        Block block = event.getBlock();
        BlockKey key = new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        Integer forcedPower = forcedRedstoneBlocks.get(key);
        if (forcedPower != null && forcedPower > 0) {
            event.setNewCurrent(forcedPower);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (virtualRedstoneBlocks.isEmpty()) {
            return;
        }
        Block block = event.getBlock();
        BlockKey key = new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        if (virtualRedstoneBlocks.contains(key)) {
            event.setCancelled(true);
            event.setDropItems(false);
        }
    }

    private void tickAllPortals() {
        long startNanos = System.nanoTime();
        long now = System.currentTimeMillis();
        Set<String> existingPortals = new HashSet<>();
        for (Portal portal : portalService.getAllPortals()) {
            existingPortals.add(portal.name());
            if (!portal.enabled() || portal.isSingleBlock()) {
                clearPortalRedstone(portal.name());
                continue;
            }
            if (portal.gateWorld() != null && portal.gatePos() != null) {
                World gateWorld = Bukkit.getWorld(portal.gateWorld());
                if (gateWorld != null && isChunkLoaded(gateWorld, portal.gatePos())) {
                    Block gateBlock = gateWorld.getBlockAt(portal.gatePos().x(), portal.gatePos().y(),
                            portal.gatePos().z());
                    if (readRedstonePower(gateBlock) <= 0
                            && !gateBlock.isBlockPowered()
                            && !gateBlock.isBlockIndirectlyPowered()) {
                        clearPortalRedstone(portal.name());
                        continue;
                    }
                }
            }
            World world1 = Bukkit.getWorld(portal.world1());
            World world2 = Bukkit.getWorld(portal.world2());
            if (world1 == null || world2 == null) {
                continue;
            }

            BlockPos pos1 = portal.pos1();
            BlockPos pos2 = portal.pos2();

            if (!portal.transferRedstone()) {
                clearPortalRedstone(portal.name());
            } else {
                tickPortalRedstone(portal, world1, pos1, world2, pos2);
            }

            Long sleepUntil = portalSleepUntil.get(portal.name());
            if (sleepUntil != null && now < sleepUntil) {
                continue;
            }

            boolean didWork = false;
            if (portal.transferItems()) {
                boolean hasCustomRoutes = portal.extraTargets().stream().anyMatch(t -> t.routeToIndex() != null);
                if (!hasCustomRoutes) {
                    didWork |= transferDirectionItemsMultiTarget(portal, world1, pos1);
                    if (portal.bidirectional()) {
                        didWork |= transferDirectionItems(portal, world2, pos2, world1, new PortalTarget(world1.getName(), pos1));
                    }
                }
                didWork |= transferTargetRoutes(portal);
            }
            if (portal.transferMinecarts() || portal.transferXpOrbs()) {
                didWork |= transferEntities(portal, world1, pos1, world2, pos2);
                if (portal.bidirectional()) {
                    didWork |= transferEntities(portal, world2, pos2, world1, pos1);
                }
            }

            if (!didWork) {
                portalSleepUntil.put(portal.name(), now + IDLE_SLEEP_MS);
            } else {
                portalSleepUntil.remove(portal.name());
            }
        }
        for (String tracked : new ArrayList<>(activeRedstoneTargets.keySet())) {
            if (!existingPortals.contains(tracked)) {
                clearPortalRedstone(tracked);
            }
        }
        lastTickDurationNanos = System.nanoTime() - startNanos;
        if (now - lastStatsFlushMs >= STATS_FLUSH_INTERVAL_MS) {
            lastStatsFlushMs = now;
            portalService.flushIfDirty();
        }
    }

    private boolean transferDirectionItemsMultiTarget(Portal portal, World sourceWorld, BlockPos source) {
        if (!isChunkLoaded(sourceWorld, source)) {
            return false;
        }
        Block sourceBlock = sourceWorld.getBlockAt(source.x(), source.y(), source.z());
        boolean hasDroppedItem = hasMatchingDroppedItem(sourceWorld, portal, source);
        boolean hasContainerItem = hasMatchingContainerItem(portal, sourceBlock);
        if (!hasDroppedItem && !hasContainerItem) {
            return false;
        }

        java.util.List<PortalTarget> targets = portal.allTargets();
        if (targets.size() == 1 || portal.routingMode() == RoutingMode.SINGLE) {
            PortalTarget t = targets.get(0);
            World tw = Bukkit.getWorld(t.world());
            return tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t);
        }

        if (portal.routingMode() == RoutingMode.ROUND_ROBIN) {
            int startIdx = roundRobinIndex.getOrDefault(portal.name(), 0) % targets.size();
            for (int i = 0; i < targets.size(); i++) {
                int idx = (startIdx + i) % targets.size();
                PortalTarget t = targets.get(idx);
                World tw = Bukkit.getWorld(t.world());
                if (tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t)) {
                    roundRobinIndex.put(portal.name(), (idx + 1) % targets.size());
                    return true;
                }
            }
            return false;
        }

        if (portal.routingMode() == RoutingMode.WEIGHTED_ROUND_ROBIN) {
            java.util.List<PortalTarget> weighted = new java.util.ArrayList<>();
            for (PortalTarget t : targets) {
                for (int w = 0; w < t.weight(); w++) {
                    weighted.add(t);
                }
            }
            int startIdx = roundRobinIndex.getOrDefault(portal.name(), 0) % weighted.size();
            for (int i = 0; i < weighted.size(); i++) {
                int idx = (startIdx + i) % weighted.size();
                PortalTarget t = weighted.get(idx);
                World tw = Bukkit.getWorld(t.world());
                if (tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t)) {
                    roundRobinIndex.put(portal.name(), (idx + 1) % weighted.size());
                    return true;
                }
            }
            return false;
        }

        // PRIORITY_OVERFLOW: try targets in order
        for (PortalTarget t : targets) {
            World tw = Bukkit.getWorld(t.world());
            if (tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t)) {
                return true;
            }
        }
        return false;
    }

    private boolean transferTargetRoutes(Portal portal) {
        boolean didWork = false;
        java.util.List<PortalTarget> extras = portal.extraTargets();
        for (PortalTarget srcTarget : extras) {
            Integer routeIdx = srcTarget.routeToIndex();
            if (routeIdx == null) {
                continue;
            }
            PortalTarget destTarget;
            if (routeIdx == -1) {
                destTarget = new PortalTarget(portal.world1(), portal.pos1());
            } else if (routeIdx == 0) {
                destTarget = new PortalTarget(portal.world2(), portal.pos2());
            } else {
                int listIdx = routeIdx - 1;
                if (listIdx < 0 || listIdx >= extras.size()) {
                    continue;
                }
                destTarget = extras.get(listIdx);
            }
            World srcWorld = Bukkit.getWorld(srcTarget.world());
            World destWorld = Bukkit.getWorld(destTarget.world());
            if (srcWorld != null && destWorld != null) {
                didWork |= transferDirectionItems(portal, srcWorld, srcTarget.pos(), destWorld, destTarget, srcTarget.sourceSlot());
            }
        }
        return didWork;
    }

    private boolean transferDirectionItems(Portal portal, World sourceWorld, BlockPos source, World targetWorld,
            PortalTarget portalTarget) {
        return transferDirectionItems(portal, sourceWorld, source, targetWorld, portalTarget, null);
    }

    private boolean transferDirectionItems(Portal portal, World sourceWorld, BlockPos source, World targetWorld,
            PortalTarget portalTarget, Integer explicitSourceSlot) {
        BlockPos target = portalTarget.pos();
        if (!isChunkLoaded(sourceWorld, source)) {
            return false;
        }
        Location sourceLoc = new Location(sourceWorld, source.x(), source.y(), source.z());
        Location targetLoc = new Location(targetWorld, target.x(), target.y(), target.z());
        if (!regionProtectionService.canAccess(portal.owner(), sourceLoc)
                || !regionProtectionService.canAccess(portal.owner(), targetLoc)) {
            return false;
        }

        Block sourceBlock = sourceWorld.getBlockAt(source.x(), source.y(), source.z());
        boolean hasDroppedItem = hasMatchingDroppedItem(sourceWorld, portal, source);
        boolean hasContainerItem = hasMatchingContainerItem(portal, sourceBlock);

        if (!hasDroppedItem && !hasContainerItem) {
            return false;
        }

        ensureChunkLoadedTemporarily(targetWorld, target);
        if (!isChunkLoaded(targetWorld, target)) {
            return false;
        }
        Block targetBlock = targetWorld.getBlockAt(target.x(), target.y(), target.z());

        int cycleLimit = resolveEffectiveCycleLimit(portal);
        long transferred = 0;
        if (hasDroppedItem) {
            transferred += transferDroppedItems(sourceWorld, targetWorld, portal, source, portalTarget, targetBlock, cycleLimit);
        }
        if (hasContainerItem && (cycleLimit == 0 || transferred < cycleLimit)) {
            int remainingLimit = cycleLimit == 0 ? 0 : (int) Math.max(0, cycleLimit - transferred);
            transferred += transferContainerItems(portal, sourceWorld, source, targetWorld, portalTarget, sourceBlock, targetBlock, remainingLimit, explicitSourceSlot);
        }
        if (transferred > 0) {
            portalService.recordTransferredItems(portal.name(), transferred);
            return true;
        }
        return false;
    }

    private int resolveEffectiveCycleLimit(Portal portal) {
        int personal = portal.maxItemsPerCycle();
        int cap = portalService.getMaxItemsPerCycleCap();
        if (cap <= 0) {
            return personal;
        }
        if (personal <= 0) {
            return cap;
        }
        return Math.min(personal, cap);
    }

    private boolean hasMatchingDroppedItem(World world, Portal portal, BlockPos source) {
        BoundingBox box = new BoundingBox(
                source.x(), source.y(), source.z(),
                source.x() + 1.0, source.y() + 1.0, source.z() + 1.0);
        for (Entity entity : world.getNearbyEntities(box, e -> e instanceof Item)) {
            if (entity instanceof Item itemEntity && itemEntity.isValid()
                    && !isOnCooldown(itemEntity)
                    && portal.allowsItem(itemEntity.getItemStack())) {
                return true;
            }
        }
        return false;
    }

    private boolean hasMatchingContainerItem(Portal portal, Block sourceBlock) {
        if (!(sourceBlock.getState() instanceof Container sourceContainer)) {
            return false;
        }
        Inventory sourceInv = sourceContainer.getInventory();
        int[] slots = resolveReadableSlots(sourceInv);
        for (int slot : slots) {
            ItemStack stack = sourceInv.getItem(slot);
            if (stack == null || stack.getType().isAir() || !portal.allowsItem(stack)) {
                continue;
            }
            int totalForItem = countMatchingAmount(sourceInv, slots, stack, portal.matchNbt());
            int available = totalForItem - portal.keepInSource();
            if (available >= portal.minTransferAmount()) {
                return true;
            }
        }
        return false;
    }

    private void ensureChunkLoadedTemporarily(World world, BlockPos pos) {
        int chunkX = pos.x() >> 4;
        int chunkZ = pos.z() >> 4;
        ChunkKey key = new ChunkKey(world.getName(), chunkX, chunkZ);

        if (!world.isChunkLoaded(chunkX, chunkZ) || temporaryLoadedChunks.containsKey(key)) {
            if (!temporaryLoadedChunks.containsKey(key)
                    && temporaryLoadedChunks.size() >= portalService.getMaxTemporaryLoadedChunks()) {
                return;
            }
            if (!world.isChunkLoaded(chunkX, chunkZ)) {
                totalChunkLoads++;
            }
            world.setChunkForceLoaded(chunkX, chunkZ, true);
            temporaryLoadedChunks.put(key, System.currentTimeMillis() + CHUNK_KEEP_ALIVE_MS);
        }
    }

    private void cleanupExpiredChunks() {
        if (temporaryLoadedChunks.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<ChunkKey, Long>> it = temporaryLoadedChunks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ChunkKey, Long> entry = it.next();
            if (now >= entry.getValue()) {
                ChunkKey key = entry.getKey();
                World world = Bukkit.getWorld(key.worldName());
                if (world != null) {
                    world.setChunkForceLoaded(key.chunkX(), key.chunkZ(), false);
                }
                it.remove();
            }
        }
    }

    private long transferDroppedItems(World sourceWorld, World targetWorld, Portal portal, BlockPos source,
            PortalTarget portalTarget, Block targetBlock, int cycleLimit) {
        BlockPos target = portalTarget.pos();
        BoundingBox box = new BoundingBox(
                source.x(), source.y(), source.z(),
                source.x() + 1.0, source.y() + 1.0, source.z() + 1.0);

        long count = 0;
        for (Entity entity : sourceWorld.getNearbyEntities(box, e -> e instanceof Item)) {
            if (cycleLimit > 0 && count >= cycleLimit) {
                break;
            }
            if (!(entity instanceof Item itemEntity) || !itemEntity.isValid() || isOnCooldown(itemEntity)) {
                continue;
            }
            ItemStack stack = itemEntity.getItemStack();
            if (!portal.allowsItem(stack) || !portalTarget.matchesFilter(stack)) {
                continue;
            }

            int amount = stack.getAmount();
            boolean splitForRoundRobin = (portal.routingMode() == RoutingMode.ROUND_ROBIN
                    || portal.routingMode() == RoutingMode.WEIGHTED_ROUND_ROBIN)
                    && portal.allTargets().size() > 1
                    && amount > 1;
            int toSend = splitForRoundRobin ? 1 : amount;
            if (cycleLimit > 0) {
                toSend = (int) Math.min(toSend, cycleLimit - count);
            }
            if (toSend <= 0) {
                break;
            }
            ItemStack sendStack = stack.clone();
            sendStack.setAmount(toSend);

            if (!callTransferEvent(portal, sourceWorld, source, targetWorld, target, sendStack, toSend)) {
                continue;
            }

            if (targetBlock.getState() instanceof Container targetContainer) {
                Map<Integer, ItemStack> leftover = insertIntoContainer(targetContainer.getInventory(), sendStack, portalTarget.targetSlot());
                int sent = toSend - (leftover.isEmpty() ? 0 : leftover.values().iterator().next().getAmount());
                if (sent > 0) {
                    count += sent;
                    if (sent >= amount) {
                        itemEntity.remove();
                    } else {
                        stack.setAmount(amount - sent);
                        itemEntity.setItemStack(stack);
                    }
                } else if (portal.overflowMode() != OverflowMode.WAIT) {
                    handleOverflowDropped(targetWorld, target, itemEntity, stack, sendStack, toSend, amount, portal.overflowMode());
                    count += toSend;
                }
            } else {
                Location targetLoc = new Location(
                        targetWorld,
                        target.x() + 0.5,
                        target.y() + 0.5,
                        target.z() + 0.5);
                if (toSend >= amount) {
                    markCooldown(itemEntity);
                    itemEntity.teleport(targetLoc);
                    itemEntity.setVelocity(new Vector(0, 0, 0));
                } else {
                    stack.setAmount(amount - toSend);
                    itemEntity.setItemStack(stack);
                    Item dropped = targetWorld.dropItem(targetLoc, sendStack);
                    dropped.setVelocity(new Vector(0, 0, 0));
                    markCooldown(dropped);
                }
                count += toSend;
            }
        }
        return count;
    }

    private void handleOverflowDropped(World targetWorld, BlockPos target, Item itemEntity, ItemStack original,
            ItemStack sendStack, int toSend, int originalAmount, OverflowMode mode) {
        if (mode == OverflowMode.DROP) {
            Location dropLoc = new Location(targetWorld, target.x() + 0.5, target.y() + 1.0, target.z() + 0.5);
            Item dropped = targetWorld.dropItem(dropLoc, sendStack);
            dropped.setVelocity(new Vector(0, 0, 0));
            markCooldown(dropped);
        }
        if (toSend >= originalAmount) {
            itemEntity.remove();
        } else {
            original.setAmount(originalAmount - toSend);
            itemEntity.setItemStack(original);
        }
    }

    private long transferContainerItems(Portal portal, World sourceWorld, BlockPos source, World targetWorld,
            PortalTarget portalTarget, Block sourceBlock, Block targetBlock, int cycleLimit, Integer explicitSourceSlot) {
        BlockPos target = portalTarget.pos();
        if (!(sourceBlock.getState() instanceof Container sourceContainer)) {
            return 0;
        }
        if (!(targetBlock.getState() instanceof Container targetContainer)) {
            return 0;
        }

        Inventory sourceInv = sourceContainer.getInventory();
        Inventory targetInv = targetContainer.getInventory();
        int[] sourceSlots;
        if (explicitSourceSlot != null) {
            if (explicitSourceSlot < 0 || explicitSourceSlot >= sourceInv.getSize()) {
                return 0;
            }
            sourceSlots = new int[]{explicitSourceSlot};
        } else {
            sourceSlots = resolveReadableSlots(sourceInv);
        }
        long totalMoved = 0;

        for (int slot : sourceSlots) {
            if (cycleLimit > 0 && totalMoved >= cycleLimit) {
                break;
            }
            ItemStack stack = sourceInv.getItem(slot);
            if (stack == null || stack.getType().isAir() || !portal.allowsItem(stack) || !portalTarget.matchesFilter(stack)) {
                continue;
            }
            int totalForItem = countMatchingAmount(sourceInv, sourceSlots, stack, portal.matchNbt());
            int available = totalForItem - portal.keepInSource();
            if (available < portal.minTransferAmount()) {
                continue;
            }

            int batchSize = portal.minTransferAmount() > 1
                    ? Math.min(portal.minTransferAmount(), Math.min(available, stack.getMaxStackSize()))
                    : Math.min(available, cycleLimit > 0 ? (int) Math.min(stack.getMaxStackSize(), cycleLimit - totalMoved) : 1);
            if (cycleLimit > 0) {
                batchSize = (int) Math.min(batchSize, cycleLimit - totalMoved);
            }
            if (batchSize <= 0) {
                continue;
            }

            ItemStack sendStack = stack.clone();
            sendStack.setAmount(batchSize);

            if (!callTransferEvent(portal, sourceWorld, source, targetWorld, target, sendStack, batchSize)) {
                continue;
            }

            Map<Integer, ItemStack> leftover = insertIntoContainer(targetInv, sendStack, portalTarget.targetSlot());
            int leftoverAmount = leftover.isEmpty() ? 0 : leftover.values().iterator().next().getAmount();
            int moved = batchSize - leftoverAmount;
            if (moved > 0) {
                consumeMatchingAmount(sourceInv, sourceSlots, sendStack, moved, portal.matchNbt());
                totalMoved += moved;
                if (cycleLimit == 0) {
                    return totalMoved;
                }
            } else if (portal.overflowMode() != OverflowMode.WAIT) {
                consumeMatchingAmount(sourceInv, sourceSlots, sendStack, batchSize, portal.matchNbt());
                if (portal.overflowMode() == OverflowMode.DROP) {
                    Location dropLoc = new Location(targetWorld, target.x() + 0.5, target.y() + 1.0, target.z() + 0.5);
                    Item dropped = targetWorld.dropItem(dropLoc, sendStack);
                    dropped.setVelocity(new Vector(0, 0, 0));
                    markCooldown(dropped);
                }
                totalMoved += batchSize;
                if (cycleLimit == 0) {
                    return totalMoved;
                }
            }
        }
        return totalMoved;
    }

    private static boolean callTransferEvent(Portal portal, World sourceWorld, BlockPos source, World targetWorld,
            BlockPos target, ItemStack item, int amount) {
        if (Bukkit.getServer() == null) {
            return true;
        }
        PortalTransferItemEvent event = new PortalTransferItemEvent(portal, sourceWorld, source, targetWorld, target, item, amount);
        Bukkit.getPluginManager().callEvent(event);
        return !event.isCancelled();
    }

    private static int[] resolveReadableSlots(Inventory sourceInv) {
        if (sourceInv instanceof FurnaceInventory) {
            return new int[]{2}; // Output / Result slot only
        }
        if (sourceInv instanceof BrewerInventory) {
            return new int[]{0, 1, 2}; // Potion result slots only
        }
        int[] all = new int[sourceInv.getSize()];
        for (int i = 0; i < all.length; i++) {
            all[i] = i;
        }
        return all;
    }

    private static Map<Integer, ItemStack> insertIntoContainer(Inventory targetInv, ItemStack sendStack, Integer explicitSlot) {
        if (explicitSlot != null) {
            if (explicitSlot >= 0 && explicitSlot < targetInv.getSize()) {
                return insertIntoSingleSlot(targetInv, explicitSlot, sendStack);
            }
            return Map.of(0, sendStack);
        }
        if (targetInv instanceof FurnaceInventory furnaceInv) {
            int targetSlot = sendStack.getType().isFuel() ? 1 : 0; // 1 = Fuel, 0 = Smelting
            return insertIntoSingleSlot(furnaceInv, targetSlot, sendStack);
        }
        if (targetInv instanceof BrewerInventory brewerInv) {
            Material type = sendStack.getType();
            if (type == Material.BLAZE_POWDER) {
                return insertIntoSingleSlot(brewerInv, 4, sendStack); // Fuel slot
            }
            if (type == Material.POTION || type == Material.SPLASH_POTION || type == Material.LINGERING_POTION) {
                return insertIntoSlots(brewerInv, new int[]{0, 1, 2}, sendStack);
            }
            return insertIntoSingleSlot(brewerInv, 3, sendStack); // Ingredient slot
        }
        return targetInv.addItem(sendStack);
    }

    private static Map<Integer, ItemStack> insertIntoSingleSlot(Inventory inv, int slot, ItemStack sendStack) {
        return insertIntoSlots(inv, new int[]{slot}, sendStack);
    }

    private static Map<Integer, ItemStack> insertIntoSlots(Inventory inv, int[] slots, ItemStack sendStack) {
        int remaining = sendStack.getAmount();
        for (int slot : slots) {
            if (remaining <= 0) {
                break;
            }
            ItemStack existing = inv.getItem(slot);
            if (existing == null || existing.getType().isAir()) {
                int toPlace = Math.min(remaining, sendStack.getMaxStackSize());
                ItemStack placed = sendStack.clone();
                placed.setAmount(toPlace);
                inv.setItem(slot, placed);
                remaining -= toPlace;
            } else if (existing.isSimilar(sendStack)) {
                int space = existing.getMaxStackSize() - existing.getAmount();
                if (space > 0) {
                    int toAdd = Math.min(remaining, space);
                    existing.setAmount(existing.getAmount() + toAdd);
                    inv.setItem(slot, existing);
                    remaining -= toAdd;
                }
            }
        }
        if (remaining <= 0) {
            return Map.of();
        }
        ItemStack leftover = sendStack.clone();
        leftover.setAmount(remaining);
        return Map.of(0, leftover);
    }

    private static int countMatchingAmount(Inventory inv, ItemStack candidate, boolean exactNbt) {
        int total = 0;
        for (ItemStack item : inv.getContents()) {
            if (matchesCandidate(item, candidate, exactNbt)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private static int countMatchingAmount(Inventory inv, int[] slots, ItemStack candidate, boolean exactNbt) {
        int total = 0;
        for (int slot : slots) {
            ItemStack item = inv.getItem(slot);
            if (matchesCandidate(item, candidate, exactNbt)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private static void consumeMatchingAmount(Inventory inv, int[] slots, ItemStack candidate, int amountToRemove, boolean exactNbt) {
        int remaining = amountToRemove;
        for (int i = 0; i < slots.length && remaining > 0; i++) {
            int slot = slots[i];
            ItemStack item = inv.getItem(slot);
            if (!matchesCandidate(item, candidate, exactNbt)) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            if (take >= item.getAmount()) {
                inv.setItem(slot, null);
            } else {
                item.setAmount(item.getAmount() - take);
            }
            remaining -= take;
        }
    }

    private static boolean matchesCandidate(ItemStack item, ItemStack candidate, boolean exactNbt) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        return exactNbt ? candidate.isSimilar(item) : item.getType() == candidate.getType();
    }

    private void clearPortalRedstone(String portalName) {
        activeRedstoneDirection.remove(portalName);
        Map<BlockKey, Integer> targets = activeRedstoneTargets.remove(portalName);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        for (Map.Entry<BlockKey, Integer> entry : targets.entrySet()) {
            if (entry.getValue() == null || entry.getValue() <= 0) {
                continue;
            }
            BlockKey key = entry.getKey();
            World world = Bukkit.getWorld(key.worldName());
            if (world != null && world.isChunkLoaded(key.x() >> 4, key.z() >> 4)) {
                Block block = world.getBlockAt(key.x(), key.y(), key.z());
                applyRedstonePower(block, 0);
            }
        }
    }

    private void tickPortalRedstone(Portal portal, World world1, BlockPos pos1, World world2, BlockPos pos2) {
        RedstoneDirection direction = activeRedstoneDirection.get(portal.name());

        if (direction == RedstoneDirection.REVERSE) {
            if (!portal.bidirectional()) {
                clearPortalRedstone(portal.name());
                return;
            }
            if (!isChunkLoaded(world2, pos2)) {
                return;
            }
            Block block2 = world2.getBlockAt(pos2.x(), pos2.y(), pos2.z());
            int reversePower = readRedstonePower(block2);
            applyRedstoneToBlockList(portal.name(), reversePower, java.util.List.of(new PortalTarget(portal.world1(), pos1)));
            if (reversePower <= 0) {
                activeRedstoneDirection.remove(portal.name());
            }
            return;
        }

        if (isChunkLoaded(world1, pos1)) {
            Block block1 = world1.getBlockAt(pos1.x(), pos1.y(), pos1.z());
            int forwardPower = readRedstonePower(block1);
            if (forwardPower > 0 || direction == RedstoneDirection.FORWARD) {
                applyRedstoneToBlockList(portal.name(), forwardPower, portal.allTargets());
                if (forwardPower > 0) {
                    activeRedstoneDirection.put(portal.name(), RedstoneDirection.FORWARD);
                } else {
                    activeRedstoneDirection.remove(portal.name());
                }
                return;
            }
        }

        if (portal.bidirectional() && isChunkLoaded(world2, pos2)) {
            Block block2 = world2.getBlockAt(pos2.x(), pos2.y(), pos2.z());
            int reversePower = readRedstonePower(block2);
            if (reversePower > 0) {
                applyRedstoneToBlockList(portal.name(), reversePower, java.util.List.of(new PortalTarget(portal.world1(), pos1)));
                activeRedstoneDirection.put(portal.name(), RedstoneDirection.REVERSE);
            }
        }
    }

    private void applyRedstoneToBlockList(String portalName, int power, java.util.List<PortalTarget> targets) {
        Map<BlockKey, Integer> targetPowers = activeRedstoneTargets.computeIfAbsent(portalName, k -> new HashMap<>());
        Set<BlockKey> currentKeys = new HashSet<>();

        for (PortalTarget target : targets) {
            BlockKey targetKey = new BlockKey(target.world(), target.pos().x(), target.pos().y(), target.pos().z());
            currentKeys.add(targetKey);

            World targetWorld = Bukkit.getWorld(target.world());
            if (targetWorld == null || !isChunkLoaded(targetWorld, target.pos())) {
                targetPowers.remove(targetKey);
                continue;
            }
            Integer previous = targetPowers.get(targetKey);
            if (previous != null && previous == power) {
                continue;
            }
            if (previous == null && power == 0 && !virtualRedstoneBlocks.contains(targetKey)) {
                targetPowers.put(targetKey, 0);
                continue;
            }
            Block targetBlock = targetWorld.getBlockAt(target.pos().x(), target.pos().y(), target.pos().z());
            applyRedstonePower(targetBlock, power);
            targetPowers.put(targetKey, power);
        }

        Iterator<Map.Entry<BlockKey, Integer>> it = targetPowers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockKey, Integer> entry = it.next();
            if (!currentKeys.contains(entry.getKey())) {
                if (entry.getValue() != null && entry.getValue() > 0) {
                    BlockKey oldKey = entry.getKey();
                    World oldWorld = Bukkit.getWorld(oldKey.worldName());
                    if (oldWorld != null && oldWorld.isChunkLoaded(oldKey.x() >> 4, oldKey.z() >> 4)) {
                        applyRedstonePower(oldWorld.getBlockAt(oldKey.x(), oldKey.y(), oldKey.z()), 0);
                    }
                }
                it.remove();
            }
        }
    }

    private void applyRedstonePower(Block block2, int power) {

        boolean powered = power > 0;
        BlockKey targetKey = new BlockKey(block2.getWorld().getName(), block2.getX(), block2.getY(), block2.getZ());
        if (powered) {
            forcedRedstoneBlocks.put(targetKey, power);
        } else {
            forcedRedstoneBlocks.remove(targetKey);
        }

        Material targetType = block2.getType();

        if (targetType.isAir() || targetType == Material.REDSTONE_BLOCK) {
            Material desired = powered ? Material.REDSTONE_BLOCK : Material.AIR;
            if (targetType != desired) {
                if (desired == Material.REDSTONE_BLOCK) {
                    virtualRedstoneBlocks.add(targetKey);
                } else {
                    virtualRedstoneBlocks.remove(targetKey);
                }
                block2.setType(desired, true);
            }
            return;
        }

        BlockData data = block2.getBlockData();
        if (data instanceof Powerable powerable) {
            powerable.setPowered(powered);
            block2.setBlockData(powerable, true);
        } else if (data instanceof Lightable lightable) {
            lightable.setLit(powered);
            block2.setBlockData(lightable, true);
        } else if (data instanceof AnaloguePowerable analogue) {
            analogue.setPower(Math.min(power, analogue.getMaximumPower()));
            block2.setBlockData(analogue, true);
        }
    }

    private int readRedstonePower(Block block) {
        int power = block.getBlockPower();
        BlockData data = block.getBlockData();
        if (data instanceof AnaloguePowerable analogue) {
            power = Math.max(power, analogue.getPower());
        }
        if (data instanceof Powerable powerable && powerable.isPowered()) {
            power = 15;
        }
        if (power == 0 && block.getType().isAir()) {
            for (BlockFace face : ADJACENT_FACES) {
                Block neighbor = block.getRelative(face);
                if (neighbor.getType() == Material.REDSTONE_BLOCK) {
                    return 15;
                }
                BlockData neighborData = neighbor.getBlockData();
                if (neighborData instanceof AnaloguePowerable analogue && analogue.getPower() > 0) {
                    power = Math.max(power, analogue.getPower());
                } else if (neighborData instanceof Powerable powerable && powerable.isPowered()) {
                    power = 15;
                }
            }
        }
        return power;
    }

    private boolean transferEntities(Portal portal, World sourceWorld, BlockPos source, World targetWorld,
            BlockPos target) {
        if (!isChunkLoaded(sourceWorld, source)) {
            return false;
        }
        BoundingBox box = new BoundingBox(
                source.x(), source.y(), source.z(),
                source.x() + 1.0, source.y() + 1.5, source.z() + 1.0);
        boolean transferredAny = false;
        for (Entity entity : sourceWorld.getNearbyEntities(box,
                e -> (portal.transferMinecarts() && e instanceof Minecart)
                        || (portal.transferXpOrbs() && e instanceof ExperienceOrb))) {
            if (!entity.isValid() || isOnCooldown(entity)) {
                continue;
            }
            ensureChunkLoadedTemporarily(targetWorld, target);
            markCooldown(entity);
            Location targetLoc = new Location(
                    targetWorld,
                    target.x() + 0.5,
                    target.y() + 0.5,
                    target.z() + 0.5);
            entity.teleport(targetLoc);
            transferredAny = true;
        }
        return transferredAny;
    }

    private boolean isOnCooldown(Entity entity) {
        Long last = entity.getPersistentDataContainer().get(itemCooldownKey, PersistentDataType.LONG);
        return last != null && (System.currentTimeMillis() - last) < ITEM_COOLDOWN_MS;
    }

    private void markCooldown(Entity entity) {
        entity.getPersistentDataContainer().set(itemCooldownKey, PersistentDataType.LONG, System.currentTimeMillis());
    }

    private static boolean isChunkLoaded(World world, BlockPos pos) {
        return world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4);
    }

    private record ChunkKey(String worldName, int chunkX, int chunkZ) {
    }

    private record BlockKey(String worldName, int x, int y, int z) {
    }

    private enum RedstoneDirection {
        FORWARD,
        REVERSE
    }
}
