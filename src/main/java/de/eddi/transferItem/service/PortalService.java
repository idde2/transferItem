package de.eddi.transferItem.service;

import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.FilterMode;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.PortalConfig;
import de.eddi.transferItem.storage.PortalStorage;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Central application service managing portal lifecycle, ownership, and persistence.
 */
public class PortalService {

    private final PortalStorage storage;
    private final Map<String, Portal> portalsByName = new HashMap<>();

    public PortalService(PortalStorage storage) {
        this.storage = storage;
        rebuildIndex();
    }

    public void reload() {
        storage.load();
        rebuildIndex();
    }

    private void rebuildIndex() {
        portalsByName.clear();
        PortalConfig config = storage.getConfig();

        Map<String, UUID> ownerByPortal = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : config.getPlayers().entrySet()) {
            UUID ownerId = parseUuid(entry.getKey());
            if (ownerId == null || entry.getValue() == null) {
                continue;
            }
            for (String portalName : entry.getValue()) {
                ownerByPortal.putIfAbsent(portalName, ownerId);
            }
        }

        for (Map.Entry<String, PortalConfig.PortalEntry> entry : config.getPortals().entrySet()) {
            String name = entry.getKey();
            PortalConfig.PortalEntry raw = entry.getValue();
            if (name == null || raw == null || raw.world() == null) {
                continue;
            }
            Portal portal = new Portal(
                    name,
                    ownerByPortal.get(name),
                    raw.world(),
                    raw.world2OrDefault(),
                    raw.toPos1(),
                    raw.toPos2(),
                    raw.isEnabledOrDefault(),
                    raw.isBidirectionalOrDefault(),
                    raw.isTransferItemsOrDefault(),
                    raw.isTransferRedstoneOrDefault(),
                    raw.filterModeOrDefault(),
                    raw.toItemFilterSet(),
                    raw.transferredItemsOrDefault()
            );
            portalsByName.put(name, portal);
        }
    }

    public boolean portalExists(String name) {
        return name != null && portalsByName.containsKey(name);
    }

    public Optional<Portal> getPortal(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(portalsByName.get(name));
    }

    public List<Portal> getPlayerPortals(UUID playerId) {
        if (playerId == null) {
            return List.of();
        }
        List<String> names = storage.getConfig().getPlayers().get(playerId.toString());
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        List<Portal> result = new ArrayList<>();
        for (String name : names) {
            Portal portal = portalsByName.get(name);
            if (portal != null) {
                result.add(portal);
            }
        }
        return List.copyOf(result);
    }

    public List<String> getPlayerPortalNames(UUID playerId) {
        return getPlayerPortals(playerId).stream()
                .map(Portal::name)
                .toList();
    }

    public int getTotalPortalCount() {
        return portalsByName.size();
    }

    public List<Portal> getAllPortals() {
        return List.copyOf(portalsByName.values());
    }

    public boolean isOwner(UUID playerId, String portalName) {
        Portal portal = portalsByName.get(portalName);
        return portal != null && portal.isOwnedBy(playerId);
    }

    public boolean isDebugWireframeEnabled() {
        return storage.getConfig().isDebugWireframe();
    }

    public long getWireframeDurationTicks() {
        return storage.getConfig().getWireframeDurationTicks();
    }

    public long getTransferPeriodTicks() {
        return storage.getConfig().getTransferPeriodTicks();
    }

    public PortalActionResult createPortal(UUID owner, String name, String worldName, BlockPos pos1, BlockPos pos2) {
        if (!isValidPortalName(name)) {
            return PortalActionResult.error("Ungültiger Portalname. Leerzeichen sind nicht erlaubt.");
        }
        if (portalsByName.containsKey(name)) {
            return PortalActionResult.error("Ein Portal mit dem Namen '" + name + "' existiert bereits!");
        }

        Portal portal = new Portal(name, owner, worldName, pos1, pos2);
        portalsByName.put(name, portal);

        PortalConfig config = storage.getConfig();
        config.getPortals().put(name, PortalConfig.PortalEntry.fromPortal(portal));
        config.getPlayers()
                .computeIfAbsent(owner.toString(), k -> new ArrayList<>())
                .add(name);

        storage.save();
        return PortalActionResult.ok("Portal '" + name + "' wurde erstellt!");
    }

    public PortalActionResult deletePortal(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du hast keinen Zugriff auf das Portal '" + name + "'!");
        }

        portalsByName.remove(name);
        PortalConfig config = storage.getConfig();
        config.getPortals().remove(name);
        List<String> ownerList = config.getPlayers().get(actor.toString());
        if (ownerList != null) {
            ownerList.remove(name);
        }

        storage.save();
        return PortalActionResult.ok("Portal '" + name + "' wurde gelöscht!");
    }

    public PortalActionResult renamePortal(UUID actor, String oldName, String newName) {
        Portal portal = portalsByName.get(oldName);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + oldName + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal umzubenennen!");
        }
        if (!isValidPortalName(newName)) {
            return PortalActionResult.error("Ungültiger Portalname. Leerzeichen sind nicht erlaubt.");
        }
        if (oldName.equals(newName)) {
            return PortalActionResult.error("Der neue Name entspricht dem aktuellen Namen.");
        }
        if (portalsByName.containsKey(newName)) {
            return PortalActionResult.error("Ein Portal mit dem Namen '" + newName + "' existiert bereits!");
        }

        Portal renamed = portal.withName(newName);
        portalsByName.remove(oldName);
        portalsByName.put(newName, renamed);

        PortalConfig config = storage.getConfig();
        config.getPortals().remove(oldName);
        config.getPortals().put(newName, PortalConfig.PortalEntry.fromPortal(renamed));

        List<String> ownerList = config.getPlayers().get(actor.toString());
        if (ownerList != null) {
            int index = ownerList.indexOf(oldName);
            if (index >= 0) {
                ownerList.set(index, newName);
            } else {
                ownerList.add(newName);
            }
        }

        storage.save();
        return PortalActionResult.ok("Portal '" + oldName + "' wurde zu '" + newName + "' umbenannt!");
    }

    public PortalActionResult updatePos1(UUID actor, String name, String actorWorld, BlockPos newPos1) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }

        Portal updated = portal.withPos1(actorWorld, newPos1);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Startposition (Pos1) aktualisiert: " + actorWorld + " " + newPos1.compact());
    }

    public PortalActionResult updatePos2(UUID actor, String name, String actorWorld, BlockPos newPos2) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }

        Portal updated = portal.withPos2(actorWorld, newPos2);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Endposition (Pos2) aktualisiert: " + actorWorld + " " + newPos2.compact());
    }

    public PortalActionResult updateBounds(UUID actor, String name, String actorWorld, BlockPos pos1, BlockPos pos2) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }

        Portal updated = portal.withBounds(actorWorld, pos1, pos2);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Portal-Eckpunkte aktualisiert (" + pos1.compact() + " bis " + pos2.compact() + ")!");
    }

    public PortalActionResult toggleEnabled(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withEnabled(!portal.enabled());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Portal '" + name + "' ist jetzt " + (updated.enabled() ? "aktiviert" : "deaktiviert") + ".");
    }

    public PortalActionResult toggleBidirectional(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withBidirectional(!portal.bidirectional());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Bidirektionaler Transfer für '" + name + "' ist jetzt " + (updated.bidirectional() ? "an" : "aus") + ".");
    }

    public PortalActionResult toggleTransferItems(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withTransferItems(!portal.transferItems());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Item-Transfer für '" + name + "' ist jetzt " + (updated.transferItems() ? "an" : "aus") + ".");
    }

    public PortalActionResult toggleTransferRedstone(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withTransferRedstone(!portal.transferRedstone());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Redstone-Transfer für '" + name + "' ist jetzt " + (updated.transferRedstone() ? "an" : "aus") + ".");
    }

    public PortalActionResult addFilterMaterial(UUID actor, String name, Material material) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Set<Material> next = new HashSet<>(portal.itemFilter());
        if (!next.add(material)) {
            return PortalActionResult.error(material.name() + " ist bereits im Filter.");
        }
        saveUpdatedPortal(portal.withItemFilter(next));
        return PortalActionResult.ok(material.name() + " zum Item-Filter von '" + name + "' hinzugefügt.");
    }

    public PortalActionResult removeFilterMaterial(UUID actor, String name, Material material) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Set<Material> next = new HashSet<>(portal.itemFilter());
        if (!next.remove(material)) {
            return PortalActionResult.error(material.name() + " war nicht im Filter.");
        }
        saveUpdatedPortal(portal.withItemFilter(next));
        return PortalActionResult.ok(material.name() + " aus dem Item-Filter von '" + name + "' entfernt.");
    }

    public PortalActionResult clearFilter(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        saveUpdatedPortal(portal.withItemFilter(Set.of()));
        return PortalActionResult.ok("Item-Filter für '" + name + "' geleert.");
    }

    public PortalActionResult toggleFilterMode(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        FilterMode next = portal.filterMode() == FilterMode.WHITELIST ? FilterMode.BLACKLIST : FilterMode.WHITELIST;
        saveUpdatedPortal(portal.withFilterMode(next));
        return PortalActionResult.ok("Filter-Modus für '" + name + "' ist jetzt " + next.name() + ".");
    }

    public PortalActionResult setFilterMode(UUID actor, String name, FilterMode mode) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        saveUpdatedPortal(portal.withFilterMode(mode));
        return PortalActionResult.ok("Filter-Modus für '" + name + "' auf " + mode.name() + " gesetzt.");
    }

    public void recordTransferredItems(String name, long delta) {
        if (delta <= 0) {
            return;
        }
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return;
        }
        Portal updated = portal.withTransferredItems(portal.transferredItems() + delta);
        portalsByName.put(name, updated);
        storage.getConfig().getPortals().put(name, PortalConfig.PortalEntry.fromPortal(updated));
    }

    private void saveUpdatedPortal(Portal updated) {
        portalsByName.put(updated.name(), updated);
        storage.getConfig().getPortals().put(updated.name(), PortalConfig.PortalEntry.fromPortal(updated));
        storage.save();
    }

    private static boolean isValidPortalName(String name) {
        return name != null && !name.isBlank() && name.chars().noneMatch(Character::isWhitespace);
    }

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

