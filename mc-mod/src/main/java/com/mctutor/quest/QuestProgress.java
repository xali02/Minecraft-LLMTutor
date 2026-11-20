package com.mctutor.quest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which quests one player finished in one world, by quest id. Kept apart from the graph, so a
 * rebuilt graph keeps every completed quest whose id still exists; ids that disappear stay in
 * the file and count again if their mod comes back. Thread-safe.
 */
public final class QuestProgress
{
    private final Map<String, Long> completed = new LinkedHashMap<>();

    public synchronized boolean isDone(String questId)
    {
        return completed.containsKey(questId);
    }

    /** @return {@code true} when the quest was not done before */
    public synchronized boolean complete(String questId, long timeMillis)
    {
        return completed.putIfAbsent(questId, timeMillis) == null;
    }

    public synchronized boolean reset(String questId)
    {
        return completed.remove(questId) != null;
    }

    public synchronized Map<String, Long> completed()
    {
        return Map.copyOf(completed);
    }

    /** Done, available (every prerequisite done) or locked. */
    public QuestStatus status(Quest quest)
    {
        if (isDone(quest.id()))
        {
            return QuestStatus.DONE;
        }
        for (String prerequisite : quest.prerequisites())
        {
            if (!isDone(prerequisite))
            {
                return QuestStatus.LOCKED;
            }
        }
        return QuestStatus.AVAILABLE;
    }

    /** Fraction of the chapter's quests done, 0..1; 0 for an empty chapter. */
    public double fractionDone(Chapter chapter)
    {
        if (chapter.quests().isEmpty())
        {
            return 0;
        }
        long done = chapter.quests().stream().filter(q -> isDone(q.id())).count();
        return done / (double) chapter.quests().size();
    }

    /** Done quests of {@code graph}: completed ids that still exist in it. */
    public long doneIn(QuestGraph graph)
    {
        return graph.chapters().stream().flatMap(c -> c.quests().stream()).filter(q -> isDone(q.id())).count();
    }
}
