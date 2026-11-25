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
    /** Items per chapter: this factor times the square root of the mod's qualifying items. */
    public static final double ITEM_FACTOR = 2.5;
    /** A chapter gets at least this many quests when the mod has them. */
    public static final int MIN_QUESTS = 8;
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
        return candidates(inputs, stats, modId, Set.of());
    }

    /** @param mentioned item ids the mod's guides name; they score {@link #GUIDE_BONUS} higher */
    public static List<Candidate> candidates(PackInputs inputs, RecipeStats stats, String modId, Set<String> mentioned)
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
                out.add(new Candidate(QuestKind.ADVANCEMENT, adv.id(), adv.title(), adv.icon(),
                        ("challenge".equals(adv.frame()) || adv.id().contains(":challenge/") ? 20 : 50) - depth(inputs, adv),
                        adv.description() == null ? "" : adv.description(), List.of("advancement:" + adv.id())));
            }
        }
        out.addAll(rankItems(inputs, stats, modId, names, mentioned));
        return out;
    }

    /** Recipe results that are shape variants of a block, not milestones of their own. */
    static final List<String> DECOR = List.of("_stairs", "_slab", "_wall", "_fence", "_fence_gate", "_pane", "_door",
            "_trapdoor", "_button", "_pressure_plate", "_sign", "_hanging_sign", "_carpet", "_banner", "_bed", "_pillar");
    /** An item with this score qualifies; lower ones only fill a chapter up to {@link #MIN_QUESTS}. */
    static final double FILL_SCORE = 1.0;
    /** Added to the score of an item the mod's guides name. */
    static final double GUIDE_BONUS = 2.0;
    /** Items picked per family of ids sharing a first or last word, before it grows with the chapter. */
    static final int FAMILY_CAP = 2;

    static boolean decorative(String itemId)
    {
        String path = PackInputs.path(itemId);
        return DECOR.stream().anyMatch(path::endsWith);
    }

    /** Stonecutter variants and shape variants never count as a use or a milestone. */
    private static boolean decorative(RecipeRecord recipe)
    {
        return "minecraft:stonecutting".equals(recipe.type()) || decorative(recipe.resultId());
    }

    /**
     * Item candidates of {@code modId} by score. Reach is how many of the mod's recipes use the
     * item, times the share of all its uses that are in this mod, so an item every mod takes
     * sinks. Colour variants, and leaf variants with the same last word (mossy and sandy
     * waystones), fold into their best member.
     */
    public static List<Candidate> rankItems(PackInputs inputs, RecipeStats stats, String modId, Map<String, String> names)
    {
        return rankItems(inputs, stats, modId, names, Set.of());
    }

    /**
     * As {@link #rankItems(PackInputs, RecipeStats, String, Map)}; an item the mod's guides name
     * (written from its wiki) scores {@link #GUIDE_BONUS} higher, so what the wiki teaches wins over
     * what recipes merely list.
     */
    public static List<Candidate> rankItems(PackInputs inputs, RecipeStats stats, String modId, Map<String, String> names,
                                            Set<String> mentioned)
    {
        Map<String, Integer> modUses = new HashMap<>();
        for (RecipeRecord recipe : inputs.recipes())
        {
            if (recipe.resultId() != null && PackInputs.namespace(recipe.resultId()).equals(modId) && !decorative(recipe))
            {
                // Recolouring a seat into another seat is not a use of the seat.
                String family = variantKey(recipe.resultId());
                stats.itemsUsed(recipe).stream().filter(item -> !variantKey(item).equals(family))
                        .forEach(item -> modUses.merge(item, 1, Integer::sum));
            }
        }
        Map<String, Candidate> byVariant = new LinkedHashMap<>();
        List<Candidate> leaves = new ArrayList<>();
        for (PackInputs.ItemInfo item : inputs.items())
        {
            if (!item.modId().equals(modId) || item.id().endsWith("_spawn_egg") || decorative(item.id())
                    || (!stats.producing(item.id()).isEmpty() && stats.producing(item.id()).stream().allMatch(MilestoneRanker::decorative)))
            {
                continue;
            }
            int uses = modUses.getOrDefault(item.id(), 0);
            boolean made = !stats.producing(item.id()).isEmpty();
            double reach = uses < 2 ? 0 : uses * (uses / (double) Math.max(uses, stats.globalUses(item.id())));
            double score = reach + (item.machine() && (made || uses > 0) ? MACHINE_BONUS : 0)
                    + (made ? 0.25 + END_PRODUCT * craftedInputs(item.id(), stats) : 0)
                    + (mentioned.contains(item.id()) ? GUIDE_BONUS : 0);
            if (score <= 0.25)
            {
                continue;
            }
            Candidate candidate = new Candidate(QuestKind.OBTAIN_ITEM, item.id(), item.name(), item.id(), score,
                    describe(item, stats, names), sources(item.id(), stats));
            if (uses < 2 && !item.machine())
            {
                leaves.add(candidate);
            }
            else
            {
                byVariant.merge(variantKey(item.id()), candidate, MilestoneRanker::better);
            }
        }
        List<Candidate> out = new ArrayList<>(byVariant.values());
        Map<String, Candidate> leafVariants = new LinkedHashMap<>();
        leaves.forEach(c -> leafVariants.merge(variantKey(c.target()), c, MilestoneRanker::better));
        out.addAll(foldLeaves(new ArrayList<>(leafVariants.values())));
        out.sort(Comparator.comparing(Candidate::score, Comparator.reverseOrder()).thenComparing(Candidate::target));
        return out;
    }

    /**
     * How many items a mod with {@code qualifying} items (score at least {@link #FILL_SCORE},
     * variants folded) gets: {@link #ITEM_FACTOR} times the square root, so a mod with 9 core
     * items gets 8 and one with 400 gets 50. Growth slows with size, so a huge mod gets a long
     * chapter split into sections rather than every item it adds.
     */
    public static int itemCount(int qualifying)
    {
        return Math.min(qualifying, (int) Math.ceil(ITEM_FACTOR * Math.sqrt(qualifying)));
    }

    /**
     * The skeleton's pick, by rule rather than a fixed cap: every dimension, boss and
     * advancement of the mod (challenges: the square root of their number), then
     * {@link #itemCount} items, best first, with at most a few items per family of ids sharing
     * a first or last word. A small mod is topped up to {@link #MIN_QUESTS} with lower items.
     */
    public static List<Candidate> select(List<Candidate> candidates)
    {
        List<Candidate> out = new ArrayList<>();
        take(out, candidates, QuestKind.VISIT_DIMENSION, Integer.MAX_VALUE);
        take(out, candidates, QuestKind.KILL_ENTITY, Integer.MAX_VALUE);
        List<Candidate> advancements = candidates.stream().filter(c -> c.kind() == QuestKind.ADVANCEMENT).toList();
        List<Candidate> challenges = advancements.stream().filter(MilestoneRanker::challenge).toList();
        advancements.stream().filter(c -> !challenge(c)).forEach(out::add);
        challenges.stream().sorted(Comparator.comparing(Candidate::score, Comparator.reverseOrder()))
                .limit((long) Math.ceil(Math.sqrt(challenges.size()))).forEach(out::add);
        // An advancement already asks for the item it shows.
        java.util.Set<String> shown = new java.util.HashSet<>();
        out.stream().filter(c -> c.kind() == QuestKind.ADVANCEMENT).forEach(c -> shown.add(c.icon()));
        List<Candidate> items = candidates.stream().filter(c -> c.kind() == QuestKind.OBTAIN_ITEM)
                .filter(c -> !shown.contains(c.target())).toList();
        long qualifying = items.stream().filter(c -> c.score() >= FILL_SCORE).count();
        int wanted = itemCount((int) qualifying);
        int familyCap = FAMILY_CAP + wanted / 15;
        Map<String, Integer> families = new HashMap<>();
        List<Candidate> diverse = new ArrayList<>();
        for (Candidate c : items)
        {
            String[] words = PackInputs.path(variantKey(c.target())).split("_");
            String last = "last:" + words[words.length - 1];
            String first = words.length > 1 ? "first:" + words[0] : null;
            if (families.getOrDefault(last, 0) < familyCap && (first == null || families.getOrDefault(first, 0) < familyCap))
            {
                diverse.add(c);
                families.merge(last, 1, Integer::sum);
                if (first != null)
                {
                    families.merge(first, 1, Integer::sum);
                }
            }
        }
        diverse.stream().filter(c -> c.score() >= FILL_SCORE).limit(wanted).forEach(out::add);
        diverse.stream().filter(c -> c.score() < FILL_SCORE).limit(Math.max(0, MIN_QUESTS - out.size())).forEach(out::add);
        return out;
    }

    /** Challenge advancements are scored below every task and goal of the same depth. */
    static boolean challenge(Candidate c)
    {
        return c.kind() == QuestKind.ADVANCEMENT && c.score() < 30;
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

    /** Wood types: an oak and a birch cabinet are one family. */
    private static final Set<String> WOODS = Set.of("oak", "spruce", "birch", "jungle", "acacia", "darkoak", "mangrove",
            "cherry", "bamboo", "crimson", "warped");

    /** The item id with colour and wood words removed: red and blue seats, oak and birch cabinets are one family. */
    static String variantKey(String itemId)
    {
        String path = PackInputs.path(itemId).replace("light_blue", "lightblue").replace("light_gray", "lightgray")
                .replace("dark_oak", "darkoak");
        List<String> kept = new ArrayList<>();
        for (String word : path.split("_"))
        {
            if (!COLORS.contains(word) && !WOODS.contains(word) && !word.equals("lightblue") && !word.equals("lightgray"))
            {
                kept.add(word);
            }
        }
        return PackInputs.namespace(itemId) + ":" + (kept.isEmpty() ? path : String.join("_", kept));
    }

    /**
     * Folds leaf items (used by no other recipe of the mod) into families sharing their last
     * word (mossy and sandy waystones), then families sharing their first word (every floating
     * flower), keeping the best-scored member of each.
     */
    static List<Candidate> foldLeaves(List<Candidate> leaves)
    {
        Map<String, Candidate> byLast = new LinkedHashMap<>();
        for (Candidate c : leaves)
        {
            String[] words = PackInputs.path(variantKey(c.target())).split("_");
            byLast.merge(words[words.length - 1], c, MilestoneRanker::better);
        }
        Map<String, Candidate> byFirst = new LinkedHashMap<>();
        for (Candidate c : byLast.values())
        {
            String[] words = PackInputs.path(variantKey(c.target())).split("_");
            byFirst.merge(words.length > 1 ? words[0] + "_" : PackInputs.path(c.target()), c, MilestoneRanker::better);
        }
        return new ArrayList<>(byFirst.values());
    }

    private static Candidate better(Candidate a, Candidate b)
    {
        int byScore = Double.compare(a.score(), b.score());
        return byScore != 0 ? (byScore > 0 ? a : b) : (a.target().compareTo(b.target()) <= 0 ? a : b);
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
