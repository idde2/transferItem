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
            case PRESETS -> holder.getPortalName().ifPresent(name -> handlePresetsClick(player, name, slot, event.getCurrentItem()));
            case FILTER -> { }
        }
    }

    private void handleListClick(Player player, PortalMenuHolder holder, int slot) {
        if (slot == PortalMenuRenderer.LIST_BACK_SLOT) {
            player.closeInventory();
            return;
        }
        if (slot == 49) {
            String title = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(player.getOpenInventory().title());
            String next = "ACTIVE";
            if (title.contains("[ACTIVE]")) next = "PAUSED";
            else if (title.contains("[PAUSED]")) next = "CHANNEL";
            else if (title.contains("[CHANNEL]")) next = "ALL";
            renderer.openPortalList(player, next);
            return;
        }
        holder.getPortalAtSlot(slot).ifPresent(portalName -> renderer.openPortalDetail(player, portalName));
    }

    private void handlePresetsClick(Player player, String portalName, int slot, org.bukkit.inventory.ItemStack clicked) {
        if (slot == 22) {
            renderer.openPortalEdit(player, portalName);
            return;
        }
        if (clicked != null && clicked.getType() == org.bukkit.Material.ENCHANTED_BOOK && clicked.hasItemMeta() && clicked.getItemMeta().hasDisplayName()) {
            String presetName = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(clicked.getItemMeta().displayName());
            CommandMessages.sendResult(player, portalService.applyFilterPreset(player.getUniqueId(), portalName, presetName));
            renderer.openPortalEdit(player, portalName);
        }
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
            case 36 -> toggleAndRefresh(player, portalName, portalService.toggleMinecarts(player.getUniqueId(), portalName));
            case 37 -> toggleAndRefresh(player, portalName, portalService.toggleXpOrbs(player.getUniqueId(), portalName));
            case 38 -> toggleAndRefresh(player, portalName, portalService.toggleMatchNbt(player.getUniqueId(), portalName));
            case 39 -> portalService.getPortal(portalName).ifPresent(p -> {
                int next = switch (p.minTransferAmount()) {
                    case 1 -> 8;
                    case 8 -> 16;
                    case 16 -> 32;
                    case 32 -> 64;
                    default -> 1;
                };
                toggleAndRefresh(player, portalName, portalService.setMinTransferAmount(player.getUniqueId(), portalName, next));
            });
            case 40 -> portalService.getPortal(portalName).ifPresent(p -> {
                int next = switch (p.keepInSource()) {
                    case 0 -> 1;
                    case 1 -> 8;
                    case 8 -> 16;
                    case 16 -> 32;
                    default -> 0;
                };
                toggleAndRefresh(player, portalName, portalService.setKeepInSource(player.getUniqueId(), portalName, next));
            });
            case 42 -> renderer.openPortalPresets(player, portalName);
            case 43 -> portalService.getPortal(portalName).ifPresent(p -> {
                if (p.gatePos() != null) {
                    toggleAndRefresh(player, portalName, portalService.clearGate(player.getUniqueId(), portalName));
                } else {
                    org.bukkit.block.Block target = player.getTargetBlockExact(10);
                    if (target == null) {
                        target = player.getLocation().getBlock();
                    }
                    var pos = new de.eddi.transferItem.model.BlockPos(target.getX(), target.getY(), target.getZ());
                    toggleAndRefresh(player, portalName, portalService.setGate(player.getUniqueId(), portalName, target.getWorld().getName(), pos));
                }
            });
            case 44 -> portalService.getPortal(portalName).ifPresent(p -> {
                if (p.channel() != null) {
                    toggleAndRefresh(player, portalName, portalService.setChannel(player.getUniqueId(), portalName, null));
                }
            });
            case 45 -> portalService.getPortal(portalName).ifPresent(p -> {
                var modes = de.eddi.transferItem.model.RoutingMode.values();
                var next = modes[(p.routingMode().ordinal() + 1) % modes.length];
                toggleAndRefresh(player, portalName, portalService.setRoutingMode(player.getUniqueId(), portalName, next));
            });
            case 46 -> {
                org.bukkit.block.Block target = player.getTargetBlockExact(10);
                if (target == null) {
                    target = player.getLocation().getBlock();
                }
                var pos = new de.eddi.transferItem.model.BlockPos(target.getX(), target.getY(), target.getZ());
                toggleAndRefresh(player, portalName, portalService.addExtraTarget(player.getUniqueId(), portalName, target.getWorld().getName(), pos, 1));
            }
            case 47 -> toggleAndRefresh(player, portalName, portalService.clearExtraTargets(player.getUniqueId(), portalName));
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

