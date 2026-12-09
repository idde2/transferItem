package de.eddi.transferItem.gui;

import de.eddi.transferItem.command.CommandMessages;
import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.RoutingMode;
import de.eddi.transferItem.service.PortalActionResult;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.WireframeService;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

/**
 * Handles clicks inside plugin portal management inventories only.
 */
public class PortalMenuListener implements Listener {

    private final PortalService portalService;
    private final WireframeService wireframeService;
    private final PortalMenuRenderer renderer;
    private final java.util.Map<java.util.UUID, PendingTargetRename> pendingRenames = new java.util.concurrent.ConcurrentHashMap<>();

    private record PendingTargetRename(String portalName, int targetIndex, boolean isAdmin) {}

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
    public void onPlayerChat(org.bukkit.event.player.AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        PendingTargetRename pending = pendingRenames.remove(player.getUniqueId());
        if (pending == null) {
            return;
        }
        event.setCancelled(true);
        String msg = event.getMessage().trim();
        org.bukkit.plugin.Plugin plugin = org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(getClass());
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (!msg.equalsIgnoreCase("cancel")) {
                String newLabel = msg.equalsIgnoreCase("reset") ? null : msg;
                PortalActionResult result = portalService.updateExtraTargetLabel(
                        player.getUniqueId(), pending.isAdmin(), pending.portalName(), pending.targetIndex(), newLabel);
                CommandMessages.sendResult(player, result);
            }
            renderer.openTargetDetail(player, pending.portalName(), pending.targetIndex());
        });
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
            holder.getPortalName().ifPresent(name ->
                    handleFilterClick(player, holder, name, slot, clickedTop, event.isShiftClick(), event.isRightClick(), event.getCurrentItem()));
            return;
        }

        if (event.getClickedInventory() != event.getInventory()) {
            return;
        }

        switch (holder.getMenuType()) {
            case LIST -> handleListClick(player, holder, slot);
            case DETAIL -> holder.getPortalName().ifPresent(name -> handleDetailClick(player, name, slot));
            case EDIT -> holder.getPortalName().ifPresent(name -> handleEditClick(player, name, slot, event.isRightClick(), event.isShiftClick()));
            case PRESETS -> holder.getPortalName().ifPresent(name -> handlePresetsClick(player, name, slot, event.getCurrentItem()));
            case TARGETS -> holder.getPortalName().ifPresent(name -> handleTargetsClick(player, holder, name, slot, event));
            case TARGET_DETAIL -> holder.getPortalName().ifPresent(name -> handleTargetDetailClick(player, holder, name, slot, event));
            case FILTER -> { }
        }
    }

    private void handleListClick(Player player, PortalMenuHolder holder, int slot) {
        if (slot == PortalMenuRenderer.LIST_BACK_SLOT) {
            player.closeInventory();
            return;
        }
        if (slot == PortalMenuRenderer.LIST_PREV_PAGE_SLOT) {
            renderer.openPortalList(player, holder.getListFilter(), holder.getSortMode(), Math.max(0, holder.getPage() - 1));
            return;
        }
        if (slot == PortalMenuRenderer.LIST_NEXT_PAGE_SLOT) {
            renderer.openPortalList(player, holder.getListFilter(), holder.getSortMode(), holder.getPage() + 1);
            return;
        }
        if (slot == PortalMenuRenderer.LIST_SORT_SLOT) {
            renderer.openPortalList(player, holder.getListFilter(), holder.getSortMode().next(), 0);
            return;
        }
        if (slot == PortalMenuRenderer.LIST_FILTER_SLOT) {
            boolean isAdmin = PortalMenuRenderer.isAdmin(player);
            String current = holder.getListFilter();
            String next = switch (current) {
                case "ALL" -> "ACTIVE";
                case "ACTIVE" -> "PAUSED";
                case "PAUSED" -> "CHANNEL";
                case "CHANNEL" -> isAdmin ? "SERVER" : "ALL";
                default -> "ALL";
            };
            renderer.openPortalList(player, next, holder.getSortMode(), 0);
            return;
        }
        holder.getPortalAtSlot(slot).ifPresent(portalName -> renderer.openPortalDetail(player, portalName));
    }

    private void handlePresetsClick(Player player, String portalName, int slot, ItemStack clicked) {
        if (slot == PortalMenuRenderer.PRESETS_BACK_SLOT) {
            renderer.openPortalEdit(player, portalName);
            return;
        }
        if (slot == PortalMenuRenderer.PRESETS_EXPORT_SLOT) {
            renderer.sendPresetExportInChat(player);
            return;
        }
        if (slot == PortalMenuRenderer.PRESETS_IMPORT_SLOT) {
            renderer.promptPresetImportInChat(player);
            return;
        }
        if (clicked != null && clicked.getType() == Material.ENCHANTED_BOOK && clicked.hasItemMeta() && clicked.getItemMeta().hasDisplayName()) {
            String presetName = PlainTextComponentSerializer.plainText()
                    .serialize(clicked.getItemMeta().displayName());
            boolean isAdmin = PortalMenuRenderer.isAdmin(player);
            CommandMessages.sendResult(player, portalService.applyFilterPreset(player.getUniqueId(), isAdmin, portalName, presetName));
            renderer.openPortalEdit(player, portalName);
        }
    }

    private void handleTargetsClick(Player player, PortalMenuHolder holder, String portalName, int slot, InventoryClickEvent event) {
        boolean rightClick = event.isRightClick();
        boolean shiftClick = event.isShiftClick();
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);
        if (slot == PortalMenuRenderer.TARGETS_BACK_SLOT) {
            renderer.openPortalEdit(player, portalName);
            return;
        }
        if (slot == PortalMenuRenderer.TARGETS_ADD_SLOT) {
            Block target = player.getTargetBlockExact(10);
            if (target == null) {
                target = player.getLocation().getBlock();
            }
            BlockPos pos = new BlockPos(target.getX(), target.getY(), target.getZ());
            CommandMessages.sendResult(player, portalService.addExtraTarget(player.getUniqueId(), isAdmin, portalName, target.getWorld().getName(), pos, 1));
            renderer.openPortalTargets(player, portalName);
            return;
        }
        if (slot == PortalMenuRenderer.TARGETS_START_SLOT || slot == PortalMenuRenderer.TARGETS_START_SLOT + 1) {
            portalService.getPortal(portalName).ifPresent(portal -> {
                String world = slot == PortalMenuRenderer.TARGETS_START_SLOT ? portal.world1() : portal.world2();
                BlockPos pos = slot == PortalMenuRenderer.TARGETS_START_SLOT ? portal.pos1() : portal.pos2();
                java.util.List<de.eddi.transferItem.model.PortalTarget> extras = portal.extraTargets();
                int existingIndex = -1;
                for (int i = 0; i < extras.size(); i++) {
                    if (extras.get(i).world().equals(world) && extras.get(i).pos().equals(pos)) {
                        existingIndex = i;
                        break;
                    }
                }
                if (existingIndex >= 0) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openTargetDetail(player, portalName, existingIndex);
                    return;
                }
                PortalActionResult res = portalService.addExtraTarget(player.getUniqueId(), isAdmin, portalName, world, pos, 1);
                CommandMessages.sendResult(player, res);
                if (res.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    int newIndex = portalService.getPortal(portalName).map(p -> p.extraTargets().size() - 1).orElse(-1);
                    if (newIndex >= 0) {
                        renderer.openTargetDetail(player, portalName, newIndex);
                        return;
                    }
                }
                renderer.openPortalTargets(player, portalName);
            });
            return;
        }
        holder.getTargetIndexAtSlot(slot).ifPresent(index -> portalService.getPortal(portalName).ifPresent(portal -> {
            if (index < 0 || index >= portal.extraTargets().size()) {
                return;
            }
            if (rightClick && shiftClick) {
                PortalActionResult result = portalService.removeExtraTarget(player.getUniqueId(), isAdmin, portalName, index);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalTargets(player, portalName);
                }
            } else {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                renderer.openTargetDetail(player, portalName, index);
            }
        }));
    }

    private void handleTargetDetailClick(Player player, PortalMenuHolder holder, String portalName, int slot, InventoryClickEvent event) {
        int index = holder.getTargetIndex();
        boolean rightClick = event.isRightClick();
        boolean shiftClick = event.isShiftClick();
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);

        if (slot == PortalMenuRenderer.TARGET_DETAIL_BACK_SLOT) {
            renderer.openPortalTargets(player, portalName);
            return;
        }

        portalService.getPortal(portalName).ifPresent(portal -> {
            if (index < 0 || index >= portal.extraTargets().size()) {
                renderer.openPortalTargets(player, portalName);
                return;
            }
            de.eddi.transferItem.model.PortalTarget target = portal.extraTargets().get(index);
            PortalActionResult result = null;

            if (slot == PortalMenuRenderer.TARGET_DETAIL_DELETE_SLOT) {
                result = portalService.removeExtraTarget(player.getUniqueId(), isAdmin, portalName, index);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalTargets(player, portalName);
                }
                return;
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_WEIGHT_SLOT) {
                int nextWeight = rightClick ? Math.max(1, target.weight() - 1) : target.weight() + 1;
                result = portalService.updateExtraTargetWeight(player.getUniqueId(), isAdmin, portalName, index, nextWeight);
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_SOURCE_SLOT_SLOT) {
                Integer nextSlot;
                if (shiftClick) {
                    nextSlot = null;
                } else if (rightClick) {
                    nextSlot = target.sourceSlot() == null ? null : (target.sourceSlot() <= 0 ? null : target.sourceSlot() - 1);
                } else {
                    nextSlot = target.sourceSlot() == null ? 0 : target.sourceSlot() + 1;
                }
                result = portalService.updateExtraTargetSourceSlot(player.getUniqueId(), isAdmin, portalName, index, nextSlot);
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_ROUTE_TO_SLOT) {
                int maxRoute = portal.extraTargets().size();
                Integer currentRoute = target.routeToIndex();
                Integer nextRoute;
                if (shiftClick) {
                    nextRoute = null;
                } else if (rightClick) {
                    if (currentRoute == null) nextRoute = maxRoute;
                    else if (currentRoute <= -1) nextRoute = null;
                    else nextRoute = currentRoute - 1;
                } else {
                    if (currentRoute == null) nextRoute = -1;
                    else if (currentRoute >= maxRoute) nextRoute = null;
                    else nextRoute = currentRoute + 1;
                }
                result = portalService.updateExtraTargetRouteTo(player.getUniqueId(), isAdmin, portalName, index, nextRoute);
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_SLOT_SLOT) {
                Integer nextSlot;
                if (shiftClick) {
                    nextSlot = null;
                } else if (rightClick) {
                    nextSlot = target.targetSlot() == null ? null : (target.targetSlot() <= 0 ? null : target.targetSlot() - 1);
                } else {
                    nextSlot = target.targetSlot() == null ? 0 : target.targetSlot() + 1;
                }
                result = portalService.updateExtraTargetSlot(player.getUniqueId(), isAdmin, portalName, index, nextSlot);
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_FILTER_MODE_SLOT) {
                de.eddi.transferItem.model.FilterMode nextMode = switch (target.filterMode()) {
                    case null -> de.eddi.transferItem.model.FilterMode.WHITELIST;
                    case WHITELIST -> de.eddi.transferItem.model.FilterMode.BLACKLIST;
                    case BLACKLIST -> null;
                };
                result = portalService.updateExtraTargetFilter(player.getUniqueId(), isAdmin, portalName, index, nextMode, target.filterMaterials());
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_RENAME_SLOT) {
                pendingRenames.put(player.getUniqueId(), new PendingTargetRename(portalName, index, isAdmin));
                player.closeInventory();
                player.sendMessage(net.kyori.adventure.text.Component.text(
                        "Gib den neuen Namen für das Ziel im Chat ein ('reset' zum Zurücksetzen, 'cancel' zum Abbrechen):",
                        net.kyori.adventure.text.format.NamedTextColor.YELLOW));
                return;
            } else if (slot == PortalMenuRenderer.TARGET_DETAIL_DUPLICATE_SLOT) {
                result = portalService.duplicateExtraTarget(player.getUniqueId(), isAdmin, portalName, index);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalTargets(player, portalName);
                }
                return;
            } else if (slot >= PortalMenuRenderer.TARGET_DETAIL_FILTER_START_SLOT) {
                ItemStack cursor = event.getCursor();
                java.util.Set<org.bukkit.Material> mats = new java.util.HashSet<>(target.filterMaterials());
                if (cursor != null && !cursor.getType().isAir()) {
                    mats.add(cursor.getType());
                    de.eddi.transferItem.model.FilterMode mode = target.filterMode() != null
                            ? target.filterMode()
                            : de.eddi.transferItem.model.FilterMode.WHITELIST;
                    result = portalService.updateExtraTargetFilter(player.getUniqueId(), isAdmin, portalName, index, mode, mats);
                } else {
                    ItemStack clicked = event.getCurrentItem();
                    if (clicked != null && !clicked.getType().isAir() && mats.remove(clicked.getType())) {
                        result = portalService.updateExtraTargetFilter(player.getUniqueId(), isAdmin, portalName, index, target.filterMode(), mats);
                    }
                }
            }

            if (result != null) {
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openTargetDetail(player, portalName, index);
                }
            }
        });
    }

    private void handleDetailClick(Player player, String portalName, int slot) {
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);
        switch (slot) {
            case PortalMenuRenderer.DETAIL_BACK_SLOT -> renderer.openPortalList(player);
            case PortalMenuRenderer.DETAIL_PREVIEW_SLOT -> {
                player.closeInventory();
                portalService.getPortal(portalName)
                        .filter(p -> p.hasAccess(player.getUniqueId(), isAdmin))
                        .ifPresentOrElse(
                                portal -> {
                                    wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.AQUA);
                                    CommandMessages.sendSuccess(player, "Wireframe-Vorschau für '" + portalName + "' aktiviert.");
                                },
                                () -> CommandMessages.sendError(player, "Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.")
                        );
            }
            case PortalMenuRenderer.DETAIL_CLONE_SLOT -> renderer.promptCloneInChat(player, portalName);
            case PortalMenuRenderer.DETAIL_EDIT_SLOT -> renderer.openPortalEdit(player, portalName);
            case PortalMenuRenderer.DETAIL_DELETE_SLOT -> deleteAndReturn(player, portalName);
            default -> { }
        }
    }

    private void handleEditClick(Player player, String portalName, int slot, boolean rightClick, boolean shiftClick) {
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);
        switch (slot) {
            case PortalMenuRenderer.EDIT_BACK_SLOT -> renderer.openPortalDetail(player, portalName);
            case PortalMenuRenderer.EDIT_RENAME_SLOT -> renderer.promptRenameInChat(player, portalName);
            case PortalMenuRenderer.EDIT_CHANNEL_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                if (p.channel() != null) {
                    toggleAndRefresh(player, portalName, portalService.setChannel(player.getUniqueId(), isAdmin, portalName, null));
                } else {
                    renderer.promptChannelInChat(player, portalName);
                }
            });
            case PortalMenuRenderer.EDIT_TOGGLE_MINECARTS_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleMinecarts(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_XPORBS_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleXpOrbs(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_DELETE_SLOT -> deleteAndReturn(player, portalName);
            case PortalMenuRenderer.EDIT_POS1_SLOT -> renderer.startInteractivePositionEdit(player, portalName, 1);
            case PortalMenuRenderer.EDIT_POS2_SLOT -> renderer.startInteractivePositionEdit(player, portalName, 2);
            case PortalMenuRenderer.EDIT_GATE_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                if (p.gatePos() != null) {
                    toggleAndRefresh(player, portalName, portalService.clearGate(player.getUniqueId(), isAdmin, portalName));
                } else {
                    Block target = player.getTargetBlockExact(10);
                    if (target == null) {
                        target = player.getLocation().getBlock();
                    }
                    BlockPos pos = new BlockPos(target.getX(), target.getY(), target.getZ());
                    toggleAndRefresh(player, portalName, portalService.setGate(player.getUniqueId(), isAdmin, portalName, target.getWorld().getName(), pos));
                }
            });
            case PortalMenuRenderer.EDIT_PREVIEW_SLOT -> {
                player.closeInventory();
                portalService.getPortal(portalName)
                        .filter(p -> p.hasAccess(player.getUniqueId(), isAdmin))
                        .ifPresentOrElse(
                                portal -> {
                                    wireframeService.showPortalPreview(player.getUniqueId(), portal, Color.AQUA);
                                    CommandMessages.sendSuccess(player, "Wireframe-Vorschau für '" + portalName + "' aktiviert.");
                                },
                                () -> CommandMessages.sendError(player, "Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.")
                        );
            }
            case PortalMenuRenderer.EDIT_TOGGLE_ENABLED_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleEnabled(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_ITEMS_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleTransferItems(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_REDSTONE_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleTransferRedstone(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_TOGGLE_BIDIRECTIONAL_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleBidirectional(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_FILTER_ITEMS_SLOT -> renderer.openPortalFilter(player, portalName);
            case PortalMenuRenderer.EDIT_TOGGLE_FILTER_MODE_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleFilterMode(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_PRESETS_SLOT -> renderer.openPortalPresets(player, portalName);
            case PortalMenuRenderer.EDIT_TOGGLE_NBT_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.toggleMatchNbt(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_MIN_AMOUNT_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                int next = switch (p.minTransferAmount()) {
                    case 1 -> 8;
                    case 8 -> 16;
                    case 16 -> 32;
                    case 32 -> 64;
                    default -> 1;
                };
                toggleAndRefresh(player, portalName, portalService.setMinTransferAmount(player.getUniqueId(), isAdmin, portalName, next));
            });
            case PortalMenuRenderer.EDIT_KEEP_AMOUNT_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                int next = switch (p.keepInSource()) {
                    case 0 -> 1;
                    case 1 -> 8;
                    case 8 -> 16;
                    case 16 -> 32;
                    default -> 0;
                };
                toggleAndRefresh(player, portalName, portalService.setKeepInSource(player.getUniqueId(), isAdmin, portalName, next));
            });
            case PortalMenuRenderer.EDIT_ROUTING_MODE_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                RoutingMode[] modes = RoutingMode.values();
                RoutingMode next = modes[(p.routingMode().ordinal() + 1) % modes.length];
                toggleAndRefresh(player, portalName, portalService.setRoutingMode(player.getUniqueId(), isAdmin, portalName, next));
            });
            case PortalMenuRenderer.EDIT_ADD_TARGET_SLOT -> {
                Block target = player.getTargetBlockExact(10);
                if (target == null) {
                    target = player.getLocation().getBlock();
                }
                BlockPos pos = new BlockPos(target.getX(), target.getY(), target.getZ());
                toggleAndRefresh(player, portalName, portalService.addExtraTarget(player.getUniqueId(), isAdmin, portalName, target.getWorld().getName(), pos, 1));
            }
            case PortalMenuRenderer.EDIT_CLEAR_TARGETS_SLOT ->
                    toggleAndRefresh(player, portalName, portalService.clearExtraTargets(player.getUniqueId(), isAdmin, portalName));
            case PortalMenuRenderer.EDIT_OVERFLOW_SLOT -> portalService.getPortal(portalName).ifPresent(p ->
                    toggleAndRefresh(player, portalName, portalService.setOverflowMode(player.getUniqueId(), isAdmin, portalName, p.overflowMode().next())));
            case PortalMenuRenderer.EDIT_CYCLE_LIMIT_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                int current = p.maxItemsPerCycle();
                int next;
                if (rightClick) {
                    next = shiftClick ? 0 : Math.max(0, current - 1);
                } else {
                    next = current + (shiftClick ? 16 : 1);
                }
                toggleAndRefresh(player, portalName, portalService.setMaxItemsPerCycle(player.getUniqueId(), isAdmin, portalName, next));
            });
            case PortalMenuRenderer.EDIT_TRUSTED_SLOT -> renderer.promptTrustInChat(player, portalName);
            case PortalMenuRenderer.EDIT_MANAGE_TARGETS_SLOT -> renderer.openPortalTargets(player, portalName);
            case PortalMenuRenderer.EDIT_CLONE_SLOT -> renderer.promptCloneInChat(player, portalName);
            default -> { }
        }
    }

    private void handleFilterClick(
            Player player,
            PortalMenuHolder holder,
            String portalName,
            int slot,
            boolean clickedTop,
            boolean shiftClick,
            boolean rightClick,
            ItemStack clickedItem
    ) {
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);
        if (!clickedTop) {
            if (clickedItem != null && !clickedItem.getType().isAir()) {
                PortalActionResult result = shiftClick
                        ? portalService.addNbtFilter(player.getUniqueId(), isAdmin, portalName, clickedItem)
                        : portalService.addFilterMaterial(player.getUniqueId(), isAdmin, portalName, clickedItem.getType());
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
                PortalActionResult result = portalService.toggleFilterMode(player.getUniqueId(), isAdmin, portalName);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalFilter(player, portalName);
                }
            }
            case PortalMenuRenderer.FILTER_DURABILITY_SLOT -> portalService.getPortal(portalName).ifPresent(p -> {
                PortalActionResult result = portalService.setDurabilityFilter(player.getUniqueId(), isAdmin, portalName, p.durabilityFilter().next());
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalFilter(player, portalName);
                }
            });
            case PortalMenuRenderer.FILTER_ENCHANTED_SLOT -> {
                PortalActionResult result = portalService.toggleRequireEnchanted(player.getUniqueId(), isAdmin, portalName);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    renderer.openPortalFilter(player, portalName);
                }
            }
            case PortalMenuRenderer.FILTER_REGEX_SLOT -> {
                if (rightClick) {
                    PortalActionResult result = portalService.setNameLoreRegex(player.getUniqueId(), isAdmin, portalName, null);
                    CommandMessages.sendResult(player, result);
                    if (result.success()) {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                        renderer.openPortalFilter(player, portalName);
                    }
                } else {
                    renderer.promptRegexInChat(player, portalName);
                }
            }
            case PortalMenuRenderer.FILTER_CLEAR_SLOT -> {
                PortalActionResult result = portalService.clearFilter(player.getUniqueId(), isAdmin, portalName);
                CommandMessages.sendResult(player, result);
                if (result.success()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                    renderer.openPortalFilter(player, portalName);
                }
            }
            default -> {
                if (slot >= PortalMenuRenderer.FILTER_ITEMS_START_SLOT) {
                    Optional<String> nbtEncoded = holder.getNbtFilterAtSlot(slot);
                    PortalActionResult result = null;
                    if (nbtEncoded.isPresent()) {
                        result = portalService.removeNbtFilter(player.getUniqueId(), isAdmin, portalName, nbtEncoded.get());
                    } else if (clickedItem != null && !clickedItem.getType().isAir()) {
                        result = portalService.removeFilterMaterial(player.getUniqueId(), isAdmin, portalName, clickedItem.getType());
                    }
                    if (result != null) {
                        CommandMessages.sendResult(player, result);
                        if (result.success()) {
                            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
                            renderer.openPortalFilter(player, portalName);
                        }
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
        boolean isAdmin = PortalMenuRenderer.isAdmin(player);
        PortalActionResult result = portalService.deletePortal(player.getUniqueId(), isAdmin, portalName);
        CommandMessages.sendResult(player, result);
        if (result.success()) {
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_BREAK, 1.0f, 1.0f);
            renderer.openPortalList(player);
        } else {
            player.closeInventory();
        }
    }
}

