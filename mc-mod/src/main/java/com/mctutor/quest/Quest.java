package com.mctutor.quest;

import java.util.List;
import java.util.Locale;

/**
 * One milestone in a mod chapter. Ids are derived from the kind and target, so the same
 * milestone keeps its id (and the player's progress) when the graph is rebuilt.
 *
 * @param icon          item id drawn for the quest
 * @param prerequisites ids of quests in the same chapter that come first
 * @param sources       where the description comes from (guide passages, recipe ids, advancement ids)
 */
public record Quest(String id, String title, String description, String icon, QuestKind kind, QuestTarget target,
                    List<String> prerequisites, List<String> sources)
{
    public Quest
    {
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("quest id must not be blank");
        }
        title = title == null || title.isBlank() ? id : title;
        description = description == null ? "" : description;
        icon = icon == null || icon.isBlank() ? "minecraft:book" : icon;
        kind = kind == null ? QuestKind.READ : kind;
        target = target == null ? new QuestTarget("", 1) : new QuestTarget(target.id(), target.count());
        prerequisites = prerequisites == null ? List.of() : List.copyOf(prerequisites);
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    /** The stable id of the quest for {@code kind} and {@code targetId} in {@code modId}'s chapter. */
    public static String idFor(String modId, QuestKind kind, String targetId)
    {
        return modId + ":" + kind.name().toLowerCase(Locale.ROOT) + "/" + targetId;
    }

    public Quest withPrerequisites(List<String> ids)
    {
        return new Quest(id, title, description, icon, kind, target, ids, sources);
    }

    public Quest withText(String newTitle, String newDescription, List<String> newSources)
    {
        return new Quest(id, newTitle, newDescription, icon, kind, target, prerequisites, newSources);
    }
}
