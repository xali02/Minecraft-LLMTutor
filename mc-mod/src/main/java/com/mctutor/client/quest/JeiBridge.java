package com.mctutor.client.quest;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Opens JEI's recipe view for an item when JEI is installed. JEI is not a compile dependency,
 * so its runtime is reached by reflection through {@code mezz.jei.common.Internal}; any
 * mismatch with the installed JEI version makes {@link #showRecipes} return {@code false}.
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

    private static Object call(Object target, String method) throws ReflectiveOperationException
    {
        Method m = target.getClass().getMethod(method);
        m.setAccessible(true);
        return m.invoke(target);
    }
}
