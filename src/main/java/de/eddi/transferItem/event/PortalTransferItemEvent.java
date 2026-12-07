package de.eddi.transferItem.event;

import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.Portal;
import org.bukkit.World;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;

/**
 * Fired when a portal attempts to transfer an item stack from source to target.
 * Cancelling prevents the transfer of this stack.
 */
public class PortalTransferItemEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Portal portal;
    private final World sourceWorld;
    private final BlockPos sourcePos;
    private final World targetWorld;
    private final BlockPos targetPos;
    private final ItemStack item;
    private final int amount;
    private boolean cancelled;

    public PortalTransferItemEvent(
            Portal portal,
            World sourceWorld,
            BlockPos sourcePos,
            World targetWorld,
            BlockPos targetPos,
            ItemStack item,
            int amount
    ) {
        this.portal = portal;
        this.sourceWorld = sourceWorld;
        this.sourcePos = sourcePos;
        this.targetWorld = targetWorld;
        this.targetPos = targetPos;
        this.item = item;
        this.amount = amount;
    }

    public Portal getPortal() {
        return portal;
    }

    public World getSourceWorld() {
        return sourceWorld;
    }

    public BlockPos getSourcePos() {
        return sourcePos;
    }

    public World getTargetWorld() {
        return targetWorld;
    }

    public BlockPos getTargetPos() {
        return targetPos;
    }

    public ItemStack getItem() {
        return item;
    }

    public int getAmount() {
        return amount;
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

