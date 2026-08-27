package com.mctutor.client.knowledge;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Normalized recipe for the knowledge pack. No Minecraft types.
 *
 * @param resultId    output item id, or {@code null} when the recipe has no item result
 * @param resultCount output stack size; {@code 0} when {@code resultId} is null
 */
public record RecipeRecord(
        String id,
        String type,
        String serializer,
        List<IngredientRef> ingredients,
        @SerializedName("result_id") String resultId,
        @SerializedName("result_count") int resultCount)
{
    public RecipeRecord
    {
        ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank");
        }
        if (type == null || type.isBlank())
        {
            throw new IllegalArgumentException("type must not be blank");
        }
        if (serializer == null || serializer.isBlank())
        {
            throw new IllegalArgumentException("serializer must not be blank");
        }
        if (resultCount < 0)
        {
            throw new IllegalArgumentException("resultCount must be >= 0");
        }
    }
}
