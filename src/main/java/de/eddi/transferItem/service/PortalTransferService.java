package de.eddi.transferItem.service;

import de.eddi.transferItem.model.BlockPos;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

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
    private static final BlockFace[] ADJACENT_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private final Plugin plugin;
    private final PortalService portalService;
    private final NamespacedKey itemCooldownKey;
    private final Map<String, Integer> lastRedstonePower = new HashMap<>();
    private final Map<BlockKey, Integer> forcedRedstoneBlocks = new HashMap<>();
    private final java.util.Set<BlockKey> virtualRedstoneBlocks = new java.util.HashSet<>();
    private final Map<ChunkKey, Long> temporaryLoadedChunks = new HashMap<>();
    private final Map<String, Integer> roundRobinIndex = new HashMap<>();
    private final Map<String, Long> portalSleepUntil = new HashMap<>();
    private long lastTickDurationNanos = 0L;
    private long totalChunkLoads = 0L;
    private BukkitTask transferTask;

    public PortalTransferService(Plugin plugin, PortalService portalService) {
        this.plugin = plugin;
        this.portalService = portalService;
        this.itemCooldownKey = new NamespacedKey(plugin, "portal_transfer_ts");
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
        temporaryLoadedChunks.clear();
        lastRedstonePower.clear();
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
        for (Portal portal : portalService.getAllPortals()) {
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
        for (Portal portal : portalService.getAllPortals()) {
            if (!portal.enabled() || portal.isSingleBlock()) {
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

            if (portal.transferRedstone() && isChunkLoaded(world1, pos1)) {
                Block block1 = world1.getBlockAt(pos1.x(), pos1.y(), pos1.z());
                transferRedstoneSignalToTargets(portal, block1);
            }

            Long sleepUntil = portalSleepUntil.get(portal.name());
            if (sleepUntil != null && now < sleepUntil) {
                continue;
            }

            boolean didWork = false;
            if (portal.transferItems()) {
                didWork |= transferDirectionItemsMultiTarget(portal, world1, pos1);
                if (portal.bidirectional()) {
                    didWork |= transferDirectionItems(portal, world2, pos2, world1, pos1);
                }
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
        lastTickDurationNanos = System.nanoTime() - startNanos;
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
            return tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t.pos());
        }

        if (portal.routingMode() == RoutingMode.ROUND_ROBIN) {
            int startIdx = roundRobinIndex.getOrDefault(portal.name(), 0) % targets.size();
            for (int i = 0; i < targets.size(); i++) {
                int idx = (startIdx + i) % targets.size();
                PortalTarget t = targets.get(idx);
                World tw = Bukkit.getWorld(t.world());
                if (tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t.pos())) {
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
                if (tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t.pos())) {
                    roundRobinIndex.put(portal.name(), (idx + 1) % weighted.size());
                    return true;
                }
            }
            return false;
        }

        // PRIORITY_OVERFLOW: try targets in order
        for (PortalTarget t : targets) {
            World tw = Bukkit.getWorld(t.world());
            if (tw != null && transferDirectionItems(portal, sourceWorld, source, tw, t.pos())) {
                return true;
            }
        }
        return false;
    }

    private boolean transferDirectionItems(Portal portal, World sourceWorld, BlockPos source, World targetWorld,
            BlockPos target) {
        if (!isChunkLoaded(sourceWorld, source)) {
            return false;
        }

        Block sourceBlock = sourceWorld.getBlockAt(source.x(), source.y(), source.z());
        boolean hasDroppedItem = hasMatchingDroppedItem(sourceWorld, portal, source);
        boolean hasContainerItem = hasMatchingContainerItem(portal, sourceBlock);

        if (!hasDroppedItem && !hasContainerItem) {
            return false;
        }

        ensureChunkLoadedTemporarily(targetWorld, target);
        Block targetBlock = targetWorld.getBlockAt(target.x(), target.y(), target.z());

        long transferred = 0;
        if (hasDroppedItem) {
            transferred += transferDroppedItems(sourceWorld, targetWorld, portal, source, target, targetBlock);
        }
        if (hasContainerItem) {
            transferred += transferContainerItems(portal, sourceBlock, targetBlock);
        }
        if (transferred > 0) {
            portalService.recordTransferredItems(portal.name(), transferred);
            return true;
        }
        return false;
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
        for (ItemStack stack : sourceContainer.getInventory().getContents()) {
            if (stack != null && !stack.getType().isAir()
                    && portal.allowsItem(stack)
                    && stack.getAmount() >= portal.minTransferAmount()
                    && stack.getAmount() > portal.keepInSource()) {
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
            BlockPos target, Block targetBlock) {
        BoundingBox box = new BoundingBox(
                source.x(), source.y(), source.z(),
                source.x() + 1.0, source.y() + 1.0, source.z() + 1.0);

        long count = 0;
        for (Entity entity : sourceWorld.getNearbyEntities(box, e -> e instanceof Item)) {
            if (!(entity instanceof Item itemEntity) || !itemEntity.isValid() || isOnCooldown(itemEntity)) {
                continue;
            }
            ItemStack stack = itemEntity.getItemStack();
            if (!portal.allowsItem(stack)) {
                continue;
            }

            int amount = stack.getAmount();
            boolean splitForRoundRobin = (portal.routingMode() == RoutingMode.ROUND_ROBIN
                    || portal.routingMode() == RoutingMode.WEIGHTED_ROUND_ROBIN)
                    && portal.allTargets().size() > 1
                    && amount > 1;
            int toSend = splitForRoundRobin ? 1 : amount;
            ItemStack sendStack = stack.clone();
            sendStack.setAmount(toSend);

            if (targetBlock.getState() instanceof Container targetContainer) {
                Map<Integer, ItemStack> leftover = targetContainer.getInventory().addItem(sendStack);
                int sent = toSend - (leftover.isEmpty() ? 0 : leftover.values().iterator().next().getAmount());
                if (sent > 0) {
                    count += sent;
                    if (sent >= amount) {
                        itemEntity.remove();
                    } else {
                        stack.setAmount(amount - sent);
                        itemEntity.setItemStack(stack);
                    }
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

    private long transferContainerItems(Portal portal, Block sourceBlock, Block targetBlock) {
        if (!(sourceBlock.getState() instanceof Container sourceContainer)) {
            return 0;
        }
        if (!(targetBlock.getState() instanceof Container targetContainer)) {
            return 0;
        }

        Inventory sourceInv = sourceContainer.getInventory();
        Inventory targetInv = targetContainer.getInventory();

        for (int slot = 0; slot < sourceInv.getSize(); slot++) {
            ItemStack stack = sourceInv.getItem(slot);
            if (stack == null || stack.getType().isAir() || !portal.allowsItem(stack)) {
                continue;
            }
            if (stack.getAmount() < portal.minTransferAmount() || stack.getAmount() <= portal.keepInSource()) {
                continue;
            }

            ItemStack singleItem = stack.clone();
            singleItem.setAmount(1);

            Map<Integer, ItemStack> leftover = targetInv.addItem(singleItem);
            if (leftover.isEmpty()) {
                if (stack.getAmount() <= 1) {
                    sourceInv.setItem(slot, null);
                } else {
                    stack.setAmount(stack.getAmount() - 1);
                }
                return 1;
            }
        }
        return 0;
    }

    private void transferRedstoneSignalToTargets(Portal portal, Block block1) {
        int power = readRedstonePower(block1);

        Integer previous = lastRedstonePower.get(portal.name());
        if (previous != null && previous == power) {
            return;
        }
        lastRedstonePower.put(portal.name(), power);

        for (PortalTarget target : portal.allTargets()) {
            World targetWorld = Bukkit.getWorld(target.world());
            if (targetWorld == null || !isChunkLoaded(targetWorld, target.pos())) {
                continue;
            }
            Block targetBlock = targetWorld.getBlockAt(target.pos().x(), target.pos().y(), target.pos().z());
            applyRedstonePower(targetBlock, power);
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
}
