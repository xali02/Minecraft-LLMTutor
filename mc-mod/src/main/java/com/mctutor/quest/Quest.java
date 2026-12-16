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
 * @param role          core path, side branch or reference page; only a core quest locks others
 * @param tasks         the sub-tasks of a {@link QuestKind#CHECKLIST} quest, empty for other kinds
 * @param pattern       the structure of a {@link QuestKind#BUILD} quest, {@code null} for other kinds
 */
public record Quest(String id, String title, String description, String icon, QuestKind kind, QuestTarget target,
                    List<String> prerequisites, List<String> sources, QuestRole role, List<SubTask> tasks,
                    BuildPattern pattern)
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
        target = target == null ? new QuestTarget("", 1, "") : new QuestTarget(target.id(), target.count(), target.with());
        prerequisites = prerequisites == null ? List.of() : List.copyOf(prerequisites);
        sources = sources == null ? List.of() : List.copyOf(sources);
        role = role == null ? QuestRole.defaultFor(kind) : role;
        tasks = tasks == null || kind != QuestKind.CHECKLIST ? List.of()
                : tasks.stream().filter(t -> t != null).map(t -> new SubTask(t.id(), t.kind(), t.target())).toList();
        if (kind == QuestKind.BUILD)
        {
            pattern = pattern == null ? new BuildPattern(target.id(), null, null)
                    : new BuildPattern(pattern.centre(), pattern.state(), pattern.neighbours());
        }
        else
        {
            pattern = null;
        }
    }

    /** A quest with the default role, no sub-tasks and no pattern. */
    public Quest(String id, String title, String description, String icon, QuestKind kind, QuestTarget target,
                 List<String> prerequisites, List<String> sources)
    {
        this(id, title, description, icon, kind, target, prerequisites, sources, null, null, null);
    }

    /** The stable id of the quest for {@code kind} and {@code targetId} in {@code modId}'s chapter. */
    public static String idFor(String modId, QuestKind kind, String targetId)
    {
        return modId + ":" + kind.name().toLowerCase(Locale.ROOT) + "/" + targetId;
    }

    /** The stable id of the quest for {@code kind} and {@code target} (its {@link QuestTarget#key()}). */
    public static String idFor(String modId, QuestKind kind, QuestTarget target)
    {
        return idFor(modId, kind, target.key());
    }

    public Quest withPrerequisites(List<String> ids)
    {
        return new Quest(id, title, description, icon, kind, target, ids, sources, role, tasks, pattern);
    }

    public Quest withText(String newTitle, String newDescription, List<String> newSources)
    {
        return new Quest(id, newTitle, newDescription, icon, kind, target, prerequisites, newSources, role, tasks, pattern);
    }

    public Quest withRole(QuestRole newRole)
    {
        return new Quest(id, title, description, icon, kind, target, prerequisites, sources, newRole, tasks, pattern);
    }
}
