package de.eddi.transferItem.model;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PortalModelTest {

    @Test
    void overflowModeCyclesAndParsesSafely() {
        assertEquals(OverflowMode.DROP, OverflowMode.WAIT.next());
        assertEquals(OverflowMode.TRASH, OverflowMode.DROP.next());
        assertEquals(OverflowMode.WAIT, OverflowMode.TRASH.next());
        assertEquals(OverflowMode.WAIT, OverflowMode.fromString("invalid"));
        assertEquals(OverflowMode.TRASH, OverflowMode.fromString("trash"));
    }

    @Test
    void durabilityFilterCyclesAndParsesSafely() {
        assertEquals(DurabilityFilter.FULL_ONLY, DurabilityFilter.ANY.next());
        assertEquals(DurabilityFilter.DAMAGED_ONLY, DurabilityFilter.FULL_ONLY.next());
        assertEquals(DurabilityFilter.ANY, DurabilityFilter.DAMAGED_ONLY.next());
        assertEquals(DurabilityFilter.ANY, DurabilityFilter.fromString(null));
    }

    @Test
    void trustedPlayerHasAccess() {
        UUID owner = UUID.randomUUID();
        UUID trusted = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        Portal portal = new Portal("test", owner, "world", new BlockPos(0, 64, 0), new BlockPos(10, 64, 10))
                .withTrustedPlayers(Set.of(trusted));

        assertTrue(portal.hasAccess(owner, false));
        assertTrue(portal.hasAccess(trusted, false));
        assertFalse(portal.hasAccess(stranger, false));
        assertTrue(portal.hasAccess(stranger, true));
    }

    @Test
    void materialWhitelistAndBlacklistWork() {
        Portal whitelist = new Portal("wl", UUID.randomUUID(), "world", new BlockPos(0, 0, 0), new BlockPos(1, 1, 1))
                .withFilterMode(FilterMode.WHITELIST)
                .withItemFilter(Set.of(Material.DIAMOND, Material.EMERALD));

        assertTrue(whitelist.allowsItem(Material.DIAMOND));
        assertFalse(whitelist.allowsItem(Material.DIRT));

        Portal blacklist = whitelist.withFilterMode(FilterMode.BLACKLIST);
        assertFalse(blacklist.allowsItem(Material.DIAMOND));
        assertTrue(blacklist.allowsItem(Material.DIRT));
    }
}

