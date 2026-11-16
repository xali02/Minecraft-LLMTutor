package com.mctutor.agent.observe;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Local terrain-risk assessment used before and during movement. Checks only a handful of blocks
 * around a position, so it is cheap enough to run on every path node.
 */
public final class TerrainRisk
{
    /** Falls longer than this many blocks are treated as dangerous (vanilla damage starts at 3). */
    public static final int MAX_SAFE_DROP = 3;
    private static final int DROP_SCAN = 24;

    public enum Level
    {
        SAFE,
        RISKY,
        DEADLY
    }

    public record Assessment(Level level, String why)
    {
        public boolean isDeadly()
        {
            return level == Level.DEADLY;
        }
    }

    private TerrainRisk()
    {
    }

    /** Risk of standing with feet at {@code feet}. */
    public static Assessment assessStanding(BlockGetter level, BlockPos feet)
    {
        if (level.isOutsideBuildHeight(feet))
        {
            return new Assessment(Level.DEADLY, "outside build height");
        }
        BlockState at = level.getBlockState(feet);
        BlockState head = level.getBlockState(feet.above());
        BlockState below = level.getBlockState(feet.below());
        if (isBurning(at) || isBurning(below) || isBurning(head))
        {
            return new Assessment(Level.DEADLY, "lava or fire at " + feet.toShortString());
        }
        for (Direction side : Direction.Plane.HORIZONTAL)
        {
            if (level.getFluidState(feet.relative(side)).is(FluidTags.LAVA))
            {
                return new Assessment(Level.RISKY, "lava next to " + feet.toShortString());
            }
        }
        if (below.is(Blocks.MAGMA_BLOCK) || at.is(Blocks.CACTUS) || at.is(Blocks.SWEET_BERRY_BUSH)
                || at.is(Blocks.POWDER_SNOW) || at.is(Blocks.WITHER_ROSE))
        {
            return new Assessment(Level.RISKY, "damaging block at " + feet.toShortString());
        }
        int drop = dropBelow(level, feet);
        if (drop > DROP_SCAN)
        {
            return new Assessment(Level.DEADLY, "bottomless drop below " + feet.toShortString());
        }
        if (drop > MAX_SAFE_DROP && !level.getFluidState(feet.below(drop)).is(FluidTags.WATER))
        {
            return new Assessment(Level.RISKY, drop + "-block drop below " + feet.toShortString());
        }
        return new Assessment(Level.SAFE, "");
    }

    /** First deadly node on a path, or SAFE when the whole path is acceptable. */
    public static Assessment assessPath(BlockGetter level, Path path)
    {
        for (int i = 0; i < path.getNodeCount(); i++)
        {
            Assessment node = assessStanding(level, path.getNode(i).asBlockPos());
            if (node.isDeadly())
            {
                return node;
            }
        }
        return new Assessment(Level.SAFE, "");
    }

    /**
     * Largest height lost between consecutive path nodes. A step down of 2 or more cannot be
     * walked back up without building, so exploration treats it as a one-way drop.
     */
    public static int maxStepDown(Path path)
    {
        int worst = 0;
        for (int i = 1; i < path.getNodeCount(); i++)
        {
            worst = Math.max(worst, path.getNode(i - 1).y - path.getNode(i).y);
        }
        return worst;
    }

    /** Number of non-solid blocks directly under {@code feet} (0 when standing on something). */
    public static int dropBelow(BlockGetter level, BlockPos feet)
    {
        int depth = 0;
        BlockPos.MutableBlockPos cursor = feet.below().mutable();
        while (depth <= DROP_SCAN && !level.isOutsideBuildHeight(cursor))
        {
            BlockState state = level.getBlockState(cursor);
            if (!state.getCollisionShape(level, cursor).isEmpty() || !state.getFluidState().isEmpty())
            {
                return depth;
            }
            depth++;
            cursor.move(Direction.DOWN);
        }
        return DROP_SCAN + 1;
    }

    private static boolean isBurning(BlockState state)
    {
        return state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE)
                || state.is(Blocks.CAMPFIRE) && state.getValue(net.minecraft.world.level.block.CampfireBlock.LIT);
    }
}
