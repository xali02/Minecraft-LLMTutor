package com.mctutor.agent.skill.inventory;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.SelfCare;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** Eats the most filling safe food in the backpack until health is full (or the food runs out). */
public final class EatFoodSkill implements Skill
{
    private long nextBite;
    private int eaten;

    @Override public String name() { return "eat_food"; }
    @Override public String describe() { return "eat food to heal"; }
    @Override public int timeoutTicks() { return 20 * 30; }

    @Override
    public SkillResult start(AgentContext context)
    {
        if (context.companion().getHealth() >= context.companion().getMaxHealth())
        {
            return SkillResult.success("already at full health");
        }
        if (SelfCare.bestFood(context.companion()).isEmpty())
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no safe food in the backpack");
        }
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (context.gameTime() < nextBite)
        {
            return SkillResult.running();
        }
        var companion = context.companion();
        if (companion.getHealth() >= companion.getMaxHealth())
        {
            return SkillResult.success("ate " + eaten + " food, health full");
        }
        Optional<ItemStack> food = SelfCare.bestFood(companion);
        if (food.isEmpty())
        {
            return eaten > 0 ? SkillResult.success("ate " + eaten + " food, none left")
                    : SkillResult.failure(FailureReason.MISSING_MATERIALS, "no safe food in the backpack");
        }
        FoodProperties properties = food.get().getFoodProperties(companion);
        food.get().shrink(1);
        companion.backpack().setChanged();
        companion.heal(properties.getNutrition());
        companion.level().playSound(null, companion.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1.0F, 1.0F);
        eaten++;
        nextBite = context.gameTime() + SelfCare.EAT_TICKS / 2;
        return SkillResult.running();
    }
}
