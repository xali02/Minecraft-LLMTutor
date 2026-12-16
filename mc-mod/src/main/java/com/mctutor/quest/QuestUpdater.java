package com.mctutor.quest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Turns the saved graph into the graph for the current mod set while touching as little as
 * possible: chapters of mods whose version did not change are kept as they are (with their LLM
 * text and map position), chapters of added or updated mods are built, chapters of removed mods
 * are dropped, and only edges touching a changed mod are recomputed. The main path chapter
 * ({@link MainPath}) is built again from the result, or left out when the setting is off.
 */
public final class QuestUpdater
{
    /** The new graph and which mods' chapters were (re)built or dropped. */
    public record Update(QuestGraph graph, Set<String> rebuilt, Set<String> removed, boolean full)
    {
        public boolean changed()
        {
            return full || !rebuilt.isEmpty() || !removed.isEmpty();
        }
    }

    private QuestUpdater()
    {
    }

    /** Mods added, removed, or with another version between the saved mod list and {@code now}. */
    public static Set<String> changedMods(Map<String, String> before, Map<String, String> now)
    {
        Set<String> out = new TreeSet<>();
        now.forEach((id, version) ->
        {
            if (!Objects.equals(before.get(id), version))
            {
                out.add(id);
            }
        });
        before.keySet().stream().filter(id -> !now.containsKey(id)).forEach(out::add);
        return out;
    }

    public static Update update(QuestGraph previous, SkeletonBuilder builder, String fingerprint, String generatedAt)
    {
        if (previous == null || previous.chapters().isEmpty())
        {
            QuestGraph graph = builder.build(fingerprint, generatedAt, previous);
            Set<String> all = new TreeSet<>();
            MainPath.modChapters(graph.chapters()).forEach(c -> all.add(c.modId()));
            return new Update(graph, all, Set.of(), true);
        }
        Map<String, String> versions = builder.modVersions();
        Set<String> changed = changedMods(previous.mods(), versions);
        Set<String> content = builder.contentMods();

        Map<String, Chapter> chapters = new LinkedHashMap<>();
        Set<String> rebuilt = new TreeSet<>();
        Set<String> removed = new TreeSet<>();
        for (Chapter chapter : MainPath.modChapters(previous.chapters()))
        {
            if (!content.contains(chapter.modId()))
            {
                removed.add(chapter.modId());
            }
            else if (!changed.contains(chapter.modId()))
            {
                chapters.put(chapter.modId(), chapter);
            }
        }
        for (String modId : content)
        {
            if (!chapters.containsKey(modId))
            {
                Chapter chapter = builder.chapter(modId);
                if (!chapter.quests().isEmpty())
                {
                    chapters.put(modId, chapter);
                    rebuilt.add(modId);
                }
            }
        }
        removed.removeAll(rebuilt);

        Set<String> touched = new HashSet<>(rebuilt);
        touched.addAll(removed);
        touched.addAll(changed);
        List<ModEdge> edges = new ArrayList<>();
        for (ModEdge edge : previous.modEdges())
        {
            if (!touched.contains(edge.from()) && !touched.contains(edge.to())
                    && chapters.containsKey(edge.from()) && chapters.containsKey(edge.to()))
            {
                edges.add(edge);
            }
        }
        if (!touched.isEmpty())
        {
            for (ModEdge edge : ModEdges.compute(builder.inputs(), chapters.keySet()))
            {
                if (touched.contains(edge.from()) || touched.contains(edge.to()))
                {
                    edges.add(edge);
                }
            }
        }
        List<Chapter> placed = MapLayout.place(new ArrayList<>(chapters.values()), edges,
                SkeletonBuilder.savedPositions(previous));
        List<QuestLink> links = CrossLinks.compute(placed, builder);
        QuestGraph graph = new QuestGraph(fingerprint, generatedAt, versions, placed,
                ModEdges.withQuestLinks(edges, links, placed), links);
        return new Update(MainPath.apply(graph, builder.settings().mainPath()), rebuilt, removed, false);
    }

    /** {@code current} with {@code modId}'s chapter built again from the skeleton, keeping its map position. */
    public static QuestGraph rebuildMod(QuestGraph current, SkeletonBuilder builder, String modId, String generatedAt)
    {
        Chapter chapter = builder.chapter(modId);
        GridPos position = current.chapter(modId).map(Chapter::position).orElse(null);
        List<Chapter> chapters = new ArrayList<>();
        MainPath.modChapters(current.chapters()).stream().filter(c -> !c.modId().equals(modId)).forEach(chapters::add);
        if (!chapter.quests().isEmpty())
        {
            chapters.add(position == null ? chapter : chapter.withPosition(position));
        }
        Set<String> present = new HashSet<>();
        chapters.forEach(c -> present.add(c.modId()));
        List<ModEdge> edges = new ArrayList<>(current.modEdges().stream().filter(e -> !e.touches(modId)).toList());
        ModEdges.compute(builder.inputs(), present).stream().filter(e -> e.touches(modId)).forEach(edges::add);
        List<Chapter> placed = MapLayout.place(chapters, edges, SkeletonBuilder.savedPositions(current));
        List<QuestLink> links = CrossLinks.compute(placed, builder);
        return MainPath.apply(new QuestGraph(current.fingerprint(), generatedAt, current.mods(), placed,
                ModEdges.withQuestLinks(edges, links, placed), links), builder.settings().mainPath());
    }
}
