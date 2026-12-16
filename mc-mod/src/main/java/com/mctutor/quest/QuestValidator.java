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
        targetProblems(quest.id(), quest.kind(), quest.target(), registry, out);
        if (quest.kind() == QuestKind.CHECKLIST)
        {
            if (quest.tasks().isEmpty())
            {
                out.add(quest.id() + ": checklist without tasks");
            }
            for (SubTask task : quest.tasks())
            {
                targetProblems(quest.id() + "#" + task.id(), task.kind(), task.target(), registry, out);
            }
        }
        if (quest.kind() == QuestKind.BUILD && quest.pattern() != null)
        {
            if (!quest.pattern().centre().equals(quest.target().id()))
            {
                out.add(quest.id() + ": pattern centre " + quest.pattern().centre() + " is not the target");
            }
            for (String block : quest.pattern().blocks())
            {
                if (!registry.block(block))
                {
                    out.add(quest.id() + ": unknown pattern block " + block);
                }
            }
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

    /** Adds a problem when {@code target} names nothing the game has for a check of {@code kind}. */
    static void targetProblems(String owner, QuestKind kind, QuestTarget target, Registry registry, List<String> out)
    {
        String id = target.id();
        boolean known = switch (kind)
        {
            case OBTAIN_ITEM, CRAFT_ITEM -> registry.item(id);
            case VISIT_DIMENSION -> registry.dimension(id);
            case ADVANCEMENT -> registry.advancement(id);
            case USE_BLOCK, PLACE_BLOCK, BUILD, INTERACT -> registry.block(id);
            case KILL_ENTITY -> registry.entity(id);
            case READ, CHECKLIST -> true;
        };
        if (!known)
        {
            out.add(owner + ": unknown " + kind.name().toLowerCase(java.util.Locale.ROOT) + " target " + id);
        }
        if (kind == QuestKind.INTERACT && !target.with().isEmpty() && !registry.item(target.with()))
        {
            out.add(owner + ": unknown interact item " + target.with());
        }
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
