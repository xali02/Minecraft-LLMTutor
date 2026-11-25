package com.mctutor.quest;

/**
 * A soft link between quests of two different mods: {@code quest} is easier after {@code needs},
 * usually because {@code needs}' item is in {@code quest}'s recipe chain. Shown as a
 * recommendation; it never locks {@code quest}.
 */
public record QuestLink(String quest, String needs, String reason)
{
    public QuestLink
    {
        if (quest == null || needs == null || quest.isBlank() || needs.isBlank())
        {
            throw new IllegalArgumentException("quest link ends must not be blank");
        }
        reason = reason == null ? "" : reason;
    }

    /** The mod of a quest id ({@code <modid>:<kind>/<target>}). */
    public static String modOf(String questId)
    {
        int colon = questId.indexOf(':');
        return colon < 0 ? questId : questId.substring(0, colon);
    }
}
