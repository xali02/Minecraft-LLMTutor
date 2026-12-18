package com.mctutor.quest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * One content mod's milestones.
 *
 * @param icon     item id drawn for the mod on the pack map
 * @param position saved pack-map position; kept across rebuilds so the map does not move
 * @param author   {@link #SKELETON} for the offline result, {@link #LLM} once the writing pass ran,
 *                 {@link #MAIN_PATH_AUTHOR} for the main path
 * @param sections how the quests are grouped into views; empty means one view of every quest
 */
public record Chapter(String modId, String title, String summary, String icon, GridPos position, List<Quest> quests,
                      String author, List<Section> sections)
{
    public static final String SKELETON = "skeleton";
    public static final String LLM = "llm";
    /** The section that takes quests no other section lists. */
    public static final String MORE = "More";
    /** The reserved mod id of the main path chapter, which the quest book lists in its own group. */
    public static final String MAIN_PATH_ID = "mctutor_main_path";
    /** The author of the main path chapter, which {@link MainPath} builds from the mod chapters. */
    public static final String MAIN_PATH_AUTHOR = "main_path";

    /**
     * A named group of quests shown together.
     *
     * @param intro a few sentences on what the section is about (for a tutorial lesson, the concept it
     *              teaches); empty when none fits
     * @param goal  for a tutorial lesson, what the player can do by the end of it; empty otherwise
     */
    public record Section(String name, List<String> quests, String intro, String goal)
    {
        public Section
        {
            name = name == null || name.isBlank() ? MORE : name;
            quests = quests == null ? List.of() : List.copyOf(quests);
            intro = intro == null ? "" : intro;
            goal = goal == null ? "" : goal;
        }

        public Section(String name, List<String> quests, String intro)
        {
            this(name, quests, intro, "");
        }

        public Section(String name, List<String> quests)
        {
            this(name, quests, "", "");
        }

        public Section withIntro(String text)
        {
            return new Section(name, quests, text, goal);
        }
    }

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
        sections = normalize(sections, quests);
    }

    public Chapter(String modId, String title, String summary, String icon, GridPos position, List<Quest> quests,
                   String author)
    {
        this(modId, title, summary, icon, position, quests, author, List.of());
    }

    /**
     * Sections listing only existing quests, each quest once; unlisted quests go to {@link #MORE}.
     * A single section is kept only when it has a goal or an intro.
     */
    private static List<Section> normalize(List<Section> sections, List<Quest> quests)
    {
        if (sections == null || sections.isEmpty())
        {
            return List.of();
        }
        Set<String> ids = new HashSet<>();
        quests.forEach(q -> ids.add(q.id()));
        Set<String> placed = new HashSet<>();
        List<Section> out = new ArrayList<>();
        for (Section section : sections)
        {
            List<String> kept = section.quests().stream().filter(ids::contains).filter(placed::add).toList();
            if (!kept.isEmpty())
            {
                out.add(new Section(section.name(), kept, section.intro(), section.goal()));
            }
        }
        List<String> rest = quests.stream().map(Quest::id).filter(id -> !placed.contains(id)).toList();
        if (!rest.isEmpty())
        {
            int more = -1;
            for (int i = 0; i < out.size(); i++)
            {
                if (out.get(i).name().equals(MORE))
                {
                    more = i;
                }
            }
            if (more < 0)
            {
                out.add(new Section(MORE, rest));
            }
            else
            {
                List<String> merged = new ArrayList<>(out.get(more).quests());
                merged.addAll(rest);
                out.set(more, new Section(MORE, merged, out.get(more).intro(), out.get(more).goal()));
            }
        }
        // One section is worth keeping only for its words: a lesson's goal or intro.
        boolean bare = out.size() == 1 && out.get(0).goal().isBlank() && out.get(0).intro().isBlank();
        return out.isEmpty() || bare ? List.of() : List.copyOf(out);
    }

    /** The views of this chapter: its sections, or one section of every quest. */
    public List<Section> views()
    {
        return sections.isEmpty() ? List.of(new Section(title, quests.stream().map(Quest::id).toList())) : sections;
    }

    public Optional<Quest> quest(String id)
    {
        return quests.stream().filter(q -> q.id().equals(id)).findFirst();
    }

    public Chapter withPosition(GridPos newPosition)
    {
        return new Chapter(modId, title, summary, icon, newPosition, quests, author, sections);
    }

    public Chapter withContent(String newTitle, String newSummary, List<Quest> newQuests, String newAuthor)
    {
        return new Chapter(modId, newTitle, newSummary, icon, position, newQuests, newAuthor, sections);
    }

    public Chapter withSections(List<Section> newSections)
    {
        return new Chapter(modId, title, summary, icon, position, quests, author, newSections);
    }
}
