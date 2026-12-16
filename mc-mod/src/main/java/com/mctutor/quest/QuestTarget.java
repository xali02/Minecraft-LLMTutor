package com.mctutor.quest;

/**
 * What a quest asks for: an id whose meaning depends on the quest kind, a count for
 * {@link QuestKind#OBTAIN_ITEM}, and for {@link QuestKind#INTERACT} the item used on the block
 * ({@code with}, empty for opening the block's screen). {@code id} is empty only for
 * {@link QuestKind#READ} and {@link QuestKind#CHECKLIST}.
 */
public record QuestTarget(String id, int count, String with)
{
    public QuestTarget
    {
        id = id == null ? "" : id;
        count = Math.max(1, count);
        with = with == null ? "" : with;
    }

    public QuestTarget(String id, int count)
    {
        this(id, count, "");
    }

    public static QuestTarget of(String id)
    {
        return new QuestTarget(id, 1, "");
    }

    /** The part of a quest id that names this target: the id, or {@code <with>@<id>} when an item is used. */
    public String key()
    {
        return with.isEmpty() ? id : with + "@" + id;
    }
}
