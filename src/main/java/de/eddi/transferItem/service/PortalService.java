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
                    raw.transferredItemsOrDefault(),
                    raw.toTagFilterSet(),
                    raw.isMatchNbtOrDefault(),
                    raw.minTransferAmountOrDefault(),
                    raw.keepInSourceOrDefault(),
                    raw.toExtraTargetsList(),
                    raw.routingModeOrDefault(),
                    raw.isTransferMinecartsOrDefault(),
                    raw.isTransferXpOrbsOrDefault(),
                    raw.channel()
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

    // --- #2 Extended Item Filters ---

    public PortalActionResult<Portal> addTagFilter(UUID actor, String name, String tag) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        if (tag == null || tag.isBlank()) return PortalActionResult.fail("Ungültiger Tag.");
        String normalized = tag.startsWith("#") ? tag.substring(1).trim().toLowerCase() : tag.trim().toLowerCase();
        Set<String> updatedTags = new java.util.HashSet<>(portal.tagFilters());
        updatedTags.add(normalized);
        Portal updated = portal.withTagFilters(updatedTags);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Tag-Filter '#" + normalized + "' hinzugefügt.", updated);
    }

    public PortalActionResult<Portal> removeTagFilter(UUID actor, String name, String tag) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        String normalized = tag == null ? "" : (tag.startsWith("#") ? tag.substring(1).trim().toLowerCase() : tag.trim().toLowerCase());
        Set<String> updatedTags = new java.util.HashSet<>(portal.tagFilters());
        if (!updatedTags.remove(normalized)) {
            return PortalActionResult.fail("Tag '#" + normalized + "' war nicht im Filter.");
        }
        Portal updated = portal.withTagFilters(updatedTags);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Tag-Filter '#" + normalized + "' entfernt.", updated);
    }

    public PortalActionResult<Portal> toggleMatchNbt(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withMatchNbt(!portal.matchNbt());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("NBT/Component-Matching: " + (updated.matchNbt() ? "AN" : "AUS"), updated);
    }

    public PortalActionResult<Portal> setMinTransferAmount(UUID actor, String name, int amount) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withMinTransferAmount(Math.max(1, amount));
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Mindestmenge zum Transfer auf " + updated.minTransferAmount() + " gesetzt.", updated);
    }

    public PortalActionResult<Portal> setKeepInSource(UUID actor, String name, int amount) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withKeepInSource(Math.max(0, amount));
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Restmenge in Quelle auf " + updated.keepInSource() + " gesetzt.", updated);
    }

    // --- #1 1-to-N Routing ---

    public PortalActionResult<Portal> addExtraTarget(UUID actor, String name, String world, de.eddi.transferItem.model.BlockPos pos) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        java.util.List<de.eddi.transferItem.model.PortalTarget> targets = new java.util.ArrayList<>(portal.extraTargets());
        de.eddi.transferItem.model.PortalTarget newTarget = new de.eddi.transferItem.model.PortalTarget(world, pos);
        if (targets.contains(newTarget) || (portal.world2().equals(world) && portal.pos2().equals(pos))) {
            return PortalActionResult.fail("Dieses Ziel ist bereits vorhanden.");
        }
        targets.add(newTarget);
        Portal updated = portal.withExtraTargets(targets);
        if (updated.routingMode() == de.eddi.transferItem.model.RoutingMode.SINGLE) {
            updated = updated.withRoutingMode(de.eddi.transferItem.model.RoutingMode.ROUND_ROBIN);
        }
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Zusätzliches Ziel hinzugefügt (" + targets.size() + " Extra-Ziele).", updated);
    }

    public PortalActionResult<Portal> clearExtraTargets(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withExtraTargets(java.util.List.of())
                .withRoutingMode(de.eddi.transferItem.model.RoutingMode.SINGLE);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Alle Extra-Ziele entfernt.", updated);
    }

    public PortalActionResult<Portal> setRoutingMode(UUID actor, String name, de.eddi.transferItem.model.RoutingMode mode) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withRoutingMode(mode);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Routing-Modus auf " + mode.name() + " gesetzt.", updated);
    }

    // --- #6 Entity Transfer ---

    public PortalActionResult<Portal> toggleMinecarts(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withTransferMinecarts(!portal.transferMinecarts());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Minecart-Transfer: " + (updated.transferMinecarts() ? "AN" : "AUS"), updated);
    }

    public PortalActionResult<Portal> toggleXpOrbs(UUID actor, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withTransferXpOrbs(!portal.transferXpOrbs());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("XP-Orb-Transfer: " + (updated.transferXpOrbs() ? "AN" : "AUS"), updated);
    }

    // --- #9 Portal Groups / Channels & Presets ---

    public PortalActionResult<Portal> setChannel(UUID actor, String name, String channel) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.fail("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withChannel(channel);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok(updated.channel() == null ? "Kanal entfernt." : "Kanal auf '" + updated.channel() + "' gesetzt.", updated);
    }

    public java.util.List<Portal> getPortalsByChannel(String channel) {
        if (channel == null || channel.isBlank()) return java.util.List.of();
        return portalsByName.values().stream()
                .filter(p -> channel.equalsIgnoreCase(p.channel()))
                .toList();
    }

    public PortalActionResult<de.eddi.transferItem.model.FilterPreset> saveFilterPreset(UUID actor, String portalName, String presetName) {
        Portal portal = portalsByName.get(portalName);
        if (portal == null) return PortalActionResult.fail("Portal '" + portalName + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        if (!isValidPortalName(presetName)) return PortalActionResult.fail("Ungültiger Preset-Name.");
        de.eddi.transferItem.model.FilterPreset preset = new de.eddi.transferItem.model.FilterPreset(
                presetName, portal.filterMode(), portal.itemFilter(), portal.tagFilters(), portal.matchNbt()
        );
        storage.getConfig().getFilterPresets().put(presetName, PortalConfig.FilterPresetEntry.fromFilterPreset(preset));
        storage.save();
        return PortalActionResult.ok("Filter-Preset '" + presetName + "' gespeichert.", preset);
    }

    public PortalActionResult<Portal> applyFilterPreset(UUID actor, String portalName, String presetName) {
        Portal portal = portalsByName.get(portalName);
        if (portal == null) return PortalActionResult.fail("Portal '" + portalName + "' wurde nicht gefunden.");
        if (!portal.isOwnedBy(actor)) return PortalActionResult.fail("Du darfst dieses Portal nicht bearbeiten.");
        PortalConfig.FilterPresetEntry entry = storage.getConfig().getFilterPresets().get(presetName);
        if (entry == null) return PortalActionResult.fail("Preset '" + presetName + "' wurde nicht gefunden.");
        de.eddi.transferItem.model.FilterPreset preset = entry.toFilterPreset(presetName);
        Portal updated = portal
                .withFilterMode(preset.filterMode())
                .withItemFilter(preset.itemFilter())
                .withTagFilters(preset.tagFilters())
                .withMatchNbt(preset.matchNbt());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Filter-Preset '" + presetName + "' angewendet.", updated);
    }

    public java.util.Set<String> getFilterPresetNames() {
        return java.util.Set.copyOf(storage.getConfig().getFilterPresets().keySet());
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

