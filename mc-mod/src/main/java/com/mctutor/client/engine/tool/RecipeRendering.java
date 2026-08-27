package com.mctutor.client.engine.tool;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns recipes into the compact text the model reads.
 *
 * <p>One place for the format so every tool reads alike, and so the token cost of a recipe is
 * tuned once rather than in each tool.
 */
final class RecipeRendering
{
    private RecipeRendering()
    {
    }

    /**
     * @param header what this list is, without trailing punctuation
     * @param limit  entries to spell out before summarising the remainder
     */
    static String list(String header, List<RecipeRecord> recipes, int limit)
    {
        int shown = Math.min(limit, recipes.size());
        StringBuilder out = new StringBuilder(header)
                .append(" (showing ").append(shown)
                .append(" of ").append(recipes.size()).append("):");
        for (RecipeRecord recipe : recipes.subList(0, shown))
        {
            out.append("\n- ").append(line(recipe));
        }
        int omitted = recipes.size() - shown;
        if (omitted > 0)
        {
            out.append("\n(").append(omitted).append(" further recipes omitted)");
        }
        return out.toString();
    }

    static String line(RecipeRecord recipe)
    {
        return ingredients(recipe.ingredients()) + " -> " + recipe.resultCount() + "x "
                + recipe.resultId() + " [" + recipe.type() + "]";
    }

    /**
     * Collapses repeated slots into counts, so a shaped recipe reads
     * {@code 3x #minecraft:planks + 4x minecraft:cobblestone} instead of nine separate entries.
     * Tags keep the {@code #} prefix the model already knows from datapacks.
     */
    static String ingredients(List<IngredientRef> ingredients)
    {
        if (ingredients.isEmpty())
        {
            return "(no item inputs)";
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (IngredientRef ref : ingredients)
        {
            counts.merge(ref.isTag() ? "#" + ref.id() : ref.id(), 1, Integer::sum);
        }
        List<String> parts = new ArrayList<>(counts.size());
        counts.forEach((label, count) -> parts.add(count + "x " + label));
        return String.join(" + ", parts);
    }
}
