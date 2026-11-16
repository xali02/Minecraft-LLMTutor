package com.mctutor.agent.knowledge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Bm25IndexTest
{
    private static Bm25Index<String> sample()
    {
        Bm25Index<String> index = new Bm25Index<>();
        index.add("ruby_ore", "examplemod:ruby_ore \"Ruby Ore\" block; ore, needs iron pickaxe");
        index.add("ruby", "examplemod:ruby \"Ruby\" item; made by smelting from examplemod:ruby_ore");
        index.add("iron_ingot", "minecraft:iron_ingot \"Iron Ingot\" item; made by smelting from minecraft:raw_iron");
        index.add("oak_log", "minecraft:oak_log \"Oak Log\" block; mined fastest with axe");
        index.add("tomato", "farmersdelight:tomato \"番茄\" food, restores 1 hunger");
        return index;
    }

    @Test
    void tokenizesIdsAndStripsPlurals()
    {
        assertEquals(List.of("minecraft", "raw", "iron", "ingot", "berry"), Bm25Index.tokenize("minecraft:raw_iron INGOTS berries"));
    }

    @Test
    void ranksTheDocumentSharingTheRarestTermsFirst()
    {
        List<Bm25Index.Hit<String>> hits = sample().search("where do I find ruby ores", 3);
        assertEquals("ruby_ore", hits.get(0).doc());
        assertTrue(hits.stream().anyMatch(h -> h.doc().equals("ruby")));
        assertTrue(hits.stream().noneMatch(h -> h.doc().equals("oak_log")));
    }

    @Test
    void matchesChineseByCharacterPairs()
    {
        List<Bm25Index.Hit<String>> hits = sample().search("我想要番茄", 2);
        assertEquals("tomato", hits.get(0).doc());
    }

    @Test
    void unrelatedQueryReturnsNothing()
    {
        assertTrue(sample().search("diamond chestplate", 5).isEmpty());
    }
}
