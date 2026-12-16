package com.mctutor.quest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Which quests one player finished in one world, by quest id, and which sub-tasks of checklist
 * quests, by quest and task id. Kept apart from the graph, so a rebuilt graph keeps every
 * completed quest whose id still exists; ids that disappear stay in the file and count again if
 * their mod comes back. Thread-safe.
 */
public final class QuestProgress
{
    private final Map<String, Long> completed = new LinkedHashMap<>();
    private final Map<String, Map<String, Long>> tasks = new LinkedHashMap<>();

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
        tasks.remove(questId);
        return completed.remove(questId) != null;
    }

    public synchronized Map<String, Long> completed()
    {
        return Map.copyOf(completed);
    }

    public synchronized boolean isTaskDone(String questId, String taskId)
    {
        Map<String, Long> done = tasks.get(questId);
        return done != null && done.containsKey(taskId);
    }

    /** @return {@code true} when the sub-task was not done before */
    public synchronized boolean completeTask(String questId, String taskId, long timeMillis)
    {
        return tasks.computeIfAbsent(questId, k -> new LinkedHashMap<>()).putIfAbsent(taskId, timeMillis) == null;
    }

    /** Ids of the done sub-tasks of {@code questId}. */
    public synchronized Set<String> tasksDone(String questId)
    {
        Map<String, Long> done = tasks.get(questId);
        return done == null ? Set.of() : Set.copyOf(done.keySet());
    }

    /** Done sub-tasks by quest id, then task id, with their completion time. */
    public synchronized Map<String, Map<String, Long>> tasks()
    {
        Map<String, Map<String, Long>> out = new LinkedHashMap<>();
        tasks.forEach((quest, done) -> out.put(quest, Map.copyOf(done)));
        return out;
    }

    /** Done, available (every prerequisite done) or locked; every prerequisite locks. */
    public QuestStatus status(Quest quest)
    {
        return status(quest, (QuestGraph) null);
    }

    /**
     * Done, available or locked, where only a prerequisite whose {@link QuestRole} locks (a core
     * quest, or one {@code graph} does not hold) keeps the quest locked.
     */
    public QuestStatus status(Quest quest, QuestGraph graph)
    {
        if (isDone(quest.id()))
        {
            return QuestStatus.DONE;
        }
        for (String prerequisite : quest.prerequisites())
        {
            if (isDone(prerequisite))
            {
                continue;
            }
            boolean locks = graph == null || graph.quest(prerequisite).map(p -> p.role().locks()).orElse(true);
            if (locks)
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
