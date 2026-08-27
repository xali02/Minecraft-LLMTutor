package com.mctutor.client.context.blockentity;

import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Converts a live {@link BlockEntity} into a semantic {@link BlockEntitySnapshot}.
 * Third-party mods register their own adapters via {@link AdapterRegistry};
 * MCTutor itself must not import third-party mod classes.
 */
public interface BlockEntityAdapter
{
    /**
     * @return true if this adapter can produce a useful snapshot for {@code blockEntity}
     */
    boolean supports(BlockEntity blockEntity);

    /**
     * Builds a context snapshot. Caller guarantees {@link #supports(BlockEntity)} was true.
     */
    BlockEntitySnapshot toSnapshot(BlockEntity blockEntity);
}
