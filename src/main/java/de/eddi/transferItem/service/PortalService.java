package de.eddi.transferItem.service;

import de.eddi.transferItem.event.PortalCreateEvent;
import de.eddi.transferItem.event.PortalDeleteEvent;
import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.DurabilityFilter;
import de.eddi.transferItem.model.FilterMode;
import de.eddi.transferItem.model.FilterPreset;
import de.eddi.transferItem.model.OverflowMode;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.PortalConfig;
import de.eddi.transferItem.model.PortalTarget;
import de.eddi.transferItem.model.RoutingMode;
import de.eddi.transferItem.storage.PortalStorage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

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

    public record ChunkKey(String worldName, int chunkX, int chunkZ) {
        public static ChunkKey ofBlock(String worldName, BlockPos pos) {
            return new ChunkKey(worldName, pos.x() >> 4, pos.z() >> 4);
        }
    }

    private final PortalStorage storage;
    private final Map<String, Portal> portalsByName = new HashMap<>();
    private final Map<ChunkKey, Set<String>> portalsByChunk = new HashMap<>();
    private boolean dirty = false;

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
        portalsByChunk.clear();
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
                    raw.channel(),
                    raw.gateWorld(),
                    raw.toGatePos(),
                    raw.toNbtFilterSet(),
                    raw.overflowModeOrDefault(),
                    raw.maxItemsPerCycleOrDefault(),
                    raw.toTrustedPlayersSet(),
                    raw.durabilityFilterOrDefault(),
                    raw.isRequireEnchantedOrDefault(),
                    raw.nameLoreRegex()
            );
            portalsByName.put(name, portal);
            indexPortalChunks(portal);
        }
    }

    private void indexPortalChunks(Portal portal) {
        addChunkIndex(portal.world1(), portal.pos1(), portal.name());
        addChunkIndex(portal.world2(), portal.pos2(), portal.name());
        for (PortalTarget target : portal.extraTargets()) {
            addChunkIndex(target.world(), target.pos(), portal.name());
        }
        if (portal.gateWorld() != null && portal.gatePos() != null) {
            addChunkIndex(portal.gateWorld(), portal.gatePos(), portal.name());
        }
    }

    private void addChunkIndex(String worldName, BlockPos pos, String portalName) {
        if (worldName == null || pos == null) {
            return;
        }
        portalsByChunk.computeIfAbsent(ChunkKey.ofBlock(worldName, pos), k -> new HashSet<>()).add(portalName);
    }

    private void unindexPortalChunks(Portal portal) {
        removeChunkIndex(portal.world1(), portal.pos1(), portal.name());
        removeChunkIndex(portal.world2(), portal.pos2(), portal.name());
        for (PortalTarget target : portal.extraTargets()) {
            removeChunkIndex(target.world(), target.pos(), portal.name());
        }
        if (portal.gateWorld() != null && portal.gatePos() != null) {
            removeChunkIndex(portal.gateWorld(), portal.gatePos(), portal.name());
        }
    }

    private void removeChunkIndex(String worldName, BlockPos pos, String portalName) {
        if (worldName == null || pos == null) {
            return;
        }
        ChunkKey key = ChunkKey.ofBlock(worldName, pos);
        Set<String> names = portalsByChunk.get(key);
        if (names != null) {
            names.remove(portalName);
            if (names.isEmpty()) {
                portalsByChunk.remove(key);
            }
        }
    }

    public List<Portal> getPortalsInChunk(String worldName, int chunkX, int chunkZ) {
        Set<String> names = portalsByChunk.get(new ChunkKey(worldName, chunkX, chunkZ));
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        List<Portal> result = new ArrayList<>(names.size());
        for (String name : names) {
            Portal p = portalsByName.get(name);
            if (p != null) {
                result.add(p);
            }
        }
        return result;
    }

    public List<Portal> getTopPortalsByTransfers(int limit) {
        return portalsByName.values().stream()
                .sorted((a, b) -> Long.compare(b.transferredItems(), a.transferredItems()))
                .limit(Math.max(1, limit))
                .toList();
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
        Set<String> seen = new HashSet<>();
        List<Portal> result = new ArrayList<>();
        List<String> names = storage.getConfig().getPlayers().get(playerId.toString());
        if (names != null) {
            for (String name : names) {
                Portal portal = portalsByName.get(name);
                if (portal != null && seen.add(portal.name())) {
                    result.add(portal);
                }
            }
        }
        for (Portal portal : portalsByName.values()) {
            if (portal.isTrusted(playerId) && seen.add(portal.name())) {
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

    public List<String> getAllPortalNames() {
        return portalsByName.keySet().stream().sorted().toList();
    }

    public boolean isOwner(UUID playerId, String portalName) {
        Portal portal = portalsByName.get(portalName);
        return portal != null && portal.isOwnedBy(playerId);
    }

    public boolean hasAccess(UUID playerId, String portalName, boolean isAdmin) {
        Portal portal = portalsByName.get(portalName);
        return portal != null && portal.hasAccess(playerId, isAdmin);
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

    public int getMaxTemporaryLoadedChunks() {
        return storage.getConfig().getMaxTemporaryLoadedChunks();
    }

    public int getMaxItemsPerCycleCap() {
        return storage.getConfig().getMaxItemsPerCycleCap();
    }

    public void flushIfDirty() {
        if (dirty) {
            dirty = false;
            storage.save();
        }
    }

    public PortalActionResult createPortal(UUID owner, String name, String worldName, BlockPos pos1, BlockPos pos2) {
        if (!isValidPortalName(name)) {
            return PortalActionResult.error("Ungültiger Portalname. Leerzeichen sind nicht erlaubt.");
        }
        if (portalsByName.containsKey(name)) {
            return PortalActionResult.error("Ein Portal mit dem Namen '" + name + "' existiert bereits!");
        }

        if (Bukkit.getServer() != null) {
            PortalCreateEvent event = new PortalCreateEvent(owner, name, worldName, pos1, pos2);
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return PortalActionResult.error("Portalerstellung wurde durch ein Plugin abgebrochen.");
            }
        }

        Portal portal = new Portal(name, owner, worldName, pos1, pos2);
        portalsByName.put(name, portal);
        indexPortalChunks(portal);

        PortalConfig config = storage.getConfig();
        config.getPortals().put(name, PortalConfig.PortalEntry.fromPortal(portal));
        config.getPlayers()
                .computeIfAbsent(owner.toString(), k -> new ArrayList<>())
                .add(name);

        storage.save();
        return PortalActionResult.ok("Portal '" + name + "' wurde erstellt!");
    }

    public PortalActionResult deletePortal(UUID actor, String name) {
        return deletePortal(actor, false, name);
    }

    public PortalActionResult deletePortal(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!isAdmin && !portal.isOwnedBy(actor)) {
            return PortalActionResult.error("Nur der Besitzer oder ein Admin kann das Portal '" + name + "' löschen!");
        }
        if (Bukkit.getServer() != null) {
            PortalDeleteEvent event = new PortalDeleteEvent(actor, portal);
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return PortalActionResult.error("Löschen des Portals wurde durch ein Plugin abgebrochen.");
            }
        }

        unindexPortalChunks(portal);
        portalsByName.remove(name);
        PortalConfig config = storage.getConfig();
        config.getPortals().remove(name);
        UUID ownerId = portal.owner() != null ? portal.owner() : actor;
        if (ownerId != null) {
            List<String> ownerList = config.getPlayers().get(ownerId.toString());
            if (ownerList != null) {
                ownerList.remove(name);
            }
        }

        storage.save();
        return PortalActionResult.ok("Portal '" + name + "' wurde gelöscht!");
    }

    public PortalActionResult renamePortal(UUID actor, String oldName, String newName) {
        return renamePortal(actor, false, oldName, newName);
    }

    public PortalActionResult renamePortal(UUID actor, boolean isAdmin, String oldName, String newName) {
        Portal portal = portalsByName.get(oldName);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + oldName + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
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
        unindexPortalChunks(portal);
        portalsByName.remove(oldName);
        portalsByName.put(newName, renamed);
        indexPortalChunks(renamed);

        PortalConfig config = storage.getConfig();
        config.getPortals().remove(oldName);
        config.getPortals().put(newName, PortalConfig.PortalEntry.fromPortal(renamed));

        UUID ownerId = portal.owner() != null ? portal.owner() : actor;
        if (ownerId != null) {
            List<String> ownerList = config.getPlayers().get(ownerId.toString());
            if (ownerList != null) {
                int index = ownerList.indexOf(oldName);
                if (index >= 0) {
                    ownerList.set(index, newName);
                } else {
                    ownerList.add(newName);
                }
            }
        }

        storage.save();
        return PortalActionResult.ok("Portal '" + oldName + "' wurde zu '" + newName + "' umbenannt!");
    }

    public PortalActionResult updatePos1(UUID actor, String name, String actorWorld, BlockPos newPos1) {
        return updatePos1(actor, false, name, actorWorld, newPos1);
    }

    public PortalActionResult updatePos1(UUID actor, boolean isAdmin, String name, String actorWorld, BlockPos newPos1) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }

        Portal updated = portal.withPos1(actorWorld, newPos1);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Startposition (Pos1) aktualisiert: " + actorWorld + " " + newPos1.compact());
    }

    public PortalActionResult updatePos2(UUID actor, String name, String actorWorld, BlockPos newPos2) {
        return updatePos2(actor, false, name, actorWorld, newPos2);
    }

    public PortalActionResult updatePos2(UUID actor, boolean isAdmin, String name, String actorWorld, BlockPos newPos2) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }

        Portal updated = portal.withPos2(actorWorld, newPos2);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Endposition (Pos2) aktualisiert: " + actorWorld + " " + newPos2.compact());
    }

    public PortalActionResult updateBounds(UUID actor, String name, String actorWorld, BlockPos pos1, BlockPos pos2) {
        return updateBounds(actor, false, name, actorWorld, pos1, pos2);
    }

    public PortalActionResult updateBounds(UUID actor, boolean isAdmin, String name, String actorWorld, BlockPos pos1, BlockPos pos2) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }

        Portal updated = portal.withBounds(actorWorld, pos1, pos2);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Portal-Eckpunkte aktualisiert (" + pos1.compact() + " bis " + pos2.compact() + ")!");
    }

    public PortalActionResult toggleEnabled(UUID actor, String name) {
        return toggleEnabled(actor, false, name);
    }

    public PortalActionResult toggleEnabled(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withEnabled(!portal.enabled());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Portal '" + name + "' ist jetzt " + (updated.enabled() ? "aktiviert" : "deaktiviert") + ".");
    }

    public PortalActionResult toggleBidirectional(UUID actor, String name) {
        return toggleBidirectional(actor, false, name);
    }

    public PortalActionResult toggleBidirectional(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withBidirectional(!portal.bidirectional());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Bidirektionaler Transfer für '" + name + "' ist jetzt " + (updated.bidirectional() ? "an" : "aus") + ".");
    }

    public PortalActionResult toggleTransferItems(UUID actor, String name) {
        return toggleTransferItems(actor, false, name);
    }

    public PortalActionResult toggleTransferItems(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withTransferItems(!portal.transferItems());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Item-Transfer für '" + name + "' ist jetzt " + (updated.transferItems() ? "an" : "aus") + ".");
    }

    public PortalActionResult toggleTransferRedstone(UUID actor, String name) {
        return toggleTransferRedstone(actor, false, name);
    }

    public PortalActionResult toggleTransferRedstone(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        Portal updated = portal.withTransferRedstone(!portal.transferRedstone());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Redstone-Transfer für '" + name + "' ist jetzt " + (updated.transferRedstone() ? "an" : "aus") + ".");
    }

    public PortalActionResult addFilterMaterial(UUID actor, String name, Material material) {
        return addFilterMaterial(actor, false, name, material);
    }

    public PortalActionResult addFilterMaterial(UUID actor, boolean isAdmin, String name, Material material) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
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
        return removeFilterMaterial(actor, false, name, material);
    }

    public PortalActionResult removeFilterMaterial(UUID actor, boolean isAdmin, String name, Material material) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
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
        return clearFilter(actor, false, name);
    }

    public PortalActionResult clearFilter(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        saveUpdatedPortal(portal.withItemFilter(Set.of()).withNbtFilters(Set.of()));
        return PortalActionResult.ok("Item- & NBT-Filter für '" + name + "' geleert.");
    }

    public PortalActionResult toggleFilterMode(UUID actor, String name) {
        return toggleFilterMode(actor, false, name);
    }

    public PortalActionResult toggleFilterMode(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
            return PortalActionResult.error("Du bist nicht berechtigt, dieses Portal zu ändern!");
        }
        FilterMode next = portal.filterMode() == FilterMode.WHITELIST ? FilterMode.BLACKLIST : FilterMode.WHITELIST;
        saveUpdatedPortal(portal.withFilterMode(next));
        return PortalActionResult.ok("Filter-Modus für '" + name + "' ist jetzt " + next.name() + ".");
    }

    public PortalActionResult setFilterMode(UUID actor, String name, FilterMode mode) {
        return setFilterMode(actor, false, name, mode);
    }

    public PortalActionResult setFilterMode(UUID actor, boolean isAdmin, String name, FilterMode mode) {
        Portal portal = portalsByName.get(name);
        if (portal == null) {
            return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        }
        if (!portal.hasAccess(actor, isAdmin)) {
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
        dirty = true;
    }

    // --- #2 Extended Item Filters ---

    public PortalActionResult addTagFilter(UUID actor, String name, String tag) {
        return addTagFilter(actor, false, name, tag);
    }

    public PortalActionResult addTagFilter(UUID actor, boolean isAdmin, String name, String tag) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        if (tag == null || tag.isBlank()) return PortalActionResult.error("Ungültiger Tag.");
        String normalized = tag.startsWith("#") ? tag.substring(1).trim().toLowerCase() : tag.trim().toLowerCase();
        Set<String> updatedTags = new HashSet<>(portal.tagFilters());
        updatedTags.add(normalized);
        Portal updated = portal.withTagFilters(updatedTags);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Tag-Filter '#" + normalized + "' hinzugefügt.");
    }

    public PortalActionResult removeTagFilter(UUID actor, String name, String tag) {
        return removeTagFilter(actor, false, name, tag);
    }

    public PortalActionResult removeTagFilter(UUID actor, boolean isAdmin, String name, String tag) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        String normalized = tag == null ? "" : (tag.startsWith("#") ? tag.substring(1).trim().toLowerCase() : tag.trim().toLowerCase());
        Set<String> updatedTags = new HashSet<>(portal.tagFilters());
        if (!updatedTags.remove(normalized)) {
            return PortalActionResult.error("Tag '#" + normalized + "' war nicht im Filter.");
        }
        Portal updated = portal.withTagFilters(updatedTags);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Tag-Filter '#" + normalized + "' entfernt.");
    }

    public PortalActionResult addNbtFilter(UUID actor, String name, ItemStack stack) {
        return addNbtFilter(actor, false, name, stack);
    }

    public PortalActionResult addNbtFilter(UUID actor, boolean isAdmin, String name, ItemStack stack) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        String encoded = Portal.encodeItemStack(stack);
        if (encoded == null) {
            return PortalActionResult.error("Ungültiges Item für den NBT-Filter.");
        }
        Set<String> next = new HashSet<>(portal.nbtFilters());
        if (!next.add(encoded)) {
            return PortalActionResult.error("Dieses exakte Item ist bereits im NBT-Filter.");
        }
        Portal updated = portal.withNbtFilters(next);
        if (!updated.matchNbt()) {
            updated = updated.withMatchNbt(true);
        }
        saveUpdatedPortal(updated);
        return PortalActionResult.ok(stack.getType().name() + " (exakt mit NBT/Components) zum Filter hinzugefügt.");
    }

    public PortalActionResult removeNbtFilter(UUID actor, String name, String encoded) {
        return removeNbtFilter(actor, false, name, encoded);
    }

    public PortalActionResult removeNbtFilter(UUID actor, boolean isAdmin, String name, String encoded) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Set<String> next = new HashSet<>(portal.nbtFilters());
        if (encoded == null || !next.remove(encoded)) {
            return PortalActionResult.error("Dieses NBT-Item war nicht im Filter.");
        }
        saveUpdatedPortal(portal.withNbtFilters(next));
        return PortalActionResult.ok("Exaktes NBT-Item aus dem Filter entfernt.");
    }

    public PortalActionResult clearNbtFilters(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        saveUpdatedPortal(portal.withNbtFilters(Set.of()));
        return PortalActionResult.ok("Alle exakten NBT-Filter von '" + name + "' entfernt.");
    }

    public PortalActionResult toggleMatchNbt(UUID actor, String name) {
        return toggleMatchNbt(actor, false, name);
    }

    public PortalActionResult toggleMatchNbt(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withMatchNbt(!portal.matchNbt());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("NBT/Component-Matching: " + (updated.matchNbt() ? "AN" : "AUS"));
    }

    public PortalActionResult setMinTransferAmount(UUID actor, String name, int amount) {
        return setMinTransferAmount(actor, false, name, amount);
    }

    public PortalActionResult setMinTransferAmount(UUID actor, boolean isAdmin, String name, int amount) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withMinTransferAmount(Math.max(1, amount));
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Mindestmenge zum Transfer auf " + updated.minTransferAmount() + " gesetzt.");
    }

    public PortalActionResult setKeepInSource(UUID actor, String name, int amount) {
        return setKeepInSource(actor, false, name, amount);
    }

    public PortalActionResult setKeepInSource(UUID actor, boolean isAdmin, String name, int amount) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withKeepInSource(Math.max(0, amount));
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Restmenge in Quelle auf " + updated.keepInSource() + " gesetzt.");
    }

    // --- #1 1-to-N Routing ---

    public PortalActionResult addExtraTarget(UUID actor, String name, String world, BlockPos pos) {
        return addExtraTarget(actor, false, name, world, pos, 1);
    }

    public PortalActionResult addExtraTarget(UUID actor, String name, String world, BlockPos pos, int weight) {
        return addExtraTarget(actor, false, name, world, pos, weight);
    }

    public PortalActionResult addExtraTarget(UUID actor, boolean isAdmin, String name, String world, BlockPos pos, int weight) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        PortalTarget newTarget = new PortalTarget(world, pos, weight);
        targets.add(newTarget);
        Portal updated = portal.withExtraTargets(targets);
        if (updated.routingMode() == RoutingMode.SINGLE) {
            updated = updated.withRoutingMode(weight > 1 ? RoutingMode.WEIGHTED_ROUND_ROBIN : RoutingMode.ROUND_ROBIN);
        }
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Zusätzliches Ziel hinzugefügt (Gewicht: " + newTarget.weight() + ", Gesamt: " + targets.size() + ").");
    }

    public PortalActionResult removeExtraTarget(UUID actor, String name, int index) {
        return removeExtraTarget(actor, false, name, index);
    }

    public PortalActionResult removeExtraTarget(UUID actor, boolean isAdmin, String name, int index) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index (0.." + Math.max(0, targets.size() - 1) + ").");
        }
        targets.remove(index);
        Portal updated = portal.withExtraTargets(targets);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Extra-Ziel #" + index + " entfernt.");
    }

    public PortalActionResult clearExtraTargets(UUID actor, String name) {
        return clearExtraTargets(actor, false, name);
    }

    public PortalActionResult clearExtraTargets(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withExtraTargets(List.of())
                .withRoutingMode(RoutingMode.SINGLE);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Alle Extra-Ziele entfernt.");
    }

    public PortalActionResult setRoutingMode(UUID actor, String name, RoutingMode mode) {
        return setRoutingMode(actor, false, name, mode);
    }

    public PortalActionResult setRoutingMode(UUID actor, boolean isAdmin, String name, RoutingMode mode) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withRoutingMode(mode);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Routing-Modus auf " + mode.name() + " gesetzt.");
    }

    // --- #6 Entity Transfer ---

    public PortalActionResult toggleMinecarts(UUID actor, String name) {
        return toggleMinecarts(actor, false, name);
    }

    public PortalActionResult toggleMinecarts(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withTransferMinecarts(!portal.transferMinecarts());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Minecart-Transfer: " + (updated.transferMinecarts() ? "AN" : "AUS"));
    }

    public PortalActionResult toggleXpOrbs(UUID actor, String name) {
        return toggleXpOrbs(actor, false, name);
    }

    public PortalActionResult toggleXpOrbs(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withTransferXpOrbs(!portal.transferXpOrbs());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("XP-Orb-Transfer: " + (updated.transferXpOrbs() ? "AN" : "AUS"));
    }

    // --- #9 Portal Groups / Channels & Presets ---

    public PortalActionResult setChannel(UUID actor, String name, String channel) {
        return setChannel(actor, false, name, channel);
    }

    public PortalActionResult setChannel(UUID actor, boolean isAdmin, String name, String channel) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withChannel(channel);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok(updated.channel() == null ? "Kanal entfernt." : "Kanal auf '" + updated.channel() + "' gesetzt.");
    }

    public List<Portal> getPortalsByChannel(String channel) {
        if (channel == null || channel.isBlank()) return List.of();
        return portalsByName.values().stream()
                .filter(p -> channel.equalsIgnoreCase(p.channel()))
                .toList();
    }

    public PortalActionResult saveFilterPreset(UUID actor, String portalName, String presetName) {
        return saveFilterPreset(actor, false, portalName, presetName);
    }

    public PortalActionResult saveFilterPreset(UUID actor, boolean isAdmin, String portalName, String presetName) {
        Portal portal = portalsByName.get(portalName);
        if (portal == null) return PortalActionResult.error("Portal '" + portalName + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        if (!isValidPortalName(presetName)) return PortalActionResult.error("Ungültiger Preset-Name.");
        FilterPreset preset = new FilterPreset(
                presetName, portal.filterMode(), portal.itemFilter(), portal.tagFilters(), portal.nbtFilters(), portal.matchNbt()
        );
        storage.getConfig().getFilterPresets().put(presetName, PortalConfig.FilterPresetEntry.fromFilterPreset(preset));
        storage.save();
        return PortalActionResult.ok("Filter-Preset '" + presetName + "' gespeichert.");
    }

    public PortalActionResult applyFilterPreset(UUID actor, String portalName, String presetName) {
        return applyFilterPreset(actor, false, portalName, presetName);
    }

    public PortalActionResult applyFilterPreset(UUID actor, boolean isAdmin, String portalName, String presetName) {
        Portal portal = portalsByName.get(portalName);
        if (portal == null) return PortalActionResult.error("Portal '" + portalName + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        PortalConfig.FilterPresetEntry entry = storage.getConfig().getFilterPresets().get(presetName);
        if (entry == null) return PortalActionResult.error("Preset '" + presetName + "' wurde nicht gefunden.");
        FilterPreset preset = entry.toFilterPreset(presetName);
        Portal updated = portal
                .withFilterMode(preset.filterMode())
                .withItemFilter(preset.itemFilter())
                .withTagFilters(preset.tagFilters())
                .withNbtFilters(preset.nbtFilters())
                .withMatchNbt(preset.matchNbt());
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Filter-Preset '" + presetName + "' angewendet.");
    }

    public Set<String> getFilterPresetNames() {
        ensureDefaultPresets();
        return Set.copyOf(storage.getConfig().getFilterPresets().keySet());
    }

    private void ensureDefaultPresets() {
        var presets = storage.getConfig().getFilterPresets();
        int before = presets.size();
        presets.putIfAbsent("erze", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("IRON_ORE", "DEEPSLATE_IRON_ORE", "GOLD_ORE", "DEEPSLATE_GOLD_ORE", "DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE", "COAL_ORE", "COPPER_ORE", "RAW_IRON", "RAW_GOLD", "RAW_COPPER", "DIAMOND"),
                List.of(),
                false
        ));
        presets.putIfAbsent("holz", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of(),
                List.of("minecraft:logs"),
                false
        ));
        presets.putIfAbsent("nether_loot", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("NETHERRACK", "QUARTZ", "ANCIENT_DEBRIS", "BLAZE_ROD", "GOLD_NUGGET", "MAGMA_CREAM", "GHAST_TEAR"),
                List.of(),
                false
        ));
        presets.putIfAbsent("farm_food", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("WHEAT", "WHEAT_SEEDS", "CARROT", "POTATO", "BEETROOT", "SUGAR_CANE", "MELON_SLICE", "PUMPKIN", "BREAD", "COOKED_BEEF"),
                List.of(),
                false
        ));
        presets.putIfAbsent("redstone", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("REDSTONE", "REDSTONE_TORCH", "REPEATER", "COMPARATOR", "PISTON", "STICKY_PISTON", "HOPPER", "OBSERVER", "DISPENSER", "DROPPER"),
                List.of(),
                false
        ));
        presets.putIfAbsent("mob_loot", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("ROTTEN_FLESH", "BONE", "ARROW", "STRING", "SPIDER_EYE", "GUNPOWDER", "ENDER_PEARL", "SLIME_BALL"),
                List.of(),
                false
        ));
        presets.putIfAbsent("stein_bau", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("COBBLESTONE", "STONE", "DEEPSLATE", "COBBLED_DEEPSLATE", "ANDESITE", "DIORITE", "GRANITE", "TUFF", "SANDSTONE"),
                List.of(),
                false
        ));
        presets.putIfAbsent("end_loot", new PortalConfig.FilterPresetEntry(
                FilterMode.WHITELIST.name(),
                List.of("ENDER_PEARL", "CHORUS_FRUIT", "SHULKER_SHELL", "END_STONE", "ELYTRA"),
                List.of(),
                false
        ));
        if (presets.size() != before) {
            storage.save();
        }
    }

    public PortalActionResult setGate(UUID actor, String name, String world, BlockPos pos) {
        return setGate(actor, false, name, world, pos);
    }

    public PortalActionResult setGate(UUID actor, boolean isAdmin, String name, String world, BlockPos pos) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withGate(world, pos);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Redstone-Gate auf " + pos + " (" + world + ") gesetzt.");
    }

    public PortalActionResult clearGate(UUID actor, String name) {
        return clearGate(actor, false, name);
    }

    public PortalActionResult clearGate(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' wurde nicht gefunden.");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Du darfst dieses Portal nicht bearbeiten.");
        Portal updated = portal.withGate(null, null);
        saveUpdatedPortal(updated);
        return PortalActionResult.ok("Redstone-Gate entfernt.");
    }

    public String exportFilterPreset(String presetName) {
        ensureDefaultPresets();
        PortalConfig.FilterPresetEntry entry = storage.getConfig().getFilterPresets().get(presetName);
        if (entry == null) return null;
        String json = new com.google.gson.Gson().toJson(entry);
        return java.util.Base64.getEncoder().encodeToString(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public PortalActionResult importFilterPreset(String presetName, String base64) {
        if (!isValidPortalName(presetName)) return PortalActionResult.error("Ungültiger Preset-Name.");
        try {
            String json = new String(java.util.Base64.getDecoder().decode(base64), java.nio.charset.StandardCharsets.UTF_8);
            PortalConfig.FilterPresetEntry entry = new com.google.gson.Gson().fromJson(json, PortalConfig.FilterPresetEntry.class);
            if (entry == null) return PortalActionResult.error("Ungültiger Preset-Code.");
            storage.getConfig().getFilterPresets().put(presetName, entry);
            storage.save();
            return PortalActionResult.ok("Preset '" + presetName + "' importiert.");
        } catch (Exception e) {
            return PortalActionResult.error("Konnte Preset-Code nicht dekodieren.");
        }
    }

    private void saveUpdatedPortal(Portal updated) {
        Portal previous = portalsByName.get(updated.name());
        if (previous != null) {
            unindexPortalChunks(previous);
        }
        portalsByName.put(updated.name(), updated);
        indexPortalChunks(updated);
        storage.getConfig().getPortals().put(updated.name(), PortalConfig.PortalEntry.fromPortal(updated));
        storage.save();
    }

    public PortalActionResult setOverflowMode(UUID actor, boolean isAdmin, String name, OverflowMode mode) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        saveUpdatedPortal(portal.withOverflowMode(mode));
        return PortalActionResult.ok("Overflow-Modus für '" + name + "' auf " + mode.name() + " gesetzt.");
    }

    public PortalActionResult setMaxItemsPerCycle(UUID actor, boolean isAdmin, String name, int limit) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        int cap = getMaxItemsPerCycleCap();
        int effective = Math.max(0, limit);
        if (cap > 0 && !isAdmin && (effective == 0 || effective > cap)) {
            effective = cap;
        }
        saveUpdatedPortal(portal.withMaxItemsPerCycle(effective));
        String label = effective == 0 ? "Unbegrenzt" : String.valueOf(effective);
        return PortalActionResult.ok("Durchsatz-Limit für '" + name + "' auf " + label + " Items/Zyklus gesetzt.");
    }

    public PortalActionResult addTrustedPlayer(UUID actor, boolean isAdmin, String name, UUID targetPlayer) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!isAdmin && !portal.isOwnedBy(actor)) return PortalActionResult.error("Nur der Besitzer kann Trusted-Spieler verwalten!");
        if (targetPlayer == null) return PortalActionResult.error("Ungültiger Spieler.");
        if (portal.isOwnedBy(targetPlayer)) return PortalActionResult.error("Der Besitzer hat bereits Vollzugriff.");
        Set<UUID> next = new HashSet<>(portal.trustedPlayers());
        if (!next.add(targetPlayer)) {
            return PortalActionResult.error("Spieler ist bereits berechtigt.");
        }
        saveUpdatedPortal(portal.withTrustedPlayers(next));
        return PortalActionResult.ok("Spieler wurde zu Portal '" + name + "' hinzugefügt.");
    }

    public PortalActionResult removeTrustedPlayer(UUID actor, boolean isAdmin, String name, UUID targetPlayer) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!isAdmin && !portal.isOwnedBy(actor)) return PortalActionResult.error("Nur der Besitzer kann Trusted-Spieler verwalten!");
        Set<UUID> next = new HashSet<>(portal.trustedPlayers());
        if (!next.remove(targetPlayer)) {
            return PortalActionResult.error("Spieler ist nicht in der Trust-Liste.");
        }
        saveUpdatedPortal(portal.withTrustedPlayers(next));
        return PortalActionResult.ok("Spieler wurde aus Portal '" + name + "' entfernt.");
    }

    public PortalActionResult setDurabilityFilter(UUID actor, boolean isAdmin, String name, DurabilityFilter filter) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        saveUpdatedPortal(portal.withDurabilityFilter(filter));
        return PortalActionResult.ok("Haltbarkeitsfilter für '" + name + "' auf " + filter.name() + " gesetzt.");
    }

    public PortalActionResult toggleRequireEnchanted(UUID actor, boolean isAdmin, String name) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        boolean next = !portal.requireEnchanted();
        saveUpdatedPortal(portal.withRequireEnchanted(next));
        return PortalActionResult.ok("Verzauberungs-Filter: " + (next ? "Aktiv" : "Aus"));
    }

    public PortalActionResult setNameLoreRegex(UUID actor, boolean isAdmin, String name, String regex) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        if (regex != null && !regex.isBlank()) {
            try {
                java.util.regex.Pattern.compile(regex);
            } catch (java.util.regex.PatternSyntaxException e) {
                return PortalActionResult.error("Ungültiger Regex: " + e.getDescription());
            }
        }
        saveUpdatedPortal(portal.withNameLoreRegex(regex));
        return PortalActionResult.ok(regex == null || regex.isBlank()
                ? "Name/Lore-Regex entfernt."
                : "Name/Lore-Regex gesetzt: " + regex);
    }

    public PortalActionResult updateExtraTargetWeight(UUID actor, boolean isAdmin, String name, int index, int newWeight) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        targets.set(index, current.withWeight(newWeight));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        return PortalActionResult.ok("Gewicht für Ziel #" + (index + 1) + " auf " + Math.max(1, newWeight) + " gesetzt.");
    }

    public PortalActionResult updateExtraTargetSlot(UUID actor, boolean isAdmin, String name, int index, Integer targetSlot) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        targets.set(index, current.withTargetSlot(targetSlot));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        String slotLabel = targetSlot == null ? "Auto" : "Slot " + targetSlot;
        return PortalActionResult.ok("Ziel-Slot für Ziel #" + (index + 1) + " auf " + slotLabel + " gesetzt.");
    }

    public PortalActionResult updateExtraTargetFilter(UUID actor, boolean isAdmin, String name, int index,
                                                      de.eddi.transferItem.model.FilterMode filterMode,
                                                      Set<org.bukkit.Material> filterMaterials) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        targets.set(index, current.withFilter(filterMode, filterMaterials));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        String modeLabel = filterMode == null ? "Portal-Filter" : filterMode.name();
        return PortalActionResult.ok("Filter für Ziel #" + (index + 1) + " aktualisiert (" + modeLabel + ").");
    }

    public PortalActionResult duplicateExtraTarget(UUID actor, boolean isAdmin, String name, int index) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        targets.add(new PortalTarget(current.world(), current.pos(), current.weight(), null, null, Set.of()));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        return PortalActionResult.ok("Ziel #" + (index + 1) + " dupliziert (neues Ziel #" + targets.size() + ").");
    }

    public PortalActionResult updateExtraTargetSourceSlot(UUID actor, boolean isAdmin, String name, int index, Integer sourceSlot) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        targets.set(index, current.withSourceSlot(sourceSlot));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        String slotLabel = sourceSlot == null ? "Auto" : "Slot " + sourceSlot;
        return PortalActionResult.ok("Quell-Slot für Ziel #" + (index + 1) + " auf " + slotLabel + " gesetzt.");
    }

    public PortalActionResult updateExtraTargetRouteTo(UUID actor, boolean isAdmin, String name, int index, Integer routeToIndex) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        targets.set(index, current.withRouteToIndex(routeToIndex));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        String routeLabel = routeToIndex == null ? "Aus" : (routeToIndex == -1 ? "Pos1" : (routeToIndex == 0 ? "Pos2" : "Ziel #" + routeToIndex));
        return PortalActionResult.ok("Routing für Ziel #" + (index + 1) + " auf " + routeLabel + " gesetzt.");
    }

    public PortalActionResult updateExtraTargetLabel(UUID actor, boolean isAdmin, String name, int index, String label) {
        Portal portal = portalsByName.get(name);
        if (portal == null) return PortalActionResult.error("Portal '" + name + "' existiert nicht!");
        if (!portal.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        List<PortalTarget> targets = new ArrayList<>(portal.extraTargets());
        if (index < 0 || index >= targets.size()) {
            return PortalActionResult.error("Ungültiger Ziel-Index.");
        }
        PortalTarget current = targets.get(index);
        String oldName = current.label() != null ? current.label()
                : (current.world().equals(portal.world1()) && current.pos().equals(portal.pos1()) ? "Pos1"
                : (current.world().equals(portal.world2()) && current.pos().equals(portal.pos2()) ? "Pos2"
                : "Ziel #" + (index + 1)));
        targets.set(index, current.withLabel(label));
        saveUpdatedPortal(portal.withExtraTargets(targets));
        return PortalActionResult.ok(label == null || label.isBlank()
                ? "Name für " + oldName + " zurückgesetzt."
                : oldName + " umbenannt zu '" + label + "'.");
    }

    public PortalActionResult clonePortal(UUID actor, boolean isAdmin, String sourceName, String targetName) {
        Portal source = portalsByName.get(sourceName);
        if (source == null) return PortalActionResult.error("Quell-Portal '" + sourceName + "' existiert nicht!");
        if (!source.hasAccess(actor, isAdmin)) return PortalActionResult.error("Keine Berechtigung!");
        if (!isValidPortalName(targetName)) return PortalActionResult.error("Ungültiger Portalname.");
        if (portalsByName.containsKey(targetName)) return PortalActionResult.error("Portal '" + targetName + "' existiert bereits!");

        if (Bukkit.getServer() != null) {
            PortalCreateEvent event = new PortalCreateEvent(actor, targetName, source.world1(), source.pos1(), source.pos2());
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return PortalActionResult.error("Klonen wurde durch ein Plugin abgebrochen.");
            }
        }

        Portal cloned = new Portal(
                targetName, actor,
                source.world1(), source.world2(), source.pos1(), source.pos2(),
                false, // start disabled so user can adjust positions safely
                source.bidirectional(), source.transferItems(), source.transferRedstone(),
                source.filterMode(), source.itemFilter(), 0L,
                source.tagFilters(), source.matchNbt(), source.minTransferAmount(), source.keepInSource(),
                source.extraTargets(), source.routingMode(),
                source.transferMinecarts(), source.transferXpOrbs(),
                source.channel(), null, null, source.nbtFilters(),
                source.overflowMode(), source.maxItemsPerCycle(),
                Set.of(), source.durabilityFilter(), source.requireEnchanted(), source.nameLoreRegex()
        );
        portalsByName.put(targetName, cloned);
        indexPortalChunks(cloned);
        PortalConfig config = storage.getConfig();
        config.getPortals().put(targetName, PortalConfig.PortalEntry.fromPortal(cloned));
        config.getPlayers().computeIfAbsent(actor.toString(), k -> new ArrayList<>()).add(targetName);
        storage.save();
        return PortalActionResult.ok("Portal '" + sourceName + "' als '" + targetName + "' geklont (deaktiviert).");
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

