package com.mctutor.agent;

import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;

/**
 * Heals the companion between fights by eating food from its backpack: when health is below
 * {@link #EAT_BELOW} of maximum and no fight is running, it eats the most filling safe food
 * (nothing with side effects, no golden apples), healing by the food's nutrition. One bite per
 * {@link #EAT_TICKS}.
 */
public final class SelfCare
{
    public static final double EAT_BELOW = 0.7;
    public static final int EAT_TICKS = 40;

    private long nextBite;

    public void tick(AgentContext context, boolean inCombat)
    {
        CompanionEntity companion = context.companion();
        if (inCombat || context.gameTime() < nextBite || companion.getHealth() >= companion.getMaxHealth() * EAT_BELOW)
        {
            return;
        }
        nextBite = context.gameTime() + EAT_TICKS;
        Optional<ItemStack> food = bestFood(companion);
        if (food.isEmpty())
        {
            return;
        }
        FoodProperties properties = food.get().getFoodProperties(companion);
        String name = food.get().getHoverName().getString();
        food.get().shrink(1);
        companion.backpack().setChanged();
        companion.heal(properties.getNutrition());
        companion.level().playSound(null, companion.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1.0F, 1.0F);
        com.mojang.logging.LogUtils.getLogger().info("Companion {} ate {} (health {}/{})", companion.getId(), name,
                Math.round(companion.getHealth()), Math.round(companion.getMaxHealth()));
    }

    public static Optional<ItemStack> bestFood(CompanionEntity companion)
    {
        ItemStack best = null;
        int bestNutrition = 0;
        for (int i = 0; i < companion.backpack().getContainerSize(); i++)
        {
            ItemStack stack = companion.backpack().getItem(i);
            FoodProperties food = stack.isEmpty() || !stack.isEdible() ? null : stack.getFoodProperties(companion);
            if (food == null || !food.getEffects().isEmpty() || stack.is(Items.GOLDEN_APPLE)
                    || stack.is(Items.ENCHANTED_GOLDEN_APPLE) || stack.is(Items.CHORUS_FRUIT) || stack.is(Items.SUSPICIOUS_STEW))
            {
                continue;
            }
            if (food.getNutrition() > bestNutrition)
            {
                best = stack;
                bestNutrition = food.getNutrition();
            }
        }
        return Optional.ofNullable(best);
    }
}
