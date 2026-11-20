package com.mctutor.quest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestUpdaterTest
{
    @Test
    void changedModsCoverAddedRemovedAndUpdated()
    {
        assertEquals(Set.of("a", "b", "c"), QuestUpdater.changedMods(Map.of("a", "1", "b", "1", "d", "1"),
                Map.of("a", "2", "c", "1", "d", "1")));
    }

    @Test
    void addingOneModBuildsOnlyItsChapterAndKeepsOtherChaptersAndProgress(@TempDir Path dir) throws IOException
    {
        QuestGraph before = QuestUpdater.update(null, new SkeletonBuilder(TestPacks.pack(false)), "fp1", "t1").graph();
        // Pretend the LLM pass rewrote gears and the player moved farm on the map.
        Chapter gears = before.chapter("gears").orElseThrow();
        Chapter written = gears.withContent("Gears (written)", "Hand-written summary", gears.quests(), Chapter.LLM);
        before = before.withChapter(written);
        QuestStore store = new QuestStore(dir.resolve("quests"));
        store.save(before);

        ProgressStore progressStore = new ProgressStore(dir.resolve("progress"));
        QuestProgress progress = new QuestProgress();
        String alloy = Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:alloy");
        progress.complete(alloy, 1);
        progressStore.save("world", "player", progress);

        QuestUpdater.Update update = QuestUpdater.update(store.latest().orElseThrow(),
                new SkeletonBuilder(TestPacks.pack(true)), "fp2", "t2");
        assertFalse(update.full());
        assertEquals(Set.of("gearaddon"), update.rebuilt());
        assertEquals(Set.of(), update.removed());
        QuestGraph after = update.graph();
        assertEquals("fp2", after.fingerprint());
        assertEquals(written, after.chapter("gears").orElseThrow(), "unchanged chapters are kept as they were");
        assertEquals(before.chapter("farm").orElseThrow(), after.chapter("farm").orElseThrow());
        assertTrue(after.chapter("gearaddon").isPresent());
        assertTrue(after.modEdges().stream().anyMatch(e -> e.from().equals("gearaddon") && e.to().equals("gears")));

        store.save(after);
        QuestProgress reloaded = progressStore.load("world", "player");
        assertTrue(reloaded.isDone(alloy));
        assertEquals(1, reloaded.doneIn(after));

        // Removing the addon again drops only its chapter and its edges.
        QuestUpdater.Update back = QuestUpdater.update(after, new SkeletonBuilder(TestPacks.pack(false)), "fp1b", "t3");
        assertEquals(Set.of("gearaddon"), back.removed());
        assertEquals(Set.of(), back.rebuilt());
        assertTrue(back.graph().modEdges().stream().noneMatch(e -> e.touches("gearaddon")));
        assertEquals(written, back.graph().chapter("gears").orElseThrow());
    }

    @Test
    void rebuildModReplacesOneChapterInPlace()
    {
        SkeletonBuilder builder = new SkeletonBuilder(TestPacks.pack(true));
        QuestGraph graph = builder.build("fp", "t", null);
        Chapter farm = graph.chapter("farm").orElseThrow();
        QuestGraph edited = graph.withChapter(farm.withContent("Edited", "", List.of(farm.quests().get(0)), Chapter.LLM));
        QuestGraph rebuilt = QuestUpdater.rebuildMod(edited, builder, "farm", "t2");
        assertEquals(farm.quests(), rebuilt.chapter("farm").orElseThrow().quests());
        assertEquals(farm.position(), rebuilt.chapter("farm").orElseThrow().position());
        assertEquals(edited.chapter("gears"), rebuilt.chapter("gears"));
    }

    @Test
    void validatorFlagsUnknownIds()
    {
        PackInputs pack = TestPacks.pack(false);
        QuestValidator.Snapshot registry = QuestValidator.Snapshot.of(pack, Set.of("gears:press"), Set.of("gears:iron_golem_king"));
        QuestGraph graph = new SkeletonBuilder(pack).build("fp", "t", null);
        assertEquals(List.of(), QuestValidator.problems(graph, registry));

        Quest bad = new Quest("gears:obtain_item/gears:unobtainium", "x", "", "gears:nope", QuestKind.OBTAIN_ITEM,
                QuestTarget.of("gears:unobtainium"), List.of("gears:missing"), List.of());
        List<String> problems = QuestValidator.problems(bad, Set.of(), registry);
        assertEquals(3, problems.size(), problems.toString());
        Quest dim = new Quest("farm:visit_dimension/farm:greenhouse", "x", "", "minecraft:stick", QuestKind.VISIT_DIMENSION,
                QuestTarget.of("farm:greenhouse"), List.of(), List.of());
        assertEquals(List.of(), QuestValidator.problems(dim, Set.of(), registry));
        Quest use = new Quest("gears:use_block/gears:press", "x", "", "minecraft:stick", QuestKind.USE_BLOCK,
                QuestTarget.of("gears:pres"), List.of(), List.of());
        assertEquals(1, QuestValidator.problems(use, Set.of(), registry).size());
    }
}
