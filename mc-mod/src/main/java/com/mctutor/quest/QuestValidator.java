package com.mctutor.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Checks that every id a quest names exists in the running game: the target (item, dimension,
 * advancement, block or entity, by kind), the icon, and the prerequisites (quests of the same
 * chapter). Used on the LLM's output, which can invent ids, and by the GameTests on the skeleton.
 */
public final class QuestValidator
{
    /** What exists in the game. */
    public interface Registry
    {
        boolean item(String id);

        boolean dimension(String id);

        boolean advancement(String id);

        boolean block(String id);

        boolean entity(String id);
    }

    /** A registry over fixed id sets, for tests and for snapshots taken on the main thread. */
    public record Snapshot(Set<String> items, Set<String> dimensions, Set<String> advancements, Set<String> blocks,
                           Set<String> entities) implements Registry
    {
        public Snapshot
        {
            items = Set.copyOf(items);
            dimensions = Set.copyOf(dimensions);
            advancements = Set.copyOf(advancements);
            blocks = Set.copyOf(blocks);
            entities = Set.copyOf(entities);
        }

        public static Snapshot of(PackInputs inputs, Set<String> blocks, Set<String> entities)
        {
            return new Snapshot(new java.util.HashSet<>(inputs.items().stream().map(PackInputs.ItemInfo::id).toList()),
                    Set.copyOf(inputs.dimensions()),
                    new java.util.HashSet<>(inputs.advancements().stream().map(PackInputs.AdvancementInfo::id).toList()),
                    blocks, entities);
        }

        @Override
        public boolean item(String id)
        {
            return items.contains(id);
        }

        @Override
        public boolean dimension(String id)
        {
            return dimensions.contains(id);
        }

        @Override
        public boolean advancement(String id)
        {
            return advancements.contains(id);
        }

        @Override
        public boolean block(String id)
        {
            return blocks.contains(id);
        }

        @Override
        public boolean entity(String id)
        {
            return entities.contains(id);
        }
    }

    private QuestValidator()
    {
    }

    /** Problems with one quest, empty when it is valid. */
    public static List<String> problems(Quest quest, Set<String> chapterQuestIds, Registry registry)
    {
        List<String> out = new ArrayList<>();
        String target = quest.target().id();
        boolean known = switch (quest.kind())
        {
            case OBTAIN_ITEM, CRAFT_ITEM -> registry.item(target);
            case VISIT_DIMENSION -> registry.dimension(target);
            case ADVANCEMENT -> registry.advancement(target);
            case USE_BLOCK -> registry.block(target);
            case KILL_ENTITY -> registry.entity(target);
            case READ -> true;
        };
        if (!known)
        {
            out.add(quest.id() + ": unknown " + quest.kind().name().toLowerCase(java.util.Locale.ROOT) + " target " + target);
        }
        if (!registry.item(quest.icon()))
        {
            out.add(quest.id() + ": unknown icon item " + quest.icon());
        }
        for (String prerequisite : quest.prerequisites())
        {
            if (!chapterQuestIds.contains(prerequisite))
            {
                out.add(quest.id() + ": unknown prerequisite " + prerequisite);
            }
        }
        return out;
    }

    /** Problems with every quest of every chapter. */
    public static List<String> problems(QuestGraph graph, Registry registry)
    {
        List<String> out = new ArrayList<>();
        for (Chapter chapter : graph.chapters())
        {
            Set<String> ids = new java.util.HashSet<>(chapter.quests().stream().map(Quest::id).toList());
            if (!registry.item(chapter.icon()))
            {
                out.add(chapter.modId() + ": unknown chapter icon " + chapter.icon());
            }
            for (Quest quest : chapter.quests())
            {
                out.addAll(problems(quest, ids, registry));
            }
        }
        return out;
    }
}
