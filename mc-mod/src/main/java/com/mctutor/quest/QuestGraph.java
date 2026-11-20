package com.mctutor.quest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The tutorial for one modpack: one chapter per content mod and the links between mods.
 *
 * @param fingerprint {@code ModpackFingerprint} of the mod set it was built for
 * @param generatedAt ISO-8601 time of the last build
 * @param mods        every loaded mod id with its version, so a later build can tell what changed
 */
public record QuestGraph(String fingerprint, String generatedAt, Map<String, String> mods, List<Chapter> chapters,
                         List<ModEdge> modEdges)
{
    public QuestGraph
    {
        fingerprint = fingerprint == null ? "" : fingerprint;
        generatedAt = generatedAt == null ? "" : generatedAt;
        mods = mods == null ? Map.of() : java.util.Collections.unmodifiableMap(new TreeMap<>(mods));
        chapters = chapters == null ? List.of() : List.copyOf(chapters);
        modEdges = modEdges == null ? List.of() : List.copyOf(modEdges);
    }

    public Optional<Chapter> chapter(String modId)
    {
        return chapters.stream().filter(c -> c.modId().equals(modId)).findFirst();
    }

    public Optional<Quest> quest(String questId)
    {
        for (Chapter chapter : chapters)
        {
            Optional<Quest> quest = chapter.quest(questId);
            if (quest.isPresent())
            {
                return quest;
            }
        }
        return Optional.empty();
    }

    /** The chapter holding {@code questId}. */
    public Optional<Chapter> chapterOf(String questId)
    {
        return chapters.stream().filter(c -> c.quest(questId).isPresent()).findFirst();
    }

    public int questCount()
    {
        return chapters.stream().mapToInt(c -> c.quests().size()).sum();
    }

    public QuestGraph withChapters(List<Chapter> newChapters)
    {
        return new QuestGraph(fingerprint, generatedAt, mods, newChapters, modEdges);
    }

    /** This graph with {@code chapter} replacing the chapter of the same mod (or added). */
    public QuestGraph withChapter(Chapter chapter)
    {
        List<Chapter> out = new java.util.ArrayList<>();
        boolean replaced = false;
        for (Chapter c : chapters)
        {
            if (c.modId().equals(chapter.modId()))
            {
                out.add(chapter);
                replaced = true;
            }
            else
            {
                out.add(c);
            }
        }
        if (!replaced)
        {
            out.add(chapter);
        }
        return withChapters(out);
    }
}
