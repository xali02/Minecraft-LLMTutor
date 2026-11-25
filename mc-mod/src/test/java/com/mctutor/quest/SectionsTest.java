package com.mctutor.quest;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SectionsTest
{
    private static Quest quest(String id, String... prerequisites)
    {
        return new Quest(id, id, "", null, QuestKind.READ, null, List.of(prerequisites), List.of());
    }

    /** Fails when any quest has a prerequisite in a later section. */
    static void assertFlowsForward(List<Chapter.Section> sections, List<Quest> quests)
    {
        Map<String, Integer> sectionOf = new HashMap<>();
        for (int i = 0; i < sections.size(); i++)
        {
            for (String id : sections.get(i).quests())
            {
                sectionOf.put(id, i);
            }
        }
        for (Quest q : quests)
        {
            for (String pre : q.prerequisites())
            {
                assertTrue(sectionOf.get(pre) <= sectionOf.get(q.id()),
                        q.id() + " needs " + pre + " from a later section: " + sections);
            }
        }
    }

    @Test
    void aPrerequisiteInALaterSectionMovesIntoTheSectionThatNeedsIt()
    {
        // Sheet is pressed (Pressing), the tube is crafted from it (Crafting); the press comes first.
        List<Quest> quests = List.of(quest("press"), quest("sheet", "press"), quest("tube", "sheet"),
                quest("valve", "sheet"), quest("gear", "press"), quest("arm", "tube"));
        List<Chapter.Section> sections = List.of(
                new Chapter.Section("Crafting", List.of("tube", "valve", "arm")),
                new Chapter.Section("Pressing", List.of("sheet", "gear")),
                new Chapter.Section("Getting started", List.of("press")));
        List<Chapter.Section> out = Sections.flowForward(sections, quests);
        assertEquals("Getting started", out.get(0).name(), out.toString());
        assertFlowsForward(out, quests);
        assertEquals(6, out.stream().mapToInt(s -> s.quests().size()).sum());
    }

    @Test
    void sharedPrerequisiteIsPulledBackToTheEarliestSection()
    {
        List<Quest> quests = List.of(quest("root"), quest("a", "root"), quest("b", "a"), quest("c", "x"), quest("x", "root"),
                quest("d", "x"));
        List<Chapter.Section> sections = List.of(
                new Chapter.Section("One", List.of("root", "a", "b", "c")),
                new Chapter.Section("Two", List.of("x", "d")));
        List<Chapter.Section> out = Sections.flowForward(sections, quests);
        assertFlowsForward(out, quests);
        assertTrue(out.get(0).quests().contains("x"), out.toString());
    }
}
