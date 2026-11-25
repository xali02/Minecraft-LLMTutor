package com.mctutor.quest;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StationsTest
{
    private static PackInputs pack(PackInputs.ItemInfo... items)
    {
        return new PackInputs(List.of(), List.of(items), List.of(), List.of(), List.of(), List.of(), List.of(), Set.of());
    }

    @Test
    void heuristicFindsTheMachineNamedAfterTheRecipeType()
    {
        Stations stations = new Stations(TestPacks.pack(false), Map.of());
        assertEquals(List.of("gears:press"), stations.of("gears:pressing"));
        assertEquals(List.of(), stations.of("minecraft:crafting"), "crafting has no station");
        assertEquals(List.of(), stations.of("gears:unknown_thing"));
    }

    @Test
    void machinesWinOverItemsAndShortIdsOverLongOnes()
    {
        Stations stations = new Stations(pack(
                TestPacks.item("mill:millstone_dust", false),
                TestPacks.item("mill:millstone", true),
                TestPacks.item("mill:fancy_millstone", true)), Map.of());
        assertEquals(List.of("mill:millstone"), stations.of("mill:milling"));
    }

    @Test
    void bundledTableCoversTypesTheHeuristicMisses()
    {
        Map<String, List<String>> table = Stations.bundled();
        assertEquals(List.of("create:spout"), table.get("create:filling"));
        assertEquals(List.of("farmersdelight:cutting_board"), table.get("farmersdelight:cutting"));
        Stations stations = new Stations(pack(TestPacks.item("create:spout", true)));
        assertEquals(List.of("create:spout"), stations.of("create:filling"));
        // Listed stations missing from the pack are dropped.
        assertEquals(List.of(), stations.of("create:pressing"));
    }

    @Test
    void stemsDropTheIngEnding()
    {
        assertEquals("press", Stations.stem("create:pressing"));
        assertEquals("mill", Stations.stem("create:milling"));
        assertEquals("cut", Stations.stem("farmersdelight:cutting"));
        assertEquals("mana_infusion", Stations.stem("botania:mana_infusion"));
        assertTrue(Stations.stem("x:brew").length() < 5);
    }
}
