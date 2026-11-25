package com.mctutor.quest;

import com.mctutor.knowledge.guide.GuideSection;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TutorialTextTest
{
    private static final GuideHowTo.Search GUIDE = (modId, query, limit) -> modId.equals("gears") ? List.of(
            new GuideSection("gears", "basics", "Shafts", "Gears turns machines with rotation. A shaft carries rotation in a"
                    + " straight line. Put cogs on it to branch off.", List.of("https://example.org/gears"), List.of()))
            : List.of();

    private static Quest quest(List<Quest> quests, String item)
    {
        return quests.stream().filter(q -> q.target().id().equals(item)).findFirst().orElseThrow();
    }

    @Test
    void itemQuestsSayHowToMakeThemAndWhatTheyUnlock()
    {
        SkeletonBuilder builder = new SkeletonBuilder(TestPacks.pack(false), GUIDE);
        List<Quest> quests = builder.chapter("gears").quests();
        String alloy = quest(quests, "gears:alloy").description();
        assertTrue(alloy.contains("How: Craft Alloy from Iron Ingot and Stick."), alloy);
        assertTrue(alloy.lines().anyMatch(l -> l.startsWith("Next: this unlocks") && l.contains("Shaft")), alloy);

        String shaft = quest(quests, "gears:shaft").description();
        assertTrue(shaft.contains("Guide: A shaft carries rotation"), shaft);
        assertTrue(quest(quests, "gears:shaft").sources().stream().anyMatch(s -> s.startsWith("guide:gears")));
    }

    @Test
    void machineMadeItemsNameTheStationAndLastStepsNameTheirUses()
    {
        SkeletonBuilder builder = new SkeletonBuilder(TestPacks.pack(false), GUIDE);
        TutorialText text = new TutorialText(builder);
        assertEquals("Make Plate in a Press (Pressing) from Iron Ingot.", text.how("gears:plate"));
        Quest plate = new Quest("p", "Plate", "", null, QuestKind.OBTAIN_ITEM, QuestTarget.of("gears:plate"), null, null);
        assertEquals(null, text.next(plate, List.of(), "gears:plate"), "nothing in this pack uses the plate");
        Quest cog = new Quest("c", "Cog", "", null, QuestKind.OBTAIN_ITEM, QuestTarget.of("gears:cog"), null, null);
        assertEquals("use it to make Press.", text.next(cog, List.of(), "gears:cog"));
        assertEquals("any Copper Plates", TutorialText.tagName("forge:plates/copper"));
    }

    @Test
    void sectionsAndChapterGetIntrosFromTheGuide()
    {
        SkeletonBuilder builder = new SkeletonBuilder(TestPacks.pack(false), GUIDE);
        Chapter gears = builder.chapter("gears");
        assertTrue(gears.summary().startsWith("Gears turns machines with rotation."), gears.summary());
        List<Chapter.Section> sections = new TutorialText(builder).intros("gears",
                List.of(new Chapter.Section("Shafts", List.of()), new Chapter.Section("Other", List.of())), gears.quests());
        assertTrue(sections.get(0).intro().startsWith("Gears turns machines"), sections.toString());
        assertEquals("", sections.get(1).intro(), "a passage is used once");
    }
}
