package com.mctutor.quest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The tutorial for one modpack: one chapter per content mod, the links between mods, and the soft
 * links between quests of different mods.
 *
 * @param fingerprint {@code ModpackFingerprint} of the mod set it was built for
 * @param generatedAt ISO-8601 time of the last build
 * @param mods        every loaded mod id with its version, so a later build can tell what changed
 */
public record QuestGraph(String fingerprint, String generatedAt, Map<String, String> mods, List<Chapter> chapters,
                         List<ModEdge> modEdges, List<QuestLink> questLinks)
{
    public QuestGraph
    {
        fingerprint = fingerprint == null ? "" : fingerprint;
        generatedAt = generatedAt == null ? "" : generatedAt;
        mods = mods == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(mods));
        chapters = chapters == null ? List.of() : List.copyOf(chapters);
        modEdges = modEdges == null ? List.of() : List.copyOf(modEdges);
        questLinks = questLinks == null ? List.of() : List.copyOf(questLinks);
    }

    public QuestGraph(String fingerprint, String generatedAt, Map<String, String> mods, List<Chapter> chapters,
                      List<ModEdge> modEdges)
    {
        this(fingerprint, generatedAt, mods, chapters, modEdges, List.of());
    }

    public Optional<Chapter> chapter(String modId)
    {
        return chapters.stream().filter(c -> c.modId().equals(modId)).findFirst();
    }

    public Optional<Quest> quest(String questId)
    {
        Optional<Chapter> chapter = chapter(QuestLink.modOf(questId));
        if (chapter.isPresent())
        {
            Optional<Quest> quest = chapter.get().quest(questId);
            if (quest.isPresent())
            {
                return quest;
            }
        }
        for (Chapter c : chapters)
        {
            Optional<Quest> quest = c.quest(questId);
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

    /** Quests of other mods recommended before {@code questId}. */
    public List<QuestLink> linksInto(String questId)
    {
        return questLinks.stream().filter(l -> l.quest().equals(questId)).toList();
    }

    /** Quests of other mods that recommend {@code questId} first. */
    public List<QuestLink> linksOutOf(String questId)
    {
        return questLinks.stream().filter(l -> l.needs().equals(questId)).toList();
    }

    public QuestGraph withChapters(List<Chapter> newChapters)
    {
        return new QuestGraph(fingerprint, generatedAt, mods, newChapters, modEdges, questLinks);
    }

    /** This graph with {@code chapter} replacing the chapter of the same mod (or added). */
    public QuestGraph withChapter(Chapter chapter)
    {
        List<Chapter> out = new ArrayList<>();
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
        // A rewritten chapter can drop quests; keep only links whose ends still exist.
        QuestGraph next = withChapters(out);
        List<QuestLink> links = questLinks.stream()
                .filter(l -> next.quest(l.quest()).isPresent() && next.quest(l.needs()).isPresent()).toList();
        return new QuestGraph(fingerprint, generatedAt, mods, out, modEdges, links);
    }
}
