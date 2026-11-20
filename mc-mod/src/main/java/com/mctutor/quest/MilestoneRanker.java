package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Candidate milestones of one mod, best first: its dimensions and bosses, its advancements, and
 * its items ranked by reach. An item's reach is how many of the mod's own recipes take it,
 * weighted by its inverse document frequency over all recipes, so a mod's core component ranks
 * high while ingots and plates that every recipe takes sink. Machines (blocks with a block
 * entity) get a bonus, and so do end products built from crafted parts.
 */
public final class MilestoneRanker
{
    public static final int MAX_MILESTONES = 16;
    static final int MAX_DIMENSIONS = 2;
    static final int MAX_BOSSES = 3;
    static final int MAX_ADVANCEMENTS = 5;
    static final double MACHINE_BONUS = 3.0;
    /** Per crafted ingredient: an end product built from made parts (a jetpack) is a milestone too. */
    static final double END_PRODUCT = 0.5;
    private static final Set<String> COLORS = Set.of("white", "orange", "magenta", "light_blue", "yellow", "lime",
            "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    /** One possible quest before prerequisites are linked. */
    public record Candidate(QuestKind kind, String target, String title, String icon, double score, String detail,
                            List<String> sources)
    {
        public String questId(String modId)
        {
            return Quest.idFor(modId, kind, target);
        }
    }

    private MilestoneRanker()
    {
    }

    /** Every candidate for {@code modId}, best first within each group. */
    public static List<Candidate> candidates(PackInputs inputs, RecipeStats stats, String modId)
    {
        Map<String, String> names = itemNames(inputs);
        List<Candidate> out = new ArrayList<>();
        inputs.dimensions().stream().filter(d -> PackInputs.namespace(d).equals(modId)).sorted().forEach(d -> out.add(
                new Candidate(QuestKind.VISIT_DIMENSION, d, "Enter " + titleCase(PackInputs.path(d)), "minecraft:ender_eye",
                        100, "Travel to the " + titleCase(PackInputs.path(d)) + " dimension.", List.of("dimension:" + d))));
        inputs.bosses().stream().filter(b -> PackInputs.namespace(b.id()).equals(modId))
                .sorted(Comparator.comparing(PackInputs.EntityInfo::id)).forEach(b -> out.add(new Candidate(
                        QuestKind.KILL_ENTITY, b.id(), "Defeat " + b.name(), bossIcon(inputs, b.id()), 90,
                        "Defeat the " + b.name() + ".", List.of("entity:" + b.id()))));
        for (PackInputs.AdvancementInfo adv : inputs.advancements())
        {
            if (PackInputs.namespace(adv.id()).equals(modId) && adv.title() != null && !adv.title().isBlank())
            {
                out.add(new Candidate(QuestKind.ADVANCEMENT, adv.id(), adv.title(), adv.icon(), 50 - depth(inputs, adv),
                        adv.description() == null ? "" : adv.description(), List.of("advancement:" + adv.id())));
            }
        }
        out.addAll(rankItems(inputs, stats, modId, names));
        return out;
    }

    /** Item candidates of {@code modId} by score, colour variants folded into their best member. */
    public static List<Candidate> rankItems(PackInputs inputs, RecipeStats stats, String modId, Map<String, String> names)
    {
        Map<String, Integer> modUses = new HashMap<>();
        for (RecipeRecord recipe : inputs.recipes())
        {
            if (recipe.resultId() != null && PackInputs.namespace(recipe.resultId()).equals(modId))
            {
                stats.itemsUsed(recipe).forEach(item -> modUses.merge(item, 1, Integer::sum));
            }
        }
        Map<String, Candidate> byVariant = new LinkedHashMap<>();
        for (PackInputs.ItemInfo item : inputs.items())
        {
            if (!item.modId().equals(modId) || item.id().endsWith("_spawn_egg"))
            {
                continue;
            }
            int uses = modUses.getOrDefault(item.id(), 0);
            boolean made = !stats.producing(item.id()).isEmpty();
            double score = uses * stats.idf(item.id()) + (item.machine() && (made || uses > 0) ? MACHINE_BONUS : 0)
                    + (made ? 0.25 + END_PRODUCT * craftedInputs(item.id(), stats) : 0);
            if (score <= 0.25)
            {
                continue;
            }
            Candidate candidate = new Candidate(QuestKind.OBTAIN_ITEM, item.id(), item.name(), item.id(), score,
                    describe(item, stats, names), sources(item.id(), stats));
            byVariant.merge(variantKey(item.id()), candidate, (a, b) -> a.score() >= b.score() ? a : b);
        }
        List<Candidate> out = new ArrayList<>(byVariant.values());
        out.sort(Comparator.comparing(Candidate::score, Comparator.reverseOrder()).thenComparing(Candidate::target));
        return out;
    }

    /** The skeleton's pick: dimensions, bosses and the top advancements, then items to {@link #MAX_MILESTONES}. */
    public static List<Candidate> select(List<Candidate> candidates)
    {
        List<Candidate> out = new ArrayList<>();
        take(out, candidates, QuestKind.VISIT_DIMENSION, MAX_DIMENSIONS);
        take(out, candidates, QuestKind.KILL_ENTITY, MAX_BOSSES);
        take(out, candidates, QuestKind.ADVANCEMENT, MAX_ADVANCEMENTS);
        int room = MAX_MILESTONES - out.size();
        candidates.stream().filter(c -> c.kind() == QuestKind.OBTAIN_ITEM).limit(Math.max(0, room)).forEach(out::add);
        return out;
    }

    private static void take(List<Candidate> out, List<Candidate> all, QuestKind kind, int limit)
    {
        all.stream().filter(c -> c.kind() == kind).sorted(Comparator.comparing(Candidate::score, Comparator.reverseOrder()))
                .limit(limit).forEach(out::add);
    }

    static Map<String, String> itemNames(PackInputs inputs)
    {
        Map<String, String> names = new HashMap<>();
        inputs.items().forEach(i -> names.put(i.id(), i.name()));
        return names;
    }

    private static String describe(PackInputs.ItemInfo item, RecipeStats stats, Map<String, String> names)
    {
        List<RecipeRecord> recipes = stats.producing(item.id());
        String what = item.machine() ? "A machine from " + item.modId() + "." : "";
        if (recipes.isEmpty())
        {
            return (what + " No recipe makes it: find, mine, loot or trade for it.").trim();
        }
        RecipeRecord recipe = recipes.get(0);
        List<String> parts = new ArrayList<>();
        for (IngredientRef ingredient : recipe.ingredients())
        {
            String part = ingredient.isItem() ? names.getOrDefault(ingredient.id(), ingredient.id()) : "#" + ingredient.id();
            if (!parts.contains(part))
            {
                parts.add(part);
            }
        }
        String how = "minecraft:crafting".equals(recipe.type()) ? "Craft it" : "Make it with " + recipe.type();
        return (what + " " + how + (parts.isEmpty() ? "." : " from " + String.join(", ", parts) + ".")).trim();
    }

    /** Distinct ingredients of the item's first recipe that are themselves made by a recipe. */
    private static int craftedInputs(String itemId, RecipeStats stats)
    {
        RecipeRecord recipe = stats.producing(itemId).get(0);
        return (int) RecipeStats.directItems(recipe).stream().filter(i -> !i.equals(itemId) && !stats.producing(i).isEmpty())
                .count();
    }

    private static List<String> sources(String itemId, RecipeStats stats)
    {
        return stats.producing(itemId).stream().limit(2).map(r -> "recipe:" + r.id()).toList();
    }

    private static String variantKey(String itemId)
    {
        String path = PackInputs.path(itemId);
        for (String color : COLORS)
        {
            if (path.startsWith(color + "_") && !path.equals(color + "_"))
            {
                path = "*_" + path.substring(color.length() + 1);
                break;
            }
            if (path.endsWith("_" + color))
            {
                path = path.substring(0, path.length() - color.length()) + "*";
                break;
            }
        }
        return PackInputs.namespace(itemId) + ":" + path;
    }

    private static int depth(PackInputs inputs, PackInputs.AdvancementInfo adv)
    {
        Map<String, String> parent = new HashMap<>();
        inputs.advancements().forEach(a -> parent.put(a.id(), a.parent()));
        int depth = 0;
        String at = adv.parent();
        while (at != null && depth < 20)
        {
            depth++;
            at = parent.get(at);
        }
        return depth;
    }

    private static String bossIcon(PackInputs inputs, String entityId)
    {
        String egg = entityId + "_spawn_egg";
        return inputs.items().stream().anyMatch(i -> i.id().equals(egg)) ? egg : "minecraft:wither_skeleton_skull";
    }

    static String titleCase(String path)
    {
        StringBuilder out = new StringBuilder();
        for (String word : path.split("[_/]"))
        {
            if (!word.isEmpty())
            {
                out.append(out.length() == 0 ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT))
                        .append(word.substring(1));
            }
        }
        return out.toString();
    }
}
