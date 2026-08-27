package com.mctutor.client.context.blockentity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Shared helpers for resolving block-entity type resource ids.
 */
final class BlockEntityIds
{
    private BlockEntityIds()
    {
    }

    static String typeId(BlockEntity blockEntity)
    {
        BlockEntityType<?> type = blockEntity.getType();
        ResourceLocation key = ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(type);
        if (key != null)
        {
            return key.toString();
        }
        return blockEntity.getClass().getSimpleName();
    }
}
