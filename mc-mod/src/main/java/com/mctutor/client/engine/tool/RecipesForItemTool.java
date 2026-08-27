package com.mctutor.client.engine.tool;

import com.google.gson.JsonObject;
import com.mctutor.client.knowledge.KnowledgeIndex;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.List;
import java.util.Objects;

/**
 * Answers "how do I make this?" by listing the recipes that produce an item.
 */
public final class RecipesForItemTool implements LlmTool
{
    /** Exposed so callers can match on it at compile time instead of repeating the literal. */
    public static final String NAME = "get_recipes_for_item";

    private static final String ARG_ITEM_ID = "item_id";

    /**
     * Most items have one or two producers; the cap only stops a pathological entry from
     * flooding the prompt and eating the latency budget.
     */
    private static final int MAX_RECIPES = 6;

    private final KnowledgeIndex index;

    public RecipesForItemTool(KnowledgeIndex index)
    {
        this.index = Objects.requireNonNull(index, "index");
    }

    @Override
    public String name()
    {
        return NAME;
    }

    @Override
    public String description()
    {
        return "List the recipes that produce a given item in the modpack the player is running "
                + "right now. Call this before describing how to craft or obtain an item: modpacks "
                + "routinely replace vanilla recipes, so answering from memory is unreliable. "
                + "Returns one level only: it shows the immediate ingredients but not where those "
                + "ingredients themselves come from. Use get_recipe_chain instead when the player "
                + "needs the materials resolved further down.";
    }

    @Override
    public JsonObject parametersSchema()
    {
        return ItemIds.singleItemSchema(ARG_ITEM_ID);
    }

    @Override
    public ToolResult execute(JsonObject arguments)
    {
        String raw = ItemIds.read(arguments, ARG_ITEM_ID);
        if (raw == null)
        {
            return ItemIds.missing(ARG_ITEM_ID);
        }
        if (ItemIds.looksLikeTag(raw))
        {
            return ItemIds.tagRejected(ARG_ITEM_ID, raw);
        }
        String itemId = ItemIds.normalize(raw);
        if (itemId == null)
        {
            return ItemIds.malformed(ARG_ITEM_ID, raw);
        }

        List<RecipeRecord> producers = index.recipesByResult(itemId);
        if (producers.isEmpty())
        {
            return ItemIds.isKnown(index, itemId)
                    ? ToolResult.notFound("No recipe produces " + itemId + " in this modpack. The "
                            + "item exists, so it must be obtained another way: world generation, "
                            + "a mob drop, or loot.")
                    : ItemIds.unknownItem(itemId);
        }
        return ToolResult.ok("recipe:" + itemId,
                RecipeRendering.list("Recipes producing " + itemId, producers, MAX_RECIPES));
    }
}
