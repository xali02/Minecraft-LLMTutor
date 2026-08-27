package com.mctutor.client.context.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Fallback adapter: records type and position when no specialized adapter matches.
 * Always supports every block entity; register last in {@link AdapterRegistry}.
 *
 * <p>It never attempts a content read, so contents are always
 * {@link ContentsState#UNKNOWN} rather than an empty observation.
 */
public final class GenericBlockEntityAdapter implements BlockEntityAdapter
{
    @Override
    public boolean supports(BlockEntity blockEntity)
    {
        return true;
    }

    @Override
    public BlockEntitySnapshot toSnapshot(BlockEntity blockEntity)
    {
        String type = BlockEntityIds.typeId(blockEntity);
        BlockPos pos = blockEntity.getBlockPos();
        return BlockEntitySnapshot.unknown(type, pos.getX(), pos.getY(), pos.getZ(), type + " present");
    }
}
