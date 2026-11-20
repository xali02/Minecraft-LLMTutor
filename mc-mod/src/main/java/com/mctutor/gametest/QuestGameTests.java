package com.mctutor.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ModEntry;
import com.mctutor.client.context.ModpackFingerprint;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.LivePackInputs;
import com.mctutor.quest.LiveRegistry;
import com.mctutor.quest.ModEdge;
import com.mctutor.quest.PackInputs;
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
            graph = new SkeletonBuilder(inputs).build(fingerprint, "gametest", null);
            StringBuilder summary = new StringBuilder("Quest graph: " + graph.chapters().size() + " chapters, "
                    + graph.questCount() + " quests, " + graph.modEdges().size() + " edges");
            for (Chapter chapter : graph.chapters())
            {
                summary.append("\n  ").append(chapter.modId()).append(" @").append(chapter.position()).append(": ")
                        .append(chapter.quests().stream().map(q -> q.target().id()).toList());
            }
            for (ModEdge edge : graph.modEdges())
            {
                summary.append("\n  edge ").append(edge.kind()).append(' ').append(edge.from()).append(" -> ")
                        .append(edge.to()).append(String.format(" %.2f ", edge.weight())).append(edge.reason());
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
        Set<String> content = new SkeletonBuilder(inputs).contentMods();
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

        QuestUpdater.Update update = QuestUpdater.update(saved, new SkeletonBuilder(inputs), built.fingerprint(), "after");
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
}
