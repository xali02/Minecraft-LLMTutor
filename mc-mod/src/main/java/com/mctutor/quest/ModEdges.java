package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Links between content mods: declared dependencies ({@link ModEdge.Kind#ADDON_OF}), recipes of
 * one mod that take another mod's items ({@link ModEdge.Kind#REQUIRES}), and uncommon material
 * tags both mods' recipes use ({@link ModEdge.Kind#SHARES_MATERIALS}). One edge per pair of mods,
 * strongest kind first, and at most {@link #MAX_PER_MOD} edges leaving each mod.
 */
public final class ModEdges
{
    public static final int MAX_PER_MOD = 3;
    /** Fewer shared recipes than this is noise (one stray compatibility recipe). */
    static final int MIN_RECIPES = 2;
    /** Fewer shared uncommon tags than this is noise. */
    static final int MIN_SHARED_TAGS = 2;

    private ModEdges()
    {
    }

    /** For each ordered pair (A, B): how many of A's recipes take one of B's items directly. */
    public static Map<String, Map<String, Integer>> recipeCounts(List<RecipeRecord> recipes, Set<String> contentMods)
    {
        Map<String, Map<String, Integer>> counts = new TreeMap<>();
        for (RecipeRecord recipe : recipes)
        {
            if (recipe.resultId() == null)
            {
                continue;
            }
            String a = PackInputs.namespace(recipe.resultId());
            if (!contentMods.contains(a))
            {
                continue;
            }
            Set<String> used = new HashSet<>();
            for (String item : RecipeStats.directItems(recipe))
            {
                String b = PackInputs.namespace(item);
                if (!b.equals(a) && contentMods.contains(b))
                {
                    used.add(b);
                }
            }
            for (String b : used)
            {
                counts.computeIfAbsent(a, k -> new TreeMap<>()).merge(b, 1, Integer::sum);
            }
        }
        return counts;
    }

    public static List<ModEdge> compute(PackInputs inputs, Set<String> contentMods)
    {
        Map<String, PackInputs.ModInfo> mods = new HashMap<>();
        inputs.mods().forEach(m -> mods.put(m.id(), m));
        Map<String, ModEdge> best = new LinkedHashMap<>();

        for (PackInputs.ModInfo mod : inputs.mods())
        {
            if (!contentMods.contains(mod.id()))
            {
                continue;
            }
            for (String dependency : mod.dependencies())
            {
                if (contentMods.contains(dependency) && !dependency.equals(mod.id()))
                {
                    offer(best, new ModEdge(mod.id(), dependency, ModEdge.Kind.ADDON_OF, 1.0,
                            mod.name() + " depends on " + name(mods, dependency) + " (mods.toml)"));
                }
            }
        }

        Map<String, Map<String, Integer>> counts = recipeCounts(inputs.recipes(), contentMods);
        int max = counts.values().stream().flatMap(m -> m.values().stream()).max(Integer::compare).orElse(1);
        counts.forEach((a, row) -> row.forEach((b, n) ->
        {
            if (n >= MIN_RECIPES)
            {
                offer(best, new ModEdge(a, b, ModEdge.Kind.REQUIRES, Math.max(0.15, n / (double) max),
                        name(mods, a) + " uses " + name(mods, b) + " items in " + n + " recipes"));
            }
        }));

        sharedMaterials(inputs, contentMods, mods).forEach(edge -> offer(best, edge));

        // Strongest edges first; cap the edges leaving each mod.
        List<ModEdge> sorted = new ArrayList<>(best.values());
        sorted.sort(Comparator.comparing((ModEdge e) -> priority(e.kind())).thenComparing(ModEdge::weight,
                Comparator.reverseOrder()).thenComparing(ModEdge::from).thenComparing(ModEdge::to));
        Map<String, Integer> leaving = new HashMap<>();
        List<ModEdge> kept = new ArrayList<>();
        for (ModEdge edge : sorted)
        {
            if (edge.kind() == ModEdge.Kind.ADDON_OF || leaving.getOrDefault(edge.from(), 0) < MAX_PER_MOD)
            {
                kept.add(edge);
                leaving.merge(edge.from(), 1, Integer::sum);
            }
        }
        return kept;
    }

    /**
     * The pack map's edges with the quest links folded in: each pair of chapters joined by quest
     * links gets a {@link ModEdge.Kind#REQUIRES} edge weighted by the number of links and naming
     * the items, replacing a weaker shared-materials or recipe-count edge of the same pair. A
     * declared dependency keeps its kind but takes the concrete reason.
     */
    public static List<ModEdge> withQuestLinks(List<ModEdge> edges, List<QuestLink> links, List<Chapter> chapters)
    {
        Map<String, String> names = new HashMap<>();
        chapters.forEach(c -> names.put(c.modId(), c.title()));
        Map<String, ModEdge> best = new LinkedHashMap<>();
        edges.forEach(e -> offer(best, e));
        Map<String, List<QuestLink>> pairs = CrossLinks.byPair(links);
        int max = pairs.values().stream().mapToInt(List::size).max().orElse(1);
        for (Map.Entry<String, List<QuestLink>> pair : pairs.entrySet())
        {
            String[] ends = pair.getKey().split(">");
            List<QuestLink> list = pair.getValue();
            String items = String.join(", ", list.stream().map(l -> l.reason().replaceFirst("^uses ", "").replaceFirst(" from .*$", ""))
                    .distinct().limit(3).toList());
            String reason = names.getOrDefault(ends[0], ends[0]) + ": " + list.size() + " quest" + (list.size() == 1 ? "" : "s")
                    + " use " + names.getOrDefault(ends[1], ends[1]) + "'s " + items;
            String key = ends[0].compareTo(ends[1]) < 0 ? ends[0] + "|" + ends[1] : ends[1] + "|" + ends[0];
            ModEdge current = best.get(key);
            double weight = Math.max(0.2, list.size() / (double) max);
            if (current != null && current.kind() == ModEdge.Kind.ADDON_OF)
            {
                best.put(key, new ModEdge(current.from(), current.to(), current.kind(), current.weight(), reason));
            }
            else
            {
                best.put(key, new ModEdge(ends[0], ends[1], ModEdge.Kind.REQUIRES, weight, reason));
            }
        }
        return new ArrayList<>(best.values());
    }

    /** Keeps one edge per unordered pair: the strongest kind, then the higher weight. */
    private static void offer(Map<String, ModEdge> best, ModEdge edge)
    {
        String key = edge.from().compareTo(edge.to()) < 0 ? edge.from() + "|" + edge.to() : edge.to() + "|" + edge.from();
        ModEdge current = best.get(key);
        if (current == null || priority(edge.kind()) < priority(current.kind())
                || (edge.kind() == current.kind() && edge.weight() > current.weight()))
        {
            best.put(key, edge);
        }
    }

    private static List<ModEdge> sharedMaterials(PackInputs inputs, Set<String> contentMods,
                                                 Map<String, PackInputs.ModInfo> mods)
    {
        Map<String, Set<String>> tagsByMod = new TreeMap<>();
        for (RecipeRecord recipe : inputs.recipes())
        {
            if (recipe.resultId() == null || !contentMods.contains(PackInputs.namespace(recipe.resultId())))
            {
                continue;
            }
            for (IngredientRef ingredient : recipe.ingredients())
            {
                if (ingredient.isTag())
                {
                    tagsByMod.computeIfAbsent(PackInputs.namespace(recipe.resultId()), k -> new TreeSet<>())
                            .add(ingredient.id());
                }
            }
        }
        // A tag most mods use (planks, sticks, iron ingots) says nothing about two mods in particular.
        Map<String, Integer> df = new HashMap<>();
        tagsByMod.values().forEach(set -> set.forEach(t -> df.merge(t, 1, Integer::sum)));
        int rare = Math.max(2, tagsByMod.size() / 3);

        List<String> ids = new ArrayList<>(tagsByMod.keySet());
        List<ModEdge> out = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++)
        {
            for (int j = i + 1; j < ids.size(); j++)
            {
                Set<String> shared = new TreeSet<>(tagsByMod.get(ids.get(i)));
                shared.retainAll(tagsByMod.get(ids.get(j)));
                shared.removeIf(t -> df.get(t) > rare);
                if (shared.size() >= MIN_SHARED_TAGS)
                {
                    String examples = String.join(", ", shared.stream().limit(3).map(t -> "#" + t).toList());
                    out.add(new ModEdge(ids.get(i), ids.get(j), ModEdge.Kind.SHARES_MATERIALS, shared.size(),
                            name(mods, ids.get(i)) + " and " + name(mods, ids.get(j)) + " both use " + examples));
                    sizes.add(shared.size());
                }
            }
        }
        int max = sizes.stream().max(Integer::compare).orElse(1);
        return out.stream().map(e -> new ModEdge(e.from(), e.to(), e.kind(), Math.max(0.1, 0.6 * e.weight() / max),
                e.reason())).toList();
    }

    /** Lower is stronger: a declared dependency, then recipe use, then shared materials. */
    static int priority(ModEdge.Kind kind)
    {
        return switch (kind)
        {
            case ADDON_OF -> 0;
            case REQUIRES -> 1;
            case SHARES_MATERIALS -> 2;
        };
    }

    private static String name(Map<String, PackInputs.ModInfo> mods, String id)
    {
        PackInputs.ModInfo mod = mods.get(id);
        return mod == null ? id : mod.name();
    }
}
