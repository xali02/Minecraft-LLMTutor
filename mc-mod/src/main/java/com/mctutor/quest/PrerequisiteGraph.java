package com.mctutor.quest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Prerequisite links between quests of one chapter, kept readable: cycles are broken (a recipe
 * loop such as ingot and storage block must not lock both) and redundant links are removed by
 * transitive reduction, so A → B → C does not also draw A → C.
 */
public final class PrerequisiteGraph
{
    private PrerequisiteGraph()
    {
    }

    /**
     * @param prerequisites quest id → ids it depends on, in priority order; ids not in the map are dropped
     * @return the reduced map, every quest present (possibly with no prerequisites)
     */
    public static Map<String, List<String>> reduce(Map<String, ? extends Iterable<String>> prerequisites)
    {
        Map<String, Set<String>> edges = new LinkedHashMap<>();
        for (Map.Entry<String, ? extends Iterable<String>> entry : prerequisites.entrySet())
        {
            Set<String> deps = new LinkedHashSet<>();
            for (String dep : entry.getValue())
            {
                if (prerequisites.containsKey(dep) && !dep.equals(entry.getKey()))
                {
                    deps.add(dep);
                }
            }
            edges.put(entry.getKey(), deps);
        }
        breakCycles(edges);

        Map<String, List<String>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : edges.entrySet())
        {
            List<String> kept = new ArrayList<>();
            for (String dep : entry.getValue())
            {
                if (!reachableAvoiding(edges, entry.getKey(), dep))
                {
                    kept.add(dep);
                }
            }
            out.put(entry.getKey(), kept);
        }
        return out;
    }

    /** Removes the link that closes each cycle found by a depth-first walk in insertion order. */
    private static void breakCycles(Map<String, Set<String>> edges)
    {
        Set<String> done = new HashSet<>();
        for (String start : new ArrayList<>(edges.keySet()))
        {
            visit(edges, start, new LinkedHashSet<>(), done);
        }
    }

    private static void visit(Map<String, Set<String>> edges, String node, Set<String> path, Set<String> done)
    {
        if (done.contains(node))
        {
            return;
        }
        path.add(node);
        for (String dep : new ArrayList<>(edges.get(node)))
        {
            if (path.contains(dep))
            {
                edges.get(node).remove(dep);
            }
            else
            {
                visit(edges, dep, path, done);
            }
        }
        path.remove(node);
        done.add(node);
    }

    /** Whether {@code target} is reachable from {@code from} through some other prerequisite than the direct link. */
    private static boolean reachableAvoiding(Map<String, Set<String>> edges, String from, String target)
    {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        for (String dep : edges.get(from))
        {
            if (!dep.equals(target))
            {
                queue.add(dep);
            }
        }
        while (!queue.isEmpty())
        {
            String node = queue.poll();
            if (node.equals(target))
            {
                return true;
            }
            if (seen.add(node))
            {
                queue.addAll(edges.get(node));
            }
        }
        return false;
    }

    /** Depth of each quest: 0 with no prerequisites, else one more than its deepest prerequisite. */
    public static Map<String, Integer> depths(List<Quest> quests)
    {
        Map<String, Quest> byId = new LinkedHashMap<>();
        quests.forEach(q -> byId.put(q.id(), q));
        Map<String, Integer> depth = new LinkedHashMap<>();
        for (Quest quest : quests)
        {
            depthOf(quest.id(), byId, depth, new HashSet<>());
        }
        return depth;
    }

    private static int depthOf(String id, Map<String, Quest> byId, Map<String, Integer> depth, Set<String> path)
    {
        Integer known = depth.get(id);
        if (known != null)
        {
            return known;
        }
        Quest quest = byId.get(id);
        if (quest == null || !path.add(id))
        {
            return -1;
        }
        int d = 0;
        for (String dep : quest.prerequisites())
        {
            d = Math.max(d, depthOf(dep, byId, depth, path) + 1);
        }
        path.remove(id);
        depth.put(id, d);
        return d;
    }
}
