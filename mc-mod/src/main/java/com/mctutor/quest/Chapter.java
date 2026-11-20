package com.mctutor.quest;

import java.util.List;
import java.util.Optional;

/**
 * One content mod's milestones.
 *
 * @param icon     item id drawn for the mod on the pack map
 * @param position saved pack-map position; kept across rebuilds so the map does not move
 * @param author   {@link #SKELETON} for the offline result, {@link #LLM} once the writing pass ran
 */
public record Chapter(String modId, String title, String summary, String icon, GridPos position, List<Quest> quests,
                      String author)
{
    public static final String SKELETON = "skeleton";
    public static final String LLM = "llm";

    public Chapter
    {
        if (modId == null || modId.isBlank())
        {
            throw new IllegalArgumentException("modId must not be blank");
        }
        title = title == null || title.isBlank() ? modId : title;
        summary = summary == null ? "" : summary;
        icon = icon == null || icon.isBlank() ? "minecraft:book" : icon;
        position = position == null ? new GridPos(0, 0) : position;
        quests = quests == null ? List.of() : List.copyOf(quests);
        author = author == null || author.isBlank() ? SKELETON : author;
    }

    public Optional<Quest> quest(String id)
    {
        return quests.stream().filter(q -> q.id().equals(id)).findFirst();
    }

    public Chapter withPosition(GridPos newPosition)
    {
        return new Chapter(modId, title, summary, icon, newPosition, quests, author);
    }

    public Chapter withContent(String newTitle, String newSummary, List<Quest> newQuests, String newAuthor)
    {
        return new Chapter(modId, newTitle, newSummary, icon, position, newQuests, newAuthor);
    }
}
