package com.mctutor.client.context.advancement;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects completed advancement ids from the client progress map.
 * Requires Access Transformer exposure of {@link ClientAdvancements#progress}
 * (see {@code META-INF/accesstransformer.cfg}).
 *
 * <p>Completed advancements belong in Context; the full advancement tree is Knowledge (M3).
 */
public final class AdvancementCollector
{
    /** Hard cap on completed ids sent in one context payload. */
    public static final int MAX_COMPLETED = 128;

    private AdvancementCollector()
    {
    }

    /**
     * @return sorted completed advancement resource ids (may be empty); empty when not
     *         connected or progress is unavailable. Recipe-book unlocks are excluded. Over the
     *         cap, ids are selected with a per-namespace quota so every namespace present keeps
     *         representation.
     */
    public static List<String> collectCompleted()
    {
        return collectCompleted(MAX_COMPLETED);
    }

    /**
     * @param maxCount hard upper bound on returned ids
     */
    public static List<String> collectCompleted(int maxCount)
    {
        if (maxCount < 0)
        {
            throw new IllegalArgumentException("maxCount must be >= 0");
        }
        if (maxCount == 0)
        {
            return List.of();
        }

        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null)
        {
            return List.of();
        }

        ClientAdvancements advancements = connection.getAdvancements();
        Map<Advancement, AdvancementProgress> progressMap = advancements.progress;
        if (progressMap == null || progressMap.isEmpty())
        {
            return List.of();
        }

        List<String> completed = new ArrayList<>();
        for (Map.Entry<Advancement, AdvancementProgress> entry : progressMap.entrySet())
        {
            AdvancementProgress progress = entry.getValue();
            if (progress == null || !progress.isDone())
            {
                continue;
            }
            Advancement advancement = entry.getKey();
            ResourceLocation id = advancement == null ? null : advancement.getId();
            if (id == null || isRecipeUnlock(id))
            {
                continue;
            }
            completed.add(id.toString());
        }

        return selectFairly(completed, maxCount);
    }

    /**
     * Picks up to {@code maxCount} ids with a per-namespace quota, so vanilla ids cannot
     * drown out modded progression (a flat lexicographic cut keeps only
     * {@code minecraft:adventure/*} once the list is long).
     *
     * <p>Base quota is {@code max(1, maxCount / namespaceCount)}; namespaces are then visited
     * in sorted order, round-robin, handing out one extra id at a time until the budget or the
     * supply runs out. Namespaces and ids are sorted, so the result is stable across calls.
     */
    private static List<String> selectFairly(List<String> completed, int maxCount)
    {
        if (completed.size() <= maxCount)
        {
            completed.sort(Comparator.naturalOrder());
            return List.copyOf(completed);
        }

        Map<String, List<String>> byNamespace = new TreeMap<>();
        for (String id : completed)
        {
            byNamespace.computeIfAbsent(namespaceOf(id), key -> new ArrayList<>()).add(id);
        }
        byNamespace.values().forEach(ids -> ids.sort(Comparator.naturalOrder()));

        Map<String, Integer> taken = new TreeMap<>();
        List<String> selected = new ArrayList<>(maxCount);
        int baseQuota = Math.max(1, maxCount / byNamespace.size());
        for (Map.Entry<String, List<String>> entry : byNamespace.entrySet())
        {
            int quota = Math.min(baseQuota, Math.min(entry.getValue().size(), maxCount - selected.size()));
            selected.addAll(entry.getValue().subList(0, quota));
            taken.put(entry.getKey(), quota);
        }

        boolean progressed = true;
        while (selected.size() < maxCount && progressed)
        {
            progressed = false;
            for (Map.Entry<String, List<String>> entry : byNamespace.entrySet())
            {
                if (selected.size() >= maxCount)
                {
                    break;
                }
                int next = taken.get(entry.getKey());
                if (next >= entry.getValue().size())
                {
                    continue;
                }
                selected.add(entry.getValue().get(next));
                taken.put(entry.getKey(), next + 1);
                progressed = true;
            }
        }

        selected.sort(Comparator.naturalOrder());
        return List.copyOf(selected);
    }

    /**
     * Recipe-book unlocks live under the {@code recipes/} path by datapack convention, in vanilla
     * and mods alike. They record which recipes are visible, not where the player is in the game,
     * and in practice outnumber real progression advancements by two orders of magnitude — enough
     * to push whole trees such as {@code minecraft:story/*} out of the budget.
     */
    private static boolean isRecipeUnlock(ResourceLocation id)
    {
        return id.getPath().startsWith("recipes/");
    }

    private static String namespaceOf(String id)
    {
        int separator = id.indexOf(':');
        return separator < 0 ? "" : id.substring(0, separator);
    }
}
