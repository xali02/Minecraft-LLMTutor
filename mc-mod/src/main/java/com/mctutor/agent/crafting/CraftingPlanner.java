package com.mctutor.agent.crafting;

import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * FindRecipe + CheckCraftingRequirements + multi-step production chains. Works on the live
 * RecipeManager, so modded crafting recipes are planned the same way as vanilla ones. It simulates
 * the inventory while planning: each operation consumes what earlier ones produced, so the plan
 * is only returned when it can really be executed with what the companion holds.
 */
public final class CraftingPlanner
{
    public static final int MAX_DEPTH = 5;

    /** One crafting operation: run {@code recipe} {@code times} times. */
    public record CraftOp(CraftingRecipe recipe, int times, Item output, int outputPerCraft)
    {
        public boolean needsTable()
        {
            return !recipe.canCraftInDimensions(2, 2);
        }
    }

    /** {@code after} is the simulated inventory once every op has run. */
    public record Plan(List<CraftOp> ops, Map<Item, Integer> missing, Map<Item, Integer> after)
    {
        public boolean feasible()
        {
            return missing.isEmpty();
        }

        public boolean needsTable()
        {
            return ops.stream().anyMatch(CraftOp::needsTable);
        }
    }

    private final RecipeManager recipes;
    private final RegistryAccess access;

    public CraftingPlanner(RecipeManager recipes, RegistryAccess access)
    {
        this.recipes = recipes;
        this.access = access;
    }

    /** All crafting recipes producing {@code item}, the simplest (fewest ingredients) first. */
    public List<CraftingRecipe> recipesFor(Item item)
    {
        List<CraftingRecipe> found = new ArrayList<>();
        for (CraftingRecipe recipe : recipes.getAllRecipesFor(RecipeType.CRAFTING))
        {
            ItemStack result = recipe.getResultItem(access);
            if (!result.isEmpty() && result.is(item) && !recipe.isSpecial() && !recipe.getIngredients().isEmpty())
            {
                found.add(recipe);
            }
        }
        found.sort((a, b) -> Long.compare(nonEmpty(a.getIngredients()), nonEmpty(b.getIngredients())));
        return found;
    }

    /** Plans how to end up with {@code count} more of {@code item} from {@code inventory}. */
    public Plan plan(Item item, int count, Map<Item, Integer> inventory)
    {
        Map<Item, Integer> sim = new HashMap<>(inventory);
        List<CraftOp> ops = new ArrayList<>();
        Map<Item, Integer> missing = new LinkedHashMap<>();
        int before = sim.getOrDefault(item, 0);
        produce(item, before + count, sim, ops, missing, 0);
        return new Plan(List.copyOf(ops), Map.copyOf(missing), Map.copyOf(sim));
    }

    /** Ensures {@code sim} holds at least {@code target} of {@code item}, appending ops. */
    private boolean produce(Item item, int target, Map<Item, Integer> sim, List<CraftOp> ops,
                            Map<Item, Integer> missing, int depth)
    {
        int have = sim.getOrDefault(item, 0);
        if (have >= target)
        {
            return true;
        }
        if (depth >= MAX_DEPTH)
        {
            missing.merge(item, target - have, Integer::sum);
            return false;
        }
        Map<Item, Integer> firstMissing = null;
        for (CraftingRecipe recipe : recipesFor(item))
        {
            if (reversible(recipe, item, sim))
            {
                continue;
            }
            int per = recipe.getResultItem(access).getCount();
            int times = (int) Math.ceil((target - have) / (double) per);
            Map<Item, Integer> trial = new HashMap<>(sim);
            List<CraftOp> trialOps = new ArrayList<>(ops);
            Map<Item, Integer> trialMissing = new LinkedHashMap<>();
            if (consumeIngredients(recipe, times, trial, trialOps, trialMissing, depth))
            {
                trial.merge(item, per * times, Integer::sum);
                trialOps.add(new CraftOp(recipe, times, item, per));
                sim.clear();
                sim.putAll(trial);
                ops.clear();
                ops.addAll(trialOps);
                return true;
            }
            // Report the smallest shortfall: 1 log for sticks beats 4 bamboo.
            if (!trialMissing.isEmpty() && (firstMissing == null || firstMissing.isEmpty() || total(trialMissing) < total(firstMissing))
                    || firstMissing == null)
            {
                firstMissing = trialMissing;
            }
        }
        if (firstMissing != null && !firstMissing.isEmpty())
        {
            // Report the raw materials the cheapest recipe lacks, not the intermediate item.
            firstMissing.forEach((raw, n) -> missing.merge(raw, n, Integer::sum));
        }
        else
        {
            missing.merge(item, target - have, Integer::sum);
        }
        return false;
    }

    /**
     * True for a recipe that only repacks: an ingredient is itself crafted from {@code item}
     * (ingots from a storage block or from nuggets). Following it loops, so it is skipped unless
     * that ingredient is already held; the item then counts as a raw material.
     */
    private static int total(Map<Item, Integer> items)
    {
        return items.values().stream().mapToInt(Integer::intValue).sum();
    }

    private boolean reversible(CraftingRecipe recipe, Item item, Map<Item, Integer> sim)
    {
        for (Ingredient ingredient : recipe.getIngredients())
        {
            if (ingredient.isEmpty())
            {
                continue;
            }
            for (ItemStack option : ingredient.getItems())
            {
                if (sim.getOrDefault(option.getItem(), 0) > 0)
                {
                    return false;
                }
            }
            for (ItemStack option : ingredient.getItems())
            {
                for (CraftingRecipe back : recipesFor(option.getItem()))
                {
                    if (back.getIngredients().stream().anyMatch(i -> !i.isEmpty() && i.test(new ItemStack(item))))
                    {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean consumeIngredients(CraftingRecipe recipe, int times, Map<Item, Integer> sim, List<CraftOp> ops,
                                       Map<Item, Integer> missing, int depth)
    {
        // Group identical ingredient slots (e.g. 3 planks) so they are produced in one go.
        Map<Ingredient, Integer> needs = new LinkedHashMap<>();
        outer:
        for (Ingredient ingredient : recipe.getIngredients())
        {
            if (ingredient.isEmpty())
            {
                continue;
            }
            for (Map.Entry<Ingredient, Integer> entry : needs.entrySet())
            {
                if (sameOptions(entry.getKey(), ingredient))
                {
                    entry.setValue(entry.getValue() + 1);
                    continue outer;
                }
            }
            needs.put(ingredient, 1);
        }
        for (Map.Entry<Ingredient, Integer> need : needs.entrySet())
        {
            int amount = need.getValue() * times;
            Optional<Item> option = choose(need.getKey(), amount, sim);
            if (option.isEmpty())
            {
                return false;
            }
            Item chosen = option.get();
            if (!produce(chosen, amount, sim, ops, missing, depth + 1))
            {
                return false;
            }
            sim.merge(chosen, -amount, Integer::sum);
        }
        return true;
    }

    /** Prefers an option already held in full, then one that is partly held, then a craftable one. */
    private Optional<Item> choose(Ingredient ingredient, int amount, Map<Item, Integer> sim)
    {
        ItemStack[] options = ingredient.getItems();
        Item best = null;
        int bestHeld = -1;
        for (ItemStack option : options)
        {
            int held = sim.getOrDefault(option.getItem(), 0);
            if (held >= amount)
            {
                return Optional.of(option.getItem());
            }
            if (held > bestHeld)
            {
                bestHeld = held;
                best = option.getItem();
            }
        }
        if (bestHeld > 0)
        {
            return Optional.ofNullable(best);
        }
        for (ItemStack option : options)
        {
            if (!recipesFor(option.getItem()).isEmpty() && canReach(option.getItem(), sim, 2))
            {
                return Optional.of(option.getItem());
            }
        }
        return options.length == 0 ? Optional.empty() : Optional.of(options[0].getItem());
    }

    /** Cheap look-ahead: can this item be crafted from something held within {@code depth} steps? */
    private boolean canReach(Item item, Map<Item, Integer> sim, int depth)
    {
        if (sim.getOrDefault(item, 0) > 0)
        {
            return true;
        }
        if (depth == 0)
        {
            return false;
        }
        for (CraftingRecipe recipe : recipesFor(item))
        {
            boolean all = true;
            for (Ingredient ingredient : recipe.getIngredients())
            {
                if (ingredient.isEmpty())
                {
                    continue;
                }
                boolean any = false;
                for (ItemStack option : ingredient.getItems())
                {
                    if (canReach(option.getItem(), sim, depth - 1))
                    {
                        any = true;
                        break;
                    }
                }
                all &= any;
            }
            if (all)
            {
                return true;
            }
        }
        return false;
    }

    static boolean sameOptions(Ingredient a, Ingredient b)
    {
        ItemStack[] x = a.getItems();
        ItemStack[] y = b.getItems();
        if (x.length != y.length)
        {
            return false;
        }
        for (int i = 0; i < x.length; i++)
        {
            if (!x[i].is(y[i].getItem()))
            {
                return false;
            }
        }
        return true;
    }

    private static long nonEmpty(NonNullList<Ingredient> ingredients)
    {
        return ingredients.stream().filter(i -> !i.isEmpty()).count();
    }
}
