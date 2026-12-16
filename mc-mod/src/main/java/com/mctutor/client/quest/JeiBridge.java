package com.mctutor.client.quest;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Opens JEI's recipe view for an item when JEI is installed, and reads JEI's recipe catalysts
 * (the blocks that run each recipe category) as station facts for the quest builder. JEI is not a
 * compile dependency, so its runtime is reached by reflection through
 * {@code mezz.jei.common.Internal}; any mismatch with the installed JEI version makes
 * {@link #showRecipes} return {@code false} and {@link #catalysts} return nothing.
 */
public final class JeiBridge
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private JeiBridge()
    {
    }

    public static boolean available()
    {
        return ModList.get().isLoaded("jei");
    }

    /** @return {@code true} when JEI opened the recipes that make {@code stack} */
    public static boolean showRecipes(ItemStack stack)
    {
        if (!available() || stack.isEmpty())
        {
            return false;
        }
        try
        {
            Object runtime = Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null);
            Object helpers = call(runtime, "getJeiHelpers");
            Object focusFactory = call(helpers, "getFocusFactory");
            Class<?> roleClass = Class.forName("mezz.jei.api.recipe.RecipeIngredientRole");
            Object output = roleClass.getField("OUTPUT").get(null);
            Class<?> typeClass = Class.forName("mezz.jei.api.ingredients.IIngredientType");
            Object itemType = Class.forName("mezz.jei.api.constants.VanillaTypes").getField("ITEM_STACK").get(null);
            Method createFocus = focusFactory.getClass().getMethod("createFocus", roleClass, typeClass, Object.class);
            Object focus = createFocus.invoke(focusFactory, output, itemType, stack);
            Object recipesGui = call(runtime, "getRecipesGui");
            Class<?> focusClass = Class.forName("mezz.jei.api.recipe.IFocus");
            recipesGui.getClass().getMethod("show", focusClass).invoke(recipesGui, focus);
            return true;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError error)
        {
            LOGGER.warn("Could not open JEI for {}: {}", stack, error.toString());
            return false;
        }
    }

    /** Whether JEI is installed and its runtime has started. */
    public static boolean ready()
    {
        if (!available())
        {
            return false;
        }
        try
        {
            return Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null) != null;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError error)
        {
            return false;
        }
    }

    /**
     * The game's own answer to "which block runs this recipe type": for every JEI recipe category,
     * the recipe type most of its recipes have, and the items JEI shows as the category's catalysts.
     * When catalysts of the type's own mod are among them, only those are kept (a mod's fan that
     * also smokes food is not the smoker). Empty when JEI is missing or has not started.
     */
    public static Map<String, List<String>> catalysts()
    {
        if (!ready())
        {
            return Map.of();
        }
        try
        {
            Object runtime = Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null);
            Class<?> runtimeClass = Class.forName("mezz.jei.api.runtime.IJeiRuntime");
            Class<?> managerClass = Class.forName("mezz.jei.api.recipe.IRecipeManager");
            Class<?> typeClass = Class.forName("mezz.jei.api.recipe.RecipeType");
            Object manager = runtimeClass.getMethod("getRecipeManager").invoke(runtime);
            Object categoryLookup = managerClass.getMethod("createRecipeCategoryLookup").invoke(manager);
            Stream<?> categories = (Stream<?>) Class.forName("mezz.jei.api.recipe.IRecipeCategoriesLookup").getMethod("get")
                    .invoke(categoryLookup);
            Method recipeType = Class.forName("mezz.jei.api.recipe.category.IRecipeCategory").getMethod("getRecipeType");
            Method recipeLookup = managerClass.getMethod("createRecipeLookup", typeClass);
            Method recipes = Class.forName("mezz.jei.api.recipe.IRecipeLookup").getMethod("get");
            Method catalystLookup = managerClass.getMethod("createRecipeCatalystLookup", typeClass);
            Method stacks = Class.forName("mezz.jei.api.recipe.IRecipeCatalystLookup").getMethod("getItemStack");
            Map<String, List<String>> out = new TreeMap<>();
            for (Object category : categories.toList())
            {
                Object type = recipeType.invoke(category);
                Map<String, Integer> types = new HashMap<>();
                ((Stream<?>) recipes.invoke(recipeLookup.invoke(manager, type))).limit(200).forEach(r ->
                {
                    if (r instanceof Recipe<?> recipe)
                    {
                        ResourceLocation key = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
                        if (key != null)
                        {
                            types.merge(key.toString(), 1, Integer::sum);
                        }
                    }
                });
                String main = types.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
                if (main == null)
                {
                    continue;
                }
                List<String> items = ((Stream<?>) stacks.invoke(catalystLookup.invoke(manager, type)))
                        .map(s -> ForgeRegistries.ITEMS.getKey(((ItemStack) s).getItem())).filter(java.util.Objects::nonNull)
                        .map(ResourceLocation::toString).distinct().toList();
                List<String> merged = new ArrayList<>(out.getOrDefault(main, List.of()));
                items.stream().filter(i -> !merged.contains(i)).forEach(merged::add);
                if (!merged.isEmpty())
                {
                    out.put(main, merged);
                }
            }
            out.replaceAll((type, items) ->
            {
                String mod = type.substring(0, type.indexOf(':'));
                List<String> own = items.stream().filter(i -> i.startsWith(mod + ":")).toList();
                return own.isEmpty() ? items : own;
            });
            return out;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError error)
        {
            LOGGER.warn("Could not read JEI recipe catalysts: {}", error.toString());
            return Map.of();
        }
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException
    {
        Method m = target.getClass().getMethod(method);
        m.setAccessible(true);
        return m.invoke(target);
    }
}
