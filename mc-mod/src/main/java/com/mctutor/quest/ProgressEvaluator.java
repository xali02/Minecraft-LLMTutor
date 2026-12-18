package com.mctutor.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which quests the player has just completed from what the client can see: the
 * inventory, earned advancements, the current and visited dimensions, and the crafted items,
 * used and placed blocks, item-on-block uses, opened block screens, finished builds and killed
 * creatures recorded since the last check. {@link QuestKind#READ} quests are only ever ticked off
 * by hand. A {@link QuestKind#CHECKLIST} quest is done when all its sub-tasks are, and its
 * sub-tasks can finish at different times ({@link #newTasks}).
 */
public final class ProgressEvaluator
{
    /**
     * One look at the player; the sets hold ids. {@code interactions} holds {@code <item>@<block>}
     * for an item used on a block, {@code opened} the blocks whose screen was opened, and
     * {@code built} the ids of {@link QuestKind#BUILD} quests whose pattern was found in the world.
     */
    public record Observation(Map<String, Integer> inventory, Set<String> advancements, Set<String> dimensions,
                              Set<String> crafted, Set<String> usedBlocks, Set<String> killed, Set<String> placed,
                              Set<String> interactions, Set<String> opened, Set<String> built)
    {
        public Observation
        {
            inventory = inventory == null ? Map.of() : Map.copyOf(inventory);
            advancements = advancements == null ? Set.of() : Set.copyOf(advancements);
            dimensions = dimensions == null ? Set.of() : Set.copyOf(dimensions);
            crafted = crafted == null ? Set.of() : Set.copyOf(crafted);
            usedBlocks = usedBlocks == null ? Set.of() : Set.copyOf(usedBlocks);
            killed = killed == null ? Set.of() : Set.copyOf(killed);
            placed = placed == null ? Set.of() : Set.copyOf(placed);
            interactions = interactions == null ? Set.of() : Set.copyOf(interactions);
            opened = opened == null ? Set.of() : Set.copyOf(opened);
            built = built == null ? Set.of() : Set.copyOf(built);
        }

        public Observation(Map<String, Integer> inventory, Set<String> advancements, Set<String> dimensions,
                           Set<String> crafted, Set<String> usedBlocks, Set<String> killed)
        {
            this(inventory, advancements, dimensions, crafted, usedBlocks, killed, null, null, null, null);
        }
    }

    /** A sub-task of a checklist quest that {@link #newTasks} found done. */
    public record TaskDone(String questId, String taskId)
    {
    }

    private ProgressEvaluator()
    {
    }

    /** {@code true} when {@code seen} satisfies a single check of {@code kind} on {@code target}. */
    static boolean check(String questId, QuestKind kind, QuestTarget target, Observation seen)
    {
        String id = target.id();
        return switch (kind)
        {
            case OBTAIN_ITEM -> seen.inventory().getOrDefault(id, 0) >= target.count();
            case CRAFT_ITEM -> seen.crafted().contains(id);
            case VISIT_DIMENSION -> seen.dimensions().contains(id);
            case ADVANCEMENT -> seen.advancements().contains(id);
            case USE_BLOCK -> seen.usedBlocks().contains(id);
            case KILL_ENTITY -> seen.killed().contains(id);
            case PLACE_BLOCK -> seen.placed().contains(id);
            case BUILD -> questId != null && seen.built().contains(questId);
            case INTERACT -> target.with().isEmpty() ? seen.opened().contains(id) : seen.interactions().contains(target.key());
            case READ, CHECKLIST, COMPLETE_QUEST -> false;
        };
    }

    /** {@code true} when {@code seen} completes the quest; a checklist counts the sub-tasks in {@code doneTasks} as done. */
    public static boolean satisfied(Quest quest, Observation seen, Set<String> doneTasks)
    {
        if (quest.kind() == QuestKind.CHECKLIST)
        {
            if (quest.tasks().isEmpty())
            {
                return false;
            }
            for (SubTask task : quest.tasks())
            {
                if (!doneTasks.contains(task.id()) && !check(null, task.kind(), task.target(), seen))
                {
                    return false;
                }
            }
            return true;
        }
        return check(quest.id(), quest.kind(), quest.target(), seen);
    }

    public static boolean satisfied(Quest quest, Observation seen)
    {
        return satisfied(quest, seen, Set.of());
    }

    /** Sub-tasks of checklist quests not yet done in {@code progress} that {@code seen} satisfies. */
    public static List<TaskDone> newTasks(QuestGraph graph, QuestProgress progress, Observation seen)
    {
        List<TaskDone> out = new ArrayList<>();
        for (Chapter chapter : graph.chapters())
        {
            for (Quest quest : chapter.quests())
            {
                if (quest.kind() != QuestKind.CHECKLIST || progress.isDone(quest.id()))
                {
                    continue;
                }
                for (SubTask task : quest.tasks())
                {
                    if (!progress.isTaskDone(quest.id(), task.id()) && check(null, task.kind(), task.target(), seen))
                    {
                        out.add(new TaskDone(quest.id(), task.id()));
                    }
                }
            }
        }
        return out;
    }

    /**
     * Quests of {@code graph} not yet done in {@code progress} that {@code seen} satisfies, then the
     * {@link QuestKind#COMPLETE_QUEST} quests whose quest is done already or in this list.
     */
    public static List<Quest> newlyDone(QuestGraph graph, QuestProgress progress, Observation seen)
    {
        List<Quest> out = new ArrayList<>();
        List<Quest> pointers = new ArrayList<>();
        for (Chapter chapter : graph.chapters())
        {
            for (Quest quest : chapter.quests())
            {
                if (progress.isDone(quest.id()))
                {
                    continue;
                }
                if (quest.kind() == QuestKind.COMPLETE_QUEST)
                {
                    pointers.add(quest);
                }
                else if (satisfied(quest, seen, progress.tasksDone(quest.id())))
                {
                    out.add(quest);
                }
            }
        }
        Set<String> now = new java.util.HashSet<>(out.stream().map(Quest::id).toList());
        for (Quest quest : pointers)
        {
            String source = quest.target().id();
            if (progress.isDone(source) || now.contains(source))
            {
                out.add(quest);
            }
        }
        return out;
    }

    /** Quests that became available because {@code done} were completed. */
    public static List<Quest> unlockedBy(QuestGraph graph, QuestProgress progress, List<Quest> done)
    {
        Set<String> ids = new java.util.HashSet<>(done.stream().map(Quest::id).toList());
        List<Quest> out = new ArrayList<>();
        for (Chapter chapter : graph.chapters())
        {
            for (Quest quest : chapter.quests())
            {
                if (quest.prerequisites().stream().anyMatch(ids::contains)
                        && progress.status(quest, graph) == QuestStatus.AVAILABLE)
                {
                    out.add(quest);
                }
            }
        }
        return out;
    }
}
