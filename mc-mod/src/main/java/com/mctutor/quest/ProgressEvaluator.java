package com.mctutor.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which quests the player has just completed from what the client can see: the
 * inventory, earned advancements, the current and visited dimensions, and the crafted items,
 * used blocks and killed creatures recorded since the last check. {@link QuestKind#READ} quests
 * are only ever ticked off by hand.
 */
public final class ProgressEvaluator
{
    /** One look at the player; the sets hold ids. */
    public record Observation(Map<String, Integer> inventory, Set<String> advancements, Set<String> dimensions,
                              Set<String> crafted, Set<String> usedBlocks, Set<String> killed)
    {
        public Observation
        {
            inventory = inventory == null ? Map.of() : Map.copyOf(inventory);
            advancements = advancements == null ? Set.of() : Set.copyOf(advancements);
            dimensions = dimensions == null ? Set.of() : Set.copyOf(dimensions);
            crafted = crafted == null ? Set.of() : Set.copyOf(crafted);
            usedBlocks = usedBlocks == null ? Set.of() : Set.copyOf(usedBlocks);
            killed = killed == null ? Set.of() : Set.copyOf(killed);
        }
    }

    private ProgressEvaluator()
    {
    }

    public static boolean satisfied(Quest quest, Observation seen)
    {
        String target = quest.target().id();
        return switch (quest.kind())
        {
            case OBTAIN_ITEM -> seen.inventory().getOrDefault(target, 0) >= quest.target().count();
            case CRAFT_ITEM -> seen.crafted().contains(target);
            case VISIT_DIMENSION -> seen.dimensions().contains(target);
            case ADVANCEMENT -> seen.advancements().contains(target);
            case USE_BLOCK -> seen.usedBlocks().contains(target);
            case KILL_ENTITY -> seen.killed().contains(target);
            case READ -> false;
        };
    }

    /** Quests of {@code graph} not yet done in {@code progress} that {@code seen} satisfies. */
    public static List<Quest> newlyDone(QuestGraph graph, QuestProgress progress, Observation seen)
    {
        List<Quest> out = new ArrayList<>();
        for (Chapter chapter : graph.chapters())
        {
            for (Quest quest : chapter.quests())
            {
                if (!progress.isDone(quest.id()) && satisfied(quest, seen))
                {
                    out.add(quest);
                }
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
                if (quest.prerequisites().stream().anyMatch(ids::contains) && progress.status(quest) == QuestStatus.AVAILABLE)
                {
                    out.add(quest);
                }
            }
        }
        return out;
    }
}
