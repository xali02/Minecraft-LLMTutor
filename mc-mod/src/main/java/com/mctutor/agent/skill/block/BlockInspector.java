package com.mctutor.agent.skill.block;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.inventory.InventoryOps;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** InspectBlock: a factual description of one block from the live world state. */
public final class BlockInspector
{
    private BlockInspector()
    {
    }

    public static String inspect(CompanionEntity companion, BlockPos pos)
    {
        BlockState state = companion.level().getBlockState(pos);
        StringBuilder out = new StringBuilder(MineBlockSkill.blockId(state)).append(" at ").append(pos.toShortString());
        for (Property<?> property : state.getProperties())
        {
            out.append(' ').append(property.getName()).append('=').append(state.getValue(property));
        }
        float hardness = state.getDestroySpeed(companion.level(), pos);
        out.append("; hardness ").append(hardness < 0 ? "unbreakable" : String.valueOf(hardness));
        out.append(state.requiresCorrectToolForDrops() ? "; needs the correct tool to drop" : "; drops by hand");
        ItemStack tool = MiningRules.bestTool(companion, state).orElse(ItemStack.EMPTY);
        out.append("; best carried tool: ").append(tool.isEmpty() ? "hands" : InventoryOps.itemId(tool.getItem()))
                .append(MiningRules.canHarvest(state, tool) ? " (can harvest)" : " (cannot harvest)");
        BlockEntity be = companion.level().getBlockEntity(pos);
        if (be instanceof Container container)
        {
            int used = 0;
            for (int i = 0; i < container.getContainerSize(); i++)
            {
                if (!container.getItem(i).isEmpty())
                {
                    used++;
                }
            }
            out.append("; container ").append(used).append('/').append(container.getContainerSize()).append(" slots used");
        }
        return out.toString();
    }
}
