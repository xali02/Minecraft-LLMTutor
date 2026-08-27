package com.mctutor.client.knowledge;

/**
 * One recipe input slot: either a concrete item or an item tag.
 * Compound OR-slots are collapsed to a single preferred option (tag, else first item).
 */
public record IngredientRef(String kind, String id)
{
    public static final String KIND_ITEM = "item";
    public static final String KIND_TAG = "tag";

    public IngredientRef
    {
        if (kind == null || kind.isBlank())
        {
            throw new IllegalArgumentException("kind must not be blank");
        }
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank");
        }
    }

    public static IngredientRef item(String itemId)
    {
        return new IngredientRef(KIND_ITEM, itemId);
    }

    public static IngredientRef tag(String tagId)
    {
        return new IngredientRef(KIND_TAG, tagId);
    }

    public boolean isItem()
    {
        return KIND_ITEM.equals(kind);
    }

    public boolean isTag()
    {
        return KIND_TAG.equals(kind);
    }
}
