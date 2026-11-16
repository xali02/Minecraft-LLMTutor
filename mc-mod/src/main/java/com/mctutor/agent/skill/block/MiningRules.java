package com.mctutor.agent.skill.block;

import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/** Pure harvest rules shared by the mining skills: tool choice, harvestability and break speed. */
public final class MiningRules
{
    private MiningRules()
    {
    }

    /** Whether breaking {@code state} with {@code tool} yields its drops. */
    public static boolean canHarvest(BlockState state, ItemStack tool)
    {
        return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
    }

    public static boolean isUnbreakable(BlockState state, BlockGetter level, BlockPos pos)
    {
        return state.getDestroySpeed(level, pos) < 0;
    }

    /**
     * The best item the companion carries (hands or backpack) for this block: a harvesting tool
     * first, then the fastest. Empty when bare hands are as good as anything carried.
     */
    public static Optional<ItemStack> bestTool(CompanionEntity companion, BlockState state)
    {
        ItemStack best = ItemStack.EMPTY;
        float bestScore = score(ItemStack.EMPTY, state);
        for (ItemStack candidate : carried(companion))
        {
            float score = score(candidate, state);
            if (score > bestScore)
            {
                best = candidate;
                bestScore = score;
            }
        }
        return best.isEmpty() ? Optional.empty() : Optional.of(best);
    }

    private static float score(ItemStack tool, BlockState state)
    {
        float speed = tool.isEmpty() ? 1.0F : tool.getDestroySpeed(state);
        return (canHarvest(state, tool) ? 1000.0F : 0.0F) + speed;
    }

    private static Iterable<ItemStack> carried(CompanionEntity companion)
    {
        java.util.List<ItemStack> all = new java.util.ArrayList<>();
        all.add(companion.mainHand());
        for (int i = 0; i < companion.backpack().getContainerSize(); i++)
        {
            all.add(companion.backpack().getItem(i));
        }
        all.removeIf(ItemStack::isEmpty);
        return all;
    }

    /** Fraction of the block broken per tick, mirroring the player formula without enchantments. */
    public static float progressPerTick(BlockState state, BlockGetter level, BlockPos pos, ItemStack tool)
    {
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0)
        {
            return 0.0F;
        }
        if (hardness == 0)
        {
            return 1.0F;
        }
        float speed = tool.isEmpty() ? 1.0F : tool.getDestroySpeed(state);
        return speed / hardness / (canHarvest(state, tool) ? 30.0F : 100.0F);
    }
}
