package com.mctutor.client.knowledge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the client's {@link RecipeManager} into normalized {@link RecipeRecord}s.
 * Uses the merged runtime recipes (datapack / KubeJS overrides included), not jar files.
 */
public final class RecipeExporter
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private RecipeExporter()
    {
    }

    /**
     * @param level client level whose recipe manager has been synced
     * @return recipes sorted by id; never {@code null}
     */
    public static List<RecipeRecord> export(Level level)
    {
        if (level == null)
        {
            throw new IllegalArgumentException("level must not be null");
        }

        RecipeManager manager = level.getRecipeManager();
        RegistryAccess registries = level.registryAccess();
        List<RecipeRecord> records = new ArrayList<>();

        for (Recipe<?> recipe : manager.getRecipes())
        {
            try
            {
                records.add(toRecord(recipe, registries));
            }
            catch (RuntimeException error)
            {
                LOGGER.debug("Skipping recipe {}: {}", recipeId(recipe), error.toString());
            }
        }

        records.sort(Comparator.comparing(RecipeRecord::id));
        return List.copyOf(records);
    }

    private static RecipeRecord toRecord(Recipe<?> recipe, RegistryAccess registries)
    {
        String id = recipe.getId().toString();
        String type = registryName(ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType()), recipe.getType().toString());
        String serializer = registryName(
                ForgeRegistries.RECIPE_SERIALIZERS.getKey(recipe.getSerializer()),
                "unknown");

        List<IngredientRef> ingredients = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients())
        {
            IngredientRef ref = fromIngredient(ingredient);
            if (ref != null)
            {
                ingredients.add(ref);
            }
        }

        String resultId = null;
        int resultCount = 0;
        ItemStack result = recipe.getResultItem(registries);
        if (result != null && !result.isEmpty())
        {
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(result.getItem());
            if (itemId != null)
            {
                resultId = itemId.toString();
                resultCount = result.getCount();
            }
        }

        return new RecipeRecord(id, type, serializer, ingredients, resultId, resultCount);
    }

    /**
     * One slot → one ref. A tag value wins over an item value so the index can
     * reverse-expand via {@link TagRecord} members instead of duplicating them here.
     */
    private static IngredientRef fromIngredient(Ingredient ingredient)
    {
        if (ingredient == null || ingredient.isEmpty())
        {
            return null;
        }

        try
        {
            IngredientRef parsed = fromIngredientJson(ingredient.toJson());
            if (parsed != null)
            {
                return parsed;
            }
        }
        catch (RuntimeException error)
        {
            LOGGER.debug("Ingredient toJson failed, falling back to item expansion: {}", error.toString());
        }

        return fromExpandedItems(ingredient);
    }

    private static IngredientRef fromIngredientJson(JsonElement json)
    {
        if (json == null || json.isJsonNull())
        {
            return null;
        }
        if (json.isJsonArray())
        {
            return fromCompound(json.getAsJsonArray());
        }
        if (json.isJsonObject())
        {
            return fromObject(json.getAsJsonObject());
        }
        return null;
    }

    private static IngredientRef fromCompound(JsonArray array)
    {
        IngredientRef tag = null;
        IngredientRef item = null;
        for (JsonElement element : array)
        {
            IngredientRef option = fromIngredientJson(element);
            if (option == null)
            {
                continue;
            }
            if (option.isTag() && tag == null)
            {
                tag = option;
            }
            else if (option.isItem() && item == null)
            {
                item = option;
            }
        }
        return tag != null ? tag : item;
    }

    private static IngredientRef fromObject(JsonObject object)
    {
        if (object.has("tag"))
        {
            String tagId = object.get("tag").getAsString();
            if (tagId != null && !tagId.isBlank())
            {
                return IngredientRef.tag(tagId);
            }
        }
        if (object.has("item"))
        {
            String itemId = object.get("item").getAsString();
            if (itemId != null && !itemId.isBlank())
            {
                return IngredientRef.item(itemId);
            }
        }
        return null;
    }

    private static IngredientRef fromExpandedItems(Ingredient ingredient)
    {
        ItemStack[] stacks = ingredient.getItems();
        if (stacks == null)
        {
            return null;
        }
        for (ItemStack stack : stacks)
        {
            if (stack == null || stack.isEmpty())
            {
                continue;
            }
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemId != null)
            {
                return IngredientRef.item(itemId.toString());
            }
        }
        return null;
    }

    private static String registryName(ResourceLocation key, String fallback)
    {
        return key != null ? key.toString() : fallback;
    }

    private static String recipeId(Recipe<?> recipe)
    {
        try
        {
            return recipe.getId().toString();
        }
        catch (RuntimeException error)
        {
            return "<unknown>";
        }
    }
}
