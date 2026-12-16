package com.mctutor.quest;

import java.util.Locale;

/**
 * One task of a {@link QuestKind#CHECKLIST} quest, checked like a quest of its own kind. Its id is
 * derived from the kind and target, so progress on it survives a rebuild.
 */
public record SubTask(String id, QuestKind kind, QuestTarget target)
{
    public SubTask
    {
        kind = kind == null || kind == QuestKind.CHECKLIST ? QuestKind.READ : kind;
        target = target == null ? QuestTarget.of("") : new QuestTarget(target.id(), target.count(), target.with());
        id = id == null || id.isBlank() ? idFor(kind, target) : id;
    }

    public SubTask(QuestKind kind, QuestTarget target)
    {
        this(null, kind, target);
    }

    public static String idFor(QuestKind kind, QuestTarget target)
    {
        return kind.name().toLowerCase(Locale.ROOT) + "/" + target.key();
    }
}
