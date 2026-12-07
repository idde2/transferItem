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
        PRESETS
    }

    private final MenuType menuType;
    private final String portalName;
    private final Map<Integer, String> slotToPortal = new HashMap<>();
    private final Map<Integer, String> slotToNbtFilter = new HashMap<>();
    private Inventory inventory;

    public PortalMenuHolder(MenuType menuType, String portalName) {
        this.menuType = menuType;
        this.portalName = portalName;
    }

    public static PortalMenuHolder listMenu() {
        return new PortalMenuHolder(MenuType.LIST, null);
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
}

