package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeRecord;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrossLinksTest
{
    private static String id(String mod, String item)
    {
        return Quest.idFor(mod, QuestKind.OBTAIN_ITEM, item);
    }

    @Test
    void addonQuestsLinkToTheNearestBaseModQuests()
    {
        QuestGraph graph = new SkeletonBuilder(TestPacks.pack(true)).build("fp", "t", null);
        List<QuestLink> links = graph.questLinks();
        assertFalse(links.isEmpty());
        for (QuestLink link : links)
        {
            assertFalse(QuestLink.modOf(link.quest()).equals(QuestLink.modOf(link.needs())), link.toString());
            assertTrue(graph.quest(link.quest()).isPresent() && graph.quest(link.needs()).isPresent(), link.toString());
        }
        String nozzle = id("gearaddon", "gearaddon:nozzle");
        List<String> nozzleNeeds = graph.linksInto(nozzle).stream().map(QuestLink::needs).toList();
        assertEquals(List.of(id("gears", "gears:shaft")), nozzleNeeds, "alloy is implied by the shaft: " + links);
        assertTrue(graph.linksInto(nozzle).get(0).reason().contains("from Gears"), links.toString());

        // Soft: the nozzle is available although the shaft is not done.
        Quest quest = graph.quest(nozzle).orElseThrow();
        assertEquals(QuestStatus.AVAILABLE, new QuestProgress().status(quest));

        // The pack map's addon edge now names the shared quests.
        ModEdge edge = graph.modEdges().stream().filter(e -> e.touches("gearaddon")).findFirst().orElseThrow();
        assertEquals(ModEdge.Kind.ADDON_OF, edge.kind());
        assertTrue(edge.reason().contains("use Gears's"), edge.reason());
    }

    @Test
    void linksImpliedByAPrerequisiteAreDropped()
    {
        QuestGraph graph = new SkeletonBuilder(TestPacks.pack(true)).build("fp", "t", null);
        String jetpack = id("gearaddon", "gearaddon:jetpack");
        Set<String> needs = new java.util.HashSet<>(graph.linksInto(jetpack).stream().map(QuestLink::needs).toList());
        // The shaft is reached through the nozzle's link; the jetpack only adds what is new (the cog).
        assertFalse(needs.contains(id("gears", "gears:shaft")), graph.questLinks().toString());
        assertFalse(needs.contains(id("gears", "gears:alloy")), graph.questLinks().toString());
    }

    /** "hub" makes 12 parts; "spoke" makes 12 gadgets, each from one hub part. */
    private static PackInputs hubAndSpoke()
    {
        List<PackInputs.ItemInfo> items = new ArrayList<>();
        List<RecipeRecord> recipes = new ArrayList<>();
        items.add(TestPacks.item("minecraft:iron_ingot", false));
        items.add(TestPacks.item("minecraft:book", false));
        for (int i = 0; i < 12; i++)
        {
            items.add(TestPacks.item("hub:part" + i, true));
            items.add(TestPacks.item("spoke:gadget" + i, true));
            recipes.add(TestPacks.recipe("hub:part" + i, "hub:part" + i, "minecraft:iron_ingot"));
            recipes.add(TestPacks.recipe("spoke:gadget" + i, "spoke:gadget" + i, "hub:part" + i, "minecraft:iron_ingot"));
        }
        return new PackInputs(List.of(new PackInputs.ModInfo("hub", "Hub", "1", List.of()),
                new PackInputs.ModInfo("spoke", "Spoke", "1", List.of())), items, recipes, List.of(), List.of(), List.of(),
                List.of(), Set.of());
    }

    @Test
    void densityCapsHoldPerQuestPairAndChapter()
    {
        QuestGraph graph = new SkeletonBuilder(hubAndSpoke()).build("fp", "t", null);
        Chapter spoke = graph.chapter("spoke").orElseThrow();
        assertTrue(spoke.quests().size() >= 8, spoke.quests().toString());
        // Every gadget could link to its part; the pair cap keeps three.
        assertEquals(CrossLinks.MAX_PER_PAIR, graph.questLinks().size(), graph.questLinks().toString());
        Map<String, Integer> perQuest = new HashMap<>();
        graph.questLinks().forEach(l -> perQuest.merge(l.quest(), 1, Integer::sum));
        assertTrue(perQuest.values().stream().allMatch(n -> n <= CrossLinks.MAX_PER_QUEST));
        assertTrue(graph.questLinks().size() <= CrossLinks.maxPerChapter(spoke.quests().size()) + CrossLinks.MAX_PER_PAIR);
        assertEquals(3, CrossLinks.maxPerChapter(10));
        assertEquals(8, CrossLinks.maxPerChapter(40));
    }

    @Test
    void linksSurviveJsonAndAreRecomputedOnUpdate() throws Exception
    {
        QuestGraph before = new SkeletonBuilder(TestPacks.pack(false)).build("fp1", "t", null);
        assertTrue(before.questLinks().isEmpty(), "no addon, no links");
        QuestUpdater.Update update = QuestUpdater.update(before, new SkeletonBuilder(TestPacks.pack(true)), "fp2", "t2");
        assertFalse(update.graph().questLinks().isEmpty());
        assertEquals(update.graph(), QuestJson.graphFromJson(QuestJson.toJson(update.graph())));
        QuestUpdater.Update back = QuestUpdater.update(update.graph(), new SkeletonBuilder(TestPacks.pack(false)), "fp3", "t3");
        assertTrue(back.graph().questLinks().isEmpty(), "links of a removed mod go with it");
    }
}
