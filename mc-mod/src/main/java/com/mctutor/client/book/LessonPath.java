package com.mctutor.client.book;

import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestLink;
import com.mctutor.quest.QuestRole;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A lesson's quests as a path: one quest per row, top to bottom, every quest below the quests of
 * the lesson it needs, keeping the lesson's order where the prerequisites allow and following a
 * chain where they form one. Rows swing left and right in a gentle zig-zag. A prerequisite in the
 * row just above is a short line between the two nodes; one further up runs down a gutter lane
 * left of the path, so no line crosses a node or the titles right of the nodes. Prerequisites
 * outside the lesson and links to other mods' quests are not lines but {@link Badge}s.
 */
public final class LessonPath
{
    /** Horizontal steps of the zig-zag, repeating by row. */
    private static final int[] WAVE = {0, 1, 2, 1};
    /** Gutter lanes beyond this share the last one. */
    public static final int MAX_LANES = 4;

    /** A quest's place: its row and its zig-zag step (0 to 2, to the right). */
    public record Node(String questId, int row, int step)
    {
    }

    /**
     * A prerequisite line inside the lesson from {@code from} (above) to {@code to}; {@code lane}
     * is -1 for a quest in the next row, else the gutter lane it runs down (0 nearest the path).
     */
    public record Edge(String from, String to, int fromRow, int toRow, int lane)
    {
        public boolean direct()
        {
            return lane < 0;
        }
    }

    /**
     * @param milestone the lesson's last core quest, drawn as a star; empty when it has none
     * @param lanes     gutter lanes in use
     */
    public record Layout(List<Node> nodes, List<Edge> edges, int lanes, Optional<String> milestone)
    {
        public Optional<Node> node(String questId)
        {
            return nodes.stream().filter(n -> n.questId().equals(questId)).findFirst();
        }
    }

    /** A quest outside the lesson that a node points to: a prerequisite, or a recommended quest of another mod. */
    public record Badge(String questId, boolean link)
    {
    }

    private LessonPath()
    {
    }

    public static Layout of(List<Quest> lessonQuests)
    {
        List<Quest> ordered = order(lessonQuests);
        Map<String, Integer> rowOf = new HashMap<>();
        List<Node> nodes = new ArrayList<>();
        for (int row = 0; row < ordered.size(); row++)
        {
            rowOf.put(ordered.get(row).id(), row);
            nodes.add(new Node(ordered.get(row).id(), row, WAVE[row % WAVE.length]));
        }
        List<Edge> direct = new ArrayList<>();
        List<Edge> skips = new ArrayList<>();
        for (Quest quest : ordered)
        {
            int to = rowOf.get(quest.id());
            for (String pre : new LinkedHashSet<>(quest.prerequisites()))
            {
                Integer from = rowOf.get(pre);
                if (from == null || from >= to)
                {
                    continue;
                }
                if (from == to - 1)
                {
                    direct.add(new Edge(pre, quest.id(), from, to, -1));
                }
                else
                {
                    skips.add(new Edge(pre, quest.id(), from, to, 0));
                }
            }
        }
        skips.sort(Comparator.comparingInt(Edge::fromRow).thenComparingInt(Edge::toRow));
        List<List<Edge>> lanes = new ArrayList<>();
        List<Edge> edges = new ArrayList<>(direct);
        for (Edge edge : skips)
        {
            int lane = -1;
            for (int i = 0; i < lanes.size() && lane < 0; i++)
            {
                if (fits(lanes.get(i), edge))
                {
                    lane = i;
                }
            }
            if (lane < 0)
            {
                if (lanes.size() < MAX_LANES)
                {
                    lanes.add(new ArrayList<>());
                }
                lane = lanes.size() - 1;
            }
            lanes.get(lane).add(edge);
            edges.add(new Edge(edge.from(), edge.to(), edge.fromRow(), edge.toRow(), lane));
        }
        return new Layout(List.copyOf(nodes), List.copyOf(edges), lanes.size(), milestone(ordered));
    }

    /** A lane takes an edge whose rows do not overlap any of its edges, or that leaves the same quest. */
    private static boolean fits(List<Edge> lane, Edge edge)
    {
        for (Edge other : lane)
        {
            boolean apart = other.toRow() < edge.fromRow() || edge.toRow() < other.fromRow();
            if (!apart && !other.from().equals(edge.from()))
            {
                return false;
            }
        }
        return true;
    }

    /**
     * The quests top to bottom: repeatedly the next quest whose prerequisites in the lesson are all
     * placed, preferring one that needs the quest placed last (so a chain stays together), then the
     * earliest in the lesson. A cycle is broken at the earliest remaining quest.
     */
    public static List<Quest> order(List<Quest> lessonQuests)
    {
        Map<String, Integer> index = new LinkedHashMap<>();
        for (Quest quest : lessonQuests)
        {
            index.putIfAbsent(quest.id(), index.size());
        }
        List<Quest> remaining = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Quest quest : lessonQuests)
        {
            if (seen.add(quest.id()))
            {
                remaining.add(quest);
            }
        }
        Set<String> placed = new HashSet<>();
        List<Quest> out = new ArrayList<>();
        String last = null;
        while (!remaining.isEmpty())
        {
            Quest pick = null;
            for (Quest quest : remaining)
            {
                boolean ready = quest.prerequisites().stream().allMatch(p -> !index.containsKey(p) || placed.contains(p)
                        || p.equals(quest.id()));
                if (!ready)
                {
                    continue;
                }
                boolean follows = last != null && quest.prerequisites().contains(last);
                boolean pickFollows = pick != null && last != null && pick.prerequisites().contains(last);
                if (pick == null || (follows && !pickFollows))
                {
                    pick = quest;
                }
            }
            if (pick == null)
            {
                pick = remaining.get(0);
            }
            remaining.remove(pick);
            placed.add(pick.id());
            out.add(pick);
            last = pick.id();
        }
        return out;
    }

    /** The lesson's milestone: its last core quest in path order. */
    public static Optional<String> milestone(List<Quest> ordered)
    {
        for (int i = ordered.size() - 1; i >= 0; i--)
        {
            if (ordered.get(i).role() == QuestRole.CORE)
            {
                return Optional.of(ordered.get(i).id());
            }
        }
        return Optional.empty();
    }

    /**
     * What {@code quest} points to outside its lesson ({@code lessonIds}): its prerequisites in
     * other lessons or chapters, then the quests of other mods linked to it, each once, only
     * quests the graph holds.
     */
    public static List<Badge> badges(QuestGraph graph, Set<String> lessonIds, Quest quest)
    {
        Map<String, Badge> out = new LinkedHashMap<>();
        for (String pre : quest.prerequisites())
        {
            if (!lessonIds.contains(pre) && graph.quest(pre).isPresent())
            {
                out.putIfAbsent(pre, new Badge(pre, false));
            }
        }
        for (QuestLink link : graph.linksInto(quest.id()))
        {
            if (!lessonIds.contains(link.needs()) && graph.quest(link.needs()).isPresent())
            {
                out.putIfAbsent(link.needs(), new Badge(link.needs(), true));
            }
        }
        return List.copyOf(out.values());
    }
}
