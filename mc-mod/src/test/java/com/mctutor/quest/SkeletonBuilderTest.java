package com.mctutor.quest;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkeletonBuilderTest
{
    @Test
    void modEdgesCountCrossModRecipesAndDeclaredDependencies()
    {
        PackInputs pack = TestPacks.pack(true);
        Set<String> content = Set.of("gears", "farm", "gearaddon");
        Map<String, Map<String, Integer>> counts = ModEdges.recipeCounts(pack.recipes(), content);
        assertEquals(Map.of("gears", 3), counts.get("gearaddon"));
        assertFalse(counts.containsKey("gears"), "vanilla items never make an edge: " + counts);

        List<ModEdge> edges = ModEdges.compute(pack, content);
        // The addon both declares and uses gears: one edge, the declared dependency wins.
        List<ModEdge> addon = edges.stream().filter(e -> e.touches("gearaddon")).toList();
        assertEquals(1, addon.size(), edges.toString());
        assertEquals(ModEdge.Kind.ADDON_OF, addon.get(0).kind());
        assertEquals("gears", addon.get(0).to());
        // gears depends on lib, but lib is a skipped library: no edge.
        assertTrue(edges.stream().noneMatch(e -> e.touches("lib")));
    }

    @Test
    void requiresEdgeWithoutDeclaredDependency()
    {
        PackInputs base = TestPacks.pack(true);
        List<PackInputs.ModInfo> mods = base.mods().stream().map(m -> m.id().equals("gearaddon")
                ? new PackInputs.ModInfo(m.id(), m.name(), m.version(), List.of()) : m).toList();
        PackInputs pack = new PackInputs(mods, base.items(), base.recipes(), base.tags(), base.advancements(),
                base.dimensions(), base.bosses(), base.skipped());
        ModEdge edge = ModEdges.compute(pack, Set.of("gears", "farm", "gearaddon")).stream()
                .filter(e -> e.touches("gearaddon")).findFirst().orElseThrow();
        assertEquals(ModEdge.Kind.REQUIRES, edge.kind());
        assertEquals(1.0, edge.weight());
        assertTrue(edge.reason().contains("3 recipes"), edge.reason());
    }

    @Test
    void milestonesRankCoreComponentsAndMachinesAboveUbiquitousItems()
    {
        PackInputs pack = TestPacks.pack(false);
        SkeletonBuilder builder = new SkeletonBuilder(pack);
        List<MilestoneRanker.Candidate> items = builder.candidates("gears").stream()
                .filter(c -> c.kind() == QuestKind.OBTAIN_ITEM).toList();
        List<String> ids = items.stream().map(MilestoneRanker.Candidate::target).toList();
        // Alloy goes into most gears recipes; the press is a machine.
        assertEquals("gears:alloy", ids.get(0), ids.toString());
        assertTrue(ids.indexOf("gears:press") < ids.indexOf("gears:plate"), ids.toString());
        // Two seat colours fold into one candidate.
        assertEquals(1, ids.stream().filter(i -> i.endsWith("_seat")).count(), ids.toString());
        // Vanilla iron is not a gears milestone.
        assertFalse(ids.contains("minecraft:iron_ingot"));

        List<MilestoneRanker.Candidate> all = builder.candidates("gears");
        assertEquals(QuestKind.KILL_ENTITY, all.get(0).kind());
        assertTrue(all.stream().anyMatch(c -> c.target().equals("gears:first_press")));
        assertTrue(all.stream().noneMatch(c -> c.target().equals("gears:hidden")), "advancements without a title are skipped");
    }

    @Test
    void idfDownWeightsItemsEveryRecipeUses()
    {
        RecipeStats stats = new RecipeStats(TestPacks.pack(false).recipes(), TestPacks.pack(false).tags());
        assertTrue(stats.idf("minecraft:iron_ingot") < stats.idf("gears:casing"));
    }

    @Test
    void transitiveReductionDropsImpliedLinksAndBreaksCycles()
    {
        Map<String, List<String>> deps = new LinkedHashMap<>();
        deps.put("press", List.of("casing", "shaft", "alloy"));
        deps.put("casing", List.of("alloy"));
        deps.put("shaft", List.of("alloy"));
        deps.put("alloy", List.of());
        deps.put("block", List.of("ingot"));
        deps.put("ingot", List.of("block", "missing"));
        Map<String, List<String>> reduced = PrerequisiteGraph.reduce(deps);
        assertEquals(List.of("casing", "shaft"), reduced.get("press"));
        assertEquals(List.of("alloy"), reduced.get("casing"));
        assertEquals(List.of(), reduced.get("alloy"));
        // The ingot/block loop keeps exactly one direction; unknown ids disappear.
        int loop = reduced.get("block").size() + reduced.get("ingot").size();
        assertEquals(1, loop, reduced.toString());
    }

    @Test
    void skeletonGraphHasAChapterPerContentModWithReducedPrerequisites()
    {
        QuestGraph graph = new SkeletonBuilder(TestPacks.pack(false)).build("fp", "now", null);
        assertEquals(List.of("farm", "gears"), graph.chapters().stream().map(Chapter::modId).toList());
        Chapter gears = graph.chapter("gears").orElseThrow();
        Quest cog = gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:cog")).orElseThrow();
        String shaft = Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:shaft");
        String alloy = Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:alloy");
        assertEquals(List.of(shaft), cog.prerequisites(), "alloy is implied through the shaft: " + cog);
        // The "Pressing matters" advancement shows the press, so the press item is not a second quest.
        assertTrue(gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:press")).isEmpty());
        assertTrue(gears.quest(alloy).isPresent());
        Quest firstPress = gears.quest(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:first_press")).orElseThrow();
        assertEquals(List.of(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:root")), firstPress.prerequisites());
        Chapter farm = graph.chapter("farm").orElseThrow();
        assertTrue(farm.quest(Quest.idFor("farm", QuestKind.VISIT_DIMENSION, "farm:greenhouse")).isPresent());
        assertTrue(gears.quests().size() <= MilestoneRanker.MAX_MILESTONES);
    }

    @Test
    void addonsAreLaidOutRightOfTheirBaseModAndSavedPositionsStay()
    {
        QuestGraph graph = new SkeletonBuilder(TestPacks.pack(true)).build("fp", "now", null);
        GridPos gears = graph.chapter("gears").orElseThrow().position();
        GridPos addon = graph.chapter("gearaddon").orElseThrow().position();
        assertTrue(addon.x() > gears.x(), gears + " " + addon);

        Chapter moved = graph.chapter("farm").orElseThrow().withPosition(new GridPos(7, 7));
        QuestGraph again = new SkeletonBuilder(TestPacks.pack(true)).build("fp2", "later", graph.withChapter(moved));
        assertEquals(new GridPos(7, 7), again.chapter("farm").orElseThrow().position());
        assertEquals(gears, again.chapter("gears").orElseThrow().position());
    }
}
