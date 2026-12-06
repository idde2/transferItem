package de.eddi.transferItem.gui;

import de.eddi.transferItem.command.CommandMessages;
import de.eddi.transferItem.service.PortalActionResult;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.WireframeService;
import org.bukkit.Color;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

/**
 * Handles clicks inside plugin portal management inventories only.
 */
public class PortalMenuListener implements Listener {

    private final PortalService portalService;
    private final WireframeService wireframeService;
    private final PortalMenuRenderer renderer;

    public PortalMenuListener(
            PortalService portalService,
            WireframeService wireframeService,
            PortalMenuRenderer renderer
    ) {
        this.portalService = portalService;
        this.wireframeService = wireframeService;
        this.renderer = renderer;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PortalMenuHolder holder)) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        int slot = event.getSlot();
        if (holder.getMenuType() == PortalMenuHolder.MenuType.FILTER) {
            boolean clickedTop = event.getClickedInventory() == event.getInventory();
            holder.getPortalName().ifPresent(name -> handleFilterClick(player, name, slot, clickedTop, event.getCurrentItem()));
            return;
        }

        if (event.getClickedInventory() != event.getInventory()) {
            return;
        }

        switch (holder.getMenuType()) {
            case LIST -> handleListClick(player, holder, slot);
            case DETAIL -> holder.getPortalName().ifPresent(name -> handleDetailClick(player, name, slot));
            case EDIT -> holder.getPortalName().ifPresent(name -> handleEditClick(player, name, slot));
            case FILTER -> { }
        }
    }

    private void handleListClick(Player player, PortalMenuHolder holder, int slot) {
        if (slot == PortalMenuRenderer.LIST_BACK_SLOT) {
            player.closeInventory();
            return;
        }
        holder.getPortalAtSlot(slot).ifPresent(portalName -> renderer.openPortalDetail(player, portalName));
    }

    private void handleDetailClick(Player player, String portalName, int slot) {
        switch (slot) {
            case PortalMenuRenderer.DETAIL_BACK_SLOT -> renderer.openPortalList(player);
            case PortalMenuRenderer.DETAIL_PREVIEW_SLOT -> {
                player.closeInventory();
                portalService.getPortal(portalName).ifPresentOrElse(
                        portal -> {
                            wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.AQUA);
                            CommandMessages.sendSuccess(player, "Wireframe-Vorschau für '" + portalName + "' aktiviert.");
                        },
                        () -> CommandMessages.sendError(player, "Portal '" + portalName + "' wurde nicht gefunden.")
                );
            }
            case PortalMenuRenderer.DETAIL_EDIT_SLOT -> renderer.openPortalEdit(player, portalName);
            case PortalMenuRenderer.DETAIL_DELETE_SLOT -> deleteAndReturn(player, portalName);
            default -> { }
        }
    }

    private void handleEditClick(Player player, String portalName, int slot) {
        switch (slot) {
            case PortalMenuRenderer.EDIT_BACK_SLOT -> renderer.openPortalDetail(player, portalName);
            case PortalMenuRenderer.EDIT_POS1_SLOT -> renderer.startInteractivePositionEdit(player, portalName, 1);
            case PortalMenuRenderer.EDIT_POS2_SLOT -> renderer.startInteractivePositionEdit(player, portalName, 2);
            case PortalMenuRenderer.EDIT_RENAME_SLOT -> renderer.promptRenameInChat(player, portalName);
            case PortalMenuRenderer.EDIT_DELETE_SLOT -> deleteAndReturn(player, portalName);
            case PortalMenuRenderer.EDIT_TOGGLE_ENABLED_SLOT -> toggleAndRefresh(player, portalName, portalService.toggleEnabled(player.getUniqueId(), portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_ITEMS_SLOT -> toggleAndRefresh(player, portalName, portalService.toggleTransferItems(player.getUniqueId(), portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_REDSTONE_SLOT -> toggleAndRefresh(player, portalName, portalService.toggleTransferRedstone(player.getUniqueId(), portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_BIDIRECTIONAL_SLOT -> toggleAndRefresh(player, portalName, portalService.toggleBidirectional(player.getUniqueId(), portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_FILTER_MODE_SLOT -> toggleAndRefresh(player, portalName, portalService.toggleFilterMode(player.getUniqueId(), portalName));
            case PortalMenuRenderer.EDIT_PREVIEW_SLOT -> {
                player.closeInventory();
                portalService.getPortal(portalName).ifPresentOrElse(
                        portal -> {
                            wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.AQUA);
                            CommandMessages.sendSuccess(player, "Wireframe-Vorschau für '" + portalName + "' aktiviert.");
                        },
                        () -> CommandMessages.sendError(player, "Portal '" + portalName + "' wurde nicht gefunden.")
                );
            }
            case PortalMenuRenderer.EDIT_FILTER_ITEMS_SLOT -> renderer.openPortalFilter(player, portalName);
            default -> { }
        }
    }

    private void handleFilterClick(
            Player player,
            String portalName,
            int slot,
            boolean clickedTop,
            org.bukkit.inventory.ItemStack clickedItem
    ) {
        if (!clickedTop) {
            if (clickedItem != null && !clickedItem.getType().isAir()) {
                PortalActionResult result = portalService.addFilterMaterial(player.getUniqueId(), portalName, clickedItem.getType());
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalFilter(player, portalName);
                }
            }
            return;
        }

        switch (slot) {
            case PortalMenuRenderer.FILTER_BACK_SLOT -> renderer.openPortalEdit(player, portalName);
            case PortalMenuRenderer.FILTER_MODE_SLOT -> {
                PortalActionResult result = portalService.toggleFilterMode(player.getUniqueId(), portalName);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalFilter(player, portalName);
                }
            }
            case PortalMenuRenderer.FILTER_CLEAR_SLOT -> {
                PortalActionResult result = portalService.clearFilter(player.getUniqueId(), portalName);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                    renderer.openPortalFilter(player, portalName);
                }
            }
            default -> {
                if (slot >= PortalMenuRenderer.FILTER_ITEMS_START_SLOT && clickedItem != null && !clickedItem.getType().isAir()) {
                    PortalActionResult result = portalService.removeFilterMaterial(player.getUniqueId(), portalName, clickedItem.getType());
                    CommandMessages.sendResult(player, result);
                    if (result.success()) {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
                        renderer.openPortalFilter(player, portalName);
                    }
                }
            }
        }
    }

    private void toggleAndRefresh(Player player, String portalName, PortalActionResult result) {
        CommandMessages.sendResult(player, result);
        if (result.success()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            renderer.openPortalEdit(player, portalName);
        }
    }

    private void deleteAndReturn(Player player, String portalName) {
        PortalActionResult result = portalService.deletePortal(player.getUniqueId(), portalName);
        CommandMessages.sendResult(player, result);
        if (result.success()) {
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_BREAK, 1.0f, 1.0f);
            renderer.openPortalList(player);
        } else {
            player.closeInventory();
        }
    }
}

