package com.mctutor.client.quest;

import com.mctutor.client.book.BookIndex;
import com.mctutor.client.book.LessonDone;
import com.mctutor.client.book.LessonPath;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.ProgressEvaluator;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;
import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * What the player sees and hears when quests complete: a toast per quest with its icon and the
 * quests it unlocked, a toast per finished lesson, one sound per batch (the lesson sound when a
 * lesson finished, else the quest chime), and the finished lessons queued for the book's summary
 * panel. Client thread only.
 */
public final class QuestFeedback
{
    /** Finished lessons kept for the summary panel while the book is closed. */
    private static final int MAX_WAITING = 4;
    private static final Deque<LessonDone.Lesson> finished = new ArrayDeque<>();

    private QuestFeedback()
    {
    }

    /** Reports quests that have just been marked done (each {@link QuestClient#complete} that returned {@code true}). */
    public static void completed(List<Quest> done)
    {
        Optional<QuestGraph> graph = QuestClient.graph();
        if (done.isEmpty() || graph.isEmpty())
        {
            return;
        }
        QuestProgress progress = QuestClient.progress();
        Minecraft mc = Minecraft.getInstance();
        for (Quest quest : done)
        {
            List<String> unlocked = ProgressEvaluator.unlockedBy(graph.get(), progress, List.of(quest)).stream()
                    .map(Quest::title).toList();
            mc.getToasts().addToast(QuestToast.completed(quest.title(), quest.icon(), unlocked));
        }
        List<LessonDone.Lesson> lessons = LessonDone.finishedBy(graph.get(), progress, done);
        for (LessonDone.Lesson lesson : lessons)
        {
            graph.get().chapter(lesson.chapterId()).ifPresent(chapter ->
                    mc.getToasts().addToast(QuestToast.lesson(lesson.name(), chapter.title(), icon(chapter, lesson.index()))));
            finished.addLast(lesson);
            while (finished.size() > MAX_WAITING)
            {
                finished.removeFirst();
            }
        }
        if (lessons.isEmpty())
        {
            QuestSounds.questDone();
        }
        else
        {
            QuestSounds.lessonDone();
        }
    }

    /** The oldest finished lesson the book has not summarised yet. */
    public static Optional<LessonDone.Lesson> nextFinished()
    {
        return Optional.ofNullable(finished.pollFirst());
    }

    /** The icon of a lesson: its milestone's, else its first quest's. */
    public static String icon(Chapter chapter, int lesson)
    {
        List<Quest> ordered = LessonPath.order(BookIndex.quests(chapter, BookIndex.lesson(chapter, lesson)));
        return LessonPath.milestone(ordered).flatMap(chapter::quest).map(Quest::icon)
                .orElse(ordered.isEmpty() ? chapter.icon() : ordered.get(0).icon());
    }

    static void clear()
    {
        finished.clear();
    }
}
