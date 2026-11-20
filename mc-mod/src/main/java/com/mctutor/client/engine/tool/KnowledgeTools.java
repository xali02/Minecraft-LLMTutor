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
        return forIndex(index, List.of());
    }

    /** As above, plus tools that do not need the pack index (the mod guide search). */
    public static ToolRegistry forIndex(KnowledgeIndex index, List<LlmTool> extra)
    {
        List<LlmTool> tools = new java.util.ArrayList<>();
        if (index != null)
        {
            tools.add(new RecipesForItemTool(index));
            tools.add(new UsesOfItemTool(index));
            tools.add(new RecipeChainTool(index));
        }
        tools.addAll(extra);
        return new ToolRegistry(List.copyOf(tools));
    }
}
