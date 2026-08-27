package com.mctutor.client.engine.tool;

import com.mctutor.client.knowledge.KnowledgeIndex;

import java.util.List;

/**
 * The tools that expose the knowledge index to the model.
 *
 * <p>Separate from {@link ToolRegistry}, which stays ignorant of what any particular tool does,
 * so the registry can hold future tools that have nothing to do with the knowledge pack.
 */
public final class KnowledgeTools
{
    private KnowledgeTools()
    {
    }

    /**
     * @param index the pack to query, or {@code null} when none is available
     * @return the knowledge tools, or an empty registry when there is nothing to query, which
     *         makes {@code ToolLoop} degrade to a single plain request
     */
    public static ToolRegistry forIndex(KnowledgeIndex index)
    {
        if (index == null)
        {
            return new ToolRegistry(List.of());
        }
        return new ToolRegistry(List.of(
                new RecipesForItemTool(index),
                new UsesOfItemTool(index),
                new RecipeChainTool(index)));
    }
}
