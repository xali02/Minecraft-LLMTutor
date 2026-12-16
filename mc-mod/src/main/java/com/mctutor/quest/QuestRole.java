package com.mctutor.quest;

/**
 * How a quest sits in its chapter. Only a {@link #CORE} quest locks the quests after it: a
 * {@link #SIDE} branch or a {@link #REFERENCE} page can be skipped.
 */
public enum QuestRole
{
    /** On the main path of the chapter; quests that need it stay locked until it is done. */
    CORE,
    /** An optional branch; never locks another quest. */
    SIDE,
    /** Something to read; never locks another quest. */
    REFERENCE;

    public boolean locks()
    {
        return this == CORE;
    }

    /** The role a quest of {@code kind} gets when none is given. */
    public static QuestRole defaultFor(QuestKind kind)
    {
        return kind == QuestKind.READ ? REFERENCE : CORE;
    }
}
