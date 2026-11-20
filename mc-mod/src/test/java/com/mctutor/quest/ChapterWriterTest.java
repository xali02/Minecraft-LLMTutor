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
    private static final List<String> GEARS = List.of("gears:alloy", "gears:shaft", "gears:cog", "gears:casing",
            "gears:press", "gears:plate", "gears:red_seat", "gears:blue_seat");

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

    @Test
    void validAnswerIsAcceptedWithReducedPrerequisites()
    {
        Setup s = setup();
        List<String> quests = new ArrayList<>();
        quests.add(quest("gears:alloy"));
        quests.add(quest("gears:shaft", "gears:alloy"));
        quests.add(quest("gears:cog", "gears:shaft", "gears:alloy"));
        GEARS.subList(3, 8).forEach(t -> quests.add(quest(t, "gears:alloy")));
        ChapterWriter.Result result = ChapterWriter.write(s.skeleton(), s.candidates(), List.of(), s.registry(),
                (system, turns) -> answer(quests));
        assertTrue(result.accepted());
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
        List<String> bad = new ArrayList<>();
        GEARS.forEach(t -> bad.add(quest(t)));
        bad.add(quest("gears:unobtainium"));
        List<String> good = new ArrayList<>();
        GEARS.forEach(t -> good.add(quest(t)));
        List<List<String>> seenTurns = new ArrayList<>();
        ChapterWriter.Result result = ChapterWriter.write(s.skeleton(), s.candidates(), List.of(), s.registry(),
                (system, turns) ->
                {
                    seenTurns.add(List.copyOf(turns));
                    return answer(seenTurns.size() == 1 ? bad : good);
                });
        assertTrue(result.accepted());
        assertEquals(1, result.rounds());
        assertTrue(seenTurns.get(1).get(2).contains("gears:unobtainium"), seenTurns.get(1).get(2));
        assertTrue(result.chapter().quests().stream().noneMatch(q -> q.target().id().equals("gears:unobtainium")));
        assertEquals(8, result.chapter().quests().size());
    }

    @Test
    void fallsBackToTheSkeletonAfterTwoCorrectionRounds()
    {
        Setup s = setup();
        int[] calls = {0};
        ChapterWriter.Result result = ChapterWriter.write(s.skeleton(), s.candidates(), List.of(), s.registry(),
                (system, turns) ->
                {
                    calls[0]++;
                    return answer(List.of(quest("gears:alloy"), quest("gears:nothing")));
                });
        assertFalse(result.accepted());
        assertEquals(1 + ChapterWriter.CORRECTION_ROUNDS, calls[0]);
        assertEquals(s.skeleton(), result.chapter());

        ChapterWriter.Result broken = ChapterWriter.write(s.skeleton(), s.candidates(), List.of(), s.registry(),
                (system, turns) -> "not json");
        assertFalse(broken.accepted());
        assertEquals(s.skeleton(), broken.chapter());

        ChapterWriter.Result offline = ChapterWriter.write(s.skeleton(), s.candidates(), List.of(), s.registry(),
                (system, turns) ->
                {
                    throw new java.io.IOException("no network");
                });
        assertFalse(offline.accepted());
        assertEquals(s.skeleton(), offline.chapter());
    }

    @Test
    void promptCarriesCandidatesGuidesAndSkeletonOrder()
    {
        Setup s = setup();
        String prompt = ChapterWriter.userPrompt(s.skeleton(), s.candidates(), List.of("[guide gears: Basics] Turn the crank."));
        assertTrue(prompt.contains("OBTAIN_ITEM gears:alloy"), prompt);
        assertTrue(prompt.contains("KILL_ENTITY gears:iron_golem_king"), prompt);
        assertTrue(prompt.contains("Turn the crank."), prompt);
        assertTrue(prompt.contains("gears:cog after [gears:shaft]"), prompt);
    }
}
