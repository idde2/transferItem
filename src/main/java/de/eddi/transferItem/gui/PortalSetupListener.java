package de.eddi.transferItem.gui;

import de.eddi.transferItem.command.CommandMessages;
import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.service.PortalActionResult;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.PortalSetupService;
import de.eddi.transferItem.service.WireframeService;
import org.bukkit.Color;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Optional;

/**
 * Handles interactive in-world position selection and per-player session cleanup.
 */
public class PortalSetupListener implements Listener {

    private final PortalService portalService;
    private final PortalSetupService setupService;
    private final WireframeService wireframeService;

    public PortalSetupListener(
            PortalService portalService,
            PortalSetupService setupService,
            WireframeService wireframeService
    ) {
        this.portalService = portalService;
        this.setupService = setupService;
        this.wireframeService = wireframeService;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Block clickedBlock = event.getClickedBlock();
        if (clickedBlock == null) {
            return;
        }

        Player player = event.getPlayer();
        Optional<PortalSetupService.SetupSession> sessionOpt = setupService.consumeSession(player.getUniqueId());
        if (sessionOpt.isEmpty()) {
            return;
        }

        event.setCancelled(true);
        applySelectedPosition(player, sessionOpt.get(), BlockPos.fromLocation(clickedBlock.getLocation()));
    }

    @EventHandler
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN) {
            return;
        }
        if (event.getTo() == null) {
            return;
        }

        Player player = event.getPlayer();
        Optional<PortalSetupService.SetupSession> sessionOpt = setupService.consumeSession(player.getUniqueId());
        if (sessionOpt.isEmpty()) {
            return;
        }

        applySelectedPosition(player, sessionOpt.get(), BlockPos.fromLocation(event.getTo()));
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        setupService.clearSession(event.getPlayer().getUniqueId());
        wireframeService.cancelPreview(event.getPlayer().getUniqueId());
    }

    private void applySelectedPosition(Player player, PortalSetupService.SetupSession session, BlockPos pos) {
        String worldName = player.getWorld().getName();
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);
        PortalActionResult result = session.positionIndex() == 1
                ? portalService.updatePos1(player.getUniqueId(), isAdmin, session.portalName(), worldName, pos)
                : portalService.updatePos2(player.getUniqueId(), isAdmin, session.portalName(), worldName, pos);

        CommandMessages.sendResult(player, result);
        if (result.success()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);
            portalService.getPortal(session.portalName())
                    .ifPresent(portal -> wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.LIME));
        }
    }
}

