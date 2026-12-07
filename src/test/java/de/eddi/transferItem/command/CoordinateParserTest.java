package de.eddi.transferItem.command;

import de.eddi.transferItem.model.BlockPos;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CoordinateParserTest {

    @Test
    void parsesAbsoluteAndRelativeCoordinates() {
        Location origin = new Location(null, 100, 64, -200);
        Optional<BlockPos> pos = CoordinateParser.parsePos(new String[]{"10", "~", "~-5"}, 0, origin);
        assertTrue(pos.isPresent());
        assertEquals(new BlockPos(10, 64, -205), pos.get());
    }

    @Test
    void parsesPositiveRelativeOffset() {
        assertEquals(112, CoordinateParser.parseCoordinate("~+12", 100));
        assertEquals(95, CoordinateParser.parseCoordinate("~-5", 100));
    }

    @Test
    void rejectsInvalidCoordinates() {
        Location origin = new Location(null, 0, 64, 0);
        assertTrue(CoordinateParser.parsePos(new String[]{"abc", "64", "0"}, 0, origin).isEmpty());
        assertTrue(CoordinateParser.parsePos(new String[]{"1", "64"}, 0, origin).isEmpty());
    }
}

