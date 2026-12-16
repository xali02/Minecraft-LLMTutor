package com.mctutor.client.book;

import com.mctutor.quest.Chapter;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestRole;
import com.mctutor.quest.QuestStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where "Continue" goes, and what the pinned objective shows: the first available core quest of
 * the current chapter, lesson by lesson in path order; else the first of the other chapters in
 * sidebar order; else, the same way, the first available side or reference quest. Empty when
 * nothing is available.
 */
public final class ContinueRule
{
    /** A quest to open: its chapter, lesson index and id. */
    public record Target(String chapterId, int lesson, String questId)
    {
    }

    private ContinueRule()
    {
    }

    public static Optional<Target> next(QuestGraph graph, QuestProgress progress, String currentChapter)
    {
        List<Chapter> order = new ArrayList<>();
        graph.chapter(currentChapter == null ? "" : currentChapter).ifPresent(order::add);
        for (Chapter chapter : BookIndex.chapters(graph))
        {
            if (!chapter.modId().equals(currentChapter))
            {
                order.add(chapter);
            }
        }
        for (boolean coreOnly : new boolean[]{true, false})
        {
            for (Chapter chapter : order)
            {
                List<Chapter.Section> lessons = BookIndex.lessons(chapter);
                for (int i = 0; i < lessons.size(); i++)
                {
                    for (Quest quest : LessonPath.order(BookIndex.quests(chapter, lessons.get(i))))
                    {
                        if (coreOnly && quest.role() != QuestRole.CORE)
                        {
                            continue;
                        }
                        if (progress.status(quest, graph) == QuestStatus.AVAILABLE)
                        {
                            return Optional.of(new Target(chapter.modId(), i, quest.id()));
                        }
                    }
                }
            }
        }
        return Optional.empty();
    }
}
