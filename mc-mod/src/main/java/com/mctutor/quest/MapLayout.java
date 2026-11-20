package com.mctutor.quest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pack-map positions. A mod sits one column right of the mods it builds on (its
 * {@link ModEdge.Kind#REQUIRES} and {@link ModEdge.Kind#ADDON_OF} targets), so base mods are on
 * the left and their add-ons to the right. A chapter that already has a saved position keeps it;
 * only new chapters are placed, in the first free row of their column, so the map never jumps.
 */
public final class MapLayout
{
    private MapLayout()
    {
    }

    /**
     * @param saved positions of chapters from an earlier build, by mod id
     */
    public static List<Chapter> place(List<Chapter> chapters, List<ModEdge> edges, Map<String, GridPos> saved)
    {
        Map<String, Integer> column = columns(chapters, edges);
        Set<GridPos> taken = new HashSet<>();
        List<Chapter> out = new ArrayList<>();
        for (Chapter chapter : chapters)
        {
            GridPos pos = saved.get(chapter.modId());
            if (pos != null && taken.add(pos))
            {
                out.add(chapter.withPosition(pos));
            }
            else
            {
                out.add(null);
            }
        }
        List<Integer> fresh = new ArrayList<>();
        for (int i = 0; i < chapters.size(); i++)
        {
            if (out.get(i) == null)
            {
                fresh.add(i);
            }
        }
        fresh.sort(Comparator.comparing((Integer i) -> column.get(chapters.get(i).modId()))
                .thenComparing(i -> chapters.get(i).title()));
        // Each dependency layer is a block of columns about as wide as the largest layer is tall.
        Map<Integer, Integer> layerSize = new HashMap<>();
        column.values().forEach(c -> layerSize.merge(c, 1, Integer::sum));
        int width = (int) Math.ceil(Math.sqrt(layerSize.values().stream().max(Integer::compare).orElse(1)));
        for (int i : fresh)
        {
            Chapter chapter = chapters.get(i);
            int x0 = column.get(chapter.modId()) * (width + 1);
            GridPos pos = null;
            for (int y = 0; pos == null; y++)
            {
                for (int dx = 0; dx < width && pos == null; dx++)
                {
                    if (!taken.contains(new GridPos(x0 + dx, y)))
                    {
                        pos = new GridPos(x0 + dx, y);
                    }
                }
            }
            taken.add(pos);
            out.set(i, chapter.withPosition(pos));
        }
        return out;
    }

    static Map<String, Integer> columns(List<Chapter> chapters, List<ModEdge> edges)
    {
        Set<String> present = new HashSet<>();
        chapters.forEach(c -> present.add(c.modId()));
        Map<String, List<String>> base = new HashMap<>();
        for (ModEdge edge : edges)
        {
            if (edge.kind() != ModEdge.Kind.SHARES_MATERIALS && present.contains(edge.from()) && present.contains(edge.to()))
            {
                base.computeIfAbsent(edge.from(), k -> new ArrayList<>()).add(edge.to());
            }
        }
        Map<String, Integer> column = new HashMap<>();
        for (String mod : present)
        {
            columnOf(mod, base, column, new HashSet<>());
        }
        return column;
    }

    private static int columnOf(String mod, Map<String, List<String>> base, Map<String, Integer> column, Set<String> path)
    {
        Integer known = column.get(mod);
        if (known != null)
        {
            return known;
        }
        if (!path.add(mod))
        {
            return -1;
        }
        int x = 0;
        for (String under : base.getOrDefault(mod, List.of()))
        {
            x = Math.max(x, columnOf(under, base, column, path) + 1);
        }
        path.remove(mod);
        column.put(mod, x);
        return x;
    }
}
