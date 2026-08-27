package com.mctutor.client.engine.tool;

import com.google.gson.JsonObject;
import com.mctutor.client.knowledge.KnowledgeIndex;
import com.mctutor.client.knowledge.RecipeChain;

import java.util.Objects;

/**
 * Answers "what do I need for this, all the way down?" in a single call.
 *
 * <p>Exists so the model does not have to walk the tree itself with one
 * {@code get_recipes_for_item} call per intermediate: that would burn several rounds on what the
 * index resolves in one bounded traversal.
 *
 * <p>Depth is deliberately not a parameter. The index already caps the walk, and letting the
 * model pick would only give it a way to blow the prompt budget.
 */
public final class RecipeChainTool implements LlmTool
{
    /** Exposed so callers can match on it at compile time instead of repeating the literal. */
    public static final String NAME = "get_recipe_chain";

    private static final String ARG_ITEM_ID = "item_id";

    /** Matches the index's own ceiling, so the chain is never truncated twice over. */
    private static final int MAX_RECIPES = KnowledgeIndex.DEFAULT_MAX_RECIPES;

    private final KnowledgeIndex index;

    public RecipeChainTool(KnowledgeIndex index)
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
        return "Resolve the complete crafting dependency chain for an item in the modpack the "
                + "player is running right now: the recipes that produce it, then the recipes that "
                + "produce those materials, and so on to a bounded depth. Use this whenever the "
                + "player asks for a full or complete material list, what an item needs in total, "
                + "what it takes to build something from scratch, or how to get there starting "
                + "from raw resources. A single call replaces walking the tree with many "
                + "get_recipes_for_item calls, so reach for it first on any question about more "
                + "than one crafting step. Tag ingredients are left unexpanded.";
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

        RecipeChain chain = index.recipeChain(itemId);
        if (chain.recipes().isEmpty())
        {
            return ItemIds.isKnown(index, itemId)
                    ? ToolResult.notFound("No recipe produces " + itemId + " in this modpack, so "
                            + "it has no crafting chain. The item exists, so it must come from "
                            + "world generation, a mob drop, or loot.")
                    : ItemIds.unknownItem(itemId);
        }

        String header = "Crafting dependency chain for " + itemId
                + ", walked to depth " + chain.depthReached();
        StringBuilder out = new StringBuilder(
                RecipeRendering.list(header, chain.recipes(), MAX_RECIPES));
        if (chain.truncated())
        {
            out.append("\nThe walk hit its limits, so some deeper materials are missing. Look up "
                    + "individual materials if the player needs them.");
        }
        return ToolResult.ok("chain:" + itemId, out.toString());
    }
}
