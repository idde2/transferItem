package de.eddi.transferItem.service;

import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.Portal;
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
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockRedstoneEvent;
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
 * Periodically transfers dropped items, container items, and redstone signals between portal endpoints.
 * Target chunks are force-loaded on demand when an item arrives and unloaded after 16 seconds of inactivity.
 */
public class PortalTransferService implements Listener {

    private static final long CHUNK_KEEP_ALIVE_MS = 16_000L;
    private static final long ITEM_COOLDOWN_MS = 1_500L;
    private static final BlockFace[] ADJACENT_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private final Plugin plugin;
    private final PortalService portalService;
    private final NamespacedKey itemCooldownKey;
    private final Map<String, Integer> lastRedstonePower = new HashMap<>();
    private final Map<BlockKey, Integer> forcedRedstoneBlocks = new HashMap<>();
    private final Map<ChunkKey, Long> temporaryLoadedChunks = new HashMap<>();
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

    private void tickAllPortals() {
        for (Portal portal : portalService.getAllPortals()) {
            if (!portal.enabled() || portal.isSingleBlock()) {
                continue;
            }
            World world1 = Bukkit.getWorld(portal.world1());
            World world2 = Bukkit.getWorld(portal.world2());
            if (world1 == null || world2 == null) {
                continue;
            }

            BlockPos pos1 = portal.pos1();
            BlockPos pos2 = portal.pos2();

            if (portal.transferItems()) {
                transferDirectionItems(portal, world1, pos1, world2, pos2);
                if (portal.bidirectional()) {
                    transferDirectionItems(portal, world2, pos2, world1, pos1);
                }
            }

            if (portal.transferRedstone() && isChunkLoaded(world1, pos1) && isChunkLoaded(world2, pos2)) {
                Block block1 = world1.getBlockAt(pos1.x(), pos1.y(), pos1.z());
                Block block2 = world2.getBlockAt(pos2.x(), pos2.y(), pos2.z());
                transferRedstoneSignal(portal.name(), block1, block2);
            }
        }
    }

    private void transferDirectionItems(Portal portal, World sourceWorld, BlockPos source, World targetWorld, BlockPos target) {
        if (!isChunkLoaded(sourceWorld, source)) {
            return;
        }

        Block sourceBlock = sourceWorld.getBlockAt(source.x(), source.y(), source.z());
        boolean hasDroppedItem = hasMatchingDroppedItem(sourceWorld, portal, source);
        boolean hasContainerItem = hasMatchingContainerItem(portal, sourceBlock);

        if (!hasDroppedItem && !hasContainerItem) {
            return;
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
        }
    }

    private boolean hasMatchingDroppedItem(World world, Portal portal, BlockPos source) {
        BoundingBox box = new BoundingBox(
                source.x(), source.y(), source.z(),
                source.x() + 1.0, source.y() + 1.0, source.z() + 1.0
        );
        for (Entity entity : world.getNearbyEntities(box, e -> e instanceof Item)) {
            if (entity instanceof Item itemEntity && itemEntity.isValid()
                    && !isOnCooldown(itemEntity)
                    && portal.allowsItem(itemEntity.getItemStack().getType())) {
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
            if (stack != null && !stack.getType().isAir() && portal.allowsItem(stack.getType())) {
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

    private long transferDroppedItems(World sourceWorld, World targetWorld, Portal portal, BlockPos source, BlockPos target, Block targetBlock) {
        BoundingBox box = new BoundingBox(
                source.x(), source.y(), source.z(),
                source.x() + 1.0, source.y() + 1.0, source.z() + 1.0
        );

        long count = 0;
        for (Entity entity : sourceWorld.getNearbyEntities(box, e -> e instanceof Item)) {
            if (!(entity instanceof Item itemEntity) || !itemEntity.isValid() || isOnCooldown(itemEntity)) {
                continue;
            }
            ItemStack stack = itemEntity.getItemStack();
            if (!portal.allowsItem(stack.getType())) {
                continue;
            }

            int amount = stack.getAmount();
            if (targetBlock.getState() instanceof Container targetContainer) {
                Map<Integer, ItemStack> leftover = targetContainer.getInventory().addItem(stack);
                if (leftover.isEmpty()) {
                    itemEntity.remove();
                    count += amount;
                } else {
                    ItemStack remaining = leftover.values().iterator().next();
                    count += Math.max(0, amount - remaining.getAmount());
                    itemEntity.setItemStack(remaining);
                    markCooldown(itemEntity);
                }
            } else {
                markCooldown(itemEntity);
                Location targetLoc = new Location(
                        targetWorld,
                        target.x() + 0.5,
                        target.y() + 0.5,
                        target.z() + 0.5
                );
                itemEntity.teleport(targetLoc);
                itemEntity.setVelocity(new Vector(0, 0, 0));
                count += amount;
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
            if (stack == null || stack.getType().isAir() || !portal.allowsItem(stack.getType())) {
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

    private void transferRedstoneSignal(String portalName, Block block1, Block block2) {
        int power = readRedstonePower(block1);

        Integer previous = lastRedstonePower.get(portalName);
        if (previous != null && previous == power) {
            return;
        }
        lastRedstonePower.put(portalName, power);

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
        int power = Math.max(block.getBlockPower(), (block.isBlockPowered() || block.isBlockIndirectlyPowered()) ? 15 : 0);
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

    private boolean isOnCooldown(Item item) {
        Long last = item.getPersistentDataContainer().get(itemCooldownKey, PersistentDataType.LONG);
        return last != null && (System.currentTimeMillis() - last) < ITEM_COOLDOWN_MS;
    }

    private void markCooldown(Item item) {
        item.getPersistentDataContainer().set(itemCooldownKey, PersistentDataType.LONG, System.currentTimeMillis());
    }

    private static boolean isChunkLoaded(World world, BlockPos pos) {
        return world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4);
    }

    private record ChunkKey(String worldName, int chunkX, int chunkZ) {
    }

    private record BlockKey(String worldName, int x, int y, int z) {
    }
}
