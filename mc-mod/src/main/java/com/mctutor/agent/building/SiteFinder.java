package com.mctutor.agent.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * Finds a building site near a point: every footprint cell rests on solid ground (no hanging
 * corners), and the whole volume is free (air or replaceable plants). Searches outward so the
 * nearest suitable site wins; never digs or levels terrain.
 */
public final class SiteFinder
{
    private SiteFinder()
    {
    }

    public static Optional<BlockPos> find(Level level, BlockPos near, int width, int depth, int height, int radius)
    {
        for (int r = 2; r <= radius; r++)
        {
            for (int dx = -r; dx <= r; dx++)
            {
                for (int dz = -r; dz <= r; dz++)
                {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r)
                    {
                        continue;
                    }
                    for (int dy = -2; dy <= 2; dy++)
                    {
                        BlockPos origin = near.offset(dx, dy, dz);
                        if (fits(level, origin, width, depth, height, near))
                        {
                            return Optional.of(origin);
                        }
                    }
                }
            }
        }
        return Optional.empty();
    }

    static boolean fits(Level level, BlockPos origin, int width, int depth, int height, BlockPos keepClear)
    {
        for (int x = -1; x <= width; x++)
        {
            for (int z = -1; z <= depth; z++)
            {
                boolean inside = x >= 0 && z >= 0 && x < width && z < depth;
                BlockPos ground = origin.offset(x, -1, z);
                if (inside && level.getBlockState(ground).getCollisionShape(level, ground).isEmpty())
                {
                    return false;
                }
                for (int y = 0; y < height; y++)
                {
                    BlockPos cell = origin.offset(x, y, z);
                    // the footprint plus a one-block walkway around it must be free
                    if (!free(level.getBlockState(cell)) || inside && cell.equals(keepClear))
                    {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean free(BlockState state)
    {
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
    }
}
