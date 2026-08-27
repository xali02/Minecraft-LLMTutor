package com.mctutor.client.knowledge;

import java.util.List;

/**
 * In-memory knowledge pack: manifest plus the three dumps. Pure data, no I/O.
 */
public record KnowledgePack(
        KnowledgeManifest manifest,
        List<RecipeRecord> recipes,
        List<TagRecord> tags,
        List<AdvancementNode> advancements)
{
    public KnowledgePack
    {
        if (manifest == null)
        {
            throw new IllegalArgumentException("manifest must not be null");
        }
        recipes = recipes == null ? List.of() : List.copyOf(recipes);
        tags = tags == null ? List.of() : List.copyOf(tags);
        advancements = advancements == null ? List.of() : List.copyOf(advancements);
    }
}
