package de.eddi.transferItem.service;

import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.PortalTarget;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Manages particle wireframe previews per player and ensures tasks are cancelled cleanly.
 */
public class WireframeService {

    private static final double PARTICLE_STEP = 0.25;
    private static final long PERIOD_TICKS = 5L;

    private final Plugin plugin;
    private final PortalService portalService;
    private final Map<UUID, BukkitTask> activeTasks = new HashMap<>();

    public WireframeService(Plugin plugin, PortalService portalService) {
        this.plugin = plugin;
        this.portalService = portalService;
    }

    public void showBlockPreview(UUID playerId, World world, BlockPos pos, Color color) {
        if (!portalService.isDebugWireframeEnabled()) {
            return;
        }
        showBoxPreview(playerId, world, pos, pos, color, portalService.getWireframeDurationTicks());
    }

    public void showPortalPreview(UUID playerId, Portal portal, Color color) {
        World world1 = Bukkit.getWorld(portal.world1());
        World world2 = Bukkit.getWorld(portal.world2());
        if (world1 == null && world2 == null) {
            return;
        }

        long durationTicks = portalService.getWireframeDurationTicks();
        if (durationTicks <= 0) {
            return;
        }

        cancelPreview(playerId);

        BlockPos p1 = portal.pos1();
        BlockPos p2 = portal.pos2();
        BlockPos gatePos = portal.gatePos();
        World gateWorld = portal.gateWorld() != null ? Bukkit.getWorld(portal.gateWorld()) : null;
        Particle.DustOptions dust1 = new Particle.DustOptions(Color.YELLOW, 1.0f);
        Particle.DustOptions dust2 = new Particle.DustOptions(color, 1.0f);
        Particle.DustOptions dustExtra = new Particle.DustOptions(Color.FUCHSIA, 1.0f);
        Particle.DustOptions dustGate = new Particle.DustOptions(Color.RED, 1.0f);
        Location cursor1 = world1 != null ? new Location(world1, 0, 0, 0) : null;
        Location cursor2 = world2 != null ? new Location(world2, 0, 0, 0) : null;
        Location cursorExtra = new Location(world1 != null ? world1 : world2, 0, 0, 0);
        Location cursorGate = gateWorld != null ? new Location(gateWorld, 0, 0, 0) : null;
        var extraTargets = portal.extraTargets();

        BukkitTask task = new BukkitRunnable() {
            long elapsed = 0;

            @Override
            public void run() {
                if (elapsed >= durationTicks) {
                    cancelAndCleanup();
                    return;
                }

                if (world1 != null && cursor1 != null && world1.isChunkLoaded(p1.x() >> 4, p1.z() >> 4)) {
                    drawBoxEdges(world1, cursor1, p1.x(), p1.y(), p1.z(), p1.x() + 1.0, p1.y() + 1.0, p1.z() + 1.0, PARTICLE_STEP, dust1);
                }
                if (world2 != null && cursor2 != null && !portal.isSingleBlock() && world2.isChunkLoaded(p2.x() >> 4, p2.z() >> 4)) {
                    drawBoxEdges(world2, cursor2, p2.x(), p2.y(), p2.z(), p2.x() + 1.0, p2.y() + 1.0, p2.z() + 1.0, PARTICLE_STEP, dust2);
                }
                for (PortalTarget extra : extraTargets) {
                    World extraWorld = Bukkit.getWorld(extra.world());
                    BlockPos ep = extra.pos();
                    if (extraWorld != null && extraWorld.isChunkLoaded(ep.x() >> 4, ep.z() >> 4)) {
                        cursorExtra.setWorld(extraWorld);
                        drawBoxEdges(extraWorld, cursorExtra, ep.x(), ep.y(), ep.z(), ep.x() + 1.0, ep.y() + 1.0, ep.z() + 1.0, PARTICLE_STEP, dustExtra);
                    }
                }
                if (gateWorld != null && gatePos != null && cursorGate != null && gateWorld.isChunkLoaded(gatePos.x() >> 4, gatePos.z() >> 4)) {
                    drawBoxEdges(gateWorld, cursorGate, gatePos.x(), gatePos.y(), gatePos.z(), gatePos.x() + 1.0, gatePos.y() + 1.0, gatePos.z() + 1.0, PARTICLE_STEP, dustGate);
                }
                elapsed += PERIOD_TICKS;
            }

            private void cancelAndCleanup() {
                cancel();
                BukkitTask current = activeTasks.get(playerId);
                if (current != null && current.getTaskId() == getTaskId()) {
                    activeTasks.remove(playerId);
                }
            }
        }.runTaskTimer(plugin, 0L, PERIOD_TICKS);

        activeTasks.put(playerId, task);
    }

    public void showEndpointPreview(UUID playerId, Portal portal, int positionIndex, Color color) {
        String worldName = positionIndex == 1 ? portal.world1() : portal.world2();
        BlockPos pos = positionIndex == 1 ? portal.pos1() : portal.pos2();
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return;
        }
        showBoxPreview(playerId, world, pos, pos, color, portalService.getWireframeDurationTicks());
    }

    public void showBoxPreview(UUID playerId, World world, BlockPos pos1, BlockPos pos2, Color color, long durationTicks) {
        if (world == null || durationTicks <= 0) {
            return;
        }

        cancelPreview(playerId);

        double minX = Math.min(pos1.x(), pos2.x());
        double minY = Math.min(pos1.y(), pos2.y());
        double minZ = Math.min(pos1.z(), pos2.z());
        double maxX = Math.max(pos1.x(), pos2.x()) + 1.0;
        double maxY = Math.max(pos1.y(), pos2.y()) + 1.0;
        double maxZ = Math.max(pos1.z(), pos2.z()) + 1.0;

        double maxSpan = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        double step = Math.max(PARTICLE_STEP, maxSpan / 64.0);

        int minChunkX = ((int) minX) >> 4;
        int minChunkZ = ((int) minZ) >> 4;

        Particle.DustOptions dustOptions = new Particle.DustOptions(color, 1.0f);
        Location cursor = new Location(world, 0, 0, 0);

        BukkitTask task = new BukkitRunnable() {
            long elapsed = 0;

            @Override
            public void run() {
                if (elapsed >= durationTicks || !world.isChunkLoaded(minChunkX, minChunkZ)) {
                    cancel();
                    BukkitTask current = activeTasks.get(playerId);
                    if (current != null && current.getTaskId() == getTaskId()) {
                        activeTasks.remove(playerId);
                    }
                    return;
                }

                drawBoxEdges(world, cursor, minX, minY, minZ, maxX, maxY, maxZ, step, dustOptions);
                elapsed += PERIOD_TICKS;
            }
        }.runTaskTimer(plugin, 0L, PERIOD_TICKS);

        activeTasks.put(playerId, task);
    }

    public void cancelPreview(UUID playerId) {
        BukkitTask existing = activeTasks.remove(playerId);
        if (existing != null) {
            existing.cancel();
        }
    }

    public void shutdown() {
        for (BukkitTask task : activeTasks.values()) {
            task.cancel();
        }
        activeTasks.clear();
    }

    private void drawBoxEdges(
            World world,
            Location cursor,
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            double step,
            Particle.DustOptions options
    ) {
        for (double x = minX; x <= maxX + 1e-6; x += step) {
            spawnDust(world, cursor, x, minY, minZ, options);
            spawnDust(world, cursor, x, maxY, minZ, options);
            spawnDust(world, cursor, x, minY, maxZ, options);
            spawnDust(world, cursor, x, maxY, maxZ, options);
        }

        for (double y = minY; y <= maxY + 1e-6; y += step) {
            spawnDust(world, cursor, minX, y, minZ, options);
            spawnDust(world, cursor, maxX, y, minZ, options);
            spawnDust(world, cursor, minX, y, maxZ, options);
            spawnDust(world, cursor, maxX, y, maxZ, options);
        }

        for (double z = minZ; z <= maxZ + 1e-6; z += step) {
            spawnDust(world, cursor, minX, minY, z, options);
            spawnDust(world, cursor, maxX, minY, z, options);
            spawnDust(world, cursor, minX, maxY, z, options);
            spawnDust(world, cursor, maxX, maxY, z, options);
        }
    }

    private void spawnDust(World world, Location cursor, double x, double y, double z, Particle.DustOptions options) {
        cursor.setX(x);
        cursor.setY(y);
        cursor.setZ(z);
        world.spawnParticle(Particle.DUST, cursor, 0, 0, 0, 0, 0, options);
    }
}
