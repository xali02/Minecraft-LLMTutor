package com.mctutor.client.knowledge;

import java.util.List;

/**
 * One bound tag and its member registry ids.
 *
 * @param registry {@code item} or {@code block} (the Forge registry the tag belongs to)
 */
public record TagRecord(String id, String registry, List<String> members)
{
    public static final String REGISTRY_ITEM = "item";
    public static final String REGISTRY_BLOCK = "block";

    public TagRecord
    {
        members = members == null ? List.of() : List.copyOf(members);
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank");
        }
        if (registry == null || registry.isBlank())
        {
            throw new IllegalArgumentException("registry must not be blank");
        }
    }
}
