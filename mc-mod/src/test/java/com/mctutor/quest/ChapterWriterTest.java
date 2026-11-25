package com.mctutor.quest;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChapterWriterTest
{
    private static String quest(String target, String... prerequisites)
    {
        return "{\"kind\":\"OBTAIN_ITEM\",\"target\":\"" + target + "\",\"title\":\"T " + target
                + "\",\"description\":\"Line one.\\nLine two.\",\"prerequisites\":["
                + String.join(",", java.util.Arrays.stream(prerequisites).map(p -> "\"" + p + "\"").toList())
                + "],\"sources\":[\"guide:gears\"]}";
    }

    private static String answer(List<String> quests)
    {
        return "```json\n{\"title\":\"Gears\",\"summary\":\"Make things turn.\",\"quests\":[" + String.join(",", quests) + "]}\n```";
    }

    private record Setup(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, QuestValidator.Registry registry)
    {
    }

    private static Setup setup()
    {
        PackInputs pack = TestPacks.pack(false);
        SkeletonBuilder builder = new SkeletonBuilder(pack);
        return new Setup(builder.chapter("gears"), builder.candidates("gears"),
                QuestValidator.Snapshot.of(pack, Set.of("gears:press"), Set.of("gears:iron_golem_king")));
    }

    /** Every skeleton quest of the section, in order, as an answer would give them back. */
    private static List<String> echo(Chapter skeleton)
    {
        List<String> out = new ArrayList<>();
        for (Quest q : skeleton.quests())
        {
            if (q.kind().targetsItem())
            {
                out.add(quest(q.target().id()));
            }
            else
            {
                out.add("{\"kind\":\"" + q.kind() + "\",\"target\":\"" + q.target().id() + "\",\"title\":\"T\",\"description\":\"D\"}");
            }
        }
        return out;
    }

    @Test
    void validAnswerIsAcceptedWithReducedPrerequisites()
    {
        Setup s = setup();
        List<String> quests = new ArrayList<>(echo(s.skeleton()));
        quests.removeIf(q -> q.contains("gears:cog"));
        quests.add(quest("gears:cog", "gears:shaft", "gears:alloy"));
        quests.removeIf(q -> q.contains("\"gears:shaft\",\"title\""));
        quests.add(quest("gears:shaft", "gears:alloy"));
        ChapterWriter.Result result = ChapterWriter.write(s.skeleton(), s.candidates(), ChapterWriter.Knowledge.NONE,
                s.registry(), (system, turns) -> answer(quests));
        assertTrue(result.accepted(), result.problems().toString());
        assertEquals(0, result.rounds());
        assertEquals(Chapter.LLM, result.chapter().author());
        assertEquals("Make things turn.", result.chapter().summary());
        Quest cog = result.chapter().quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:cog")).orElseThrow();
        assertEquals(List.of(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:shaft")), cog.prerequisites());
        assertEquals(s.skeleton().position(), result.chapter().position());
    }

    @Test
    void unknownIdsAreDroppedAndReportedForCorrection()
    {
        Setup s = setup();
        List<String> bad = new ArrayList<>(echo(s.skeleton()));
        bad.add(quest("gears:unobtainium"));
        List<String> good = echo(s.skeleton());
        List<List<String>> seenTurns = new ArrayList<>();
        ChapterWriter.Result result = ChapterWriter.write(s.skeleton(), s.candidates(), ChapterWriter.Knowledge.NONE,
                s.registry(), (system, turns) ->
                {
                    seenTurns.add(List.copyOf(turns));
                    return answer(seenTurns.size() == 1 ? bad : good);
                });
        assertTrue(result.accepted());
        assertEquals(1, result.rounds());
        assertTrue(seenTurns.get(1).get(2).contains("gears:unobtainium"), seenTurns.get(1).get(2));
        assertTrue(result.chapter().quests().stream().noneMatch(q -> q.target().id().equals("gears:unobtainium")));
        assertEquals(s.skeleton().quests().size(), result.chapter().quests().size());
    }

    @Test
    void fallsBackToTheSkeletonAfterTwoCorrectionRounds()
    {
        Setup s = setup();
        int[] calls = {0};
        ChapterWriter.Result result = ChapterWriter.write(s.skeleton(), s.candidates(), ChapterWriter.Knowledge.NONE,
                s.registry(), (system, turns) ->
                {
                    calls[0]++;
                    return answer(List.of(quest("gears:alloy"), quest("gears:nothing")));
                });
        assertFalse(result.accepted());
        assertEquals(1 + ChapterWriter.CORRECTION_ROUNDS, calls[0]);
        assertEquals(s.skeleton(), result.chapter());

        ChapterWriter.Result broken = ChapterWriter.write(s.skeleton(), s.candidates(), ChapterWriter.Knowledge.NONE,
                s.registry(), (system, turns) -> "not json");
        assertFalse(broken.accepted());
        assertEquals(s.skeleton(), broken.chapter());

        ChapterWriter.Result offline = ChapterWriter.write(s.skeleton(), s.candidates(), ChapterWriter.Knowledge.NONE,
                s.registry(), (system, turns) ->
                {
                    throw new java.io.IOException("no network");
                });
        assertFalse(offline.accepted());
        assertEquals(s.skeleton(), offline.chapter());
    }

    @Test
    void bigChaptersAreWrittenOneSectionPerCallAndAFailedSectionKeepsItsSkeleton()
    {
        PackInputs pack = SkeletonBuilderTest.bigMod();
        SkeletonBuilder builder = new SkeletonBuilder(pack);
        Chapter skeleton = builder.chapter("big");
        QuestValidator.Snapshot registry = QuestValidator.Snapshot.of(pack, Set.of(), Set.of());
        List<String> sectionsSeen = new ArrayList<>();
        ChapterWriter.Result result = ChapterWriter.write(skeleton, builder.candidates("big"), ChapterWriter.Knowledge.NONE,
                registry, (system, turns) ->
                {
                    String prompt = turns.get(0);
                    String name = prompt.lines().filter(l -> l.startsWith("Section: ")).findFirst().orElseThrow();
                    if (turns.size() == 1)
                    {
                        sectionsSeen.add(name);
                    }
                    if (sectionsSeen.size() == 1)
                    {
                        return "nonsense";
                    }
                    List<String> quests = new ArrayList<>();
                    prompt.lines().filter(l -> l.startsWith("- ") && !prompt.substring(0, prompt.indexOf(l)).contains("Other candidates"))
                            .forEach(l ->
                            {
                                String[] parts = l.substring(2).split(" ");
                                quests.add("{\"kind\":\"" + parts[0] + "\",\"target\":\"" + parts[1]
                                        + "\",\"title\":\"Written\",\"description\":\"From the guide.\"}");
                            });
                    return answer(quests);
                });
        assertEquals(skeleton.views().size(), sectionsSeen.size(), "one call (plus corrections) per section");
        assertTrue(result.accepted());
        Chapter.Section first = result.chapter().views().get(0);
        assertTrue(first.quests().stream().allMatch(id -> !result.chapter().quest(id).orElseThrow().title().equals("Written")),
                "the failed first section keeps its skeleton text");
        assertTrue(result.chapter().quests().stream().anyMatch(q -> q.title().equals("Written")));
        assertEquals(skeleton.quests().size(), result.chapter().quests().size());
        assertEquals(skeleton.views().size(), result.chapter().views().size());
    }

    @Test
    void promptCarriesQuestsFactsGuidesAndOrder()
    {
        Setup s = setup();
        ChapterWriter.Knowledge knowledge = new ChapterWriter.Knowledge()
        {
            @Override
            public List<String> guides(String sectionName, List<Quest> quests)
            {
                return List.of("[guide gears: Basics] Turn the crank.");
            }

            @Override
            public String facts(String targetId)
            {
                return targetId.equals("gears:alloy") ? "ingredient in 4 recipes" : "";
            }

            @Override
            public String station(String targetId)
            {
                return targetId.equals("gears:alloy") ? "Press (gears:press)" : "";
            }
        };
        Chapter.Section section = s.skeleton().views().get(0);
        List<Quest> quests = section.quests().stream().map(id -> s.skeleton().quest(id).orElseThrow()).toList();
        String prompt = ChapterWriter.userPrompt(s.skeleton(), section, quests, s.candidates().subList(0, 1), knowledge);
        assertTrue(prompt.contains("OBTAIN_ITEM gears:alloy"), prompt);
        assertTrue(prompt.contains("facts: ingredient in 4 recipes"), prompt);
        assertTrue(prompt.contains("Turn the crank."), prompt);
        assertTrue(prompt.contains("gears:cog \"Cog\" after [gears:shaft]"), prompt);
        assertTrue(prompt.contains("keep at least"), prompt);
        // Why and what next: the shaft needs the alloy, so the alloy unlocks the shaft.
        assertTrue(prompt.contains("  unlocks: Shaft"), prompt);
        assertTrue(prompt.contains("  station: Press (gears:press)"), prompt);
        assertTrue(ChapterWriter.systemPrompt().contains("what it unlocks next"));
    }

    @Test
    void guideHowToComesFromAPassageThatNamesTheQuest()
    {
        com.mctutor.knowledge.guide.GuideSection basics = new com.mctutor.knowledge.guide.GuideSection("gears", "Gears: basics",
                "Alloy", "Everything starts with alloy. Mix iron and sticks to make the alloy. Then build shafts.",
                List.of("https://wiki.example/gears"), List.of());
        com.mctutor.knowledge.guide.GuideSection unrelated = new com.mctutor.knowledge.guide.GuideSection("gears", "Gears: trains",
                "Trains", "Trains run on tracks.", List.of(), List.of());
        GuideHowTo.Search search = (mod, query, limit) -> List.of(unrelated, basics);
        QuestGraph graph = new SkeletonBuilder(TestPacks.pack(false), search).build("fp", "t", null);
        Quest alloy = graph.quest(Quest.idFor("gears", QuestKind.OBTAIN_ITEM, "gears:alloy")).orElseThrow();
        assertTrue(alloy.description().contains("Everything starts with alloy. Mix iron and sticks to make the alloy."),
                alloy.description());
        assertTrue(alloy.sources().contains("guide:gears: Gears: basics > Alloy"), alloy.sources().toString());
        assertTrue(alloy.sources().contains("https://wiki.example/gears"), alloy.sources().toString());
        Quest plate = graph.chapter("gears").orElseThrow().quests().stream()
                .filter(q -> q.target().id().equals("gears:casing")).findFirst().orElseThrow();
        assertFalse(plate.description().contains("Trains"), "a passage that never names the quest is not used");
    }
}
