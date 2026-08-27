package com.mctutor.client.knowledge;

import java.util.List;

/**
 * One advancement in the knowledge tree (definition, not player progress).
 *
 * @param parent parent advancement id, or {@code null} for a root
 * @param title  display title, or {@code null} when the advancement has no display
 */
public record AdvancementNode(
        String id,
        String parent,
        List<String> children,
        String title,
        String description,
        String frame)
{
    public AdvancementNode
    {
        children = children == null ? List.of() : List.copyOf(children);
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank");
        }
    }
}
