package com.mctutor.quest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestJsonTest
{
    static QuestGraph sample()
    {
        Quest alloy = new Quest(Quest.idFor("create", QuestKind.OBTAIN_ITEM, "create:andesite_alloy"), "Andesite alloy",
                "Mix andesite with iron nuggets.", "create:andesite_alloy", QuestKind.OBTAIN_ITEM,
                new QuestTarget("create:andesite_alloy", 4), List.of(), List.of("recipe:create:crafting/andesite_alloy"));
        Quest shaft = new Quest(Quest.idFor("create", QuestKind.CRAFT_ITEM, "create:shaft"), "Shaft", "", "create:shaft",
                QuestKind.CRAFT_ITEM, QuestTarget.of("create:shaft"), List.of(alloy.id()), List.of());
        Chapter create = new Chapter("create", "Create", "Rotational power.", "create:cogwheel", new GridPos(2, -1),
                List.of(alloy, shaft), Chapter.LLM);
        Chapter nether = new Chapter("botania", "Botania", "", null, null,
                List.of(new Quest("botania:visit_dimension/minecraft:the_nether", null, null, null,
                        QuestKind.VISIT_DIMENSION, QuestTarget.of("minecraft:the_nether"), null, null)), null);
        return new QuestGraph("abc123", "2026-11-20T00:00:00Z", Map.of("create", "6.0.8", "botania", "456"),
                List.of(create, nether), List.of(new ModEdge("botania", "create", ModEdge.Kind.SHARES_MATERIALS, 0.5,
                "both use #forge:ingots/iron")));
    }

    @Test
    void sectionIntroRoundTripsAndOldFilesReadWithoutOne()
    {
        QuestGraph graph = sample();
        Chapter create = graph.chapters().get(0);
        // A chapter keeps sections only when it has at least two.
        Chapter withIntro = create.withSections(List.of(
                new Chapter.Section("Basics", List.of(create.quests().get(0).id()), "Andesite alloy is the base of every early machine."),
                new Chapter.Section("Shafts", List.of(create.quests().get(1).id()))));
        QuestGraph changed = new QuestGraph(graph.fingerprint(), graph.generatedAt(), graph.mods(),
                List.of(withIntro, graph.chapters().get(1)), graph.modEdges());
        QuestGraph read = QuestJson.graphFromJson(QuestJson.toJson(changed));
        assertEquals("Andesite alloy is the base of every early machine.", read.chapters().get(0).sections().get(0).intro());
        String old = QuestJson.toJson(changed).replace("\"intro\": \"Andesite alloy is the base of every early machine.\"", "\"x\": 1");
        assertEquals("", QuestJson.graphFromJson(old).chapters().get(0).sections().get(0).intro());
    }

    @Test
    void graphRoundTripsThroughJsonAndStore(@TempDir Path dir) throws IOException
    {
        QuestGraph graph = sample();
        assertEquals(graph, QuestJson.graphFromJson(QuestJson.toJson(graph)));

        QuestStore store = new QuestStore(dir);
        store.save(graph);
        assertTrue(store.fileFor("abc123").toFile().isFile());
        assertEquals(graph, store.load("abc123").orElseThrow());
        assertEquals(graph, store.latest().orElseThrow());
        assertTrue(store.load("missing").isEmpty());
    }

    @Test
    void missingFieldsGetDefaults()
    {
        QuestGraph graph = QuestJson.graphFromJson("""
                {"fingerprint":"f","chapters":[{"modId":"x","quests":[{"id":"x:read/","kind":"READ"}]}]}""");
        Chapter chapter = graph.chapter("x").orElseThrow();
        assertEquals(Chapter.SKELETON, chapter.author());
        assertEquals(new GridPos(0, 0), chapter.position());
        Quest quest = chapter.quests().get(0);
        assertEquals(List.of(), quest.prerequisites());
        assertEquals(1, quest.target().count());
        assertEquals("minecraft:book", quest.icon());
        assertEquals(List.of(), graph.modEdges());
    }

    @Test
    void progressIsPerWorldAndPlayerAndSurvivesARebuild(@TempDir Path dir) throws IOException
    {
        QuestGraph graph = sample();
        ProgressStore store = new ProgressStore(dir);
        QuestProgress progress = store.load("New World", "uuid-1");
        String alloy = graph.chapters().get(0).quests().get(0).id();
        String shaft = graph.chapters().get(0).quests().get(1).id();
        assertEquals(QuestStatus.LOCKED, progress.status(graph.quest(shaft).orElseThrow()));
        assertTrue(progress.complete(alloy, 10));
        assertFalse(progress.complete(alloy, 20));
        assertEquals(QuestStatus.AVAILABLE, progress.status(graph.quest(shaft).orElseThrow()));
        progress.complete("gone:obtain_item/gone:thing", 30);
        store.save("New World", "uuid-1", progress);

        assertTrue(store.load("New World", "uuid-2").completed().isEmpty());
        assertTrue(store.load("Other World", "uuid-1").completed().isEmpty());

        // A rebuilt graph without the "gone" mod keeps the alloy progress; the gone id is still on file.
        QuestProgress reloaded = store.load("New World", "uuid-1");
        assertEquals(Map.of(alloy, 10L, "gone:obtain_item/gone:thing", 30L), reloaded.completed());
        assertEquals(1, reloaded.doneIn(graph));
        assertEquals(0.5, reloaded.fractionDone(graph.chapter("create").orElseThrow()));
    }
}
