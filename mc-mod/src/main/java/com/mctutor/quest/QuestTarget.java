package com.mctutor.quest;

/**
 * What a quest asks for: an id whose meaning depends on the quest kind, and a count for
 * {@link QuestKind#OBTAIN_ITEM}. {@code id} is empty only for {@link QuestKind#READ}.
 */
public record QuestTarget(String id, int count)
{
    public QuestTarget
    {
        id = id == null ? "" : id;
        count = Math.max(1, count);
    }

    public static QuestTarget of(String id)
    {
        return new QuestTarget(id, 1);
    }
}
