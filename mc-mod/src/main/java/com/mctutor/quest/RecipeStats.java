package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;
import com.mctutor.client.knowledge.TagRecord;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Counts over the recipe list that the edge and milestone rules share: which items each recipe
 * uses (tags expanded), how many recipes use an item, and which recipes produce it.
 */
final class RecipeStats
{
    final int totalRecipes;
    private final Map<String, List<String>> tagMembers = new HashMap<>();
    private final Map<String, Integer> globalUses = new HashMap<>();
    private final Map<String, List<RecipeRecord>> byResult = new HashMap<>();
    private final Map<String, java.util.Set<String>> madeFrom = new HashMap<>();

    RecipeStats(List<RecipeRecord> recipes, List<TagRecord> tags)
    {
        for (TagRecord tag : tags)
        {
            if (TagRecord.REGISTRY_ITEM.equals(tag.registry()))
            {
                tagMembers.put(tag.id(), tag.members());
            }
        }
        totalRecipes = recipes.size();
        for (RecipeRecord recipe : recipes)
        {
            for (String item : itemsUsed(recipe))
            {
                globalUses.merge(item, 1, Integer::sum);
                if (recipe.resultId() != null && !recipe.resultId().equals(item))
                {
                    madeFrom.computeIfAbsent(item, k -> new java.util.LinkedHashSet<>()).add(recipe.resultId());
                }
            }
            if (recipe.resultId() != null)
            {
                byResult.computeIfAbsent(recipe.resultId(), k -> new java.util.ArrayList<>()).add(recipe);
            }
        }
    }

    /** Distinct item ids a recipe takes, with tag ingredients expanded to their members. */
    Set<String> itemsUsed(RecipeRecord recipe)
    {
        Set<String> out = new HashSet<>();
        for (IngredientRef ingredient : recipe.ingredients())
        {
            if (ingredient.isItem())
            {
                out.add(ingredient.id());
            }
            else
            {
                out.addAll(tagMembers.getOrDefault(ingredient.id(), List.of()));
            }
        }
        return out;
    }

    /** Item ids a recipe names directly (not through a tag). */
    static Set<String> directItems(RecipeRecord recipe)
    {
        Set<String> out = new HashSet<>();
        for (IngredientRef ingredient : recipe.ingredients())
        {
            if (ingredient.isItem())
            {
                out.add(ingredient.id());
            }
        }
        return out;
    }

    List<String> tagMembers(String tagId)
    {
        return tagMembers.getOrDefault(tagId, List.of());
    }

    int globalUses(String itemId)
    {
        return globalUses.getOrDefault(itemId, 0);
    }

    /** Distinct items made by recipes that take {@code itemId}, in recipe order. */
    java.util.Set<String> madeFrom(String itemId)
    {
        return madeFrom.getOrDefault(itemId, java.util.Set.of());
    }

    List<RecipeRecord> producing(String itemId)
    {
        return byResult.getOrDefault(itemId, List.of());
    }

    /**
     * Inverse document frequency of an item over all recipes: high for items few recipes use,
     * near zero for ingots and plates that nearly every recipe takes.
     */
    double idf(String itemId)
    {
        return Math.log((totalRecipes + 1.0) / (globalUses(itemId) + 1.0));
    }
}
