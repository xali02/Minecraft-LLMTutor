package com.mctutor.client.knowledge;

import java.util.List;

/**
 * Bounded backward walk from a result item through producing recipes.
 *
 * @param truncated {@code true} when a depth, per-item, or total-recipe cap fired
 */
public record RecipeChain(
        String target,
        int depthReached,
        boolean truncated,
        List<RecipeRecord> recipes)
{
    public RecipeChain
    {
        if (target == null || target.isBlank())
        {
            throw new IllegalArgumentException("target must not be blank");
        }
        if (depthReached < 0)
        {
            throw new IllegalArgumentException("depthReached must be >= 0");
        }
        recipes = recipes == null ? List.of() : List.copyOf(recipes);
    }
}
