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
        // Its ancestor first, then the parts of the press it shows (shaft and alloy are implied by the cog and casing).
        assertEquals(List.of(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:root"),
                Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:casing"),
                Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:cog")), firstPress.prerequisites());
        Chapter farm = graph.chapter("farm").orElseThrow();
        assertTrue(farm.quest(Quest.idFor("farm", QuestKind.VISIT_DIMENSION, "farm:greenhouse")).isPresent());
        assertTrue(gears.quests().size() >= MilestoneRanker.MIN_QUESTS, gears.quests().toString());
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

    @Test
    void questCountGrowsWithTheSquareRootOfQualifyingItems()
    {
        assertEquals(0, MilestoneRanker.itemCount(0));
        assertEquals(3, MilestoneRanker.itemCount(3));
        assertEquals(8, MilestoneRanker.itemCount(9));
        assertEquals(25, MilestoneRanker.itemCount(100));
        assertEquals(50, MilestoneRanker.itemCount(400));
    }

    /** A synthetic big mod: 300 parts, each used by three machines' recipes, and 40 advancements in 4 branches. */
    static PackInputs bigMod()
    {
        List<PackInputs.ItemInfo> items = new java.util.ArrayList<>();
        List<com.mctutor.client.knowledge.RecipeRecord> recipes = new java.util.ArrayList<>();
        List<PackInputs.AdvancementInfo> advancements = new java.util.ArrayList<>();
        advancements.add(new PackInputs.AdvancementInfo("big:root", null, "Big", "", "big:part0", "task"));
        for (int i = 0; i < 300; i++)
        {
            items.add(TestPacks.item("big:part" + i, i % 50 == 0));
            for (int u = 1; u <= 3; u++)
            {
                String product = "big:widget" + i + "x" + u;
                items.add(TestPacks.item(product, false));
                recipes.add(TestPacks.recipe("big:" + (u == 1 ? "press" : "mix") + "_" + i + "_" + u, product, "big:part" + i));
            }
            recipes.add(TestPacks.recipe("big:part" + i, "big:part" + i, "minecraft:iron_ingot"));
        }
        for (int b = 0; b < 4; b++)
        {
            String branch = "big:branch" + b;
            advancements.add(new PackInputs.AdvancementInfo(branch, "big:root", "Branch " + b, "", "minecraft:book", "task"));
            String parent = branch;
            for (int k = 0; k < 9; k++)
            {
                String id = branch + "/step" + k;
                advancements.add(new PackInputs.AdvancementInfo(id, parent, "Step " + b + "." + k, "", "minecraft:book", "goal"));
                parent = id;
            }
        }
        items.add(TestPacks.item("minecraft:iron_ingot", false));
        items.add(TestPacks.item("minecraft:book", false));
        return new PackInputs(List.of(new PackInputs.ModInfo("big", "Big", "1", List.of())), items, recipes, List.of(),
                advancements, List.of(), List.of(), Set.of());
    }
    @Test
    void itemMadeByAMachineNeedsTheQuestThatProvidesTheMachine()
    {
        SkeletonBuilder builder = new SkeletonBuilder(TestPacks.pack(false));
        List<MilestoneRanker.Candidate> picked = builder.candidates("gears").stream()
                .filter(c -> c.target().equals("gears:plate") || c.target().equals("gears:first_press")).toList();
        assertEquals(2, picked.size(), picked.toString());
        // The plate is only made by pressing; the press is shown by the "Pressing matters" advancement.
        Quest plate = builder.link("gears", picked).stream()
                .filter(q -> q.target().id().equals("gears:plate")).findFirst().orElseThrow();
        assertEquals(List.of(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:first_press")), plate.prerequisites());
    }

    @Test
    void itemsTheGuidesNameRankAboveItemsTheyDoNot()
    {
        com.mctutor.knowledge.guide.GuideSection notes = new com.mctutor.knowledge.guide.GuideSection("gears", "Gears: basics",
                "Plates", "Press `gears:plate` from iron; plates armour every later machine.", List.of(), List.of());
        GuideHowTo.Search guides = new GuideHowTo.Search()
        {
            @Override
            public List<com.mctutor.knowledge.guide.GuideSection> search(String modId, String query, int limit)
            {
                return List.of();
            }

            @Override
            public List<com.mctutor.knowledge.guide.GuideSection> all(String modId)
            {
                return modId.equals("gears") ? List.of(notes) : List.of();
            }
        };
        List<MilestoneRanker.Candidate> without = new SkeletonBuilder(TestPacks.pack(false)).candidates("gears").stream()
                .filter(c -> c.kind() == QuestKind.OBTAIN_ITEM).toList();
        List<MilestoneRanker.Candidate> with = new SkeletonBuilder(TestPacks.pack(false), guides).candidates("gears").stream()
                .filter(c -> c.kind() == QuestKind.OBTAIN_ITEM).toList();
        int before = without.stream().map(MilestoneRanker.Candidate::target).toList().indexOf("gears:plate");
        int after = with.stream().map(MilestoneRanker.Candidate::target).toList().indexOf("gears:plate");
        assertTrue(before > 0 && after < before, "plate moves up: " + before + " -> " + after);
        double scoreBefore = without.get(before).score();
        assertEquals(scoreBefore + MilestoneRanker.GUIDE_BONUS, with.get(after).score(), 1e-9);
        assertEquals(Set.of("gears:plate"), new SkeletonBuilder(TestPacks.pack(false), guides).mentioned("gears"));
    }

    @Test
    void tutorialDecidesTheItemQuestsTheirStagesAndOrder()
    {
        PackInputs base = TestPacks.pack(false);
        List<PackInputs.ItemInfo> items = new java.util.ArrayList<>(base.items());
        items.add(TestPacks.item("gears:manual", false)); // no recipe links it to anything
        PackInputs pack = new PackInputs(base.mods(), items, base.recipes(), base.tags(), base.advancements(),
                base.dimensions(), base.bosses(), base.skipped());
        com.mctutor.knowledge.guide.Tutorial tutorial = com.mctutor.knowledge.guide.Tutorial.parse("gears", """
                ## Basics
                Alloy first, then shafts.
                - `gears:alloy`: Everything starts with alloy.
                - `gears:shaft`: A shaft carries rotation.
                - `gears:cog`
                ## Machines
                The press turns ingots into plates.
                - `gears:press`: Build the press from a casing, shaft and cog.
                - `gears:plate`: Press iron into plates.
                - `gears:manual`: Read the manual once you can press.
                - `gears:not_an_item`: unknown ids are skipped.
                """);
        SkeletonBuilder builder = new SkeletonBuilder(pack, GuideHowTo.Search.NONE, m -> m.equals("gears") ? tutorial : null);
        Chapter gears = builder.chapter("gears");
        Set<String> steps = Set.of("gears:alloy", "gears:shaft", "gears:cog", "gears:press", "gears:plate", "gears:manual",
                "gears:casing");
        for (Quest q : gears.quests())
        {
            if (q.kind().targetsItem())
            {
                // The casing is not a step, but the press it is part of is shown by an advancement: no extra items.
                assertTrue(steps.contains(q.target().id()), "not a tutorial step: " + q.id());
            }
        }
        assertTrue(gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:red_seat")).isEmpty(), "seats are not steps");
        assertTrue(gears.quest(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:first_press")).isPresent());
        assertEquals(List.of("Basics", "Machines"), gears.sections().stream().map(Chapter.Section::name).toList());
        assertEquals("Alloy first, then shafts.", gears.sections().get(0).intro());
        Quest shaft = gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:shaft")).orElseThrow();
        assertEquals("A shaft carries rotation.", shaft.description().lines().findFirst().orElse(""));
        Quest press = gears.quest(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:first_press")).orElseThrow();
        assertTrue(press.description().contains("Build the press from a casing, shaft and cog."), press.description());
        Quest manual = gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:manual")).orElseThrow();
        assertEquals(List.of(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:plate")), manual.prerequisites(),
                "a step with no recipe link follows the step before it");
        SectionsTest.assertFlowsForward(gears.sections(), gears.quests());
    }

    @Test
    void itemWithAMachineMadePartNeedsTheMachineToo()
    {
        PackInputs base = TestPacks.pack(false);
        List<PackInputs.ItemInfo> items = new java.util.ArrayList<>(base.items());
        items.add(TestPacks.item("gears:valve", false));
        List<com.mctutor.client.knowledge.RecipeRecord> recipes = new java.util.ArrayList<>(base.recipes());
        // The valve is crafted by hand, but from a plate that only the press makes.
        recipes.add(TestPacks.recipe("gears:valve", "gears:valve", "gears:plate", "gears:alloy"));
        PackInputs pack = new PackInputs(base.mods(), items, recipes, base.tags(), base.advancements(), base.dimensions(),
                base.bosses(), base.skipped());
        SkeletonBuilder builder = new SkeletonBuilder(pack);
        assertEquals(Set.of("gears:press"), builder.chainStations("gears:valve"));
        List<MilestoneRanker.Candidate> picked = builder.candidates("gears").stream()
                .filter(c -> c.target().equals("gears:valve") || c.target().equals("gears:first_press")).toList();
        Quest valve = builder.link("gears", picked).stream()
                .filter(q -> q.target().id().equals("gears:valve")).findFirst().orElseThrow();
        assertTrue(valve.prerequisites().contains(Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:first_press")),
                valve.toString());
        assertTrue(valve.description().contains("Plate (made in a Press)"), valve.description());
    }

    @Test
    void itemNeedsTheAdvancementThatShowsOneOfItsIngredients()
    {
        PackInputs base = TestPacks.pack(false);
        List<PackInputs.AdvancementInfo> advancements = new java.util.ArrayList<>(base.advancements());
        advancements.add(new PackInputs.AdvancementInfo("gears:alloyed", "gears:root", "Alloyed", "Make some alloy",
                "gears:alloy", "task"));
        PackInputs pack = new PackInputs(base.mods(), base.items(), base.recipes(), base.tags(), advancements,
                base.dimensions(), base.bosses(), base.skipped());
        Chapter gears = new SkeletonBuilder(pack).chapter("gears");
        String alloyed = Quest.idFor("gears", QuestKind.ADVANCEMENT, "gears:alloyed");
        assertTrue(gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:alloy")).isEmpty(),
                "the advancement already asks for the alloy");
        Quest shaft = gears.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:shaft")).orElseThrow();
        assertEquals(List.of(alloyed), shaft.prerequisites());
    }
    @Test
    void woodVariantsFoldIntoOneCandidate()
    {
        PackInputs base = TestPacks.pack(false);
        List<PackInputs.ItemInfo> items = new java.util.ArrayList<>(base.items());
        List<com.mctutor.client.knowledge.RecipeRecord> recipes = new java.util.ArrayList<>(base.recipes());
        for (String wood : List.of("oak", "birch", "dark_oak"))
        {
            items.add(TestPacks.item("farm:" + wood + "_cabinet", true));
            recipes.add(TestPacks.recipe("farm:" + wood + "_cabinet", "farm:" + wood + "_cabinet", "minecraft:" + wood + "_slab",
                    "farm:knife"));
        }
        PackInputs pack = new PackInputs(base.mods(), items, recipes, base.tags(), base.advancements(), base.dimensions(),
                base.bosses(), base.skipped());
        List<String> ids = new SkeletonBuilder(pack).candidates("farm").stream().map(MilestoneRanker.Candidate::target).toList();
        assertEquals(1, ids.stream().filter(i -> i.endsWith("_cabinet")).count(), ids.toString());
        assertEquals("farm:cabinet", MilestoneRanker.variantKey("farm:dark_oak_cabinet"));
    }

    @Test
    void bigModGetsALongChapterInReadableSections()
    {
        SkeletonBuilder builder = new SkeletonBuilder(bigMod());
        Chapter big = builder.chapter("big");
        assertTrue(big.quests().size() > 60, "41 advancements + about 2.5 * sqrt(300) items: " + big.quests().size());
        assertTrue(big.sections().size() >= 4, big.sections().toString());
        for (Chapter.Section section : big.sections())
        {
            assertTrue(section.quests().size() <= Sections.SECTION_MAX, section.toString());
        }
        int listed = big.sections().stream().mapToInt(s -> s.quests().size()).sum();
        assertEquals(big.quests().size(), listed, "every quest is in exactly one section");
        assertTrue(big.sections().stream().anyMatch(s -> s.name().startsWith("Branch 0")), big.sections().toString());
        SectionsTest.assertFlowsForward(big.sections(), big.quests());

        Chapter small = new SkeletonBuilder(TestPacks.pack(false)).chapter("farm");
        assertTrue(small.sections().isEmpty(), "a small chapter is one view");
        assertEquals(1, small.views().size());
    }
}
