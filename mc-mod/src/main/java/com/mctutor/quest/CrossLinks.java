package com.mctutor.quest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Soft links between quests of different mods, kept sparse enough to read. Quest B (mod X) is
 * linked to quest A (mod Y) when B's recipe chain asks for A's item by name (directly, or
 * through a tag of at most two members; any log or plank satisfies a wide tag). Then:
 * <ul>
 *   <li>items most recipes take (more than {@link #UBIQUITOUS_SHARE} of all recipes) never link;</li>
 *   <li>a candidate whose item is itself in another candidate's chain is dropped: the nearer one is enough;</li>
 *   <li>a link already implied by one of B's prerequisites in its own chapter is dropped;</li>
 *   <li>at most {@link #MAX_PER_QUEST} links into a quest, {@link #MAX_PER_PAIR} from one chapter to
 *       another, and a chapter's outgoing links at most a fifth of its quests (at least 3).</li>
 * </ul>
 * Quests are visited shallowest first, so the foundational links win the caps. Computing every
 * link is one recipe-chain walk per item quest, cached, so it is redone on every build.
 */
public final class CrossLinks
{
    public static final int MAX_PER_QUEST = 2;
    public static final int MAX_PER_PAIR = 3;
    static final int MIN_PER_CHAPTER = 3;
    static final double UBIQUITOUS_SHARE = 0.02;
    static final int UBIQUITOUS_MIN_USES = 20;

    private CrossLinks()
    {
    }

    /** The most links a chapter of {@code quests} quests may have to other chapters. */
    public static int maxPerChapter(int quests)
    {
        return Math.max(MIN_PER_CHAPTER, quests / 5);
    }

    public static List<QuestLink> compute(List<Chapter> chapters, SkeletonBuilder builder)
    {
        Map<String, Quest> byItem = new HashMap<>();
        Map<String, Quest> byId = new HashMap<>();
        Map<String, String> modNames = new HashMap<>();
        for (Chapter chapter : chapters)
        {
            modNames.put(chapter.modId(), chapter.title());
            for (Quest quest : chapter.quests())
            {
                byId.put(quest.id(), quest);
                if (quest.kind().targetsItem() && !builder.ubiquitous(quest.target().id()))
                {
                    byItem.putIfAbsent(quest.target().id(), quest);
                }
            }
        }

        Map<String, List<String>> linked = new HashMap<>();
        Map<String, Integer> perPair = new HashMap<>();
        Map<String, Integer> perChapter = new HashMap<>();
        List<QuestLink> out = new ArrayList<>();
        for (Chapter chapter : chapters)
        {
            Map<String, Integer> depth = PrerequisiteGraph.depths(chapter.quests());
            List<Quest> ordered = new ArrayList<>(chapter.quests());
            ordered.sort(Comparator.comparing(q -> depth.getOrDefault(q.id(), 0)));
            int budget = maxPerChapter(chapter.quests().size());
            for (Quest quest : ordered)
            {
                if (!quest.kind().targetsItem() || perChapter.getOrDefault(chapter.modId(), 0) >= budget)
                {
                    continue;
                }
                Set<String> chain = builder.namedChainItems(quest.target().id());
                List<Quest> candidates = new ArrayList<>();
                for (String item : chain)
                {
                    Quest other = byItem.get(item);
                    if (other != null && !QuestLink.modOf(other.id()).equals(chapter.modId()))
                    {
                        candidates.add(other);
                    }
                }
                // The nearest parts only: drop a candidate that another candidate's chain contains.
                List<Quest> nearest = candidates.stream().filter(a -> candidates.stream().noneMatch(b -> b != a
                        && builder.namedChainItems(b.target().id()).contains(a.target().id()))).toList();
                Set<String> implied = impliedByAncestors(quest, byId, linked);
                List<Quest> ranked = new ArrayList<>(nearest);
                ranked.sort(Comparator.comparing((Quest q) -> builder.uses(q.target().id())).thenComparing(Quest::id));
                int added = 0;
                for (Quest needs : ranked)
                {
                    String pair = chapter.modId() + ">" + QuestLink.modOf(needs.id());
                    if (added >= MAX_PER_QUEST || perPair.getOrDefault(pair, 0) >= MAX_PER_PAIR
                            || perChapter.getOrDefault(chapter.modId(), 0) >= budget || implied.contains(needs.id())
                            || linked.getOrDefault(needs.id(), List.of()).contains(quest.id()))
                    {
                        continue;
                    }
                    String mod = modNames.getOrDefault(QuestLink.modOf(needs.id()), QuestLink.modOf(needs.id()));
                    out.add(new QuestLink(quest.id(), needs.id(), "uses " + needs.title() + " from " + mod));
                    linked.computeIfAbsent(quest.id(), k -> new ArrayList<>()).add(needs.id());
                    perPair.merge(pair, 1, Integer::sum);
                    perChapter.merge(chapter.modId(), 1, Integer::sum);
                    added++;
                }
            }
        }
        return out;
    }

    /**
     * Quests already reached through {@code quest}'s own prerequisites: every in-chapter ancestor,
     * the quests those ancestors link to, and those quests' own ancestors.
     */
    static Set<String> impliedByAncestors(Quest quest, Map<String, Quest> byId, Map<String, List<String>> linked)
    {
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>(quest.prerequisites());
        while (!queue.isEmpty())
        {
            String id = queue.poll();
            if (!seen.add(id))
            {
                continue;
            }
            Quest q = byId.get(id);
            if (q != null)
            {
                queue.addAll(q.prerequisites());
            }
            queue.addAll(linked.getOrDefault(id, List.of()));
        }
        return seen;
    }

    /** Link counts per ordered mod pair, for the pack map's edge weights. */
    static Map<String, List<QuestLink>> byPair(List<QuestLink> links)
    {
        Map<String, List<QuestLink>> out = new LinkedHashMap<>();
        for (QuestLink link : links)
        {
            out.computeIfAbsent(QuestLink.modOf(link.quest()) + ">" + QuestLink.modOf(link.needs()), k -> new ArrayList<>())
                    .add(link);
        }
        return out;
    }
}
