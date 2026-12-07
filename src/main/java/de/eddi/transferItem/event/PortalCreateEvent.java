package de.eddi.transferItem.event;

import de.eddi.transferItem.model.BlockPos;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Fired before a new portal is registered. Cancelling prevents creation.
 */
public class PortalCreateEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID owner;
    private final String portalName;
    private final String worldName;
    private final BlockPos pos1;
    private final BlockPos pos2;
    private boolean cancelled;

    public PortalCreateEvent(UUID owner, String portalName, String worldName, BlockPos pos1, BlockPos pos2) {
        this.owner = owner;
        this.portalName = portalName;
        this.worldName = worldName;
        this.pos1 = pos1;
        this.pos2 = pos2;
    }

    public UUID getOwner() {
        return owner;
    }

    public String getPortalName() {
        return portalName;
    }

    public String getWorldName() {
        return worldName;
    }

    public BlockPos getPos1() {
        return pos1;
    }

    public BlockPos getPos2() {
        return pos2;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}

