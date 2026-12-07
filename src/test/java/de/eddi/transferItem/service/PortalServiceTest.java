package de.eddi.transferItem.service;

import de.eddi.transferItem.model.BlockPos;
import de.eddi.transferItem.model.DurabilityFilter;
import de.eddi.transferItem.model.OverflowMode;
import de.eddi.transferItem.model.Portal;
import de.eddi.transferItem.model.PortalConfig;
import de.eddi.transferItem.storage.PortalStorage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PortalServiceTest {

    private static class InMemoryStorage implements PortalStorage {
        private final PortalConfig config = new PortalConfig();
        int saveCount = 0;

        @Override
        public void load() {
        }

        @Override
        public void save() {
            saveCount++;
        }

        @Override
        public void saveSync() {
            saveCount++;
        }

        @Override
        public PortalConfig getConfig() {
            return config;
        }
    }

    @Test
    void createCloneTrustAndDeleteFlow() {
        InMemoryStorage storage = new InMemoryStorage();
        PortalService service = new PortalService(storage);
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();

        assertTrue(service.createPortal(owner, "alpha", "world", new BlockPos(0, 64, 0), new BlockPos(32, 64, 32)).success());
        assertTrue(service.addTrustedPlayer(owner, false, "alpha", friend).success());

        List<Portal> friendPortals = service.getPlayerPortals(friend);
        assertEquals(1, friendPortals.size());
        assertEquals("alpha", friendPortals.get(0).name());

        // Trusted player cannot delete
        assertFalse(service.deletePortal(friend, false, "alpha").success());

        // Clone copies settings and starts disabled
        assertTrue(service.setOverflowMode(owner, false, "alpha", OverflowMode.DROP).success());
        assertTrue(service.setDurabilityFilter(owner, false, "alpha", DurabilityFilter.DAMAGED_ONLY).success());
        assertTrue(service.clonePortal(owner, false, "alpha", "beta").success());

        Portal beta = service.getPortal("beta").orElseThrow();
        assertFalse(beta.enabled());
        assertEquals(OverflowMode.DROP, beta.overflowMode());
        assertEquals(DurabilityFilter.DAMAGED_ONLY, beta.durabilityFilter());

        // Owner can delete
        assertTrue(service.deletePortal(owner, false, "alpha").success());
        assertTrue(service.getPortal("alpha").isEmpty());
    }

    @Test
    void spatialChunkIndexTracksUpdatesAndRemovals() {
        InMemoryStorage storage = new InMemoryStorage();
        PortalService service = new PortalService(storage);
        UUID owner = UUID.randomUUID();

        service.createPortal(owner, "p1", "world", new BlockPos(5, 64, 5), new BlockPos(40, 64, 40));
        assertEquals(1, service.getPortalsInChunk("world", 0, 0).size());
        assertEquals(1, service.getPortalsInChunk("world", 2, 2).size());
        assertEquals(0, service.getPortalsInChunk("world", 5, 5).size());

        service.updatePos2(owner, false, "p1", "world", new BlockPos(85, 64, 85));
        assertEquals(0, service.getPortalsInChunk("world", 2, 2).size());
        assertEquals(1, service.getPortalsInChunk("world", 5, 5).size());

        service.deletePortal(owner, false, "p1");
        assertEquals(0, service.getPortalsInChunk("world", 0, 0).size());
        assertEquals(0, service.getPortalsInChunk("world", 5, 5).size());
    }

    @Test
    void rateLimitRespectsServerCapAndRegexValidates() {
        InMemoryStorage storage = new InMemoryStorage();
        storage.getConfig().setMaxItemsPerCycleCap(16);
        PortalService service = new PortalService(storage);
        UUID owner = UUID.randomUUID();

        service.createPortal(owner, "p1", "world", new BlockPos(0, 64, 0), new BlockPos(1, 64, 1));
        service.setMaxItemsPerCycle(owner, false, "p1", 64);
        assertEquals(16, service.getPortal("p1").orElseThrow().maxItemsPerCycle());

        assertFalse(service.setNameLoreRegex(owner, false, "p1", "[invalid(").success());
        assertTrue(service.setNameLoreRegex(owner, false, "p1", "Diamant.*").success());
    }

    @Test
    void dirtyFlagFlushesStatsWithoutImmediateSaveSpam() {
        InMemoryStorage storage = new InMemoryStorage();
        PortalService service = new PortalService(storage);
        UUID owner = UUID.randomUUID();

        service.createPortal(owner, "p1", "world", new BlockPos(0, 64, 0), new BlockPos(1, 64, 1));
        int savesBefore = storage.saveCount;

        service.recordTransferredItems("p1", 10);
        service.recordTransferredItems("p1", 5);
        assertEquals(savesBefore, storage.saveCount);
        assertEquals(15, service.getPortal("p1").orElseThrow().transferredItems());

        service.flushIfDirty();
        assertEquals(savesBefore + 1, storage.saveCount);
        service.flushIfDirty();
        assertEquals(savesBefore + 1, storage.saveCount);
    }
}

