package de.eddi.transferItem.gui;

import de.eddi.transferItem.model.PluginConstants;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.PortalTarget;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.PortalSetupService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Builds and opens inventory-based portal management screens.
 */
public class PortalMenuRenderer {

    public static final int LIST_BACK_SLOT = 0;
    public static final int LIST_STATS_SLOT = 8;
    public static final int LIST_PREV_PAGE_SLOT = 45;
    public static final int LIST_SORT_SLOT = 48;
    public static final int LIST_FILTER_SLOT = 49;
    public static final int LIST_NEXT_PAGE_SLOT = 53;

    public static final int DETAIL_BACK_SLOT = 0;
    public static final int DETAIL_INFO_SLOT = 13;
    public static final int DETAIL_PREVIEW_SLOT = 29;
    public static final int DETAIL_CLONE_SLOT = 30;
    public static final int DETAIL_EDIT_SLOT = 31;
    public static final int DETAIL_DELETE_SLOT = 33;

    public static final int EDIT_BACK_SLOT = 0;
    public static final int EDIT_CHANNEL_SLOT = 8;

    public static final int EDIT_POS1_SLOT = 10;
    public static final int EDIT_POS2_SLOT = 11;
    public static final int EDIT_TOGGLE_ENABLED_SLOT = 13;
    public static final int EDIT_GATE_SLOT = 15;
    public static final int EDIT_TOGGLE_NBT_SLOT = 16;

    public static final int EDIT_TOGGLE_XPORBS_SLOT = 19;
    public static final int EDIT_TOGGLE_ITEMS_SLOT = 20;
    public static final int EDIT_FILTER_ITEMS_SLOT = 24;
    public static final int EDIT_PRESETS_SLOT = 25;

    public static final int EDIT_TOGGLE_MINECARTS_SLOT = 28;
    public static final int EDIT_TOGGLE_REDSTONE_SLOT = 29;
    public static final int EDIT_RENAME_SLOT = 31;
    public static final int EDIT_TOGGLE_FILTER_MODE_SLOT = 33;
    public static final int EDIT_TOGGLE_BIDIRECTIONAL_SLOT = 34;

    public static final int EDIT_OVERFLOW_SLOT = 39;
    public static final int EDIT_CYCLE_LIMIT_SLOT = 40;
    public static final int EDIT_TRUSTED_SLOT = 41;

    public static final int EDIT_MIN_AMOUNT_SLOT = 45;
    public static final int EDIT_KEEP_AMOUNT_SLOT = 46;
    public static final int EDIT_MANAGE_TARGETS_SLOT = 47;
    public static final int EDIT_ADD_TARGET_SLOT = 48;
    public static final int EDIT_CLEAR_TARGETS_SLOT = 49;
    public static final int EDIT_PREVIEW_SLOT = 50;
    public static final int EDIT_ROUTING_MODE_SLOT = 51;
    public static final int EDIT_CLONE_SLOT = 52;
    public static final int EDIT_DELETE_SLOT = 53;

    public static final int FILTER_BACK_SLOT = 0;
    public static final int FILTER_DURABILITY_SLOT = 2;
    public static final int FILTER_MODE_SLOT = 4;
    public static final int FILTER_ENCHANTED_SLOT = 5;
    public static final int FILTER_REGEX_SLOT = 6;
    public static final int FILTER_CLEAR_SLOT = 8;
    public static final int FILTER_ITEMS_START_SLOT = 9;

    public static final int PRESETS_EXPORT_SLOT = 20;
    public static final int PRESETS_BACK_SLOT = 22;
    public static final int PRESETS_IMPORT_SLOT = 24;

    public static final int TARGETS_BACK_SLOT = 0;
    public static final int TARGETS_ADD_SLOT = 4;
    public static final int TARGETS_START_SLOT = 9;

    public static final int TARGET_DETAIL_BACK_SLOT = 0;
    public static final int TARGET_DETAIL_DELETE_SLOT = 8;
    public static final int TARGET_DETAIL_WEIGHT_SLOT = 10;
    public static final int TARGET_DETAIL_SOURCE_SLOT_SLOT = 11;
    public static final int TARGET_DETAIL_SLOT_SLOT = 12;
    public static final int TARGET_DETAIL_ROUTE_TO_SLOT = 13;
    public static final int TARGET_DETAIL_FILTER_MODE_SLOT = 14;
    public static final int TARGET_DETAIL_RENAME_SLOT = 15;
    public static final int TARGET_DETAIL_DUPLICATE_SLOT = 16;
    public static final int TARGET_DETAIL_FILTER_START_SLOT = 27;

    private static final int[] LIST_PORTAL_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final PortalService portalService;
    private final PortalSetupService setupService;

    public PortalMenuRenderer(PortalService portalService, PortalSetupService setupService) {
        this.portalService = portalService;
        this.setupService = setupService;
    }

    public static boolean isAdmin(Player player) {
        return player != null && player.hasPermission(PluginConstants.ADMIN_PERMISSION);
    }

    public void openPortalList(Player player) {
        openPortalList(player, "ALL", PortalMenuHolder.SortMode.NAME, 0);
    }

    public void openPortalList(Player player, String filter) {
        openPortalList(player, filter, PortalMenuHolder.SortMode.NAME, 0);
    }

    public void openPortalList(Player player, String filter, PortalMenuHolder.SortMode sortMode, int requestedPage) {
        boolean isAdmin = isAdmin(player);
        String effectiveFilter = ("SERVER".equals(filter) && !isAdmin) ? "ALL" : filter;
        PortalMenuHolder.SortMode effectiveSort = sortMode != null ? sortMode : PortalMenuHolder.SortMode.NAME;

        List<Portal> allPlayerPortals = portalService.getPlayerPortals(player.getUniqueId());
        List<Portal> filteredPortals = switch (effectiveFilter) {
            case "ACTIVE" -> allPlayerPortals.stream().filter(Portal::enabled).toList();
            case "PAUSED" -> allPlayerPortals.stream().filter(p -> !p.enabled()).toList();
            case "CHANNEL" -> allPlayerPortals.stream().filter(p -> p.channel() != null).toList();
            case "SERVER" -> portalService.getAllPortals();
            default -> allPlayerPortals;
        };

        Comparator<Portal> comparator = switch (effectiveSort) {
            case NAME -> Comparator.comparing(Portal::name, String.CASE_INSENSITIVE_ORDER);
            case STATUS -> Comparator.comparing(Portal::enabled).reversed()
                    .thenComparing(Portal::name, String.CASE_INSENSITIVE_ORDER);
            case TRANSFERS -> Comparator.comparingLong(Portal::transferredItems).reversed()
                    .thenComparing(Portal::name, String.CASE_INSENSITIVE_ORDER);
            case WORLD -> Comparator.comparing(Portal::world1, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Portal::name, String.CASE_INSENSITIVE_ORDER);
        };
        List<Portal> playerPortals = filteredPortals.stream().sorted(comparator).toList();

        int pageSize = LIST_PORTAL_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) playerPortals.size() / pageSize));
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));

        PortalMenuHolder holder = PortalMenuHolder.listMenu(effectiveFilter, effectiveSort, page);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                text("Portal Manager [" + effectiveFilter + "] (" + (page + 1) + "/" + totalPages + ")", NamedTextColor.GOLD));
        holder.setInventory(inventory);

        inventory.setItem(LIST_BACK_SLOT, createItem(
                Material.BARRIER,
                text("Schließen", NamedTextColor.RED),
                text("Menü schließen", NamedTextColor.GRAY)
        ));

        inventory.setItem(LIST_STATS_SLOT, createItem(
                Material.PAPER,
                text("Statistiken", NamedTextColor.YELLOW),
                text("Deine Portale: " + allPlayerPortals.size(), NamedTextColor.GRAY),
                text("Gesamt auf Server: " + portalService.getTotalPortalCount(), NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(LIST_SORT_SLOT, createItem(
                Material.HOPPER,
                text("Sortierung: " + effectiveSort.name(), NamedTextColor.YELLOW),
                text("Klicken zum Wechseln (NAME / STATUS / TRANSFERS / WORLD)", NamedTextColor.GRAY)
        ));

        String filterCycleText = isAdmin
                ? "Klicken zum Wechseln (ALL / ACTIVE / PAUSED / CHANNEL / SERVER)"
                : "Klicken zum Wechseln (ALL / ACTIVE / PAUSED / CHANNEL)";
        inventory.setItem(LIST_FILTER_SLOT, createItem(
                Material.COMPASS,
                text("Filter: " + effectiveFilter, NamedTextColor.AQUA),
                text(filterCycleText, NamedTextColor.GRAY)
        ));

        if (page > 0) {
            inventory.setItem(LIST_PREV_PAGE_SLOT, createItem(
                    Material.ARROW,
                    text("← Vorherige Seite", NamedTextColor.GREEN),
                    text("Seite " + page + " von " + totalPages, NamedTextColor.GRAY)
            ));
        }
        if (page + 1 < totalPages) {
            inventory.setItem(LIST_NEXT_PAGE_SLOT, createItem(
                    Material.ARROW,
                    text("Nächste Seite →", NamedTextColor.GREEN),
                    text("Seite " + (page + 2) + " von " + totalPages, NamedTextColor.GRAY)
            ));
        }

        if (playerPortals.isEmpty()) {
            inventory.setItem(22, createItem(
                    Material.PAPER,
                    text("Keine Portale", NamedTextColor.GRAY),
                    text("Erstelle ein Portal mit /portal create", NamedTextColor.RED)
            ));
        } else {
            boolean showOwner = "SERVER".equals(effectiveFilter);
            int start = page * pageSize;
            int end = Math.min(playerPortals.size(), start + pageSize);
            for (int i = start; i < end; i++) {
                Portal portal = playerPortals.get(i);
                int slot = LIST_PORTAL_SLOTS[i - start];
                inventory.setItem(slot, createPortalListItem(portal, showOwner));
                holder.bindPortalSlot(slot, portal.name());
            }
        }

        player.openInventory(inventory);
    }

    public void openPortalDetail(Player player, String portalName) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty() || !portalOpt.get().hasAccess(player.getUniqueId(), isAdmin(player))) {
            player.sendMessage(text("Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.", NamedTextColor.RED));
            openPortalList(player);
            return;
        }

        Portal portal = portalOpt.get();
        PortalMenuHolder holder = PortalMenuHolder.detailMenu(portal.name());
        Inventory inventory = Bukkit.createInventory(holder, 45, text("Portal: " + portal.name(), NamedTextColor.GOLD));
        holder.setInventory(inventory);

        inventory.setItem(DETAIL_BACK_SLOT, createItem(
                Material.BARRIER,
                text("← Zurück", NamedTextColor.GRAY),
                text("Zur Portal-Übersicht", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(DETAIL_INFO_SLOT, createPortalDetailItem(portal));

        inventory.setItem(DETAIL_PREVIEW_SLOT, createItem(
                Material.ENDER_EYE,
                text("Wireframe anzeigen", NamedTextColor.AQUA),
                text("Blendet die Portal-Grenzen kurz ein", NamedTextColor.GRAY)
        ));

        inventory.setItem(DETAIL_CLONE_SLOT, createItem(
                Material.SLIME_BALL,
                text("Portal klonen", NamedTextColor.GREEN),
                text("Kopiert Einstellungen in ein neues Portal", NamedTextColor.GRAY)
        ));

        inventory.setItem(DETAIL_EDIT_SLOT, createItem(
                Material.ANVIL,
                text("Bearbeiten", NamedTextColor.YELLOW),
                text("Positionen, Filter & Routing ändern", NamedTextColor.GRAY)
        ));

        inventory.setItem(DETAIL_DELETE_SLOT, createItem(
                Material.TNT,
                text("Löschen", NamedTextColor.RED),
                text("Portal permanent entfernen", NamedTextColor.DARK_GRAY)
        ));

        player.openInventory(inventory);
    }

    public void openPortalEdit(Player player, String portalName) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty() || !portalOpt.get().hasAccess(player.getUniqueId(), isAdmin(player))) {
            player.sendMessage(text("Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.", NamedTextColor.RED));
            openPortalList(player);
            return;
        }

        Portal portal = portalOpt.get();
        PortalMenuHolder holder = PortalMenuHolder.editMenu(portal.name());
        Inventory inventory = Bukkit.createInventory(holder, 54, text("Edit: " + portal.name(), NamedTextColor.GOLD));
        holder.setInventory(inventory);

        // Gruppe 1: Navigation, Meta, Entities, Löschen (Row 0)
        inventory.setItem(EDIT_BACK_SLOT, createItem(
                Material.BARRIER,
                text("← Zurück", NamedTextColor.GRAY),
                text("Zurück zu den Portal-Details", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_RENAME_SLOT, createItem(
                Material.NAME_TAG,
                text("Umbenennen", NamedTextColor.WHITE),
                text("Sendet den Rename-Befehl in den Chat", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_CHANNEL_SLOT, createItem(
                Material.ENDER_CHEST,
                text("Kanal: " + (portal.channel() != null ? portal.channel() : "Keiner"), NamedTextColor.LIGHT_PURPLE),
                text(portal.channel() != null ? "Klicken zum Entfernen" : "Klicken um Kanal im Chat zu setzen", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_MINECARTS_SLOT, createItem(
                Material.MINECART,
                text("Minecart-Transfer: " + (portal.transferMinecarts() ? "AN" : "AUS"), portal.transferMinecarts() ? NamedTextColor.GREEN : NamedTextColor.RED),
                text("Klicken zum Umschalten", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_XPORBS_SLOT, createItem(
                Material.EXPERIENCE_BOTTLE,
                text("XP-Orb-Transfer: " + (portal.transferXpOrbs() ? "AN" : "AUS"), portal.transferXpOrbs() ? NamedTextColor.GREEN : NamedTextColor.RED),
                text("Klicken zum Umschalten", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_DELETE_SLOT, createItem(
                Material.TNT,
                text("Löschen", NamedTextColor.RED),
                text("Portal permanent entfernen", NamedTextColor.DARK_GRAY)
        ));

        // Gruppe 2: Positionen, Gate & Vorschau (Row 2 links: 18..21)
        inventory.setItem(EDIT_POS1_SLOT, createItem(
                Material.ENDER_PEARL,
                text("Pos1 ändern", NamedTextColor.YELLOW),
                text("Aktuell: " + portal.world1() + " " + portal.pos1().compact(), NamedTextColor.GRAY),
                text("Klicke, dann wähle einen Block in der Welt", NamedTextColor.AQUA)
        ));

        inventory.setItem(EDIT_POS2_SLOT, createItem(
                Material.ENDER_EYE,
                text("Pos2 ändern", NamedTextColor.AQUA),
                text("Aktuell: " + portal.world2() + " " + portal.pos2().compact(), NamedTextColor.GRAY),
                text("Klicke, dann wähle einen Block in der Welt", NamedTextColor.AQUA)
        ));

        inventory.setItem(EDIT_GATE_SLOT, createItem(
                Material.REDSTONE_TORCH,
                text("Redstone-Gate: " + (portal.gatePos() != null ? portal.gatePos().compact() : "Aus"), NamedTextColor.YELLOW),
                text(portal.gatePos() != null ? "Klicken zum Entfernen" : "Klicken zum Setzen (Blickrichtung)", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_PREVIEW_SLOT, createItem(
                Material.SPYGLASS,
                text("Wireframe anzeigen", NamedTextColor.AQUA),
                text("Zeigt Pos1, Pos2, Extra-Ziele & Gate", NamedTextColor.GRAY)
        ));

        // Gruppe 3: Basis-Transfer-Schalter (Row 2 rechts: 23..26)
        inventory.setItem(EDIT_TOGGLE_ENABLED_SLOT, createItem(
                portal.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                text("Status: " + (portal.enabled() ? "Aktiv" : "Pausiert"), portal.enabled() ? NamedTextColor.GREEN : NamedTextColor.GRAY),
                text("Klicken zum Umschalten", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_ITEMS_SLOT, createItem(
                portal.transferItems() ? Material.CHEST : Material.BARRIER,
                text("Item-Transfer: " + (portal.transferItems() ? "An" : "Aus"), portal.transferItems() ? NamedTextColor.AQUA : NamedTextColor.RED),
                text("Klicken zum Umschalten", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_REDSTONE_SLOT, createItem(
                Material.REDSTONE,
                text("Redstone-Transfer: " + (portal.transferRedstone() ? "An" : "Aus"), portal.transferRedstone() ? NamedTextColor.RED : NamedTextColor.GRAY),
                text("Klicken zum Umschalten", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_BIDIRECTIONAL_SLOT, createItem(
                Material.COMPASS,
                text("Bidirektional: " + (portal.bidirectional() ? "An" : "Aus"), portal.bidirectional() ? NamedTextColor.YELLOW : NamedTextColor.GRAY),
                text("Items & Entities auch von Pos2 nach Pos1", NamedTextColor.DARK_GRAY)
        ));

        // Gruppe 4: Filter & Mengen (Row 4 links: 36..41)
        inventory.setItem(EDIT_FILTER_ITEMS_SLOT, createItem(
                Material.CHEST_MINECART,
                text("Item-Filter bearbeiten", NamedTextColor.GOLD),
                text("Materialien: " + portal.itemFilter().size() + " | NBT: " + portal.nbtFilters().size() + " | Tags: " + portal.tagFilters().size(), NamedTextColor.GRAY),
                text("Items per Klick hinzufügen/entfernen", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_FILTER_MODE_SLOT, createItem(
                Material.HOPPER,
                text("Filter-Modus: " + portal.filterMode().name(), NamedTextColor.LIGHT_PURPLE),
                text("Klicken zum Umschalten (Whitelist/Blacklist)", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_PRESETS_SLOT, createItem(
                Material.BOOK,
                text("Filter-Preset wählen", NamedTextColor.LIGHT_PURPLE),
                text("Klicken um ein Preset anzuwenden", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_TOGGLE_NBT_SLOT, createItem(
                Material.ENCHANTED_BOOK,
                text("NBT-Matching: " + (portal.matchNbt() ? "AN" : "AUS"), portal.matchNbt() ? NamedTextColor.GREEN : NamedTextColor.RED),
                text("Aktive NBT-Filter: " + portal.nbtFilters().size(), NamedTextColor.GRAY),
                text("Klicken zum Umschalten", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_MIN_AMOUNT_SLOT, createItem(
                Material.IRON_INGOT,
                text("Mindestmenge (min): " + portal.minTransferAmount(), NamedTextColor.AQUA),
                text("Klicken zum Wechseln (1 / 8 / 16 / 32 / 64)", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_KEEP_AMOUNT_SLOT, createItem(
                Material.BARREL,
                text("Restmenge (keep): " + portal.keepInSource(), NamedTextColor.GOLD),
                text("Klicken zum Wechseln (0 / 1 / 8 / 16 / 32)", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_ROUTING_MODE_SLOT, createItem(
                Material.REPEATER,
                text("Routing: " + portal.routingMode().name(), NamedTextColor.AQUA),
                text("Extra-Ziele: " + portal.extraTargets().size(), NamedTextColor.GRAY),
                text("Klicken zum Wechseln", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_ADD_TARGET_SLOT, createItem(
                Material.ENDER_EYE,
                text("Extra-Ziel hinzufügen", NamedTextColor.GREEN),
                text("Setzt Ziel auf Block in Blickrichtung", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_CLEAR_TARGETS_SLOT, createItem(
                Material.LAVA_BUCKET,
                text("Extra-Ziele leeren (" + portal.extraTargets().size() + ")", NamedTextColor.RED),
                text("Klicken um alle Extra-Ziele zu entfernen", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_OVERFLOW_SLOT, createItem(
                Material.DISPENSER,
                text("Overflow: " + portal.overflowMode().name(), NamedTextColor.GOLD),
                text("Verhalten wenn alle Ziele voll sind", NamedTextColor.GRAY),
                text("Klicken: WAIT → DROP → TRASH", NamedTextColor.DARK_GRAY)
        ));

        String cycleText = portal.maxItemsPerCycle() == 0 ? "Unbegrenzt" : String.valueOf(portal.maxItemsPerCycle());
        inventory.setItem(EDIT_CYCLE_LIMIT_SLOT, createItem(
                Material.CLOCK,
                text("Durchsatz-Limit: " + cycleText, NamedTextColor.AQUA),
                text("Linksklick: +1 (Shift: +16)", NamedTextColor.GRAY),
                text("Rechtsklick: -1 (Shift: Unbegrenzt)", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(EDIT_TRUSTED_SLOT, createItem(
                Material.PLAYER_HEAD,
                text("Trusted-Spieler (" + portal.trustedPlayers().size() + ")", NamedTextColor.GREEN),
                text("Klicken für Chat-Befehl (/portal modify ... trust)", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_MANAGE_TARGETS_SLOT, createItem(
                Material.ENDER_CHEST,
                text("Ziele verwalten (" + (portal.extraTargets().size() + 2) + ")", NamedTextColor.LIGHT_PURPLE),
                text("Einzelne Ziele gewichten oder löschen", NamedTextColor.GRAY)
        ));

        inventory.setItem(EDIT_CLONE_SLOT, createItem(
                Material.SLIME_BALL,
                text("Portal klonen", NamedTextColor.GREEN),
                text("Klicken um Kopie zu erstellen", NamedTextColor.GRAY)
        ));

        player.openInventory(inventory);
    }

    public void openPortalFilter(Player player, String portalName) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty() || !portalOpt.get().hasAccess(player.getUniqueId(), isAdmin(player))) {
            player.sendMessage(text("Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.", NamedTextColor.RED));
            openPortalList(player);
            return;
        }

        Portal portal = portalOpt.get();
        PortalMenuHolder holder = PortalMenuHolder.filterMenu(portal.name());
        Inventory inventory = Bukkit.createInventory(holder, 54, text("Filter: " + portal.name(), NamedTextColor.GOLD));
        holder.setInventory(inventory);

        inventory.setItem(FILTER_BACK_SLOT, createItem(
                Material.BARRIER,
                text("← Zurück", NamedTextColor.GRAY),
                text("Zurück zum Edit-Menü", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(FILTER_MODE_SLOT, createItem(
                Material.HOPPER,
                text("Modus: " + portal.filterMode().name() + (portal.matchNbt() ? " [NBT AN]" : ""), NamedTextColor.LIGHT_PURPLE),
                text("Klicken zum Umschalten (Whitelist/Blacklist)", NamedTextColor.GRAY),
                text("Unten Normal-Klick: Material-Filter", NamedTextColor.DARK_GRAY),
                text("Unten Shift-Klick: Exakter NBT-Filter", NamedTextColor.AQUA)
        ));

        inventory.setItem(FILTER_DURABILITY_SLOT, createItem(
                Material.ANVIL,
                text("Haltbarkeit: " + portal.durabilityFilter().name(), NamedTextColor.YELLOW),
                text("Klicken: ANY → FULL_ONLY → DAMAGED_ONLY", NamedTextColor.GRAY)
        ));

        inventory.setItem(FILTER_ENCHANTED_SLOT, createItem(
                Material.ENCHANTED_BOOK,
                text("Nur Verzaubert: " + (portal.requireEnchanted() ? "AN" : "AUS"), NamedTextColor.AQUA),
                text("Klicken zum Umschalten", NamedTextColor.GRAY)
        ));

        String regexText = portal.nameLoreRegex() != null ? portal.nameLoreRegex() : "Keiner";
        inventory.setItem(FILTER_REGEX_SLOT, createItem(
                Material.NAME_TAG,
                text("Name/Lore-Regex: " + regexText, NamedTextColor.GREEN),
                text("Linksklick: Regex setzen", NamedTextColor.GRAY),
                text("Rechtsklick: Regex entfernen", NamedTextColor.RED)
        ));

        inventory.setItem(FILTER_CLEAR_SLOT, createItem(
                Material.TNT,
                text("Filter leeren", NamedTextColor.RED),
                text("Entfernt alle Material- & NBT-Filter", NamedTextColor.DARK_GRAY)
        ));

        List<Material> sorted = portal.itemFilter().stream()
                .sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
                .toList();

        int slot = FILTER_ITEMS_START_SLOT;
        for (Material mat : sorted) {
            if (slot >= 54) {
                break;
            }
            inventory.setItem(slot++, createItem(
                    mat,
                    text(mat.name(), NamedTextColor.AQUA),
                    text("Material-Filter", NamedTextColor.GRAY),
                    text("Klicken zum Entfernen", NamedTextColor.RED)
            ));
        }

        for (String encodedNbt : portal.nbtFilters()) {
            if (slot >= 54) {
                break;
            }
            ItemStack decoded = Portal.decodeItemStack(encodedNbt);
            if (decoded == null) {
                continue;
            }
            ItemMeta meta = decoded.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.hasLore() && meta.lore() != null
                        ? new ArrayList<>(meta.lore())
                        : new ArrayList<>();
                lore.add(text("Exakter NBT/Component-Filter", NamedTextColor.LIGHT_PURPLE));
                lore.add(text("Klicken zum Entfernen", NamedTextColor.RED));
                meta.lore(lore);
                decoded.setItemMeta(meta);
            }
            holder.bindNbtFilterSlot(slot, encodedNbt);
            inventory.setItem(slot++, decoded);
        }

        player.openInventory(inventory);
    }

    public void openPortalPresets(Player player, String portalName) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty() || !portalOpt.get().hasAccess(player.getUniqueId(), isAdmin(player))) {
            player.sendMessage(text("Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.", NamedTextColor.RED));
            openPortalList(player);
            return;
        }

        PortalMenuHolder holder = PortalMenuHolder.presetsMenu(portalName);
        Inventory inventory = Bukkit.createInventory(holder, 27, text("Presets: " + portalName, NamedTextColor.LIGHT_PURPLE));
        holder.setInventory(inventory);

        inventory.setItem(PRESETS_BACK_SLOT, createItem(
                Material.ARROW,
                text("Zurück", NamedTextColor.GRAY),
                text("Zurück zum Bearbeiten", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(PRESETS_EXPORT_SLOT, createItem(
                Material.WRITABLE_BOOK,
                text("Presets exportieren", NamedTextColor.YELLOW),
                text("Sendet Base64-Export-Codes in den Chat", NamedTextColor.GRAY)
        ));

        inventory.setItem(PRESETS_IMPORT_SLOT, createItem(
                Material.BOOK,
                text("Preset importieren", NamedTextColor.GREEN),
                text("Importiert ein Preset per Base64-Code", NamedTextColor.GRAY)
        ));

        int slot = 0;
        for (String presetName : portalService.getFilterPresetNames()) {
            if (slot >= 18) break;
            inventory.setItem(slot++, createItem(
                    Material.ENCHANTED_BOOK,
                    text(presetName, NamedTextColor.AQUA),
                    text("Klicken zum Anwenden", NamedTextColor.GRAY)
            ));
        }
        player.openInventory(inventory);
    }

    public void openPortalTargets(Player player, String portalName) {
        Optional<Portal> portalOpt = portalService.getPortal(portalName);
        if (portalOpt.isEmpty() || !portalOpt.get().hasAccess(player.getUniqueId(), isAdmin(player))) {
            player.sendMessage(text("Portal '" + portalName + "' wurde nicht gefunden oder gehört dir nicht.", NamedTextColor.RED));
            openPortalList(player);
            return;
        }

        Portal portal = portalOpt.get();
        PortalMenuHolder holder = PortalMenuHolder.targetsMenu(portal.name());
        Inventory inventory = Bukkit.createInventory(holder, 54, text("Extra-Ziele: " + portal.name(), NamedTextColor.LIGHT_PURPLE));
        holder.setInventory(inventory);

        inventory.setItem(TARGETS_BACK_SLOT, createItem(
                Material.BARRIER,
                text("← Zurück", NamedTextColor.GRAY),
                text("Zurück zum Edit-Menü", NamedTextColor.DARK_GRAY)
        ));

        inventory.setItem(TARGETS_ADD_SLOT, createItem(
                Material.ENDER_PEARL,
                text("Ziel hinzufügen", NamedTextColor.GREEN),
                text("Setzt angeschauten Block als neues Extra-Ziel", NamedTextColor.GRAY)
        ));

        List<PortalTarget> targets = portal.extraTargets();
        int pos1LinkedIdx = -1;
        int pos2LinkedIdx = -1;
        for (int i = 0; i < targets.size(); i++) {
            PortalTarget t = targets.get(i);
            if (pos1LinkedIdx == -1 && t.world().equals(portal.world1()) && t.pos().equals(portal.pos1())) {
                pos1LinkedIdx = i;
            } else if (pos2LinkedIdx == -1 && t.world().equals(portal.world2()) && t.pos().equals(portal.pos2())) {
                pos2LinkedIdx = i;
            }
        }

        PortalTarget pos1Target = pos1LinkedIdx >= 0 ? targets.get(pos1LinkedIdx) : new PortalTarget(portal.world1(), portal.pos1());
        String pos1Title = pos1Target.label() != null ? pos1Target.label() + " (Pos1)" : "Pos1 (Standard-Quelle)";
        inventory.setItem(TARGETS_START_SLOT, createItem(
                resolveTargetIcon(pos1Target),
                text(pos1Title, NamedTextColor.YELLOW),
                text("Welt: " + portal.world1(), NamedTextColor.GRAY),
                text("Pos: " + portal.pos1().formatted(), NamedTextColor.YELLOW),
                text("Klick: Pos1 konfigurieren", NamedTextColor.GREEN)
        ));

        PortalTarget pos2Target = pos2LinkedIdx >= 0 ? targets.get(pos2LinkedIdx) : new PortalTarget(portal.world2(), portal.pos2());
        String pos2Title = pos2Target.label() != null ? pos2Target.label() + " (Pos2)" : "Pos2 (Standard-Ziel)";
        inventory.setItem(TARGETS_START_SLOT + 1, createItem(
                resolveTargetIcon(pos2Target),
                text(pos2Title, NamedTextColor.AQUA),
                text("Welt: " + portal.world2(), NamedTextColor.GRAY),
                text("Pos: " + portal.pos2().formatted(), NamedTextColor.YELLOW),
                text("Klick: Pos2 konfigurieren", NamedTextColor.GREEN)
        ));

        int displayOffset = 0;
        for (int i = 0; i < targets.size() && TARGETS_START_SLOT + 2 + displayOffset < 54; i++) {
            if (i == pos1LinkedIdx || i == pos2LinkedIdx) {
                continue;
            }
            PortalTarget target = targets.get(i);
            int slot = TARGETS_START_SLOT + 2 + displayOffset++;
            holder.bindTargetSlot(slot, i);
            String slotText = target.targetSlot() == null ? "Auto" : "Slot " + target.targetSlot();
            String filterText = target.filterMode() == null
                    ? "Portal-Filter"
                    : target.filterMode().name() + " (" + target.filterMaterials().size() + ")";
            inventory.setItem(slot, createItem(
                    resolveTargetIcon(target),
                    text(target.displayName(i + 1) + " (Gewicht: " + target.weight() + ")", NamedTextColor.AQUA),
                    text("Welt: " + target.world(), NamedTextColor.GRAY),
                    text("Pos: " + target.pos().formatted(), NamedTextColor.YELLOW),
                    text("Ziel-Slot: " + slotText + " | Filter: " + filterText, NamedTextColor.GOLD),
                    text("Linksklick: Ziel konfigurieren", NamedTextColor.GREEN),
                    text("Shift + Rechtsklick: Ziel entfernen", NamedTextColor.RED)
            ));
        }

        player.openInventory(inventory);
    }

    private Material resolveTargetIcon(PortalTarget target) {
        org.bukkit.World world = Bukkit.getWorld(target.world());
        if (world != null) {
            Material type = world.getBlockAt(target.pos().x(), target.pos().y(), target.pos().z()).getType();
            if (type.isItem() && !type.isAir()) {
                return type;
            }
        }
        return Material.CHEST;
    }

    public void openTargetDetail(Player player, String portalName, int targetIndex) {
        Portal portal = portalService.getPortal(portalName).orElse(null);
        if (portal == null || !portal.hasAccess(player.getUniqueId(), isAdmin(player))) {
            player.closeInventory();
            return;
        }
        List<PortalTarget> targets = portal.extraTargets();
        if (targetIndex < 0 || targetIndex >= targets.size()) {
            openPortalTargets(player, portalName);
            return;
        }
        PortalTarget target = targets.get(targetIndex);
        PortalMenuHolder holder = PortalMenuHolder.targetDetailMenu(portal.name(), targetIndex);
        Inventory inventory = Bukkit.createInventory(holder, 54, text(target.displayName(targetIndex + 1) + " konfigurieren", NamedTextColor.DARK_PURPLE));
        holder.setInventory(inventory);

        inventory.setItem(TARGET_DETAIL_BACK_SLOT, createItem(
                Material.ARROW,
                text("Zurück zu den Zielen", NamedTextColor.YELLOW)
        ));
        inventory.setItem(4, createItem(
                resolveTargetIcon(target),
                text(target.displayName(targetIndex + 1), NamedTextColor.AQUA),
                text("Welt: " + target.world(), NamedTextColor.GRAY),
                text("Pos: " + target.pos().formatted(), NamedTextColor.YELLOW)
        ));
        inventory.setItem(TARGET_DETAIL_DELETE_SLOT, createItem(
                Material.BARRIER,
                text("Ziel entfernen", NamedTextColor.RED)
        ));
        inventory.setItem(TARGET_DETAIL_WEIGHT_SLOT, createItem(
                Material.EMERALD,
                text("Gewicht: " + target.weight(), NamedTextColor.GREEN),
                text("Linksklick: +1 | Rechtsklick: -1", NamedTextColor.GRAY)
        ));
        String sourceSlotText = target.sourceSlot() == null ? "Auto" : "Slot " + target.sourceSlot();
        inventory.setItem(TARGET_DETAIL_SOURCE_SLOT_SLOT, createItem(
                Material.DISPENSER,
                text("Quell-Slot: " + sourceSlotText, NamedTextColor.AQUA),
                text("Linksklick: +1 | Rechtsklick: -1", NamedTextColor.GRAY),
                text("Shift + Klick: Auf Auto zurücksetzen", NamedTextColor.YELLOW)
        ));
        String slotText = target.targetSlot() == null ? "Auto" : "Slot " + target.targetSlot();
        inventory.setItem(TARGET_DETAIL_SLOT_SLOT, createItem(
                Material.HOPPER,
                text("Ziel-Slot: " + slotText, NamedTextColor.GOLD),
                text("Linksklick: +1 | Rechtsklick: -1", NamedTextColor.GRAY),
                text("Shift + Klick: Auf Auto zurücksetzen", NamedTextColor.YELLOW)
        ));
        Integer routeIdx = target.routeToIndex();
        String routeText;
        if (routeIdx == null) {
            routeText = "Aus (nur Empfänger)";
        } else if (routeIdx == -1) {
            routeText = "Pos1";
        } else if (routeIdx == 0) {
            routeText = "Pos2";
        } else if (routeIdx >= 1 && routeIdx <= targets.size()) {
            routeText = targets.get(routeIdx - 1).displayName(routeIdx);
        } else {
            routeText = "Ziel #" + routeIdx;
        }
        inventory.setItem(TARGET_DETAIL_ROUTE_TO_SLOT, createItem(
                Material.ENDER_PEARL,
                text("Routen zu: " + routeText, NamedTextColor.LIGHT_PURPLE),
                text("Linksklick: Nächstes Ziel | Rechtsklick: Vorheriges", NamedTextColor.GRAY),
                text("Shift + Klick: Routing deaktivieren", NamedTextColor.YELLOW)
        ));
        String filterModeText = target.filterMode() == null ? "Portal-Filter erben" : target.filterMode().name();
        inventory.setItem(TARGET_DETAIL_FILTER_MODE_SLOT, createItem(
                Material.COMPARATOR,
                text("Filter-Modus: " + filterModeText, NamedTextColor.AQUA),
                text("Klick: Modus wechseln", NamedTextColor.GRAY)
        ));
        inventory.setItem(TARGET_DETAIL_RENAME_SLOT, createItem(
                Material.NAME_TAG,
                text("Ziel umbenennen", NamedTextColor.YELLOW),
                text("Aktuell: " + target.displayName(targetIndex + 1), NamedTextColor.GRAY),
                text("Klick: Neuen Namen im Chat eingeben", NamedTextColor.GREEN)
        ));
        inventory.setItem(TARGET_DETAIL_DUPLICATE_SLOT, createItem(
                Material.PAPER,
                text("Ziel duplizieren", NamedTextColor.LIGHT_PURPLE),
                text("Erstellt eine Kopie für einen weiteren Slot", NamedTextColor.GRAY)
        ));

        int slot = TARGET_DETAIL_FILTER_START_SLOT;
        for (Material mat : target.filterMaterials()) {
            if (slot >= 54) {
                break;
            }
            inventory.setItem(slot++, createItem(
                    mat,
                    text(mat.name(), NamedTextColor.WHITE),
                    text("Klick: Aus Filter entfernen", NamedTextColor.RED)
            ));
        }
        if (slot < 54) {
            inventory.setItem(slot, createItem(
                    Material.LIME_STAINED_GLASS_PANE,
                    text("Item hinzufügen", NamedTextColor.GREEN),
                    text("Item aus deinem Inventar nehmen und", NamedTextColor.GRAY),
                    text("hierhin klicken zum Hinzufügen", NamedTextColor.GRAY)
            ));
        }

        player.openInventory(inventory);
    }

    public void startInteractivePositionEdit(Player player, String portalName, int positionIndex) {
        if (!portalService.hasAccess(player.getUniqueId(), portalName, isAdmin(player))) {
            player.sendMessage(text("Du hast keinen Zugriff auf dieses Portal!", NamedTextColor.RED));
            player.closeInventory();
            return;
        }

        setupService.startSession(player.getUniqueId(), portalName, positionIndex);
        player.closeInventory();
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);

        NamedTextColor color = positionIndex == 1 ? NamedTextColor.YELLOW : NamedTextColor.AQUA;
        player.sendMessage(text("--- Pos" + positionIndex + " setzen (" + portalName + ") ---", color));
        player.sendMessage(text("Klicke auf einen Block in der Welt, um Pos" + positionIndex + " zu setzen.", NamedTextColor.GRAY));
    }

    public void promptRenameInChat(Player player, String portalName) {
        player.closeInventory();
        String suggested = "/portal modify " + portalName + " rename ";
        Component message = text("Klicke hier zum Umbenennen von '" + portalName + "': ", NamedTextColor.YELLOW)
                .append(text(suggested + "<NeuerName>", NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(suggested)));
        player.sendMessage(message);
    }

    public void promptChannelInChat(Player player, String portalName) {
        player.closeInventory();
        String suggested = "/portal modify " + portalName + " channel ";
        Component message = text("Klicke hier zum Setzen des Kanals für '" + portalName + "': ", NamedTextColor.LIGHT_PURPLE)
                .append(text(suggested + "<KanalName>", NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(suggested)));
        player.sendMessage(message);
    }

    public void promptCloneInChat(Player player, String portalName) {
        player.closeInventory();
        String suggested = "/portal clone " + portalName + " ";
        Component message = text("Klicke hier zum Klonen von '" + portalName + "': ", NamedTextColor.GREEN)
                .append(text(suggested + "<NeuerName>", NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(suggested)));
        player.sendMessage(message);
    }

    public void promptTrustInChat(Player player, String portalName) {
        player.closeInventory();
        String suggested = "/portal modify " + portalName + " trust ";
        Component message = text("Klicke hier zum Hinzufügen eines Trusted-Spielers für '" + portalName + "': ", NamedTextColor.GREEN)
                .append(text(suggested + "<Spielername>", NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(suggested)));
        player.sendMessage(message);
    }

    public void promptRegexInChat(Player player, String portalName) {
        player.closeInventory();
        String suggested = "/portal modify " + portalName + " regex ";
        Component message = text("Klicke hier zum Setzen des Name/Lore-Regex für '" + portalName + "': ", NamedTextColor.GREEN)
                .append(text(suggested + "<Regex>", NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(suggested)));
        player.sendMessage(message);
    }

    public void promptPresetImportInChat(Player player) {
        player.closeInventory();
        String suggested = "/portal preset import ";
        Component message = text("Klicke hier zum Importieren eines Filter-Presets: ", NamedTextColor.GREEN)
                .append(text(suggested + "<Name> <Base64>", NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(suggested)));
        player.sendMessage(message);
    }

    public void sendPresetExportInChat(Player player) {
        player.closeInventory();
        player.sendMessage(text("--- Exportierbare Filter-Presets (klicken zum Kopieren) ---", NamedTextColor.LIGHT_PURPLE));
        for (String presetName : portalService.getFilterPresetNames()) {
            String base64 = portalService.exportFilterPreset(presetName);
            if (base64 == null) continue;
            Component line = text("• " + presetName + ": ", NamedTextColor.AQUA)
                    .append(text("[Code kopieren]", NamedTextColor.GREEN)
                            .decorate(TextDecoration.UNDERLINED)
                            .clickEvent(ClickEvent.copyToClipboard(base64)));
            player.sendMessage(line);
        }
    }

    private ItemStack createPortalListItem(Portal portal, boolean showOwner) {
        Material type = portal.isSingleBlock() ? Material.ENDER_PEARL : Material.OBSIDIAN;
        List<Component> lore = new ArrayList<>();
        if (showOwner && portal.owner() != null) {
            String ownerName = Bukkit.getOfflinePlayer(portal.owner()).getName();
            lore.add(text("Besitzer: " + (ownerName != null ? ownerName : portal.owner().toString()), NamedTextColor.GOLD));
        }
        lore.add(text("Welt: " + (portal.isCrossWorld() ? portal.world1() + " → " + portal.world2() : portal.world1()), NamedTextColor.GRAY));
        lore.add(text("Pos1: " + portal.pos1().formatted(), NamedTextColor.YELLOW));
        lore.add(text("Pos2: " + portal.pos2().formatted(), NamedTextColor.YELLOW));
        lore.add(text("Klicken für Details", NamedTextColor.DARK_GRAY));
        return createItem(type, text(portal.name(), NamedTextColor.AQUA), lore.toArray(Component[]::new));
    }

    private ItemStack createPortalDetailItem(Portal portal) {
        Material type = portal.isSingleBlock() ? Material.ENDER_PEARL : Material.OBSIDIAN;
        return createItem(
                type,
                text(portal.name(), NamedTextColor.GOLD),
                text("Welt: " + (portal.isCrossWorld() ? portal.world1() + " → " + portal.world2() : portal.world1()), NamedTextColor.YELLOW),
                text("Pos1: " + portal.pos1().compact(), NamedTextColor.RED),
                text("Pos2: " + portal.pos2().compact(), NamedTextColor.LIGHT_PURPLE),
                text("Übertragene Items: " + portal.transferredItems(), NamedTextColor.GREEN),
                text("Filter: " + portal.filterMode().name() + " (Mat: " + portal.itemFilter().size() + ", NBT: " + portal.nbtFilters().size() + ")", NamedTextColor.GRAY)
        );
    }

    private ItemStack createItem(Material material, Component displayName, Component... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(displayName);
            if (loreLines.length > 0) {
                meta.lore(List.of(loreLines));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private static Component text(String content, NamedTextColor color) {
        return Component.text(content, color).decoration(TextDecoration.ITALIC, false);
    }
}
