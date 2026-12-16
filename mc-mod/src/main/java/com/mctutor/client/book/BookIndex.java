package com.mctutor.client.book;

import com.mctutor.quest.Chapter;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * How the quest book is organised, with no rendering: the sidebar groups of chapters, the lessons
 * of a chapter (its sections, or one lesson of every quest in a graph without sections), the
 * quests of a lesson, where a quest is, and how far a lesson is done.
 */
public final class BookIndex
{
    public static final String MAIN_PATH_GROUP = "Main path";
    public static final String MODS_GROUP = "Mods";

    /** A heading of the sidebar and its chapters. */
    public record Group(String name, List<Chapter> chapters)
    {
        public Group
        {
            chapters = List.copyOf(chapters);
        }
    }

    /** The chapter and lesson (index into {@link #lessons}) that hold a quest. */
    public record Location(String chapterId, int lesson)
    {
    }

    /** Done, available and total quests of a lesson. */
    public record LessonProgress(int done, int available, int total)
    {
        public boolean complete()
        {
            return total > 0 && done == total;
        }

        public double fraction()
        {
            return total == 0 ? 0 : done / (double) total;
        }

        public QuestStatus status()
        {
            return complete() ? QuestStatus.DONE : available > 0 ? QuestStatus.AVAILABLE : QuestStatus.LOCKED;
        }
    }

    private BookIndex()
    {
    }

    /**
     * The sidebar: a "Main path" group holding the {@link Chapter#MAIN_PATH_ID} chapter when the
     * graph has one, then a "Mods" group with every other chapter by title.
     */
    public static List<Group> groups(QuestGraph graph)
    {
        List<Group> out = new ArrayList<>();
        graph.chapter(Chapter.MAIN_PATH_ID).ifPresent(c -> out.add(new Group(MAIN_PATH_GROUP, List.of(c))));
        List<Chapter> mods = graph.chapters().stream().filter(c -> !c.modId().equals(Chapter.MAIN_PATH_ID))
                .sorted(Comparator.comparing((Chapter c) -> c.title().toLowerCase(Locale.ROOT)).thenComparing(Chapter::modId))
                .toList();
        if (!mods.isEmpty())
        {
            out.add(new Group(MODS_GROUP, mods));
        }
        return out;
    }

    /** Every chapter in sidebar order. */
    public static List<Chapter> chapters(QuestGraph graph)
    {
        return groups(graph).stream().flatMap(g -> g.chapters().stream()).toList();
    }

    /** The lessons of a chapter: its sections, or one lesson of every quest when it has none. */
    public static List<Chapter.Section> lessons(Chapter chapter)
    {
        return chapter.views();
    }

    /** The lesson at {@code index}, clamped into range. */
    public static Chapter.Section lesson(Chapter chapter, int index)
    {
        List<Chapter.Section> lessons = lessons(chapter);
        return lessons.get(Math.max(0, Math.min(index, lessons.size() - 1)));
    }

    /** The quests of a lesson in the lesson's order. */
    public static List<Quest> quests(Chapter chapter, Chapter.Section lesson)
    {
        Map<String, Quest> byId = new HashMap<>();
        chapter.quests().forEach(q -> byId.put(q.id(), q));
        List<Quest> out = new ArrayList<>();
        for (String id : lesson.quests())
        {
            Quest quest = byId.get(id);
            if (quest != null)
            {
                out.add(quest);
            }
        }
        return out;
    }

    /** The chapter and lesson holding {@code questId}. */
    public static Optional<Location> locate(QuestGraph graph, String questId)
    {
        if (questId == null || questId.isBlank())
        {
            return Optional.empty();
        }
        for (Chapter chapter : graph.chapters())
        {
            if (chapter.quest(questId).isEmpty())
            {
                continue;
            }
            List<Chapter.Section> lessons = lessons(chapter);
            for (int i = 0; i < lessons.size(); i++)
            {
                if (lessons.get(i).quests().contains(questId))
                {
                    return Optional.of(new Location(chapter.modId(), i));
                }
            }
            return Optional.of(new Location(chapter.modId(), 0));
        }
        return Optional.empty();
    }

    /** The index of the lesson named {@code name}, or -1. */
    public static int lessonNamed(Chapter chapter, String name)
    {
        List<Chapter.Section> lessons = lessons(chapter);
        for (int i = 0; i < lessons.size(); i++)
        {
            if (lessons.get(i).name().equals(name))
            {
                return i;
            }
        }
        return -1;
    }

    public static LessonProgress progress(List<Quest> quests, QuestProgress progress, QuestGraph graph)
    {
        int done = 0;
        int available = 0;
        for (Quest quest : quests)
        {
            QuestStatus status = progress.status(quest, graph);
            if (status == QuestStatus.DONE)
            {
                done++;
            }
            else if (status == QuestStatus.AVAILABLE)
            {
                available++;
            }
        }
        return new LessonProgress(done, available, quests.size());
    }
}
