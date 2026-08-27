package com.mctutor.client.engine.tool;

import com.google.gson.JsonObject;
import com.mctutor.client.knowledge.KnowledgeIndex;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.List;
import java.util.Objects;

/**
 * Answers "what can I do with this?" by listing the recipes that consume an item.
 *
 * <p>The index already folds in recipes that ask for a tag the item belongs to, so a question
 * about cobblestone also finds the recipes written against {@code #forge:cobblestone}.
 */
public final class UsesOfItemTool implements LlmTool
{
    /** Exposed so callers can match on it at compile time instead of repeating the literal. */
    public static final String NAME = "get_uses_of_item";

    private static final String ARG_ITEM_ID = "item_id";

    /**
     * Reverse lookups are the ones that explode: a common material like cobblestone feeds
     * hundreds of recipes, and the whole list would swamp the prompt without helping.
     */
    private static final int MAX_RECIPES = 12;

    private final KnowledgeIndex index;

    public UsesOfItemTool(KnowledgeIndex index)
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
        return "List the recipes that consume a given item as a material in the modpack the "
                + "player is running right now, including recipes that ask for a tag the item "
                + "belongs to. Call this to suggest what the player could build from something "
                + "they already have.";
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

        List<RecipeRecord> consumers = index.recipesByIngredient(itemId);
        if (consumers.isEmpty())
        {
            return ItemIds.isKnown(index, itemId)
                    ? ToolResult.notFound("No recipe in this modpack uses " + itemId
                            + " as a material. It is an end product or a decorative block.")
                    : ItemIds.unknownItem(itemId);
        }
        return ToolResult.ok("uses:" + itemId,
                RecipeRendering.list("Recipes using " + itemId, consumers, MAX_RECIPES));
    }
}
