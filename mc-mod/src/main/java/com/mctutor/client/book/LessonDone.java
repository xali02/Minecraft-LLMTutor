package com.mctutor.client.book;

import com.mctutor.quest.Chapter;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** The lessons a batch of completed quests finished: every quest of the lesson is now done. */
public final class LessonDone
{
    /** A finished lesson: its chapter, its index in {@link BookIndex#lessons} and its name. */
    public record Lesson(String chapterId, int index, String name)
    {
    }

    private LessonDone()
    {
    }

    /**
     * Lessons holding one of {@code done} whose quests are all done in {@code progress} (which
     * already counts {@code done}), in sidebar order.
     */
    public static List<Lesson> finishedBy(QuestGraph graph, QuestProgress progress, List<Quest> done)
    {
        Set<String> ids = done.stream().map(Quest::id).collect(Collectors.toSet());
        List<Lesson> out = new ArrayList<>();
        if (ids.isEmpty())
        {
            return out;
        }
        for (Chapter chapter : BookIndex.chapters(graph))
        {
            List<Chapter.Section> lessons = BookIndex.lessons(chapter);
            for (int i = 0; i < lessons.size(); i++)
            {
                List<Quest> quests = BookIndex.quests(chapter, lessons.get(i));
                if (!quests.isEmpty() && quests.stream().anyMatch(q -> ids.contains(q.id()))
                        && quests.stream().allMatch(q -> progress.isDone(q.id())))
                {
                    out.add(new Lesson(chapter.modId(), i, lessons.get(i).name()));
                }
            }
        }
        return out;
    }
}
