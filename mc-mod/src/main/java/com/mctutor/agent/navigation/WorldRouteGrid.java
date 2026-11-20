package com.mctutor.agent.navigation;

import com.mctutor.agent.adapter.AdapterRegistry;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.block.MiningRules;
import com.mctutor.agent.zone.ZoneRules;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * {@link RoutePlanner.Grid} over the live world for one companion. A block may be broken only
 * when it is breakable within {@link #MAX_BREAK_TICKS} with a carried tool, has no block entity,
 * is not protected by an adapter, is allowed by the zone rules, has no lava beside it and no
 * falling block (sand, gravel) on top. Air may be built into only where the zone rules allow.
 * Cells are cached, so one instance serves one planning pass.
 */
public final class WorldRouteGrid implements RoutePlanner.Grid
{
    /** Blocks that take longer than this to break (obsidian and the like) are treated as walls. */
    public static final int MAX_BREAK_TICKS = 160;

    private final Level level;
    private final CompanionEntity companion;
    private final ZoneRules zones;
    private final boolean mayModify;
    private final Long2ObjectOpenHashMap<RoutePlanner.Cell> cache = new Long2ObjectOpenHashMap<>();

    /** @param mayModify false to plan with doors and existing terrain only (no breaking or building) */
    public WorldRouteGrid(CompanionEntity companion, ZoneRules zones, boolean mayModify)
    {
        this.level = companion.level();
        this.companion = companion;
        this.zones = zones;
        this.mayModify = mayModify;
    }

    @Override
    public RoutePlanner.Cell cell(int x, int y, int z)
    {
        long key = BlockPos.asLong(x, y, z);
        RoutePlanner.Cell cell = cache.get(key);
        if (cell == null)
        {
            cell = compute(new BlockPos(x, y, z));
            cache.put(key, cell);
        }
        return cell;
    }

    private RoutePlanner.Cell compute(BlockPos pos)
    {
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos))
        {
            return RoutePlanner.Cell.HAZARD;
        }
        BlockState state = level.getBlockState(pos);
        if (isHazard(state))
        {
            return RoutePlanner.Cell.HAZARD;
        }
        if (state.getBlock() instanceof DoorBlock door)
        {
            return door.type().canOpenByHand() ? RoutePlanner.Cell.DOOR : RoutePlanner.Cell.solid(-1);
        }
        if (state.getBlock() instanceof FenceGateBlock)
        {
            return RoutePlanner.Cell.DOOR;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty())
        {
            if (state.getFluidState().is(FluidTags.WATER))
            {
                return RoutePlanner.Cell.WATER;
            }
            boolean placeable = mayModify && state.canBeReplaced() && state.getFluidState().isEmpty() && !lavaBeside(pos)
                    && zones.mayModify(pos);
            return placeable ? RoutePlanner.Cell.AIR : RoutePlanner.Cell.AIR_NO_BUILD;
        }
        int ticks = breakTicks(pos, state);
        if (shape.max(Direction.Axis.Y) > 1.0 || state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS))
        {
            return RoutePlanner.Cell.barrier(ticks);
        }
        return RoutePlanner.Cell.solid(ticks);
    }

    private int breakTicks(BlockPos pos, BlockState state)
    {
        if (!mayModify || MiningRules.isUnbreakable(state, level, pos) || state.hasBlockEntity()
                || AdapterRegistry.protectedBy(state).isPresent() || lavaBeside(pos)
                || level.getBlockState(pos.above()).getBlock() instanceof FallingBlock
                || !zones.mayModify(pos))
        {
            return -1;
        }
        ItemStack tool = MiningRules.bestTool(companion, state).orElse(ItemStack.EMPTY);
        float perTick = MiningRules.progressPerTick(state, level, pos, tool);
        if (perTick <= 0)
        {
            return -1;
        }
        int ticks = (int) Math.ceil(1.0F / perTick);
        return ticks > MAX_BREAK_TICKS ? -1 : ticks;
    }

    private boolean lavaBeside(BlockPos pos)
    {
        for (Direction side : Direction.values())
        {
            if (level.getFluidState(pos.relative(side)).is(FluidTags.LAVA))
            {
                return true;
            }
        }
        return false;
    }

    static boolean isHazard(BlockState state)
    {
        return state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE)
                || state.is(Blocks.CAMPFIRE) && state.getValue(CampfireBlock.LIT)
                || state.is(Blocks.SOUL_CAMPFIRE) && state.getValue(CampfireBlock.LIT)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POINTED_DRIPSTONE);
    }
}
