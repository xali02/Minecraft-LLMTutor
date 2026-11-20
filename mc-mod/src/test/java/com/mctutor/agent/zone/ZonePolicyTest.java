package com.mctutor.agent.zone;

import com.mctutor.agent.memory.CompanionMemory;
import com.mctutor.agent.zone.ZonePolicy.Kind;
import com.mctutor.agent.zone.ZonePolicy.Landmark;
import com.mctutor.agent.zone.ZonePolicy.Mode;
import com.mctutor.agent.zone.ZonePolicy.Verdict;
import com.mctutor.agent.zone.ZonePolicy.Zone;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZonePolicyTest
{
    private static final String OW = "minecraft:overworld";
    private static final Zone FARM = new Zone("farm", OW, 100, 64, 100, 10, Kind.PROTECTED);
    private static final Zone QUARRY = new Zone("quarry", OW, 200, 40, 200, 20, Kind.FREE);
    private static final Landmark HOME = new Landmark("home", OW, 0, 64, 0);

    @Test
    void protectedZonesDenyAndFreeZonesAllowInEveryMode()
    {
        for (Mode mode : Mode.values())
        {
            assertEquals(Verdict.DENY, ZonePolicy.modify(mode, List.of(FARM, QUARRY), List.of(), OW, 105, 64, 95));
            assertEquals(Verdict.ALLOW, ZonePolicy.modify(mode, List.of(FARM, QUARRY), List.of(), OW, 210, 35, 190));
        }
    }

    @Test
    void protectedWinsWhereZonesOverlap()
    {
        Zone wide = new Zone("wide", OW, 100, 64, 100, 50, Kind.FREE);
        assertEquals(Verdict.DENY, ZonePolicy.modify(Mode.FREE, List.of(wide, FARM), List.of(), OW, 100, 64, 100));
    }

    @Test
    void modesDecideOutsideZones()
    {
        assertEquals(Verdict.DENY, ZonePolicy.modify(Mode.STRICT, List.of(), List.of(), OW, 500, 64, 500));
        assertEquals(Verdict.ALLOW, ZonePolicy.modify(Mode.FREE, List.of(), List.of(HOME), OW, 5, 64, 5));
        assertEquals(Verdict.CHECK_BUILT, ZonePolicy.modify(Mode.AUTO, List.of(), List.of(HOME), OW, 500, 64, 500));
        assertEquals(Verdict.DENY, ZonePolicy.modify(Mode.AUTO, List.of(), List.of(HOME), OW, 20, 60, -20), "near home");
    }

    @Test
    void zonesAreScopedToTheirDimension()
    {
        assertEquals(Verdict.CHECK_BUILT, ZonePolicy.modify(Mode.AUTO, List.of(FARM), List.of(), "minecraft:the_nether", 100, 64, 100));
    }

    @Test
    void harvestingSkipsHomeButNotTheWild()
    {
        assertFalse(ZonePolicy.mayHarvest(Mode.AUTO, List.of(), List.of(HOME), OW, 3, 64, 3));
        assertTrue(ZonePolicy.mayHarvest(Mode.STRICT, List.of(), List.of(HOME), OW, 300, 64, 3));
        assertTrue(ZonePolicy.mayHarvest(Mode.FREE, List.of(), List.of(HOME), OW, 3, 64, 3));
        assertFalse(ZonePolicy.mayHarvest(Mode.FREE, List.of(FARM), List.of(), OW, 100, 64, 100));
    }

    @Test
    void memoryKeepsZonesModeAndStanceAcrossJson()
    {
        CompanionMemory memory = new CompanionMemory();
        memory.setZone(FARM);
        memory.setZone(new Zone("farm", OW, 1, 2, 3, 5, Kind.FREE)); // same name replaces
        memory.setZoneMode(Mode.STRICT);
        memory.setStance("passive");
        CompanionMemory loaded = CompanionMemory.fromJson(memory.toJson());
        assertEquals(1, loaded.zoneList().size());
        assertEquals(Kind.FREE, loaded.zoneList().get(0).kind());
        assertEquals(Mode.STRICT, loaded.zoneMode());
        assertEquals("passive", loaded.stance());
        assertTrue(loaded.promptBlock(2000).contains("farm: free"));
    }

    @Test
    void oldMemoryFilesGetDefaults()
    {
        CompanionMemory loaded = CompanionMemory.fromJson("{\"summary\": \"hi\"}");
        assertEquals(Mode.AUTO, loaded.zoneMode());
        assertEquals("defensive", loaded.stance());
        assertTrue(loaded.zoneList().isEmpty());
    }
}
