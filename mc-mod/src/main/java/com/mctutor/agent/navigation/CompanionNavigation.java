package com.mctutor.agent.navigation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * Ground navigation that plans through closed fence gates as if they were wooden doors (vanilla
 * treats them as fences). {@link DoorHelper} opens doors and gates as the companion reaches them.
 */
public final class CompanionNavigation extends GroundPathNavigation
{
    public CompanionNavigation(Mob mob, Level level)
    {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes)
    {
        this.nodeEvaluator = new GateAwareEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    static final class GateAwareEvaluator extends WalkNodeEvaluator
    {
        @Override
        public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z)
        {
            BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN))
            {
                return BlockPathTypes.DOOR_WOOD_CLOSED;
            }
            return super.getBlockPathType(level, x, y, z);
        }
    }
}
