package de.eddi.transferItem.event;

import de.eddi.transferItem.model.Portal;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * Fired before an existing portal is deleted. Cancelling prevents deletion.
 */
public class PortalDeleteEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID actor;
    private final Portal portal;
    private boolean cancelled;

    public PortalDeleteEvent(UUID actor, Portal portal) {
        this.actor = actor;
        this.portal = portal;
    }

    public UUID getActor() {
        return actor;
    }

    public Portal getPortal() {
        return portal;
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

