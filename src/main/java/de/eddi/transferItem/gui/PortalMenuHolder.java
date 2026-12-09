package de.eddi.transferItem.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Custom {@link InventoryHolder} identifying plugin GUI screens and holding menu state.
 */
public class PortalMenuHolder implements InventoryHolder {

    public enum MenuType {
        LIST,
        DETAIL,
        EDIT,
        FILTER,
        PRESETS,
        TARGETS,
        TARGET_DETAIL
    }

    public enum SortMode {
        NAME,
        STATUS,
        TRANSFERS,
        WORLD;

        public SortMode next() {
            SortMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    private final MenuType menuType;
    private final String portalName;
    private final String listFilter;
    private final SortMode sortMode;
    private final int page;
    private final Map<Integer, String> slotToPortal = new HashMap<>();
    private final Map<Integer, String> slotToNbtFilter = new HashMap<>();
    private final Map<Integer, Integer> slotToTargetIndex = new HashMap<>();
    private Inventory inventory;

    public PortalMenuHolder(MenuType menuType, String portalName) {
        this(menuType, portalName, "ALL", SortMode.NAME, 0);
    }

    public PortalMenuHolder(MenuType menuType, String portalName, String listFilter, SortMode sortMode, int page) {
        this.menuType = menuType;
        this.portalName = portalName;
        this.listFilter = listFilter != null ? listFilter : "ALL";
        this.sortMode = sortMode != null ? sortMode : SortMode.NAME;
        this.page = Math.max(0, page);
    }

    public static PortalMenuHolder listMenu() {
        return new PortalMenuHolder(MenuType.LIST, null, "ALL", SortMode.NAME, 0);
    }

    public static PortalMenuHolder listMenu(String filter, SortMode sortMode, int page) {
        return new PortalMenuHolder(MenuType.LIST, null, filter, sortMode, page);
    }

    public static PortalMenuHolder detailMenu(String portalName) {
        return new PortalMenuHolder(MenuType.DETAIL, portalName);
    }

    public static PortalMenuHolder editMenu(String portalName) {
        return new PortalMenuHolder(MenuType.EDIT, portalName);
    }

    public static PortalMenuHolder filterMenu(String portalName) {
        return new PortalMenuHolder(MenuType.FILTER, portalName);
    }

    public static PortalMenuHolder presetsMenu(String portalName) {
        return new PortalMenuHolder(MenuType.PRESETS, portalName);
    }

    public static PortalMenuHolder targetsMenu(String portalName) {
        return new PortalMenuHolder(MenuType.TARGETS, portalName);
    }

    public static PortalMenuHolder targetDetailMenu(String portalName, int targetIndex) {
        PortalMenuHolder holder = new PortalMenuHolder(MenuType.TARGET_DETAIL, portalName);
        holder.bindTargetSlot(0, targetIndex);
        return holder;
    }

    public int getTargetIndex() {
        return getTargetIndexAtSlot(0).orElse(-1);
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public MenuType getMenuType() {
        return menuType;
    }

    public Optional<String> getPortalName() {
        return Optional.ofNullable(portalName);
    }

    public String getListFilter() {
        return listFilter;
    }

    public SortMode getSortMode() {
        return sortMode;
    }

    public int getPage() {
        return page;
    }

    public void bindPortalSlot(int slot, String name) {
        slotToPortal.put(slot, name);
    }

    public Optional<String> getPortalAtSlot(int slot) {
        return Optional.ofNullable(slotToPortal.get(slot));
    }

    public void bindNbtFilterSlot(int slot, String encodedNbt) {
        slotToNbtFilter.put(slot, encodedNbt);
    }

    public Optional<String> getNbtFilterAtSlot(int slot) {
        return Optional.ofNullable(slotToNbtFilter.get(slot));
    }

    public void bindTargetSlot(int slot, int targetIndex) {
        slotToTargetIndex.put(slot, targetIndex);
    }

    public Optional<Integer> getTargetIndexAtSlot(int slot) {
        return Optional.ofNullable(slotToTargetIndex.get(slot));
    }
}
