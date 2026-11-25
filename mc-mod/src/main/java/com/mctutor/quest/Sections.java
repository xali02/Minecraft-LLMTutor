package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits a large chapter into views a player can read. Advancements group by their branch of the
 * mod's advancement tree (the advancement just below the root); items group by the machine or
 * recipe type that makes them ("Pressing", "Crafting"), or "Gathering" when nothing makes them;
 * dimensions and bosses form "Exploration". Groups below {@link #SECTION_MIN} merge into
 * {@link Chapter#MORE}; groups above {@link #SECTION_MAX} are cut in prerequisite order.
 */
public final class Sections
{
    public static final int SECTION_MIN = 3;
    public static final int SECTION_MAX = 20;

    private Sections()
    {
    }

    /** Sections for {@code quests}; empty when the chapter fits one view. */
    public static List<Chapter.Section> assign(List<Quest> quests, PackInputs inputs, RecipeStats stats)
    {
        if (quests.size() <= SECTION_MAX)
        {
            return List.of();
        }
        Map<String, PackInputs.AdvancementInfo> advancements = new HashMap<>();
        inputs.advancements().forEach(a -> advancements.put(a.id(), a));
        Map<String, List<String>> groups = new LinkedHashMap<>();
        List<Quest> advancementQuests = new ArrayList<>();
        for (Quest quest : quests)
        {
            if (quest.kind() == QuestKind.ADVANCEMENT)
            {
                advancementQuests.add(quest);
            }
            else
            {
                groups.computeIfAbsent(groupOf(quest, advancements, stats), k -> new ArrayList<>()).add(quest.id());
            }
        }
        groups.putAll(advancementGroups(advancementQuests, advancements));
        List<String> more = new ArrayList<>();
        Map<String, Integer> depth = PrerequisiteGraph.depths(quests);
        List<Chapter.Section> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> group : groups.entrySet())
        {
            List<String> ids = new ArrayList<>(group.getValue());
            if (ids.size() < SECTION_MIN)
            {
                more.addAll(ids);
                continue;
            }
            ids.sort(Comparator.comparing(id -> depth.getOrDefault(id, 0)));
            int parts = (ids.size() + SECTION_MAX - 1) / SECTION_MAX;
            int each = (ids.size() + parts - 1) / parts;
            for (int p = 0; p < parts; p++)
            {
                List<String> slice = ids.subList(p * each, Math.min(ids.size(), (p + 1) * each));
                out.add(new Chapter.Section(parts == 1 ? group.getKey() : group.getKey() + " " + (p + 1), slice));
            }
        }
        for (int start = 0; start < more.size(); start += SECTION_MAX)
        {
            List<String> slice = more.subList(start, Math.min(more.size(), start + SECTION_MAX));
            out.add(new Chapter.Section(more.size() > SECTION_MAX ? Chapter.MORE + " " + (start / SECTION_MAX + 1)
                    : Chapter.MORE, slice));
        }
        return out;
    }

    /**
     * Advancement quests by branch: the ancestor just below the root names the group. A group
     * larger than {@link #SECTION_MAX} is split again one level deeper, so a mod whose whole tree
     * hangs off one advancement still gets one section per sub-branch.
     */
    static Map<String, List<String>> advancementGroups(List<Quest> quests, Map<String, PackInputs.AdvancementInfo> advancements)
    {
        Map<String, List<String>> paths = new HashMap<>();
        for (Quest quest : quests)
        {
            List<String> path = new ArrayList<>();
            PackInputs.AdvancementInfo at = advancements.get(quest.target().id());
            for (int guard = 0; at != null && guard < 64; guard++)
            {
                path.add(0, at.id());
                at = at.parent() == null ? null : advancements.get(at.parent());
            }
            paths.put(quest.id(), path);
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        split(quests.stream().map(Quest::id).toList(), 1, paths, advancements, out, "Getting started");
        return out;
    }

    private static void split(List<String> ids, int level, Map<String, List<String>> paths,
                              Map<String, PackInputs.AdvancementInfo> advancements, Map<String, List<String>> out, String here)
    {
        Map<String, List<String>> byNode = new LinkedHashMap<>();
        for (String id : ids)
        {
            List<String> path = paths.get(id);
            String key = path.size() > level ? path.get(level) : "";
            byNode.computeIfAbsent(key, k -> new ArrayList<>()).add(id);
        }
        for (Map.Entry<String, List<String>> entry : byNode.entrySet())
        {
            String name = entry.getKey().isEmpty() ? here : titleOf(entry.getKey(), advancements);
            if (!entry.getKey().isEmpty() && entry.getValue().size() > SECTION_MAX && level < 12)
            {
                split(entry.getValue(), level + 1, paths, advancements, out, name);
            }
            else
            {
                out.computeIfAbsent(name, k -> new ArrayList<>()).addAll(entry.getValue());
            }
        }
    }

    private static String titleOf(String id, Map<String, PackInputs.AdvancementInfo> advancements)
    {
        PackInputs.AdvancementInfo info = advancements.get(id);
        return info == null || info.title() == null ? MilestoneRanker.titleCase(PackInputs.path(id)) : info.title();
    }

    static String groupOf(Quest quest, Map<String, PackInputs.AdvancementInfo> advancements, RecipeStats stats)
    {
        return switch (quest.kind())
        {
            case VISIT_DIMENSION, KILL_ENTITY -> "Exploration";
            case ADVANCEMENT -> branch(quest.target().id(), advancements);
            case OBTAIN_ITEM, CRAFT_ITEM ->
            {
                List<RecipeRecord> recipes = stats.producing(quest.target().id());
                yield recipes.isEmpty() ? "Gathering" : recipeGroup(recipes.get(0).type());
            }
            default -> Chapter.MORE;
        };
    }

    static String recipeGroup(String type)
    {
        return switch (type)
        {
            case "minecraft:crafting" -> "Crafting";
            case "minecraft:smelting", "minecraft:blasting", "minecraft:smoking", "minecraft:campfire_cooking" -> "Smelting";
            default -> MilestoneRanker.titleCase(PackInputs.path(type).replace("_recipe", ""));
        };
    }

    /** The title of the advancement just below the root on the way to {@code id}; the root itself starts the mod. */
    static String branch(String id, Map<String, PackInputs.AdvancementInfo> advancements)
    {
        PackInputs.AdvancementInfo at = advancements.get(id);
        if (at == null || at.parent() == null)
        {
            return "Getting started";
        }
        for (int guard = 0; guard < 64; guard++)
        {
            PackInputs.AdvancementInfo parent = advancements.get(at.parent());
            if (parent == null || parent.parent() == null)
            {
                return at.title() == null ? "Advancements" : at.title();
            }
            at = parent;
        }
        return "Advancements";
    }
}
