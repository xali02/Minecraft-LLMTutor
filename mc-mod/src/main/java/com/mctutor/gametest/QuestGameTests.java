package com.mctutor.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ModEntry;
import com.mctutor.client.context.ModpackFingerprint;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.LivePackInputs;
import com.mctutor.quest.LiveRegistry;
import com.mctutor.quest.ModEdge;
import com.mctutor.quest.PackInputs;
import com.mctutor.quest.PrerequisiteGraph;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestStore;
import com.mctutor.quest.QuestUpdater;
import com.mctutor.quest.QuestValidator;
import com.mctutor.quest.SkeletonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The quest graph built from the mods loaded in the test server (the dev-mods pack when present). */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class QuestGameTests
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static PackInputs inputs;
    private static QuestGraph graph;

    private QuestGameTests()
    {
    }

    private static synchronized QuestGraph graph(GameTestHelper helper)
    {
        if (graph == null)
        {
            MinecraftServer server = helper.getLevel().getServer();
            inputs = LivePackInputs.collect(helper.getLevel(), server.levelKeys(), server.getAdvancements().getAllAdvancements());
            String fingerprint = ModpackFingerprint.fromMods(inputs.mods().stream()
                    .map(m -> new ModEntry(m.id(), m.version())).toList());
            graph = new SkeletonBuilder(inputs, LivePackInputs.guides(), LivePackInputs.tutorials()).build(fingerprint, "gametest", null);
            StringBuilder summary = new StringBuilder("Quest graph: " + graph.chapters().size() + " chapters, "
                    + graph.questCount() + " quests, " + graph.modEdges().size() + " edges, " + graph.questLinks().size()
                + " quest links");
            for (Chapter chapter : graph.chapters())
            {
                summary.append("\n  ").append(chapter.modId()).append(" @").append(chapter.position()).append(": ")
                        .append(chapter.quests().size()).append(" quests, sections ")
                        .append(chapter.views().stream().map(v -> v.name() + "(" + v.quests().size() + ")").toList());
            }
            for (ModEdge edge : graph.modEdges())
            {
                summary.append("\n  edge ").append(edge.kind()).append(' ').append(edge.from()).append(" -> ")
                        .append(edge.to()).append(String.format(" %.2f ", edge.weight())).append(edge.reason());
            }
            for (com.mctutor.quest.QuestLink link : graph.questLinks())
            {
                summary.append("\n  link ").append(link.quest()).append(" <- ").append(link.needs()).append(": ")
                        .append(link.reason());
            }
            LOGGER.info(summary.toString());
        }
        return graph;
    }

    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void graphBuildsAndSavesForTheLoadedPack(GameTestHelper helper) throws IOException
    {
        QuestGraph built = graph(helper);
        helper.assertTrue(!built.chapters().isEmpty(), "no chapters built");
        QuestStore store = new QuestStore(FMLPaths.CONFIGDIR.get().resolve("mctutor").resolve("quests"));
        store.save(built);
        helper.assertTrue(store.load(built.fingerprint()).orElseThrow().equals(built), "saved graph does not read back");
        helper.succeed();
    }

    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void everyContentModHasAChapter(GameTestHelper helper)
    {
        QuestGraph built = graph(helper);
        Set<String> content = new SkeletonBuilder(inputs, LivePackInputs.guides(), LivePackInputs.tutorials()).contentMods();
        Set<String> missing = new TreeSet<>(content);
        built.chapters().forEach(c -> missing.remove(c.modId()));
        helper.assertTrue(missing.isEmpty(), "content mods without a chapter: " + missing);
        for (String skipped : inputs.skipped())
        {
            helper.assertTrue(built.chapter(skipped).isEmpty(), "library " + skipped + " got a chapter");
        }
        for (String expected : List.of("create", "botania", "tconstruct", "farmersdelight"))
        {
            if (inputs.mods().stream().anyMatch(m -> m.id().equals(expected)))
            {
                helper.assertTrue(built.chapter(expected).isPresent(), expected + " has no chapter");
            }
        }
        helper.assertTrue(built.chapter("jei").isEmpty(), "JEI has no content items and gets no chapter");
        helper.succeed();
    }

    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void everyQuestIdResolves(GameTestHelper helper)
    {
        QuestGraph built = graph(helper);
        List<String> problems = QuestValidator.problems(built, LiveRegistry.of(inputs));
        helper.assertTrue(problems.isEmpty(), "unresolved ids: " + problems);
        helper.succeed();
    }

    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void fingerprintChangeRebuildsOnlyTheChangedChapter(GameTestHelper helper)
    {
        QuestGraph built = graph(helper);
        helper.assertTrue(built.chapters().size() >= 2, "need two chapters to compare");
        String changed = built.chapters().get(0).modId();
        // The saved graph: as if the first mod was not installed yet.
        Map<String, String> mods = new HashMap<>(built.mods());
        mods.remove(changed);
        List<Chapter> others = new ArrayList<>(built.chapters().stream().filter(c -> !c.modId().equals(changed)).toList());
        QuestGraph saved = new QuestGraph("old", "before", mods, others,
                built.modEdges().stream().filter(e -> !e.touches(changed)).toList());

        QuestUpdater.Update update = QuestUpdater.update(saved, new SkeletonBuilder(inputs, LivePackInputs.guides(), LivePackInputs.tutorials()), built.fingerprint(), "after");
        helper.assertTrue(!update.full(), "a saved graph must give a partial rebuild");
        helper.assertTrue(update.rebuilt().equals(Set.of(changed)), "rebuilt " + update.rebuilt() + ", expected " + changed);
        for (Chapter chapter : others)
        {
            helper.assertTrue(update.graph().chapter(chapter.modId()).orElseThrow().equals(chapter),
                    chapter.modId() + " changed although its mod did not");
        }
        helper.assertTrue(update.graph().chapter(changed).isPresent(), changed + " was not added");
        helper.succeed();
    }

    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void questLinksResolveAndStaySparse(GameTestHelper helper)
    {
        QuestGraph built = graph(helper);
        Map<String, Integer> perQuest = new HashMap<>();
        Map<String, Integer> perPair = new HashMap<>();
        Map<String, Integer> perChapter = new HashMap<>();
        for (com.mctutor.quest.QuestLink link : built.questLinks())
        {
            helper.assertTrue(built.quest(link.quest()).isPresent(), "unknown link quest " + link);
            helper.assertTrue(built.quest(link.needs()).isPresent(), "unknown link target " + link);
            String from = com.mctutor.quest.QuestLink.modOf(link.quest());
            String to = com.mctutor.quest.QuestLink.modOf(link.needs());
            helper.assertTrue(!from.equals(to), "link inside one mod " + link);
            perQuest.merge(link.quest(), 1, Integer::sum);
            perPair.merge(from + ">" + to, 1, Integer::sum);
            perChapter.merge(from, 1, Integer::sum);
        }
        helper.assertTrue(perQuest.values().stream().allMatch(n -> n <= com.mctutor.quest.CrossLinks.MAX_PER_QUEST),
                "too many links into one quest: " + perQuest);
        helper.assertTrue(perPair.values().stream().allMatch(n -> n <= com.mctutor.quest.CrossLinks.MAX_PER_PAIR),
                "too many links between two chapters: " + perPair);
        for (Map.Entry<String, Integer> e : perChapter.entrySet())
        {
            int quests = built.chapter(e.getKey()).orElseThrow().quests().size();
            helper.assertTrue(e.getValue() <= com.mctutor.quest.CrossLinks.maxPerChapter(quests),
                    e.getKey() + " has " + e.getValue() + " links for " + quests + " quests");
        }
        helper.succeed();
    }

    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void bigModsGetMoreQuestsInSections(GameTestHelper helper)
    {
        QuestGraph built = graph(helper);
        for (Chapter chapter : built.chapters())
        {
            for (Chapter.Section section : chapter.views())
            {
                helper.assertTrue(section.quests().size() <= com.mctutor.quest.Sections.SECTION_MAX,
                        chapter.modId() + " section " + section.name() + " has " + section.quests().size() + " quests");
            }
        }
        built.chapter("create").ifPresent(create -> helper.assertTrue(create.quests().size() > 16,
                "Create has only " + create.quests().size() + " quests"));
        helper.succeed();
    }

    /**
     * The chapters read like a quest book: no quest needs one of a later section; in Create and
     * Farmer's Delight almost every quest is linked, sections are several columns deep, a quest
     * with a follower names it in a "Next:" line, and most quests carry a mod guide passage.
     */
    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void chaptersConnectAndFlowForward(GameTestHelper helper)
    {
        QuestGraph built = graph(helper);
        StringBuilder report = new StringBuilder("Chapter shape:");
        List<String> failures = new ArrayList<>();
        for (Chapter chapter : built.chapters())
        {
            List<Chapter.Section> views = chapter.views();
            Map<String, Integer> sectionOf = new HashMap<>();
            for (int i = 0; i < views.size(); i++)
            {
                for (String id : views.get(i).quests())
                {
                    sectionOf.put(id, i);
                }
            }
            for (Quest q : chapter.quests())
            {
                for (String pre : q.prerequisites())
                {
                    check(failures, sectionOf.get(pre) <= sectionOf.get(q.id()), chapter.modId() + ": " + q.id()
                            + " (section " + sectionOf.get(q.id()) + ") needs " + pre + " from later section " + sectionOf.get(pre));
                }
            }
            Map<String, List<Quest>> dependents = new HashMap<>();
            chapter.quests().forEach(q -> q.prerequisites().forEach(p -> dependents.computeIfAbsent(p, k -> new ArrayList<>()).add(q)));
            long isolated = chapter.quests().stream().filter(q -> q.prerequisites().isEmpty() && !dependents.containsKey(q.id())).count();
            long guided = chapter.quests().stream().filter(q -> q.sources().stream().anyMatch(s -> s.startsWith("guide:"))).count();
            report.append("\n  ").append(chapter.modId()).append(": ").append(chapter.quests().size()).append(" quests, ")
                    .append(isolated).append(" isolated, ").append(guided).append(" with a guide passage; columns per section ");
            List<String> columns = new ArrayList<>();
            boolean strict = chapter.modId().equals("create") || chapter.modId().equals("farmersdelight");
            for (Chapter.Section view : views)
            {
                List<Quest> quests = view.quests().stream().map(id -> chapter.quest(id).orElseThrow()).toList();
                int depth = PrerequisiteGraph.depths(quests).values().stream().max(Integer::compare).orElse(0) + 1;
                columns.add(view.name() + "=" + depth + "/" + quests.size());
                if (strict && quests.size() >= 6)
                {
                    check(failures, depth >= 3, chapter.modId() + " section " + view.name() + " is only " + depth
                            + " columns deep for " + quests.size() + " quests");
                }
            }
            report.append(columns);
            if (strict)
            {
                // An item made only by a machine comes after the quest that provides the machine.
                SkeletonBuilder builder = new SkeletonBuilder(inputs, com.mctutor.quest.GuideHowTo.Search.NONE);
                Map<String, String> provider = new HashMap<>();
                chapter.quests().stream().filter(q -> q.kind().targetsItem()).forEach(q -> provider.put(q.target().id(), q.id()));
                chapter.quests().stream().filter(q -> q.kind() == com.mctutor.quest.QuestKind.ADVANCEMENT)
                        .forEach(q -> provider.putIfAbsent(q.icon(), q.id()));
                for (Quest q : chapter.quests())
                {
                    if (!q.kind().targetsItem())
                    {
                        continue;
                    }
                    // Its own station and those of machine-made parts (a valve handle's copper sheet).
                    for (String station : builder.chainStations(q.target().id()))
                    {
                        String needed = provider.get(station);
                        check(failures, needed == null || needed.equals(q.id()) || ancestors(chapter, q.id()).contains(needed),
                                q.id() + " needs something made in " + station + " but does not come after " + needed + " (stations " + builder.chainStations(q.target().id()) + ")");
                    }
                }
                com.mctutor.knowledge.guide.Tutorial tutorial = LivePackInputs.tutorials().of(chapter.modId());
                if (chapter.modId().equals("create"))
                {
                    check(failures, tutorial != null, "create has no tutorial");
                    Set<String> steps = new java.util.HashSet<>();
                    if (tutorial != null)
                    {
                        tutorial.steps().forEach(s -> steps.add(s.item()));
                    }
                    chapter.quests().stream().filter(q -> q.kind().targetsItem())
                            .forEach(q -> check(failures, steps.contains(q.target().id()), "create item quest " + q.id() + " is not a tutorial step"));
                    chapter.quest(Quest.idFor("create", com.mctutor.quest.QuestKind.OBTAIN_ITEM, "create:copper_valve_handle"))
                            .ifPresent(valve -> check(failures, ancestors(chapter, valve.id())
                                    .contains(provider.get("create:mechanical_press")), "copper valve handle does not come after the mechanical press: "
                                    + valve.prerequisites()));
                }
                check(failures, isolated * 10 <= chapter.quests().size(), chapter.modId() + " has " + isolated
                        + " of " + chapter.quests().size() + " quests with no prerequisite and no follower");
                check(failures, guided * 2 >= chapter.quests().size(), chapter.modId() + " has only " + guided
                        + " of " + chapter.quests().size() + " quests with a guide passage");
                for (Quest q : chapter.quests())
                {
                    List<Quest> next = dependents.getOrDefault(q.id(), List.of());
                    if (!next.isEmpty())
                    {
                        String line = q.description().lines().filter(l -> l.startsWith("Next:")).findFirst().orElse("");
                        check(failures, next.stream().anyMatch(n -> line.contains(n.title())),
                                q.id() + " unlocks " + next.get(0).title() + " but its Next line is \"" + line + "\"");
                    }
                }
            }
        }
        LOGGER.info(report.toString());
        helper.assertTrue(failures.isEmpty(), failures.size() + " problems: " + String.join("; ", failures.stream().limit(12).toList()));
        helper.succeed();
    }

    /** Every step of every loaded tutorial names a registered item. */
    @GameTest(template = KnowledgeGameTests.FLOOR, batch = "quests")
    public static void tutorialStepsAreRegisteredItems(GameTestHelper helper)
    {
        graph(helper);
        Set<String> items = new java.util.HashSet<>();
        inputs.items().forEach(i -> items.add(i.id()));
        List<String> unknown = new ArrayList<>();
        Map<String, com.mctutor.knowledge.guide.Tutorial> tutorials = com.mctutor.knowledge.guide.ModGuides.library().tutorials();
        for (com.mctutor.knowledge.guide.Tutorial tutorial : tutorials.values())
        {
            if (inputs.mods().stream().anyMatch(m -> m.id().equals(tutorial.modId())))
            {
                tutorial.steps().stream().filter(s -> !items.contains(s.item())).forEach(s -> unknown.add(s.item()));
            }
        }
        LOGGER.info("Tutorials: {}", tutorials.values().stream().map(t -> t.modId() + " " + t.stages().size() + " stages, "
                + t.steps().size() + " steps").toList());
        helper.assertTrue(tutorials.containsKey("create") && tutorials.containsKey("farmersdelight"), "missing tutorials: " + tutorials.keySet());
        helper.assertTrue(unknown.isEmpty(), "tutorial steps that are not items: " + unknown);
        helper.succeed();
    }

    /** Every quest {@code id} needs, directly or through other prerequisites. */
    private static Set<String> ancestors(Chapter chapter, String id)
    {
        Set<String> out = new java.util.HashSet<>();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>(List.of(id));
        while (!todo.isEmpty())
        {
            chapter.quest(todo.pop()).ifPresent(q -> q.prerequisites().stream().filter(out::add).forEach(todo::push));
        }
        return out;
    }

    private static void check(List<String> failures, boolean ok, String problem)
    {
        if (!ok)
        {
            failures.add(problem);
        }
    }
}
